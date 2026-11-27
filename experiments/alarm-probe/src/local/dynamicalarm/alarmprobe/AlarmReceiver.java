package local.dynamicalarm.alarmprobe;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;

public final class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        long scheduledAt = intent.getLongExtra(ProbeAlarm.EXTRA_AT, 0);
        if (ProbeAlarm.ACTION_STOP.equals(intent.getAction())) {
            ProbeAlarm.stop(context, scheduledAt, "已停止响铃");
            return;
        }
        if (!ProbeAlarm.ACTION_RING.equals(intent.getAction())) {
            return;
        }

        SharedPreferences state = ProbeAlarm.state(context);
        long deliveredAt = System.currentTimeMillis();
        if (!AlarmDelivery.shouldRing(state.getLong(ProbeAlarm.PENDING, 0), scheduledAt, deliveredAt)) {
            Log.i(ProbeAlarm.TAG, "Ignored delivery for atMs=" + scheduledAt);
            return;
        }
        state.edit().remove(ProbeAlarm.PENDING).putLong(ProbeAlarm.ACTIVE, scheduledAt)
                .putLong(ProbeAlarm.DELIVERED, deliveredAt).putString(ProbeAlarm.STATUS, "系统已触发").apply();
        Log.i(ProbeAlarm.TAG, "Delivered atMs=" + scheduledAt + "; receivedAtMs=" + deliveredAt);
        try {
            context.startForegroundService(new Intent(context, RingingService.class)
                    .putExtra(ProbeAlarm.EXTRA_AT, scheduledAt));
        } catch (IllegalStateException | SecurityException error) {
            ProbeAlarm.stop(context, scheduledAt, "系统阻止启动响铃服务。");
            Log.e(ProbeAlarm.TAG, "Could not start ringing service", error);
        }
    }
}
