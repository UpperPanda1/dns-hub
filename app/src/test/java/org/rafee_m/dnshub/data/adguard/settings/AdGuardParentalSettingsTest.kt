package org.rafee_m.dnshub.data.adguard.settings

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.api.AdGuardDnsServerSettingsDto
import org.rafee_m.dnshub.domain.adguard.AdGuardPause
import org.rafee_m.dnshub.domain.adguard.AdGuardScheduleDay
import org.rafee_m.dnshub.domain.adguard.AdGuardTimeOfDay
import org.rafee_m.dnshub.domain.adguard.AdGuardWeekday

/**
 * Parental control's switches and pause schedule as the app reads and writes them (plan 2026-12-19-adguard-parental,
 * Task 3; AdGuard plan §0.13 K1–K2). [live] is AdGuard's answer on a throwaway server on 2026-12-19 (no personal data):
 * the read adds the deprecated `from_time`/`to_time`/`enabled` to each day.
 */
class AdGuardParentalSettingsTest {

    private val registry = AdGuardSettingRegistry

    private fun snapshotOf(parental: String) = Gson()
        .fromJson("""{"parental_control_settings":$parental}""", AdGuardDnsServerSettingsDto::class.java)
        .toSnapshot()

    private fun scheduleOf(days: String) = snapshotOf("""{"screen_time_schedule":{"daily_schedule":$days}}""").parental?.schedule

    private fun t(h: Int, m: Int) = AdGuardTimeOfDay(h, m)

    private val live = """[
        {"day_of_week":"MONDAY","from_time":{"hours":0,"minutes":0},"to_time":{"hours":23,"minutes":59},"enabled":true,
         "periods":[{"start":{"hours":0,"minutes":0},"end":{"hours":23,"minutes":59}}]},
        {"day_of_week":"TUESDAY","from_time":{"hours":8,"minutes":0},"to_time":{"hours":9,"minutes":0},"enabled":true,
         "periods":[{"start":{"hours":8,"minutes":0},"end":{"hours":9,"minutes":0}},
                    {"start":{"hours":18,"minutes":0},"end":{"hours":20,"minutes":30}}]}]"""

    // --- the switches ---

    @Test
    fun `each Parental row writes only its own field inside parental_control_settings`() {
        val fields = mapOf(
            registry.parentalEnabled to "enabled",
            registry.blockAdultWebsites to "block_adult_websites_enabled",
            registry.safeSearch to "engines_safe_search_enabled",
            registry.youtubeRestricted to "youtube_safe_search_enabled",
        )
        fields.forEach { (row, field) ->
            assertEquals("""{"parental_control_settings":{"$field":false}}""", row.body(false).toString())
        }
        assertEquals(fields.keys.toList(), registry.parental)
    }

    @Test
    fun `the Parental rows read AdGuard's values, a new server's defaults included`() {
        val snapshot = snapshotOf(
            """{"enabled":false,"block_adult_websites_enabled":true,"engines_safe_search_enabled":true,"youtube_safe_search_enabled":true}""",
        )

        assertEquals(listOf(false, true, true, true), registry.parental.map { it.read(snapshot) })
    }

    // --- the schedule read ---

    @Test
    fun `the live schedule reads as its days and pauses`() {
        assertEquals(
            listOf(
                AdGuardScheduleDay(AdGuardWeekday.MONDAY, listOf(AdGuardPause.ALL_DAY)),
                AdGuardScheduleDay(
                    AdGuardWeekday.TUESDAY,
                    listOf(AdGuardPause(t(8, 0), t(9, 0)), AdGuardPause(t(18, 0), t(20, 30))),
                ),
            ),
            scheduleOf(live),
        )
    }

    @Test
    fun `a new server's empty schedule is empty, not unknown`() {
        assertEquals(emptyList<AdGuardScheduleDay>(), scheduleOf("[]"))
    }

    @Test
    fun `a day with no periods is left out`() {
        assertEquals(emptyList<AdGuardScheduleDay>(), scheduleOf("""[{"day_of_week":"MONDAY","periods":[]}]"""))
    }

