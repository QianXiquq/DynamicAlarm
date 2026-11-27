package local.dynamicalarm.alarmprobe;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class RingingActivity extends Activity {
    private final SharedPreferences.OnSharedPreferenceChangeListener stateChanged = (prefs, key) -> {
        if (ProbeAlarm.ACTIVE.equals(key) && !isCurrentAlarm()) {
            finish();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!isCurrentAlarm()) {
            finish();
            return;
        }
        setShowWhenLocked(true);
        setTurnScreenOn(true);

        float density = getResources().getDisplayMetrics().density;
        int spacing = (int) (24 * density);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER);
        page.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(spacing + bars.left, bars.top, spacing + bars.right, bars.bottom);
            return insets;
        });

        TextView title = new TextView(this);
        title.setText("起床闹钟");
        title.setTextSize(30);
        page.addView(title);

        Button stop = new Button(this);
        stop.setText("停止响铃");
        stop.setTextSize(22);
        stop.setMinHeight((int) (64 * density));
        LinearLayout.LayoutParams buttonSize = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        buttonSize.topMargin = spacing;
        page.addView(stop, buttonSize);
        stop.setOnClickListener(view -> {
            long at = alarmTime();
            Log.i(ProbeAlarm.TAG, "Ringing screen stop atMs=" + at + "; keyguardShowing=" + keyguardShowing());
            ProbeAlarm.stop(this, at, "已停止响铃");
            finish();
        });
        setContentView(page);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (!isCurrentAlarm()) {
            finish();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        ProbeAlarm.state(this).registerOnSharedPreferenceChangeListener(stateChanged);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!isCurrentAlarm()) {
            finish();
            return;
        }
        Log.i(ProbeAlarm.TAG, "Ringing screen resumed atMs=" + alarmTime() + "; keyguardShowing=" + keyguardShowing());
    }

    @Override
    protected void onStop() {
        ProbeAlarm.state(this).unregisterOnSharedPreferenceChangeListener(stateChanged);
        super.onStop();
    }

    private boolean isCurrentAlarm() {
        return AlarmDelivery.matches(ProbeAlarm.state(this).getLong(ProbeAlarm.ACTIVE, 0), alarmTime());
    }

    private long alarmTime() {
        return getIntent().getLongExtra(ProbeAlarm.EXTRA_AT, 0);
    }

    private boolean keyguardShowing() {
        return getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
}
