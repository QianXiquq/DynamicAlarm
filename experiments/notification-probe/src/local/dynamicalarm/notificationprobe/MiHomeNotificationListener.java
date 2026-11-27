package local.dynamicalarm.notificationprobe;

import android.app.KeyguardManager;
import android.app.Notification;
import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;
import android.view.Display;

public final class MiHomeNotificationListener extends NotificationListenerService {
    private static final String TAG = "MiHomeNoticeProbe";

    static boolean connected;

    static SharedPreferences records(Context context) {
        return context.getSharedPreferences("received_events", Context.MODE_PRIVATE);
    }

    @Override
    public void onListenerConnected() {
        connected = true;
        Log.i(TAG, "Listener connected");
    }

    @Override
    public void onListenerDisconnected() {
        connected = false;
        Log.i(TAG, "Listener disconnected");
    }

    @Override
    public void onDestroy() {
        connected = false;
        super.onDestroy();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification posted) {
        if (!SleepEvent.isMiHome(posted.getPackageName())) {
            return;
        }
        long receivedAt = System.currentTimeMillis();
        long postedAt = posted.getPostTime();
        Notification notification = posted.getNotification();
        Bundle extras = notification.extras;
        if ((notification.flags & Notification.FLAG_GROUP_SUMMARY) != 0 || extras == null) {
            Log.i(TAG, "Ignored Mi Home group summary or missing fields; postedAtMs=" + postedAt);
            return;
        }
        SleepEvent event = SleepEvent.match(extras.getCharSequence(Notification.EXTRA_TITLE),
                extras.getCharSequence(Notification.EXTRA_TEXT),
                extras.getCharSequence(Notification.EXTRA_BIG_TEXT));
        if (event == null) {
            Log.i(TAG, "Ignored Mi Home notification with no unique exact match; postedAtMs=" + postedAt);
            return;
        }

        String key = event.name() + ".";
        SharedPreferences records = records(this);
        boolean keyguardShowing = getSystemService(KeyguardManager.class).isKeyguardLocked();
        Display display = getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        int screenState = display == null ? Display.STATE_UNKNOWN : display.getState();
        boolean first = !records.contains(key + "time");
        SharedPreferences.Editor editor = records.edit();
        if (first) {
            saveObservation(editor, key, receivedAt, postedAt, keyguardShowing, screenState);
        }
        saveObservation(editor, key + "latest.", receivedAt, postedAt, keyguardShowing, screenState);
        editor.apply();
        Log.i(TAG, "Matched " + event.name() + "; postedAtMs=" + postedAt + "; receivedAtMs=" + receivedAt
                + "; screenState=" + screenState + "; keyguardShowing=" + keyguardShowing + "; first=" + first);
    }

    private static void saveObservation(SharedPreferences.Editor editor, String key, long receivedAt,
                                        long postedAt, boolean keyguardShowing, int screenState) {
        editor
                .putLong(key + "time", receivedAt)
                .putLong(key + "posted", postedAt)
                .putBoolean(key + "locked", keyguardShowing)
                .putInt(key + "screen", screenState);
    }
}
