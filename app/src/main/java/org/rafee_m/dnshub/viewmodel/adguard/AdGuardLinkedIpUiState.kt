package org.rafee_m.dnshub.viewmodel.adguard

import org.rafee_m.dnshub.data.adguard.device.AdGuardDdns
import org.rafee_m.dnshub.data.adguard.device.AdGuardIpLink
import org.rafee_m.dnshub.data.adguard.device.AdGuardLinkedDevice
import org.rafee_m.dnshub.data.adguard.device.connection
import org.rafee_m.dnshub.data.adguard.device.ddnsName
import org.rafee_m.dnshub.data.adguard.device.linkHere
import org.rafee_m.dnshub.data.adguard.device.linkedDevice
import org.rafee_m.dnshub.data.adguard.device.removeDdnsOf
import org.rafee_m.dnshub.data.adguard.device.setDdns
import org.rafee_m.dnshub.data.adguard.device.unlinkIpOf
import org.rafee_m.dnshub.data.adguard.device.updateDdnsOf
import org.rafee_m.dnshub.data.network.ApiClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardAddressUse
import org.rafee_m.dnshub.domain.adguard.AdGuardConnection
import org.rafee_m.dnshub.domain.adguard.AdGuardLinkDoubts

// What the page "Linked IPv4 address" knows, asks and does (AdGuardLinkedIpViewModel); plan 2026-12-31-adguard-linked-ip, Tasks 2 and 3.

/** The calls behind it. Those with an [AdGuardIpLink] go to the other host, without the account's credential. */
interface AdGuardLinkedIpCalls {
    suspend fun device(account: AccountId, deviceId: String): ApiResult<AdGuardLinkedDevice>
    suspend fun ddns(account: AccountId, ddnsId: Long): ApiResult<AdGuardDdns?>
    suspend fun connection(link: AdGuardIpLink): ApiResult<AdGuardConnection>
    suspend fun link(link: AdGuardIpLink): ApiResult<Unit>
    suspend fun unlink(account: AccountId, deviceId: String): ApiResult<Unit>
    suspend fun setDdns(link: AdGuardIpLink, name: String): ApiResult<Unit>
    suspend fun updateDdns(account: AccountId, deviceId: String): ApiResult<Unit>
    suspend fun removeDdns(account: AccountId, deviceId: String): ApiResult<Unit>
}

/** What is under way; one at a time. */
enum class AdGuardLinkAction { Link, Unlink, SetDdns, UpdateDdns, RemoveDdns }

/** Asked before something is sent. */
sealed interface AdGuardLinkQuestion {
    /** @param address the one this phone had when the app looked. */
    data class Link(val address: String, val doubts: AdGuardLinkDoubts) : AdGuardLinkQuestion

    /** @param ddnsName goes too; `null` = there is none, or its name couldn't be read ([hasDdns]). */
    data class Unlink(val hasDdns: Boolean, val ddnsName: String?) : AdGuardLinkQuestion
    data object RemoveDdns : AdGuardLinkQuestion
}

enum class AdGuardDdnsError {
    /** Not a host name, or an IP address. */
    Invalid,

    /** AdGuard finds no address for it, or not the one of this connection. */
    Refused,
    Offline,
    TooManyRequests,
    Unknown,
}

/**
 * The dialog for the DDNS name.
 *
 * @param doubts what the user should know before the next "Save" sends the name; setting it links this connection's address at once.
 */
data class AdGuardDdnsForm(
    val text: String,
    val error: AdGuardDdnsError? = null,
    val doubts: AdGuardLinkDoubts? = null,
    val submitting: Boolean = false,
)

sealed interface AdGuardLinkNotice {
    data class Linked(val address: String) : AdGuardLinkNotice
    data object Unlinked : AdGuardLinkNotice
    data class DdnsSet(val name: String) : AdGuardLinkNotice
    data object DdnsUpdated : AdGuardLinkNotice

    /** AdGuard looked the name up and couldn't link what it found. */
    data object DdnsNotUpdated : AdGuardLinkNotice
    data object DdnsRemoved : AdGuardLinkNotice

    /** The name was refused when its dialog was gone already. */
    data object DdnsRefused : AdGuardLinkNotice

