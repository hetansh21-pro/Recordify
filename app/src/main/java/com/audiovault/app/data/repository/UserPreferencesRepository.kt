package com.audiovault.app.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.audiovault.app.data.model.MusicPreferenceCatalog
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_settings")

data class TvPairConfig(
    val pairCode: String = "",
    val host: String = "",
    val port: Int = 47474,
    val deviceName: String = "",
    val token: String = "",
    val lastSyncTimestampMs: Long = 0L
) {
    val isPaired: Boolean get() = pairCode.isNotBlank() && host.isNotBlank() && token.isNotBlank()
}

data class RecentlyPlayedSearchItem(
    val id: String,
    val title: String,
    val artist: String,
    val albumArtPath: String? = null,
    val isOnline: Boolean = false,
    val streamUrl: String? = null,
    val youtubeVideoId: String? = null,
    val localRecordingId: Long? = null,
    val isAlbum: Boolean = false,
    val albumId: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

data class UserSettings(
    val isAutoRecordEnabled: Boolean = true,
    val silenceTimeoutSeconds: Int = 7,
    val minRecordingDurationSeconds: Int = 3,
    val audioQualityBitrateKbps: Int = 256, // Studio Grade default
    val autoCleanupDays: Int = 0,
    val isSmartSongSplitEnabled: Boolean = true,
    val isNoiseAndAdFilterEnabled: Boolean = true,
    val isDataSaverEnabled: Boolean = false,
    val isSongPreviewSkipSaverEnabled: Boolean = false,
    val isVibeFlowAutoQueueEnabled: Boolean = true,
    val isPersonalizedRecommendationsEnabled: Boolean = true,
    val isSearchOriginalOnly: Boolean = true,
    val isPersonalizedSearchEnabled: Boolean = true,
    val isOnboardingCompleted: Boolean = false,
    val userCountryCode: String = "IN",
    val userCountryName: String = "India",
    val primaryLanguage: String = "Hindi",
    val preferredLanguages: Set<String> = setOf("Hindi", "Gujarati"),
    val favoriteGenres: Set<String> = setOf("Bollywood", "Gujarati", "Romantic", "Pop"),
    val favoriteArtists: Set<String> = emptySet()
)

class UserPreferencesRepository(private val context: Context) {

    private object PreferencesKeys {
        val KEY_AUTO_RECORD = booleanPreferencesKey("auto_record_enabled")
        val KEY_SILENCE_TIMEOUT = intPreferencesKey("silence_timeout_seconds")
        val KEY_MIN_DURATION = intPreferencesKey("min_duration_seconds")
        val KEY_AUDIO_BITRATE = intPreferencesKey("audio_bitrate_kbps")
        val KEY_AUTO_CLEANUP_DAYS = intPreferencesKey("auto_cleanup_days")
        val KEY_SMART_SONG_SPLIT = booleanPreferencesKey("smart_song_split_enabled")
        val KEY_NOISE_AD_FILTER = booleanPreferencesKey("noise_ad_filter_enabled")
        val KEY_DATA_SAVER = booleanPreferencesKey("data_saver_enabled")
        val KEY_SONG_PREVIEW_SKIP_SAVER = booleanPreferencesKey("song_preview_skip_saver_enabled")
        val KEY_VIBE_FLOW_AUTO_QUEUE = booleanPreferencesKey("vibe_flow_auto_queue_enabled")
        val KEY_PERSONALIZED_RECOMMENDATIONS = booleanPreferencesKey("personalized_recommendations_enabled")
        val KEY_SEARCH_ORIGINAL_ONLY = booleanPreferencesKey("search_original_only")
        val KEY_PERSONALIZED_SEARCH = booleanPreferencesKey("personalized_search_enabled")
        val KEY_USER_NAME = stringPreferencesKey("user_profile_name")
        val KEY_HAS_PROMPTED_NAME = booleanPreferencesKey("has_prompted_user_name")
        val KEY_RECENT_SEARCHES = stringPreferencesKey("recent_searches_json")
        val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val KEY_USER_COUNTRY_CODE = stringPreferencesKey("user_country_code")
        val KEY_USER_COUNTRY_NAME = stringPreferencesKey("user_country_name")
        val KEY_PRIMARY_LANGUAGE = stringPreferencesKey("primary_music_language")
        val KEY_PREFERRED_LANGUAGES = stringSetPreferencesKey("preferred_music_languages")
        val KEY_FAVORITE_GENRES = stringSetPreferencesKey("favorite_music_genres")
        val KEY_FAVORITE_ARTISTS = stringSetPreferencesKey("favorite_music_artists")

        // Mobile <-> TV Sync Pairing Keys
        val KEY_TV_SYNC_HOST_ENABLED = booleanPreferencesKey("tv_sync_host_enabled")
        val KEY_TV_SYNC_PAIR_CODE = stringPreferencesKey("tv_sync_pair_code")
        val KEY_TV_SYNC_HOST_TOKEN = stringPreferencesKey("tv_sync_host_token")

        val KEY_TV_PAIRED_CODE = stringPreferencesKey("tv_paired_code")
        val KEY_TV_PAIRED_HOST = stringPreferencesKey("tv_paired_host")
        val KEY_TV_PAIRED_PORT = intPreferencesKey("tv_paired_port")
        val KEY_TV_PAIRED_DEVICE_NAME = stringPreferencesKey("tv_paired_device_name")
        val KEY_TV_PAIRED_TOKEN = stringPreferencesKey("tv_paired_token")
        val KEY_TV_LAST_SYNC_MS = longPreferencesKey("tv_last_sync_ms")
    }

    val recentSearchesFlow: Flow<List<RecentlyPlayedSearchItem>> = context.dataStore.data.map { prefs ->
        val jsonStr = prefs[PreferencesKeys.KEY_RECENT_SEARCHES] ?: return@map emptyList()
        try {
            val array = JSONArray(jsonStr)
            val list = mutableListOf<RecentlyPlayedSearchItem>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    RecentlyPlayedSearchItem(
                        id = obj.getString("id"),
                        title = obj.getString("title"),
                        artist = obj.getString("artist"),
                        albumArtPath = obj.optString("art").takeIf { it.isNotBlank() },
                        isOnline = obj.optBoolean("online", false),
                        streamUrl = obj.optString("stream").takeIf { it.isNotBlank() },
                        youtubeVideoId = obj.optString("ytId").takeIf { it.isNotBlank() },
                        localRecordingId = if (obj.has("localId")) obj.getLong("localId") else null,
                        isAlbum = obj.optBoolean("isAlbum", false),
                        albumId = obj.optString("albumId").takeIf { it.isNotBlank() },
                        timestamp = obj.optLong("ts", 0L)
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun addRecentSearchItem(item: RecentlyPlayedSearchItem, moveExistingToTop: Boolean = true) {
        context.dataStore.edit { prefs ->
            val currentList = try {
                val jsonStr = prefs[PreferencesKeys.KEY_RECENT_SEARCHES] ?: ""
                val array = JSONArray(jsonStr)
                val list = mutableListOf<RecentlyPlayedSearchItem>()
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    list.add(
                        RecentlyPlayedSearchItem(
                            id = obj.getString("id"),
                            title = obj.getString("title"),
                            artist = obj.getString("artist"),
                            albumArtPath = obj.optString("art").takeIf { it.isNotBlank() },
                            isOnline = obj.optBoolean("online", false),
                            streamUrl = obj.optString("stream").takeIf { it.isNotBlank() },
                            youtubeVideoId = obj.optString("ytId").takeIf { it.isNotBlank() },
                            localRecordingId = if (obj.has("localId")) obj.getLong("localId") else null,
                            isAlbum = obj.optBoolean("isAlbum", false),
                            albumId = obj.optString("albumId").takeIf { it.isNotBlank() },
                            timestamp = obj.optLong("ts", 0L)
                        )
                    )
                }
                list
            } catch (_: Exception) {
                mutableListOf()
            }

            val existingIndex = currentList.indexOfFirst {
                it.id == item.id || it.title.equals(item.title, ignoreCase = true)
            }

            val updatedList = mutableListOf<RecentlyPlayedSearchItem>()
            if (existingIndex >= 0 && !moveExistingToTop) {
                // Keep the song in its exact place in the list — do not reorder to top
                updatedList.addAll(currentList)
                updatedList[existingIndex] = item.copy(timestamp = currentList[existingIndex].timestamp)
            } else {
                updatedList.add(item)
                currentList.filter { it.id != item.id && !it.title.equals(item.title, ignoreCase = true) }
                    .take(49)
                    .forEach {
                        updatedList.add(it)
                    }
            }

            prefs[PreferencesKeys.KEY_RECENT_SEARCHES] = serializeRecentSearchItems(updatedList)
        }
    }

    private fun serializeRecentSearchItems(items: List<RecentlyPlayedSearchItem>): String {
        val outArray = JSONArray()
        for (it in items) {
            val obj = JSONObject().apply {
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
            }
            outArray.put(obj)
        }
        return outArray.toString()
    }

    suspend fun getRecentSearchItemsSnapshot(): List<RecentlyPlayedSearchItem> {
        return recentSearchesFlow.first()
    }

    suspend fun mergeSyncedRecentSearches(syncedItems: List<RecentlyPlayedSearchItem>) {
        if (syncedItems.isEmpty()) return
        context.dataStore.edit { prefs ->
            val currentList = try {
                val jsonStr = prefs[PreferencesKeys.KEY_RECENT_SEARCHES] ?: ""
                val array = JSONArray(jsonStr)
                val list = mutableListOf<RecentlyPlayedSearchItem>()
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    list.add(
                        RecentlyPlayedSearchItem(
                            id = obj.getString("id"),
                            title = obj.getString("title"),
                            artist = obj.getString("artist"),
                            albumArtPath = obj.optString("art").takeIf { it.isNotBlank() },
                            isOnline = obj.optBoolean("online", false),
                            streamUrl = obj.optString("stream").takeIf { it.isNotBlank() },
                            youtubeVideoId = obj.optString("ytId").takeIf { it.isNotBlank() },
                            localRecordingId = if (obj.has("localId")) obj.getLong("localId") else null,
                            isAlbum = obj.optBoolean("isAlbum", false),
                            albumId = obj.optString("albumId").takeIf { it.isNotBlank() },
                            timestamp = obj.optLong("ts", 0L)
                        )
                    )
                }
                list
            } catch (_: Exception) {
                mutableListOf()
            }

            val merged = (syncedItems + currentList)
                .sortedByDescending { it.timestamp }
                .distinctBy { "${it.title.trim().lowercase()}|${it.artist.trim().lowercase()}" }
                .take(50)

            prefs[PreferencesKeys.KEY_RECENT_SEARCHES] = serializeRecentSearchItems(merged)
        }
    }

    val tvSyncHostEnabledFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[PreferencesKeys.KEY_TV_SYNC_HOST_ENABLED] ?: true
    }

    val tvPairConfigFlow: Flow<TvPairConfig> = context.dataStore.data.map { prefs ->
        TvPairConfig(
            pairCode = prefs[PreferencesKeys.KEY_TV_PAIRED_CODE] ?: "",
            host = prefs[PreferencesKeys.KEY_TV_PAIRED_HOST] ?: "",
            port = prefs[PreferencesKeys.KEY_TV_PAIRED_PORT] ?: 47474,
            deviceName = prefs[PreferencesKeys.KEY_TV_PAIRED_DEVICE_NAME] ?: "",
            token = prefs[PreferencesKeys.KEY_TV_PAIRED_TOKEN] ?: "",
            lastSyncTimestampMs = prefs[PreferencesKeys.KEY_TV_LAST_SYNC_MS] ?: 0L
        )
    }

    suspend fun getOrCreateMobilePairCredentials(): Pair<String, String> {
        var code = ""
        var token = ""
        context.dataStore.edit { prefs ->
            val existingCode = prefs[PreferencesKeys.KEY_TV_SYNC_PAIR_CODE].orEmpty()
            val existingToken = prefs[PreferencesKeys.KEY_TV_SYNC_HOST_TOKEN].orEmpty()
            if (existingCode.length == 6 && existingToken.isNotBlank()) {
                code = existingCode
                token = existingToken
            } else {
                code = (100000..999999).random().toString()
                token = java.util.UUID.randomUUID().toString().replace("-", "")
                prefs[PreferencesKeys.KEY_TV_SYNC_PAIR_CODE] = code
                prefs[PreferencesKeys.KEY_TV_SYNC_HOST_TOKEN] = token
            }
        }
        return code to token
    }

    suspend fun regenerateMobilePairCredentials(): Pair<String, String> {
        val code = (100000..999999).random().toString()
        val token = java.util.UUID.randomUUID().toString().replace("-", "")
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.KEY_TV_SYNC_PAIR_CODE] = code
            prefs[PreferencesKeys.KEY_TV_SYNC_HOST_TOKEN] = token
        }
        return code to token
    }

    suspend fun setTvSyncHostEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.KEY_TV_SYNC_HOST_ENABLED] = enabled
        }
    }

    suspend fun saveTvPairConfig(config: TvPairConfig) {
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.KEY_TV_PAIRED_CODE] = config.pairCode
            prefs[PreferencesKeys.KEY_TV_PAIRED_HOST] = config.host
            prefs[PreferencesKeys.KEY_TV_PAIRED_PORT] = config.port
            prefs[PreferencesKeys.KEY_TV_PAIRED_DEVICE_NAME] = config.deviceName
            prefs[PreferencesKeys.KEY_TV_PAIRED_TOKEN] = config.token
            prefs[PreferencesKeys.KEY_TV_LAST_SYNC_MS] = config.lastSyncTimestampMs
        }
    }

    suspend fun clearTvPairConfig() {
        context.dataStore.edit { prefs ->
            prefs.remove(PreferencesKeys.KEY_TV_PAIRED_CODE)
            prefs.remove(PreferencesKeys.KEY_TV_PAIRED_HOST)
            prefs.remove(PreferencesKeys.KEY_TV_PAIRED_PORT)
            prefs.remove(PreferencesKeys.KEY_TV_PAIRED_DEVICE_NAME)
            prefs.remove(PreferencesKeys.KEY_TV_PAIRED_TOKEN)
            prefs.remove(PreferencesKeys.KEY_TV_LAST_SYNC_MS)
        }
    }

    suspend fun applySyncedProfileSettings(
        userName: String,
        countryCode: String,
        countryName: String,
        primaryLanguage: String,
        preferredLanguages: Set<String>,
        favoriteGenres: Set<String>,
        favoriteArtists: Set<String>
    ) {
        context.dataStore.edit { prefs ->
            if (userName.isNotBlank()) {
                prefs[PreferencesKeys.KEY_USER_NAME] = userName
                prefs[PreferencesKeys.KEY_HAS_PROMPTED_NAME] = true
            }
            if (countryCode.isNotBlank() && countryName.isNotBlank()) {
                prefs[PreferencesKeys.KEY_USER_COUNTRY_CODE] = countryCode
                prefs[PreferencesKeys.KEY_USER_COUNTRY_NAME] = countryName
            }
            if (primaryLanguage.isNotBlank()) {
                prefs[PreferencesKeys.KEY_PRIMARY_LANGUAGE] = primaryLanguage
            }
            if (preferredLanguages.isNotEmpty()) {
                prefs[PreferencesKeys.KEY_PREFERRED_LANGUAGES] = preferredLanguages
            }
            if (favoriteGenres.isNotEmpty()) {
                prefs[PreferencesKeys.KEY_FAVORITE_GENRES] = favoriteGenres
            }
            if (favoriteArtists.isNotEmpty()) {
                val existing = prefs[PreferencesKeys.KEY_FAVORITE_ARTISTS] ?: emptySet()
                prefs[PreferencesKeys.KEY_FAVORITE_ARTISTS] = existing + favoriteArtists
            }
        }
    }

    suspend fun removeRecentSearchItem(id: String) {
        context.dataStore.edit { prefs ->
            val jsonStr = prefs[PreferencesKeys.KEY_RECENT_SEARCHES] ?: return@edit
            try {
                val array = JSONArray(jsonStr)
                val outArray = JSONArray()
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    if (obj.optString("id") != id) {
                        outArray.put(obj)
                    }
                }
                prefs[PreferencesKeys.KEY_RECENT_SEARCHES] = outArray.toString()
            } catch (_: Exception) {}
        }
    }

    suspend fun clearRecentSearches() {
        context.dataStore.edit { prefs ->
            prefs.remove(PreferencesKeys.KEY_RECENT_SEARCHES)
        }
    }

    val userNameFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[PreferencesKeys.KEY_USER_NAME] ?: ""
    }

    val hasPromptedNameFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[PreferencesKeys.KEY_HAS_PROMPTED_NAME] ?: false
    }

    suspend fun setUserName(name: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_USER_NAME] = name.trim()
            preferences[PreferencesKeys.KEY_HAS_PROMPTED_NAME] = true
        }
    }

    suspend fun setHasPromptedName(prompted: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_HAS_PROMPTED_NAME] = prompted
        }
    }

    val userSettingsFlow: Flow<UserSettings> = context.dataStore.data.map { preferences ->
        val defaultCountry = MusicPreferenceCatalog.getDefaultCountry()
        UserSettings(
            isAutoRecordEnabled = preferences[PreferencesKeys.KEY_AUTO_RECORD] ?: true,
            silenceTimeoutSeconds = preferences[PreferencesKeys.KEY_SILENCE_TIMEOUT] ?: 7,
            minRecordingDurationSeconds = preferences[PreferencesKeys.KEY_MIN_DURATION] ?: 3,
            audioQualityBitrateKbps = preferences[PreferencesKeys.KEY_AUDIO_BITRATE] ?: 256,
            autoCleanupDays = preferences[PreferencesKeys.KEY_AUTO_CLEANUP_DAYS] ?: 0,
            isSmartSongSplitEnabled = preferences[PreferencesKeys.KEY_SMART_SONG_SPLIT] ?: true,
            isNoiseAndAdFilterEnabled = preferences[PreferencesKeys.KEY_NOISE_AD_FILTER] ?: true,
            isDataSaverEnabled = preferences[PreferencesKeys.KEY_DATA_SAVER] ?: false,
            isSongPreviewSkipSaverEnabled = preferences[PreferencesKeys.KEY_SONG_PREVIEW_SKIP_SAVER] ?: false,
            isVibeFlowAutoQueueEnabled = preferences[PreferencesKeys.KEY_VIBE_FLOW_AUTO_QUEUE] ?: true,
            isPersonalizedRecommendationsEnabled = preferences[PreferencesKeys.KEY_PERSONALIZED_RECOMMENDATIONS] ?: true,
            isSearchOriginalOnly = preferences[PreferencesKeys.KEY_SEARCH_ORIGINAL_ONLY] ?: true,
            isPersonalizedSearchEnabled = preferences[PreferencesKeys.KEY_PERSONALIZED_SEARCH] ?: true,
            isOnboardingCompleted = preferences[PreferencesKeys.KEY_ONBOARDING_COMPLETED] ?: false,
            userCountryCode = preferences[PreferencesKeys.KEY_USER_COUNTRY_CODE] ?: defaultCountry.code,
            userCountryName = preferences[PreferencesKeys.KEY_USER_COUNTRY_NAME] ?: defaultCountry.name,
            primaryLanguage = preferences[PreferencesKeys.KEY_PRIMARY_LANGUAGE] ?: "Hindi",
            preferredLanguages = preferences[PreferencesKeys.KEY_PREFERRED_LANGUAGES] ?: setOf("Hindi", "Gujarati"),
            favoriteGenres = preferences[PreferencesKeys.KEY_FAVORITE_GENRES] ?: setOf("Bollywood", "Gujarati", "Romantic", "Pop"),
            favoriteArtists = preferences[PreferencesKeys.KEY_FAVORITE_ARTISTS] ?: emptySet()
        )
    }

    val isOnboardingCompletedFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[PreferencesKeys.KEY_ONBOARDING_COMPLETED] ?: false
    }

    val userCountryFlow: Flow<Pair<String, String>> = context.dataStore.data.map { prefs ->
        val defaultCountry = MusicPreferenceCatalog.getDefaultCountry()
        val code = prefs[PreferencesKeys.KEY_USER_COUNTRY_CODE] ?: defaultCountry.code
        val name = prefs[PreferencesKeys.KEY_USER_COUNTRY_NAME] ?: defaultCountry.name
        Pair(code, name)
    }

    val primaryLanguageFlow: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[PreferencesKeys.KEY_PRIMARY_LANGUAGE] ?: "Hindi"
    }

    val preferredLanguagesFlow: Flow<Set<String>> = context.dataStore.data.map { prefs ->
        prefs[PreferencesKeys.KEY_PREFERRED_LANGUAGES] ?: setOf("Hindi", "Gujarati", "English")
    }

    val favoriteGenresFlow: Flow<Set<String>> = context.dataStore.data.map { prefs ->
        prefs[PreferencesKeys.KEY_FAVORITE_GENRES] ?: setOf("Bollywood", "Gujarati", "Romantic", "Pop")
    }

    val favoriteArtistsFlow: Flow<Set<String>> = context.dataStore.data.map { prefs ->
        prefs[PreferencesKeys.KEY_FAVORITE_ARTISTS] ?: emptySet()
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.KEY_ONBOARDING_COMPLETED] = completed
        }
    }

    suspend fun setUserCountry(code: String, name: String) {
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.KEY_USER_COUNTRY_CODE] = code
            prefs[PreferencesKeys.KEY_USER_COUNTRY_NAME] = name
        }
    }

    suspend fun setMusicLanguages(primary: String, preferred: Set<String>) {
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.KEY_PRIMARY_LANGUAGE] = primary
            prefs[PreferencesKeys.KEY_PREFERRED_LANGUAGES] = preferred
        }
    }

    suspend fun setFavoriteGenres(genres: Set<String>) {
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.KEY_FAVORITE_GENRES] = genres
        }
    }

    suspend fun setFavoriteArtists(artists: Set<String>) {
        context.dataStore.edit { prefs ->
            prefs[PreferencesKeys.KEY_FAVORITE_ARTISTS] = artists
        }
    }

    suspend fun setSearchOriginalOnly(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_SEARCH_ORIGINAL_ONLY] = enabled
        }
    }

    suspend fun setPersonalizedSearchEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_PERSONALIZED_SEARCH] = enabled
        }
    }

    suspend fun setVibeFlowAutoQueueEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_VIBE_FLOW_AUTO_QUEUE] = enabled
        }
    }

    suspend fun setPersonalizedRecommendationsEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_PERSONALIZED_RECOMMENDATIONS] = enabled
        }
    }

    suspend fun setDataSaverEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_DATA_SAVER] = enabled
        }
    }

    suspend fun setSongPreviewSkipSaverEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_SONG_PREVIEW_SKIP_SAVER] = enabled
        }
    }

    suspend fun setAutoRecordEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_AUTO_RECORD] = enabled
        }
    }

    suspend fun setSilenceTimeout(seconds: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_SILENCE_TIMEOUT] = seconds
        }
    }

    suspend fun setMinRecordingDuration(seconds: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_MIN_DURATION] = seconds
        }
    }

    suspend fun setAudioQualityBitrate(bitrateKbps: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_AUDIO_BITRATE] = bitrateKbps
        }
    }

    suspend fun setAutoCleanupDays(days: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_AUTO_CLEANUP_DAYS] = days
        }
    }

    suspend fun setSmartSongSplitEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_SMART_SONG_SPLIT] = enabled
        }
    }

    suspend fun setNoiseAndAdFilterEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_NOISE_AD_FILTER] = enabled
        }
    }
}
