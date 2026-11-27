package local.dynamicalarm

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import local.dynamicalarm.databinding.ActivityMainBinding
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : Activity() {
    private val store by lazy { WakeStore(this) }
    private val weeklyPlans by lazy { WeeklyPlanStore(this) }
    private val planEditor by lazy { WeeklyPlanEditor(this, weeklyPlans, ::render) }
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val clockFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
    private val dateFormat = DateTimeFormatter.ofPattern("M月d日", Locale.ROOT)
    private val recordChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            WakeStore.KEY -> render()
            WakeStore.LATEST_WAKE_KEY -> renderLatestWake()
        }
    }

    private lateinit var displayedPlan: PlannedWake
    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        binding = ActivityMainBinding.bind(findViewById(R.id.main_root))
        binding.root.addSystemBarPadding()
        binding.targetRow.setRowAction { planEditor.editTarget(displayedPlan.date.dayOfWeek) }
        binding.latestRow.setRowAction { planEditor.editLatest(displayedPlan.date.dayOfWeek) }
        binding.weeklyPlanAction.setOnClickListener { startActivity(Intent(this, WeeklyPlanActivity::class.java)) }
        binding.permissionsRow.setRowAction { startActivity(Intent(this, PermissionsActivity::class.java)) }
        binding.wakeDetailsRow.setRowAction { startActivity(Intent(this, WakeDetailsActivity::class.java)) }
        binding.primaryAction.setOnClickListener {
            if (store.read()?.phase == Phase.RINGING) cancelOrStop() else armAlarm()
        }
        binding.cancelAction.setOnClickListener { cancelOrStop() }
    }

    override fun onStart() {
        super.onStart()
        store.preferences.registerOnSharedPreferenceChangeListener(recordChanged)
    }

    override fun onResume() {
        super.onResume()
        WakeAlarm(this).restoreFutureAlarms(Instant.now())
        render()
        renderLatestWake()
    }

    override fun onStop() {
        store.preferences.unregisterOnSharedPreferenceChangeListener(recordChanged)
        super.onStop()
    }

    private fun render() {
        val current = store.read()
        val now = Instant.now()
        val upcoming = nextPlannedWake(weeklyPlans.read(), now, zone)
        displayedPlan = upcoming
        val canSchedule = AlarmPlatform(this).canSchedule()
        val hasMiHomeAccess = canReadSleepNotices(this)
        val armed = current?.takeIf { it.phase == Phase.ARMED }
        val earlier = armed?.takeIf { canSchedule && hasMiHomeAccess && it.latest > now }?.earlyTicket()?.at
        val lastRing = current?.firedAt
        val time = earlier ?: armed?.latest ?: lastRing ?: upcoming.latest
        val localTime = time.atZone(zone)

        binding.alarmBadge.setText(when (current?.phase) {
            Phase.ARMED -> when {
                !canSchedule -> R.string.alarm_unavailable
                current.latest <= now -> R.string.alarm_expired
                else -> R.string.alarm_active
            }
            Phase.RINGING -> R.string.alarm_ringing
            Phase.STOPPED -> R.string.alarm_stopped
            Phase.CANCELLED -> R.string.alarm_canceled
            Phase.FAILED -> R.string.alarm_failed
            null -> R.string.alarm_inactive
        })
        binding.clockLabel.setText(when {
            earlier != null -> R.string.next_wake_label
            lastRing != null -> R.string.last_ring_label
            else -> R.string.latest_wake_label
        })
        binding.clockTime.text = clockFormat.format(localTime)
        binding.clockDetail.text = when {
            armed != null && !canSchedule -> getString(R.string.open_alarm_access_hint)
            current?.phase == Phase.FAILED -> getString(R.string.check_alarm_sound)
            earlier != null -> {
                val deadline = armed.latest.atZone(zone)
                val latestLabel = if (deadline.toLocalDate() == localTime.toLocalDate()) {
                    clockFormat.format(deadline)
                } else {
                    getString(R.string.date_and_time, dateFormat.format(deadline), clockFormat.format(deadline))
                }
                getString(R.string.latest_time_detail, dateFormat.format(localTime), latestLabel)
            }
            else -> dateFormat.format(localTime)
        }
        val source = getString(when {
            !hasMiHomeAccess -> R.string.sleep_access_off
            armed?.events?.isEmpty() == true -> R.string.sleep_waiting
            armed != null -> R.string.sleep_received
            else -> R.string.sleep_access_on
        })
        binding.sleepSource.text = source
        binding.permissionsRow.describe(getString(R.string.permissions_and_mihome), source)

        val day = upcoming.date.dayOfWeek.label()
        binding.planDay.text = getString(R.string.next_weekly_plan, day, dateFormat.format(upcoming.date))
        val targetMinutes = upcoming.plan.targetMinutes
        val target = getString(R.string.duration_value, targetMinutes / 60, targetMinutes % 60)
        val latest = clockFormat.format(upcoming.plan.latestTime)
        binding.targetValue.text = target
        binding.latestValue.text = latest
        binding.targetRow.describe(getString(R.string.weekly_day_title, day, getString(R.string.target_sleep_label)), target)
        binding.latestRow.describe(getString(R.string.weekly_day_title, day, getString(R.string.latest_wake_label)), latest)
        binding.primaryAction.setText(when (current?.phase) {
            Phase.RINGING -> R.string.stop_ringing
            Phase.ARMED -> R.string.update_alarm
            else -> R.string.arm_alarm
        })
        binding.cancelAction.visibility = if (armed != null) View.VISIBLE else View.GONE
    }

    private fun renderLatestWake() {
        val latest = store.readLatestWake()
        val summary = if (latest == null) {
            getString(R.string.wake_details_empty)
        } else {
            val rangAt = latest.rangAt.atZone(zone)
            val dateTime = getString(R.string.date_and_time, dateFormat.format(rangAt), clockFormat.format(rangAt))
            getString(R.string.wake_details_summary, dateTime, getString(latest.kind.wakeReasonLabel()))
        }
        binding.wakeDetailsSummary.text = summary
        binding.wakeDetailsRow.describe(getString(R.string.wake_details_title), summary)
    }

    private fun armAlarm() {
        if (!AlarmPlatform(this).canSchedule()) {
            openAppSetting(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
            return
        }
        val now = Instant.now()
        val upcoming = nextPlannedWake(weeklyPlans.read(), now, zone)
        try {
            WakeAlarm(this).arm(upcoming.plan.targetMinutes, upcoming.latest, now)
        } catch (error: IllegalStateException) {
            toast(error.message ?: getString(R.string.schedule_failed))
        } catch (_: SecurityException) {
            toast(getString(R.string.schedule_denied))
        }
        render()
    }

    private fun cancelOrStop() {
        if (!WakeAlarm(this).cancelOrStop()) toast(getString(R.string.save_failed))
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