    /** Sent and accepted, but what became of it couldn't be read. */
    data object NotConfirmed : AdGuardLinkNotice

    /** AdGuard refused to link the address. */
    data object Refused : AdGuardLinkNotice
    data class Failed(val error: AdGuardSettingWriteError) : AdGuardLinkNotice
}

/** What the card at the top says. */
sealed interface AdGuardLinkStatus {
    /** AdGuard gave no link for this device, or one the app doesn't know. */
    data object NoLink : AdGuardLinkStatus

    /** The address of this connection couldn't be found out, or AdGuard's answer is one this version doesn't know. */
    data class AddressUnknown(val linked: String?) : AdGuardLinkStatus

    /** The address of this connection is linked to this device. */
    data class LinkedHere(val address: String) : AdGuardLinkStatus

    /** @param linked another address, linked to this device; `null` = none. */
    data class CanLink(val address: String, val linked: String?) : AdGuardLinkStatus
    data class OtherAccount(val address: String, val linked: String?) : AdGuardLinkStatus
    data class NotHome(val address: String, val linked: String?) : AdGuardLinkStatus
}

/**
 * @param device AdGuard's last answer; `null` until there is one, and again when nobody knows what became of a change.
 * @param connection where this phone is now; `null` when it couldn't be found out.
 * @param ddns the device's name; `null` also when [AdGuardLinkedDevice.ddnsId] says there is one but it couldn't be read.
 */
data class AdGuardLinkedIpUiState(
    val account: Account? = null,
    val device: AdGuardLinkedDevice? = null,
    val connection: AdGuardConnection? = null,
    val ddns: AdGuardDdns? = null,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: AdGuardLoadError? = null,
    val gone: Boolean = false,
    val working: AdGuardLinkAction? = null,
    val question: AdGuardLinkQuestion? = null,
    val ddnsForm: AdGuardDdnsForm? = null,
    val notice: AdGuardLinkNotice? = null,
) {
    val status: AdGuardLinkStatus?
        get() {
            val device = device ?: return null
            val linked = device.address
            if (device.link == null) return AdGuardLinkStatus.NoLink
            val here = connection ?: return AdGuardLinkStatus.AddressUnknown(linked)
            return when (here.use) {
                AdGuardAddressUse.ThisDevice -> AdGuardLinkStatus.LinkedHere(here.address)
                AdGuardAddressUse.Free, is AdGuardAddressUse.OtherDevice -> AdGuardLinkStatus.CanLink(here.address, linked)
                AdGuardAddressUse.OtherAccount -> AdGuardLinkStatus.OtherAccount(here.address, linked)
                AdGuardAddressUse.NotHome -> AdGuardLinkStatus.NotHome(here.address, linked)
                AdGuardAddressUse.Unknown -> AdGuardLinkStatus.AddressUnknown(linked)
            }
        }

    /** "Deny other protocols" is on: what uses the linked address isn't recognized. Unknown is asked about before linking, but not claimed here. */
    val closed: Boolean get() = device?.dohPasswordOnly == true
}

internal fun productionLinkedIpCalls(): AdGuardLinkedIpCalls = object : AdGuardLinkedIpCalls {
    private fun web(account: AccountId) = ApiClient.adGuardWebApiFor(account)

    override suspend fun device(account: AccountId, deviceId: String) = web(account).linkedDevice(deviceId)
    override suspend fun ddns(account: AccountId, ddnsId: Long) = web(account).ddnsName(ddnsId)
    override suspend fun connection(link: AdGuardIpLink) = ApiClient.adGuardLinkIpApi.connection(link)
    override suspend fun link(link: AdGuardIpLink) = ApiClient.adGuardLinkIpApi.linkHere(link)
    override suspend fun unlink(account: AccountId, deviceId: String) = web(account).unlinkIpOf(deviceId)
    override suspend fun setDdns(link: AdGuardIpLink, name: String) = ApiClient.adGuardLinkIpApi.setDdns(link, name)
    override suspend fun updateDdns(account: AccountId, deviceId: String) = web(account).updateDdnsOf(deviceId)
    override suspend fun removeDdns(account: AccountId, deviceId: String) = web(account).removeDdnsOf(deviceId)
}
