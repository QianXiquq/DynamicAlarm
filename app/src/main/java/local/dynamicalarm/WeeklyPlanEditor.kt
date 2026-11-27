package local.dynamicalarm

import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.TextView
import android.widget.Toast
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

internal fun DayOfWeek.label(): String = getDisplayName(TextStyle.SHORT, Locale.SIMPLIFIED_CHINESE)

internal class WeeklyPlanEditor(
    private val activity: Activity,
    private val store: WeeklyPlanStore,
    private val onChanged: () -> Unit,
) {
    fun editTarget(day: DayOfWeek) {
        val initial = store.read(day).targetMinutes
        val hours = durationPicker(24, initial / 60, R.string.duration_hours)
        val minutes = durationPicker(59, initial % 60, R.string.duration_minutes)
        val pickers = LinearLayout(activity).apply {
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(12), dp(24), 0)
            addView(durationColumn(hours, R.string.duration_hours), equalColumn())
            addView(durationColumn(minutes, R.string.duration_minutes), equalColumn())
        }
        val dialog = AlertDialog.Builder(activity).setTitle(dayTitle(day, R.string.target_sleep_label)).setView(pickers)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.done, null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            hours.clearFocus()
            minutes.clearFocus()
            val selected = hours.value * 60 + minutes.value
            if (selected !in 1..1_440) {
                toast(R.string.pick_duration_error)
                return@setOnClickListener
            }
            if (save(day, store.read(day).copy(targetMinutes = selected))) dialog.dismiss()
        }
    }

    fun editLatest(day: DayOfWeek) {
        val initial = store.read(day).latestTime
        TimePickerDialog(activity, { _, hour, minute ->
            save(day, store.read(day).copy(latestTime = LocalTime.of(hour, minute)))
        }, initial.hour, initial.minute, true).apply {
            setTitle(dayTitle(day, R.string.latest_wake_label))
        }.show()
    }

    private fun save(day: DayOfWeek, plan: DayPlan): Boolean {
        if (!store.save(day, plan)) {
            toast(R.string.save_failed)
            return false
        }
        onChanged()
        return true
    }

    private fun durationPicker(max: Int, value: Int, label: Int) = NumberPicker(activity).apply {
        minValue = 0
        maxValue = max
        this.value = value
        contentDescription = activity.getString(label)
        setFormatter { String.format(Locale.ROOT, "%02d", it) }
    }

    private fun durationColumn(picker: NumberPicker, label: Int) = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        addView(text(activity.getString(label), 15f, R.color.muted).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        addView(picker)
    }

    private fun text(value: CharSequence, size: Float, color: Int) = TextView(activity).apply {
        text = value
        textSize = size
        setTextColor(activity.getColor(color))
    }

    private fun equalColumn() = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

    private fun dayTitle(day: DayOfWeek, title: Int) = activity.getString(R.string.weekly_day_title, day.label(), activity.getString(title))

    private fun toast(message: Int) = Toast.makeText(activity, message, Toast.LENGTH_LONG).show()

    private fun dp(value: Int) = (activity.resources.displayMetrics.density * value).toInt()
}
