package local.dynamicalarm

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.time.Instant

internal const val ALARM_TAG = "DynamicAlarm"
internal const val ACTION_DELIVER = "local.dynamicalarm.DELIVER"
internal const val ACTION_STOP = "local.dynamicalarm.STOP"
internal const val EXTRA_SESSION_ID = "session_id"
private const val EXTRA_KIND = "alarm_kind"
private const val EXTRA_AT = "alarm_at"

internal class AlarmPlatform(private val context: Context) {
    private val manager = context.getSystemService(AlarmManager::class.java)

    fun canSchedule(): Boolean = manager.canScheduleExactAlarms()

    fun schedule(ticket: AlarmTicket) {
        manager.setAlarmClock(AlarmManager.AlarmClockInfo(ticket.at.toEpochMilli(), openMain(context)), delivery(ticket))
    }

    fun cancel(ticket: AlarmTicket) {
        val pending = PendingIntent.getBroadcast(
            context, 0, ticketIntent(ticket), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
        ) ?: return
        manager.cancel(pending)
        pending.cancel()
    }

    private fun delivery(ticket: AlarmTicket): PendingIntent = PendingIntent.getBroadcast(
        context, 0, ticketIntent(ticket), PendingIntent.FLAG_IMMUTABLE,
    )

    private fun ticketIntent(ticket: AlarmTicket) = Intent(context, AlarmReceiver::class.java).apply {
        action = ACTION_DELIVER
        data = alarmUri(ticket.sessionId, ticket.kind.name, ticket.at.toEpochMilli().toString())
        putWakeAttempt(ticket.attempt)
        putExtra(EXTRA_AT, ticket.at.toEpochMilli())
    }
}

internal fun Intent.alarmTicket(): AlarmTicket? {
    val attempt = wakeAttempt() ?: return null
    val millis = getLongExtra(EXTRA_AT, 0)
    return if (millis > 0) AlarmTicket(attempt.sessionId, attempt.kind, Instant.ofEpochMilli(millis)) else null
}

internal fun Intent.wakeAttempt(): WakeAttempt? {
    val id = getStringExtra(EXTRA_SESSION_ID) ?: return null
    val kind = AlarmKind.entries.firstOrNull { it.name == getStringExtra(EXTRA_KIND) } ?: return null
    return WakeAttempt(id, kind)
}

internal fun Intent.putWakeAttempt(attempt: WakeAttempt): Intent =
    putExtra(EXTRA_SESSION_ID, attempt.sessionId).putExtra(EXTRA_KIND, attempt.kind.name)

internal fun openMain(context: Context): PendingIntent = PendingIntent.getActivity(
    context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
    PendingIntent.FLAG_IMMUTABLE,
)

internal fun stopAlarmAction(context: Context, attempt: WakeAttempt): PendingIntent = PendingIntent.getBroadcast(
    context, 0, Intent(context, AlarmReceiver::class.java).apply {
        action = ACTION_STOP
        data = alarmUri(attempt.sessionId, attempt.kind.name, "stop")
        putWakeAttempt(attempt)
    }, PendingIntent.FLAG_IMMUTABLE,
)

internal fun showRingingScreen(context: Context, attempt: WakeAttempt): PendingIntent = PendingIntent.getActivity(
    context, 0, Intent(context, RingingActivity::class.java).apply {
        data = alarmUri(attempt.sessionId, attempt.kind.name, "ringing")
        putWakeAttempt(attempt)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }, PendingIntent.FLAG_IMMUTABLE,
)

internal fun canUseFullScreen(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= 34) {
        return context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
    }
    return context.checkSelfPermission(Manifest.permission.USE_FULL_SCREEN_INTENT) == PackageManager.PERMISSION_GRANTED
}

internal fun miHomeListenerComponent(context: Context) = ComponentName(context, MiHomeListener::class.java)

internal fun canReadSleepNotices(context: Context): Boolean =
    context.getSystemService(NotificationManager::class.java)
        .isNotificationListenerAccessGranted(miHomeListenerComponent(context))

private fun alarmUri(vararg parts: String): Uri = Uri.Builder().scheme("dynamic-alarm").authority("wake").apply {
    parts.forEach { appendPath(it) }
}.build()
