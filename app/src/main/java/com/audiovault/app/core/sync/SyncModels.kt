package com.audiovault.app.core.sync

import com.audiovault.app.core.online.OnlineAlbumModel
import com.audiovault.app.core.online.OnlineSongModel
import com.audiovault.app.data.local.entity.ListeningHistoryEntity
import com.audiovault.app.data.local.entity.RecordingEntity
import com.audiovault.app.data.repository.RecentlyPlayedSearchItem
import com.audiovault.app.data.repository.UserPlaylist
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface

object SyncProtocol {
    const val HTTP_PORT_START = 47474
    const val HTTP_PORT_END = 47479
    const val UDP_DISCOVERY_PORT = 47475
    const val UDP_DISCOVERY_PREFIX = "RECORDIFY_TV_DISCOVER:"
    const val UDP_RESPONSE_PREFIX = "RECORDIFY_MOBILE_HERE:"
    const val SYNCED_MOBILE_SOURCE = "com.audiovault.synced_mobile"

    fun getLocalIpv4Address(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            val candidates = mutableListOf<Pair<Int, String>>()
            for (intf in interfaces) {
                if (!intf.isUp || intf.isLoopback) continue
                val name = intf.name.lowercase()
                val addrs = intf.inetAddresses?.toList().orEmpty()
                for (addr in addrs) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        val priority = when {
                            name.startsWith("wlan") -> 0
                            name.startsWith("ap") || name.startsWith("swlan") -> 1
                            name.startsWith("eth") -> 2
                            else -> 3
                        }
                        candidates.add(priority to ip)
                    }
                }
            }
            candidates.minByOrNull { it.first }?.second
        } catch (_: Exception) {
            null
        }
    }
}

