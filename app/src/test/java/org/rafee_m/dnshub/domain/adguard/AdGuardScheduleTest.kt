package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.domain.adguard.AdGuardWeekday.MONDAY
import org.rafee_m.dnshub.domain.adguard.AdGuardWeekday.SATURDAY
import org.rafee_m.dnshub.domain.adguard.AdGuardWeekday.SUNDAY
import org.rafee_m.dnshub.domain.adguard.AdGuardWeekday.TUESDAY
import org.rafee_m.dnshub.domain.adguard.AdGuardWeekday.WEDNESDAY

/**
 * The pause schedule's rules (plan 2026-12-19-adguard-parental, Task 3; AdGuard plan §0.13 K1–K4). The website's own
 * behaviour and AdGuard's answers were read live on 2026-12-19 (docs/API.md §3.4): at most 5 pauses a day, inclusive
 * overlap, End ≤ Start goes into the next day, End 00:00 not allowed, All day replaces the day, and the list AdGuard
 * stores is replaced whole, so the result never holds a repeated or empty day.
 */
class AdGuardScheduleTest {

    private fun t(text: String): AdGuardTimeOfDay {
        val (h, m) = text.split(":").map(String::toInt)
        return AdGuardTimeOfDay(h, m)
    }

    private fun p(start: String, end: String) = AdGuardPause(t(start), t(end))
    private fun day(day: AdGuardWeekday, vararg pauses: AdGuardPause) = AdGuardScheduleDay(day, pauses.toList())

    // --- times and the week ---

    @Test
    fun `times outside a day are refused`() {
        assertNull(AdGuardTimeOfDay.of(24, 0))
        assertNull(AdGuardTimeOfDay.of(0, 60))
        assertNull(AdGuardTimeOfDay.of(-1, 0))
        assertEquals(t("23:59"), AdGuardTimeOfDay.of(23, 59))
        assertEquals("09:05", t("9:05").text)
    }

    @Test
    fun `the week wraps from Sunday to Monday`() {
        assertEquals(MONDAY, SUNDAY.next)
        assertEquals(TUESDAY, MONDAY.next)
    }

    @Test
    fun `all day is 00-00 to 23-59`() {
        assertTrue(p("00:00", "23:59").isAllDay)
        assertFalse(p("00:00", "23:58").isAllDay)
    }

    // --- checking a pause ---

    @Test
    fun `a pause inside a free day is one piece`() {
        val check = checkPause(emptyList(), MONDAY, t("09:00"), t("12:00"))

        assertEquals(AdGuardPauseCheck.Ok(listOf(MONDAY to p("09:00", "12:00"))), check)
    }

    @Test
    fun `end before start goes into the next day as two pieces, as the website saves it`() {
        val check = checkPause(emptyList(), MONDAY, t("22:00"), t("07:00"))

        assertEquals(
            AdGuardPauseCheck.Ok(listOf(MONDAY to p("22:00", "23:59"), TUESDAY to p("00:00", "07:00"))),
            check,
        )
        assertTrue((check as AdGuardPauseCheck.Ok).intoNextDay)
    }

    @Test
    fun `Sunday night continues into Monday`() {
        val check = checkPause(emptyList(), SUNDAY, t("21:30"), t("06:15"))

        assertEquals(
            AdGuardPauseCheck.Ok(listOf(SUNDAY to p("21:30", "23:59"), MONDAY to p("00:00", "06:15"))),
            check,
        )
    }

    @Test
    fun `equal start and end means the whole night into the next day, as on the website`() {
        val check = checkPause(emptyList(), MONDAY, t("12:00"), t("12:00"))

        assertEquals(
            AdGuardPauseCheck.Ok(listOf(MONDAY to p("12:00", "23:59"), TUESDAY to p("00:00", "12:00"))),
            check,
        )
    }

    @Test
    fun `end at midnight is refused`() {
        assertEquals(AdGuardPauseCheck.EndsAtMidnight, checkPause(emptyList(), MONDAY, t("20:00"), t("00:00")))
    }

