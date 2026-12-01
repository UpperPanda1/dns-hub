package org.rafee_m.dnshub.domain

import org.rafee_m.dnshub.data.activation.ActivationMode
import org.rafee_m.dnshub.data.activation.ActivationState
import org.rafee_m.dnshub.data.activation.PermissionState
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsManagementSession
import org.rafee_m.dnshub.data.provider.DnsProviderSelection
import org.rafee_m.dnshub.data.provider.ProviderId
import org.rafee_m.dnshub.data.provider.ResolverPresetId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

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
        val activeAccount = MutableStateFlow<Account?>(nextDnsAccount(profileId = "abc123"))
        val session = MutableStateFlow<NextDnsManagementSession>(
            NextDnsManagementSession.Active
        )
        val repository = AppCapabilityRepository(
            activation = activation,
            provider = provider,
            activeAccount = activeAccount,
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

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `stats and logs need a profile remembered for the active account`() = runTest {
        val activeAccount = MutableStateFlow<Account?>(nextDnsAccount(profileId = "abc123"))
        val repository = AppCapabilityRepository(
            activation = MutableStateFlow(
                ActivationState(
                    onboardingComplete = true,
                    mode = ActivationMode.PrivilegedDnsControl,
                    permission = PermissionState.Granted,
                )
            ),
            provider = MutableStateFlow(DnsProviderSelection.Enhanced(ProviderId("nextdns"))),
            activeAccount = activeAccount,
            nextDnsSession = MutableStateFlow(NextDnsManagementSession.Active),
            scope = backgroundScope,
        )
        runCurrent()
        assertTrue(repository.state.value.showStats)

        activeAccount.value = nextDnsAccount(profileId = null)
        runCurrent()

        assertFalse(repository.state.value.showStats)
        assertFalse(repository.state.value.showLogs)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `stats follow the active account's profile with a standard provider`() = runTest {
        val repository = AppCapabilityRepository(
            activation = MutableStateFlow(
                ActivationState(
                    onboardingComplete = true,
                    mode = ActivationMode.PrivilegedDnsControl,
                    permission = PermissionState.Granted,
                )
            ),
            provider = MutableStateFlow(DnsProviderSelection.Standard(ProviderId("cloudflare"), ResolverPresetId("default"))),
            activeAccount = MutableStateFlow(nextDnsAccount(profileId = "abc123")),
            nextDnsSession = MutableStateFlow(NextDnsManagementSession.Active),
            scope = backgroundScope,
        )
        runCurrent()

        assertTrue(repository.state.value.showStats)
        assertTrue(repository.state.value.showNextDnsSettings)
    }

    private fun nextDnsAccount(profileId: String?) = Account(
        id = AccountId("a"),
        service = DnsService.NEXTDNS,
        email = null,
        profileId = profileId,
        profileName = null,
        signedIn = true,
    )
}
