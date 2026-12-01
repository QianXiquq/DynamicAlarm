package local.dynamicalarm

import local.dynamicalarm.sleeprule.SleepWakeRule
import java.time.Duration
import java.time.Instant

internal enum class Phase { ARMED, STARTING, WAITING_FOR_LATEST, RINGING, STOPPED, CANCELLED, FAILED }
internal enum class AlarmKind { LATEST, EARLY }

internal data class SleepNotice(val state: SleepWakeRule.State, val publishedAt: Instant)
internal data class AlarmTicket(val sessionId: String, val kind: AlarmKind, val at: Instant) {
    val attempt: WakeAttempt get() = WakeAttempt(sessionId, kind)
}
internal data class WakeAttempt(val sessionId: String, val kind: AlarmKind)

internal data class WakeSession(
    val id: String,
    val armedAt: Instant,
    val latest: Instant,
    val targetMinutes: Int,
    val phase: Phase = Phase.ARMED,
    val events: List<SleepNotice> = emptyList(),
    val firedAt: Instant? = null,
    val firedKind: AlarmKind? = null,
    val isOneTime: Boolean = false,
) {
    init {
        require(targetMinutes in 1..1_440 && latest > armedAt)
    }

    val isArmed: Boolean get() = phase == Phase.ARMED || phase == Phase.WAITING_FOR_LATEST
    val isStartingEarly: Boolean get() = phase == Phase.STARTING && firedKind == AlarmKind.EARLY
    val isStartingOrRinging: Boolean get() = phase == Phase.STARTING || phase == Phase.RINGING
    val attempt: WakeAttempt? get() = firedKind?.let { WakeAttempt(id, it) }

    fun withNotice(notice: SleepNotice, now: Instant): WakeSession {
        if (!isArmed || notice.publishedAt < armedAt || notice.publishedAt >= latest ||
            notice.publishedAt > now || notice in events
        ) return this
        return copy(events = events + notice)
    }

    fun latestTicket() = AlarmTicket(id, AlarmKind.LATEST, latest)

    fun earlyTicket(): AlarmTicket? {
        if (phase == Phase.WAITING_FOR_LATEST) return null
        val rule = SleepWakeRule(armedAt, Duration.ofMinutes(targetMinutes.toLong()), latest)
        events.forEach { rule.record(it.state, it.publishedAt) }
        val time = rule.nextWakeTime().orElse(latest)
        return if (time < latest) AlarmTicket(id, AlarmKind.EARLY, time) else null
    }

    fun acceptDelivery(ticket: AlarmTicket, now: Instant, canReadSleepNotices: Boolean): WakeSession? {
        if (ticket.sessionId != id || now < ticket.at) return null
        val expected = when (ticket.kind) {
            AlarmKind.LATEST -> if (isArmed || isStartingEarly) latestTicket() else null
            AlarmKind.EARLY ->
                if (phase == Phase.ARMED && canReadSleepNotices && now < latest) earlyTicket() else null
        }
        if (ticket != expected) return null
        return copy(phase = Phase.STARTING, firedAt = now, firedKind = ticket.kind)
    }

    fun confirmSoundStarted(attempt: WakeAttempt): WakeSession? =
        if (phase == Phase.STARTING && this.attempt == attempt) copy(phase = Phase.RINGING) else null

    fun failToStart(attempt: WakeAttempt): WakeSession? {
        if (phase != Phase.STARTING || this.attempt != attempt) return null
        return if (isStartingEarly) {
            copy(phase = Phase.WAITING_FOR_LATEST, firedAt = null, firedKind = null)
        } else {
            copy(phase = Phase.FAILED)
        }
    }
}
