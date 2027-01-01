package org.rafee_m.dnshub.domain.adguard

// The profile for iPhone, iPad, Mac and Apple TV with its options, AdGuard's "Profile constructor" (plan 2027-01-01-profile-options-and-start, Task W3).

enum class AdGuardProfileProtocol { Https, Tls }

/** The two lists of exceptions. */
enum class AdGuardProfileList { Wifi, Domains }

/**
 * What the profile says.
 *
 * @param wifi the networks in which the device doesn't use AdGuard DNS at all.
 * @param domains the sites, with everything below them, that are asked of the network's own DNS servers.
 */
data class AdGuardAppleProfile(
    val protocol: AdGuardProfileProtocol = AdGuardProfileProtocol.Https,
    val wifi: List<String> = emptyList(),
    val domains: List<String> = emptyList(),
) {
    fun entries(list: AdGuardProfileList): List<String> = when (list) {
        AdGuardProfileList.Wifi -> wifi
        AdGuardProfileList.Domains -> domains
    }

    fun with(list: AdGuardProfileList, entries: List<String>): AdGuardAppleProfile = when (list) {
        AdGuardProfileList.Wifi -> copy(wifi = entries)
        AdGuardProfileList.Domains -> copy(domains = entries)
    }

    /** The name of a home's Wi-Fi is personal. */
    override fun toString(): String = "AdGuardAppleProfile($protocol, ${wifi.size} wifi, ${domains.size} domains)"
}

enum class AdGuardProfileEntryError { Empty, TooLong, Taken, NotDomain }

sealed interface AdGuardProfileAdded {
    /** The whole list with what was added. */
    data class All(val entries: List<String>) : AdGuardProfileAdded

    /** @param entry the one that is wrong, where several were typed. */
    data class Refused(val error: AdGuardProfileEntryError, val entry: String? = null) : AdGuardProfileAdded
}

/** A Wi-Fi name has at most 32 bytes (IEEE 802.11, "SSID element"). */
private const val SSID_BYTES = 32

private val SEPARATORS = Regex("[\\s,;]+")

/**
 * [have] with what was [typed]. The app has to check, for AdGuard doesn't: it writes an empty name, `not a domain` and `münchen.de` into the profile as they
 * are, and the exception then never applies [live 2027-01-01].
 *
 * A Wi-Fi name is one entry, whatever is in it: it may hold commas and spaces. (The website splits at commas, so such a network can't be entered there.)
 */
fun addProfileEntries(list: AdGuardProfileList, typed: String, have: List<String>): AdGuardProfileAdded = when (list) {
    AdGuardProfileList.Wifi -> {
        val name = typed.trim()
        when {
            name.isEmpty() -> AdGuardProfileAdded.Refused(AdGuardProfileEntryError.Empty)
            name.encodeToByteArray().size > SSID_BYTES -> AdGuardProfileAdded.Refused(AdGuardProfileEntryError.TooLong)
            name in have -> AdGuardProfileAdded.Refused(AdGuardProfileEntryError.Taken)
            else -> AdGuardProfileAdded.All(have + name)
        }
    }
    AdGuardProfileList.Domains -> {
        val words = typed.split(SEPARATORS).filter(String::isNotEmpty)
        // "*.example.com" is less than "example.com", which covers what is below it too.
        val domains = words.map { word -> word to checkableDomain(word.removePrefix("*.")) }
        val wrong = domains.firstOrNull { it.second == null }
        val new = domains.mapNotNull { it.second }.distinct() - have.toSet()
        when {
            words.isEmpty() -> AdGuardProfileAdded.Refused(AdGuardProfileEntryError.Empty)
            wrong != null -> AdGuardProfileAdded.Refused(AdGuardProfileEntryError.NotDomain, wrong.first)
            new.isEmpty() -> AdGuardProfileAdded.Refused(AdGuardProfileEntryError.Taken)
            else -> AdGuardProfileAdded.All(have + new)
        }
    }
}

private val PROFILE_PATH = Regex("/public_api/v1/settings/[A-Za-z0-9-]+/(do[ht])_mobileconfig\\.xml")

/**
 * The whole address of a profile AdGuard has put on its server, from the [path] it answered; `null` when that isn't exactly the kind of address expected. The
 * user sends it to somebody's iPhone: it must lead to AdGuard and nowhere else.
 */
fun appleProfileLink(path: String?, protocol: AdGuardProfileProtocol): String? {
    val kind = path?.let(PROFILE_PATH::matchEntire)?.groupValues?.get(1) ?: return null
    return "https://api.adguard-dns.io$path".takeIf { kind == if (protocol == AdGuardProfileProtocol.Https) "doh" else "dot" }
}
