package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What AdGuard keeps of an account's requests, and what that means for the pages (plan 2026-12-30-adguard-account-settings, Task 1). */
class AdGuardKeepingTest {

    private fun keeping(
        logging: Boolean? = true,
        log: AdGuardRetention? = AdGuardRetention.Days90,
        statistics: AdGuardRetention? = AdGuardRetention.Days90,
    ) = AdGuardKeeping(logging, log, statistics)

    @Test
    fun `AdGuard's six values, and nothing else`() {
        val values = listOf("NONE", "HOUR_1", "HOURS_24", "DAYS_7", "DAYS_30", "DAYS_90")
        assertEquals(AdGuardRetention.entries, values.map(::adGuardRetention))
        assertNull(adGuardRetention("DAYS_365"))
        assertNull(adGuardRetention(null))
    }

    @Test
    fun `nothing is logged with logging off, or with a log that is kept for no time`() {
        assertFalse(keeping().logsNothing)
        assertTrue(keeping(logging = false).logsNothing)
        assertTrue("the switch still says on", keeping(log = AdGuardRetention.None).logsNothing)
        assertFalse("not known isn't off", keeping(logging = null, log = null).logsNothing)
    }

    @Test
    fun `only the retention None empties the log, switching it off keeps what is there`() {
        assertTrue(keeping(log = AdGuardRetention.None).logIsEmpty)
        assertFalse(keeping(logging = false).logIsEmpty)
        assertFalse(keeping(log = AdGuardRetention.Hour1).logIsEmpty)
        assertFalse("not known isn't empty", keeping(logging = null, log = null).logIsEmpty)
    }

    @Test
    fun `logging off stops the statistics, a log kept for no time doesn't`() {
        assertNull(keeping().counting)
        assertNull(keeping(log = AdGuardRetention.None).counting)
        assertEquals(AdGuardCounting.Stopped, keeping(logging = false).counting)
        assertEquals("then not even the current hour counts", AdGuardCounting.Stopped, keeping(logging = false, statistics = AdGuardRetention.None).counting)
        assertEquals(AdGuardCounting.CurrentHour, keeping(statistics = AdGuardRetention.None).counting)
        assertNull(keeping(logging = null, statistics = null).counting)
    }

    @Test
    fun `a page offers the periods that are kept`() {
        assertEquals(listOf(AdGuardStatsSpan.Hour1, AdGuardStatsSpan.Hours24, AdGuardStatsSpan.Days7), AdGuardRetention.Days7.spans)
        assertEquals(AdGuardStatsSpan.entries, AdGuardRetention.Days90.spans)
        assertEquals("the current hour is still there", listOf(AdGuardStatsSpan.Hour1), AdGuardRetention.None.spans)
        assertEquals("not known: as ever", AdGuardStatsSpan.entries, (null as AdGuardRetention?).spans)
    }

    @Test
    fun `the log offers its shorter periods too`() {
        assertEquals(AdGuardLogRange.Hours24, AdGuardRetention.Hours24.ranges.last())
        assertEquals(AdGuardLogRange.Minute1, AdGuardRetention.Hours24.ranges.first())
        assertEquals(AdGuardLogRange.Hour1, AdGuardRetention.None.ranges.last())
        assertEquals(AdGuardLogRange.entries, (null as AdGuardRetention?).ranges)
    }

    @Test
    fun `a period that isn't kept becomes the longest that is`() {
        assertEquals(AdGuardStatsSpan.Days7, AdGuardStatsSpan.Days90.within(AdGuardRetention.Days7))
        assertEquals(AdGuardStatsSpan.Hours24, AdGuardStatsSpan.Hours24.within(AdGuardRetention.Days7))
        assertEquals(AdGuardStatsSpan.Hour1, AdGuardStatsSpan.Days90.within(AdGuardRetention.None))
        assertEquals(AdGuardStatsSpan.Days90, AdGuardStatsSpan.Days90.within(null))
    }

    @Test
    fun `the log says when a period asks for more than it keeps`() {
        fun asks(period: AdGuardLogPeriod?, log: AdGuardRetention?) = keeping(log = log).logIsShorterThan(period)
        assertTrue(asks(AdGuardLogPeriod.Last(AdGuardLogRange.Days90), AdGuardRetention.Days7))
        assertFalse(asks(AdGuardLogPeriod.Last(AdGuardLogRange.Days7), AdGuardRetention.Days7))
        assertFalse("not known", asks(AdGuardLogPeriod.Last(AdGuardLogRange.Days90), null))
        assertFalse("any time means whatever there is", asks(null, AdGuardRetention.Hour1))
        assertFalse(asks(AdGuardLogPeriod.Between(1, null), AdGuardRetention.Hour1))
    }

    @Test
    fun `only keeping for a shorter time deletes something`() {
        assertTrue(AdGuardRetention.Days90.losesWith(AdGuardRetention.Days7))
        assertTrue(AdGuardRetention.Hour1.losesWith(AdGuardRetention.None))
        assertFalse(AdGuardRetention.Days7.losesWith(AdGuardRetention.Days90))
        assertFalse(AdGuardRetention.Days7.losesWith(AdGuardRetention.Days7))
        assertTrue("nobody knows what there is", (null as AdGuardRetention?).losesWith(AdGuardRetention.Days90))
    }
}
