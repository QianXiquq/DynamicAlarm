package local.dynamicalarm

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal data class OneTimeWake(
    val date: LocalDate,
    val plan: DayPlan,
    val originalSessionId: String?,
) {
    fun toSession(id: String, current: WakeSession?, now: Instant, zone: ZoneId): WakeSession {
        check(current?.isStartingOrRinging != true) { "请先停止当前闹钟。" }
        val active = current?.takeIf { it.isArmed && it.latest > now }
        check(active?.id == originalSessionId) { "本次闹钟已变化，请返回首页后重新打开。" }
        val latest = date.atTime(plan.latestTime).atZone(zone).toInstant()
        check(latest > now) { "选择的时间已过，请设为该起床日稍晚的时间。" }

        // A replacement keeps sleep already counted for this wake, but gets new alarm tickets.
        return WakeSession(
            id = id,
            armedAt = active?.armedAt?.coerceAtMost(now) ?: now,
            latest = latest,
            targetMinutes = plan.targetMinutes,
            phase = active?.phase ?: Phase.ARMED,
            events = active?.events?.filter { it.publishedAt <= now } ?: emptyList(),
            isOneTime = true,
        )
    }
}

internal fun oneTimeWakeFor(
    plans: Map<DayOfWeek, DayPlan>,
    current: WakeSession?,
    now: Instant,
    zone: ZoneId,
): OneTimeWake {
    val active = current?.takeIf { it.isArmed && it.latest > now }
    if (active != null) {
        val localLatest = active.latest.atZone(zone)
        return OneTimeWake(localLatest.toLocalDate(), DayPlan(active.targetMinutes, localLatest.toLocalTime()), active.id)
    }
    val next = nextPlannedWake(plans, now, zone)
    return OneTimeWake(next.date, next.plan, null)
}
