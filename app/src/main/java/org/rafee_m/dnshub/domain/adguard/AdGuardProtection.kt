package org.rafee_m.dnshub.domain.adguard

// AdGuard's three protection switches as things the user can change (plan 2026-12-24-adguard-home-switches, Task 1; measured live,
// docs/API.md §3.3 "Protection switches, measured"). What they mean for this phone is in AdGuardHome.kt.

/** One of AdGuard's protection switches. */
sealed interface AdGuardProtectionTarget {
    /** The whole account's, which overrides every server and device. */
    data object Account : AdGuardProtectionTarget
    data class Server(val id: String) : AdGuardProtectionTarget
    data class Device(val id: String) : AdGuardProtectionTarget
}

data class AdGuardProtectionChange(val target: AdGuardProtectionTarget, val on: Boolean)

/**
 * What is known about a switch after a change was sent; `null` when nothing can be said.
 *
 * AdGuard's answer to a change proves little: it says 200 to a change that does nothing, and an error doesn't mean that nothing
 * happened. So the switch is read again and that wins. Without a second read only the careful half may be said: "off" if it was off or
 * probably is now, "on" never, because someone would rely on it.
 *
 * @param before what was known before the change.
 * @param accepted AdGuard answered the change with success.
 * @param reread the switch read again; `null` when that failed.
 */
fun protectionAfterChange(before: Boolean?, wanted: Boolean, accepted: Boolean, reread: Boolean?): Boolean? {
    if (reread != null) return reread
    return if (before == false || (accepted && !wanted)) false else null
}

/** What Home says about one server. */
enum class AdGuardServerProtection {
    On,

    /** Its own switch is on; whether the account's is, isn't known (always with an API key). Said without a promise. */
    OnHere,
    Off,

    /** Its switch is on, but the account's requests of this month are used up. */
    RequestsUsedUp,

    /** Its switch is on, but every page that filters is off or empty. */
    NothingOn,

    /** The account's switch is off, so the server's own doesn't matter. */
    AccountOff,
}

/**
 * Both switches are `null` when they aren't known; without the server's own one there is nothing to say.
 *
 * @param filtersNothing `null` when nobody knows: the server is on, without a promise.
 * @param requestLimit the account's month; `null` likewise.
 */
fun adGuardServerProtection(
    accountOn: Boolean?,
    serverOn: Boolean?,
    filtersNothing: Boolean?,
    requestLimit: AdGuardRequestLimit?,
): AdGuardServerProtection? = when {
    serverOn == null -> null
    accountOn == false -> AdGuardServerProtection.AccountOff
    !serverOn -> AdGuardServerProtection.Off
    requestLimit == AdGuardRequestLimit.UsedUp -> AdGuardServerProtection.RequestsUsedUp
    filtersNothing == true -> AdGuardServerProtection.NothingOn
    accountOn == true && filtersNothing == false && requestLimit != null -> AdGuardServerProtection.On
    else -> AdGuardServerProtection.OnHere
}
