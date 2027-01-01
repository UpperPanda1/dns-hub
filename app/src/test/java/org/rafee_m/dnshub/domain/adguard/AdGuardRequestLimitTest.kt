package org.rafee_m.dnshub.domain.adguard

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

/** The month's DNS requests (plan 2027-01-01-adguard-used-up-month). */
class AdGuardRequestLimitTest {

    @Test
    fun `used up from the last request on, as on the website`() {
        assertEquals(AdGuardRequestLimit.UsedUp, adGuardRequestLimit(used = 300_000, limit = 300_000))
        assertEquals(AdGuardRequestLimit.UsedUp, adGuardRequestLimit(used = 412_000, limit = 300_000))
        assertEquals(AdGuardRequestLimit.NearlyUsedUp, adGuardRequestLimit(used = 299_999, limit = 300_000))
    }

    @Test
    fun `the warning begins at nine tenths`() {
        assertEquals(AdGuardRequestLimit.NearlyUsedUp, adGuardRequestLimit(used = 270_000, limit = 300_000))
        assertEquals(AdGuardRequestLimit.Fine, adGuardRequestLimit(used = 269_999, limit = 300_000))
        assertEquals(AdGuardRequestLimit.Fine, adGuardRequestLimit(used = 0, limit = 300_000))
    }

    @Test
    fun `no limit is never used up`() {
        assertEquals(AdGuardRequestLimit.Fine, adGuardRequestLimit(used = 9_000_000, limit = 0))
        assertEquals(AdGuardRequestLimit.Fine, adGuardRequestLimit(used = 0, limit = 0))
    }

    @Test
    fun `numbers of any size`() =
        assertEquals(AdGuardRequestLimit.Fine, adGuardRequestLimit(used = Long.MAX_VALUE / 2, limit = Long.MAX_VALUE))

    @Test
    fun `used up outlives a read that failed, room doesn't`() {
        fun month(limit: AdGuardRequestLimit) = AdGuardMonth(limit, LocalDate.of(2027, 2, 1))
        val usedUp = month(AdGuardRequestLimit.UsedUp)
        val fine = month(AdGuardRequestLimit.Fine)
        assertEquals(usedUp, monthAfterRead(read = null, before = usedUp))
        assertEquals(null, monthAfterRead(read = null, before = fine))
        assertEquals(fine, monthAfterRead(read = fine, before = usedUp))
    }

    private fun next(now: String) = requestsStartAgain(Instant.parse(now).toEpochMilli())

    @Test
    fun `it starts again on the first of the next month, by UTC`() {
        assertEquals(LocalDate.of(2027, 2, 1), next("2027-01-01T05:15:00Z"))
        assertEquals(LocalDate.of(2027, 2, 1), next("2027-01-31T23:59:59Z"))
        assertEquals(LocalDate.of(2027, 3, 1), next("2027-02-01T00:00:00Z"))
        assertEquals("the year changes too", LocalDate.of(2028, 1, 1), next("2027-12-24T12:00:00Z"))
    }
}
