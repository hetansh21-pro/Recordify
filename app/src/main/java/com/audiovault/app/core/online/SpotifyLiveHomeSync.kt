package com.audiovault.app.core.online

import android.content.Context
import android.graphics.Color
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Calendar

/**
 * Spotify Live Home Screen Scanner & Sync Engine.
 * Dynamically scans the real Spotify Web Home Screen (https://open.spotify.com/) every time,
 * extracts all live playlist links, charts, popular albums, radio mixes, and trending tracks,
 * parses their metadata and tracklists, and displays them directly on Recordify's Home Screen.
 */
object SpotifyLiveHomeSync {

    private const val TAG = "Recordify/SpotifySync"
    private const val CACHE_FILE = "spotify_home_live_cache.json"
    private const val PATHFINDER_URL = "https://api-partner.spotify.com/pathfinder/v1/query"
    private const val HOME_QUERY_HASH = "5fb7da7a03ee2776c0670856609cb85a189a3cecc36cc160b91cde79063b9cf1"
    private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"

    // Flagship editorial daily charts to guarantee top global hits alongside scanned home feed
    private val EDITORIAL_FLAGSHIP_PLAYLIST_IDS = listOf(
        "37i9dQZF1DXcBWIGoYBM5M", // Today's Top Hits (50 tracks - #1 global chart)
        "37i9dQZF1DX4JAvHpjipBk", // New Music Friday (100 tracks - fresh releases)
        "37i9dQZF1DXbYM3nMM0oPk", // Mega Hit Mix (75 tracks - high energy hits)
        "37i9dQZF1DX0XUsuxWHRQd", // RapCaviar / Hip-Hop
        "37i9dQZF1DX1s9knjP51Oa"  // Calm Vibes & Acoustic
    )

    @Volatile
    private var inMemoryCachedContent: SpotifyHomeContent? = null
    @Volatile
    private var inMemoryCacheTimestampMs: Long = 0L

    // In-memory cache valid for 2 minutes unless forceRefresh is requested (app open always passes forceRefresh = true)
    private const val MEMORY_CACHE_TTL_MS = 2 * 60 * 1000L

