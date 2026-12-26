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
    fun lowAtOrBelowThresholdWhenNotCharging() {
        assertTrue(BatteryGate.isLow(0, charging = false))
        assertTrue(BatteryGate.isLow(15, charging = false))
        assertFalse(BatteryGate.isLow(16, charging = false))
        assertFalse(BatteryGate.isLow(null, charging = false))
    }

    @Test
    fun notLowWhileChargingEvenAtFivePercent() {
        assertFalse(BatteryGate.isLow(5, charging = true))
        assertFalse(BatteryGate.isLow(0, charging = true))
        assertFalse(BatteryGate.isLow(15, charging = true))
    }

    @Test
    fun chargingStatusHelpers() {
        // BatteryManager constants: CHARGING=2, FULL=5, DISCHARGING=3
        assertTrue(BatteryGate.isChargingStatus(2))
        assertTrue(BatteryGate.isChargingStatus(5))
        assertFalse(BatteryGate.isChargingStatus(3))
        assertFalse(BatteryGate.isChargingStatus(-1))
    }
}
