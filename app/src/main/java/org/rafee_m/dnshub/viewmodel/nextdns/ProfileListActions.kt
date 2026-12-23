package org.rafee_m.dnshub.viewmodel.nextdns

import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.nextdns.api.NextDnsProfile
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.nextdns.SavedHostnameChange
import org.rafee_m.dnshub.domain.nextdns.profileRemovalEffect

/** The two NextDNS calls behind the profile list, always for one named account. */
interface ProfileListCalls {
    suspend fun profiles(account: AccountId): ApiResult<List<NextDnsProfile>>
    suspend fun create(account: AccountId, name: String): ApiResult<NextDnsProfile>
}

/** The NextDNS profile in this phone's Private DNS (a `null` id means "none left"). */
interface NextDnsPhoneProfile {
    /** The phone's Private DNS provider is NextDNS. */
    fun usesNextDns(): Boolean

    /** The profile in the saved NextDNS hostname. */
    fun savedProfileId(): String?

    /** Puts [profileId] on the phone, or moves the phone off NextDNS. */
    suspend fun moveTo(profileId: String?)

    /** Changes only the saved hostname; the phone uses another provider. */
    fun saveOnly(profileId: String?)
}

/** What the profile pages should show now: the new list (if known) and why something failed (if it did). */
data class ProfileListChange(val profiles: List<NextDnsProfile>?, val error: ApiResult<*>?)

/**
 * Creating and removing a NextDNS profile, each made of several steps (Slice 7c, Task 2).
 *
 * The account is read **once**, when the action starts, and every step names it. "The active account" can change
 * between two network calls (the user switches accounts meanwhile): asking again would send the second step to the
 * other account, or show one account's profiles under the other. If another account is active at the end, the result
 * is `null`: the work is done and stored for its own account, and there is nothing to show.
 */
class ProfileListActions(
    private val accounts: AccountRepository,
    private val calls: ProfileListCalls,
    private val phone: NextDnsPhoneProfile,
) {
    suspend fun create(name: String): ProfileListChange? {
        val account = activeNextDnsAccount() ?: return null
        val created = calls.create(account, name)
        if (created !is ApiResult.Success) return show(account, profiles = null, error = created)
        return when (val list = calls.profiles(account)) {
            is ApiResult.Success -> show(account, list.value, error = null)
            else -> show(account, profiles = null, error = list)
        }
    }

    /**
     * After [removedProfileId] was deleted or left: the account and the phone move to a profile that still exists.
     * [shown] is the list on screen, used when the new one can't be loaded.
     */
    suspend fun removed(removedProfileId: String, shown: List<NextDnsProfile>): ProfileListChange? {
        val account = activeNextDnsAccount() ?: return null
        val list = calls.profiles(account)
        val remaining = ((list as? ApiResult.Success)?.value ?: shown).filterNot { it.id == removedProfileId }
        // Two different "current" profiles: the one this account configures, and the one in the phone's Private DNS.
        // The pure, tested profileRemovalEffect decides what happens to each.
        val effect = profileRemovalEffect(
            removedProfileId = removedProfileId,
            configuredProfileId = accounts.accounts.value.firstOrNull { it.id == account }?.profileId,
            providerIsNextDns = phone.usesNextDns(),
            savedProfileId = phone.savedProfileId(),
            remainingProfileIds = remaining.map(NextDnsProfile::id),
        )
        val fallback = remaining.firstOrNull { it.id == effect.fallbackProfileId }
        val nothingLeft = effect.savedHostname == SavedHostnameChange.MovePhone && fallback == null
        if (effect.forgetConfigured || nothingLeft) accounts.setProfile(account, fallback?.id, fallback?.name)
        when (effect.savedHostname) {
            SavedHostnameChange.MovePhone -> phone.moveTo(fallback?.id)
            SavedHostnameChange.MoveSavedOnly -> phone.saveOnly(fallback?.id)
            SavedHostnameChange.Keep -> Unit
        }
        return show(account, remaining, error = list.takeUnless { it is ApiResult.Success })
    }

    private fun show(account: AccountId, profiles: List<NextDnsProfile>?, error: ApiResult<*>?): ProfileListChange? =
        ProfileListChange(profiles, error).takeIf { accounts.activeId() == account }

    private fun activeNextDnsAccount(): AccountId? =
        accounts.active.value?.takeIf { it.service == DnsService.NEXTDNS }?.id
}