    /**
     * Reads previously scanned Spotify home content from disk immediately (<10ms) for zero-blank cold start
     * while the live Spotify plugin refreshes fresh songs & playlists in the background.
     */
    fun getInstantDiskCache(context: Context): SpotifyHomeContent? {
        val inMem = inMemoryCachedContent
        if (inMem != null) return inMem
        val cacheFile = File(context.filesDir, CACHE_FILE)
        if (!cacheFile.exists()) return null
        return try {
            readCache(cacheFile, -1, -1)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getLiveDailyHomeContent(
        context: Context,
        forceRefresh: Boolean = false
    ): SpotifyHomeContent? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance()
        val currentYear = cal.get(Calendar.YEAR)
        val currentDay = cal.get(Calendar.DAY_OF_YEAR)

        // 1. Check in-memory cache if not forcing refresh
        val inMem = inMemoryCachedContent
        if (!forceRefresh && inMem != null && (now - inMemoryCacheTimestampMs < MEMORY_CACHE_TTL_MS)) {
            Log.i(TAG, "Serving live Spotify home content from memory cache")
            return@withContext inMem
        }

        val cacheFile = File(context.filesDir, CACHE_FILE)

        // 2. Dynamically scan real Spotify home screen (https://open.spotify.com/)
        Log.i(TAG, "Scanning real Spotify home screen (https://open.spotify.com/)...")
        try {
            val liveContent = scanLiveSpotifyHome()
            if (liveContent != null && (liveContent.recommendedToday.isNotEmpty() || liveContent.popularAlbumsAndSingles.isNotEmpty())) {
                inMemoryCachedContent = liveContent
                inMemoryCacheTimestampMs = now
                writeCache(cacheFile, currentYear, currentDay, liveContent)
                Log.i(TAG, "Successfully scanned real Spotify home screen with ${liveContent.recommendedToday.size} playlists, ${liveContent.popularAlbumsAndSingles.size} albums, ${liveContent.popularRadios.size} radios")
                return@withContext liveContent
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed scanning live Spotify home: ${e.message}", e)
        }

        // 3. Fallback to today's disk cache
        if (cacheFile.exists()) {
            try {
                val cached = readCache(cacheFile, if (forceRefresh) -1 else currentYear, if (forceRefresh) -1 else currentDay)
                if (cached != null) {
                    Log.i(TAG, "Loaded live Spotify home content from disk cache fallback")
                    inMemoryCachedContent = cached
                    inMemoryCacheTimestampMs = now
                    return@withContext cached
                }
            } catch (e: Exception) {
                Log.w(TAG, "Disk cache read failed: ${e.message}")
            }
        }

        null
    }

    /**
     * Connects to Spotify's live Pathfinder GraphQL engine, queries the anonymous Home payload,
     * extracts all playlist, album, radio, track, and artist links from the real Spotify Home Screen,
     * and fetches full tracklists for top flagship playlists in parallel.
     */
    private suspend fun scanLiveSpotifyHome(): SpotifyHomeContent? = coroutineScope {
        val token = SpotifyWebSearchService.getOrFetchAccessToken()
        if (token.isNullOrBlank()) {
            Log.w(TAG, "Unable to obtain Spotify anonymous access token for home scan")
            return@coroutineScope null
        }

        val variablesJson = JSONObject().apply {
            put("timeZone", "UTC")
            put("sp_t", "")
            put("facet", JSONObject.NULL)
            put("sectionItemsLimit", 20)
            put("homeEndUserIntegration", "INTEGRATION_WEB_PLAYER")
        }

        val extensionsJson = JSONObject().apply {
            put("persistedQuery", JSONObject().apply {
                put("version", 1)
                put("sha256Hash", HOME_QUERY_HASH)
            })
        }

        val queryParams = "operationName=home" +
                "&variables=" + URLEncoder.encode(variablesJson.toString(), "UTF-8") +
                "&extensions=" + URLEncoder.encode(extensionsJson.toString(), "UTF-8")

        val fullUrl = "$PATHFINDER_URL?$queryParams"

        val responseBody = try {
            val conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 7000
                readTimeout = 7000
                requestMethod = "GET"
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("app-platform", "WebPlayer")
                setRequestProperty("Accept", "application/json")
            }

            if (conn.responseCode != 200) {
                Log.w(TAG, "Spotify home scan returned HTTP ${conn.responseCode}")
                conn.disconnect()
                return@coroutineScope null
            }

            BufferedReader(InputStreamReader(conn.inputStream, "UTF-8")).use { it.readText() }.also {
                conn.disconnect()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Network error fetching Spotify home: ${e.message}")
            return@coroutineScope null
        }

        if (responseBody.isBlank()) return@coroutineScope null

        // Parse GraphQL Response
        val root = JSONObject(responseBody)
        val dataObj = root.optJSONObject("data") ?: return@coroutineScope null
        val homeObj = dataObj.optJSONObject("home") ?: return@coroutineScope null
        val sectionContainer = homeObj.optJSONObject("sectionContainer") ?: return@coroutineScope null
        val sectionsArray = sectionContainer.optJSONObject("sections")?.optJSONArray("items") ?: return@coroutineScope null

        val scannedPlaylists = mutableListOf<OnlineAlbumModel>()
        val scannedAlbums = mutableListOf<OnlineAlbumModel>()
        val scannedTracks = mutableListOf<OnlineSongModel>()
        val scannedRadios = mutableListOf<RadioMixModel>()
        val scannedArtists = mutableListOf<ArtistItemModel>()

        for (i in 0 until sectionsArray.length()) {
            val secObj = sectionsArray.optJSONObject(i) ?: continue
            val secData = secObj.optJSONObject("data")
            val secTitle = secData?.optJSONObject("title")?.optString("transformedLabel", "") ?: ""
            val itemsArray = secObj.optJSONObject("sectionItems")?.optJSONArray("items") ?: continue

            for (j in 0 until itemsArray.length()) {
                val itm = itemsArray.optJSONObject(j) ?: continue
                val content = itm.optJSONObject("content") ?: continue
                val typeName = content.optString("__typename", "")
                val data = content.optJSONObject("data") ?: continue
                val uri = data.optString("uri", "")

                when (typeName) {
                    "PlaylistResponseWrapper" -> {
                        val pid = uri.removePrefix("spotify:playlist:").trim()
                        val name = data.optString("name", "")
                        val desc = data.optString("description", "")
                        val imgUrl = extractBestImageFromImages(data.optJSONObject("images"))
                            ?: extractAttribute(data.optJSONArray("attributes"), "image_url")
                            ?: extractAttribute(data.optJSONArray("attributes"), "header_image_url_desktop")

                        if (pid.isNotBlank() && name.isNotBlank()) {
                            val playlistModel = OnlineAlbumModel(
                                id = "sp_playlist_$pid",
                                title = name,
                                artist = if (desc.isNotBlank()) desc else "Spotify Playlist",
                                coverArtUrl = imgUrl,
                                type = "Playlist",
                                source = "spotify"
                            )
                            if (scannedPlaylists.none { it.id == playlistModel.id }) {
                                scannedPlaylists.add(playlistModel)
                            }

                            if (secTitle.contains("radio", ignoreCase = true) || name.contains("radio", ignoreCase = true)) {
                                val hexColor = extractColorDark(data.optJSONObject("images")) ?: 0xFF1DB954L
                                val radioModel = RadioMixModel(
                                    id = pid,
                                    title = name,
                                    subtitle = desc,
                                    artists = desc,
                                    bgHexColor = hexColor,
                                    artistImages = if (imgUrl != null) listOf(imgUrl) else emptyList()
                                )
                                if (scannedRadios.none { it.id == radioModel.id }) {
                                    scannedRadios.add(radioModel)
                                }
                            }
                        }
                    }

                    "AlbumResponseWrapper" -> {
                        val aid = uri.removePrefix("spotify:album:").trim()
                        val name = data.optString("name", "")
                        val artists = extractArtistsString(data.optJSONObject("artists"))
                        val imgUrl = extractBestImageFromSources(data.optJSONObject("coverArt")?.optJSONArray("sources"))

                        if (aid.isNotBlank() && name.isNotBlank()) {
                            val albumModel = OnlineAlbumModel(
                                id = "sp_album_$aid",
                                title = name,
                                artist = if (artists.isNotBlank()) artists else "Soundtrack",
                                coverArtUrl = imgUrl,
                                type = "Album",
                                source = "spotify"
                            )
                            if (scannedAlbums.none { it.id == albumModel.id }) {
                                scannedAlbums.add(albumModel)
                            }
                        }
                    }

                    "TrackResponseWrapper" -> {
                        val tid = uri.removePrefix("spotify:track:").trim()
                        val name = data.optString("name", "")
                        val albumObj = data.optJSONObject("albumOfTrack")
                        val albumName = albumObj?.optString("name", "")
                        val imgUrl = extractBestImageFromSources(albumObj?.optJSONObject("coverArt")?.optJSONArray("sources"))
                        val artists = extractArtistsString(data.optJSONObject("artists"))

                        if (tid.isNotBlank() && name.isNotBlank()) {
                            val songModel = OnlineSongModel(
                                id = "sp_$tid",
                                title = name,
                                artist = if (artists.isNotBlank()) artists else "Various Artists",
                                album = albumName,
                                highResArtUrl = imgUrl,
                                source = "spotify",
                                bitrate = "320kbps",
                                streamUrl = ""
                            )
                            if (scannedTracks.none { it.id == songModel.id || it.title.equals(songModel.title, ignoreCase = true) }) {
                                scannedTracks.add(songModel)
                            }
                        }
                    }

                    "ArtistResponseWrapper" -> {
                        val arid = uri.removePrefix("spotify:artist:").trim()
                        val name = data.optJSONObject("profile")?.optString("name", "") ?: ""
                        val imgUrl = extractBestImageFromSources(data.optJSONObject("visuals")?.optJSONObject("avatarImage")?.optJSONArray("sources"))

                        if (arid.isNotBlank() && name.isNotBlank() && imgUrl != null) {
                            val artistModel = ArtistItemModel(
                                id = "sp_artist_$arid",
                                name = name,
                                imageUrl = imgUrl,
                                role = "Artist"
                            )
                            if (scannedArtists.none { it.name.equals(artistModel.name, ignoreCase = true) }) {
                                scannedArtists.add(artistModel)
                            }
                        }
                    }
                }
            }
        }

        // Fetch complete tracklists for top flagship charts in parallel
        val topPlaylistIds = (
            scannedPlaylists.filter { it.title.contains("Top", ignoreCase = true) || it.title.contains("Chart", ignoreCase = true) }
                .map { it.id.removePrefix("sp_playlist_") }
                .take(3) + EDITORIAL_FLAGSHIP_PLAYLIST_IDS.take(3)
        ).distinct()

        val deferredPlaylists = topPlaylistIds.map { pid ->
            async {
                try {
                    SpotifyWebMetadataFetcher.fetchPlaylist(pid)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed pre-fetching playlist tracks for $pid: ${e.message}")
                    null
                }
            }
        }

        val fetchedFlagships = deferredPlaylists.awaitAll().filterNotNull().filter { it.songs.isNotEmpty() }

        // Merge fetched flagships with scanned playlists
        val finalRecommended = mutableListOf<OnlineAlbumModel>()
        val latestReleases = mutableListOf<OnlineSongModel>()

        // 1. Put live Spotify "Trending songs" from open.spotify.com at the very front
        for (tr in scannedTracks.take(15)) {
            if (latestReleases.none { it.id == tr.id || it.title.equals(tr.title, ignoreCase = true) }) {
                latestReleases.add(tr)
            }
        }

        // 2. Add top fetched flagships (with full 50 songs ready to play) & extract fresh hits
        for (pl in fetchedFlagships) {
            finalRecommended.add(
                pl.copy(
                    type = "Playlist",
                    source = "spotify",
                    songCount = pl.songs.size
                )
            )
            if (pl.title.contains("New Music", ignoreCase = true) ||
                pl.title.contains("Top Hits", ignoreCase = true) ||
                pl.title.contains("Top Songs", ignoreCase = true) ||
                pl.title.contains("Top 50", ignoreCase = true)
            ) {
                for (s in pl.songs.take(8)) {
                    if (latestReleases.none { it.id == s.id || it.title.equals(s.title, ignoreCase = true) }) {
                        latestReleases.add(s)
                    }
                }
            }
        }

        // 3. Add remaining scanned playlists from Spotify Home
        for (pl in scannedPlaylists) {
            val cleanId = pl.id.removePrefix("sp_playlist_")
            if (finalRecommended.none { it.id.contains(cleanId) || it.title.equals(pl.title, ignoreCase = true) }) {
                finalRecommended.add(pl)
            }
        }

        SpotifyHomeContent(
            recommendedToday = finalRecommended,
            popularAlbumsAndSingles = scannedAlbums,
            popularRadios = scannedRadios,
            favouriteArtists = scannedArtists,
            moreOfWhatYouLike = scannedAlbums.reversed(),
            latestReleases = latestReleases,
            trendingSoundtracks = scannedAlbums,
            featuredPlaylists = latestReleases.take(8)
        )
    }

    private fun extractBestImageFromImages(imagesObj: JSONObject?): String? {
        if (imagesObj == null) return null
        val items = imagesObj.optJSONArray("items") ?: return null
        if (items.length() == 0) return null
        val firstItem = items.optJSONObject(0) ?: return null
        val sources = firstItem.optJSONArray("sources")
        return extractBestImageFromSources(sources)
    }

    private fun extractBestImageFromSources(sources: JSONArray?): String? {
        if (sources == null || sources.length() == 0) return null
        var bestUrl: String? = null
        var maxRes = -1

        for (i in 0 until sources.length()) {
            val src = sources.optJSONObject(i) ?: continue
            val url = src.optString("url", "")
            if (url.isBlank()) continue
            val height = src.optInt("height", 0)
            if (height > maxRes) {
                maxRes = height
                bestUrl = url
            } else if (bestUrl == null) {
                bestUrl = url
            }
        }
        return bestUrl
    }

    private fun extractAttribute(attrs: JSONArray?, key: String): String? {
        if (attrs == null) return null
        for (i in 0 until attrs.length()) {
            val a = attrs.optJSONObject(i) ?: continue
            if (a.optString("key", "").equals(key, ignoreCase = true)) {
                val v = a.optString("value", "")
                if (v.isNotBlank()) return v
            }
        }
        return null
    }

    private fun extractColorDark(imagesObj: JSONObject?): Long? {
        if (imagesObj == null) return null
        val items = imagesObj.optJSONArray("items") ?: return null
        if (items.length() == 0) return null
        val first = items.optJSONObject(0) ?: return null
        val hex = first.optJSONObject("extractedColors")?.optJSONObject("colorDark")?.optString("hex", "")
        if (!hex.isNullOrBlank() && hex.startsWith("#")) {
            return try {
                Color.parseColor(hex).toLong() and 0xFFFFFFFFL
            } catch (_: Exception) {
                null
            }
        }
        return null
    }

    private fun extractArtistsString(artistsObj: JSONObject?): String {
        if (artistsObj == null) return ""
        val items = artistsObj.optJSONArray("items") ?: return ""
        val names = mutableListOf<String>()
        for (i in 0 until items.length()) {
            val itm = items.optJSONObject(i) ?: continue
            val name = itm.optJSONObject("profile")?.optString("name", "") ?: ""
            if (name.isNotBlank()) names.add(name)
        }
        return names.joinToString(", ")
    }

    private fun readCache(file: File, checkYear: Int, checkDay: Int): SpotifyHomeContent? {
        val text = file.readText()
        if (text.isBlank()) return null
        val root = JSONObject(text)

        val cachedYear = root.optInt("year", -1)
        val cachedDay = root.optInt("dayOfYear", -1)

        if (checkYear > 0 && checkDay > 0 && (cachedYear != checkYear || cachedDay != checkDay)) {
            return null // Stale cache from a previous day
        }

        val recArr = root.optJSONArray("recommendedToday") ?: JSONArray()
        val popArr = root.optJSONArray("popularAlbums") ?: JSONArray()
        val radArr = root.optJSONArray("popularRadios") ?: JSONArray()
        val artArr = root.optJSONArray("favouriteArtists") ?: JSONArray()
        val relArr = root.optJSONArray("latestReleases") ?: JSONArray()

        val recommended = parseAlbumsJson(recArr)
        val popular = parseAlbumsJson(popArr)
        val radios = parseRadiosJson(radArr)
        val artists = parseArtistsJson(artArr)
        val releases = parseSongsJson(relArr)

        if (recommended.isEmpty() && popular.isEmpty() && releases.isEmpty()) return null

        return SpotifyHomeContent(
            recommendedToday = recommended,
            popularAlbumsAndSingles = popular,
            popularRadios = radios,
            favouriteArtists = artists,
            moreOfWhatYouLike = popular.reversed(),
            latestReleases = releases,
            trendingSoundtracks = popular,
            featuredPlaylists = releases.take(8)
        )
    }

    private fun writeCache(file: File, year: Int, day: Int, content: SpotifyHomeContent) {
        try {
            val root = JSONObject().apply {
                put("year", year)
                put("dayOfYear", day)
                put("timestamp", System.currentTimeMillis())

                put("recommendedToday", serializeAlbumsJson(content.recommendedToday))
                put("popularAlbums", serializeAlbumsJson(content.popularAlbumsAndSingles))
                put("popularRadios", serializeRadiosJson(content.popularRadios))
                put("favouriteArtists", serializeArtistsJson(content.favouriteArtists))
                put("latestReleases", serializeSongsJson(content.latestReleases))
            }
            file.writeText(root.toString())
            Log.i(TAG, "Wrote live Spotify home content to cache")
        } catch (e: Exception) {
            Log.e(TAG, "Failed writing cache", e)
        }
    }

    private fun parseAlbumsJson(arr: JSONArray): List<OnlineAlbumModel> {
        val list = mutableListOf<OnlineAlbumModel>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id", "")
            val title = obj.optString("title", "")
            if (id.isBlank() || title.isBlank()) continue

            val artist = obj.optString("artist", "Spotify")
            val cover = obj.optString("coverArtUrl", "")
            val type = obj.optString("type", "Playlist")
            val songs = parseSongsJson(obj.optJSONArray("songs") ?: JSONArray())

            list.add(
                OnlineAlbumModel(
                    id = id,
                    title = title,
                    artist = artist,
                    coverArtUrl = cover.takeIf { it.isNotBlank() },
                    songs = songs,
                    songCount = if (songs.isNotEmpty()) songs.size else obj.optInt("songCount", 0),
                    type = type,
                    source = "spotify"
                )
            )
        }
        return list
    }

    private fun parseSongsJson(arr: JSONArray): List<OnlineSongModel> {
        val list = mutableListOf<OnlineSongModel>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id", "")
            val title = obj.optString("title", "")
            if (title.isBlank()) continue

            list.add(
                OnlineSongModel(
                    id = id,
                    title = title,
                    artist = obj.optString("artist", "Various Artists"),
                    album = obj.optString("album", ""),
                    durationMs = obj.optLong("durationMs", 0L),
                    highResArtUrl = obj.optString("highResArtUrl", "").takeIf { it.isNotBlank() },
                    source = "spotify",
                    bitrate = "320kbps",
                    streamUrl = ""
                )
            )
        }
        return list
    }

