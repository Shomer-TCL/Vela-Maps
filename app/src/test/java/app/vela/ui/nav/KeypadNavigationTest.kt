package app.vela.ui.nav

import app.vela.core.model.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeypadNavigationTest {
    private fun candidate(seconds: Double, live: Double? = null) = Route(
        polyline = emptyList(), legs = emptyList(), distanceMeters = 1000.0,
        durationSeconds = seconds, durationInTrafficSeconds = live,
    )

    @Test fun fasterRouteNotNecessarilyFirstInPreferenceOrder() {
        val preferred = candidate(900.0)
        val faster = candidate(600.0)
        assertEquals(300.0, keypadRouteDifference(preferred, listOf(preferred, faster))!!, 0.001)
        assertEquals(0.0, keypadRouteDifference(faster, listOf(preferred, faster))!!, 0.001)
    }

    @Test fun compareTrafficEtaRatherThanFreeFlowAndIgnoreBadTimes() {
        val a = candidate(600.0, 1200.0)
        val b = candidate(700.0, 700.0)
        val invalid = candidate(Double.NaN)
        assertEquals(500.0, keypadRouteDifference(a, listOf(a, b, invalid))!!, 0.001)
        assertNull(keypadRouteDifference(invalid, listOf(a, b, invalid)))
        assertFalse(keypadRouteMetricsValid(invalid))
        assertTrue(keypadRouteMetricsValid(a))
    }

    @Test fun gpsLossIsNotLiveNavigationAndDemoRemainsUsable() {
        assertEquals(NavFixStatus.LIVE, keypadFixStatus(hasFix = true, stale = false, simulated = false))
        assertEquals(NavFixStatus.WAITING, keypadFixStatus(hasFix = false, stale = true, simulated = false))
        assertEquals(NavFixStatus.STALE, keypadFixStatus(hasFix = true, stale = true, simulated = false))
        assertEquals(NavFixStatus.LIVE, keypadFixStatus(hasFix = false, stale = true, simulated = true))
    }
}
