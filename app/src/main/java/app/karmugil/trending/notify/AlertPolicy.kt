package app.karmugil.trending.notify

import app.karmugil.trending.logic.Alert
import app.karmugil.trending.logic.AlertKind
import org.json.JSONObject

/**
 * Decides how loudly new alerts are shown. Security alerts are sent on their own;
 * everything else is bundled into one quiet notification every few hours, and
 * nothing is posted while the app is on screen.
 */
object AlertPolicy {
    const val DIGEST_GAP_SEC = 6 * 3600L

    /** [release] ids must be forgotten by the dedupe state so they are looked at again later. */
    data class Plan(val urgent: List<Alert>, val digest: List<Alert>, val release: Set<String>)

    fun plan(alerts: List<Alert>, onScreen: Boolean, seen: Set<String>, lastDigestSec: Long, nowSec: Long): Plan {
        val (security, rest) = alerts.filterNot { it.id in seen }.partition { it.kind == AlertKind.SECURITY }
        // A clock moved back must not block the digest for days.
        val digestDue = lastDigestSec > nowSec || nowSec - lastDigestSec >= DIGEST_GAP_SEC
        return when {
            onScreen -> Plan(emptyList(), emptyList(), security.ids())
            digestDue -> Plan(security, rest, emptySet())
            else -> Plan(security, emptyList(), rest.ids())
        }
    }

    /** Remove [ids] from the core's `{"sent": {id: time}}` state. */
    fun release(state: String, ids: Set<String>): String {
        if (ids.isEmpty()) return state
        val root = JSONObject(state)
        val sent = root.optJSONObject("sent") ?: return state
        ids.forEach(sent::remove)
        return root.toString()
    }

    private fun List<Alert>.ids(): Set<String> = mapTo(HashSet()) { it.id }
}
