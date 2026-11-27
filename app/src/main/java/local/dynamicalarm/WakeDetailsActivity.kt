package local.dynamicalarm

import android.app.Activity
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import android.widget.TextView
import local.dynamicalarm.databinding.WakeDetailsContentBinding
import local.dynamicalarm.sleeprule.SleepWakeRule.State
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class WakeDetailsActivity : Activity() {
    private val store by lazy { WakeStore(this) }
    private val clockFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
    private val dateFormat = DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.ROOT)
    private val noticeTimeFormat = DateTimeFormatter.ofPattern("M月d日 HH:mm:ss", Locale.ROOT)
    private val latestTimeFormat = DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.ROOT)
    private val recordChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == WakeStore.LATEST_WAKE_KEY) render()
    }

    private lateinit var binding: WakeDetailsContentBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val menu = showSettingsMenu(R.string.wake_details_title)
        val view = layoutInflater.inflate(R.layout.wake_details_content, menu.menuContent, false)
        menu.menuContent.addView(view)
        binding = WakeDetailsContentBinding.bind(view)
    }

    override fun onStart() {
        super.onStart()
        store.preferences.registerOnSharedPreferenceChangeListener(recordChanged)
        render()
    }

    override fun onStop() {
        store.preferences.unregisterOnSharedPreferenceChangeListener(recordChanged)
        super.onStop()
    }

    private fun render() {
        val details = store.readLatestWake()
        binding.detailsEmpty.visibility = if (details == null) View.VISIBLE else View.GONE
        binding.detailsRecord.visibility = if (details == null) View.GONE else View.VISIBLE
        if (details == null) return

        val zone = ZoneId.systemDefault()
        binding.wakeReason.setText(details.kind.wakeReasonLabel())
        binding.wakeTime.text = clockFormat.format(details.rangAt.atZone(zone))
        binding.wakeDate.text = dateFormat.format(details.rangAt.atZone(zone))
        binding.recordTarget.text = getString(R.string.duration_value, details.targetMinutes / 60, details.targetMinutes % 60)
        binding.recordLatest.text = latestTimeFormat.format(details.latest.atZone(zone))
        binding.noticeList.removeAllViews()
        if (details.events.isEmpty()) {
            addNotice(getString(R.string.wake_details_no_notices))
        }
        details.events.forEach { notice ->
            val state = when (notice.state) {
                State.ASLEEP -> R.string.wake_details_asleep
                State.AWAKE -> R.string.wake_details_awake
            }
            val time = noticeTimeFormat.format(notice.publishedAt.atZone(zone))
            addNotice(getString(R.string.wake_details_summary, time, getString(state)))
        }
    }

    private fun addNotice(label: String) {
        binding.noticeList.addView(TextView(this).apply {
            text = label
            textSize = 15f
            setTextColor(getColor(R.color.ink))
            val padding = (resources.displayMetrics.density * 8).toInt()
            setPadding(0, padding, 0, padding)
        })
    }
}

internal fun AlarmKind.wakeReasonLabel(): Int = when (this) {
    AlarmKind.EARLY -> R.string.wake_details_target_reached
    AlarmKind.LATEST -> R.string.wake_details_deadline_reached
}