    private fun parseRadiosJson(arr: JSONArray): List<RadioMixModel> {
        val list = mutableListOf<RadioMixModel>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id", "")
            val title = obj.optString("title", "")
            if (id.isBlank() || title.isBlank()) continue

            val subtitle = obj.optString("subtitle", "")
            val artists = obj.optString("artists", "")
            val bgHexColor = obj.optLong("bgHexColor", 0xFF1DB954L)
            val img = obj.optString("imageUrl", "")

            list.add(
                RadioMixModel(
                    id = id,
                    title = title,
                    subtitle = subtitle,
                    artists = artists,
                    bgHexColor = bgHexColor,
                    artistImages = if (img.isNotBlank()) listOf(img) else emptyList()
                )
            )
        }
        return list
    }

    private fun parseArtistsJson(arr: JSONArray): List<ArtistItemModel> {
        val list = mutableListOf<ArtistItemModel>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id", "")
            val name = obj.optString("name", "")
            val img = obj.optString("imageUrl", "")
            if (name.isBlank()) continue

            list.add(
                ArtistItemModel(
                    id = id,
                    name = name,
                    imageUrl = img,
                    role = "Artist"
                )
            )
        }
        return list
    }

    private fun serializeAlbumsJson(albums: List<OnlineAlbumModel>): JSONArray {
        val arr = JSONArray()
        for (a in albums) {
            val obj = JSONObject().apply {
                put("id", a.id)
                put("title", a.title)
                put("artist", a.artist ?: "")
                put("coverArtUrl", a.coverArtUrl ?: "")
                put("type", a.type)
                put("songCount", a.songCount)
                put("songs", serializeSongsJson(a.songs))
            }
            arr.put(obj)
        }
        return arr
    }

    private fun serializeSongsJson(songs: List<OnlineSongModel>): JSONArray {
        val arr = JSONArray()
        for (s in songs) {
            val obj = JSONObject().apply {
                put("id", s.id)
                put("title", s.title)
                put("artist", s.artist)
                put("album", s.album ?: "")
                put("durationMs", s.durationMs)
                put("highResArtUrl", s.highResArtUrl ?: "")
            }
            arr.put(obj)
        }
        return arr
    }

    private fun serializeRadiosJson(radios: List<RadioMixModel>): JSONArray {
        val arr = JSONArray()
        for (r in radios) {
            val obj = JSONObject().apply {
                put("id", r.id)
                put("title", r.title)
                put("subtitle", r.subtitle)
                put("artists", r.artists)
                put("bgHexColor", r.bgHexColor)
                put("imageUrl", r.artistImages.firstOrNull() ?: "")
            }
            arr.put(obj)
        }
        return arr
    }

    private fun serializeArtistsJson(artists: List<ArtistItemModel>): JSONArray {
        val arr = JSONArray()
        for (a in artists) {
            val obj = JSONObject().apply {
                put("id", a.id)
                put("name", a.name)
                put("imageUrl", a.imageUrl)
            }
            arr.put(obj)
        }
        return arr
    }
}
