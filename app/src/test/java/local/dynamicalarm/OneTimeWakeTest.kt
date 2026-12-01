package local.dynamicalarm

import local.dynamicalarm.sleeprule.SleepWakeRule.State.ASLEEP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

class OneTimeWakeTest {
    @Test
    fun fridayNightOverrideAppliesOnlyToThatSaturday() {
        val now = at("2026-12-04T22:00")
        val nextSaturday = at("2026-12-11T22:00")
        val original = oneTimeWakeFor(week, null, now, zone)
        assertEquals(DayOfWeek.SATURDAY, original.date.dayOfWeek)
        assertEquals(saturday, original.plan)

        val override = original.copy(plan = DayPlan(450, LocalTime.of(7, 0)))
        val session = override.toSession("one-time", null, now, zone)
        assertTrue(session.isOneTime)
        assertEquals(at("2026-12-05T07:00"), session.latest)
        assertEquals(450, session.targetMinutes)
        assertEquals(saturday, week.getValue(DayOfWeek.SATURDAY))
        assertEquals(saturday, nextPlannedWake(week, nextSaturday, zone).plan)
        assertEquals(saturday, oneTimeWakeFor(week, session.copy(phase = Phase.CANCELLED), nextSaturday, zone).plan)
        assertEquals(DEFAULT_DAY_PLAN, initialWeek(session, zone).getValue(DayOfWeek.SATURDAY))
    }

    @Test
    fun activeAlarmProvidesTheDateAndRetainsSleepWhileChangingItsTickets() {
        val enabled = at("2026-12-04T22:00")
        val now = at("2026-12-05T01:00")
        val asleep = SleepNotice(ASLEEP, at("2026-12-04T23:00"))
        val original = WakeSession("weekly", enabled, at("2026-12-05T09:00"), 480).withNotice(asleep, now)
        val draft = oneTimeWakeFor(week, original, now, zone)
        assertEquals(LocalTime.of(9, 0), draft.plan.latestTime)
        assertEquals(480, draft.plan.targetMinutes)
        val edited = draft.copy(plan = DayPlan(420, LocalTime.of(8, 0)))
            .toSession("replacement", original, now, zone)
        assertEquals(enabled, edited.armedAt)
        assertEquals(listOf(asleep), edited.events)
        assertEquals(at("2026-12-05T06:00"), edited.earlyTicket()?.at)
        assertNull(edited.acceptDelivery(original.latestTicket(), original.latest, true))
        assertEquals(AlarmKind.LATEST, edited.acceptDelivery(edited.latestTicket(), edited.latest, false)?.firedKind)
    }

    @Test
    fun editingTheDeadlineAfterEarlyFailureStillWaitsForTheFallback() {
        val enabled = at("2026-12-04T22:00")
        val now = at("2026-12-05T07:30")
        val original = WakeSession("failed-early", enabled, at("2026-12-05T09:30"), 480, Phase.WAITING_FOR_LATEST)
        val draft = oneTimeWakeFor(week, original, now, zone)
        val edited = draft.copy(plan = draft.plan.copy(latestTime = LocalTime.of(8, 0)))
            .toSession("replacement", original, now, zone)
        assertEquals(Phase.WAITING_FOR_LATEST, edited.phase)
        assertNull(edited.earlyTicket())
        assertEquals(at("2026-12-05T08:00"), edited.latest)
    }

    @Test(expected = IllegalStateException::class)
    fun elapsedTimeOnTheDisplayedDateIsRejected() {
        val now = at("2026-12-05T08:00")
        val draft = oneTimeWakeFor(week, null, now, zone)
        draft.copy(plan = draft.plan.copy(latestTime = LocalTime.of(7, 0))).toSession("late", null, now, zone)
    }

    @Test(expected = IllegalStateException::class)
    fun draftCannotReplaceAnAlarmThatChangedInTheMeantime() {
        val now = at("2026-12-04T22:00")
        val draft = oneTimeWakeFor(week, null, now, zone)
        val active = WakeSession("new-alarm", now, at("2026-12-05T09:30"), 480)
        draft.toSession("stale", active, now, zone)
    }

    private val zone = ZoneOffset.ofHours(8)
    private val saturday = DayPlan(510, LocalTime.of(9, 30))
    private val week = initialWeek(null, zone) + (DayOfWeek.SATURDAY to saturday)

    private fun at(local: String): Instant = LocalDateTime.parse(local).toInstant(zone)
}
