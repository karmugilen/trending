package app.karmugil.trending.ui.motion

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import app.karmugil.trending.ui.LocalReduceMotion
import kotlinx.coroutines.flow.collectLatest

/** Semantic light haptic cues that respect the Android system haptic setting. */
enum class HapticKind {
    TAP,
    TAB_CHANGE,
    SAVE,
    MUTE,
    REFRESH,
    TOGGLE,
    LONG_PRESS,
}

/**
 * Returns a stable light-haptic dispatcher backed by [android.view.View.performHapticFeedback]
 * without `FLAG_IGNORE_GLOBAL_SETTING`, so it always honours the system haptic setting.
 */
@Composable
fun rememberHapticFeedback(): (HapticKind) -> Unit {
    val view = LocalView.current
    return remember(view) {
        { kind ->
            val constant = when (kind) {
                HapticKind.TAB_CHANGE,
                HapticKind.TOGGLE,
                -> HapticFeedbackConstants.CLOCK_TICK

                HapticKind.SAVE ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        HapticFeedbackConstants.CONFIRM
                    } else {
                        HapticFeedbackConstants.CONTEXT_CLICK
                    }

                HapticKind.MUTE ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        HapticFeedbackConstants.REJECT
                    } else {
                        HapticFeedbackConstants.CONTEXT_CLICK
                    }

                HapticKind.REFRESH ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        HapticFeedbackConstants.GESTURE_START
                    } else {
                        HapticFeedbackConstants.CONTEXT_CLICK
                    }

                HapticKind.LONG_PRESS -> HapticFeedbackConstants.LONG_PRESS
                HapticKind.TAP -> HapticFeedbackConstants.CONTEXT_CLICK
            }
            view.performHapticFeedback(constant)
        }
    }
}

/**
 * Visible touch feedback within one frame on buttons, chips, tiles, and rows.
 *
 * Runs strictly in the layer phase (`graphicsLayer`) so pressing never recomposes
 * the target or triggers relayout. Skipped cleanly when [LocalReduceMotion] is on.
 */
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.96f,
    pressedAlpha: Float = 0.92f,
    enabled: Boolean = true,
): Modifier = composed {
    val reduceMotion = LocalReduceMotion.current
    val scale = remember { Animatable(1f) }
    val alpha = remember { Animatable(1f) }

    LaunchedEffect(interactionSource, enabled, reduceMotion, pressedScale, pressedAlpha) {
        if (!enabled || reduceMotion) {
            scale.snapTo(1f)
            alpha.snapTo(1f)
            return@LaunchedEffect
        }
        interactionSource.interactions.collectLatest { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    // Immediate first-frame visual dip.
                    scale.snapTo(pressedScale)
                    alpha.snapTo(pressedAlpha)
                }
                is PressInteraction.Release,
                is PressInteraction.Cancel,
                -> {
                    alpha.snapTo(1f)
                    scale.animateTo(1f, MotionSpecs.snappySpring(reduceMotion = false))
                }
            }
        }
    }

    if (reduceMotion) {
        this
    } else {
        this.graphicsLayer {
            val s = scale.value
            scaleX = s
            scaleY = s
            this.alpha = alpha.value
        }
    }
}
