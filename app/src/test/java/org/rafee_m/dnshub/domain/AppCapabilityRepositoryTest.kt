package org.rafee_m.dnshub.domain

import org.rafee_m.dnshub.data.activation.ActivationMode
import org.rafee_m.dnshub.data.activation.ActivationState
import org.rafee_m.dnshub.data.activation.PermissionState
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsManagementSession
import org.rafee_m.dnshub.data.provider.DnsProviderSelection
import org.rafee_m.dnshub.data.provider.ProviderId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppCapabilityRepositoryTest {
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `repository reacts to permission and management-session changes`() = runTest {
        val activation = MutableStateFlow(
            ActivationState(
                onboardingComplete = true,
                mode = ActivationMode.NextDnsControlOnly,
                permission = PermissionState.Missing,
            )
        )
        val provider = MutableStateFlow<DnsProviderSelection>(
            DnsProviderSelection.Enhanced(ProviderId("nextdns"))
        )
        val hostname = MutableStateFlow<String?>("profile.dns.nextdns.io")
        val session = MutableStateFlow<NextDnsManagementSession>(
            NextDnsManagementSession.Active
        )
        val repository = AppCapabilityRepository(
            activation = activation,
            provider = provider,
            resolvedHostname = hostname,
            nextDnsSession = session,
            scope = backgroundScope,
        )

        runCurrent()
        assertTrue(repository.state.value.canManageNextDns)

        session.value = NextDnsManagementSession.Expired
        assertFalse(repository.current().canManageNextDns)
        runCurrent()

        assertFalse(repository.state.value.canManageNextDns)
        assertEquals(MainTab.Settings, repository.state.value.defaultTab)
    }
}
