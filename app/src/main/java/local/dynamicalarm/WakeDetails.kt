package local.dynamicalarm

import java.time.Instant

internal data class WakeDetails(
    val rangAt: Instant,
    val kind: AlarmKind,
    val targetMinutes: Int,
    val latest: Instant,
    val events: List<SleepNotice>,
) {
    init {
        require(targetMinutes in 1..1_440)
    }
}

internal fun WakeSession.detailsAfterSoundStarts(rangAt: Instant): WakeDetails? {
    val kind = firedKind ?: return null
    if (phase != Phase.RINGING) return null
    return WakeDetails(rangAt, kind, targetMinutes, latest, events.sortedBy { it.publishedAt })
}
