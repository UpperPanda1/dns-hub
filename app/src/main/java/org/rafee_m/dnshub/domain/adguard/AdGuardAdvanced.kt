package org.rafee_m.dnshub.domain.adguard

// The rules of an AdGuard server's Advanced page (plan 2026-12-25-adguard-advanced, Task 1). Pure Kotlin, no Android. Every
// limit was measured with real requests [live 2026-12-25, docs/API.md §3.5 "Advanced settings, measured"].

// --- how blocked domains are answered ---

/**
 * What a device hears when it asks for a blocked domain. AdGuard also has "show our block page", but not for a server.
 * It covers blocklists, user rules and blocked services; dangerous and adult sites always get AdGuard's own block page.
 */
enum class AdGuardBlockingAnswer { ZeroIp, Refused, NxDomain, CustomIp }

/** What the dialog would save. */
sealed interface AdGuardAnswerInput {
    /** [ipv4] and [ipv6] only with [AdGuardBlockingAnswer.CustomIp], and there `null` for a field left empty. */
    data class Valid(val answer: AdGuardBlockingAnswer, val ipv4: String?, val ipv6: String?) : AdGuardAnswerInput {
        override fun toString(): String = "Valid($answer)"
    }
    data class Invalid(val ipv4Wrong: Boolean, val ipv6Wrong: Boolean) : AdGuardAnswerInput
    data object AddressMissing : AdGuardAnswerInput
}

/**
 * Checks the chosen [answer] and what stands in the two address fields. AdGuard needs one address for a custom answer; a
 * request for the other kind then gets an empty answer. It refuses `""`, so an empty field is `null` here and is never sent.
 */
fun checkBlockingAnswer(answer: AdGuardBlockingAnswer, ipv4: String, ipv6: String): AdGuardAnswerInput {
    if (answer != AdGuardBlockingAnswer.CustomIp) return AdGuardAnswerInput.Valid(answer, null, null)
    val v4 = ipv4.trim().ifEmpty { null }
    val v6 = ipv6.trim().ifEmpty { null }
    if (v4 == null && v6 == null) return AdGuardAnswerInput.AddressMissing
    val ipv4Wrong = v4 != null && !isIpv4Strict(v4)
    val ipv6Wrong = v6 != null && !isIpv6Strict(v6)
    return if (ipv4Wrong || ipv6Wrong) AdGuardAnswerInput.Invalid(ipv4Wrong, ipv6Wrong) else AdGuardAnswerInput.Valid(answer, v4, v6)
}

// --- TTL ---

/** The longest time AdGuard lets a device keep a blocked answer: an hour. */
const val MAX_BLOCK_TTL_SECONDS = 3600

/** The seconds typed, or `null` when it isn't a whole number from 0 to [MAX_BLOCK_TTL_SECONDS]. AdGuard would store `1.5` as 1. */
fun parseBlockTtl(typed: String): Int? = typed.trim()
    .takeIf { text -> text.isNotEmpty() && text.all { it in '0'..'9' } }
    ?.toIntOrNull()
    ?.takeIf { it <= MAX_BLOCK_TTL_SECONDS }

// --- link generator ---

/** The kinds of encrypted DNS a link can use. */
enum class AdGuardLinkProtocol { DoT, DoH, DoQ }

/** A device type with its short form in a link, in the order of the Devices pages. */
enum class AdGuardLinkDeviceType(val code: String) {
    Android("adr"), Ios("ios"), Windows("win"), Mac("mac"), Linux("lnx"), Router("rtr"), SmartTv("stv"), GameConsole("gam"), Other("otr")
}

/** Why a device name can't stand in a link. */
enum class AdGuardLinkNameError { Characters, Hyphen, TooLong }

/** The link for what was typed, or why there is none. */
sealed interface AdGuardLinkInput {
    /** Nothing typed yet. */
    data object Empty : AdGuardLinkInput

    /** "Connect devices automatically" isn't known to be on; see [autoConnectLink]. */
    data object SwitchOff : AdGuardLinkInput

    /** @param hostname only for DNS-over-TLS: the name alone, as Android's Private DNS setting wants it. */
    data class Valid(val address: String, val hostname: String?) : AdGuardLinkInput {
        /** Whoever has the server's id can add devices to it: never in a log line. */
        override fun toString(): String = "Valid(****)"
    }
    data class Invalid(val error: AdGuardLinkNameError) : AdGuardLinkInput
}

/** 63 characters of a DNS label, less a type and a server id with their hyphens. AdGuard cuts off the rest. */
private const val MAX_LINK_NAME = 50

/**
 * The link with which a new device adds itself to server [serverId] at its first request
 * (https://adguard-dns.io/kb/private-dns/connect-devices/other-options/automatic-connection/).
 *
 * **Only when [autoConnect] is known to be on.** While the switch is off such a link still answers, but without any filtering
 * and without an error, so nobody would notice.
 *
 * A space is written `-` and a hyphen `--`. So a hyphen beside a space, or beside another one, couldn't be read back for
 * certain, and at the ends DNS doesn't allow one: such names are refused.
 */
fun autoConnectLink(
    autoConnect: Boolean?,
    protocol: AdGuardLinkProtocol,
    type: AdGuardLinkDeviceType,
    serverId: String,
    name: String,
): AdGuardLinkInput {
    if (autoConnect != true) return AdGuardLinkInput.SwitchOff
    val words = name.split(' ').filter(String::isNotEmpty)
    if (words.isEmpty()) return AdGuardLinkInput.Empty
    if (words.any { word -> word.any { !(it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-') } }) {
        return AdGuardLinkInput.Invalid(AdGuardLinkNameError.Characters)
    }
    if (words.any { it.startsWith('-') || it.endsWith('-') || "--" in it }) {
        return AdGuardLinkInput.Invalid(AdGuardLinkNameError.Hyphen)
    }
    val written = words.joinToString("-") { it.replace("-", "--") }
    if (written.length > MAX_LINK_NAME) return AdGuardLinkInput.Invalid(AdGuardLinkNameError.TooLong)
    val id = "${type.code}-$serverId-$written"
    val hostname = "$id.d.adguard-dns.com"
    return when (protocol) {
        AdGuardLinkProtocol.DoT -> AdGuardLinkInput.Valid("tls://$hostname", hostname)
        AdGuardLinkProtocol.DoH -> AdGuardLinkInput.Valid("https://d.adguard-dns.com/dns-query/$id", null)
        AdGuardLinkProtocol.DoQ -> AdGuardLinkInput.Valid("quic://$hostname", null)
    }
}

/**
 * Whether [privateDnsHost] is a link for automatic connection (`<type>-<serverId>-<name>.…`) and not a device's own address
 * (`<device id>.…`). The official API has no field that says how a device was added, but such a device keeps the link as its address.
 * AdGuard treats it differently: its type and server can't be changed, and it is deleted with its server [live 2026-12-25].
 */
fun isLinkHost(privateDnsHost: String?, serverId: String?): Boolean {
    if (privateDnsHost == null || serverId == null) return false
    return AdGuardLinkDeviceType.entries.any { privateDnsHost.startsWith("${it.code}-$serverId-", ignoreCase = true) }
}
