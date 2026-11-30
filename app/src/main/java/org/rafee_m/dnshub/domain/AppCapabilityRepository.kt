package org.rafee_m.dnshub.domain

import org.rafee_m.dnshub.data.activation.ActivationState
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsManagementSession
import org.rafee_m.dnshub.data.provider.DnsProviderSelection
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.DnsService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

class AppCapabilityRepository(
    private val activation: StateFlow<ActivationState>,
    private val provider: StateFlow<DnsProviderSelection>,
    private val activeAccount: StateFlow<Account?>,
    private val nextDnsSession: StateFlow<NextDnsManagementSession>,
    scope: CoroutineScope,
) {
    val state: StateFlow<AppCapabilities> = combine(
        activation,
        provider,
        activeAccount,
        nextDnsSession,
    ) { activationState, providerSelection, account, session ->
        deriveAppCapabilities(
            AppCapabilityInputs(
                activation = activationState,
                provider = providerSelection,
                nextDnsSessionActive = session == NextDnsManagementSession.Active,
                nextDnsProfileSelected = hasNextDnsProfile(providerSelection, account),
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
            provider = provider.value,
            nextDnsSessionActive = nextDnsSession.value == NextDnsManagementSession.Active,
            nextDnsProfileSelected = hasNextDnsProfile(provider.value, activeAccount.value),
        )
    )
}

/**
 * Stats and Logs need a profile: the one the **active account** remembers (several accounts: switching changes it
 * without touching Private DNS), and the NextDNS provider selected, as before.
 */
private fun hasNextDnsProfile(provider: DnsProviderSelection, account: Account?): Boolean =
    provider is DnsProviderSelection.Enhanced &&
        account?.service == DnsService.NEXTDNS &&
        account.profileId != null