    @Test
    fun `a pause that touches another is an overlap, and the other is named`() {
        val schedule = listOf(day(MONDAY, p("09:00", "12:00")))

        val check = checkPause(schedule, MONDAY, t("12:00"), t("13:00"))

        assertEquals(AdGuardPauseCheck.Overlaps(listOf(MONDAY to p("09:00", "12:00"))), check)
    }

    @Test
    fun `a pause next to another with a minute between is fine`() {
        val schedule = listOf(day(MONDAY, p("09:00", "12:00")))

        assertTrue(checkPause(schedule, MONDAY, t("12:01"), t("13:00")) is AdGuardPauseCheck.Ok)
    }

    @Test
    fun `the next-day piece is checked against the next day`() {
        val schedule = listOf(day(TUESDAY, p("06:00", "08:00")))

        val check = checkPause(schedule, MONDAY, t("22:00"), t("07:00"))

        assertEquals(AdGuardPauseCheck.Overlaps(listOf(TUESDAY to p("06:00", "08:00"))), check)
    }

    @Test
    fun `another day's pauses don't matter for a pause within one day`() {
        val schedule = listOf(day(TUESDAY, p("09:00", "12:00")), day(SUNDAY, p("09:00", "12:00")))

        assertTrue(checkPause(schedule, MONDAY, t("09:00"), t("12:00")) is AdGuardPauseCheck.Ok)
    }

    @Test
    fun `a sixth pause on a day is refused`() {
        val five = day(
            MONDAY,
            p("00:00", "00:10"), p("01:00", "01:10"), p("02:00", "02:10"), p("03:00", "03:10"), p("04:00", "04:10"),
        )

        assertEquals(AdGuardPauseCheck.DayFull(MONDAY), checkPause(listOf(five), MONDAY, t("10:00"), t("11:00")))
    }

    @Test
    fun `the next-day piece counts against the next day's limit`() {
        val five = day(
            TUESDAY,
            p("10:00", "10:10"), p("11:00", "11:10"), p("12:00", "12:10"), p("13:00", "13:10"), p("14:00", "14:10"),
        )

        assertEquals(AdGuardPauseCheck.DayFull(TUESDAY), checkPause(listOf(five), MONDAY, t("22:00"), t("07:00")))
    }

    @Test
    fun `editing a pause doesn't overlap with itself or count twice`() {
        val five = day(
            MONDAY,
            p("00:00", "00:10"), p("01:00", "01:10"), p("02:00", "02:10"), p("03:00", "03:10"), p("09:00", "12:00"),
        )

        val check = checkPause(listOf(five), MONDAY, t("09:30"), t("12:30"), replacing = p("09:00", "12:00"))

        assertEquals(AdGuardPauseCheck.Ok(listOf(MONDAY to p("09:30", "12:30"))), check)
    }

    @Test
    fun `all day ignores the day's pauses, which it replaces`() {
        val schedule = listOf(day(MONDAY, p("09:00", "12:00"), p("18:00", "20:00")))

        val check = checkPause(schedule, MONDAY, t("00:00"), t("23:59"), allDay = true)

        assertEquals(AdGuardPauseCheck.Ok(listOf(MONDAY to AdGuardPause.ALL_DAY)), check)
    }

    // --- changing the schedule (the edits editServerList applies to AdGuard's fresh list) ---

    @Test
    fun `adding keeps the other days, sorts the day's pauses and the week`() {
        val fresh = listOf(day(WEDNESDAY, p("09:00", "10:00")), day(MONDAY, p("18:00", "20:00")))

        val result = addPause(MONDAY, t("09:00"), t("12:00"))(fresh)

        assertEquals(
            listOf(day(MONDAY, p("09:00", "12:00"), p("18:00", "20:00")), day(WEDNESDAY, p("09:00", "10:00"))),
            result,
        )
    }