data class MobileSyncPayload(
    val deviceName: String,
    val pairCode: String,
    val timestamp: Long,
    val userName: String,
    val countryCode: String,
    val countryName: String,
    val primaryLanguage: String,
    val preferredLanguages: Set<String>,
    val favoriteGenres: Set<String>,
    val favoriteArtists: Set<String>,
    val recordings: List<RecordingEntity>,
    val playlists: List<UserPlaylist>,
    val likedSongIds: Set<Long>,
    val savedArtists: Set<String>,
    val manualArtists: Set<String>,
    val importedAlbums: List<OnlineAlbumModel>,
    val recentSearches: List<RecentlyPlayedSearchItem>,
    val listeningHistory: List<ListeningHistoryEntity>
) {
    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("deviceName", deviceName)
            put("pairCode", pairCode)
            put("timestamp", timestamp)
            put("userName", userName)
            put("countryCode", countryCode)
            put("countryName", countryName)
            put("primaryLanguage", primaryLanguage)
            put("preferredLanguages", JSONArray(preferredLanguages.toList()))
            put("favoriteGenres", JSONArray(favoriteGenres.toList()))
            put("favoriteArtists", JSONArray(favoriteArtists.toList()))

            put("recordings", JSONArray().apply {
                recordings.forEach { r ->
                    put(JSONObject().apply {
                        put("id", r.id)
                        put("fileName", r.fileName)
                        put("filePath", r.filePath)
                        put("title", r.title)
                        put("artist", r.artist ?: "")
                        put("album", r.album ?: "")
                        put("lyrics", r.lyrics ?: "")
                        put("albumArtPath", r.albumArtPath ?: "")
                        put("createdAt", r.createdAt)
                        put("durationMs", r.durationMs)
                        put("fileSizeBytes", r.fileSizeBytes)
                        put("bitrateKbps", r.bitrateKbps)
                        put("mimeType", r.mimeType)
                        put("isIdentifiedSong", r.isIdentifiedSong)
                    })
                }
            })

            put("playlists", JSONArray().apply {
                playlists.forEach { p ->
                    put(JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("createdAt", p.createdAt)
                        put("songIds", JSONArray(p.songIds))
                    })
                }
            })

            put("likedSongIds", JSONArray(likedSongIds.toList()))
            put("savedArtists", JSONArray(savedArtists.toList()))
            put("manualArtists", JSONArray(manualArtists.toList()))

            put("importedAlbums", JSONArray().apply {
                importedAlbums.forEach { a ->
                    put(JSONObject().apply {
                        put("id", a.id)
                        put("title", a.title)
                        put("artist", a.artist ?: "")
                        put("coverArtUrl", a.coverArtUrl ?: "")
                        put("year", a.year ?: "")
                        put("type", a.type)
                        put("source", a.source)
                        put("primaryArtists", a.primaryArtists ?: "")
                        put("songs", JSONArray().apply {
                            a.songs.forEach { s ->
                                put(JSONObject().apply {
                                    put("id", s.id)
                                    put("title", s.title)
                                    put("artist", s.artist)
                                    put("album", s.album ?: "")
                                    put("durationMs", s.durationMs)
                                    put("streamUrl", s.streamUrl)
                                    put("highResArtUrl", s.highResArtUrl ?: "")
                                    put("bitrate", s.bitrate)
                                    put("source", s.source)
                                    put("youtubeVideoId", s.youtubeVideoId ?: "")
                                    put("lyrics", s.lyrics ?: "")
                                })
                            }
                        })
                    })
                }
            })

            put("recentSearches", JSONArray().apply {
                recentSearches.forEach { it ->
                    put(JSONObject().apply {
                        put("id", it.id)
                        put("title", it.title)
                        put("artist", it.artist)
                        put("art", it.albumArtPath ?: "")
                        put("online", it.isOnline)
                        put("stream", it.streamUrl ?: "")
                        put("ytId", it.youtubeVideoId ?: "")
                        it.localRecordingId?.let { lid -> put("localId", lid) }
                        put("isAlbum", it.isAlbum)
                        put("albumId", it.albumId ?: "")
                        put("ts", it.timestamp)
                    })
                }
            })

            put("listeningHistory", JSONArray().apply {
                listeningHistory.forEach { h ->
                    put(JSONObject().apply {
                        put("songId", h.songId)
                        put("title", h.title)
                        put("artist", h.artist)
                        put("album", h.album ?: "")
                        put("albumArtPath", h.albumArtPath ?: "")
                        put("streamUrl", h.streamUrl ?: "")
                        put("eventType", h.eventType)
                        put("eventWeight", h.eventWeight.toDouble())
                        put("durationPlayedMs", h.durationPlayedMs)
                        put("songDurationMs", h.songDurationMs)
                        put("completionPercentage", h.completionPercentage.toDouble())
                        put("timestamp", h.timestamp)
                        put("sessionId", h.sessionId)
                        put("isOnline", h.isOnline)
                        put("genre", h.genre ?: "")
                        put("language", h.language ?: "")
                    })
                }
            })
        }
    }

    companion object {
        private fun JSONArray?.toStringSet(): Set<String> {
            if (this == null) return emptySet()
            val out = mutableSetOf<String>()
            for (i in 0 until length()) {
                val s = optString(i, "")
                if (s.isNotBlank()) out.add(s)
            }
            return out
        }

        fun fromJson(root: JSONObject): MobileSyncPayload {
            val recordingsArr = root.optJSONArray("recordings") ?: JSONArray()
            val recordings = mutableListOf<RecordingEntity>()
            for (i in 0 until recordingsArr.length()) {
                val o = recordingsArr.optJSONObject(i) ?: continue
                val title = o.optString("title", "")
                if (title.isBlank()) continue
                recordings.add(
                    RecordingEntity(
                        id = o.optLong("id", 0L),
                        fileName = o.optString("fileName", "$title.m4a"),
                        filePath = o.optString("filePath", ""),
                        title = title,
                        artist = o.optString("artist", "").takeIf { it.isNotBlank() },
                        album = o.optString("album", "").takeIf { it.isNotBlank() },
                        lyrics = o.optString("lyrics", "").takeIf { it.isNotBlank() },
                        albumArtPath = o.optString("albumArtPath", "").takeIf { it.isNotBlank() },
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        durationMs = o.optLong("durationMs", 0L),
                        fileSizeBytes = o.optLong("fileSizeBytes", 0L),
                        bitrateKbps = o.optInt("bitrateKbps", 256),
                        mimeType = o.optString("mimeType", "audio/mp4"),
                        sourcePackage = SyncProtocol.SYNCED_MOBILE_SOURCE,
                        isIdentifiedSong = o.optBoolean("isIdentifiedSong", true),
                        isProcessing = false
                    )
                )
            }

            val playlistsArr = root.optJSONArray("playlists") ?: JSONArray()
            val playlists = mutableListOf<UserPlaylist>()
            for (i in 0 until playlistsArr.length()) {
                val pObj = playlistsArr.optJSONObject(i) ?: continue
                val pid = pObj.optString("id", "")
                val pname = pObj.optString("name", "")
                if (pid.isBlank() || pname.isBlank()) continue
                val sArr = pObj.optJSONArray("songIds") ?: JSONArray()
                val songIds = mutableListOf<Long>()
                for (j in 0 until sArr.length()) {
                    songIds.add(sArr.optLong(j))
                }
                playlists.add(
                    UserPlaylist(
                        id = pid,
                        name = pname,
                        songIds = songIds,
                        createdAt = pObj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }

            val likedArr = root.optJSONArray("likedSongIds") ?: JSONArray()
            val likedIds = mutableSetOf<Long>()
            for (i in 0 until likedArr.length()) {
                likedIds.add(likedArr.optLong(i))
            }

            val albumsArr = root.optJSONArray("importedAlbums") ?: JSONArray()
            val importedAlbums = mutableListOf<OnlineAlbumModel>()
            for (i in 0 until albumsArr.length()) {
                val aObj = albumsArr.optJSONObject(i) ?: continue
                val aid = aObj.optString("id", "")
                val title = aObj.optString("title", "")
                if (aid.isBlank() || title.isBlank()) continue
                val sArr = aObj.optJSONArray("songs") ?: JSONArray()
                val songs = mutableListOf<OnlineSongModel>()
                for (j in 0 until sArr.length()) {
                    val sObj = sArr.optJSONObject(j) ?: continue
                    val sTitle = sObj.optString("title", "")
                    if (sTitle.isBlank()) continue
                    songs.add(
                        OnlineSongModel(
                            id = sObj.optString("id", "sync_${aid}_$j"),
                            title = sTitle,
                            artist = sObj.optString("artist", "Various Artists"),
                            album = sObj.optString("album", title).takeIf { it.isNotBlank() },
                            durationMs = sObj.optLong("durationMs", 0L),
                            streamUrl = sObj.optString("streamUrl", ""),
                            highResArtUrl = sObj.optString("highResArtUrl", "").takeIf { it.isNotBlank() },
                            bitrate = sObj.optString("bitrate", "320kbps"),
                            source = sObj.optString("source", "imported"),
                            youtubeVideoId = sObj.optString("youtubeVideoId", "").takeIf { it.isNotBlank() },
                            lyrics = sObj.optString("lyrics", "").takeIf { it.isNotBlank() }
                        )
                    )
                }
                importedAlbums.add(
                    OnlineAlbumModel(
                        id = aid,
                        title = title,
                        artist = aObj.optString("artist", "").takeIf { it.isNotBlank() },
                        coverArtUrl = aObj.optString("coverArtUrl", "").takeIf { it.isNotBlank() },
                        songCount = songs.size,
                        songs = songs,
                        year = aObj.optString("year", "").takeIf { it.isNotBlank() },
                        type = aObj.optString("type", "Album"),
                        source = aObj.optString("source", "imported"),
                        primaryArtists = aObj.optString("primaryArtists", "").takeIf { it.isNotBlank() }
                    )
                )
            }

            val recentArr = root.optJSONArray("recentSearches") ?: JSONArray()
            val recentSearches = mutableListOf<RecentlyPlayedSearchItem>()
            for (i in 0 until recentArr.length()) {
                val rObj = recentArr.optJSONObject(i) ?: continue
                val id = rObj.optString("id", "")
                val title = rObj.optString("title", "")
                if (id.isBlank() || title.isBlank()) continue
                recentSearches.add(
                    RecentlyPlayedSearchItem(
                        id = id,
                        title = title,
                        artist = rObj.optString("artist", ""),
                        albumArtPath = rObj.optString("art", "").takeIf { it.isNotBlank() },
                        isOnline = rObj.optBoolean("online", false),
                        streamUrl = rObj.optString("stream", "").takeIf { it.isNotBlank() },
                        youtubeVideoId = rObj.optString("ytId", "").takeIf { it.isNotBlank() },
                        localRecordingId = if (rObj.has("localId")) rObj.optLong("localId") else null,
                        isAlbum = rObj.optBoolean("isAlbum", false),
                        albumId = rObj.optString("albumId", "").takeIf { it.isNotBlank() },
                        timestamp = rObj.optLong("ts", System.currentTimeMillis())
                    )
                )
            }

            val histArr = root.optJSONArray("listeningHistory") ?: JSONArray()
            val listeningHistory = mutableListOf<ListeningHistoryEntity>()
            for (i in 0 until histArr.length()) {
                val hObj = histArr.optJSONObject(i) ?: continue
                val songId = hObj.optString("songId", "")
                val title = hObj.optString("title", "")
                if (title.isBlank()) continue
                listeningHistory.add(
                    ListeningHistoryEntity(
                        songId = songId,
                        title = title,
                        artist = hObj.optString("artist", ""),
                        album = hObj.optString("album", "").takeIf { it.isNotBlank() },
                        albumArtPath = hObj.optString("albumArtPath", "").takeIf { it.isNotBlank() },
                        streamUrl = hObj.optString("streamUrl", "").takeIf { it.isNotBlank() },
                        eventType = hObj.optString("eventType", "PLAY_COMPLETED"),
                        eventWeight = hObj.optDouble("eventWeight", 1.0).toFloat(),
                        durationPlayedMs = hObj.optLong("durationPlayedMs", 0L),
                        songDurationMs = hObj.optLong("songDurationMs", 0L),
                        completionPercentage = hObj.optDouble("completionPercentage", 0.0).toFloat(),
                        timestamp = hObj.optLong("timestamp", System.currentTimeMillis()),
                        sessionId = hObj.optString("sessionId", "mobile_sync"),
                        isOnline = hObj.optBoolean("isOnline", true),
                        genre = hObj.optString("genre", "").takeIf { it.isNotBlank() },
                        language = hObj.optString("language", "").takeIf { it.isNotBlank() }
                    )
                )
            }

            return MobileSyncPayload(
                deviceName = root.optString("deviceName", "Mobile Recordify"),
                pairCode = root.optString("pairCode", ""),
                timestamp = root.optLong("timestamp", System.currentTimeMillis()),
                userName = root.optString("userName", ""),
                countryCode = root.optString("countryCode", "IN"),
                countryName = root.optString("countryName", "India"),
                primaryLanguage = root.optString("primaryLanguage", "Hindi"),
                preferredLanguages = root.optJSONArray("preferredLanguages").toStringSet(),
                favoriteGenres = root.optJSONArray("favoriteGenres").toStringSet(),
                favoriteArtists = root.optJSONArray("favoriteArtists").toStringSet(),
                recordings = recordings,
                playlists = playlists,
                likedSongIds = likedIds,
                savedArtists = root.optJSONArray("savedArtists").toStringSet(),
                manualArtists = root.optJSONArray("manualArtists").toStringSet(),
                importedAlbums = importedAlbums,
                recentSearches = recentSearches,
                listeningHistory = listeningHistory
            )
        }
    }
}
