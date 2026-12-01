package local.dynamicalarm

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.NumberPicker
import android.widget.TimePicker
import local.dynamicalarm.databinding.WakeDurationPickerBinding
import local.dynamicalarm.databinding.WakePickerDialogBinding
import java.time.LocalTime
import java.util.Locale
import kotlin.math.roundToInt

internal class WakePlanPickers(private val activity: Activity) {
    fun pickDuration(day: CharSequence, initial: Int, onPicked: (Int) -> Boolean) {
        val (dialog, form) = createPicker(day, R.string.target_sleep_label)
        val view = dialog.layoutInflater.inflate(R.layout.wake_duration_picker, form.pickerBody, false)
        form.pickerBody.addView(view)
        val controls = WakeDurationPickerBinding.bind(view)
        configureWheel(controls.hours, 24, initial / 60)
        configureWheel(controls.minutes, 59, initial % 60)

        form.pickerConfirm.setOnClickListener {
            controls.hours.clearFocus()
            controls.minutes.clearFocus()
            val selected = controls.hours.value * 60 + controls.minutes.value
            if (selected !in 1..1_440) {
                form.pickerError.setText(R.string.pick_duration_error)
                form.pickerError.visibility = View.VISIBLE
                return@setOnClickListener
            }
            form.pickerError.visibility = View.GONE
            if (onPicked(selected)) dialog.dismiss()
        }
        showPicker(dialog)
    }

    fun pickTime(day: CharSequence, initial: LocalTime, onPicked: (LocalTime) -> Boolean) {
        val (dialog, form) = createPicker(day, R.string.latest_wake_label)
        val time = dialog.layoutInflater.inflate(R.layout.wake_time_picker, form.pickerBody, false) as TimePicker
        time.setIs24HourView(true)
        time.hour = initial.hour
        time.minute = initial.minute
        form.pickerBody.addView(time)

        form.pickerConfirm.setOnClickListener {
            if (!time.validateInput()) return@setOnClickListener
            time.clearFocus()
            if (onPicked(LocalTime.of(time.hour, time.minute))) dialog.dismiss()
        }
        showPicker(dialog)
    }

    @SuppressLint("InflateParams") // AlertDialog supplies its own container for the custom view.
    private fun createPicker(day: CharSequence, title: Int): Pair<AlertDialog, WakePickerDialogBinding> {
        val builder = AlertDialog.Builder(activity, R.style.WakePickerDialogTheme)
        val view = LayoutInflater.from(builder.context).inflate(R.layout.wake_picker_dialog, null)
        val form = WakePickerDialogBinding.bind(view)
        val dialog = builder.setView(view).create()
        form.pickerDay.text = day
        form.pickerTitle.setText(title)
        form.pickerCancel.setOnClickListener { dialog.dismiss() }
        return dialog to form
    }

    private fun showPicker(dialog: AlertDialog) {
        dialog.show()
        val metrics = activity.windowManager.currentWindowMetrics
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
        )
        val available = metrics.bounds.width() - insets.left - insets.right - dp(32)
        dialog.window?.setLayout(minOf(dp(400), available.coerceAtLeast(1)), ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun configureWheel(picker: NumberPicker, max: Int, initial: Int) {
        picker.minValue = 0
        picker.maxValue = max
        picker.value = initial
        picker.setFormatter { String.format(Locale.ROOT, "%02d", it) }
        picker.textColor = activity.getColor(R.color.ink)
        picker.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 25f, activity.resources.displayMetrics)
        picker.selectionDividerHeight = dp(1)
    }

    private fun dp(value: Int) = (activity.resources.displayMetrics.density * value).roundToInt()
}
