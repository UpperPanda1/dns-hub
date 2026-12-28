package org.rafee_m.dnshub.domain.adguard

import kotlin.math.abs
import kotlin.math.roundToInt

// What Home says about an AdGuard account (plan 2026-12-24-adguard-home, Task 2; measured live, docs/API.md §3.3 "Home, measured").

/** Whether AdGuard filters this phone's requests, in the order in which it has to be put right. */
enum class AdGuardPhoneStatus {
    /** The phone's Private DNS is set to something else: a public server, NextDNS, another hostname. */
    OtherProvider,
    PrivateDnsOff,

    /** Set to an AdGuard device this account doesn't list: removed, or of another account. */
    UnknownDevice,

    /**
     * Its device accepts only DNS-over-HTTPS with a password ("Deny other protocols"), which Android's Private DNS can't send: AdGuard
     * doesn't recognise this phone, so none of the switches below counts for it.
     */
    DohPasswordOnly,

    /** AdGuard's switch for the whole account; it overrides every server and device. */
    AccountOff,
    DeviceOff,
    ServerOff,

    /** All three switches are on, but its server filters nothing: Blocklists, Security, Parental control and User rules are off or empty. */
    NothingOn,

    /** Private DNS and all three switches are on. */
    Protected,

    /** The phone uses the account, but at least one switch couldn't be read: said without a promise. */
    Connected,
    ;

    /** AdGuard certainly blocks nothing for this phone although its Private DNS is on. */
    val blocksNothing: Boolean get() = this == DohPasswordOnly || this == AccountOff || this == DeviceOff || this == ServerOff || this == NothingOn
}

/**
 * Decides [AdGuardPhoneStatus]. The three switches are `null` when they aren't known, which is neither on nor off: an API key can't
 * read the account's switch, and the official API goes on calling servers and devices "enabled" while it is off.
 *
 * @param use whether the phone's setting names one of this account's devices ([AdGuardPhoneDeviceUse.OtherDevice] and
 *   [AdGuardPhoneDeviceUse.ThisDevice] both do).
 * @param privateDnsOn Android uses that setting right now.
 * @param serverOn the switch of the server that device belongs to.
 * @param serverFiltersNothing that server's pages are all off or empty; `null` when nobody knows, and then nothing is promised.
 * @param dohPasswordOnly that device recognises only its DoH address with a password; `null` when AdGuard didn't say.
 */
fun adGuardPhoneStatus(
    use: AdGuardPhoneDeviceUse,
    privateDnsOn: Boolean,
    accountOn: Boolean?,
    serverOn: Boolean?,
    deviceOn: Boolean?,
    dohPasswordOnly: Boolean?,
    serverFiltersNothing: Boolean?,
): AdGuardPhoneStatus = when {
    use == AdGuardPhoneDeviceUse.NotAdGuard -> AdGuardPhoneStatus.OtherProvider
    !privateDnsOn -> AdGuardPhoneStatus.PrivateDnsOff
    use == AdGuardPhoneDeviceUse.UnknownDevice -> AdGuardPhoneStatus.UnknownDevice
    dohPasswordOnly == true -> AdGuardPhoneStatus.DohPasswordOnly
    accountOn == false -> AdGuardPhoneStatus.AccountOff
    deviceOn == false -> AdGuardPhoneStatus.DeviceOff
    serverOn == false -> AdGuardPhoneStatus.ServerOff
    serverFiltersNothing == true -> AdGuardPhoneStatus.NothingOn
    serverFiltersNothing == false && accountOn == true && serverOn == true && deviceOn == true && dohPasswordOnly == false -> AdGuardPhoneStatus.Protected
    else -> AdGuardPhoneStatus.Connected
}

/** Requests of one server or device in the period on screen. */
data class AdGuardCounts(val requests: Long, val blocked: Long) {
    operator fun plus(other: AdGuardCounts) = AdGuardCounts(requests + other.requests, blocked + other.blocked)
}

/**
 * The whole account's numbers.
 *
 * @param stats only the period and the requests over time.
 * @param companies how many companies were asked; it can't be added up from the points, where one company counts many times.
 * @param blockedBefore [companiesBefore] the same numbers of the period before. Only the website's call has these three.
 */
data class AdGuardHomeTotals(
    val stats: AdGuardStats,
    val companies: Long? = null,
    val blockedBefore: Long? = null,
    val companiesBefore: Long? = null,
)

/**
 * The change in percent, with its sign, as the website counts it; `null` where it shows none: nothing before, nothing now, no
 * change. Unlike the website, less than half a percent is no change either (it writes "+ 0 %").
 */
fun changePercent(before: Long?, now: Long): Int? {
    if (before == null || before <= 0 || now <= 0) return null
    val size = (abs(now - before) * 100.0 / before).roundToInt()
    return (if (now < before) -size else size).takeIf { it != 0 }
}
