package org.rafee_m.dnshub.domain

import org.rafee_m.dnshub.data.activation.ActivationState
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsManagementSession
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.DnsService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

class AppCapabilityRepository(
    private val activation: StateFlow<ActivationState>,
    private val activeAccount: StateFlow<Account?>,
    private val nextDnsSession: StateFlow<NextDnsManagementSession>,
    scope: CoroutineScope,
) {
    val state: StateFlow<AppCapabilities> = combine(
        activation,
        activeAccount,
        nextDnsSession,
    ) { activationState, account, session ->
        deriveAppCapabilities(
            AppCapabilityInputs(
                activation = activationState,
                nextDnsSessionActive = session == NextDnsManagementSession.Active,
                nextDnsProfileSelected = hasNextDnsProfile(account),
                activeService = account?.service,
                adGuardServerSelected = hasAdGuardServer(account),
                adGuardSignedIn = isAdGuardSignedIn(account),
            )
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = current(),
    )

    fun current(): AppCapabilities = deriveAppCapabilities(
        AppCapabilityInputs(
            activation = activation.value,
            nextDnsSessionActive = nextDnsSession.value == NextDnsManagementSession.Active,
            nextDnsProfileSelected = hasNextDnsProfile(activeAccount.value),
            activeService = activeAccount.value?.service,
            adGuardServerSelected = hasAdGuardServer(activeAccount.value),
            adGuardSignedIn = isAdGuardSignedIn(activeAccount.value),
        )
    )
}

/**
 * Stats and Logs need a profile: the one the **active account** remembers (several accounts: switching changes it
 * without touching Private DNS). Whatever the phone's provider is (Slice 5, owner 2026-12-01).
 */
private fun hasNextDnsProfile(account: Account?): Boolean =
    account?.service == DnsService.NEXTDNS && account.profileId != null

/** AdGuard's Logs tab needs a sign-in AdGuard still accepts and a server to show. */
private fun hasAdGuardServer(account: Account?): Boolean =
    isAdGuardSignedIn(account) && account?.profileId != null

private fun isAdGuardSignedIn(account: Account?): Boolean = account?.service == DnsService.ADGUARD && account.signedIn
