package local.dynamicalarm

import android.content.Context
import android.content.Intent
import android.util.Log
import java.time.Instant
import java.util.UUID

// The activity, notification listener, alarm receiver and ringing service share the main thread.
internal class WakeAlarm(private val context: Context) {
    private val store = WakeStore(context)
    private val platform = AlarmPlatform(context)

    fun arm(targetMinutes: Int, latest: Instant, now: Instant) {
        require(targetMinutes in 1..1_440 && latest > now)
        check(platform.canSchedule()) { "请先开启「闹钟和提醒」。" }
        val previous = store.read()
        check(previous?.phase != Phase.RINGING) { "请先停止当前闹钟。" }
        val session = WakeSession(UUID.randomUUID().toString(), now, latest, targetMinutes)
        platform.schedule(session.latestTicket())
        if (!store.save(session)) {
            platform.cancel(session.latestTicket())
            error("无法保存闹钟，请重试。")
        }
        if (previous?.phase == Phase.ARMED) cancelTickets(previous)
        Log.i(ALARM_TAG, "Armed latestAtMs=${latest.toEpochMilli()}")
    }

    fun record(notice: SleepNotice, now: Instant) {
        val previous = store.read() ?: return
        val updated = previous.withNotice(notice, now)
        if (updated == previous || !store.save(updated)) return

        val oldEarly = previous.earlyTicket()
        val newEarly = updated.earlyTicket()
        if (newEarly == oldEarly) return
        oldEarly?.let(platform::cancel)
        if (newEarly != null) {
            try {
                platform.schedule(newEarly)
            } catch (error: SecurityException) {
                Log.e(ALARM_TAG, "Could not schedule early alarm", error)
            } catch (error: IllegalStateException) {
                Log.e(ALARM_TAG, "Could not schedule early alarm", error)
            }
        }
        Log.i(ALARM_TAG, "Updated sleep schedule, earlyAtMs=${newEarly?.at?.toEpochMilli()}")
    }

    fun restoreFutureAlarms(now: Instant) {
        val current = store.read() ?: return
        if (current.phase != Phase.ARMED || current.latest <= now || !platform.canSchedule()) return
        try {
            platform.schedule(current.latestTicket())
            current.earlyTicket()?.let { early ->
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
        val ringing = current.acceptDelivery(ticket, now, canReadSleepNotices(context)) ?: return
        if (!store.save(ringing)) return
        cancelTickets(current)
        try {
            context.startForegroundService(Intent(context, RingingService::class.java).putExtra(EXTRA_SESSION_ID, ringing.id))
            Log.i(ALARM_TAG, "Delivered ${ticket.kind} atMs=${now.toEpochMilli()}")
        } catch (error: IllegalStateException) {
            fail(ringing.id, error)
        } catch (error: SecurityException) {
            fail(ringing.id, error)
        }
    }

    fun cancelOrStop(): Boolean {
        val current = store.read() ?: return true
        return when (current.phase) {
            Phase.ARMED -> {
                if (!store.save(current.copy(phase = Phase.CANCELLED))) return false
                cancelTickets(current)
                true
            }
            Phase.RINGING -> stop(current.id)
            else -> true
        }
    }

    fun stop(id: String): Boolean = finishRinging(id, Phase.STOPPED)

    fun fail(id: String, error: Exception) {
        Log.e(ALARM_TAG, "Could not start alarm sound", error)
        finishRinging(id, Phase.FAILED)
    }

    private fun finishRinging(id: String, phase: Phase): Boolean {
        val current = store.read() ?: return true
        if (id != current.id || current.phase != Phase.RINGING) return true
        val saved = store.save(current.copy(phase = phase))
        context.stopService(Intent(context, RingingService::class.java))
        return saved
    }

    private fun cancelTickets(session: WakeSession) {
        platform.cancel(session.latestTicket())
        session.earlyTicket()?.let(platform::cancel)
    }
}
