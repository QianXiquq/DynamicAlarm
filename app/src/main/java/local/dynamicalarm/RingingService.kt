package local.dynamicalarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import java.time.Instant

class RingingService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var ringtone: Ringtone? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // A duplicate or stale service start must leave any playing alarm alone.
        if (ringtone != null) return START_NOT_STICKY
        val current = WakeStore(this).read()
        val active = intent?.wakeAttempt()?.takeIf { current?.phase == Phase.STARTING && current.attempt == it }
        val alarm = WakeAlarm(this)
        try {
            startForeground(NOTIFICATION_ID, notification(active), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            if (active == null) {
                stopSelf(startId)
                return START_NOT_STICKY
            }
            val sound = checkNotNull(RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)))
            ringtone = sound
            sound.audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            sound.isLooping = true
            sound.play()
            check(sound.isPlaying) { "Alarm ringtone did not start" }
            check(alarm.confirmSoundStarted(active, Instant.now())) { "Could not confirm alarm playback" }
        } catch (error: RuntimeException) {
            if (active != null) alarm.failToStart(active, error)
            else Log.e(ALARM_TAG, "Could not finish a stale alarm service start", error)
            stopSound()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        Log.i(ALARM_TAG, "Started ${active.kind} alarm sound")
        handler.postDelayed({ alarm.stop(active) }, RING_LIMIT_MS)
        return START_NOT_STICKY
    }

    private fun notification(attempt: WakeAttempt?): Notification {
        val channel = NotificationChannel(CHANNEL, "闹钟响铃", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("DynamicAlarm")
            .setContentText(if (attempt == null) "闹钟已结束" else "起床闹钟正在响铃")
            .setContentIntent(openMain(this))
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .apply {
                if (attempt != null) {
                    addAction(Notification.Action.Builder(
                        Icon.createWithResource(this@RingingService, android.R.drawable.ic_menu_close_clear_cancel),
                        "停止响铃", stopAlarmAction(this@RingingService, attempt),
                    ).build())
                    if (canUseFullScreen(this@RingingService)) {
                        setFullScreenIntent(showRingingScreen(this@RingingService, attempt), true)
                    }
                }
            }.build()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun stopSound() {
        val sound = ringtone ?: return
        ringtone = null
        try {
            sound.stop()
        } catch (error: RuntimeException) {
            Log.e(ALARM_TAG, "Could not stop alarm sound", error)
        }
    }

    private companion object {
        const val CHANNEL = "waking_alarm"
        const val NOTIFICATION_ID = 1
        const val RING_LIMIT_MS = 5 * 60_000L
    }
}
