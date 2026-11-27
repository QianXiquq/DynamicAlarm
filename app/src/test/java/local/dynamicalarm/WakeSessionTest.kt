package local.dynamicalarm

import local.dynamicalarm.sleeprule.SleepWakeRule.State.ASLEEP
import local.dynamicalarm.sleeprule.SleepWakeRule.State.AWAKE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

class WakeSessionTest {
    @Test
    fun latestAlarmWorksWithoutSleepData() {
        val session = armed()
        assertNull(session.earlyTicket())
        assertNull(session.acceptDelivery(session.latestTicket(), at("07:59"), false))
        assertEquals(Phase.RINGING, session.acceptDelivery(session.latestTicket(), at("08:00"), false)?.phase)
    }

    @Test
    fun awakeInvalidatesScheduledEarlyAlarmButKeepsFallback() {
        val asleep = armed().withNotice(SleepNotice(ASLEEP, at("00:30")), at("00:31"))
        val oldEarly = checkNotNull(asleep.earlyTicket())
        assertEquals(at("07:30"), oldEarly.at)

        val awake = asleep.withNotice(SleepNotice(AWAKE, at("04:00")), at("04:00"))
        assertNull(awake.earlyTicket())
        assertNull(awake.acceptDelivery(oldEarly, at("07:30"), true))
        assertNotNull(awake.acceptDelivery(awake.latestTicket(), at("08:00"), true))

        val asleepAgain = awake.withNotice(SleepNotice(ASLEEP, at("04:10")), at("04:11"))
        assertEquals(at("07:40"), asleepAgain.earlyTicket()?.at)
        assertEquals(asleep.latestTicket(), asleepAgain.latestTicket())
    }

    @Test
    fun earlyAndLatestCallbacksCannotBothClaimTheWake() {
        val session = armed().withNotice(SleepNotice(ASLEEP, at("00:30")), at("00:30"))
        val early = checkNotNull(session.earlyTicket())
        val ringing = checkNotNull(session.acceptDelivery(early, at("07:30"), true))
        assertNull(ringing.acceptDelivery(ringing.latestTicket(), at("08:00"), true))
        assertNull(ringing.acceptDelivery(early, at("08:00"), true))
    }

    @Test
    fun revokedSleepAccessDisablesEarlyWakeWithoutDisablingFallback() {
        val asleep = armed().withNotice(SleepNotice(ASLEEP, at("00:30")), at("00:30"))
        assertNull(asleep.acceptDelivery(checkNotNull(asleep.earlyTicket()), at("07:30"), false))
        assertNotNull(asleep.acceptDelivery(asleep.latestTicket(), at("08:00"), false))
    }

    @Test
    fun previousSessionAndCancelledAlarmIgnoreOldCallbacks() {
        val session = armed()
        assertNull(session.copy(id = "replacement").acceptDelivery(session.latestTicket(), at("08:00"), true))
        assertNull(session.copy(phase = Phase.CANCELLED).acceptDelivery(session.latestTicket(), at("08:00"), true))
    }

    @Test
    fun usesPublicationTimeAndKeepsOnlyOneCopyOfADuplicate() {
        val notice = SleepNotice(ASLEEP, at("00:30"))
        val once = armed().withNotice(notice, at("00:45"))
        assertEquals(at("07:30"), once.earlyTicket()?.at)
        assertEquals(once, once.withNotice(notice, at("00:46")))
        assertEquals(once, once.withNotice(SleepNotice(AWAKE, at("00:50")), at("00:49")))
    }

    @Test
    fun picksTheNextLocalWakeTimeAcrossMidnight() {
        val plans = initialWeek(null, zone)
        assertEquals(at("08:00").plusSeconds(86_400), nextPlannedWake(plans, at("22:00"), zone).latest)
        assertEquals(at("08:00"), nextPlannedWake(plans, at("07:00"), zone).latest)
    }

    @Test
    fun onlyRecognizesTheTwoAgreedMessages() {
        assertEquals(ASLEEP, recognizeSleepNotice("米家", "监测到入睡", null))
        assertEquals(AWAKE, recognizeSleepNotice(null, "监测到醒来"))
        assertNull(recognizeSleepNotice("监测到入睡", "监测到醒来"))
        assertNull(recognizeSleepNotice("监测到入睡预警"))
    }

    private fun armed() = WakeSession("session", at("00:00"), at("08:00"), 420)

    private val zone = ZoneOffset.ofHours(8)

    private fun at(time: String): Instant = LocalDate.of(2026, 11, 27).atTime(LocalTime.parse(time)).toInstant(zone)
}
