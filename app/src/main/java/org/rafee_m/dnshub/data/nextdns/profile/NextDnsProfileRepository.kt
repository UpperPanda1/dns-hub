package org.rafee_m.dnshub.data.nextdns.profile

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import org.rafee_m.dnshub.data.AppRuntimeRepositories
import org.rafee_m.dnshub.data.DnsRepository
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsManagementSession
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.data.dns.DnsConfigurationResult
import org.rafee_m.dnshub.data.provider.DnsProviderCatalog
import org.rafee_m.dnshub.data.provider.DnsProviderSelection
import org.rafee_m.dnshub.data.provider.ResolverPresetId
import org.rafee_m.dnshub.data.provider.isNextDns
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.data.nextdns.api.NextDnsApi
import org.rafee_m.dnshub.data.nextdns.api.NextDnsCreateProfileRequest
import org.rafee_m.dnshub.data.nextdns.api.NextDnsProfile
import org.rafee_m.dnshub.data.nextdns.api.nextDnsApiCall
import org.rafee_m.dnshub.data.nextdns.api.toEmptyApiResult
import org.rafee_m.dnshub.data.nextdns.api.toJsonApiResult
import org.rafee_m.dnshub.data.nextdns.api.toServerFailure
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsSessionManager
import org.rafee_m.dnshub.data.nextdns.logs.LogExportResult
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import com.google.gson.Gson
import com.google.gson.JsonObject
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Profiles of the **active** NextDNS account, and the link between a profile and this phone's Private DNS.
 *
 * Two different "current profiles" exist since several accounts do (design "Behaviour"):
 * - [currentProfileId]: the profile the active account manages (shown by Settings, Stats and Logs), remembered per
 *   account in the account store;
 * - [privateDnsProfileId]: the profile in the saved Private DNS hostname, i.e. what this phone uses.
 * Choosing a profile on the NextDNS settings page sets only the first ([rememberProfile], Slice 5); "Use on this
 * phone" sets only the second ([useOnThisPhone]); [selectProfile] (setup, sign-in) sets both, as ADNS did.
 */
