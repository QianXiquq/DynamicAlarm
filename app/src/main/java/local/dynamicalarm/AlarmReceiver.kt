package local.dynamicalarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.Instant

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val alarm = WakeAlarm(context)
        when (intent.action) {
            ACTION_DELIVER -> intent.alarmTicket()?.let { alarm.deliver(it, Instant.now()) }
            ACTION_STOP -> intent.wakeAttempt()?.let(alarm::stop)
        }
    }
}
