package local.dynamicalarm

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.util.Log
import local.dynamicalarm.databinding.ActivityRingingBinding
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class RingingActivity : Activity() {
    private val store by lazy { WakeStore(this) }
    private val sessionChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == WakeStore.KEY && ringingSession() == null) finish()
    }
    private lateinit var binding: ActivityRingingBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val current = ringingSession()
        if (current == null) {
            finish()
            return
        }
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        setContentView(R.layout.activity_ringing)
        binding = ActivityRingingBinding.bind(findViewById(R.id.ringing_root))
        binding.root.addSystemBarPadding()
        showTime(current)
        binding.stopRinging.setOnClickListener {
            val attempt = intent.wakeAttempt() ?: return@setOnClickListener
            Log.i(ALARM_TAG, "Stopped from ringing screen; locked=${getSystemService(KeyguardManager::class.java).isKeyguardLocked}")
            WakeAlarm(this).stop(attempt)
            finish()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val current = ringingSession()
        if (current == null) finish() else showTime(current)
    }

    override fun onStart() {
        super.onStart()
        store.preferences.registerOnSharedPreferenceChangeListener(sessionChanged)
        if (ringingSession() == null) finish()
    }

    override fun onStop() {
        store.preferences.unregisterOnSharedPreferenceChangeListener(sessionChanged)
        super.onStop()
    }

    private fun ringingSession(): WakeSession? {
        val attempt = intent.wakeAttempt() ?: return null
        return store.read()?.takeIf { it.phase == Phase.RINGING && it.attempt == attempt }
    }

    private fun showTime(session: WakeSession) {
        binding.ringingTime.text = session.firedAt?.atZone(ZoneId.systemDefault())?.format(CLOCK)
            ?: getString(R.string.ringing_time_unknown)
    }

    private companion object {
        val CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
    }
}
