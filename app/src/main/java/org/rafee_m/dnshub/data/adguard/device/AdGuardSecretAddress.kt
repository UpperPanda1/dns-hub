package org.rafee_m.dnshub.data.adguard.device

import java.net.URI
import java.net.URISyntaxException

/**
 * An address with a password in it (AG-21): a device's DNS-over-HTTPS address with authentication.
 *
 * It is a class of its own so that it can't end up in a log, a crash report or an error text by accident: whatever prints it, or a
 * `data class` that holds it, gets asterisks. Only [reveal] gives the address, for the screen after a tap, the clipboard and "Share".
 */
class AdGuardSecretAddress(private val value: String) {
    fun reveal(): String = value

    override fun equals(other: Any?): Boolean = other is AdGuardSecretAddress && other.value == value

    override fun hashCode(): Int = value.hashCode()

    override fun toString(): String = "AdGuardSecretAddress(****)"
}

/**
 * The address if it is `https://<user>:<password>@host…`, else `null`. It is kept **as AdGuard sent it**: a `%` in the password is
 * percent-encoded there [live 2026-12-26], and an address put together again from its parts could lose that.
 */
internal fun String?.secretAddress(): AdGuardSecretAddress? {
    val value = this?.trim()?.takeIf(String::isNotEmpty) ?: return null
    val uri = try {
        URI(value)
    } catch (_: URISyntaxException) {
        return null
    }
    val login = uri.rawUserInfo?.split(":", limit = 2).orEmpty()
    val ok = uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() && login.size == 2 && login.none(String::isEmpty)
    return AdGuardSecretAddress(value).takeIf { ok }
}