class NextDnsProfileRepository(
    context: Context,
    /** Asked with the first request: this repository is there from the first frame on, and the network clients take a while to build. */
    api: () -> NextDnsApi = { ApiClient.nextDnsApi },
    private val accounts: AccountRepository = AccountRepositories.getInstance(context),
    /**
     * Set only together with `api = { ApiClient.nextDnsApiFor(accountId) }`: calls then belong to that account even
     * while another one is active (adding an account). `null`: the active account.
     */
    private val accountId: AccountId? = null,
) {
    private val api by lazy(api)
    private val appContext = context.applicationContext
    private val dnsRepository = DnsRepository(appContext)
    private val gson = Gson()

    /** The profile the active NextDNS account manages, or `null` (no account, or none chosen yet). */
    fun currentProfileId(): String? = activeNextDnsAccount()?.profileId

    /** The profile this phone's saved Private DNS hostname points at (whichever account it belongs to). */
    fun privateDnsProfileId(): String? =
        nextDnsProfileIdFromHostname(dnsRepository.enhancedHostname(DnsProviderCatalog.NEXTDNS))

    /** The active account's e-mail; "API Key Account" for one added with a key; empty without an account. */
    suspend fun email(): String {
        val account = activeNextDnsAccount() ?: return ""
        return account.email ?: appContext.getString(R.string.api_key_account)
    }

    fun isSignedIn(): Boolean = accountId?.let { accounts.nextDnsKey(it) != null }
        ?: (accounts.nextDnsSession.value == NextDnsManagementSession.Active)

    private fun activeNextDnsAccount(): Account? =
        accounts.active.value?.takeIf { it.service == DnsService.NEXTDNS }

    suspend fun profiles(): ApiResult<List<NextDnsProfile>> = authenticatedCall {
        when (val result = api.getProfilesRaw().toJsonApiResult()) {
            is ApiResult.Success -> {
                val data = result.value.getAsJsonArray("data")
                    ?: return@authenticatedCall ApiResult.SerializationFailure(
                        IllegalStateException("Missing profiles data")
                    )
                ApiResult.Success(
                    gson.fromJson(data, Array<NextDnsProfile>::class.java).toList(),
                    result.status,
                )
            }

            is ApiResult.ServerFailure -> result
            is ApiResult.NetworkFailure -> result
            is ApiResult.SerializationFailure -> result
        }
    }

    suspend fun createProfile(name: String): ApiResult<NextDnsProfile> = authenticatedCall {
        when (
            val result = api.createProfile(NextDnsCreateProfileRequest.withName(name.trim()))
                .toJsonApiResult()
        ) {
            is ApiResult.Success -> {
                val data = result.value.getAsJsonObject("data")
                    ?: return@authenticatedCall ApiResult.SerializationFailure(
                        IllegalStateException("Missing created profile data")
                    )
                ApiResult.Success(
                    gson.fromJson(data, NextDnsProfile::class.java),
                    result.status,
                )
            }

            is ApiResult.ServerFailure -> result
            is ApiResult.NetworkFailure -> result
            is ApiResult.SerializationFailure -> result
        }
    }

    suspend fun selectProfile(
        profile: NextDnsProfile,
        deviceName: String? = DEFAULT_NEXTDNS_DEVICE_NAME,
    ): DnsConfigurationResult = selectProfileId(profile.id, deviceName, profile.name)

    /**
     * Uses [profileId] on this phone (writes Private DNS, or stages it in dashboard-only mode, as ADNS did) and,
     * once that worked, remembers it as the profile the active account manages.
     */
    suspend fun selectProfileId(
        profileId: String,
        deviceName: String? = DEFAULT_NEXTDNS_DEVICE_NAME,
        profileName: String? = null,
    ): DnsConfigurationResult {
        val result = selectProfileHostname(nextDnsProfileHostname(profileId, deviceName))
        if (result is DnsConfigurationResult.Changed) rememberProfile(profileId, profileName)
        return result
    }

    /**
     * Remembers [profileId] for the active account without touching Private DNS; a `null` [profileName] keeps the
     * name already known for the same profile.
     */
    suspend fun rememberProfile(profileId: String?, profileName: String?) {
        val account = activeNextDnsAccount() ?: return
        val name = profileName ?: account.profileName.takeIf { account.profileId == profileId }
        accounts.setProfile(account.id, profileId, name)
    }

    /**
     * Puts [profileId] on this phone ("Use on this phone", Slice 5) **without** changing which profile the account
     * configures: the profile is already the configured one, and remembering it here would write to whichever
     * account is active when the slow Private DNS write finishes (a switch in between would hit the wrong account).
     */
    suspend fun useOnThisPhone(profileId: String, deviceName: String?): DnsConfigurationResult =
        selectProfileHostname(nextDnsProfileHostname(profileId, deviceName))

    /**
     * Points the **saved** NextDNS hostname at [profileId] (or clears it with `null`) without touching Private DNS or
     * the provider: for when the phone uses another provider but the saved hostname names a profile that is gone
     * (plan 2026-12-13, Task 0). Choosing NextDNS again later then uses [profileId], not the deleted one.
     */
    fun saveProfileHostname(profileId: String?, deviceName: String?) {
        dnsRepository.saveEnhancedHostname(
            DnsProviderCatalog.NEXTDNS,
            profileId?.let { nextDnsProfileHostname(it, deviceName) },
        )
    }

    /** Changes the device name inside the Private DNS hostname (the profile this phone uses stays the same). */
    suspend fun setDeviceName(deviceName: String): DnsConfigurationResult? {
        val profileId = privateDnsProfileId() ?: return null
        return selectProfileHostname(nextDnsProfileHostname(profileId, deviceName))
    }

    fun deviceName(): String {
        val hostname = dnsRepository.enhancedHostname(DnsProviderCatalog.NEXTDNS).orEmpty()
        val cleanUrl = hostname.removeSuffix(".dns.nextdns.io")
        return if ('-' in cleanUrl) {
            cleanUrl.substringBeforeLast('-').replace("--", " ")
        } else {
            ""
        }
    }

    /**
     * Forgets the NextDNS profile on this phone: when the phone uses NextDNS it moves to the public AdGuard server
     * first; another provider (e.g. an AdGuard device, D19) is left alone. Then NextDNS's saved hostname is cleared.
     * Which profile an account configures is not touched: the caller knows which account it is about.
     */
    suspend fun clearPhoneProfile() {
        if (dnsRepository.currentSelection().isNextDns()) {
            if (!selectFallbackProvider()) return
        }
        dnsRepository.saveEnhancedHostname(DnsProviderCatalog.NEXTDNS, null)
    }

    /**
     * Signs the active account out on this phone only (ADNS's behaviour, owner decision A4): its key is deleted
     * here, nothing is revoked at NextDNS, Private DNS is untouched. The first remaining account becomes active.
     */
    suspend fun signOut() {
        activeNextDnsAccount()?.let { accounts.signOut(it.id) }
        NextDnsSessionManager.getInstance(appContext).dismissReauthenticationRequest()
    }

    private suspend fun selectProfileHostname(hostname: String): DnsConfigurationResult {
        val capabilities = AppRuntimeRepositories.capabilities(appContext).current()
        return if (capabilities.canControlPrivateDns) {
            dnsRepository.changeEnhancedSelection(DnsProviderCatalog.NEXTDNS, hostname)
        } else {
            when (dnsRepository.stageEnhancedSelection(DnsProviderCatalog.NEXTDNS, hostname)) {
                is org.rafee_m.dnshub.data.provider.ProviderSelectionUpdateResult.Saved ->
                    DnsConfigurationResult.Changed(
                        DnsProviderSelection.Enhanced(DnsProviderCatalog.NEXTDNS),
                        appliedToDevice = false,
                    )

                is org.rafee_m.dnshub.data.provider.ProviderSelectionUpdateResult.Invalid ->
                    DnsConfigurationResult.InvalidSelection
            }
        }
    }

    private suspend fun selectFallbackProvider(): Boolean {
        val fallback = DnsProviderSelection.Standard(
            DnsProviderCatalog.ADGUARD,
            ResolverPresetId("default"),
        )
        val result = if (
            AppRuntimeRepositories.capabilities(appContext).current().canControlPrivateDns
        ) {
            dnsRepository.changeSelection(fallback)
        } else {
            return dnsRepository.stageSelection(fallback) is
                org.rafee_m.dnshub.data.provider.ProviderSelectionUpdateResult.Saved
        }
        return result is DnsConfigurationResult.Changed
    }

    suspend fun clearLogs(profileId: String): ApiResult<Unit> = authenticatedCall {
        api.clearLogs(profileId).toEmptyApiResult()
    }

    suspend fun exportLogs(profileId: String, destination: Uri): LogExportResult =
        withContext(Dispatchers.IO) {
            if (!isSignedIn()) {
                return@withContext LogExportResult.ApiFailure(authRequired())
            }
            val response = try {
                api.downloadLogs(profileId)
            } catch (error: CancellationException) {
                throw error
            } catch (error: IOException) {
                return@withContext LogExportResult.ApiFailure(ApiResult.NetworkFailure(error))
            } catch (error: Exception) {
                return@withContext LogExportResult.ApiFailure(
                    ApiResult.SerializationFailure(error)
                )
            }

            if (!response.isSuccessful) {
                return@withContext LogExportResult.ApiFailure(response.toServerFailure())
            }
            val body = response.body()
                ?: return@withContext LogExportResult.ApiFailure(
                    ApiResult.SerializationFailure(
                        IllegalStateException("Missing logs download body")
                    )
                )

            try {
                body.byteStream().use { input ->
                    appContext.contentResolver.openOutputStream(destination)?.use { output ->
                        input.copyTo(output)
                    } ?: return@withContext LogExportResult.DestinationFailure(
                        IllegalStateException("Unable to open export destination")
                    )
                }
                LogExportResult.Success
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                LogExportResult.DestinationFailure(error)
            }
        }

    suspend fun duplicateProfile(
        profileId: String,
        newName: String,
    ): ApiResult<NextDnsProfile> {
        val detail = profileDetail(profileId)
        if (detail !is ApiResult.Success) return detail.asFailure()

        return authenticatedCall {
            when (
                val result = api.duplicateProfile(
                    detail.value.toDuplicateProfilePayload(newName.trim())
                ).toJsonApiResult()
            ) {
                is ApiResult.Success -> {
                    val data = result.value.getAsJsonObject("data")
                        ?: return@authenticatedCall ApiResult.SerializationFailure(
                            IllegalStateException("Missing duplicated profile data")
                        )
                    ApiResult.Success(
                        gson.fromJson(data, NextDnsProfile::class.java),
                        result.status,
                    )
                }

                is ApiResult.ServerFailure -> result
                is ApiResult.NetworkFailure -> result
                is ApiResult.SerializationFailure -> result
            }
        }
    }

    suspend fun renameProfile(profileId: String, newName: String): ApiResult<Unit> =
        authenticatedCall {
            api.renameProfile(
                profileId,
                JsonObject().apply { addProperty("name", newName.trim()) },
            ).toEmptyApiResult()
        }

    suspend fun deleteOrLeaveProfile(profileId: String): ApiResult<Unit> =
        authenticatedCall {
            api.deleteOrLeaveProfile(profileId).toEmptyApiResult()
        }

    private suspend fun profileDetail(profileId: String): ApiResult<JsonObject> =
        authenticatedCall {
            when (val result = api.getProfileDetail(profileId).toJsonApiResult()) {
                is ApiResult.Success -> {
                    val data = result.value.getAsJsonObject("data")
                        ?: return@authenticatedCall ApiResult.SerializationFailure(
                            IllegalStateException("Missing profile detail data")
                        )
                    ApiResult.Success(data, result.status)
                }

                is ApiResult.ServerFailure -> result
                is ApiResult.NetworkFailure -> result
                is ApiResult.SerializationFailure -> result
            }
        }

    private suspend fun <T> authenticatedCall(
        block: suspend () -> ApiResult<T>,
    ): ApiResult<T> {
        if (!isSignedIn()) return authRequired()
        return nextDnsApiCall(block)
    }

    private fun authRequired() = ApiResult.ServerFailure(
        status = 401,
        problems = listOf(ApiProblem("authRequired")),
    )
}

