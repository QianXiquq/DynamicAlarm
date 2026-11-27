package local.dynamicalarm.alarmprobe;

import android.Manifest;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

final class ProbeAlarm {
    static final String TAG = "AlarmClockProbe";
    static final String EXTRA_AT = "scheduled_at";
    static final String ACTION_RING = "local.dynamicalarm.alarmprobe.RING";
    static final String ACTION_STOP = "local.dynamicalarm.alarmprobe.STOP";
    static final String PENDING = "pending";
    static final String ACTIVE = "active";
    static final String EXPECTED = "expected";
    static final String DELIVERED = "delivered";
    static final String STATUS = "status";

    private ProbeAlarm() {}

    static SharedPreferences state(Context context) {
        return context.getSharedPreferences("alarm_test", Context.MODE_PRIVATE);
    }

    static PendingIntent openScreen(Context context) {
        return PendingIntent.getActivity(context, 0, new Intent(context, ProbeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE);
    }

    static boolean canUseFullScreen(Context context) {
        if (Build.VERSION.SDK_INT >= 34) {
            return context.getSystemService(NotificationManager.class).canUseFullScreenIntent();
        }
        return context.checkSelfPermission(Manifest.permission.USE_FULL_SCREEN_INTENT)
                == PackageManager.PERMISSION_GRANTED;
    }

    static PendingIntent showRingingScreen(Context context, long at) {
        Intent intent = new Intent(context, RingingActivity.class)
                .setData(Uri.fromParts("alarm-probe", Long.toString(at), null))
                .putExtra(EXTRA_AT, at)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE);
    }

    static PendingIntent stopAction(Context context, long at) {
        Intent intent = new Intent(context, AlarmReceiver.class).setAction(ACTION_STOP)
                .setData(Uri.fromParts("alarm-probe", Long.toString(at), null))
                .putExtra(EXTRA_AT, at);
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE);
    }

    static void schedule(Context context, long at) {
        AlarmManager manager = context.getSystemService(AlarmManager.class);
        if (!manager.canScheduleExactAlarms()) {
            throw new SecurityException("请先允许此 App 设置闹钟和提醒。");
        }
        SharedPreferences state = state(context);
        if (state.getLong(ACTIVE, 0) != 0) {
            throw new IllegalStateException("请先停止当前响铃。");
        }
        long previous = state.getLong(PENDING, 0);
        if (previous == at) {
            return;
        }
        PendingIntent delivery = delivery(context, at);
        manager.setAlarmClock(new AlarmManager.AlarmClockInfo(at, openScreen(context)), delivery);
        if (!state.edit().putLong(PENDING, at).putLong(EXPECTED, at).remove(DELIVERED)
                .putString(STATUS, "已设定").commit()) {
            manager.cancel(delivery);
            state.edit().putLong(PENDING, previous).putLong(EXPECTED, previous).remove(DELIVERED)
                    .putString(STATUS, "保存设置失败，请重试。").apply();
            throw new IllegalStateException("无法保存闹钟设置。");
        }
        if (previous != 0) {
            manager.cancel(delivery(context, previous));
        }
        Log.i(TAG, "Scheduled atMs=" + at + "; replacedAtMs=" + previous);
    }

    static void cancelOrStop(Context context) {
        SharedPreferences state = state(context);
        long pending = state.getLong(PENDING, 0);
        if (pending != 0) {
            state.edit().remove(PENDING).putString(STATUS, "已取消").apply();
            context.getSystemService(AlarmManager.class).cancel(delivery(context, pending));
            Log.i(TAG, "Cancelled atMs=" + pending);
        }
        stop(context, state.getLong(ACTIVE, 0), "已停止响铃");
    }

    static void stop(Context context, long at, String status) {
        SharedPreferences state = state(context);
        if (AlarmDelivery.matches(state.getLong(ACTIVE, 0), at)) {
            state.edit().remove(ACTIVE).putString(STATUS, status).apply();
            context.stopService(new Intent(context, RingingService.class));
            Log.i(TAG, "Stopped atMs=" + at + "; " + status);
        }
    }

    private static PendingIntent delivery(Context context, long at) {
        Intent intent = new Intent(context, AlarmReceiver.class).setAction(ACTION_RING)
                .setData(Uri.fromParts("alarm-probe", Long.toString(at), null))
                .putExtra(EXTRA_AT, at);
        return PendingIntent.getBroadcast(context, 0, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_ONE_SHOT);
    }
}
