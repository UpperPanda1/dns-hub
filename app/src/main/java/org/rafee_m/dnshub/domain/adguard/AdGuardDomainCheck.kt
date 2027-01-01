package org.rafee_m.dnshub.domain.adguard

import java.time.LocalDate
import java.util.Locale
import org.rafee_m.dnshub.domain.ApiResult

// "Check a domain" (plan 2026-12-27-adguard-check-domain): what is asked, what AdGuard's answer means and where that is changed. The
// words are the log's (AdGuardLogResult, AdGuardLogSource), so a check and a row in Logs can't name the same block differently.

/**
 * What a server does with one name for one device.
 *
 * @param source who decided it; `null` when nothing did, or for a reason AdGuard added later.
 * @param blocklistId [rule] [serviceId] [categoryId] what [source] refers to, when AdGuard says it.
 */
data class AdGuardDomainCheck(
    val result: AdGuardLogResult,
    val source: AdGuardLogSource? = null,
    val blocklistId: String? = null,
    val rule: String? = null,
    val serviceId: String? = null,
    val categoryId: String? = null,
) {
    /** The rule names the site, and which site somebody looked up is personal data: never in a log line or crash report. */
    override fun toString(): String = "AdGuardDomainCheck(result=$result, source=$source)"
}

private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")
private val PORT = Regex(":[0-9]+$")

/**
 * The name to ask about, from what the user typed or pasted; `null` when there is none in it.
 *
 * A whole address is fine, only its name is used. The app has to be careful here because AdGuard isn't: to a name with a space in front,
 * to `a b` and to nothing at all it answers "nothing blocks it" [live 2026-12-27], which would be a wrong answer and no error.
 */
fun checkableDomain(typed: String): String? {
    val host = typed.trim()
        .replaceFirst(SCHEME, "")
        .takeWhile { it != '/' && it != '?' && it != '#' }
        .substringAfterLast('@')
        .replaceFirst(PORT, "")
        .removeSuffix(".")
        .lowercase(Locale.ROOT)
    val name = adGuardAsciiDomain(host) ?: return null
    // A single word (`com`, `localhost`) is a well-formed name, but no site.
    return name.takeIf { '.' in it && isDomain(it) }
}

/** The three switches a device's filtering hangs on; `null` = not known. */
data class AdGuardProtectionState(val account: Boolean?, val server: Boolean?, val device: Boolean?)

enum class AdGuardProtectionPart { Account, Server, Device }

/** What the page says. */
sealed interface AdGuardDomainVerdict {
    /**
     * AdGuard's answer as it is.
     *
     * @param protectionUnknown nothing blocks the name, but one of the three switches couldn't be read: it may be off, and that be the reason.
     */
    data class Answer(val check: AdGuardDomainCheck, val protectionUnknown: Boolean = false) : AdGuardDomainVerdict

    /** Nothing blocks the name, but only because protection is off for [offFor]: "not blocked" alone would mislead. */
    data class NothingFiltered(val offFor: AdGuardProtectionPart) : AdGuardDomainVerdict

    /** The month's requests are used up: until [until] nothing is filtered, whatever AdGuard's check says about the rules. */
    data class RequestsUsedUp(val until: LocalDate) : AdGuardDomainVerdict

    /** Access settings refuse the name: the device gets an error, and neither the log nor a statistic knows about it. */
    data object RefusedByAccess : AdGuardDomainVerdict

    /** Access settings refuse (nearly) every client, and with them the request of AdGuard's own check: it can't say anything about the name. */
    data object ClientsRefused : AdGuardDomainVerdict
}

/** Whether AdGuard's [result] can only be understood together with the server's settings and the switches. */
fun needsSettings(result: ApiResult<AdGuardDomainCheck>): Boolean = when (result) {
    is ApiResult.Success -> result.value.result == AdGuardLogResult.Processed
    is ApiResult.ServerFailure -> result.status == ACCESS_STATUS
    is ApiResult.NetworkFailure, is ApiResult.SerializationFailure -> false
}

/**
 * What AdGuard answers when Access settings stand in the way of its own check, but only after 30 seconds [live 2026-12-27]. The app has
 * given up by then (15 seconds), so it looks at the settings itself when an answer takes long; this is for the day AdGuard gets faster.
 */
private const val ACCESS_STATUS = 503

