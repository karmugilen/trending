package app.karmugil.trending.ui.motion

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * Pure JVM motion maths for Trending's dot vocabulary, touch choreography,
 * and screen transitions. No Android or Compose dependencies so every curve
 * and boundary case can be verified directly in unit tests.
 */

/** One dot in a travelling loading wave. */
data class WaveDotState(
    val alpha: Float,
    val radiusScale: Float,
    /** Upward lift in `[0f, 1f]` (multiply by max lift pixels when drawing). */
    val liftFraction: Float,
)

/** One dot in the pull-to-refresh gathering ring. */
data class RingDotState(
    val x: Float,
    val y: Float,
    val alpha: Float,
    val radiusScale: Float,
)

/** One dot in the read-progress row while filling/popping. */
data class ProgressDotState(
    val fillFraction: Float,
    val popScale: Float,
)

/** One dot in the flowing tab underline cluster. */
data class FlowDotState(
    val x: Float,
    val radiusScale: Float,
    val alpha: Float,
)

/** One dot in the bottom-nav 3-dot spread indicator. */
data class NavDotState(
    val xOffset: Float,
    val radiusScale: Float,
    val alpha: Float,
)

/** Layer-phase transform for top-level screen fade-through transitions. */
data class ScreenTransitionState(
    val alpha: Float,
    val translation: Float,
    val scale: Float,
)

/** Cubic ease-out: fast departure, calm settle. Input clamped to `[0f, 1f]`. */
fun easeOutCubic(t: Float): Float {
    val c = sanitizeUnit(t)
    val inv = 1f - c
    return 1f - inv * inv * inv
}

/** Smooth sine ease-in-out. Input clamped to `[0f, 1f]`. */
fun easeInOutSine(t: Float): Float {
    val c = sanitizeUnit(t)
    return 0.5f - 0.5f * cos(c * PI.toFloat())
}

/**
 * Gentle overshoot curve used for small dot pops: rises slightly above `1f`
 * then settles cleanly to `1f` at `t == 1f`.
 */
fun easeOutBack(t: Float, overshoot: Float = 1.70158f): Float {
    val c = sanitizeUnit(t)
    val shifted = c - 1f
    val s = if (overshoot.isFinite()) overshoot.coerceIn(0f, 4f) else 1.70158f
    return 1f + (s + 1f) * shifted.pow(3) + s * shifted * shifted
}

/** Rubber-band damping for over-pull past `1f` so the refresh ring stretches gently. */
fun dampOverPull(pullFraction: Float): Float {
    if (!pullFraction.isFinite() || pullFraction <= 0f) return 0f
    if (pullFraction <= 1f) return pullFraction
    val extra = pullFraction - 1f
    return 1f + 0.35f * (1f - exp(-extra * 1.8f))
}

/**
 * Travelling wave along a horizontal row of [count] dots.
 *
 * [phase] advances continuously (wrapping modulo 1); the bright crest glides
 * left-to-right across the row, lifting and swelling the dots it passes while
 * trailing a soft wake behind it.
 */
fun loadingWaveDot(index: Int, count: Int, phase: Float): WaveDotState {
    if (count <= 0 || index !in 0 until count) {
        return WaveDotState(alpha = 0f, radiusScale = 0f, liftFraction = 0f)
    }
    val wrappedPhase = if (phase.isFinite()) ((phase % 1f) + 1f) % 1f else 0f
    // Travel across slightly padded bounds so the wave enters and exits cleanly.
    val span = count.toFloat()
    val head = -2.2f + wrappedPhase * (span + 4.4f)
    val delta = index - head
    // Slightly asymmetric Gaussian: crisp leading edge, soft trailing wake.
    val sigma = if (delta > 0f) 1.65f else 2.85f
    val norm = delta / sigma
    val crest = exp(-norm * norm).coerceIn(0f, 1f)

    // Secondary subtle shimmer ripple so the line feels alive without flickering.
    val ripple = (0.5f + 0.5f * sin(wrappedPhase * 2f * PI.toFloat() - index * 0.45f)) * 0.08f
    val energy = (crest + ripple * (1f - crest)).coerceIn(0f, 1f)

    return WaveDotState(
        alpha = (0.18f + 0.82f * energy).coerceIn(0f, 1f),
        radiusScale = (0.68f + 0.52f * crest).coerceIn(0.5f, 1.3f),
        liftFraction = crest,
    )
}

/**
 * Refresh indicator where [count] dots gather from a calm horizontal spread
 * into a crisp ring of [radius] as [pullFraction] moves `0f -> 1f`, then
 * rotate with a travelling highlight while refreshing ([spinPhase]).
 */
