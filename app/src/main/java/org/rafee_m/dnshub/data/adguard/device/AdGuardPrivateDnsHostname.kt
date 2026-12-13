package org.rafee_m.dnshub.data.adguard.device

import org.rafee_m.dnshub.data.provider.PrivateDnsHostname
import java.util.Locale

private const val DNS_OVER_TLS_SCHEME = "tls://"
private const val DNS_OVER_TLS_PORT = "853"

/**
 * The Android Private DNS hostname of an AdGuard device, taken from its `dns_over_tls_url`
 * (`tls://<id>.d.adguard-dns.com` [live 2026-11-28], docs/API.md §3). Never built from the device id: the address
 * format is AdGuard's to change.
 *
 * Only `tls://host` (optionally `:853`, the one port Private DNS uses) is accepted; anything else (another scheme, a
 * path, a query, user info, another port, an IP address) gives `null`, because Private DNS takes a hostname only.
 */
fun adGuardPrivateDnsHostname(dnsOverTlsUrl: String?): PrivateDnsHostname? {
    val address = dnsOverTlsUrl?.trim() ?: return null
    if (!address.lowercase(Locale.ROOT).startsWith(DNS_OVER_TLS_SCHEME)) return null
    val authority = address.substring(DNS_OVER_TLS_SCHEME.length)
    if (authority.any { it in "/?#@[]" }) return null
    val host = when (authority.count { it == ':' }) {
        0 -> authority
        1 -> authority.substringBefore(':').takeIf { authority.substringAfter(':') == DNS_OVER_TLS_PORT }
        else -> null
    } ?: return null
    return PrivateDnsHostname.parse(host)
}
