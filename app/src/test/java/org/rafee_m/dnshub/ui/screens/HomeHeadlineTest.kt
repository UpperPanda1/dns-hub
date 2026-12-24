package org.rafee_m.dnshub.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test
import org.rafee_m.dnshub.R

/** Home's big line (plan 2026-12-24-adguard-home, H2). */
class HomeHeadlineTest {

    @Test
    fun `ads are only said goodbye to while something may block them`() {
        assertEquals(R.string.goooodbyenads, homeHeadline(privateDnsOn = true, blocksNothing = false))
        assertEquals(R.string.adguard_home_protection_disabled, homeHeadline(privateDnsOn = true, blocksNothing = true))
    }

    @Test
    fun `without Private DNS the switch is what is off`() {
        assertEquals(R.string.blockerndisabled, homeHeadline(privateDnsOn = false, blocksNothing = false))
        assertEquals(R.string.blockerndisabled, homeHeadline(privateDnsOn = false, blocksNothing = true))
    }
}
