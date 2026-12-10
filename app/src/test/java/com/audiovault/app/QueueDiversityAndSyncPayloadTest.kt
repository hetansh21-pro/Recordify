package com.audiovault.app

import com.audiovault.app.core.queue.QueueItem
import com.audiovault.app.core.queue.SmartVibeQueueEngine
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
}
