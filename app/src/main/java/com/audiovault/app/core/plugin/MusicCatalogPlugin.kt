package com.audiovault.app.core.plugin

import android.content.Context
import android.util.Log
import com.audiovault.app.core.online.SpotifyHomeContent
import com.audiovault.app.core.online.SpotifyLiveHomeSync

/**
 * Stremio / HynStream-style modular catalog plugin interface for fetching live music home feeds,
 * trending tracks, charts, and playlists on every app open.
 */
interface MusicCatalogPlugin {
    val id: String
    val displayName: String
    val version: String

    fun getInstantCachedCatalog(context: Context): SpotifyHomeContent?
    suspend fun fetchLiveCatalog(context: Context, forceRefresh: Boolean = true): SpotifyHomeContent?
}

/**
 * Live Spotify Home Catalog Plugin.
 * Connects directly to https://open.spotify.com/ (Pathfinder GraphQL + live flagship embeds)
 * every time the app opens so Top & New Spotify tracks, charts, albums, and radios stay fresh.
 */
object SpotifyLiveHomePlugin : MusicCatalogPlugin {
    override val id: String = "com.audiovault.plugin.spotify_live"
    override val displayName: String = "Spotify Live Home Plugin"
    override val version: String = "1.0.0"

    override fun getInstantCachedCatalog(context: Context): SpotifyHomeContent? {
        return SpotifyLiveHomeSync.getInstantDiskCache(context)
    }

    override suspend fun fetchLiveCatalog(context: Context, forceRefresh: Boolean): SpotifyHomeContent? {
        return SpotifyLiveHomeSync.getLiveDailyHomeContent(
            context = context,
            forceRefresh = forceRefresh
        )
    }
}

/**
 * Central plugin registry managing all active music catalog plugins.
 */
object PluginRegistry {
    private const val TAG = "Recordify/PluginRegistry"

    private val plugins: List<MusicCatalogPlugin> = listOf(
        SpotifyLiveHomePlugin
    )

    fun getEnabledPlugins(): List<MusicCatalogPlugin> = plugins

    fun getInstantSpotifyHomeCache(context: Context): SpotifyHomeContent? {
        return SpotifyLiveHomePlugin.getInstantCachedCatalog(context)
    }

    suspend fun fetchFreshSpotifyHome(context: Context, forceRefresh: Boolean = true): SpotifyHomeContent? {
        return try {
            SpotifyLiveHomePlugin.fetchLiveCatalog(context, forceRefresh = forceRefresh)
        } catch (e: Exception) {
            Log.w(TAG, "Plugin ${SpotifyLiveHomePlugin.id} failed: ${e.message}")
            null
        }
    }
}
