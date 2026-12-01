package local.dynamicalarm

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.drawable.AnimatedVectorDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.animation.AnimationUtils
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
    private val pageInterpolator by lazy {
        AnimationUtils.loadInterpolator(this, android.R.interpolator.fast_out_slow_in)
    }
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
    private var confirmOnResume = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        binding = ActivityMainBinding.bind(findViewById(R.id.main_root))
        binding.root.addSystemBarPadding()
        binding.targetRow.setRowAction { planEditor.editTarget(displayedPlan.date.dayOfWeek) }
        binding.latestRow.setRowAction { planEditor.editLatest(displayedPlan.date.dayOfWeek) }
        binding.weeklyPlanAction.setRowAction { startActivity(Intent(this, WeeklyPlanActivity::class.java)) }
        binding.oneTimeAction.setOnClickListener { openOneTimeWake() }
        binding.permissionsRow.setRowAction { startActivity(Intent(this, PermissionsActivity::class.java)) }
        binding.wakeDetailsRow.setRowAction { startActivity(Intent(this, WakeDetailsActivity::class.java)) }
        binding.primaryAction.setOnClickListener {
            if (store.read()?.isStartingOrRinging == true) cancelOrStop() else armAlarm()
        }
        binding.cancelAction.setOnClickListener { cancelOrStop() }
        binding.alarmTab.setRowAction { showMore(false) }
        binding.moreTab.setRowAction { showMore(true) }
        showMore(savedInstanceState?.getBoolean(MORE_TAB) == true, animate = false)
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
        if (confirmOnResume) {
            confirmOnResume = false
            animateAlarmConfirmation()
        }
    }

    override fun onStop() {
        store.preferences.unregisterOnSharedPreferenceChangeListener(recordChanged)
        settlePageMotion()
        clearAlarmConfirmation()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(MORE_TAB, binding.moreTab.isSelected)
    }

    @Suppress("DEPRECATION")
    private fun openOneTimeWake() {
        startActivityForResult(Intent(this, OneTimeWakeActivity::class.java), ONE_TIME_WAKE)
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == ONE_TIME_WAKE && resultCode == RESULT_OK) confirmOnResume = true
    }

    private fun showMore(selected: Boolean, animate: Boolean = true) {
        if (animate && binding.moreTab.isSelected == selected) return
        val animateChange = animate && binding.root.isLaidOut && ValueAnimator.areAnimatorsEnabled()
        settlePageMotion()
        binding.alarmPage.visibility = if (selected) View.GONE else View.VISIBLE
        binding.morePage.visibility = if (selected) View.VISIBLE else View.GONE
        binding.alarmTab.isSelected = !selected
        binding.moreTab.isSelected = selected
        if (selected) clearAlarmConfirmation()

        if (!animateChange) {
            binding.alarmTab.jumpDrawablesToCurrentState()
            binding.moreTab.jumpDrawablesToCurrentState()
            return
        }

        val page = if (selected) binding.morePage else binding.alarmPage
        val forward = if (selected) 1 else -1
        val layoutDirection = if (binding.root.layoutDirection == View.LAYOUT_DIRECTION_RTL) -1 else 1
        page.translationX = 12f * resources.displayMetrics.density * forward * layoutDirection
        page.alpha = 0.70f
        page.animate()
            .translationX(0f)
            .alpha(1f)
            .setDuration(200)
            .setInterpolator(pageInterpolator)
            .start()
    }

    private fun settlePageMotion() {
        for (page in listOf(binding.alarmPage, binding.morePage)) {
            page.animate().cancel()
            page.translationX = 0f
            page.alpha = 1f
        }
    }

    private fun render() {
        val current = store.read()
        val now = Instant.now()
        val upcoming = nextPlannedWake(weeklyPlans.read(), now, zone)
        displayedPlan = upcoming
        val canSchedule = AlarmPlatform(this).canSchedule()
        val hasMiHomeAccess = canReadSleepNotices(this)
        val armed = current?.takeIf { it.isArmed }
        val earlier = armed?.takeIf { canSchedule && hasMiHomeAccess && it.latest > now }?.earlyTicket()?.at
        val lastRing = current?.firedAt
        val time = earlier ?: armed?.latest ?: lastRing ?: upcoming.latest
        val localTime = time.atZone(zone)

        binding.alarmBadge.setText(when (current?.phase) {
            Phase.ARMED, Phase.WAITING_FOR_LATEST -> when {
                !canSchedule -> R.string.alarm_unavailable
                current.latest <= now -> R.string.alarm_expired
                current.phase == Phase.WAITING_FOR_LATEST -> R.string.alarm_waiting_for_latest
                else -> R.string.alarm_active
            }
            Phase.STARTING -> R.string.alarm_starting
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
            Phase.STARTING, Phase.RINGING -> R.string.stop_ringing
            Phase.ARMED, Phase.WAITING_FOR_LATEST ->
                if (current.isOneTime && current.latest > now) R.string.use_weekly_plan else R.string.update_alarm
            else -> R.string.arm_alarm
        })
        binding.cancelAction.visibility = if (armed != null) View.VISIBLE else View.GONE
        binding.alarmSecondaryActions.visibility = if (current?.isStartingOrRinging == true) View.GONE else View.VISIBLE
        if (armed == null) clearAlarmConfirmation()
        val oneTime = armed?.takeIf { it.isOneTime && it.latest > now }
        binding.oneTimeSummary.visibility = if (oneTime != null) View.VISIBLE else View.GONE
        if (oneTime != null) {
            val oneTimeLatest = oneTime.latest.atZone(zone)
            val deadline = getString(R.string.date_and_time, dateFormat.format(oneTimeLatest), clockFormat.format(oneTimeLatest))
            val duration = getString(R.string.duration_value, oneTime.targetMinutes / 60, oneTime.targetMinutes % 60)
            binding.oneTimeSummary.text = getString(R.string.one_time_active, deadline, duration)
        }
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
            animateAlarmConfirmation()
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

    private fun animateAlarmConfirmation() {
        if (!binding.alarmTab.isSelected || !ValueAnimator.areAnimatorsEnabled()) return
        clearAlarmConfirmation()
        val check = binding.alarmConfirmation
        check.setImageResource(R.drawable.alarm_confirmation_motion)
        check.visibility = View.VISIBLE
        check.scaleX = 0.82f
        check.scaleY = 0.82f
        val motion = check.drawable as AnimatedVectorDrawable
        motion.reset()
        motion.start()
        check.animate().setStartDelay(0).scaleX(1f).scaleY(1f).setDuration(220).withEndAction {
            check.animate().alpha(0f).setStartDelay(650).setDuration(180).withEndAction {
                check.visibility = View.INVISIBLE
            }.start()
        }.start()
    }

    private fun clearAlarmConfirmation() {
        val check = binding.alarmConfirmation
        check.animate().cancel()
        (check.drawable as? AnimatedVectorDrawable)?.stop()
        check.visibility = View.INVISIBLE
        check.alpha = 1f
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private companion object {
        const val MORE_TAB = "more_tab"
        const val ONE_TIME_WAKE = 2
    }
}
