package local.dynamicalarm

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import local.dynamicalarm.sleeprule.SleepWakeRule.State
import java.time.Instant

class MiHomeListener : NotificationListenerService() {
    override fun onNotificationPosted(posted: StatusBarNotification) {
        if (posted.packageName != "com.xiaomi.smarthome" || posted.postTime <= 0) return
        val notification = posted.notification
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = notification.extras ?: return
        val state = recognizeSleepNotice(
            extras.getCharSequence(Notification.EXTRA_TITLE),
            extras.getCharSequence(Notification.EXTRA_TEXT),
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT),
        ) ?: return
        WakeAlarm(this).record(SleepNotice(state, Instant.ofEpochMilli(posted.postTime)), Instant.now())
    }
}

internal fun recognizeSleepNotice(vararg fields: CharSequence?): State? {
    val asleep = fields.any { it != null && "监测到入睡".contentEquals(it) }
    val awake = fields.any { it != null && "监测到醒来".contentEquals(it) }
    return when {
        asleep && !awake -> State.ASLEEP
        awake && !asleep -> State.AWAKE
        else -> null
    }
}