    @Test
    fun `a stored pause with equal start and end is kept as it is`() {
        val schedule = scheduleOf("""[{"day_of_week":"MONDAY","periods":[{"start":{"hours":5,"minutes":0},"end":{"hours":5,"minutes":0}}]}]""")

        assertEquals(listOf(AdGuardScheduleDay(AdGuardWeekday.MONDAY, listOf(AdGuardPause(t(5, 0), t(5, 0))))), schedule)
    }

    @Test
    fun `pauses read in another order come out sorted by start, days Monday first`() {
        // Review finding 1: what is sent is sorted, so the re-read must be too, or "applied" would compare orders.
        val schedule = scheduleOf(
            """[{"day_of_week":"SUNDAY","periods":[{"start":{"hours":9,"minutes":0},"end":{"hours":10,"minutes":0}}]},
                {"day_of_week":"MONDAY","periods":[{"start":{"hours":18,"minutes":0},"end":{"hours":19,"minutes":0}},
                                                   {"start":{"hours":8,"minutes":0},"end":{"hours":9,"minutes":0}}]}]""",
        )

        assertEquals(
            listOf(
                AdGuardScheduleDay(AdGuardWeekday.MONDAY, listOf(AdGuardPause(t(8, 0), t(9, 0)), AdGuardPause(t(18, 0), t(19, 0)))),
                AdGuardScheduleDay(AdGuardWeekday.SUNDAY, listOf(AdGuardPause(t(9, 0), t(10, 0)))),
            ),
            schedule,
        )
    }

    @Test
    fun `a schedule the app can't send back whole is unknown`() {
        val pause = """{"start":{"hours":9,"minutes":0},"end":{"hours":10,"minutes":0}}"""
        val unknown = mapOf(
            "a day an old client switched off" to """[{"day_of_week":"MONDAY","enabled":false,"periods":[]}]""",
            "a day sent twice" to """[{"day_of_week":"MONDAY","periods":[$pause]},{"day_of_week":"MONDAY","periods":[$pause]}]""",
            "an unknown day" to """[{"day_of_week":"FUNDAY","periods":[$pause]}]""",
            "a day without its name" to """[{"periods":[$pause]}]""",
            "a day without periods" to """[{"day_of_week":"MONDAY"}]""",
            "a null day" to """[null]""",
            "a null period" to """[{"day_of_week":"MONDAY","periods":[null]}]""",
            "a period without its end" to """[{"day_of_week":"MONDAY","periods":[{"start":{"hours":9,"minutes":0}}]}]""",
            "a time without minutes" to """[{"day_of_week":"MONDAY","periods":[{"start":{"hours":9},"end":{"hours":10,"minutes":0}}]}]""",
            "an hour out of range" to """[{"day_of_week":"MONDAY","periods":[{"start":{"hours":9,"minutes":0},"end":{"hours":24,"minutes":0}}]}]""",
        )
        unknown.forEach { (case, days) -> assertNull(case, scheduleOf(days)) }
        assertNull("no daily_schedule", snapshotOf("""{"screen_time_schedule":{}}""").parental?.schedule)
        assertNull("no screen_time_schedule", snapshotOf("""{"enabled":true}""").parental?.schedule)
    }

    // --- the schedule write ---

    @Test
    fun `the schedule is written as the complete list of days, three levels deep, periods only`() {
        val schedule = listOf(AdGuardScheduleDay(AdGuardWeekday.MONDAY, listOf(AdGuardPause(t(9, 0), t(12, 0)))))

        assertEquals(
            """{"parental_control_settings":{"screen_time_schedule":{"daily_schedule":[""" +
                """{"day_of_week":"MONDAY","periods":[{"start":{"hours":9,"minutes":0},"end":{"hours":12,"minutes":0}}]}]}}}""",
            registry.pauseSchedule.body(schedule).toString(),
        )
    }

    @Test
    fun `an empty schedule is sent as an empty list`() {
        assertEquals(
            """{"parental_control_settings":{"screen_time_schedule":{"daily_schedule":[]}}}""",
            registry.pauseSchedule.body(emptyList()).toString(),
        )
    }

    @Test
    fun `what the schedule writes reads back the same`() {
        val written = scheduleOf(live).let { requireNotNull(it) }
        val body = registry.pauseSchedule.body(written)

        val echoed = Gson().fromJson(body, AdGuardDnsServerSettingsDto::class.java).toSnapshot()

        assertEquals(written, registry.pauseSchedule.read(echoed))
    }
}
