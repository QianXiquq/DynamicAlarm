package local.dynamicalarm

import android.content.SharedPreferences
import local.dynamicalarm.sleeprule.SleepWakeRule.State.ASLEEP
import local.dynamicalarm.sleeprule.SleepWakeRule.State.AWAKE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

class WakeDetailsTest {
    @Test
    fun savesEarlyWakeWithActualSoundTimeAndChronologicalNoticeTimes() {
        val firstSleep = SleepNotice(ASLEEP, at("00:30"))
        val woke = SleepNotice(AWAKE, at("01:00"))
        val secondSleep = SleepNotice(ASLEEP, at("01:10"))
        val session = armed().withNotice(secondSleep, at("01:11"))
            .withNotice(firstSleep, at("01:11"))
            .withNotice(woke, at("01:11"))
        val ticket = checkNotNull(session.earlyTicket())
        val fired = checkNotNull(session.acceptDelivery(ticket, at("07:40"), true))
        val rangAt = at("07:40:02")
        val preferences = memoryPreferences()
        val store = WakeStore(preferences)
        assertTrue(store.save(fired))
        assertNull(store.readLatestWake())
        val details = checkNotNull(store.read()?.detailsAfterSoundStarts(rangAt))
        assertTrue(store.saveLatestWake(details))

        assertEquals(
            WakeDetails(rangAt, AlarmKind.EARLY, 420, at("08:00"), listOf(firstSleep, woke, secondSleep)),
            WakeStore(preferences).readLatestWake(),
        )
    }

    @Test
    fun savesActualFallbackCauseEvenWithAnEarlierSleepEstimate() {
        val sleep = SleepNotice(ASLEEP, at("00:30"))
        val session = armed().withNotice(sleep, at("00:31"))
        assertEquals(at("07:30"), session.earlyTicket()?.at)
        val fired = checkNotNull(session.acceptDelivery(session.latestTicket(), at("08:00"), false))
        val details = fired.detailsAfterSoundStarts(at("08:00:01"))
        assertEquals(AlarmKind.LATEST, details?.kind)
        assertEquals(listOf(sleep), details?.events)
    }

    @Test
    fun retainsLatestWakeWithNoNoticesWhenAnotherAlarmIsArmedOrCancelled() {
        val preferences = memoryPreferences()
        val store = WakeStore(preferences)
        val session = armed()
        assertNull(store.readLatestWake())
        val fired = checkNotNull(session.acceptDelivery(session.latestTicket(), at("08:00"), true))
        val details = checkNotNull(fired.detailsAfterSoundStarts(at("08:00:01")))
        assertEquals(emptyList<SleepNotice>(), details.events)
        assertTrue(store.saveLatestWake(details))

        val next = WakeSession("next", at("21:00"), at("08:00").plusSeconds(86_400), 480)
        assertTrue(store.save(next))
        assertEquals(next, WakeStore(preferences).read())
        assertEquals(details, WakeStore(preferences).readLatestWake())
        assertTrue(store.save(next.copy(phase = Phase.CANCELLED)))
        assertEquals(details, WakeStore(preferences).readLatestWake())
    }

    @Test
    fun onlyKeepsTheLatestSuccessfulWake() {
        val store = WakeStore(memoryPreferences())
        val first = WakeDetails(at("08:00"), AlarmKind.LATEST, 420, at("08:00"), emptyList())
        val second = WakeDetails(at("09:00"), AlarmKind.EARLY, 480, at("09:30"), emptyList())
        assertTrue(store.saveLatestWake(first))
        assertTrue(store.saveLatestWake(second))
        assertEquals(second, store.readLatestWake())

        val session = armed()
        val fired = checkNotNull(session.acceptDelivery(session.latestTicket(), at("08:00"), false))
        assertNull(session.detailsAfterSoundStarts(at("08:00:01")))
        assertNull(fired.copy(phase = Phase.FAILED).detailsAfterSoundStarts(at("08:00:01")))
        assertEquals(second, store.readLatestWake())
    }

    @Test
    fun preUpgradeSessionLoadsWithoutAnInventedWakeReason() {
        val preferences = memoryPreferences()
        val armedAt = at("00:00").toEpochMilli()
        val latest = at("08:00").toEpochMilli()
        val legacy = """
            {"id":"session","armedAt":$armedAt,"latest":$latest,"targetMinutes":420,
             "phase":"ARMED","events":[]}
        """.trimIndent()
        assertTrue(preferences.edit().putString(WakeStore.KEY, legacy).commit())
        val store = WakeStore(preferences)
        assertEquals(armed(), store.read())
        assertNull(store.readLatestWake())
    }

    private fun armed() = WakeSession("session", at("00:00"), at("08:00"), 420)

    private fun at(time: String): Instant =
        LocalDate.of(2026, 11, 27).atTime(LocalTime.parse(time)).toInstant(ZoneOffset.ofHours(8))

    private fun memoryPreferences(): SharedPreferences {
        val values = mutableMapOf<String, String?>()
        val type = SharedPreferences::class.java
        return Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
            when (method.name) {
                "getString" -> values.getOrDefault(args[0] as String, args[1] as String?)
                "edit" -> memoryEditor(values)
                else -> error("Unexpected preferences method: ${method.name}")
            }
        } as SharedPreferences
    }

    private fun memoryEditor(values: MutableMap<String, String?>): SharedPreferences.Editor {
        val pending = mutableMapOf<String, String?>()
        val type = SharedPreferences.Editor::class.java
        return Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { editor, method, args ->
            when (method.name) {
                "putString" -> {
                    pending[args[0] as String] = args[1] as String?
                    editor
                }
                "commit" -> {
                    values.putAll(pending)
                    true
                }
                else -> error("Unexpected editor method: ${method.name}")
            }
        } as SharedPreferences.Editor
    }
}
