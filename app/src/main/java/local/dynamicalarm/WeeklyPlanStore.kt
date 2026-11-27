package local.dynamicalarm

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId

internal class WeeklyPlanStore(context: Context) {
    private val preferences = context.getSharedPreferences("weekly_plan", Context.MODE_PRIVATE)

    init {
        if (!preferences.getBoolean(INITIALIZED, false)) {
            val seed = initialWeek(WakeStore(context).read(), ZoneId.systemDefault())
            val editor = preferences.edit()
            seed.forEach { (day, plan) -> editor.putPlan(day, plan) }
            if (!editor.putBoolean(INITIALIZED, true).commit()) {
                Log.e(ALARM_TAG, "Could not save the initial weekly plan")
            }
        }
    }

    fun read(): Map<DayOfWeek, DayPlan> = DayOfWeek.values().associateWith(::read)

    fun read(day: DayOfWeek): DayPlan = DayPlan(
        preferences.getInt(targetKey(day), DEFAULT_DAY_PLAN.targetMinutes),
        LocalTime.ofSecondOfDay(preferences.getInt(timeKey(day), DEFAULT_DAY_PLAN.latestTime.toSecondOfDay()).toLong()),
    )

    fun save(day: DayOfWeek, plan: DayPlan): Boolean {
        val previous = read(day)
        if (preferences.edit().putPlan(day, plan).commit()) return true
        preferences.edit().putPlan(day, previous).apply()
        Log.e(ALARM_TAG, "Could not save weekly plan for $day")
        return false
    }

    private fun SharedPreferences.Editor.putPlan(day: DayOfWeek, plan: DayPlan): SharedPreferences.Editor =
        putInt(targetKey(day), plan.targetMinutes).putInt(timeKey(day), plan.latestTime.toSecondOfDay())

    private fun targetKey(day: DayOfWeek) = "${day.name}.target"

    private fun timeKey(day: DayOfWeek) = "${day.name}.latest"

    private companion object {
        const val INITIALIZED = "initialized"
    }
}
