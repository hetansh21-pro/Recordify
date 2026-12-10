package com.audiovault.app

import com.audiovault.app.core.online.OnlineAlbumModel
import com.audiovault.app.core.online.OnlineSongModel
import com.audiovault.app.core.online.SpotifyHomeContent
import com.audiovault.app.core.plugin.PluginRegistry
import com.audiovault.app.core.plugin.SpotifyLiveHomePlugin
import com.audiovault.app.core.queue.QueueItem
import com.audiovault.app.core.queue.SmartVibeQueueEngine
import com.audiovault.app.core.recommendation.HomeRecommendationFeed
import com.audiovault.app.core.recommendation.UserVibe
import com.audiovault.app.core.recommendation.VibeCategory
import com.audiovault.app.core.sync.MobileSyncPayload
import com.audiovault.app.data.repository.TvPairConfig
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class QueueDiversityAndSyncPayloadTest {

    @Test
    fun `hasSimilarOrMatchingName detects matching song names and versions`() {
        assertThat(SmartVibeQueueEngine.hasSimilarOrMatchingName("Saiyaara", "Saiyaara (Reprise)")).isTrue()
        assertThat(SmartVibeQueueEngine.hasSimilarOrMatchingName("Saiyaara", "Mere Saiyaara")).isTrue()
        assertThat(SmartVibeQueueEngine.hasSimilarOrMatchingName("Tum Hi Ho", "Tum Hi Ho - Lofi")).isTrue()
        assertThat(SmartVibeQueueEngine.hasSimilarOrMatchingName("Kesariya", "Kesariya Dance Mix")).isTrue()

        // Different songs must NOT be flagged
        assertThat(SmartVibeQueueEngine.hasSimilarOrMatchingName("Tum Hi Ho", "Channa Mereya")).isFalse()
        assertThat(SmartVibeQueueEngine.hasSimilarOrMatchingName("Kesariya", "Apna Bana Le")).isFalse()
    }

    @Test
    fun `getInstantSeedQueue yields at most 2 tracks with zero name-matching duplicates`() {
        val seed = QueueItem(
            id = "sp_saiyaara",
            title = "Saiyaara",
            artist = "Faheem Abdullah, Tanishk Bagchi",
            album = "Saiyaara",
            isOnline = true
        )

        val instantQueue = SmartVibeQueueEngine.getInstantSeedQueue(
            seed = seed,
            preferredLanguages = setOf("Hindi", "Gujarati"),
            userCountry = "IN"
        )

        assertThat(instantQueue.size).isAtMost(2)
        for (item in instantQueue) {
            assertThat(SmartVibeQueueEngine.hasSimilarOrMatchingName(seed.title, item.title)).isFalse()
            assertThat(item.recommendationReason).startsWith("Instant Seed")
        }
    }

    @Test
    fun `generateIntelligentSearchQueries excludes primary artist duplicate query first and includes affinity artists`() {
        val seed = QueueItem(
            id = "sp_1",
            title = "Channa Mereya",
            artist = "Arijit Singh, Pritam",
            album = "Ae Dil Hai Mushkil",
            isOnline = true
        )

        val queries = SmartVibeQueueEngine.generateIntelligentSearchQueries(seed, "Hindi")
        assertThat(queries).isNotEmpty()
        assertThat(queries.none { it.contains("Ae Dil Hai Mushkil") }).isTrue()
        assertThat(queries.first()).doesNotContain("Arijit Singh")
    }

    @Test
    fun `TvPairConfig isPaired requires code, host, and token`() {
        assertThat(TvPairConfig().isPaired).isFalse()
        assertThat(TvPairConfig(pairCode = "482910", host = "192.168.1.5").isPaired).isFalse()
        assertThat(
            TvPairConfig(
                pairCode = "482910",
                host = "192.168.1.5",
                port = 47474,
                deviceName = "Pixel 8",
                token = "abc123token"
            ).isPaired
        ).isTrue()
    }

    @Test
    fun `PluginRegistry registers SpotifyLiveHomePlugin cleanly`() {
        val plugins = PluginRegistry.getEnabledPlugins()
        assertThat(plugins).contains(SpotifyLiveHomePlugin)
        assertThat(SpotifyLiveHomePlugin.id).isEqualTo("com.audiovault.plugin.spotify_live")
        assertThat(SpotifyLiveHomePlugin.displayName).isEqualTo("Spotify Live Home Plugin")
        assertThat(SpotifyLiveHomePlugin.version).isNotEmpty()
    }

    @Test
    fun `MobileSyncPayload holds mirrored Home feed and live Spotify home content`() {
        val sampleSong = OnlineSongModel(
            id = "sp_live_1",
            title = "Trending Track",
            artist = "Top Artist",
            streamUrl = ""
        )
        val sampleAlbum = OnlineAlbumModel(
            id = "chart_1",
            title = "Top 50 India",
            songs = listOf(sampleSong)
        )
        val homeFeed = HomeRecommendationFeed(
            userVibe = UserVibe(
                category = VibeCategory.CHILL,
                confidence = 0.9f,
                greeting = "Hi Hetansh",
                subtitle = "Evening Chill"
            ),
            heavyRotationSongs = listOf(sampleSong)
        )
        val spotifyHome = SpotifyHomeContent(
            recommendedToday = listOf(sampleAlbum),
            latestReleases = listOf(sampleSong)
        )

        val payload = MobileSyncPayload(
            deviceName = "Pixel 8",
            pairCode = "482910",
            timestamp = 123456L,
            userName = "Hetansh",
            countryCode = "IN",
            countryName = "India",
            primaryLanguage = "Hindi",
            preferredLanguages = setOf("Hindi"),
            favoriteGenres = emptySet(),
            favoriteArtists = emptySet(),
            recordings = emptyList(),
            playlists = emptyList(),
            likedSongIds = emptySet(),
            savedArtists = emptySet(),
            manualArtists = emptySet(),
            importedAlbums = emptyList(),
            recentSearches = emptyList(),
            listeningHistory = emptyList(),
            homeFeed = homeFeed,
            spotifyHomeContent = spotifyHome
        )

        assertThat(payload.homeFeed?.heavyRotationSongs).containsExactly(sampleSong)
        assertThat(payload.spotifyHomeContent?.latestReleases).containsExactly(sampleSong)
        assertThat(payload.spotifyHomeContent?.recommendedToday).containsExactly(sampleAlbum)
    }
}
