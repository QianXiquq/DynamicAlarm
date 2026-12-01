package local.dynamicalarm

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

internal data class DayPlan(val targetMinutes: Int, val latestTime: LocalTime) {
    init {
        require(targetMinutes in 1..1_440)
    }
}

internal data class PlannedWake(val date: LocalDate, val plan: DayPlan, val latest: Instant)

internal val DEFAULT_DAY_PLAN = DayPlan(420, LocalTime.of(8, 0))

internal fun initialWeek(previous: WakeSession?, zone: ZoneId): Map<DayOfWeek, DayPlan> {
    val initial = if (previous == null || previous.isOneTime) {
        DEFAULT_DAY_PLAN
    } else {
        DayPlan(previous.targetMinutes, previous.latest.atZone(zone).toLocalTime())
    }
    return DayOfWeek.values().associateWith { initial }
}

internal fun nextPlannedWake(
    plans: Map<DayOfWeek, DayPlan>,
    now: Instant,
    zone: ZoneId,
): PlannedWake {
    val today = now.atZone(zone).toLocalDate()
    val todayPlan = plans.getValue(today.dayOfWeek)
    val todayLatest = today.atTime(todayPlan.latestTime).atZone(zone).toInstant()
    if (todayLatest > now) return PlannedWake(today, todayPlan, todayLatest)

    val tomorrow = today.plusDays(1)
    val tomorrowPlan = plans.getValue(tomorrow.dayOfWeek)
    return PlannedWake(tomorrow, tomorrowPlan, tomorrow.atTime(tomorrowPlan.latestTime).atZone(zone).toInstant())
}