const val DEFAULT_NEXTDNS_DEVICE_NAME = "DNS Hub"

fun nextDnsProfileHostname(
    profileId: String,
    deviceName: String? = DEFAULT_NEXTDNS_DEVICE_NAME,
): String {
    val sanitizedName = deviceName.orEmpty().trim().replace(" ", "--")
    return if (sanitizedName.isEmpty()) {
        "$profileId.dns.nextdns.io"
    } else {
        "$sanitizedName-$profileId.dns.nextdns.io"
    }
}

private fun <T> ApiResult<JsonObject>.asFailure(): ApiResult<T> = when (this) {
    is ApiResult.ServerFailure -> this
    is ApiResult.NetworkFailure -> this
    is ApiResult.SerializationFailure -> this
    is ApiResult.Success -> error("Success cannot be converted to a failure")
}

/**
 * The profile id inside a NextDNS Private DNS hostname: `abc123.dns.nextdns.io` or, with a device name,
 * `My--Phone-abc123.dns.nextdns.io` (the inverse of [nextDnsProfileHostname]; the device name encodes its spaces
 * as `--`, so the id is whatever follows the **last** `-`). `null` for a missing or blank hostname.
 */
fun nextDnsProfileIdFromHostname(hostname: String?): String? {
    val withoutSuffix = hostname?.trim()?.removeSuffix(".dns.nextdns.io")?.takeIf(String::isNotEmpty)
        ?: return null
    return withoutSuffix.substringAfterLast('-').takeIf(String::isNotEmpty)
}
