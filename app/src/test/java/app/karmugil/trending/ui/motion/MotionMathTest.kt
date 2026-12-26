package app.karmugil.trending.ui.motion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class MotionMathTest {

    @Test
    fun easings_andOverPull_respectBoundsAndMonotonicity() {
        assertEquals(0f, easeOutCubic(0f), 1e-5f)
        assertEquals(1f, easeOutCubic(1f), 1e-5f)
        assertEquals(0f, easeOutCubic(-2f), 1e-5f)
        assertEquals(1f, easeOutCubic(5f), 1e-5f)
        assertEquals(0f, easeOutCubic(Float.NaN), 1e-5f)
        assertTrue(easeOutCubic(0.5f) > 0.5f)

        assertEquals(0f, easeInOutSine(0f), 1e-5f)
        assertEquals(0.5f, easeInOutSine(0.5f), 1e-4f)
        assertEquals(1f, easeInOutSine(1f), 1e-5f)

        assertEquals(0f, easeOutBack(0f), 1e-4f)
        assertEquals(1f, easeOutBack(1f), 1e-4f)
        assertTrue("easeOutBack should gently overshoot above 1f mid-flight", easeOutBack(0.65f) > 1f)

        assertEquals(0f, dampOverPull(0f), 1e-5f)
        assertEquals(0f, dampOverPull(-1f), 1e-5f)
        assertEquals(0.6f, dampOverPull(0.6f), 1e-5f)
        assertEquals(1f, dampOverPull(1f), 1e-5f)
        val over = dampOverPull(2.5f)
        assertTrue("over-pull should expand smoothly above 1f", over > 1f && over < 1.36f)
        assertTrue("over-pull should stay monotonic", dampOverPull(3f) >= over)
    }

    @Test
    fun loadingWaveDot_travelsLeftToRightAndHandlesInvalidInputs() {
        val count = 12
        val earlyPeak = (0 until count).maxByOrNull { loadingWaveDot(it, count, phase = 0.2f).liftFraction }!!
        val latePeak = (0 until count).maxByOrNull { loadingWaveDot(it, count, phase = 0.8f).liftFraction }!!
        assertTrue("wave peak should move right as phase increases ($earlyPeak -> $latePeak)", latePeak > earlyPeak)

        // Phase wraps modulo 1 identically.
        val a = loadingWaveDot(5, count, phase = 0.35f)
        val b = loadingWaveDot(5, count, phase = 1.35f)
        assertEquals(a.alpha, b.alpha, 1e-4f)
        assertEquals(a.radiusScale, b.radiusScale, 1e-4f)
        assertEquals(a.liftFraction, b.liftFraction, 1e-4f)

        // Out-of-bounds and non-finite safety.
        assertEquals(0f, loadingWaveDot(-1, count, 0.5f).alpha, 0f)
        assertEquals(0f, loadingWaveDot(count, count, 0.5f).alpha, 0f)
        assertEquals(0f, loadingWaveDot(0, 0, 0.5f).alpha, 0f)
        val nanSample = loadingWaveDot(3, count, Float.NaN)
        assertTrue(nanSample.alpha in 0f..1f)
        assertTrue(nanSample.radiusScale.isFinite())
    }

    @Test
    fun refreshRingDot_idleDrawsNothingAndPullGathersIntoCircle() {
        val count = 8
        val radius = 24f

        // Idle: pull == 0 and not refreshing -> draws nothing.
        for (i in 0 until count) {
            val idle = refreshRingDot(i, count, pullFraction = 0f, spinPhase = 0f, radius = radius, isRefreshing = false)
            assertEquals(0f, idle.alpha, 0f)
            assertEquals(0f, idle.radiusScale, 0f)
        }

        // At pull == 1.0, every dot sits on the circle of the requested radius.
        for (i in 0 until count) {
            val gathered = refreshRingDot(i, count, pullFraction = 1f, spinPhase = 0f, radius = radius, isRefreshing = false)
            val dist = hypot(gathered.x, gathered.y)
            assertEquals("dot $i should land on ring radius", radius, dist, 0.25f)
            assertTrue(gathered.alpha > 0.8f)
            assertTrue(gathered.radiusScale > 0.8f)
        }

        // Over-pull stretches ring gently without exploding.
        val overDot = refreshRingDot(0, count, pullFraction = 2.0f, spinPhase = 0f, radius = radius, isRefreshing = false)
        val overDist = hypot(overDot.x, overDot.y)
        assertTrue(overDist > radius && overDist < radius * 1.36f)

        // While refreshing, highlight sweeps to different dots as spinPhase advances.
        val brightAtStart = (0 until count).maxByOrNull {
            refreshRingDot(it, count, pullFraction = 1f, spinPhase = 0.0f, radius = radius, isRefreshing = true).alpha
        }!!
        val brightAtHalf = (0 until count).maxByOrNull {
            refreshRingDot(it, count, pullFraction = 1f, spinPhase = 0.5f, radius = radius, isRefreshing = true).alpha
        }!!
        assertTrue("refresh highlight should orbit around the ring", brightAtStart != brightAtHalf)

        // Invalid inputs are safe.
        assertEquals(0f, refreshRingDot(0, 0, 1f, 0f, radius).alpha, 0f)
        assertEquals(0f, refreshRingDot(0, count, Float.NaN, Float.NaN, radius).alpha, 0f)
        assertEquals(0f, refreshRingDot(0, count, 1f, 0f, -5f).alpha, 0f)
    }

    @Test
    fun progressDotPop_staggersFillWithPopAndSettlesCleanly() {
        // Increasing filled 1 -> 4: dot 1 starts filling before dot 3.
        val earlyDot1 = progressDotPop(index = 1, prevFilled = 1, targetFilled = 4, progress = 0.22f)
        val earlyDot3 = progressDotPop(index = 3, prevFilled = 1, targetFilled = 4, progress = 0.22f)
        assertTrue("earlier newly-filled dot should lead", earlyDot1.fillFraction > earlyDot3.fillFraction)

        // Mid-animation newly-filled dot pops above 1.0x scale.
        val midPop = progressDotPop(index = 1, prevFilled = 1, targetFilled = 2, progress = 0.45f)
        assertTrue("popScale should rise above 1.0 during fill pop", midPop.popScale > 1.05f)

        // Already filled stays steady; unfilled stays empty.
        assertEquals(ProgressDotState(1f, 1f), progressDotPop(index = 0, prevFilled = 1, targetFilled = 4, progress = 0.5f))
        assertEquals(ProgressDotState(0f, 1f), progressDotPop(index = 4, prevFilled = 1, targetFilled = 4, progress = 0.5f))

        // At progress == 1.0 everything settles to exact 0 or 1 with scale 1.0.
        for (i in 0 until 6) {
            val settled = progressDotPop(index = i, prevFilled = 1, targetFilled = 4, progress = 1f)
            assertEquals(if (i < 4) 1f else 0f, settled.fillFraction, 1e-5f)
            assertEquals(1f, settled.popScale, 1e-5f)
        }

        // Decreasing 4 -> 1 empties from right to left (dot 3 empties before dot 1).
        val decDot3 = progressDotPop(index = 3, prevFilled = 4, targetFilled = 1, progress = 0.30f)
        val decDot1 = progressDotPop(index = 1, prevFilled = 4, targetFilled = 1, progress = 0.30f)
        assertTrue("rightmost dot should empty first", decDot3.fillFraction < decDot1.fillFraction)
    }

    @Test
    fun tabFlowDot_flowsWithLeadingEdgeFirstAndSettlesCentered() {
        val count = 5
        // At t = 0: sits inside [0, 100]; at t = 1: sits inside [200, 300].
        for (i in 0 until count) {
            val start = tabFlowDot(i, count, 0f, 100f, 200f, 300f, progress = 0f)
            val end = tabFlowDot(i, count, 0f, 100f, 200f, 300f, progress = 1f)
            assertTrue(start.x in 0f..100f)
            assertTrue(end.x in 200f..300f)
        }

        // Moving right: leading dot (index 4) covers a higher fraction of its travel than trailing dot (index 0).
        val leadR = tabFlowDot(4, count, 0f, 100f, 200f, 300f, progress = 0.35f)
        val trailR = tabFlowDot(0, count, 0f, 100f, 200f, 300f, progress = 0.35f)
        val leadFracR = (leadR.x - 90f) / 200f
        val trailFracR = (trailR.x - 10f) / 200f
        assertTrue("leading right dot should depart first", leadFracR > trailFracR)

        // Moving left: leading dot (index 0) covers a higher fraction of its travel than trailing dot (index 4).
        val leadL = tabFlowDot(0, count, 200f, 300f, 0f, 100f, progress = 0.35f)
        val trailL = tabFlowDot(4, count, 200f, 300f, 0f, 100f, progress = 0.35f)
        val leadFracL = (210f - leadL.x) / 200f
        val trailFracL = (290f - trailL.x) / 200f
        assertTrue("leading left dot should depart first", leadFracL > trailFracL)

        // Center dot is largest when settled.
        val settledCenter = tabFlowDot(2, count, 0f, 100f, 200f, 300f, progress = 1f)
        val settledEdge = tabFlowDot(0, count, 0f, 100f, 200f, 300f, progress = 1f)
        assertTrue(settledCenter.radiusScale > settledEdge.radiusScale)

        // Invalid input safety.
        assertEquals(0f, tabFlowDot(0, count, Float.NaN, 100f, 200f, 300f, 0.5f).alpha, 0f)
    }

    @Test
    fun navSpreadDot_spreadsSymmetricallyAndHandlesSpringOvershoot() {
        val gap = 18f
        // Hidden at progress 0.
        for (i in 0..2) {
            assertEquals(0f, navSpreadDot(i, progress = 0f, gap = gap).alpha, 0f)
        }

        // Center dot emerges before outer dots spread.
        val earlyCenter = navSpreadDot(1, progress = 0.10f, gap = gap)
        val earlyLeft = navSpreadDot(0, progress = 0.10f, gap = gap)
        assertTrue(earlyCenter.alpha > 0f)
        assertEquals(0f, earlyLeft.alpha, 1e-5f)

        // At settled progress 1.0, outer dots are perfectly symmetric at +/- gap.
        val left = navSpreadDot(0, progress = 1f, gap = gap)
        val center = navSpreadDot(1, progress = 1f, gap = gap)
        val right = navSpreadDot(2, progress = 1f, gap = gap)
        assertEquals(-gap, left.xOffset, 1e-4f)
        assertEquals(0f, center.xOffset, 1e-4f)
        assertEquals(gap, right.xOffset, 1e-4f)
        assertEquals(left.alpha, right.alpha, 1e-5f)
        assertTrue(center.radiusScale > left.radiusScale)

        // Spring overshoot above 1.0 stays clamped and valid.
        val over = navSpreadDot(2, progress = 1.15f, gap = gap)
        assertTrue(over.alpha in 0f..1f)
        assertTrue(over.xOffset >= gap)
    }

    @Test
    fun rippleWave_startsAndEndsAtZeroAndPropagatesOutward() {
        assertEquals(0f, rippleWave(distance = 5f, maxDistance = 20f, progress = 0f), 1e-5f)
        assertEquals(0f, rippleWave(distance = 5f, maxDistance = 20f, progress = 1f), 1e-5f)

        val innerEarly = rippleWave(distance = 4f, maxDistance = 20f, progress = 0.25f)
        val outerEarly = rippleWave(distance = 16f, maxDistance = 20f, progress = 0.25f)
        assertTrue("inner ring should wake before outer ring", innerEarly > outerEarly)

        val innerLate = rippleWave(distance = 4f, maxDistance = 20f, progress = 0.78f)
        val outerLate = rippleWave(distance = 16f, maxDistance = 20f, progress = 0.78f)
        assertTrue("outer ring should wake after inner ring", outerLate > innerLate)

        assertEquals(0f, rippleWave(Float.NaN, 20f, 0.5f), 0f)
        assertEquals(0f, rippleWave(5f, 0f, 0.5f), 0f)
    }

    @Test
    fun staggerFraction_ordersItemsAndSettlesAllToOne() {
        assertEquals(0f, staggerFraction(0, 0f), 1e-5f)
        assertEquals(1f, staggerFraction(0, 1f), 1e-5f)
        assertEquals(1f, staggerFraction(10, 1f), 1e-5f)

        val first = staggerFraction(0, 0.35f)
        val third = staggerFraction(2, 0.35f)
        val sixth = staggerFraction(5, 0.35f)
        assertTrue("earlier section should lead later sections", first > third && third > sixth)
    }

    @Test
    fun screenFadeThrough_slidesInDirectionAndSettlesAtUnity() {
        val fwdMid = screenFadeThrough(progress = 0.3f, direction = 1, slideDistance = 30f)
        val backMid = screenFadeThrough(progress = 0.3f, direction = -1, slideDistance = 30f)
        assertTrue(fwdMid.translation > 0f)
        assertTrue(backMid.translation < 0f)
        assertEquals(-fwdMid.translation, backMid.translation, 1e-4f)
        assertTrue(fwdMid.alpha in 0.14f..1f)
        assertTrue(fwdMid.scale in 0.988f..1f)

        val done = screenFadeThrough(progress = 1f, direction = 1, slideDistance = 30f)
        assertEquals(1f, done.alpha, 1e-5f)
        assertEquals(0f, done.translation, 1e-5f)
        assertEquals(1f, done.scale, 1e-5f)
    }

    @Test
    fun isLowChromaRgb_detectsGreyMonochromeVsVibrantAccents() {
        assertTrue(isLowChromaRgb(0.5f, 0.5f, 0.5f))
        assertTrue(isLowChromaRgb(0.0f, 0.0f, 0.0f))
        assertTrue(isLowChromaRgb(1.0f, 1.0f, 1.0f))
        assertTrue(isLowChromaRgb(0.42f, 0.44f, 0.45f)) // slightly cool grey wallpaper
        assertTrue(isLowChromaRgb(Float.NaN, 0.5f, 0.5f))

        assertFalse(isLowChromaRgb(1.0f, 0.57f, 0.22f)) // HN orange
        assertFalse(isLowChromaRgb(0.21f, 0.82f, 0.89f)) // GitHub cyan-teal
        assertFalse(isLowChromaRgb(0.76f, 0.09f, 0.36f)) // Burst crimson-pink
    }
}
