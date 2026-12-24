package org.rafee_m.dnshub.domain

import org.rafee_m.dnshub.data.activation.ActivationMode
import org.rafee_m.dnshub.data.activation.ActivationState
import org.rafee_m.dnshub.data.activation.PermissionState
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsManagementSession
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
                mode = ActivationMode.DashboardOnly,
                permission = PermissionState.Missing,
            )
        )
        val activeAccount = MutableStateFlow<Account?>(nextDnsAccount(profileId = "abc123"))
        val session = MutableStateFlow<NextDnsManagementSession>(
            NextDnsManagementSession.Active
        )
        val repository = AppCapabilityRepository(
            activation = activation,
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
    fun `stats follow the active account's profile`() = runTest {
        val repository = AppCapabilityRepository(
            activation = MutableStateFlow(
                ActivationState(
                    onboardingComplete = true,
                    mode = ActivationMode.PrivilegedDnsControl,
                    permission = PermissionState.Granted,
                )
            ),
            activeAccount = MutableStateFlow(nextDnsAccount(profileId = "abc123")),
            nextDnsSession = MutableStateFlow(NextDnsManagementSession.Active),
            scope = backgroundScope,
        )
        runCurrent()

        assertTrue(repository.state.value.showStats)
        assertTrue(repository.state.value.showNextDnsSettings)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `dashboard-only is offered as soon as there is an account of either service`() = runTest {
        val activeAccount = MutableStateFlow<Account?>(null)
        val repository = AppCapabilityRepository(
            activation = MutableStateFlow(ActivationState(true, ActivationMode.PrivilegedDnsControl, PermissionState.Missing)),
            activeAccount = activeAccount,
            nextDnsSession = MutableStateFlow(NextDnsManagementSession.SignedOut),
            scope = backgroundScope,
        )
        fun offeredFor(account: Account?): Boolean {
            activeAccount.value = account
            runCurrent()
            assertEquals(repository.current(), repository.state.value)
            return repository.state.value.canUseDashboardOnly
        }

        for (service in DnsService.entries) {
            val account = nextDnsAccount(profileId = "chosen").copy(service = service)
            assertTrue("$service", offeredFor(account))
            // The way out of the Activation screen; Settings then offers the sign-in and the choice.
            assertTrue("$service, signed out", offeredFor(account.copy(signedIn = false)))
            assertTrue("$service, nothing chosen", offeredFor(account.copy(profileId = null)))
        }
        assertFalse("no account", offeredFor(null))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `adguard's logs need a sign-in and a server`() = runTest {
        val adGuard = nextDnsAccount(profileId = "s1").copy(service = DnsService.ADGUARD)
        val activeAccount = MutableStateFlow<Account?>(adGuard)
        val repository = AppCapabilityRepository(
            activation = MutableStateFlow(ActivationState(true, ActivationMode.PrivilegedDnsControl, PermissionState.Granted)),
            activeAccount = activeAccount,
            nextDnsSession = MutableStateFlow(NextDnsManagementSession.SignedOut),
            scope = backgroundScope,
        )
        runCurrent()
        assertEquals(DnsService.ADGUARD, repository.state.value.logsService)
        assertEquals(DnsService.ADGUARD, repository.current().logsService)

        listOf(adGuard.copy(signedIn = false), adGuard.copy(profileId = null), null).forEach { account ->
            activeAccount.value = account
            runCurrent()
            assertFalse(repository.state.value.showLogs)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `dashboard-only has Home while an AdGuard account is signed in, with or without a server`() = runTest {
        val activeAccount = MutableStateFlow<Account?>(null)
        val repository = AppCapabilityRepository(
            activation = MutableStateFlow(ActivationState(true, ActivationMode.DashboardOnly, PermissionState.Missing)),
            activeAccount = activeAccount,
            nextDnsSession = MutableStateFlow(NextDnsManagementSession.SignedOut),
            scope = backgroundScope,
        )
        fun homeFor(account: Account?): Boolean {
            activeAccount.value = account
            runCurrent()
            assertEquals(repository.current(), repository.state.value)
            return repository.state.value.showHome
        }
        val adGuard = nextDnsAccount(profileId = "s1").copy(service = DnsService.ADGUARD)
        assertTrue(homeFor(adGuard))
        assertTrue(homeFor(adGuard.copy(profileId = null)))
        assertFalse(homeFor(adGuard.copy(signedIn = false)))
        assertFalse(homeFor(nextDnsAccount(profileId = "abc123")))
        assertFalse(homeFor(null))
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
