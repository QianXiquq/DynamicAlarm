package local.dynamicalarm

import local.dynamicalarm.sleeprule.SleepWakeRule
import java.time.Duration
import java.time.Instant

internal enum class Phase { ARMED, RINGING, STOPPED, CANCELLED, FAILED }
internal enum class AlarmKind { LATEST, EARLY }

internal data class SleepNotice(val state: SleepWakeRule.State, val publishedAt: Instant)
internal data class AlarmTicket(val sessionId: String, val kind: AlarmKind, val at: Instant)

internal data class WakeSession(
    val id: String,
    val armedAt: Instant,
    val latest: Instant,
    val targetMinutes: Int,
    val phase: Phase = Phase.ARMED,
    val events: List<SleepNotice> = emptyList(),
    val firedAt: Instant? = null,
    val firedKind: AlarmKind? = null,
) {
    init {
        require(targetMinutes in 1..1_440 && latest > armedAt)
    }

    fun withNotice(notice: SleepNotice, now: Instant): WakeSession {
        if (phase != Phase.ARMED || notice.publishedAt < armedAt || notice.publishedAt >= latest ||
            notice.publishedAt > now || notice in events
        ) return this
        return copy(events = events + notice)
    }

    fun latestTicket() = AlarmTicket(id, AlarmKind.LATEST, latest)

    fun earlyTicket(): AlarmTicket? {
        val rule = SleepWakeRule(armedAt, Duration.ofMinutes(targetMinutes.toLong()), latest)
        events.forEach { rule.record(it.state, it.publishedAt) }
        val time = rule.nextWakeTime().orElse(latest)
        return if (time < latest) AlarmTicket(id, AlarmKind.EARLY, time) else null
    }

    fun acceptDelivery(ticket: AlarmTicket, now: Instant, canReadSleepNotices: Boolean): WakeSession? {
        if (phase != Phase.ARMED || ticket.sessionId != id || now < ticket.at) return null
        val expected = when (ticket.kind) {
            AlarmKind.LATEST -> latestTicket()
            AlarmKind.EARLY -> if (canReadSleepNotices) earlyTicket() else null
        }
        if (ticket != expected) return null
        return copy(phase = Phase.RINGING, firedAt = now, firedKind = ticket.kind)
    }
}