/** Whether Access settings explain why there is no answer about [domain]; `null` when they don't, or couldn't be read. */
fun adGuardAccessVerdict(access: AdGuardAccessState?, domain: String): AdGuardDomainVerdict? = when {
    access == null || !access.enabled -> null
    // First, for it holds for every client, allowed ones too.
    accessRefuses(access, domain) -> AdGuardDomainVerdict.RefusedByAccess
    refusesNearlyEverybody(access) -> AdGuardDomainVerdict.ClientsRefused
    else -> null
}

/**
 * What [result] means for [domain]; `null` when it isn't an answer (offline, the device is gone, AdGuard has a problem).
 *
 * @param access `null` when it couldn't be read. Then an error stays an error: only a name that is on the list is called refused.
 */
fun adGuardDomainVerdict(
    result: ApiResult<AdGuardDomainCheck>,
    domain: String,
    access: AdGuardAccessState?,
    protection: AdGuardProtectionState,
): AdGuardDomainVerdict? = when (result) {
    is ApiResult.Success -> {
        // The account's switch rules over the server's, the server's over the device's: the first one that is off is the one to tell.
        val off = when {
            protection.account == false -> AdGuardProtectionPart.Account
            protection.server == false -> AdGuardProtectionPart.Server
            protection.device == false -> AdGuardProtectionPart.Device
            else -> null
        }
        if (off != null && result.value.result == AdGuardLogResult.Processed) {
            AdGuardDomainVerdict.NothingFiltered(off)
        } else {
            val switches = listOf(protection.account, protection.server, protection.device)
            AdGuardDomainVerdict.Answer(result.value, result.value.result == AdGuardLogResult.Processed && null in switches)
        }
    }
    is ApiResult.ServerFailure -> if (result.status == ACCESS_STATUS) adGuardAccessVerdict(access, domain) else null
    is ApiResult.NetworkFailure, is ApiResult.SerializationFailure -> null
}

/** What is left of a verdict in this [month]. What Access refuses stays refused: that isn't filtering. */
fun AdGuardDomainVerdict.inMonth(month: AdGuardMonth?): AdGuardDomainVerdict {
    val until = month?.usedUpUntil ?: return this
    return when (this) {
        is AdGuardDomainVerdict.Answer, is AdGuardDomainVerdict.NothingFiltered, is AdGuardDomainVerdict.RequestsUsedUp -> AdGuardDomainVerdict.RequestsUsedUp(until)
        AdGuardDomainVerdict.RefusedByAccess, AdGuardDomainVerdict.ClientsRefused -> this
    }
}

/** The place in the app where what a check found is set. */
sealed interface AdGuardCheckWay {
    data object UserRules : AdGuardCheckWay
    data object Blocklists : AdGuardCheckWay
    data object Services : AdGuardCheckWay
    data class Category(val id: String) : AdGuardCheckWay
    data object Security : AdGuardCheckWay
    data object Parental : AdGuardCheckWay
    data object Access : AdGuardCheckWay

    /** The switches of the account and of the servers. */
    data object Home : AdGuardCheckWay
    data class Device(val id: String) : AdGuardCheckWay
}

/** Where [verdict] is changed; `null` when nothing decided it. */
fun adGuardCheckWay(verdict: AdGuardDomainVerdict, deviceId: String): AdGuardCheckWay? = when (verdict) {
    AdGuardDomainVerdict.RefusedByAccess, AdGuardDomainVerdict.ClientsRefused -> AdGuardCheckWay.Access
    is AdGuardDomainVerdict.RequestsUsedUp -> null
    is AdGuardDomainVerdict.NothingFiltered -> when (verdict.offFor) {
        AdGuardProtectionPart.Account, AdGuardProtectionPart.Server -> AdGuardCheckWay.Home
        AdGuardProtectionPart.Device -> AdGuardCheckWay.Device(deviceId)
    }
    is AdGuardDomainVerdict.Answer -> when (verdict.check.source) {
        null -> null
        AdGuardLogSource.UserRule -> AdGuardCheckWay.UserRules
        AdGuardLogSource.Blocklist -> AdGuardCheckWay.Blocklists
        AdGuardLogSource.Service -> AdGuardCheckWay.Services
        AdGuardLogSource.Category -> verdict.check.categoryId?.let { AdGuardCheckWay.Category(it) } ?: AdGuardCheckWay.Parental
        AdGuardLogSource.Security, AdGuardLogSource.NewDomain, AdGuardLogSource.Typosquatting, AdGuardLogSource.Homoglyph,
        -> AdGuardCheckWay.Security
        AdGuardLogSource.Adult, AdGuardLogSource.SafeSearch, AdGuardLogSource.YouTube, AdGuardLogSource.Schedule,
        -> AdGuardCheckWay.Parental
    }
}
