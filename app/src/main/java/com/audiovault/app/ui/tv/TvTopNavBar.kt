package com.audiovault.app.ui.tv

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import com.audiovault.app.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.audiovault.app.ui.components.TrackCoverArt
import com.audiovault.app.ui.theme.SpotifyGreenBright

/**
 * Global Top Navigation Bar for Recordify TV.
 * Authentically replicated from Spotify TV design (Reference Photos):
 * - Top-Left: Interactive Now Playing Mini Widget Pill with artwork, title/artist, and live equalizer bars.
 * - Top-Center: Horizontal Nav Tabs (Home, Search, Your Library) with pill focus states.
 * - Top-Right: Green Action Pill ("Settings") and User Profile Initial Circle ("H").
 */
@Composable
fun TvTopNavBar(
    selectedTab: TvNavTab,
    onTabSelected: (TvNavTab) -> Unit,
    activeTrackTitle: String?,
    activeTrackArtist: String?,
    activeTrackArtUrl: String?,
    isPlaying: Boolean,
    onOpenNowPlaying: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateDown: (TvNavTab) -> Unit = {},
    homeFocusRequester: FocusRequester? = null,
    searchFocusRequester: FocusRequester? = null,
    libraryFocusRequester: FocusRequester? = null,
    settingsFocusRequester: FocusRequester? = null,
    nowPlayingFocusRequester: FocusRequester? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp)
            .background(Color(0xFF0C0C0C))
            .padding(horizontal = 64.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // -----------------------------------------------------------------
        // 1. TOP-LEFT: NOW PLAYING PILL WIDGET / BRAND LOGO
        // -----------------------------------------------------------------
        Box(
            modifier = Modifier.width(260.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (!activeTrackTitle.isNullOrBlank()) {
                // Interactive Now Playing Mini Rectangle Widget
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF1E1E1E),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF333333)),
                    modifier = Modifier
                        .height(48.dp)
                        .then(if (nowPlayingFocusRequester != null) Modifier.focusRequester(nowPlayingFocusRequester) else Modifier)
                        .onKeyEvent { keyEvent ->
                            if (keyEvent.type == KeyEventType.KeyDown) {
                                when (keyEvent.key) {
                                    Key.DirectionUp, Key.DirectionLeft -> true // Top & Left clamped
                                    Key.DirectionRight -> {
                                        try {
                                            homeFocusRequester?.requestFocus()
                                            true
                                        } catch (_: Exception) { false }
                                    }
                                    Key.DirectionDown -> {
                                        onNavigateDown(selectedTab)
                                        true
                                    }
                                    else -> false
                                }
                            } else false
                        }
                        .tvRemoteFocusable(
                            onClick = onOpenNowPlaying,
                            shape = RoundedCornerShape(8.dp),
                            focusScale = 1.05f,
                            focusBorderWidth = 2.dp,
                            focusBorderColor = Color.White,
                            focusedBackgroundColor = Color.White.copy(alpha = 0.2f)
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TrackCoverArt(
                            albumArtPath = activeTrackArtUrl,
                            title = activeTrackTitle,
                            artist = activeTrackArtist,
                            size = 36.dp,
                            shape = RoundedCornerShape(6.dp)
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        Column(
                            modifier = Modifier.weight(1f, fill = false),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = activeTrackTitle,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    fontSize = 11.sp
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = activeTrackArtist ?: "Recordify TV",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = Color(0xFFAAAAAA),
                                    fontSize = 10.sp
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        // Animated Green Audio Equalizer Bars
                        TvEqualizerBars(
                            isPlaying = isPlaying,
                            modifier = Modifier.size(width = 16.dp, height = 14.dp),
                            color = SpotifyGreenBright
                        )
                    }
                }
            } else {
                // Branded Recordify TV Logo Indicator
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 4.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_recordify_logo_circle),
                        contentDescription = "Recordify",
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Recordify",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 20.sp
                        )
                    )
                }
            }
        }

        // -----------------------------------------------------------------
        // 2. TOP-CENTER: HORIZONTAL NAVIGATION TABS
        // -----------------------------------------------------------------
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            val navTabs = listOf(
                Triple(TvNavTab.HOME, "Home", Icons.Default.Home to homeFocusRequester),
                Triple(TvNavTab.SEARCH, "Search", Icons.Default.Search to searchFocusRequester),
                Triple(TvNavTab.LIBRARY, "Your Library", Icons.Default.LibraryMusic to libraryFocusRequester)
            )

            navTabs.forEach { (tab, label, iconAndRequester) ->
                val (icon, tabRequester) = iconAndRequester
                val isSelected = selectedTab == tab

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.Transparent,
                        modifier = Modifier
                            .height(38.dp)
                            .then(if (tabRequester != null) Modifier.focusRequester(tabRequester) else Modifier)
                            .onKeyEvent { keyEvent ->
                                if (keyEvent.type == KeyEventType.KeyDown) {
                                    when (keyEvent.key) {
                                        Key.DirectionUp -> true // Top boundary locked
                                        Key.DirectionDown -> {
                                            onTabSelected(tab)
                                            onNavigateDown(tab)
                                            true
                                        }
                                        Key.DirectionLeft -> {
                                            when (tab) {
                                                TvNavTab.HOME -> {
                                                    if (!activeTrackTitle.isNullOrBlank() && nowPlayingFocusRequester != null) {
                                                        try {
                                                            nowPlayingFocusRequester.requestFocus()
                                                        } catch (_: Exception) {}
                                                    }
                                                    true
                                                }
                                                TvNavTab.SEARCH -> {
                                                    try { homeFocusRequester?.requestFocus() } catch (_: Exception) {}
                                                    true
                                                }
                                                TvNavTab.LIBRARY -> {
                                                    try { searchFocusRequester?.requestFocus() } catch (_: Exception) {}
                                                    true
                                                }
                                                else -> false
                                            }
                                        }
                                        Key.DirectionRight -> {
                                            when (tab) {
                                                TvNavTab.HOME -> {
                                                    try { searchFocusRequester?.requestFocus() } catch (_: Exception) {}
                                                    true
                                                }
                                                TvNavTab.SEARCH -> {
                                                    try { libraryFocusRequester?.requestFocus() } catch (_: Exception) {}
                                                    true
                                                }
                                                TvNavTab.LIBRARY -> {
                                                    try { settingsFocusRequester?.requestFocus() } catch (_: Exception) {}
                                                    true
                                                }
                                                else -> false
                                            }
                                        }
                                        else -> false
                                    }
                                } else false
                            }
                            .tvRemoteFocusable(
                                onClick = {
                                    onTabSelected(tab)
                                    onNavigateDown(tab)
                                },
                                shape = RoundedCornerShape(50),
                                focusScale = 1.05f,
                                focusBorderWidth = 2.dp,
                                focusBorderColor = Color.White
                            )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = label,
                                tint = if (isSelected) Color.White else Color(0xFFB3B3B3),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color.White else Color(0xFFB3B3B3),
                                    fontSize = 14.sp
                                )
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .width(32.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color.White)
                        )
                    } else {
                        Spacer(modifier = Modifier.height(3.dp))
                    }
                }
            }
        }

        // -----------------------------------------------------------------
        // 3. TOP-RIGHT: SETTINGS GREEN PILL + PROFILE AVATAR "H"
        // -----------------------------------------------------------------
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Green Pill Action Button ("Settings" matching Spotify TV's green pill)
            Surface(
                shape = RoundedCornerShape(50),
                color = SpotifyGreenBright,
                modifier = Modifier
                    .height(38.dp)
                    .then(if (settingsFocusRequester != null) Modifier.focusRequester(settingsFocusRequester) else Modifier)
                    .onKeyEvent { keyEvent ->
                        if (keyEvent.type == KeyEventType.KeyDown) {
                            when (keyEvent.key) {
                                Key.DirectionUp, Key.DirectionRight -> true // Top & Right clamped
                                Key.DirectionLeft -> {
                                    try { libraryFocusRequester?.requestFocus() } catch (_: Exception) {}
                                    true
                                }
                                Key.DirectionDown -> {
                                    onOpenSettings()
                                    onNavigateDown(TvNavTab.SETTINGS)
                                    true
                                }
                                else -> false
                            }
                        } else false
                    }
                    .tvRemoteFocusable(
                        onClick = {
                            onOpenSettings()
                            onNavigateDown(TvNavTab.SETTINGS)
                        },
                        shape = RoundedCornerShape(50),
                        focusScale = 1.08f
                    )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Settings",
                        tint = Color.Black,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            color = Color.Black,
                            fontSize = 13.sp
                        )
                    )
                }
            }
        }
    }
}
