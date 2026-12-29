package org.rafee_m.dnshub.domain.adguard

/** What can be cleared; the other one stays. */
enum class AdGuardClearWhat { Logs, Statistics }

/** Whose. */
sealed interface AdGuardClearScope {
    data class Device(val id: String, val name: String) : AdGuardClearScope
    data class Server(val id: String, val name: String) : AdGuardClearScope

    /** All servers and devices. */
    data object Account : AdGuardClearScope
}

/** The official API clears only the log of the whole account; everything else is one of the website's own calls, which refuse API keys. */
fun canClear(scope: AdGuardClearScope, what: AdGuardClearWhat, website: Boolean): Boolean =
    website || (scope == AdGuardClearScope.Account && what == AdGuardClearWhat.Logs)

/**
 * What "Clear logs" on the Logs tab is about: the one server whose requests are shown, else the whole account.
 *
 * @param current the server being configured, which the tab shows without a choice.
 */
fun logsShownScope(servers: AdGuardLogServers, current: AdGuardClearScope.Server, website: Boolean): AdGuardClearScope {
    val one = when (servers) {
        AdGuardLogServers.Current -> current
        AdGuardLogServers.All -> null
        is AdGuardLogServers.Some -> servers.names.entries.singleOrNull()?.let { (id, name) -> AdGuardClearScope.Server(id, name) }
    }
    return one?.takeIf { website } ?: AdGuardClearScope.Account
}
