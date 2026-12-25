package org.rafee_m.dnshub.domain.adguard

// The rules of the Servers page (plan 2026-12-25-adguard-servers, Task 2). Pure functions: they know nothing of Android or the network.

/**
 * A typed name as it is sent: a pasted line break or tab becomes a space, the ends are trimmed. AdGuard keeps a line break inside a
 * name, and stores a tab alone as an empty one [live 2026-12-25].
 */
fun cleanAdGuardName(typed: String): String = typed.map { if (it.isISOControl()) ' ' else it }.joinToString("").trim()

/** @param host its Private DNS hostname, `null` when AdGuard sent none. */
data class AdGuardServerDevice(val name: String, val host: String?, val serverId: String?) {
    override fun toString(): String = "AdGuardServerDevice(serverId=$serverId)"
}

/** What deleting a server means for this phone. */
enum class AdGuardPhoneFate {
    /** It uses no device of that server. */
    NotHere,

    /** Its device moves along and keeps its address. */
    Moves,

    /** Its device goes with the server: the phone stays online, without any filtering. */
    Lost,
}

/** What deleting a server does to its devices, by name. */
data class AdGuardServerDeletion(val moved: List<String>, val lost: List<String>, val phone: AdGuardPhoneFate) {
    override fun toString(): String = "AdGuardServerDeletion(${moved.size}, ${lost.size}, $phone)"
}

/**
 * What deleting [serverId] does. AdGuard's documentation and website say that all devices move to another server. Those that added
 * themselves with a link don't: they are deleted, and their link goes on answering **without any filtering and without an error**
 * [live 2026-12-25, six of six]. That is what a user has to know before.
 *
 * @param devices of any server.
 * @param phoneHost the hostname this phone uses for Private DNS, `null` when it isn't set to an AdGuard device.
 */
fun serverDeletion(serverId: String, devices: List<AdGuardServerDevice>, phoneHost: String?): AdGuardServerDeletion {
    val (lost, moved) = devices.filter { it.serverId == serverId }.partition { isLinkHost(it.host, serverId) }
    return AdGuardServerDeletion(
        moved = moved.map { it.name },
        lost = lost.map { it.name },
        phone = when {
            isLinkHost(phoneHost, serverId) -> AdGuardPhoneFate.Lost
            phoneHost != null && moved.any { it.host.equals(phoneHost, ignoreCase = true) } -> AdGuardPhoneFate.Moves
            else -> AdGuardPhoneFate.NotHere
        },
    )
}

/** The server being configured, as the app remembers it. */
data class AdGuardChosen(val id: String, val name: String?)

data class AdGuardServerName(val id: String, val name: String, val isDefault: Boolean)

/** What a freshly read list says about the server being configured. */
sealed interface AdGuardChosenServer {
    data object Keep : AdGuardChosenServer
    data class Renamed(val name: String) : AdGuardChosenServer

    /** Deleted here, on the website or on another phone; the default server always exists. */
    data class Gone(val fallbackId: String, val fallbackName: String) : AdGuardChosenServer
}

/**
 * Compares the server being configured with a list just read.
 *
 * A list takes a moment to arrive. If the user chose, created or renamed a server meanwhile, the list may be from before that, and
 * "not in the list" doesn't mean "deleted". So it counts only when the choice is the same [atStart] of the read and [now].
 */
fun chosenServerAfter(atStart: AdGuardChosen?, now: AdGuardChosen?, servers: List<AdGuardServerName>): AdGuardChosenServer {
    if (now == null || now != atStart) return AdGuardChosenServer.Keep
    val found = servers.firstOrNull { it.id == now.id }
    val default = servers.firstOrNull { it.isDefault }
    return when {
        found != null -> if (found.name == now.name) AdGuardChosenServer.Keep else AdGuardChosenServer.Renamed(found.name)
        default != null -> AdGuardChosenServer.Gone(default.id, default.name)
        else -> AdGuardChosenServer.Keep
    }
}
