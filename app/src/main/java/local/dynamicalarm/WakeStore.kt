package local.dynamicalarm

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import local.dynamicalarm.sleeprule.SleepWakeRule
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.Instant

internal class WakeStore(val preferences: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("wake_alarm", Context.MODE_PRIVATE))

    fun read(): WakeSession? = readObject(KEY) { saved ->
        WakeSession(
            id = saved.getString("id"),
            armedAt = Instant.ofEpochMilli(saved.getLong("armedAt")),
            latest = Instant.ofEpochMilli(saved.getLong("latest")),
            targetMinutes = saved.getInt("targetMinutes"),
            phase = Phase.valueOf(saved.getString("phase")),
            firedAt = if (saved.has("firedAt")) Instant.ofEpochMilli(saved.getLong("firedAt")) else null,
            firedKind = if (saved.has("firedKind")) AlarmKind.valueOf(saved.getString("firedKind")) else null,
            isOneTime = saved.optBoolean("isOneTime", false),
            events = readEvents(saved),
        )
    }

    fun readLatestWake(): WakeDetails? = readObject(LATEST_WAKE_KEY) { saved ->
        WakeDetails(
            rangAt = Instant.ofEpochMilli(saved.getLong("rangAt")),
            kind = AlarmKind.valueOf(saved.getString("kind")),
            targetMinutes = saved.getInt("targetMinutes"),
            latest = Instant.ofEpochMilli(saved.getLong("latest")),
            events = readEvents(saved),
        )
    }

    private fun <T> readObject(key: String, decode: (JSONObject) -> T): T? {
        val saved = preferences.getString(key, null) ?: return null
        return try {
            decode(JSONObject(saved))
        } catch (error: JSONException) {
            Log.e(ALARM_TAG, "Saved alarm data is unreadable: $key", error)
            null
        } catch (error: IllegalArgumentException) {
            Log.e(ALARM_TAG, "Saved alarm data has invalid values: $key", error)
            null
        }
    }

    fun save(session: WakeSession): Boolean = writeObject(KEY, JSONObject().apply {
        put("id", session.id)
        put("armedAt", session.armedAt.toEpochMilli())
        put("latest", session.latest.toEpochMilli())
        put("targetMinutes", session.targetMinutes)
        put("phase", session.phase.name)
        session.firedAt?.let { put("firedAt", it.toEpochMilli()) }
        session.firedKind?.let { put("firedKind", it.name) }
        if (session.isOneTime) put("isOneTime", true)
        put("events", encodeEvents(session.events))
    })

    fun saveLatestWake(details: WakeDetails): Boolean = writeObject(LATEST_WAKE_KEY, JSONObject().apply {
        put("rangAt", details.rangAt.toEpochMilli())
        put("kind", details.kind.name)
        put("targetMinutes", details.targetMinutes)
        put("latest", details.latest.toEpochMilli())
        put("events", encodeEvents(details.events))
    })

    private fun writeObject(key: String, value: JSONObject): Boolean {
        val previous = preferences.getString(key, null)
        if (preferences.edit().putString(key, value.toString()).commit()) return true
        // SharedPreferences can update its in-memory value even when commit fails.
        preferences.edit().putString(key, previous).apply()
        Log.e(ALARM_TAG, "Could not persist alarm data: $key")
        return false
    }

    private fun encodeEvents(events: List<SleepNotice>): JSONArray = JSONArray().apply {
        events.forEach { notice ->
            put(JSONObject().put("state", notice.state.name).put("at", notice.publishedAt.toEpochMilli()))
        }
    }

    private fun readEvents(saved: JSONObject): List<SleepNotice> {
        val events = saved.getJSONArray("events")
        return List(events.length()) { index ->
            val event = events.getJSONObject(index)
            SleepNotice(SleepWakeRule.State.valueOf(event.getString("state")), Instant.ofEpochMilli(event.getLong("at")))
        }
    }

    companion object {
        const val KEY = "session"
        const val LATEST_WAKE_KEY = "latest_wake"
    }
}
