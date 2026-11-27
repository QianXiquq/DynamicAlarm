package local.dynamicalarm.notificationprobe;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Display;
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
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    private TextView status;
    private TextView events;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        int spacing = (int) (getResources().getDisplayMetrics().density * 24);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(spacing, spacing, spacing, spacing);

        TextView title = new TextView(this);
        title.setText("米家通知测试");
        title.setTextSize(24);
        column.addView(title);

        status = new TextView(this);
        status.setTextSize(16);
        column.addView(status);
        addButton(column, "打开通知访问设置", this::openSettings);
        addButton(column, "刷新", this::refresh);

        events = new TextView(this);
        events.setTextSize(16);
        events.setTextIsSelectable(true);
        column.addView(events);
        addButton(column, "清空测试记录", () -> {
            MiHomeNotificationListener.records(this).edit().clear().apply();
            refresh();
            Toast.makeText(this, "测试记录已清空", Toast.LENGTH_SHORT).show();
        });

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
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void addButton(LinearLayout column, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(view -> action.run());
        column.addView(button);
    }

    private void openSettings() {
        Intent detail = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listener().flattenToString());
        try {
            startActivity(detail);
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
            } catch (ActivityNotFoundException missingSettings) {
                Toast.makeText(this, "请在手机设置中搜索「通知访问」", Toast.LENGTH_LONG).show();
            }
        }
    }

    private ComponentName listener() {
        return new ComponentName(this, MiHomeNotificationListener.class);
    }

    private void refresh() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (!manager.isNotificationListenerAccessGranted(listener())) {
            status.setText("通知访问未开启");
        } else if (MiHomeNotificationListener.connected) {
            status.setText("监听已连接");
        } else {
            status.setText("通知访问已开启，监听尚未连接。请稍后刷新。");
        }

        SharedPreferences records = MiHomeNotificationListener.records(this);
        StringBuilder result = new StringBuilder("清空后的接收记录");
        for (SleepEvent event : SleepEvent.values()) {
            String key = event.name() + ".";
            long firstTime = records.getLong(key + "time", 0);
            result.append("\n\n").append(event.message).append('\n');
            if (firstTime == 0) {
                result.append("暂无记录");
                continue;
            }
            result.append("首次收到 ").append(formatTime(firstTime));
            appendDetails(result, records, key);
            String latestKey = key + "latest.";
            long latestTime = records.getLong(latestKey + "time", 0);
            if (latestTime != 0 && latestTime != firstTime) {
                result.append("\n\n最近一次收到 ").append(formatTime(latestTime));
                appendDetails(result, records, latestKey);
            }
        }
        events.setText(result);
    }

    private static void appendDetails(StringBuilder result, SharedPreferences records, String key) {
        if (!records.contains(key + "posted")) {
            result.append("\n旧版记录。请先清空，再开始新一轮测试。");
            return;
        }
        result.append("\n系统发布 ").append(formatTime(records.getLong(key + "posted", 0)));
        result.append("\n屏幕状态 ").append(screenLabel(records.getInt(key + "screen", Display.STATE_UNKNOWN)));
        result.append("\n锁屏界面 ").append(records.getBoolean(key + "locked", false) ? "显示" : "未显示");
    }

    private static String formatTime(long time) {
        return time > 0 ? TIME.format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())) : "未知";
    }

    private static String screenLabel(int state) {
        switch (state) {
            case Display.STATE_OFF:
                return "熄屏";
            case Display.STATE_ON:
                return "亮屏";
            case Display.STATE_DOZE:
            case Display.STATE_DOZE_SUSPEND:
                return "低功耗显示";
            case Display.STATE_UNKNOWN:
                return "未知";
            default:
                return "其他状态（" + state + "）";
        }
    }
}
