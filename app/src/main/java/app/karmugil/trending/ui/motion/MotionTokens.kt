package app.karmugil.trending.ui.motion

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * Shared timing and spring tokens for Trending's motion language:
 * short, springy, and quiet (150-350ms for touch responses).
 */
object MotionDuration {
    /** Immediate press-down visual confirmation (first frame). */
    const val PressDown = 55
    /** Quick release / state settle. */
    const val PressRelease = 170
    /** Chip, switch, badge, and pill state changes. */
    const val Quick = 170
    /** Top-level screen fade-through (Feed / Saved / Settings). */
    const val ScreenSwitch = 200
    /** Bottom-bar 3-dot spread from the tapped icon. */
    const val NavSpread = 230
    /** Tab underline dots flowing to a newly selected tab. */
    const val TabFlow = 250
    /** Read-progress dots filling one by one with a small pop. */
    const val ProgressPop = 280
    /** Modal sheet content staggered entrance. */
    const val SheetStagger = 290
    /** One-shot gentle ripple on empty / first-load dot scenes. */
    const val SceneRipple = 850
    /** Theme color transition. */
    const val ThemeSwap = 220
}

/** Crisp deceleration curve that feels snappy on 120Hz Nothing/CMF panels. */
val SnappyEasing: Easing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

/** Shared spring & tween factories that collapse cleanly to [snap] under Reduce Motion. */
object MotionSpecs {
    fun <T> snappySpring(reduceMotion: Boolean): AnimationSpec<T> =
        if (reduceMotion) snap() else spring(
            dampingRatio = 0.82f,
            stiffness = 560f,
        )

    fun <T> popSpring(reduceMotion: Boolean): AnimationSpec<T> =
        if (reduceMotion) snap() else spring(
            dampingRatio = 0.62f,
            stiffness = 500f,
        )

    fun <T> gentleSpring(reduceMotion: Boolean): AnimationSpec<T> =
        if (reduceMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow,
        )

    fun <T> tweenOrSnap(
        durationMillis: Int,
        reduceMotion: Boolean,
        easing: Easing = SnappyEasing,
    ): AnimationSpec<T> = if (reduceMotion || durationMillis <= 0) {
        snap()
    } else {
        tween(durationMillis = durationMillis, easing = easing)
    }

    fun <T> smoothTweenOrSnap(
        durationMillis: Int,
        reduceMotion: Boolean,
    ): AnimationSpec<T> = tweenOrSnap(durationMillis, reduceMotion, FastOutSlowInEasing)
}
