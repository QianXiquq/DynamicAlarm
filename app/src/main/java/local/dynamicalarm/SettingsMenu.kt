package local.dynamicalarm

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.Toast
import local.dynamicalarm.databinding.ActivitySecondaryMenuBinding

internal fun Activity.showSettingsMenu(title: Int): ActivitySecondaryMenuBinding {
    setContentView(R.layout.activity_secondary_menu)
    return ActivitySecondaryMenuBinding.bind(findViewById(R.id.secondary_menu_root)).apply {
        root.addSystemBarPadding()
        menuTitle.setText(title)
        menuBackButton.setOnClickListener { finish() }
    }
}

internal fun Activity.openAppSetting(action: String) =
    openSetting(Intent(action, Uri.fromParts("package", packageName, null)))

internal fun Activity.openSetting(intent: Intent, fallback: Intent? = null) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        if (fallback != null) openSetting(fallback)
        else Toast.makeText(this, R.string.manage_system_permissions, Toast.LENGTH_LONG).show()
    }
}

internal fun View.setRowAction(action: () -> Unit) {
    setOnClickListener { action() }
    isFocusable = true
    accessibilityDelegate = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = Button::class.java.name
        }
    }
}

internal fun View.describe(label: CharSequence, value: CharSequence) {
    contentDescription = context.getString(R.string.setting_description, label, value)
}