    @Test
    fun `adding across midnight changes both days in one list`() {
        val fresh = listOf(day(TUESDAY, p("18:00", "20:00")))

        val result = addPause(MONDAY, t("22:00"), t("07:00"))(fresh)

        assertEquals(
            listOf(day(MONDAY, p("22:00", "23:59")), day(TUESDAY, p("00:00", "07:00"), p("18:00", "20:00"))),
            result,
        )
    }

    @Test
    fun `adding refuses what the fresh list no longer allows`() {
        val fresh = listOf(day(MONDAY, p("10:00", "11:00")))

        assertNull(addPause(MONDAY, t("09:00"), t("12:00"))(fresh))
    }

    @Test
    fun `all day replaces the day's pauses and keeps the others`() {
        val fresh = listOf(day(MONDAY, p("09:00", "12:00"), p("18:00", "20:00")), day(SATURDAY, p("09:00", "10:00")))

        val result = addPause(MONDAY, t("00:00"), t("23:59"), allDay = true)(fresh)

        assertEquals(listOf(day(MONDAY, AdGuardPause.ALL_DAY), day(SATURDAY, p("09:00", "10:00"))), result)
    }

    @Test
    fun `editing replaces the pause found by value`() {
        val fresh = listOf(day(MONDAY, p("09:00", "12:00"), p("18:00", "20:00")))

        val result = editPause(MONDAY, p("18:00", "20:00"), t("17:00"), t("21:00"))(fresh)

        assertEquals(listOf(day(MONDAY, p("09:00", "12:00"), p("17:00", "21:00"))), result)
    }

    @Test
    fun `editing a pause removed elsewhere is refused, so it can't come back`() {
        val fresh = listOf(day(MONDAY, p("09:00", "12:00")))

        assertNull(editPause(MONDAY, p("18:00", "20:00"), t("17:00"), t("21:00"))(fresh))
    }

    @Test
    fun `removing the last pause of a day leaves the day out, never sends it empty`() {
        val fresh = listOf(day(MONDAY, p("09:00", "12:00")), day(TUESDAY, p("09:00", "12:00")))

        val result = removePause(MONDAY, p("09:00", "12:00"))(fresh)

        assertEquals(listOf(day(TUESDAY, p("09:00", "12:00"))), result)
    }

    @Test
    fun `a stored pause the app wouldn't make can still be removed`() {
        val fresh = listOf(day(MONDAY, p("05:00", "05:00")))

        assertEquals(emptyList<AdGuardScheduleDay>(), removePause(MONDAY, p("05:00", "05:00"))(fresh))
    }

    @Test
    fun `removing a pause that is gone is refused`() {
        assertNull(removePause(MONDAY, p("09:00", "12:00"))(emptyList()))
    }

    @Test
    fun `a stored oddity on a day is passed back untouched when another day changes`() {
        val fresh = listOf(day(MONDAY, p("05:00", "05:00")))

        val result = addPause(WEDNESDAY, t("09:00"), t("10:00"))(fresh)

        assertEquals(listOf(day(MONDAY, p("05:00", "05:00")), day(WEDNESDAY, p("09:00", "10:00"))), result)
    }

    @Test
    fun `the days of a schedule are shown Monday to Sunday, free days included`() {
        val week = adGuardWeek(listOf(day(WEDNESDAY, p("09:00", "10:00"))))

        assertEquals(AdGuardWeekday.entries, week.map { it.day })
        assertEquals(listOf(p("09:00", "10:00")), week.single { it.day == WEDNESDAY }.pauses)
        assertTrue(week.filter { it.day != WEDNESDAY }.all { it.pauses.isEmpty() })
    }

    @Test
    fun `a day can take another pause until it has five or an all-day pause`() {
        assertTrue(canAddPause(day(MONDAY, p("09:00", "10:00"))))
        assertFalse(canAddPause(day(MONDAY, AdGuardPause.ALL_DAY)))
        assertFalse(
            canAddPause(
                day(MONDAY, p("00:00", "00:10"), p("01:00", "01:10"), p("02:00", "02:10"), p("03:00", "03:10"), p("04:00", "04:10")),
            ),
        )
    }
}
