package com.audiovault.app.core.sync

import android.content.Context
import android.os.Build
import android.util.Log
import com.audiovault.app.data.local.dao.ListeningHistoryDao
import com.audiovault.app.data.repository.ImportedAlbumRepository
import com.audiovault.app.data.repository.PlaylistRepository
import com.audiovault.app.data.repository.RecordingRepository
import com.audiovault.app.data.repository.UserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.RandomAccessFile
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder

data class MobileSyncServerState(
    val isEnabled: Boolean = true,
    val isRunning: Boolean = false,
    val pairCode: String = "",
    val localIp: String? = null,
    val port: Int = SyncProtocol.HTTP_PORT_START,
    val connectedTvName: String? = null,
    val lastSyncTimestampMs: Long = 0L,
    val syncedSongCount: Int = 0,
    val errorMessage: String? = null
)

class MobileSyncServer(
    private val context: Context,
    private val recordingRepository: RecordingRepository,
    private val playlistRepository: PlaylistRepository,
    private val importedAlbumRepository: ImportedAlbumRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val listeningHistoryDao: ListeningHistoryDao,
    private val recommendationService: com.audiovault.app.core.recommendation.RecommendationService? = null
) {
    companion object {
        private const val TAG = "Recordify/MobileSync"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(MobileSyncServerState())
    val state: StateFlow<MobileSyncServerState> = _state.asStateFlow()

    @Volatile
    private var currentCode: String = ""
    @Volatile
    private var currentToken: String = ""
    @Volatile
    private var activePort: Int = SyncProtocol.HTTP_PORT_START

    private var serverSocket: ServerSocket? = null
    private var udpSocket: DatagramSocket? = null
    private var httpAcceptJob: Job? = null
    private var udpListenJob: Job? = null

    fun ensureStartedIfEnabled() {
        scope.launch {
            val enabled = userPreferencesRepository.tvSyncHostEnabledFlow.first()
            val (code, token) = userPreferencesRepository.getOrCreateMobilePairCredentials()
            currentCode = code
            currentToken = token
            val ip = SyncProtocol.getLocalIpv4Address()
            _state.update {
                it.copy(
                    isEnabled = enabled,
                    pairCode = code,
                    localIp = ip
                )
            }
            if (enabled) {
                startServersInternal()
            } else {
                stopServersInternal()
            }
        }
    }

    fun setHostEnabled(enabled: Boolean) {
        scope.launch {
            userPreferencesRepository.setTvSyncHostEnabled(enabled)
            _state.update { it.copy(isEnabled = enabled) }
            if (enabled) {
                val (code, token) = userPreferencesRepository.getOrCreateMobilePairCredentials()
                currentCode = code
                currentToken = token
                _state.update { it.copy(pairCode = code, localIp = SyncProtocol.getLocalIpv4Address()) }
                startServersInternal()
            } else {
                stopServersInternal()
            }
        }
    }

    fun regenerateCode() {
        scope.launch {
            val (code, token) = userPreferencesRepository.regenerateMobilePairCredentials()
            currentCode = code
            currentToken = token
            _state.update {
                it.copy(
                    pairCode = code,
                    connectedTvName = null,
                    localIp = SyncProtocol.getLocalIpv4Address()
                )
            }
        }
    }

    fun refreshNetworkInfo() {
        _state.update { it.copy(localIp = SyncProtocol.getLocalIpv4Address()) }
    }

    private fun startServersInternal() {
        if (serverSocket != null && serverSocket?.isClosed == false) {
            _state.update { it.copy(isRunning = true, localIp = SyncProtocol.getLocalIpv4Address(), port = activePort) }
            return
        }

        // 1. Start HTTP Server
        var boundSocket: ServerSocket? = null
        for (port in SyncProtocol.HTTP_PORT_START..SyncProtocol.HTTP_PORT_END) {
            try {
                boundSocket = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(port))
                }
                activePort = port
                break
            } catch (_: Exception) {
                // Try next port
            }
        }

        if (boundSocket == null) {
            _state.update {
                it.copy(isRunning = false, errorMessage = "Unable to bind local sync port")
            }
            return
        }

        serverSocket = boundSocket
        val ip = SyncProtocol.getLocalIpv4Address()
        _state.update {
            it.copy(
                isRunning = true,
                localIp = ip,
                port = activePort,
                errorMessage = null
            )
        }
        Log.i(TAG, "Mobile Sync HTTP server started on $ip:$activePort (code=$currentCode)")

        httpAcceptJob?.cancel()
        httpAcceptJob = scope.launch {
            while (isActive && serverSocket?.isClosed == false) {
                try {
                    val client = serverSocket?.accept() ?: break
                    launch(Dispatchers.IO) {
                        handleHttpClient(client)
                    }
                } catch (_: Exception) {
                    if (serverSocket?.isClosed == true) break
                }
            }
        }

        // 2. Start UDP Discovery Responder
        udpListenJob?.cancel()
        udpListenJob = scope.launch {
            try {
                udpSocket?.close()
                val ds = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(SyncProtocol.UDP_DISCOVERY_PORT))
                }
                udpSocket = ds
                val buffer = ByteArray(1024)
                while (isActive && !ds.isClosed) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    ds.receive(packet)
                    val msg = String(packet.data, 0, packet.length, Charsets.UTF_8).trim()
                    if (msg.startsWith(SyncProtocol.UDP_DISCOVERY_PREFIX)) {
                        val requestedCode = msg.removePrefix(SyncProtocol.UDP_DISCOVERY_PREFIX).trim()
                        if (requestedCode == currentCode && currentCode.isNotBlank()) {
                            val myIp = SyncProtocol.getLocalIpv4Address() ?: continue
                            val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
                            val reply = "${SyncProtocol.UDP_RESPONSE_PREFIX}$myIp|$activePort|$currentToken|$deviceName"
                            val replyBytes = reply.toByteArray(Charsets.UTF_8)
                            val replyPacket = DatagramPacket(
                                replyBytes,
                                replyBytes.size,
                                packet.address,
                                packet.port
                            )
                            ds.send(replyPacket)
                            Log.i(TAG, "Responded to TV UDP discovery from ${packet.address.hostAddress}")
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "UDP discovery listener stopped: ${e.message}")
            }
        }
    }

    private fun stopServersInternal() {
        httpAcceptJob?.cancel()
        udpListenJob?.cancel()
        try { serverSocket?.close() } catch (_: Exception) {}
        try { udpSocket?.close() } catch (_: Exception) {}
        serverSocket = null
        udpSocket = null
        _state.update { it.copy(isRunning = false) }
    }

    private suspend fun handleHttpClient(socket: Socket) {
        socket.use { client ->
            client.soTimeout = 15000
            val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return

            val method = parts[0].uppercase()
            val fullTarget = parts[1]
            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val k = line.substring(0, colon).trim().lowercase()
                    val v = line.substring(colon + 1).trim()
                    headers[k] = v
                }
            }

            if (method != "GET" && method != "HEAD") {
                sendTextResponse(client, 405, "Method Not Allowed", "text/plain", "Method Not Allowed")
                return
            }

            val path = fullTarget.substringBefore("?")
            val queryParams = parseQueryParams(fullTarget.substringAfter("?", ""))
            val out = BufferedOutputStream(client.getOutputStream())

            when {
                path == "/ping" -> {
                    val code = queryParams["code"].orEmpty().trim()
                    val tvName = queryParams["tvName"].orEmpty().ifBlank { "Recordify TV" }
                    if (code.isNotBlank() && code == currentCode) {
                        val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
                        _state.update {
                            it.copy(
                                connectedTvName = tvName,
                                lastSyncTimestampMs = System.currentTimeMillis()
                            )
                        }
                        val respJson = JSONObject().apply {
                            put("ok", true)
                            put("deviceName", deviceName)
                            put("token", currentToken)
                            put("port", activePort)
                        }
                        sendTextResponse(client, 200, "OK", "application/json", respJson.toString())
                    } else {
                        sendTextResponse(client, 403, "Forbidden", "application/json", """{"ok":false,"error":"Invalid pairing code"}""")
                    }
                }

                path == "/sync" -> {
                    val token = queryParams["token"].orEmpty()
                    if (token.isBlank() || token != currentToken) {
                        sendTextResponse(client, 401, "Unauthorized", "application/json", """{"error":"Unauthorized"}""")
                        return
                    }
                    val tvName = queryParams["tvName"].orEmpty().ifBlank { _state.value.connectedTvName ?: "Recordify TV" }
                    val requestHost = headers["host"]?.substringBefore(":")?.takeIf { it.isNotBlank() }
                        ?: SyncProtocol.getLocalIpv4Address()
                        ?: "127.0.0.1"

                    val payload = buildSyncPayload(requestHost, activePort, currentToken)
                    _state.update {
                        it.copy(
                            connectedTvName = tvName,
                            lastSyncTimestampMs = System.currentTimeMillis(),
                            syncedSongCount = payload.recordings.size
                        )
                    }
                    sendTextResponse(client, 200, "OK", "application/json; charset=utf-8", payload.toJson().toString())
                }

                path.startsWith("/audio/") -> {
                    val token = queryParams["token"].orEmpty()
                    if (token.isBlank() || token != currentToken) {
                        sendTextResponse(client, 401, "Unauthorized", "text/plain", "Unauthorized")
                        return
                    }
                    val recId = path.removePrefix("/audio/").toLongOrNull()
                    val recording = recId?.let { recordingRepository.getRecordingById(it) }
                    val file = recording?.filePath?.let { File(it) }
                    if (recording == null || file == null || !file.exists() || !file.isFile) {
                        sendTextResponse(client, 404, "Not Found", "text/plain", "Audio not found")
                        return
                    }
                    val mime = if (file.extension.equals("mp3", ignoreCase = true)) "audio/mpeg" else "audio/mp4"
                    streamFileWithRange(out, file, mime, headers["range"], isHead = (method == "HEAD"))
                }

                path.startsWith("/art/") -> {
                    val token = queryParams["token"].orEmpty()
                    if (token.isBlank() || token != currentToken) {
                        sendTextResponse(client, 401, "Unauthorized", "text/plain", "Unauthorized")
                        return
                    }
                    val recId = path.removePrefix("/art/").toLongOrNull()
                    val recording = recId?.let { recordingRepository.getRecordingById(it) }
                    val rawArt = recording?.albumArtPath?.removePrefix("file://")
                    val artFile = rawArt?.let { File(it) }
                    if (artFile == null || !artFile.exists() || !artFile.isFile) {
                        sendTextResponse(client, 404, "Not Found", "text/plain", "Art not found")
                        return
                    }
                    val mime = if (artFile.extension.equals("png", ignoreCase = true)) "image/png" else "image/jpeg"
                    streamFileWithRange(out, artFile, mime, headers["range"], isHead = (method == "HEAD"))
                }

                else -> {
                    sendTextResponse(client, 404, "Not Found", "text/plain", "Not Found")
                }
            }
        }
    }

    private suspend fun buildSyncPayload(hostIp: String, port: Int, token: String): MobileSyncPayload {
        val baseUrl = "http://$hostIp:$port"
        val userName = userPreferencesRepository.userNameFlow.first()
        val settings = userPreferencesRepository.userSettingsFlow.first()
        val rawRecordings = recordingRepository.getAllRecordings()
        val playlists = playlistRepository.playlists.value
        val likedIds = playlistRepository.likedSongIds.value
        val savedArtists = playlistRepository.savedArtists.value
        val manualArtists = playlistRepository.manualArtists.value
        val importedAlbums = importedAlbumRepository.importedAlbums.value
        val recentSearches = userPreferencesRepository.getRecentSearchItemsSnapshot()
        val history = listeningHistoryDao.getRecentHistorySync(300)

        val localIdToAudioUrl = mutableMapOf<Long, String>()
        val localIdToArtUrl = mutableMapOf<Long, String>()

        val exportedRecordings = rawRecordings.mapNotNull { rec ->
            val path = rec.filePath
            val isHttp = path.startsWith("http://") || path.startsWith("https://")
            val isLocalFile = !isHttp && path.isNotBlank() && File(path).exists()
            if (!isHttp && !isLocalFile) return@mapNotNull null

            val exportedFilePath = if (isLocalFile) {
                "$baseUrl/audio/${rec.id}?token=$token".also { localIdToAudioUrl[rec.id] = it }
            } else {
                path
            }

            val rawArt = rec.albumArtPath.orEmpty()
            val exportedArtPath = when {
                rawArt.startsWith("http://") || rawArt.startsWith("https://") -> rawArt
                rawArt.isNotBlank() && File(rawArt.removePrefix("file://")).exists() -> {
                    "$baseUrl/art/${rec.id}?token=$token".also { localIdToArtUrl[rec.id] = it }
                }
                else -> null
            }

            rec.copy(
                filePath = exportedFilePath,
                albumArtPath = exportedArtPath
            )
        }

        val exportedRecent = recentSearches.map { item ->
            val lid = item.localRecordingId
            if (lid != null && localIdToAudioUrl.containsKey(lid)) {
                item.copy(
                    streamUrl = localIdToAudioUrl[lid],
                    albumArtPath = localIdToArtUrl[lid] ?: item.albumArtPath,
                    isOnline = true
                )
            } else {
                val rawArt = item.albumArtPath.orEmpty()
                val safeArt = if (rawArt.startsWith("http://") || rawArt.startsWith("https://")) rawArt else null
                item.copy(albumArtPath = safeArt)
            }
        }

        val liveSpotifyHome = com.audiovault.app.core.plugin.PluginRegistry.getInstantSpotifyHomeCache(context)
        val currentHomeFeed = recommendationService?.homeFeed?.value

        return MobileSyncPayload(
            deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Mobile Recordify" },
            pairCode = currentCode,
            timestamp = System.currentTimeMillis(),
            userName = userName,
            countryCode = settings.userCountryCode,
            countryName = settings.userCountryName,
            primaryLanguage = settings.primaryLanguage,
            preferredLanguages = settings.preferredLanguages,
            favoriteGenres = settings.favoriteGenres,
            favoriteArtists = settings.favoriteArtists,
            recordings = exportedRecordings,
            playlists = playlists,
            likedSongIds = likedIds,
            savedArtists = savedArtists,
            manualArtists = manualArtists,
            importedAlbums = importedAlbums,
            recentSearches = exportedRecent,
            listeningHistory = history,
            homeFeed = currentHomeFeed,
            spotifyHomeContent = liveSpotifyHome
        )
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val map = mutableMapOf<String, String>()
        for (pair in query.split("&")) {
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                map[k] = v
            }
        }
        return map
    }

    private fun sendTextResponse(
        socket: Socket,
        code: Int,
        reason: String,
        contentType: String,
        body: String
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n")
            append("\r\n")
        }.toByteArray(Charsets.UTF_8)

        val out = BufferedOutputStream(socket.getOutputStream())
        out.write(header)
        out.write(bytes)
        out.flush()
    }

    private fun streamFileWithRange(
        out: BufferedOutputStream,
        file: File,
        mimeType: String,
        rangeHeader: String?,
        isHead: Boolean
    ) {
        val totalLength = file.length()
        if (totalLength <= 0L) return

        var start = 0L
        var end = totalLength - 1L
        var isPartial = false

        if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=")) {
            val spec = rangeHeader.removePrefix("bytes=").substringBefore(",").trim()
            val dash = spec.indexOf('-')
            if (dash >= 0) {
                val startPart = spec.substring(0, dash).trim()
                val endPart = spec.substring(dash + 1).trim()
                if (startPart.isNotEmpty()) {
                    start = startPart.toLongOrNull()?.coerceIn(0L, totalLength - 1L) ?: 0L
                    end = endPart.toLongOrNull()?.coerceIn(start, totalLength - 1L) ?: (totalLength - 1L)
                    isPartial = true
                } else if (endPart.isNotEmpty()) {
                    val suffixLen = endPart.toLongOrNull() ?: 0L
                    start = (totalLength - suffixLen).coerceAtLeast(0L)
                    end = totalLength - 1L
                    isPartial = true
                }
            }
        }

        val contentLength = (end - start + 1L).coerceAtLeast(0L)
        val statusLine = if (isPartial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n"
        val header = buildString {
            append(statusLine)
            append("Content-Type: $mimeType\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Content-Length: $contentLength\r\n")
            if (isPartial) {
                append("Content-Range: bytes $start-$end/$totalLength\r\n")
            }
            append("Connection: close\r\n")
            append("\r\n")
        }.toByteArray(Charsets.UTF_8)

        out.write(header)
        if (isHead) {
            out.flush()
            return
        }

        try {
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(start)
                val buffer = ByteArray(64 * 1024)
                var remaining = contentLength
                while (remaining > 0) {
                    val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                    val read = raf.read(buffer, 0, toRead)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    remaining -= read
                }
            }
            out.flush()
        } catch (_: Exception) {
            // Client closed connection early (e.g. seek/skip)
        }
    }
}