fun refreshRingDot(
    index: Int,
    count: Int,
    pullFraction: Float,
    spinPhase: Float,
    radius: Float,
    isRefreshing: Boolean = false,
): RingDotState {
    if (count <= 0 || index !in 0 until count || !radius.isFinite() || radius <= 0f) {
        return RingDotState(0f, 0f, 0f, 0f)
    }
    val rawPull = if (isRefreshing) {
        maxOf(1f, if (pullFraction.isFinite()) pullFraction else 1f)
    } else {
        if (pullFraction.isFinite()) pullFraction.coerceAtLeast(0f) else 0f
    }
    if (rawPull <= 0.001f) {
        return RingDotState(0f, 0f, 0f, 0f)
    }

    val gather = easeOutCubic(rawPull.coerceIn(0f, 1f))
    val elasticRadius = radius * dampOverPull(rawPull)
    val spin = if (spinPhase.isFinite()) ((spinPhase % 1f) + 1f) % 1f else 0f

    // Starting line formation: evenly spaced horizontally, gently curved inward.
    val centeredIndex = index - (count - 1) / 2f
    val startX = centeredIndex * (radius * 0.42f)
    val startY = abs(centeredIndex) * (radius * 0.08f)

    // Target ring formation starting at top (-90 deg) plus rotation.
    val baseAngle = -PI.toFloat() / 2f + (index.toFloat() / count) * 2f * PI.toFloat()
    val angle = baseAngle + (if (isRefreshing) spin * 2f * PI.toFloat() else (1f - gather) * 0.45f)
    val ringX = cos(angle) * elasticRadius
    val ringY = sin(angle) * elasticRadius

    // Stagger each dot slightly as it joins the ring.
    val dotDelay = (index.toFloat() / count) * 0.22f
    val localGather = easeOutCubic(((rawPull - dotDelay) / (1f - dotDelay).coerceAtLeast(0.1f)).coerceIn(0f, 1f))
    val x = startX + (ringX - startX) * localGather
    val y = startY + (ringY - startY) * localGather

    val pulse = if (isRefreshing) {
        // Travelling bright head around the ring dots.
        val headPos = spin * count
        val rawDist = ((headPos - index) % count + count) % count
        exp(-(rawDist * rawDist) / 3.2f).coerceIn(0f, 1f)
    } else {
        0f
    }

    val baseAlpha = easeOutCubic((rawPull * 1.4f).coerceIn(0f, 1f))
    val alpha = if (isRefreshing) {
        (0.32f + 0.68f * pulse).coerceIn(0f, 1f)
    } else {
        (baseAlpha * (0.45f + 0.55f * localGather)).coerceIn(0f, 1f)
    }
    val scale = if (isRefreshing) {
        0.78f + 0.42f * pulse
    } else {
        0.55f + 0.45f * localGather
    }

    return RingDotState(
        x = x,
        y = y,
        alpha = alpha,
        radiusScale = scale,
    )
}

/**
 * Read-progress dots filling one by one with a small springy pop.
 *
 * When [targetFilled] > [prevFilled], dots in `[prevFilled, targetFilled)` fill
 * sequentially with staggered timing and a short overshoot pop (`~1.32x`) before
 * settling back to `1.0x`. When decreasing, dots empty cleanly in reverse order.
 */
fun progressDotPop(
    index: Int,
    prevFilled: Int,
    targetFilled: Int,
    progress: Float,
): ProgressDotState {
    if (index < 0) return ProgressDotState(0f, 1f)
    val t = sanitizeUnit(progress)
    val safePrev = prevFilled.coerceAtLeast(0)
    val safeTarget = targetFilled.coerceAtLeast(0)

    if (t >= 1f || safePrev == safeTarget) {
        return ProgressDotState(
            fillFraction = if (index < safeTarget) 1f else 0f,
            popScale = 1f,
        )
    }

    if (safeTarget > safePrev) {
        if (index < safePrev) return ProgressDotState(1f, 1f)
        if (index >= safeTarget) return ProgressDotState(0f, 1f)
        val delta = safeTarget - safePrev
        val order = index - safePrev
        // Each newly filled dot gets a staggered window inside [0, 1].
        val step = if (delta <= 1) 0f else (0.45f / (delta - 1)).coerceAtMost(0.18f)
        val start = (order * step).coerceAtMost(0.55f)
        val span = (1f - start).coerceAtLeast(0.35f)
        val local = ((t - start) / span).coerceIn(0f, 1f)
        if (local <= 0f) return ProgressDotState(0f, 1f)
        val fill = easeOutCubic((local * 1.45f).coerceIn(0f, 1f))
        // Small bell-shaped pop peaking at local ~= 0.45 and settling to 1.0 at local == 1.0.
        val popBump = sin(local * PI.toFloat()) * (1f - local * 0.25f)
        val scale = (0.72f + 0.28f * fill + 0.34f * popBump).coerceIn(0.6f, 1.38f)
        return ProgressDotState(fillFraction = fill, popScale = if (local >= 0.999f) 1f else scale)
    } else {
        // Decreasing (un-reading / clearing): empty smoothly from right to left.
        if (index < safeTarget) return ProgressDotState(1f, 1f)
        if (index >= safePrev) return ProgressDotState(0f, 1f)
        val delta = safePrev - safeTarget
        val reverseOrder = (safePrev - 1) - index
        val step = if (delta <= 1) 0f else (0.40f / (delta - 1)).coerceAtMost(0.15f)
        val start = (reverseOrder * step).coerceAtMost(0.50f)
        val span = (1f - start).coerceAtLeast(0.35f)
        val local = ((t - start) / span).coerceIn(0f, 1f)
        val fill = 1f - easeOutCubic(local)
        val scale = 0.85f + 0.15f * fill
        return ProgressDotState(fillFraction = fill, popScale = scale)
    }
}

