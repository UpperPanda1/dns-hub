package org.rafee_m.dnshub.domain.adguard

// Whether a device still talks to AdGuard (plan 2027-01-02-adguard-last-gaps, W4).

/** From here on the website says "No data for the last … hours" (bundle 2027-01-02). */
private const val SILENT_AFTER_MILLIS = 6 * 3_600_000L

/**
 * Nothing has come from a device for a while: switched off, or not set up (any more). From here the two look the same.
 *
 * Only said when it can be known. The time of the last request comes from the **statistics**, so an account that doesn't count requests, or
 * keeps the numbers for less than six hours, would make every device look silent.
 *
 * @param lastActivityMillis the device's last request, `null` when AdGuard has none.
 * @param keeping what the account keeps; `null` when that isn't known, as with an API key. The page then says "recorded", which is true either way.
 */
fun adGuardDeviceSilent(lastActivityMillis: Long?, nowMillis: Long, keeping: AdGuardKeeping?): Boolean {
    val counted = keeping?.counting == null && (keeping?.statistics?.millis ?: Long.MAX_VALUE) >= SILENT_AFTER_MILLIS
    return counted && (lastActivityMillis == null || nowMillis - lastActivityMillis > SILENT_AFTER_MILLIS)
}
