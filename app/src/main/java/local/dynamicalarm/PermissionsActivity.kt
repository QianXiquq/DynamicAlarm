package local.dynamicalarm

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.TextView
import local.dynamicalarm.databinding.PermissionMenuRowBinding

class PermissionsActivity : Activity() {
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val refreshStatuses = mutableListOf<() -> Unit>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val menu = showSettingsMenu(R.string.permissions_and_mihome)
        val content = menu.menuContent

        content.addHeading(R.string.permission_group_sleep)
        content.addPermission(
            R.string.permission_sleep_access, R.string.permission_sleep_description,
            isEnabled = { canReadSleepNotices(this) },
            action = ::openMiHomeAccessSettings,
        )
        content.addView(TextView(this).apply {
            setText(R.string.mihome_rule_hint)
            textSize = 14f
            setTextColor(getColor(R.color.muted))
            setPadding(dp(4), dp(4), dp(4), dp(16))
        })
        content.addHeading(R.string.permission_group_alarm)
        content.addPermission(
            R.string.permission_exact_alarm, R.string.permission_alarm_description,
            isEnabled = { AlarmPlatform(this).canSchedule() },
        ) { openAppSetting(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM) }
        content.addPermission(
            R.string.permission_ring_notifications, R.string.permission_notifications_description,
            isEnabled = { notifications.areNotificationsEnabled() },
            action = ::openNotificationSettings,
        )
        if (Build.VERSION.SDK_INT >= 34) {
            content.addPermission(
                R.string.permission_full_screen, R.string.permission_full_screen_description,
                isEnabled = { canUseFullScreen(this) },
            ) { openAppSetting(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT) }
        }
        content.addPermission(R.string.permission_hyperos_title, R.string.hyperos_lock_screen_hint) {
            openAppSetting(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatuses.forEach { it() }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode == RING_NOTIFICATIONS_REQUEST) refreshStatuses.forEach { it() }
    }

    private fun LinearLayout.addHeading(title: Int) {
        addView(TextView(context).apply {
            setText(title)
            textSize = 15f
            setTextColor(getColor(R.color.green))
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            isAccessibilityHeading = true
            setPadding(dp(4), dp(6), dp(4), dp(8))
        })
    }

    private fun LinearLayout.addPermission(
        title: Int,
        description: Int,
        isEnabled: (() -> Boolean)? = null,
        action: () -> Unit,
    ) {
        val view = layoutInflater.inflate(R.layout.permission_menu_row, this, false)
        val row = PermissionMenuRowBinding.bind(view)
        val titleText = getString(title)
        val descriptionText = getString(description)
        row.permissionTitle.text = titleText
        row.permissionDescription.text = descriptionText
        row.root.setRowAction(action)
        addView(view)

        val renderStatus = {
            val enabled = isEnabled?.invoke()
            row.permissionStatus.setText(when (enabled) {
                true -> R.string.permission_enabled
                false -> R.string.permission_pending
                null -> R.string.permission_go_to_settings
            })
            row.permissionStatus.setTextColor(getColor(if (enabled == false) R.color.status_attention_text else R.color.green))
            row.permissionStatus.backgroundTintList = ColorStateList.valueOf(
                getColor(if (enabled == false) R.color.status_attention else R.color.status_on),
            )
            val label = getString(R.string.setting_description, titleText, descriptionText)
            row.root.describe(label, row.permissionStatus.text)
        }
        refreshStatuses.add(renderStatus)
    }

    private fun openMiHomeAccessSettings() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, miHomeListenerComponent(this).flattenToString())
        openSetting(intent, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    private fun openNotificationSettings() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), RING_NOTIFICATIONS_REQUEST)
            return
        }
        openSetting(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    }

    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()

    private companion object {
        const val RING_NOTIFICATIONS_REQUEST = 1
    }
}
