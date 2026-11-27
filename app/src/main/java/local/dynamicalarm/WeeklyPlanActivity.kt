package local.dynamicalarm

import android.app.Activity
import android.os.Bundle
import android.view.View
import local.dynamicalarm.databinding.WeeklyDayCardBinding
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class WeeklyPlanActivity : Activity() {
    private val plans by lazy { WeeklyPlanStore(this) }
    private val editor by lazy { WeeklyPlanEditor(this, plans, ::render) }
    private val clockFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
    private lateinit var cards: Map<DayOfWeek, WeeklyDayCardBinding>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val menu = showSettingsMenu(R.string.weekly_plan_title)
        menu.menuHint.setText(R.string.weekly_plan_hint)
        menu.menuHint.visibility = View.VISIBLE

        cards = DayOfWeek.values().associateWith { day ->
            val view = layoutInflater.inflate(R.layout.weekly_day_card, menu.menuContent, false)
            menu.menuContent.addView(view)
            WeeklyDayCardBinding.bind(view).apply {
                dayTitle.text = day.label()
                targetField.setRowAction { editor.editTarget(day) }
                latestField.setRowAction { editor.editLatest(day) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val week = plans.read()
        val nextDay = nextPlannedWake(week, Instant.now(), ZoneId.systemDefault()).date.dayOfWeek
        cards.forEach { (day, card) ->
            val plan = week.getValue(day)
            val target = getString(R.string.duration_value, plan.targetMinutes / 60, plan.targetMinutes % 60)
            val latest = clockFormat.format(plan.latestTime)
            card.dayTarget.text = target
            card.dayLatest.text = latest
            card.targetField.describe(fieldLabel(day, R.string.target_sleep_label), target)
            card.latestField.describe(fieldLabel(day, R.string.latest_wake_label), latest)

            val isNextDay = day == nextDay
            card.root.setBackgroundResource(if (isNextDay) R.drawable.selected_day_card else R.drawable.settings_card)
            card.nextDayBadge.visibility = if (isNextDay) View.VISIBLE else View.GONE
        }
    }

    private fun fieldLabel(day: DayOfWeek, label: Int) =
        getString(R.string.weekly_day_title, day.label(), getString(label))
}
