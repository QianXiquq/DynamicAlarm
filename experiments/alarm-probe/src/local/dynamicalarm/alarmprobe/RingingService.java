package local.dynamicalarm.alarmprobe;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

public final class RingingService extends Service {
    // Notification channel importance is fixed once the channel has been created.
    private static final String CHANNEL = "ringing_alarm_alert";
    private static final int NOTIFICATION_ID = 1;
    private static final long TEST_RING_LIMIT_MS = 60_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Ringtone ringtone;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        long at = intent == null ? 0 : intent.getLongExtra(ProbeAlarm.EXTRA_AT, 0);
        try {
            boolean active = AlarmDelivery.matches(ProbeAlarm.state(this).getLong(ProbeAlarm.ACTIVE, 0), at);
            startForeground(NOTIFICATION_ID, ringingNotification(at, active),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            if (!active) {
                stopSelf(startId);
                return START_NOT_STICKY;
            }
            if (ringtone != null) {
                return START_NOT_STICKY;
            }
            ringtone = RingtoneManager.getRingtone(this,
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM));
            if (ringtone == null) {
                throw new IllegalStateException("系统闹钟铃声不可用");
            }
            ringtone.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build());
            ringtone.setLooping(true);
            ringtone.play();
            if (!ringtone.isPlaying()) {
                throw new IllegalStateException("系统铃声未开始播放");
            }
            ProbeAlarm.state(this).edit().putString(ProbeAlarm.STATUS, "正在响铃").apply();
            Log.i(ProbeAlarm.TAG, "Ringing atMs=" + at + "; startedAtMs=" + System.currentTimeMillis());
            handler.postDelayed(() -> ProbeAlarm.stop(this, at, "已到测试响铃时限"), TEST_RING_LIMIT_MS);
        } catch (IllegalStateException | SecurityException error) {
            ProbeAlarm.stop(this, at, "响铃未成功，请检查闹钟铃声和音量。");
            stopSelf(startId);
            Log.e(ProbeAlarm.TAG, "Could not ring", error);
        }
        return START_NOT_STICKY;
    }

    private Notification ringingNotification(long at, boolean active) {
        NotificationChannel channel = new NotificationChannel(CHANNEL, "闹钟响铃和停止",
                NotificationManager.IMPORTANCE_HIGH);
        channel.setSound(null, null);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
        Notification.Action stop = new Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                "停止", ProbeAlarm.stopAction(this, at)).build();
        Notification.Builder notification = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("起床闹钟测试")
                .setContentText(active ? "正在响铃" : "闹钟已结束")
                .setContentIntent(ProbeAlarm.openScreen(this))
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .setOngoing(true)
                .addAction(stop);
        boolean fullScreen = active && ProbeAlarm.canUseFullScreen(this);
        if (fullScreen) {
            notification.setFullScreenIntent(ProbeAlarm.showRingingScreen(this, at), true);
        }
        Log.i(ProbeAlarm.TAG, "Ringing notification atMs=" + at + "; fullScreenRequested=" + fullScreen);
        return notification.build();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (ringtone != null) {
            ringtone.stop();
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
