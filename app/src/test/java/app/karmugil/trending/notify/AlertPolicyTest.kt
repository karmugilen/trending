package app.karmugil.trending.notify

import app.karmugil.trending.logic.Alert
import app.karmugil.trending.logic.AlertKind
import app.karmugil.trending.logic.Source
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertPolicyTest {
    private val now = 1_800_000_000L
    private fun alert(id: String, kind: AlertKind) =
        Alert(id, kind, Source.GH, id, "", "", 1.0, 0.0, 1.0, now, "", "", "")
    private val sec = alert("s", AlertKind.SECURITY)
    private val hot = alert("b", AlertKind.BREAKING)
    private val all = listOf(sec, hot)

    @Test
    fun nothingIsPostedOnScreenAndSecurityWaits() {
        val plan = AlertPolicy.plan(all, onScreen = true, seen = emptySet(), lastDigestSec = 0, nowSec = now)
        assertTrue(plan.urgent.isEmpty() && plan.digest.isEmpty())
        assertEquals(setOf("s"), plan.release)
    }

    @Test
    fun digestWaitsForTheGapButSecurityDoesNot() {
        val early = AlertPolicy.plan(all, false, emptySet(), now - 3600, now)
        assertEquals(listOf(sec), early.urgent)
        assertTrue(early.digest.isEmpty())
        assertEquals(setOf("b"), early.release)
        assertEquals(listOf(hot), AlertPolicy.plan(all, false, emptySet(), now - AlertPolicy.DIGEST_GAP_SEC, now).digest)
        assertEquals(listOf(hot), AlertPolicy.plan(all, false, emptySet(), now + 9999, now).digest)
    }

    @Test
    fun readStoriesAreSkippedAndReleaseForgetsOnlyGivenIds() {
        assertTrue(AlertPolicy.plan(all, false, setOf("s", "b"), 0, now).let { it.urgent.isEmpty() && it.digest.isEmpty() })
        val state = JSONObject(AlertPolicy.release("""{"sent":{"s":1,"b":2}}""", setOf("b")))
        assertEquals(setOf("s"), state.getJSONObject("sent").keySet())
    }
}
