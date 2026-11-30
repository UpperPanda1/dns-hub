package org.rafee_m.dnshub.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Test

class ProviderLoginFlowTest {
    @Test
    fun `login flow owns navigation independently of an activity`() {
        val flow = ProviderLoginFlow()

        flow.authenticated()
        assertEquals(ProviderLoginStep.Profile, flow.state.value.step)

        flow.profileSelected("29a59d")
        assertEquals(ProviderLoginStep.Success, flow.state.value.step)
        assertEquals("29a59d", flow.state.value.selectedProfileId)

        flow.back()
        assertEquals(ProviderLoginStep.Profile, flow.state.value.step)
    }

    @Test
    fun `set up activates on sign-in, writes Private DNS and shows the success step`() {
        val purpose = ProviderLoginPurpose.SetUp

        assertTrue(purpose.activatesOnSignIn)
        assertTrue(purpose.writesPrivateDns)
        assertTrue(purpose.showsSuccessStep)
    }

    @Test
    fun `adding an account activates it only when saved and never writes Private DNS`() {
        val purpose = ProviderLoginPurpose.AddAccount

        assertFalse(purpose.activatesOnSignIn)
        assertFalse(purpose.writesPrivateDns)
        assertFalse(purpose.showsSuccessStep)
    }

    @Test
    fun `signing in again keeps the account active and never writes Private DNS`() {
        val purpose = ProviderLoginPurpose.SignInAgain

        assertTrue(purpose.activatesOnSignIn)
        assertFalse(purpose.writesPrivateDns)
        assertFalse(purpose.showsSuccessStep)
    }

    @Test
    fun `without a success step choosing a profile stays on the profile step while it is saved`() {
        val flow = ProviderLoginFlow(ProviderLoginPurpose.AddAccount)
        flow.authenticated()

        flow.profileSelected("29a59d")

        assertEquals(ProviderLoginStep.Profile, flow.state.value.step)
        assertEquals("29a59d", flow.state.value.selectedProfileId)
    }

    @Test
    fun `signing in again completes at once with the remembered profile`() {
        val flow = ProviderLoginFlow(ProviderLoginPurpose.SignInAgain)

        assertEquals("abc123", flow.authenticated("abc123", listOf("def456", "abc123")))
    }

    @Test
    fun `signing in again asks for a profile when the remembered one is gone`() {
        val flow = ProviderLoginFlow(ProviderLoginPurpose.SignInAgain)

        assertNull(flow.authenticated("gone", listOf("def456")))
        assertEquals(ProviderLoginStep.Profile, flow.state.value.step)
    }

    @Test
    fun `set up always asks for a profile`() {
        val flow = ProviderLoginFlow(ProviderLoginPurpose.SetUp)

        assertNull(flow.authenticated("abc123", listOf("abc123")))
    }

    @Test
    fun `a missing or unknown purpose means set up`() {
        assertEquals(ProviderLoginPurpose.SetUp, ProviderLoginPurpose.fromStorage(null))
        assertEquals(ProviderLoginPurpose.SetUp, ProviderLoginPurpose.fromStorage("later"))
        ProviderLoginPurpose.entries.forEach {
            assertEquals(it, ProviderLoginPurpose.fromStorage(it.storageValue))
        }
    }
}
