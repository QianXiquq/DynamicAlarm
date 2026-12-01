package local.dynamicalarm

import android.app.Activity
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import local.dynamicalarm.databinding.OneTimeWakeBinding
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class OneTimeWakeActivity : Activity() {
    private lateinit var draft: OneTimeWake
    private lateinit var binding: OneTimeWakeBinding
    private val pickers by lazy { WakePlanPickers(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        draft = if (savedInstanceState == null) {
            oneTimeWakeFor(WeeklyPlanStore(this).read(), WakeStore(this).read(), Instant.now(), ZoneId.systemDefault())
        } else {
            OneTimeWake(
                LocalDate.ofEpochDay(savedInstanceState.getLong(DATE)),
                DayPlan(savedInstanceState.getInt(TARGET), LocalTime.ofSecondOfDay(savedInstanceState.getLong(LATEST))),
                savedInstanceState.getString(SESSION_ID),
            )
        }

        val menu = showSettingsMenu(R.string.one_time_action)
        menu.menuHint.setText(R.string.one_time_hint)
        menu.menuHint.visibility = View.VISIBLE
        val view = layoutInflater.inflate(R.layout.one_time_wake, menu.menuContent, false)
        menu.menuContent.addView(view)
        binding = OneTimeWakeBinding.bind(view)
        binding.oneTimeDay.dayTitle.text = getString(R.string.one_time_date, DATE_FORMAT.format(draft.date), draft.date.dayOfWeek.label())
        binding.oneTimeDay.targetField.setRowAction {
            pickers.pickDuration(binding.oneTimeDay.dayTitle.text, draft.plan.targetMinutes) {
                draft = draft.copy(plan = draft.plan.copy(targetMinutes = it))
                render()
                true
            }
        }
        binding.oneTimeDay.latestField.setRowAction {
            pickers.pickTime(binding.oneTimeDay.dayTitle.text, draft.plan.latestTime) {
                draft = draft.copy(plan = draft.plan.copy(latestTime = it))
                render()
                true
            }
        }
        binding.oneTimeApply.setOnClickListener { applyDraft() }
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(DATE, draft.date.toEpochDay())
        outState.putInt(TARGET, draft.plan.targetMinutes)
        outState.putLong(LATEST, draft.plan.latestTime.toSecondOfDay().toLong())
        outState.putString(SESSION_ID, draft.originalSessionId)
    }

    private fun render() {
        val minutes = draft.plan.targetMinutes
        val target = getString(R.string.duration_value, minutes / 60, minutes % 60)
        val latest = CLOCK_FORMAT.format(draft.plan.latestTime)
        binding.oneTimeDay.dayTarget.text = target
        binding.oneTimeDay.dayLatest.text = latest
        binding.oneTimeDay.targetField.describe(getString(R.string.target_sleep_label), target)
        binding.oneTimeDay.latestField.describe(getString(R.string.latest_wake_label), latest)
    }

    private fun applyDraft() {
        if (!AlarmPlatform(this).canSchedule()) {
            openAppSetting(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
            return
        }
        try {
            WakeAlarm(this).armOneTime(draft, Instant.now(), ZoneId.systemDefault())
            setResult(RESULT_OK)
            finish()
        } catch (error: IllegalStateException) {
            Toast.makeText(this, error.message ?: getString(R.string.schedule_failed), Toast.LENGTH_LONG).show()
        } catch (_: SecurityException) {
            Toast.makeText(this, R.string.schedule_denied, Toast.LENGTH_LONG).show()
        }
    }

    private companion object {
        const val DATE = "one_time_date"
        const val TARGET = "one_time_target"
        const val LATEST = "one_time_latest"
        const val SESSION_ID = "one_time_session_id"
        val CLOCK_FORMAT = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
        val DATE_FORMAT = DateTimeFormatter.ofPattern("M月d日", Locale.ROOT)
    }
}
