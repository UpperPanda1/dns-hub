package org.rafee_m.dnshub.data.adguard.device

import org.junit.Assert.assertEquals
import org.junit.Test
import org.rafee_m.dnshub.domain.adguard.AdGuardLinkDeviceType

/** The link generator offers the device types of the Devices pages (plan 2026-12-25-adguard-advanced, Task 4). */
class AdGuardLinkTypeTest {

    @Test
    fun `every device type of the app has its own form in a link`() {
        assertEquals(AdGuardLinkDeviceType.entries.map { it.name }, AdGuardDeviceType.entries.map { it.linkType.name })
    }
}
