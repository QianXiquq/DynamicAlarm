package local.dynamicalarm

import local.dynamicalarm.sleeprule.SleepWakeRule.State.ASLEEP
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

class WeeklyWakePlanTest {
    private val zone = ZoneOffset.ofHours(8)
    private val tuesday = DayPlan(480, LocalTime.of(8, 30))
    private val saturday = DayPlan(510, LocalTime.of(9, 30))
    private val week = initialWeek(null, zone) + mapOf(DayOfWeek.TUESDAY to tuesday, DayOfWeek.SATURDAY to saturday)

    @Test
    fun usesTuesdayPlanWhenArmedOnMondayNight() {
        val plan = nextPlannedWake(week, at("2026-11-30T23:00"), zone)
        assertEquals(DayOfWeek.TUESDAY, plan.date.dayOfWeek)
        assertEquals(tuesday, plan.plan)
        assertEquals(at("2026-12-01T08:30"), plan.latest)
    }

    @Test
    fun usesSaturdayPlanWhenArmedOnFridayNight() {
        val plan = nextPlannedWake(week, at("2026-12-04T22:30"), zone)
        assertEquals(DayOfWeek.SATURDAY, plan.date.dayOfWeek)
        assertEquals(510, plan.plan.targetMinutes)
        assertEquals(at("2026-12-05T09:30"), plan.latest)
    }

    @Test
    fun switchesToTomorrowAtTodaysDeadline() {
        val before = nextPlannedWake(week, at("2026-12-01T08:29:59"), zone)
        val atDeadline = nextPlannedWake(week, at("2026-12-01T08:30"), zone)
        assertEquals(tuesday, before.plan)
        assertEquals(DEFAULT_DAY_PLAN, atDeadline.plan)
        assertEquals(at("2026-12-02T08:00"), atDeadline.latest)
    }

    @Test
    fun wrapsFromSundayToMondaysOwnPlan() {
        val monday = DayPlan(450, LocalTime.of(7, 15))
        val plan = nextPlannedWake(week + (DayOfWeek.MONDAY to monday), at("2026-12-06T23:00"), zone)
        assertEquals(monday, plan.plan)
        assertEquals(at("2026-12-07T07:15"), plan.latest)
    }

    @Test
    fun startsEachDayFromPreviouslySavedSettingsOnUpgrade() {
        val previous = WakeSession("legacy", at("2026-11-30T22:00"), at("2026-12-01T07:45"), 465)
        val migrated = initialWeek(previous, zone)
        assertEquals(DayOfWeek.values().toSet(), migrated.keys)
        assertEquals(setOf(DayPlan(465, LocalTime.of(7, 45))), migrated.values.toSet())
        val withTuesdayChange = migrated + (DayOfWeek.TUESDAY to tuesday)
        assertEquals(DayPlan(465, LocalTime.of(7, 45)), withTuesdayChange.getValue(DayOfWeek.SATURDAY))
        assertEquals(tuesday, withTuesdayChange.getValue(DayOfWeek.TUESDAY))
    }

    @Test
    fun selectedDayTargetAndDeadlineFeedTheExistingAlarmRules() {
        val armedAt = at("2026-11-30T23:00")
        val plan = nextPlannedWake(week, armedAt, zone)
        val asleepAt = at("2026-11-30T23:45")
        val session = WakeSession("weekly", armedAt, plan.latest, plan.plan.targetMinutes)
            .withNotice(SleepNotice(ASLEEP, asleepAt), asleepAt)
        assertEquals(at("2026-12-01T07:45"), session.earlyTicket()?.at)
        assertEquals(at("2026-12-01T08:30"), session.latestTicket().at)
    }

    private fun at(value: String): Instant = LocalDateTime.parse(value).toInstant(zone)
}
