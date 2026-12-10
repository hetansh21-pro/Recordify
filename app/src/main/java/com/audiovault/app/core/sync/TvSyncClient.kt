package com.audiovault.app.core.sync

import android.content.Context
import android.os.Build
import android.util.Log
import com.audiovault.app.core.recommendation.RecommendationService
import com.audiovault.app.data.local.dao.ListeningHistoryDao
import com.audiovault.app.data.repository.ImportedAlbumRepository
import com.audiovault.app.data.repository.PlaylistRepository
import com.audiovault.app.data.repository.RecordingRepository
import com.audiovault.app.data.repository.TvPairConfig
import com.audiovault.app.data.repository.UserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.net.URLEncoder

sealed class TvSyncUiState {
    object Idle : TvSyncUiState()
    data class Connecting(val message: String) : TvSyncUiState()
    data class Syncing(val deviceName: String) : TvSyncUiState()
    data class Connected(
        val deviceName: String,
        val pairCode: String,
        val syncedSongsCount: Int,
        val syncedPlaylistsCount: Int,
        val lastSyncMs: Long
    ) : TvSyncUiState()
    data class Error(val message: String) : TvSyncUiState()
}

private data class DiscoveredMobileHost(
    val host: String,
    val port: Int,
    val token: String,
    val deviceName: String
)

