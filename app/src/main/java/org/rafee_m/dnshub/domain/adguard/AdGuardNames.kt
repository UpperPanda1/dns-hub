package org.rafee_m.dnshub.domain.adguard

/** Why a name for a device or a server was refused before asking AdGuard (1–64 characters, docs/API.md §3.3 and §3.5). */
enum class AdGuardNameError { Required, TooLong }

const val ADGUARD_NAME_MAX_LENGTH = 64

/**
 * Checks a name the way AdGuard's API documents it: 1–64 characters, after leading and trailing spaces are trimmed (the name sent is
 * the trimmed one). Counted in UTF-16 units, as AdGuard does (33 emoji are refused, live 2026-12-25); AdGuard's own answer (400) still
 * covers anything else it refuses.
 */
fun adGuardNameError(name: String): AdGuardNameError? {
    val trimmed = name.trim()
    return when {
        trimmed.isEmpty() -> AdGuardNameError.Required
        trimmed.length > ADGUARD_NAME_MAX_LENGTH -> AdGuardNameError.TooLong
        else -> null
    }
}
