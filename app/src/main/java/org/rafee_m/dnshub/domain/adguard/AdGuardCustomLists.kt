package org.rafee_m.dnshub.domain.adguard

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

// Adding one of the account's own blocklists (plan 2026-12-27-adguard-custom-blocklists, Task 4). Pure Kotlin; measured live 2026-12-27 and
// 2026-12-28, docs/API.md §3.5.

const val ADGUARD_LIST_NAME_MAX = 128
const val ADGUARD_LIST_DESCRIPTION_MAX = 512

/** AdGuard's preview ends after so many characters, in the middle of a line. */
private const val PREVIEW_LENGTH = 512

/**
 * What keeps a list from being added.
 *
 * @param atAddress it concerns the address, so it is said there.
 */
enum class AdGuardListProblem(val atAddress: Boolean = false) {
    /** Not a web address. */
    NotWeb(true),

    /** `https://name:password@…`: a login belongs into its own fields, or it would be shown with the address. */
    HasLogin(true),

    /** AdGuard takes no address with `?…` or `#…`. */
    HasQuery(true),
    AlreadyAdded(true),

    /** There is no such host. */
    NotFound(true),

    /** AdGuard may not read it: the login is wrong or missing, the address is a private one, **or there is no such page**. AdGuard doesn't say which. */
    NoAccess(true),

    /** A web page or a picture, not a text. */
    NotText,

    /** Empty, or without a single rule. */
    NoRules,
    TooLarge,

    /** The account has as many lists as AdGuard allows (100). */
    TooMany,
    NoAnswer,
    Unknown,
}

/** The first check of a typed address, before anything is sent; `null` when there is nothing against it. [existing] as AdGuard shows them. */
fun listAddressProblem(typed: String, existing: List<String>): AdGuardListProblem? {
    val text = typed.trim()
    // OkHttp would quietly write a space as %20.
    if (text.any(Char::isWhitespace)) return AdGuardListProblem.NotWeb
    val url = text.toHttpUrlOrNull() ?: return AdGuardListProblem.NotWeb
    return when {
        url.username.isNotEmpty() || url.password.isNotEmpty() -> AdGuardListProblem.HasLogin
        url.query != null || url.fragment != null -> AdGuardListProblem.HasQuery
        existing.any { sameListAddress(it, url) } -> AdGuardListProblem.AlreadyAdded
        else -> null
    }
}

/** Whether AdGuard's [stored] address is [typed]. A login in it comes back as three asterisks before the host. */
fun sameListAddress(stored: String, typed: String): Boolean = typed.trim().toHttpUrlOrNull()?.let { sameListAddress(stored, it) } == true

private fun sameListAddress(stored: String, url: HttpUrl) = stored.replaceFirst("://***@", "://").toHttpUrlOrNull() == url

/**
 * Where AdGuard fetches a list, and the login for that. It goes to AdGuard and is then forgotten; nothing prints it.
 *
 * @param user [password] `null` when the list needs no login.
 */
class AdGuardListSource(val url: String, val user: String? = null, val password: String? = null) {
    override fun toString(): String = "AdGuardListSource(****)"
}

/** The beginning of a list, as AdGuard read it; [problem] says why it can't be added. */
data class AdGuardListPreview(val start: String, val problem: AdGuardListProblem? = null) {
    /** Whether [start] is all there is. */
    val complete: Boolean get() = start.length < PREVIEW_LENGTH
}
