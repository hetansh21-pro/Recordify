package com.audiovault.app.core.sync

import com.audiovault.app.core.online.ArtistItemModel
import com.audiovault.app.core.online.OnlineAlbumModel
import com.audiovault.app.core.online.OnlineSongModel
import com.audiovault.app.core.online.RadioMixModel
import com.audiovault.app.core.online.SpotifyHomeContent
import com.audiovault.app.core.recommendation.HomeRecommendationFeed
import com.audiovault.app.core.recommendation.UserVibe
import com.audiovault.app.core.recommendation.VibeCategory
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
    val listeningHistory: List<ListeningHistoryEntity>,
    val homeFeed: HomeRecommendationFeed? = null,
    val spotifyHomeContent: SpotifyHomeContent? = null
) {
    private fun serializeSong(s: OnlineSongModel): JSONObject = JSONObject().apply {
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
        put("year", s.year ?: "")
        put("language", s.language ?: "")
    }

    private fun serializeSongList(list: List<OnlineSongModel>): JSONArray = JSONArray().apply {
        list.forEach { put(serializeSong(it)) }
    }

    private fun serializeAlbum(a: OnlineAlbumModel): JSONObject = JSONObject().apply {
        put("id", a.id)
        put("title", a.title)
        put("artist", a.artist ?: "")
        put("coverArtUrl", a.coverArtUrl ?: "")
        put("year", a.year ?: "")
        put("type", a.type)
        put("source", a.source)
        put("primaryArtists", a.primaryArtists ?: "")
        put("songCount", a.songCount)
        put("songs", serializeSongList(a.songs))
    }

    private fun serializeAlbumList(list: List<OnlineAlbumModel>): JSONArray = JSONArray().apply {
        list.forEach { put(serializeAlbum(it)) }
    }

    private fun serializeArtistList(list: List<ArtistItemModel>): JSONArray = JSONArray().apply {
        list.forEach { ar ->
            put(JSONObject().apply {
                put("id", ar.id)
                put("name", ar.name)
                put("imageUrl", ar.imageUrl)
                put("role", ar.role)
            })
        }
    }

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

            homeFeed?.let { feed ->
                put("homeFeed", JSONObject().apply {
                    put("vibeCategory", feed.userVibe.category.name)
                    put("vibeName", feed.userVibe.vibeName)
                    put("greeting", feed.userVibe.greeting)
                    put("vibeSubtitle", feed.userVibe.subtitle)
                    put("quickTiles", serializeSongList(feed.quickTiles))
                    put("heavyRotationSongs", serializeSongList(feed.heavyRotationSongs))
                    put("dailyMix1Title", feed.dailyMix1Title ?: "")
                    put("dailyMix1Subtitle", feed.dailyMix1Subtitle ?: "")
                    put("dailyMix1Songs", serializeSongList(feed.dailyMix1Songs))
                    put("dailyMix2Title", feed.dailyMix2Title ?: "")
                    put("dailyMix2Subtitle", feed.dailyMix2Subtitle ?: "")
                    put("dailyMix2Songs", serializeSongList(feed.dailyMix2Songs))
                    put("topArtists", serializeArtistList(feed.topArtists))
                    put("topAlbums", serializeAlbumList(feed.topAlbums))
                    put("madeForYou", serializeSongList(feed.madeForYou))
                    put("becauseYouListenedToTitle", feed.becauseYouListenedToTitle ?: "")
                    put("becauseYouListenedTo", serializeSongList(feed.becauseYouListenedTo))
                    put("vibeRecommendations", serializeSongList(feed.vibeRecommendations))
                    put("freshForYou", serializeSongList(feed.freshForYou))
                    put("trendingNow", serializeSongList(feed.trendingNow))
                    put("trendingInCountryTitle", feed.trendingInCountryTitle ?: "")
                    put("trendingInCountrySongs", serializeSongList(feed.trendingInCountrySongs))
                    put("languageMixTitle", feed.languageMixTitle ?: "")
                    put("languageMixSubtitle", feed.languageMixSubtitle ?: "")
                    put("languageMixSongs", serializeSongList(feed.languageMixSongs))
                    put("chillMixSongs", serializeSongList(feed.chillMixSongs))
                    put("romanticMixSongs", serializeSongList(feed.romanticMixSongs))
                    put("newReleases", serializeSongList(feed.newReleases))
                })
            }

            spotifyHomeContent?.let { hc ->
                put("spotifyHomeContent", JSONObject().apply {
                    put("recommendedToday", serializeAlbumList(hc.recommendedToday))
                    put("popularAlbumsAndSingles", serializeAlbumList(hc.popularAlbumsAndSingles))
                    put("favouriteArtists", serializeArtistList(hc.favouriteArtists))
                    put("latestReleases", serializeSongList(hc.latestReleases))
                    put("trendingSoundtracks", serializeAlbumList(hc.trendingSoundtracks))
                    put("popularRadios", JSONArray().apply {
                        hc.popularRadios.forEach { rad ->
                            put(JSONObject().apply {
                                put("id", rad.id)
                                put("title", rad.title)
                                put("subtitle", rad.subtitle)
                                put("artists", rad.artists)
                                put("bgHexColor", rad.bgHexColor)
                                put("artistImages", JSONArray(rad.artistImages))
                            })
                        }
                    })
                })
            }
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

        private fun parseSongs(arr: JSONArray?): List<OnlineSongModel> {
            if (arr == null) return emptyList()
            val list = mutableListOf<OnlineSongModel>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val title = o.optString("title", "")
                if (title.isBlank()) continue
                list.add(
                    OnlineSongModel(
                        id = o.optString("id", "sync_$i"),
                        title = title,
                        artist = o.optString("artist", "Various Artists"),
                        album = o.optString("album", "").takeIf { it.isNotBlank() },
                        durationMs = o.optLong("durationMs", 0L),
                        streamUrl = o.optString("streamUrl", ""),
                        highResArtUrl = o.optString("highResArtUrl", "").takeIf { it.isNotBlank() },
                        bitrate = o.optString("bitrate", "320kbps"),
                        source = o.optString("source", "spotify"),
                        youtubeVideoId = o.optString("youtubeVideoId", "").takeIf { it.isNotBlank() },
                        lyrics = o.optString("lyrics", "").takeIf { it.isNotBlank() },
                        year = o.optString("year", "").takeIf { it.isNotBlank() },
                        language = o.optString("language", "").takeIf { it.isNotBlank() }
                    )
                )
            }
            return list
        }

        private fun parseAlbums(arr: JSONArray?): List<OnlineAlbumModel> {
            if (arr == null) return emptyList()
            val list = mutableListOf<OnlineAlbumModel>()
            for (i in 0 until arr.length()) {
                val aObj = arr.optJSONObject(i) ?: continue
                val aid = aObj.optString("id", "")
                val title = aObj.optString("title", "")
                if (aid.isBlank() || title.isBlank()) continue
                val songs = parseSongs(aObj.optJSONArray("songs"))
                list.add(
                    OnlineAlbumModel(
                        id = aid,
                        title = title,
                        artist = aObj.optString("artist", "").takeIf { it.isNotBlank() },
                        coverArtUrl = aObj.optString("coverArtUrl", "").takeIf { it.isNotBlank() },
                        songCount = if (songs.isNotEmpty()) songs.size else aObj.optInt("songCount", 0),
                        songs = songs,
                        year = aObj.optString("year", "").takeIf { it.isNotBlank() },
                        type = aObj.optString("type", "Album"),
                        source = aObj.optString("source", "spotify"),
                        primaryArtists = aObj.optString("primaryArtists", "").takeIf { it.isNotBlank() }
                    )
                )
            }
            return list
        }

        private fun parseArtists(arr: JSONArray?): List<ArtistItemModel> {
            if (arr == null) return emptyList()
            val list = mutableListOf<ArtistItemModel>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("name", "")
                if (name.isBlank()) continue
                list.add(
                    ArtistItemModel(
                        id = o.optString("id", "ar_$i"),
                        name = name,
                        imageUrl = o.optString("imageUrl", ""),
                        role = o.optString("role", "Artist")
                    )
                )
            }
            return list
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

            val feedObj = root.optJSONObject("homeFeed")
            val parsedHomeFeed = if (feedObj != null) {
                val catName = feedObj.optString("vibeCategory", VibeCategory.CHILL.name)
                val cat = runCatching { VibeCategory.valueOf(catName) }.getOrDefault(VibeCategory.CHILL)
                val userVibe = UserVibe(
                    category = cat,
                    confidence = feedObj.optDouble("vibeConfidence", 0.85).toFloat(),
                    greeting = feedObj.optString("greeting", "Good evening"),
                    subtitle = feedObj.optString("vibeSubtitle", "")
                )
                HomeRecommendationFeed(
                    userVibe = userVibe,
                    quickTiles = parseSongs(feedObj.optJSONArray("quickTiles")),
                    heavyRotationSongs = parseSongs(feedObj.optJSONArray("heavyRotationSongs")),
                    dailyMix1Title = feedObj.optString("dailyMix1Title", "").takeIf { it.isNotBlank() },
                    dailyMix1Subtitle = feedObj.optString("dailyMix1Subtitle", "").takeIf { it.isNotBlank() },
                    dailyMix1Songs = parseSongs(feedObj.optJSONArray("dailyMix1Songs")),
                    dailyMix2Title = feedObj.optString("dailyMix2Title", "").takeIf { it.isNotBlank() },
                    dailyMix2Subtitle = feedObj.optString("dailyMix2Subtitle", "").takeIf { it.isNotBlank() },
                    dailyMix2Songs = parseSongs(feedObj.optJSONArray("dailyMix2Songs")),
                    topArtists = parseArtists(feedObj.optJSONArray("topArtists")),
                    topAlbums = parseAlbums(feedObj.optJSONArray("topAlbums")),
                    madeForYou = parseSongs(feedObj.optJSONArray("madeForYou")),
                    becauseYouListenedToTitle = feedObj.optString("becauseYouListenedToTitle", "").takeIf { it.isNotBlank() },
                    becauseYouListenedTo = parseSongs(feedObj.optJSONArray("becauseYouListenedTo")),
                    vibeRecommendations = parseSongs(feedObj.optJSONArray("vibeRecommendations")),
                    freshForYou = parseSongs(feedObj.optJSONArray("freshForYou")),
                    trendingNow = parseSongs(feedObj.optJSONArray("trendingNow")),
                    userCountryName = root.optString("countryName", "India"),
                    userCountryCode = root.optString("countryCode", "IN"),
                    primaryLanguage = root.optString("primaryLanguage", "Hindi"),
                    trendingInCountryTitle = feedObj.optString("trendingInCountryTitle", "").takeIf { it.isNotBlank() },
                    trendingInCountrySongs = parseSongs(feedObj.optJSONArray("trendingInCountrySongs")),
                    languageMixTitle = feedObj.optString("languageMixTitle", "").takeIf { it.isNotBlank() },
                    languageMixSubtitle = feedObj.optString("languageMixSubtitle", "").takeIf { it.isNotBlank() },
                    languageMixSongs = parseSongs(feedObj.optJSONArray("languageMixSongs")),
                    chillMixSongs = parseSongs(feedObj.optJSONArray("chillMixSongs")),
                    romanticMixSongs = parseSongs(feedObj.optJSONArray("romanticMixSongs")),
                    newReleases = parseSongs(feedObj.optJSONArray("newReleases"))
                )
            } else null

            val hcObj = root.optJSONObject("spotifyHomeContent")
            val parsedSpotifyHome = if (hcObj != null) {
                val radArr = hcObj.optJSONArray("popularRadios") ?: JSONArray()
                val radios = mutableListOf<RadioMixModel>()
                for (i in 0 until radArr.length()) {
                    val r = radArr.optJSONObject(i) ?: continue
                    val rid = r.optString("id", "")
                    val rtitle = r.optString("title", "")
                    if (rid.isBlank() || rtitle.isBlank()) continue
                    val imgArr = r.optJSONArray("artistImages")
                    val imgs = mutableListOf<String>()
                    if (imgArr != null) {
                        for (j in 0 until imgArr.length()) {
                            val u = imgArr.optString(j, "")
                            if (u.isNotBlank()) imgs.add(u)
                        }
                    }
                    radios.add(
                        RadioMixModel(
                            id = rid,
                            title = rtitle,
                            subtitle = r.optString("subtitle", ""),
                            artists = r.optString("artists", ""),
                            bgHexColor = r.optLong("bgHexColor", 0xFF1DB954L),
                            artistImages = imgs
                        )
                    )
                }
                val popAlbums = parseAlbums(hcObj.optJSONArray("popularAlbumsAndSingles"))
                val latest = parseSongs(hcObj.optJSONArray("latestReleases"))
                SpotifyHomeContent(
                    recommendedToday = parseAlbums(hcObj.optJSONArray("recommendedToday")),
                    popularAlbumsAndSingles = popAlbums,
                    popularRadios = radios,
                    favouriteArtists = parseArtists(hcObj.optJSONArray("favouriteArtists")),
                    moreOfWhatYouLike = popAlbums.reversed(),
                    latestReleases = latest,
                    trendingSoundtracks = parseAlbums(hcObj.optJSONArray("trendingSoundtracks")),
                    featuredPlaylists = latest.take(8)
                )
            } else null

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
                listeningHistory = listeningHistory,
                homeFeed = parsedHomeFeed,
                spotifyHomeContent = parsedSpotifyHome
            )
        }
    }
}
