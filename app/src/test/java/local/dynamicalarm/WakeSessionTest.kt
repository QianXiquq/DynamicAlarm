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
        val starting = checkNotNull(session.acceptDelivery(session.latestTicket(), at("08:00"), false))
        assertEquals(Phase.STARTING, starting.phase)
        assertEquals(Phase.RINGING, starting.confirmSoundStarted(session.latestTicket().attempt)?.phase)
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
        val starting = checkNotNull(session.acceptDelivery(early, at("07:30"), true))
        assertNull(starting.acceptDelivery(early, at("07:30"), true))
        val ringing = checkNotNull(starting.confirmSoundStarted(early.attempt))
        assertNull(ringing.acceptDelivery(ringing.latestTicket(), at("08:00"), true))
        assertNull(ringing.acceptDelivery(early, at("08:00"), true))
        assertNull(ringing.copy(phase = Phase.STOPPED).acceptDelivery(ringing.latestTicket(), at("08:00"), true))
    }

    @Test
    fun failedEarlyStartKeepsTheOriginalDeadlineAndWaitsForIt() {
        val session = armed("08:30").withNotice(SleepNotice(ASLEEP, at("00:40")), at("00:41"))
        val early = checkNotNull(session.earlyTicket())
        assertEquals(at("07:40"), early.at)
        val starting = checkNotNull(session.acceptDelivery(early, at("07:40"), true))
        val waiting = checkNotNull(starting.failToStart(early.attempt))
        assertEquals(Phase.WAITING_FOR_LATEST, waiting.phase)
        assertEquals(session.latestTicket(), waiting.latestTicket())
        assertNull(waiting.firedAt)
        assertNull(waiting.acceptDelivery(early, at("07:41"), true))

        val updated = waiting.withNotice(SleepNotice(AWAKE, at("07:45")), at("07:46"))
        assertEquals(2, updated.events.size)
        assertNull(updated.earlyTicket())
        assertNull(updated.acceptDelivery(updated.latestTicket(), at("08:29"), true))
        val fallback = checkNotNull(updated.acceptDelivery(updated.latestTicket(), at("08:30"), true))
        assertEquals(Phase.RINGING, fallback.confirmSoundStarted(updated.latestTicket().attempt)?.phase)
        assertEquals(Phase.FAILED, fallback.failToStart(updated.latestTicket().attempt)?.phase)
    }

    @Test
    fun deadlineCanTakeOverAnEarlyAttemptThatNeverConfirmedPlayback() {
        val session = armed("08:30").withNotice(SleepNotice(ASLEEP, at("00:40")), at("00:41"))
        val early = checkNotNull(session.earlyTicket())
        val latest = session.latestTicket()
        assertNull(session.acceptDelivery(early, at("08:30"), true))
        val starting = checkNotNull(session.acceptDelivery(early, at("07:40"), true))
        val fallback = checkNotNull(starting.acceptDelivery(latest, at("08:30"), false))

        assertEquals(latest.attempt, fallback.attempt)
        assertNull(fallback.confirmSoundStarted(early.attempt))
        assertNull(fallback.failToStart(early.attempt))
        assertNull(fallback.acceptDelivery(latest, at("08:30"), false))
        assertEquals(Phase.RINGING, fallback.confirmSoundStarted(latest.attempt)?.phase)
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

    private fun armed(latest: String = "08:00") = WakeSession("session", at("00:00"), at(latest), 420)

    private val zone = ZoneOffset.ofHours(8)

    private fun at(time: String): Instant = LocalDate.of(2026, 11, 27).atTime(LocalTime.parse(time)).toInstant(zone)
}
