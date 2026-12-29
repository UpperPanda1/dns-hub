package org.rafee_m.dnshub.data.adguard.web

import com.google.gson.annotations.SerializedName

/**
 * `POST /api/v1/dns_servers/{id}/settings/export`: where the file can be fetched (live 2026-12-29).
 *
 * The link is a **secret**: it works without signing in and shows the server's settings as they are at that moment, user rules and Access lists
 * included. So it isn't a `data class`, which would print it, and nothing keeps it.
 */
class AdGuardWebExportLinkDto(@SerializedName("export_link") val link: String? = null) {
    override fun toString(): String = "AdGuardWebExportLinkDto(****)"
}