/**
 * Tab underline dots that flow from `[fromStart, fromEnd]` to `[toStart, toEnd]`.
 *
 * Dots on the leading edge depart slightly first and trailing dots follow so the
 * cluster feels like a cohesive ribbon of dots sliding into the newly tapped tab.
 */
fun tabFlowDot(
    index: Int,
    dotCount: Int,
    fromStart: Float,
    fromEnd: Float,
    toStart: Float,
    toEnd: Float,
    progress: Float,
): FlowDotState {
    if (dotCount <= 0 || index !in 0 until dotCount) {
        return FlowDotState(x = 0f, radiusScale = 0f, alpha = 0f)
    }
    if (!fromStart.isFinite() || !fromEnd.isFinite() || !toStart.isFinite() || !toEnd.isFinite()) {
        return FlowDotState(x = 0f, radiusScale = 0f, alpha = 0f)
    }

    val frac = (index + 0.5f) / dotCount
    val startX = fromStart + (fromEnd - fromStart) * frac
    val endX = toStart + (toEnd - toStart) * frac

    val center = (dotCount - 1) / 2f
    val centerBias = (1f - abs(index - center) / (center.coerceAtLeast(1f)) * 0.34f).coerceIn(0.55f, 1f)

    val t = sanitizeUnit(progress)
    val movingRight = endX >= startX
    // Leading dot starts first; trailing dot follows by up to 0.24 of total duration.
    val rankFromLead = if (movingRight) (dotCount - 1 - index) else index
    val stagger = if (dotCount <= 1) 0f else (rankFromLead.toFloat() / (dotCount - 1)) * 0.24f
    val local = ((t - stagger) / (1f - stagger).coerceAtLeast(0.2f)).coerceIn(0f, 1f)
    val eased = easeOutCubic(local)

    val x = startX + (endX - startX) * eased
    // Subtle mid-flight energy swell when actually moving between tabs.
    val travel = abs(endX - startX)
    val flightBoost = if (travel > 1f) sin(local * PI.toFloat()) * 0.16f else 0f

    return FlowDotState(
        x = x,
        radiusScale = (centerBias + flightBoost).coerceIn(0.5f, 1.25f),
        alpha = (0.58f + 0.42f * centerBias + flightBoost * 0.5f).coerceIn(0f, 1f),
    )
}

/**
 * Bottom navigation 3-dot indicator spreading symmetrically from the tapped icon.
 *
 * [index] is `0` (left), `1` (center), or `2` (right).
 * [progress] is spring-driven and may slightly overshoot `1f` (`0f..~1.15f`).
 */
fun navSpreadDot(
    index: Int,
    progress: Float,
    gap: Float,
): NavDotState {
    if (index !in 0..2 || !progress.isFinite() || !gap.isFinite()) {
        return NavDotState(0f, 0f, 0f)
    }
    if (progress <= 0.005f) {
        return NavDotState(0f, 0f, 0f)
    }
    val safeGap = gap.coerceAtLeast(0f)
    return if (index == 1) {
        // Center dot pops in immediately from the tapped icon.
        val s = progress.coerceIn(0f, 1.18f)
        val a = progress.coerceIn(0f, 1f)
        NavDotState(xOffset = 0f, radiusScale = s, alpha = a)
    } else {
        // Outer dots emerge right after center and spread symmetrically outward.
        val sideSign = if (index == 0) -1f else 1f
        val delayed = ((progress - 0.12f) / 0.88f).coerceAtLeast(0f)
        val spread = delayed.coerceIn(0f, 1.15f)
        val scale = (delayed.coerceIn(0f, 1.12f)) * 0.84f
        val alpha = (delayed.coerceIn(0f, 1f)) * 0.62f
        NavDotState(
            xOffset = sideSign * safeGap * spread,
            radiusScale = scale,
            alpha = alpha,
        )
    }
}

