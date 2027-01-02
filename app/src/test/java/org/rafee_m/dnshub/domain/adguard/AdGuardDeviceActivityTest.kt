package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Nothing has come from this device for a while" (plan 2027-01-02-adguard-last-gaps, W4). */
class AdGuardDeviceActivityTest {
    private val now = 100 * HOUR
    private val kept = AdGuardKeeping(logging = true, log = AdGuardRetention.Days90, statistics = AdGuardRetention.Days90)

    @Test
    fun `a device is silent after more than six hours, or without any request`() {
        assertFalse(adGuardDeviceSilent(now - 6 * HOUR, now, kept))
        assertTrue(adGuardDeviceSilent(now - 6 * HOUR - 1, now, kept))
        assertTrue(adGuardDeviceSilent(null, now, kept))
    }

    /** Otherwise every device of such an account would look broken. */
    @Test
    fun `nothing is said about silence when the account doesn't count requests`() {
        assertFalse(adGuardDeviceSilent(null, now, kept.copy(logging = false)))
        assertFalse(adGuardDeviceSilent(null, now, kept.copy(statistics = AdGuardRetention.None)))
        // Kept for an hour: a request of two hours ago is gone already.
        assertFalse(adGuardDeviceSilent(null, now, kept.copy(statistics = AdGuardRetention.Hour1)))
        assertTrue(adGuardDeviceSilent(null, now, kept.copy(statistics = AdGuardRetention.Hours24)))
    }

    /** An API key can't read the account's settings. The page then only says that nothing was recorded, which is true in either case. */
    @Test
    fun `without knowing the account's settings a device can be silent`() {
        assertTrue(adGuardDeviceSilent(null, now, keeping = null))
        assertTrue(adGuardDeviceSilent(null, now, AdGuardKeeping(null, null, null)))
    }

    private companion object {
        const val HOUR = 3_600_000L
    }
}