class TvSyncClient(
    private val context: Context,
    private val recordingRepository: RecordingRepository,
    private val playlistRepository: PlaylistRepository,
    private val importedAlbumRepository: ImportedAlbumRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val listeningHistoryDao: ListeningHistoryDao,
    private val recommendationService: RecommendationService
) {
    companion object {
        private const val TAG = "Recordify/TvSyncClient"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _syncState = MutableStateFlow<TvSyncUiState>(TvSyncUiState.Idle)
    val syncState: StateFlow<TvSyncUiState> = _syncState.asStateFlow()

    private val _syncedSpotifyHomeContent = MutableStateFlow<com.audiovault.app.core.online.SpotifyHomeContent?>(null)
    val syncedSpotifyHomeContent: StateFlow<com.audiovault.app.core.online.SpotifyHomeContent?> = _syncedSpotifyHomeContent.asStateFlow()

    val pairConfigFlow = userPreferencesRepository.tvPairConfigFlow

    private val tvDisplayName: String
        get() = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Recordify TV" }

    fun autoSyncIfPairedOnStartup() {
        scope.launch {
            val config = userPreferencesRepository.tvPairConfigFlow.first()
            if (config.isPaired) {
                syncWithSavedConfig(silentOnNetworkFail = true)
            }
        }
    }

    fun pairWithCode(rawCode: String, manualHostIp: String? = null) {
        val cleanCode = rawCode.filter { it.isDigit() }
        if (cleanCode.length != 6) {
            _syncState.value = TvSyncUiState.Error("Please enter the 6-digit code shown on Mobile Settings.")
            return
        }

        scope.launch {
            _syncState.value = TvSyncUiState.Connecting("Searching Wi-Fi for Mobile Recordify ($cleanCode)...")
            try {
                val found = discoverMobileByCode(cleanCode, manualHostIp?.trim()?.takeIf { it.isNotBlank() })
                if (found == null) {
                    _syncState.value = TvSyncUiState.Error(
                        "Could not find Mobile Recordify with code $cleanCode. Ensure both devices are on the same Wi-Fi and TV Sync is ON in Mobile Settings."
                    )
                    return@launch
                }

                val initialConfig = TvPairConfig(
                    pairCode = cleanCode,
                    host = found.host,
                    port = found.port,
                    deviceName = found.deviceName,
                    token = found.token,
                    lastSyncTimestampMs = 0L
                )
                userPreferencesRepository.saveTvPairConfig(initialConfig)
                performSyncInternal(initialConfig)
            } catch (e: Exception) {
                Log.e(TAG, "Pairing failed", e)
                _syncState.value = TvSyncUiState.Error(e.localizedMessage ?: "Pairing failed")
            }
        }
    }

    fun syncNow() {
        scope.launch {
            syncWithSavedConfig(silentOnNetworkFail = false)
        }
    }

    fun disconnect() {
        scope.launch {
            userPreferencesRepository.clearTvPairConfig()
            _syncState.value = TvSyncUiState.Idle
        }
    }

    private suspend fun syncWithSavedConfig(silentOnNetworkFail: Boolean) {
        val config = userPreferencesRepository.tvPairConfigFlow.first()
        if (!config.isPaired) {
            _syncState.value = TvSyncUiState.Idle
            return
        }

        _syncState.value = TvSyncUiState.Syncing(config.deviceName.ifBlank { "Mobile Recordify" })
        try {
            val synced = performSyncInternal(config, silentOnNetworkFail = silentOnNetworkFail)
            if (!synced && !silentOnNetworkFail) {
                // Mobile IP may have changed on Wi-Fi; try rediscovery with saved code
                val rediscovered = discoverMobileByCode(config.pairCode, null)
                if (rediscovered != null) {
                    val updatedConfig = config.copy(
                        host = rediscovered.host,
                        port = rediscovered.port,
                        token = rediscovered.token,
                        deviceName = rediscovered.deviceName
                    )
                    userPreferencesRepository.saveTvPairConfig(updatedConfig)
                    performSyncInternal(updatedConfig, silentOnNetworkFail = false)
                } else {
                    _syncState.value = TvSyncUiState.Error(
                        "Mobile Recordify is unreachable on Wi-Fi. Open Mobile Recordify on the same Wi-Fi and tap Sync Now."
                    )
                }
            } else if (!synced && silentOnNetworkFail) {
                _syncState.value = TvSyncUiState.Connected(
                    deviceName = config.deviceName,
                    pairCode = config.pairCode,
                    syncedSongsCount = 0,
                    syncedPlaylistsCount = playlistRepository.playlists.value.size,
                    lastSyncMs = config.lastSyncTimestampMs
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Sync failed", e)
            if (!silentOnNetworkFail) {
                _syncState.value = TvSyncUiState.Error(e.localizedMessage ?: "Sync failed")
            }
        }
    }

    private suspend fun performSyncInternal(
        config: TvPairConfig,
        silentOnNetworkFail: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        val encodedTv = URLEncoder.encode(tvDisplayName, "UTF-8")
        val urlStr = "http://${config.host}:${config.port}/sync?token=${URLEncoder.encode(config.token, "UTF-8")}&tvName=$encodedTv"

        val responseText = try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 3000
                readTimeout = 15000
                requestMethod = "GET"
            }
            val code = conn.responseCode
            if (code == 401 || code == 403) {
                conn.disconnect()
                if (!silentOnNetworkFail) {
                    _syncState.value = TvSyncUiState.Error("Pairing code expired on Mobile. Enter the new code from Mobile Settings.")
                }
                return@withContext false
            }
            if (code != 200) {
                conn.disconnect()
                return@withContext false
            }
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }.also {
                conn.disconnect()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed connecting to ${config.host}:${config.port}: ${e.message}")
            return@withContext false
        }

        if (responseText.isBlank()) return@withContext false

        val payload = MobileSyncPayload.fromJson(JSONObject(responseText))

        // 1. Upsert recordings and capture Mobile ID -> TV ID map
        val idMap = recordingRepository.upsertSyncedMobileRecordings(payload.recordings)

        // 2. Remap liked song IDs and playlist song IDs using idMap
        val remappedLikedIds = payload.likedSongIds.map { oldId -> idMap[oldId] ?: oldId }.toSet()
        val remappedPlaylists = payload.playlists.map { pl ->
            pl.copy(songIds = pl.songIds.map { oldId -> idMap[oldId] ?: oldId }.distinct())
        }
        playlistRepository.mergeSyncedData(
            syncedPlaylists = remappedPlaylists,
            syncedLikedSongIds = remappedLikedIds,
            syncedSavedArtists = payload.savedArtists,
            syncedManualArtists = payload.manualArtists
        )

        // 3. Merge imported albums & playlists
        importedAlbumRepository.mergeSyncedAlbums(payload.importedAlbums)

        // 4. Sync profile & music preferences
        userPreferencesRepository.applySyncedProfileSettings(
            userName = payload.userName,
            countryCode = payload.countryCode,
            countryName = payload.countryName,
            primaryLanguage = payload.primaryLanguage,
            preferredLanguages = payload.preferredLanguages,
            favoriteGenres = payload.favoriteGenres,
            favoriteArtists = payload.favoriteArtists
        )

        // 5. Remap recent searches localRecordingIds and merge
        val remappedRecent = payload.recentSearches.map { item ->
            val lid = item.localRecordingId
            if (lid != null && idMap.containsKey(lid)) {
                item.copy(localRecordingId = idMap[lid])
            } else {
                item
            }
        }
        userPreferencesRepository.mergeSyncedRecentSearches(remappedRecent)

        // 6. Deduplicate & insert listening history, and apply exact Mobile Home feed & Spotify content if available
        if (payload.listeningHistory.isNotEmpty()) {
            val existing = listeningHistoryDao.getRecentHistorySync(500)
            val existingKeys = existing.map { "${it.timestamp}|${it.title}|${it.eventType}" }.toSet()
            val freshHistory = payload.listeningHistory.filter {
                !existingKeys.contains("${it.timestamp}|${it.title}|${it.eventType}")
            }
            if (freshHistory.isNotEmpty()) {
                listeningHistoryDao.insertAll(freshHistory)
            }
        }
        payload.spotifyHomeContent?.let { hc ->
            _syncedSpotifyHomeContent.value = hc
        }
        if (payload.homeFeed != null) {
            recommendationService.refreshProfile()
            recommendationService.applySyncedHomeFeed(payload.homeFeed)
        } else {
            recommendationService.reloadProfileAfterImport()
        }

        val now = System.currentTimeMillis()
        userPreferencesRepository.saveTvPairConfig(
            config.copy(
                deviceName = payload.deviceName.ifBlank { config.deviceName },
                lastSyncTimestampMs = now
            )
        )

        _syncState.value = TvSyncUiState.Connected(
            deviceName = payload.deviceName.ifBlank { config.deviceName },
            pairCode = config.pairCode,
            syncedSongsCount = payload.recordings.size,
            syncedPlaylistsCount = payload.playlists.size + payload.importedAlbums.size,
            lastSyncMs = now
        )
        Log.i(TAG, "Successfully synced ${payload.recordings.size} songs, ${payload.playlists.size} playlists, ${payload.importedAlbums.size} albums from ${payload.deviceName}")
        true
    }

    private suspend fun discoverMobileByCode(
        code: String,
        manualHostIp: String?
    ): DiscoveredMobileHost? = coroutineScope {
        if (!manualHostIp.isNullOrBlank()) {
            for (port in SyncProtocol.HTTP_PORT_START..SyncProtocol.HTTP_PORT_END) {
                val res = probeHostHttp(manualHostIp, port, code)
                if (res != null) return@coroutineScope res
            }
            return@coroutineScope null
        }

        // 1. Try fast UDP Broadcast discovery first
        val udpResult = tryUdpDiscovery(code)
        if (udpResult != null) return@coroutineScope udpResult

        // 2. Fallback: Fast parallel TCP subnet scan on the TV's local Wi-Fi /24 network
        val myIp = SyncProtocol.getLocalIpv4Address() ?: return@coroutineScope null
        val prefix = myIp.substringBeforeLast(".")
        val candidateIps = (1..254).map { "$prefix.$it" }.filter { it != myIp }

        for (chunk in candidateIps.chunked(32)) {
            val hits = chunk.map { ip ->
                async(Dispatchers.IO) {
                    if (isTcpPortOpen(ip, SyncProtocol.HTTP_PORT_START, 220)) {
                        probeHostHttp(ip, SyncProtocol.HTTP_PORT_START, code)
                    } else null
                }
            }.awaitAll().filterNotNull()

            if (hits.isNotEmpty()) {
                return@coroutineScope hits.first()
            }
        }
        null
    }

    private fun tryUdpDiscovery(code: String): DiscoveredMobileHost? {
        var ds: DatagramSocket? = null
        return try {
            ds = DatagramSocket().apply {
                broadcast = true
                soTimeout = 1100
            }
            val payload = "${SyncProtocol.UDP_DISCOVERY_PREFIX}$code".toByteArray(Charsets.UTF_8)

            // Send to global broadcast and local subnet broadcast
            val broadcastTargets = mutableSetOf("255.255.255.255")
            SyncProtocol.getLocalIpv4Address()?.let { ip ->
                broadcastTargets.add("${ip.substringBeforeLast(".")}.255")
            }

            for (target in broadcastTargets) {
                try {
                    val addr = InetAddress.getByName(target)
                    ds.send(DatagramPacket(payload, payload.size, addr, SyncProtocol.UDP_DISCOVERY_PORT))
                } catch (_: Exception) {}
            }

            val buf = ByteArray(1024)
            val replyPacket = DatagramPacket(buf, buf.size)
            ds.receive(replyPacket)
            val msg = String(replyPacket.data, 0, replyPacket.length, Charsets.UTF_8).trim()
            if (msg.startsWith(SyncProtocol.UDP_RESPONSE_PREFIX)) {
                val parts = msg.removePrefix(SyncProtocol.UDP_RESPONSE_PREFIX).split("|")
                if (parts.size >= 4) {
                    val host = parts[0].trim()
                    val port = parts[1].trim().toIntOrNull() ?: SyncProtocol.HTTP_PORT_START
                    val token = parts[2].trim()
                    val deviceName = parts[3].trim()
                    if (host.isNotBlank() && token.isNotBlank()) {
                        return DiscoveredMobileHost(host, port, token, deviceName)
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        } finally {
            try { ds?.close() } catch (_: Exception) {}
        }
    }

    private fun isTcpPortOpen(ip: String, port: Int, timeoutMs: Int): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun probeHostHttp(ip: String, port: Int, code: String): DiscoveredMobileHost? {
        return try {
            val encodedTv = URLEncoder.encode(tvDisplayName, "UTF-8")
            val url = URL("http://$ip:$port/ping?code=${URLEncoder.encode(code, "UTF-8")}&tvName=$encodedTv")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 900
                readTimeout = 1500
                requestMethod = "GET"
            }
            if (conn.responseCode == 200) {
                val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
                conn.disconnect()
                val json = JSONObject(body)
                if (json.optBoolean("ok", false)) {
                    DiscoveredMobileHost(
                        host = ip,
                        port = json.optInt("port", port),
                        token = json.optString("token", ""),
                        deviceName = json.optString("deviceName", "Mobile Recordify")
                    )
                } else null
            } else {
                conn.disconnect()
                null
            }
        } catch (_: Exception) {
            null
        }
    }
}