/**
 * Gentle radial ripple boost in `[0f, 1f]` for empty and first-load dot scenes.
 *
 * Returns `0f` cleanly at both `progress <= 0f` and `progress >= 1f`, so a finite
 * one-shot ripple starts and finishes seamlessly with zero visual snap.
 */
fun rippleWave(
    distance: Float,
    maxDistance: Float,
    progress: Float,
    ringWidth: Float = 0.20f,
): Float {
    if (!distance.isFinite() || !maxDistance.isFinite() || !progress.isFinite() || !ringWidth.isFinite()) {
        return 0f
    }
    if (distance < 0f || maxDistance <= 0f || progress <= 0f || progress >= 1f) {
        return 0f
    }
    val width = ringWidth.coerceIn(0.05f, 0.6f)
    val normDist = distance / maxDistance
    val front = -width + progress * (1f + width * 2.2f)
    val delta = (normDist - front) / width
    val ring = exp(-delta * delta)
    // Smooth fade-in at start and fade-out at end so the scene settles to rest seamlessly.
    val envelope = sin(progress * PI.toFloat()).coerceIn(0f, 1f)
    return (ring * envelope).coerceIn(0f, 1f)
}

/**
 * Staggered entrance progress in `[0f, 1f]` for item [index] inside a sheet
 * driven by one shared [totalProgress] in `[0f, 1f]`.
 */
fun staggerFraction(
    index: Int,
    totalProgress: Float,
    stepDelayFraction: Float = 0.08f,
    itemSpan: Float = 0.56f,
): Float {
    val t = sanitizeUnit(totalProgress)
    if (t >= 1f) return 1f
    if (t <= 0f) return 0f
    val clampedIndex = index.coerceIn(0, 6)
    val safeStep = if (stepDelayFraction.isFinite()) stepDelayFraction.coerceIn(0f, 0.25f) else 0.08f
    val safeSpan = if (itemSpan.isFinite()) itemSpan.coerceIn(0.15f, 1f) else 0.56f
    val maxStart = (1f - safeSpan).coerceAtLeast(0f)
    val start = (clampedIndex * safeStep).coerceAtMost(maxStart)
    val local = ((t - start) / safeSpan).coerceIn(0f, 1f)
    return easeOutCubic(local)
}

/**
 * Fast fade-through with a small directional slide for Feed / Saved / Settings switches.
 *
 * [direction]: `+1` moving forward (slides gently from positive side),
 * `-1` moving backward (slides gently from negative side), `0` pure fade.
 */
fun screenFadeThrough(
    progress: Float,
    direction: Int,
    slideDistance: Float,
): ScreenTransitionState {
    val t = sanitizeUnit(progress)
    val dir = direction.coerceIn(-1, 1)
    val safeSlide = if (slideDistance.isFinite()) slideDistance.coerceAtLeast(0f) else 0f
    if (t >= 1f) {
        return ScreenTransitionState(alpha = 1f, translation = 0f, scale = 1f)
    }
    val eased = easeOutCubic(t)
    val alpha = (0.14f + 0.86f * easeOutCubic((t * 1.25f).coerceIn(0f, 1f))).coerceIn(0f, 1f)
    val translation = dir * safeSlide * (1f - eased)
    val scale = 0.988f + 0.012f * eased
    return ScreenTransitionState(
        alpha = alpha,
        translation = translation,
        scale = scale,
    )
}

/**
 * True when an RGB colour (components in `0f..1f`) is effectively monochrome / grey,
 * such as Material You palettes extracted from black-and-white wallpapers.
 */
fun isLowChromaRgb(red: Float, green: Float, blue: Float): Boolean {
    if (!red.isFinite() || !green.isFinite() || !blue.isFinite()) return true
    val r = red.coerceIn(0f, 1f)
    val g = green.coerceIn(0f, 1f)
    val b = blue.coerceIn(0f, 1f)
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    if (delta < 0.07f) return true
    val l = (max + min) * 0.5f
    val denom = if (l > 0.5f) (2f - max - min) else (max + min)
    val sat = if (denom <= 1e-5f) 0f else delta / denom
    return sat < 0.14f
}

private fun sanitizeUnit(v: Float): Float = if (v.isFinite()) v.coerceIn(0f, 1f) else 0f
