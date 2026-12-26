package app.karmugil.trending.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryGateTest {
    @Test
    fun percentFromLevelAndScale() {
        assertEquals(50, BatteryGate.percent(50, 100))
        assertEquals(15, BatteryGate.percent(15, 100))
        assertEquals(25, BatteryGate.percent(1, 4))
        assertNull(BatteryGate.percent(-1, 100))
    }

    @Test
    fun lowAtOrBelowThreshold() {
        assertTrue(BatteryGate.isLowPercent(0))
        assertTrue(BatteryGate.isLowPercent(15))
        assertFalse(BatteryGate.isLowPercent(16))
        assertFalse(BatteryGate.isLowPercent(null))
    }
}
