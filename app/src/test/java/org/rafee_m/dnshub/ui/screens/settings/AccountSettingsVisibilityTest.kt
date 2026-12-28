package org.rafee_m.dnshub.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.nextdns.PhoneProfileUse

class AccountSettingsVisibilityTest {
    @Test
    fun `device name editor is available only with private DNS control`() {
        assertTrue(shouldShowDeviceNameEditor(canControlPrivateDns = true, phoneProfileUse = PhoneProfileUse.UsesThisProfile))
        assertFalse(shouldShowDeviceNameEditor(canControlPrivateDns = false, phoneProfileUse = PhoneProfileUse.UsesThisProfile))
    }

    @Test
    fun `device name editor hides while the phone uses another profile`() {
        // It edits the hostname the phone uses: from another profile's page it would rename that other profile's
        // device entry (Slice 5, spec call 3).
        assertFalse(shouldShowDeviceNameEditor(canControlPrivateDns = true, phoneProfileUse = PhoneProfileUse.UsesOther))
        assertFalse(shouldShowDeviceNameEditor(canControlPrivateDns = true, phoneProfileUse = PhoneProfileUse.NoConfiguredProfile))
    }

    @Test
    fun `the phone row shows only with the permission to change private DNS`() {
        // Without it, "Use on this phone" could only save the choice, and the card would then claim the phone uses
        // the profile while nothing changed on the phone.
        assertTrue(shouldShowPhoneProfileRow(canControlPrivateDns = true))
        assertFalse(shouldShowPhoneProfileRow(canControlPrivateDns = false))
    }

    @Test
    fun `the phone uses the chosen profile only while it is switched on`() {
        // First run on Android, 2026-12-28: a saved choice was called "uses" while Private DNS was off.
        val chosen = PhoneProfileUse.UsesThisProfile
        assertEquals(R.string.phone_uses_this_profile, phoneProfileText(chosen, privateDnsOn = true))
        assertEquals(R.string.phone_choice_not_on, phoneProfileText(chosen, privateDnsOn = false))
        assertEquals(R.string.phone_choice_unknown, phoneProfileText(chosen, privateDnsOn = null))
        assertEquals(R.string.phone_uses_other_profile, phoneProfileText(PhoneProfileUse.UsesOther, privateDnsOn = false))
    }
}
