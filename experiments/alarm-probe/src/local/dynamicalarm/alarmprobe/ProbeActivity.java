package local.dynamicalarm.alarmprobe;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public final class ProbeActivity extends Activity {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private final SharedPreferences.OnSharedPreferenceChangeListener listener = (prefs, key) -> refresh();

    private TextView status;
    private Button notifications;
    private Button fullScreenSettings;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int spacing = (int) (getResources().getDisplayMetrics().density * 24);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(spacing, spacing, spacing, spacing);

        TextView title = new TextView(this);
        title.setText("起床闹钟测试");
        title.setTextSize(24);
        column.addView(title);

        status = new TextView(this);
        status.setTextSize(16);
        status.setTextIsSelectable(true);
        column.addView(status);
        addButton(column, "打开闹钟权限设置", this::openAlarmSettings);
        notifications = addButton(column, "开启通知以使用停止按钮", this::enableNotifications);
        fullScreenSettings = addButton(column, "打开全屏通知设置", this::openFullScreenSettings);
        addButton(column, "设为 1 分钟后", () -> schedule(60_000));
        addButton(column, "设为 2 分钟后", () -> schedule(120_000));
        addButton(column, "取消或停止响铃", () -> ProbeAlarm.cancelOrStop(this));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(column);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        setContentView(scroll);
    }

    @Override
    protected void onStart() {
        super.onStart();
        ProbeAlarm.state(this).registerOnSharedPreferenceChangeListener(listener);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onStop() {
        ProbeAlarm.state(this).unregisterOnSharedPreferenceChangeListener(listener);
        super.onStop();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        refresh();
    }

    private Button addButton(LinearLayout column, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(view -> action.run());
        column.addView(button);
        return button;
    }

    private void openAlarmSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.fromParts("package", getPackageName(), null)));
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, "请在系统设置中搜索「闹钟和提醒」。", Toast.LENGTH_LONG).show();
        }
    }

    private void enableNotifications() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
            return;
        }
        startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
    }

    private void openFullScreenSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                    Uri.fromParts("package", getPackageName(), null)));
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, "请在系统设置中搜索「全屏通知」。", Toast.LENGTH_LONG).show();
        }
    }

    private void schedule(long delayMs) {
        try {
            ProbeAlarm.schedule(this, System.currentTimeMillis() + delayMs);
        } catch (IllegalStateException | SecurityException error) {
            Toast.makeText(this, "闹钟设置失败。" + error.getMessage(), Toast.LENGTH_LONG).show();
        }
        refresh();
    }

    private void refresh() {
        SharedPreferences record = ProbeAlarm.state(this);
        boolean allowed = getSystemService(AlarmManager.class).canScheduleExactAlarms();
        boolean fullScreen = ProbeAlarm.canUseFullScreen(this);
        StringBuilder details = new StringBuilder(allowed ? "闹钟权限已开启" : "闹钟权限未开启");
        details.append(fullScreen ? "\n全屏通知已开启" : "\n全屏通知未开启");
        details.append('\n').append(record.getString(ProbeAlarm.STATUS, "尚未设定"));
        long expected = record.getLong(ProbeAlarm.EXPECTED, 0);
        if (expected != 0) {
            details.append("\n设定时间 ").append(formatTime(expected));
        }
        long delivered = record.getLong(ProbeAlarm.DELIVERED, 0);
        if (delivered != 0) {
            details.append("\n系统触发 ").append(formatTime(delivered));
        }
        status.setText(details);
        boolean canShowNotification = getSystemService(NotificationManager.class).areNotificationsEnabled();
        notifications.setVisibility(canShowNotification ? View.GONE : View.VISIBLE);
        fullScreenSettings.setVisibility(Build.VERSION.SDK_INT >= 34 && !fullScreen ? View.VISIBLE : View.GONE);
    }

    private static String formatTime(long millis) {
        return TIME.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()));
    }
}
