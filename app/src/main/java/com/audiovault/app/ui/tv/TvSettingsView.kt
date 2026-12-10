package com.audiovault.app.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.audiovault.app.core.recommendation.VibeCategory
import com.audiovault.app.core.sync.TvSyncUiState
import com.audiovault.app.data.repository.UserSettings
import com.audiovault.app.ui.recordings.RecordingsViewModel
import com.audiovault.app.ui.theme.SpotifyGreenBright
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 10-Foot TV Settings Screen for Recordify TV.
 * Built according to Sections 8 and 18 of the Spotify TV specification:
 * - Country & Regional preferences picker.
 * - Preferred music languages selector.
 * - Preferred mood selector.
 * - Audio Playback & Streaming settings.
 * - Listening History management with clear action.
 * - About Recordify TV information.
 */
@Composable
fun TvSettingsView(
    viewModel: RecordingsViewModel,
    userSettings: UserSettings,
    modifier: Modifier = Modifier,
    firstFocusRequester: FocusRequester = remember { FocusRequester() },
    onNavigateUpToHeader: () -> Unit = {}
) {
    var historyClearedMessage by remember { mutableStateOf(false) }
    val syncState by viewModel.tvSyncState.collectAsState()
    val pairConfig by viewModel.tvPairConfig.collectAsState()
    var codeInput by remember { mutableStateOf("") }
    var manualIpInput by remember { mutableStateOf("") }
    var showManualIp by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        contentPadding = PaddingValues(top = 28.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp)
    ) {
        item {
            TvShelfHeader(
                title = "Settings & Preferences",
                subtitle = "Link Mobile Recordify, configure audio output, and customize taste profile"
            )
        }

        // -------------------------------------------------------------
        // 0. CONNECT WITH MOBILE RECORDIFY (PAIRING CODE SYNC)
        // -------------------------------------------------------------
        item {
            Column {
                Text(
                    text = "CONNECT MOBILE RECORDIFY (FULL DATA & SONGS SYNC)",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = SpotifyGreenBright,
                        letterSpacing = 1.sp
                    ),
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF141B16),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (pairConfig.isPaired) SpotifyGreenBright.copy(alpha = 0.55f) else Color(0xFF2C2C2C)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (pairConfig.isPaired) {
                            // Paired Mobile View
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        shape = CircleShape,
                                        color = SpotifyGreenBright.copy(alpha = 0.2f),
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.PhoneAndroid, contentDescription = null, tint = SpotifyGreenBright)
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Column {
                                        Text(
                                            text = "Connected: ${pairConfig.deviceName.ifBlank { "Mobile Recordify" }}",
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                        )
                                        val lastSyncLabel = if (pairConfig.lastSyncTimestampMs > 0L) {
                                            SimpleDateFormat("dd MMM, h:mm a", Locale.getDefault()).format(Date(pairConfig.lastSyncTimestampMs))
                                        } else {
                                            "Ready to sync"
                                        }
                                        val statsSuffix = when (val st = syncState) {
                                            is TvSyncUiState.Connected -> " • ${st.syncedSongsCount} songs, ${st.syncedPlaylistsCount} playlists"
                                            else -> ""
                                        }
                                        Text(
                                            text = "Code ${pairConfig.pairCode} • Last synced: $lastSyncLabel$statsSuffix",
                                            style = MaterialTheme.typography.bodySmall.copy(color = Color(0xFFB3B3B3))
                                        )
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = SpotifyGreenBright,
                                        modifier = Modifier
                                            .focusRequester(firstFocusRequester)
                                            .onKeyEvent { keyEvent ->
                                                if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.DirectionUp) {
                                                    onNavigateUpToHeader()
                                                    true
                                                } else false
                                            }
                                            .tvRemoteFocusable(
                                                onClick = { viewModel.syncTvWithPairedMobile() },
                                                shape = RoundedCornerShape(20.dp),
                                                isLeftBoundary = true
                                            )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (syncState is TvSyncUiState.Syncing || syncState is TvSyncUiState.Connecting) {
                                                CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                            } else {
                                                Icon(Icons.Default.Sync, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = if (syncState is TvSyncUiState.Syncing) "Syncing..." else "Sync Now",
                                                color = Color.Black,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp
                                            )
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = Color(0xFF2A181D),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE91E63).copy(alpha = 0.5f)),
                                        modifier = Modifier
                                            .onKeyEvent { keyEvent ->
                                                if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.DirectionUp) {
                                                    onNavigateUpToHeader()
                                                    true
                                                } else false
                                            }
                                            .tvRemoteFocusable(
                                                onClick = {
                                                    codeInput = ""
                                                    viewModel.disconnectTvFromMobile()
                                                },
                                                shape = RoundedCornerShape(20.dp),
                                                isRightBoundary = true
                                            )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Default.LinkOff, contentDescription = null, tint = Color(0xFFE91E63), modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Disconnect",
                                                color = Color(0xFFE91E63),
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            // Unpaired Code Entry View (100% TV Remote D-Pad Keypad — No Text Field Trap)
                            Column {
                                Text(
                                    text = "Enter 6-Digit Code from Mobile Settings",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Open Recordify on your phone -> Settings -> Connect to Recordify TV. Both devices must be on the same Wi-Fi.",
                                    style = MaterialTheme.typography.bodySmall.copy(color = Color(0xFFB3B3B3))
                                )
                            }

                            // 6-Digit Visual PIN Display Boxes
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                repeat(6) { slotIndex ->
                                    val ch = codeInput.getOrNull(slotIndex)?.toString() ?: ""
                                    val isNext = slotIndex == codeInput.length
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xFF1F1F1F),
                                        border = androidx.compose.foundation.BorderStroke(
                                            width = if (isNext) 2.dp else 1.dp,
                                            color = if (ch.isNotEmpty()) SpotifyGreenBright else if (isNext) Color.White else Color(0xFF333333)
                                        ),
                                        modifier = Modifier.size(width = 48.dp, height = 54.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = if (ch.isNotEmpty()) ch else "•",
                                                color = if (ch.isNotEmpty()) Color.White else Color(0xFF555555),
                                                fontSize = 22.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                    }
                                }
                            }

                            // D-Pad Friendly On-Screen Number Row (1-9, 0, Backspace)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val digits = (1..9).toList() + listOf(0)
                                items(digits) { digit ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color(0xFF222222),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF333333)),
                                        modifier = Modifier
                                            .size(46.dp)
                                            .then(if (digit == 1) Modifier.focusRequester(firstFocusRequester) else Modifier)
                                            .onKeyEvent { keyEvent ->
                                                if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.DirectionUp) {
                                                    onNavigateUpToHeader()
                                                    true
                                                } else false
                                            }
                                            .tvRemoteFocusable(
                                                onClick = {
                                                    if (codeInput.length < 6) {
                                                        codeInput += digit.toString()
                                                    }
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                isLeftBoundary = digit == 1
                                            )
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = digit.toString(),
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 17.sp
                                            )
                                        }
                                    }
                                }
                                item {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color(0xFF282020),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF443333)),
                                        modifier = Modifier
                                            .height(46.dp)
                                            .onKeyEvent { keyEvent ->
                                                if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.DirectionUp) {
                                                    onNavigateUpToHeader()
                                                    true
                                                } else false
                                            }
                                            .tvRemoteFocusable(
                                                onClick = {
                                                    if (codeInput.isNotEmpty()) {
                                                        codeInput = codeInput.dropLast(1)
                                                    }
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                isRightBoundary = true
                                            )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Default.Backspace, contentDescription = "Backspace", tint = Color.White, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }

                            // Connect + Clear + Manual IP Action Row
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(24.dp),
                                    color = if (codeInput.length == 6) SpotifyGreenBright else Color(0xFF282828),
                                    modifier = Modifier.tvRemoteFocusable(
                                        onClick = {
                                            viewModel.pairTvWithMobileCode(codeInput, manualIpInput)
                                        },
                                        shape = RoundedCornerShape(24.dp),
                                        isLeftBoundary = true
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (syncState is TvSyncUiState.Connecting || syncState is TvSyncUiState.Syncing) {
                                            CircularProgressIndicator(
                                                color = if (codeInput.length == 6) Color.Black else Color.White,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.Link,
                                                contentDescription = null,
                                                tint = if (codeInput.length == 6) Color.Black else Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Connect & Sync",
                                            color = if (codeInput.length == 6) Color.Black else Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(24.dp),
                                    color = Color(0xFF1F1F1F),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF333333)),
                                    modifier = Modifier.tvRemoteFocusable(
                                        onClick = { codeInput = "" },
                                        shape = RoundedCornerShape(24.dp)
                                    )
                                ) {
                                    Text(
                                        text = "Clear Code",
                                        color = Color(0xFFB3B3B3),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(24.dp),
                                    color = if (showManualIp) Color(0xFF282828) else Color(0xFF1F1F1F),
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.dp,
                                        if (showManualIp) SpotifyGreenBright else Color(0xFF333333)
                                    ),
                                    modifier = Modifier.tvRemoteFocusable(
                                        onClick = { showManualIp = !showManualIp },
                                        shape = RoundedCornerShape(24.dp),
                                        isRightBoundary = true
                                    )
                                ) {
                                    Text(
                                        text = if (showManualIp) "Hide IP" else "Manual IP",
                                        color = if (showManualIp) SpotifyGreenBright else Color(0xFFB3B3B3),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                    )
                                }
                            }

                            if (showManualIp) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Phone Wi-Fi IP: ${manualIpInput.ifBlank { "192.168.1.x" }}",
                                        color = SpotifyGreenBright,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        val ipKeys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0", ".")
                                        items(ipKeys) { keyChar ->
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = Color(0xFF222222),
                                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF333333)),
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .tvRemoteFocusable(
                                                        onClick = {
                                                            if (manualIpInput.length < 15) {
                                                                manualIpInput += keyChar
                                                            }
                                                        },
                                                        shape = RoundedCornerShape(8.dp),
                                                        isLeftBoundary = keyChar == "1"
                                                    )
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(text = keyChar, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                                }
                                            }
                                        }
                                        item {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = Color(0xFF282020),
                                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF443333)),
                                                modifier = Modifier
                                                    .height(40.dp)
                                                    .tvRemoteFocusable(
                                                        onClick = {
                                                            if (manualIpInput.isNotEmpty()) {
                                                                manualIpInput = manualIpInput.dropLast(1)
                                                            }
                                                        },
                                                        shape = RoundedCornerShape(8.dp),
                                                        isRightBoundary = true
                                                    )
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(Icons.Default.Backspace, contentDescription = "Backspace IP", tint = Color.White, modifier = Modifier.size(14.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Sync Status Message (Connecting / Syncing / Error)
                        when (val st = syncState) {
                            is TvSyncUiState.Connecting -> {
                                Text(text = st.message, color = SpotifyGreenBright, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            }
                            is TvSyncUiState.Syncing -> {
                                Text(text = "Syncing all songs, playlists & preferences from ${st.deviceName}...", color = SpotifyGreenBright, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            }
                            is TvSyncUiState.Error -> {
                                Text(text = st.message, color = Color(0xFFFF6B81), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            }
                            is TvSyncUiState.Connected -> {
                                if (!pairConfig.isPaired) Unit else {
                                    Text(
                                        text = "All Mobile Recordify songs (${st.syncedSongsCount}) & playlists (${st.syncedPlaylistsCount}) are synced on TV!",
                                        color = SpotifyGreenBright,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            TvSyncUiState.Idle -> Unit
                        }
                    }
                }
            }
        }

        // -------------------------------------------------------------
        // 1. COUNTRY SELECTION SECTION
        // -------------------------------------------------------------
        item {
            Column {
                Text(
                    text = "COUNTRY & REGIONAL DISCOVERY",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF888888),
                        letterSpacing = 1.sp
                    ),
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                val countryList = listOf(
                    Triple("IN", "India", "🇮🇳"),
                    Triple("US", "United States", "🇺🇸"),
                    Triple("GB", "United Kingdom", "🇬🇧"),
                    Triple("KR", "South Korea", "🇰🇷"),
                    Triple("JP", "Japan", "🇯🇵"),
                    Triple("BR", "Brazil", "🇧🇷"),
                    Triple("AE", "United Arab Emirates", "🇦🇪"),
                    Triple("ES", "Spain", "🇪🇸"),
                    Triple("CA", "Canada", "🇨🇦"),
                    Triple("AU", "Australia", "🇦🇺"),
                    Triple("DE", "Germany", "🇩🇪"),
                    Triple("FR", "France", "🇫🇷")
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(countryList) { (code, name, flag) ->
                        val isSelected = userSettings.userCountryCode.equals(code, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) SpotifyGreenBright.copy(alpha = 0.2f) else Color(0xFF181818),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isSelected) SpotifyGreenBright else Color(0xFF2C2C2C)
                            ),
                            modifier = Modifier.tvRemoteFocusable(
                                onClick = { viewModel.setUserCountry(code, name) },
                                shape = RoundedCornerShape(12.dp),
                                focusScale = 1.05f
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(text = flag, fontSize = 20.sp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = name,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) SpotifyGreenBright else Color.White
                                        )
                                    )
                                    Text(
                                        text = "Code: $code",
                                        style = MaterialTheme.typography.labelSmall.copy(color = Color(0xFF888888))
                                    )
                                }
                                if (isSelected) {
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Icon(Icons.Default.Check, contentDescription = null, tint = SpotifyGreenBright, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // -------------------------------------------------------------
        // 2. PREFERRED MUSIC LANGUAGES
        // -------------------------------------------------------------
        item {
            Column {
                Text(
                    text = "PREFERRED MUSIC LANGUAGES",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF888888),
                        letterSpacing = 1.sp
                    ),
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                val languages = listOf("Hindi", "English", "Punjabi", "Gujarati", "Tamil", "Telugu", "Spanish")

                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(languages) { lang ->
                        val isSelected = userSettings.primaryLanguage.equals(lang, ignoreCase = true) ||
                                userSettings.preferredLanguages.contains(lang)
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (isSelected) SpotifyGreenBright.copy(alpha = 0.25f) else Color(0xFF181818),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isSelected) SpotifyGreenBright else Color(0xFF2C2C2C)
                            ),
                            modifier = Modifier.tvRemoteFocusable(
                                onClick = {
                                    val currentPreferred = userSettings.preferredLanguages.toMutableSet()
                                    if (isSelected && currentPreferred.size > 1) {
                                        currentPreferred.remove(lang)
                                    } else {
                                        currentPreferred.add(lang)
                                    }
                                    viewModel.setMusicLanguages(lang, currentPreferred)
                                },
                                shape = RoundedCornerShape(20.dp)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = lang,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) SpotifyGreenBright else Color.White
                                    )
                                )
                                if (isSelected) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(Icons.Default.Check, contentDescription = null, tint = SpotifyGreenBright, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // -------------------------------------------------------------
        // 3. AUDIO PLAYBACK & STREAMING PREFERENCES
        // -------------------------------------------------------------
        item {
            Column {
                Text(
                    text = "AUDIO QUALITY & PLAYBACK ENGINE",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF888888),
                        letterSpacing = 1.sp
                    ),
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF161616),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF282828)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(text = "Streaming Quality", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold, color = Color.White))
                                Text(text = "Android Media3 ExoPlayer Lossless Output", style = MaterialTheme.typography.bodySmall.copy(color = Color(0xFF888888)))
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SpotifyGreenBright.copy(alpha = 0.2f),
                                border = androidx.compose.foundation.BorderStroke(1.dp, SpotifyGreenBright.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = "320 KBPS MASTER",
                                    color = SpotifyGreenBright,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(text = "Audio Normalization & Volume Leveling", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold, color = Color.White))
                                Text(text = "Automatically balances volume levels across dynamic tracks", style = MaterialTheme.typography.bodySmall.copy(color = Color(0xFF888888)))
                            }
                            Text(text = "Active", color = SpotifyGreenBright, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        // -------------------------------------------------------------
        // 4. LISTENING HISTORY & CACHE MANAGEMENT
        // -------------------------------------------------------------
        item {
            Column {
                Text(
                    text = "DATA & LISTENING HISTORY",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF888888),
                        letterSpacing = 1.sp
                    ),
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF161616),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF282828)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvRemoteFocusable(
                            onClick = {
                                viewModel.clearListeningHistoryAndReset()
                                historyClearedMessage = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            isLeftBoundary = true,
                            isRightBoundary = true,
                            isBottomBoundary = true
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFE91E63))
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "Clear Listening History & Reset Taste",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                )
                                Text(
                                    text = if (historyClearedMessage) "Listening history reset successfully!" else "Wipes playback history and recalculates fresh recommendations",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = if (historyClearedMessage) SpotifyGreenBright else Color(0xFF888888)
                                    )
                                )
                            }
                        }

                        Text(
                            text = "Reset",
                            color = Color(0xFFE91E63),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        // -------------------------------------------------------------
        // 5. ABOUT RECORDIFY TV
        // -------------------------------------------------------------
        item {
            Column {
                Text(
                    text = "ABOUT RECORDIFY TV",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF888888),
                        letterSpacing = 1.sp
                    ),
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF161616),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF282828)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = "Application", color = Color(0xFF888888), fontSize = 13.sp)
                            Text(text = "Recordify TV Edition", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = "Version", color = Color(0xFF888888), fontSize = 13.sp)
                            Text(text = "2.4.0 (Lossless Master Build)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = "Audio Architecture", color = Color(0xFF888888), fontSize = 13.sp)
                            Text(text = "Android Media3 ExoPlayer • Clean Architecture", color = SpotifyGreenBright, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}
