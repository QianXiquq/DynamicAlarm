package local.dynamicalarm

import android.app.Activity
import android.widget.Toast
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

internal fun DayOfWeek.label(): String = getDisplayName(TextStyle.SHORT, Locale.SIMPLIFIED_CHINESE)

internal class WeeklyPlanEditor(
    private val activity: Activity,
    private val store: WeeklyPlanStore,
    private val onChanged: () -> Unit,
) {
    private val pickers = WakePlanPickers(activity)

    fun editTarget(day: DayOfWeek) {
        pickers.pickDuration(day.label(), store.read(day).targetMinutes) {
            save(day, store.read(day).copy(targetMinutes = it))
        }
    }

    fun editLatest(day: DayOfWeek) {
        pickers.pickTime(day.label(), store.read(day).latestTime) {
            save(day, store.read(day).copy(latestTime = it))
        }
    }

    private fun save(day: DayOfWeek, plan: DayPlan): Boolean {
        if (!store.save(day, plan)) {
            Toast.makeText(activity, R.string.save_failed, Toast.LENGTH_LONG).show()
            return false
        }
        onChanged()
        return true
    }
}
