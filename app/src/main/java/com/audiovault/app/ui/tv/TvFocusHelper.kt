package com.audiovault.app.ui.tv

import android.content.Context
import android.content.res.Configuration
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Utility to detect whether the current Android device is an Android TV / Google TV / Set-top box.
 */
fun isTvDevice(context: Context): Boolean {
    val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? android.app.UiModeManager
    if (uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) return true
    return context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
}

/**
 * Single-node Spotify TV D-Pad Focus Modifier.
 * Uses ONE authoritative FocusTargetNode (never nesting clickable+focusable) so focus changes,
 * white focus rings, spring scale animation, repeat-click protection, and directional clamping
 * work predictably across every Android TV remote without touch-mode interference.
 */
@Composable
fun Modifier.tvRemoteFocusable(
    onClick: () -> Unit,
    shape: Shape = RoundedCornerShape(10.dp),
    focusScale: Float = 1.04f,
    focusBorderWidth: Dp = 2.dp,
    focusBorderColor: Color = Color.White,
    unfocusedBorderColor: Color = Color.Transparent,
    focusedBackgroundColor: Color = Color.Transparent,
    unfocusedBackgroundColor: Color = Color.Transparent,
    elevationOnFocus: Dp = 0.dp,
    focusRequester: FocusRequester? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    isLeftBoundary: Boolean = false,
    isRightBoundary: Boolean = false,
    isTopBoundary: Boolean = false,
    isBottomBoundary: Boolean = false
): Modifier {
    var isFocused by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (isFocused) focusScale else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "tv_scale"
    )

    val borderColor by animateColorAsState(
        targetValue = if (isFocused) focusBorderColor else unfocusedBorderColor,
        label = "tv_border_color"
    )

    val backgroundColor by animateColorAsState(
        targetValue = if (isFocused) focusedBackgroundColor else unfocusedBackgroundColor,
        label = "tv_bg_color"
    )

    val currentElevation by animateFloatAsState(
        targetValue = if (isFocused) elevationOnFocus.value else 0f,
        label = "tv_elevation"
    )

    val interactionSource = remember { MutableInteractionSource() }

    return this
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .onFocusChanged { state ->
            val active = state.isFocused || state.hasFocus
            if (isFocused != active) {
                isFocused = active
                onFocusChanged?.invoke(active)
            }
        }
        .scale(scale)
        .then(if (currentElevation > 0f) Modifier.shadow(currentElevation.dp, shape = shape) else Modifier)
        .then(
            if (focusedBackgroundColor != Color.Transparent || unfocusedBackgroundColor != Color.Transparent) {
                Modifier.background(backgroundColor, shape = shape)
            } else {
                Modifier
            }
        )
        .border(width = if (isFocused) focusBorderWidth else 1.dp, color = borderColor, shape = shape)
        .onKeyEvent { keyEvent ->
            if (keyEvent.type == KeyEventType.KeyDown) {
                val repeatCount = (keyEvent.nativeKeyEvent as? AndroidKeyEvent)?.repeatCount ?: 0
                when (keyEvent.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (repeatCount == 0) {
                            onClick()
                        }
                        true
                    }
                    Key.DirectionLeft -> isLeftBoundary
                    Key.DirectionRight -> isRightBoundary
                    Key.DirectionUp -> isTopBoundary
                    Key.DirectionDown -> isBottomBoundary
                    else -> false
                }
            } else false
        }
        .focusable(interactionSource = interactionSource)
        .pointerInput(onClick) {
            detectTapGestures {
                onClick()
            }
        }
}
