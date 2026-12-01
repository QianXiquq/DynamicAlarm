package local.dynamicalarm

import android.content.Context
import android.content.Intent
import android.util.Log
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

// The activity, notification listener, alarm receiver and ringing service share the main thread.
internal class WakeAlarm(private val context: Context) {
    private val store = WakeStore(context)
    private val platform = AlarmPlatform(context)

    fun arm(targetMinutes: Int, latest: Instant, now: Instant) {
        require(targetMinutes in 1..1_440 && latest > now)
        check(platform.canSchedule()) { "请先开启「闹钟和提醒」。" }
        val previous = store.read()
        check(previous?.isStartingOrRinging != true) { "请先停止当前闹钟。" }
        val session = WakeSession(UUID.randomUUID().toString(), now, latest, targetMinutes)
        activate(session, previous)
    }

    fun armOneTime(wake: OneTimeWake, now: Instant, zone: ZoneId) {
        check(platform.canSchedule()) { "请先开启「闹钟和提醒」。" }
        val previous = store.read()
        val session = wake.toSession(UUID.randomUUID().toString(), previous, now, zone)
        activate(session, previous)
        session.earlyTicket()?.let { early ->
            if (canReadSleepNotices(context)) scheduleEarly(early)
        }
    }

    private fun activate(session: WakeSession, previous: WakeSession?) {
        platform.schedule(session.latestTicket())
        if (!store.save(session)) {
            platform.cancel(session.latestTicket())
            error("无法保存闹钟，请重试。")
        }
        if (previous?.isArmed == true) {
            try {
                cancelTickets(previous)
            } catch (error: RuntimeException) {
                Log.e(ALARM_TAG, "Could not cancel previous alarms after replacement", error)
            }
        }
        Log.i(ALARM_TAG, "Armed latestAtMs=${session.latest.toEpochMilli()}")
    }

    fun record(notice: SleepNotice, now: Instant) {
        val previous = store.read() ?: return
        val updated = previous.withNotice(notice, now)
        if (updated == previous || !store.save(updated)) return

        val oldEarly = previous.earlyTicket()
        val newEarly = updated.earlyTicket()
        if (newEarly == oldEarly) return
        oldEarly?.let(platform::cancel)
        if (newEarly != null) scheduleEarly(newEarly)
        Log.i(ALARM_TAG, "Updated sleep schedule, earlyAtMs=${newEarly?.at?.toEpochMilli()}")
    }

    private fun scheduleEarly(ticket: AlarmTicket) {
        try {
            platform.schedule(ticket)
        } catch (error: SecurityException) {
            Log.e(ALARM_TAG, "Could not schedule early alarm", error)
        } catch (error: IllegalStateException) {
            Log.e(ALARM_TAG, "Could not schedule early alarm", error)
        }
    }

    fun restoreFutureAlarms(now: Instant) {
        val current = store.read() ?: return
        if ((!current.isArmed && !current.isStartingEarly) || current.latest <= now || !platform.canSchedule()) return
        try {
            platform.schedule(current.latestTicket())
            current.earlyTicket()?.takeIf { current.phase == Phase.ARMED }?.let { early ->
                if (!canReadSleepNotices(context)) platform.cancel(early)
                else if (early.at > now) platform.schedule(early)
            }
        } catch (error: SecurityException) {
            Log.e(ALARM_TAG, "Could not restore alarm schedules", error)
        } catch (error: IllegalStateException) {
            Log.e(ALARM_TAG, "Could not restore alarm schedules", error)
        }
    }

    fun deliver(ticket: AlarmTicket, now: Instant) {
        val current = store.read() ?: return
        val starting = current.acceptDelivery(ticket, now, canReadSleepNotices(context)) ?: return
        if (!store.save(starting)) return
        try {
            context.startForegroundService(Intent(context, RingingService::class.java).putWakeAttempt(ticket.attempt))
            Log.i(ALARM_TAG, "Delivered ${ticket.kind} atMs=${now.toEpochMilli()}")
        } catch (error: RuntimeException) {
            failToStart(ticket.attempt, error)
        }
    }

    fun confirmSoundStarted(attempt: WakeAttempt, now: Instant): Boolean {
        val ringing = store.read()?.confirmSoundStarted(attempt) ?: return false
        if (!store.save(ringing)) return false
        // A queued fallback will read RINGING and be ignored even if cancellation fails.
        try {
            cancelTickets(ringing)
        } catch (error: RuntimeException) {
            Log.e(ALARM_TAG, "Could not cancel remaining alarms after sound started", error)
        }
        try {
            ringing.detailsAfterSoundStarts(now)?.let(store::saveLatestWake)
        } catch (error: RuntimeException) {
            Log.e(ALARM_TAG, "Could not save wake details after sound started", error)
        }
        return true
    }

    fun failToStart(attempt: WakeAttempt, error: RuntimeException) {
        Log.e(ALARM_TAG, "Could not start ${attempt.kind} alarm sound", error)
        val failed = store.read()?.failToStart(attempt) ?: return
        store.save(failed)
    }

    fun cancelOrStop(): Boolean {
        val current = store.read() ?: return true
        return when {
            current.isArmed -> {
                if (!store.save(current.copy(phase = Phase.CANCELLED))) return false
                cancelTickets(current)
                true
            }
            current.isStartingOrRinging -> stop(current)
            else -> true
        }
    }

    fun stop(attempt: WakeAttempt): Boolean {
        val current = store.read() ?: return true
        if (current.attempt != attempt || !current.isStartingOrRinging) return true
        return stop(current)
    }

    private fun stop(current: WakeSession): Boolean {
        val saved = store.save(current.copy(phase = Phase.STOPPED))
        if (saved && current.phase == Phase.STARTING) cancelTickets(current)
        context.stopService(Intent(context, RingingService::class.java))
        return saved
    }

    private fun cancelTickets(session: WakeSession) {
        platform.cancel(session.latestTicket())
        session.earlyTicket()?.let(platform::cancel)
    }
}
