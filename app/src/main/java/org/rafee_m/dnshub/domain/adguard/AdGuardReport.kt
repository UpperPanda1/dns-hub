package org.rafee_m.dnshub.domain.adguard

import java.net.IDN
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * AdGuard's form for a wrongly blocked site, as the dashboard opens it (`window.SITEREPORT_URL`, read signed in on 2026-12-28). It has a query
 * already; the fields are added to it. The browser opens it, the app itself never contacts this host.
 */
private const val REPORT_FORM = "https://reports.adguard.com/new_issue.html?_plc=en"

private val PUNYCODE = Regex("""xn--[0-9a-z-]+""", RegexOption.IGNORE_CASE)

/**
 * The website's "Report blocking issue" for [entry]: AdGuard's form, filled in; `null` where the website doesn't offer it either. That is only
 * for a request that a blocklist of AdGuard's blocked, or its search for lookalike names. A list of one's own is nothing AdGuard could correct.
 *
 * Unlike the website, the names and addresses of the user's **own** lists aren't passed on: it does so without a word, and such an address
 * can be as good as a password.
 *
 * @param listName the name of the blocklist that decided.
 * @param listNumbers AdGuard's numbers of the blocklists that are on, which help to find the reason.
 */
fun blockingReportUrl(entry: AdGuardLogEntry, listName: String?, listNumbers: List<Int>): String? {
    if (entry.result != AdGuardLogResult.Blocked && entry.result != AdGuardLogResult.Modified) return null
    val rule = entry.rule?.trim()?.takeIf { it.isNotEmpty() }?.let(::readable) ?: return null
    if (entry.domain.isBlank()) return null
    val form = REPORT_FORM.toHttpUrl().newBuilder()
        .addQueryParameter("scheme_version", "4")
        .addQueryParameter("product_type", "dns")
        .addQueryParameter("dns_setup", "router")
        .addQueryParameter("dns_server", "private")
    if (listNumbers.isNotEmpty()) form.addQueryParameter("regular_filters", listNumbers.distinct().sorted().joinToString(","))
    form.addQueryParameter("problem_type", "incorrectBlocking")
    when (entry.source) {
        AdGuardLogSource.Blocklist -> {
            if (entry.blocklistId == null || entry.blocklistId.startsWith("custom_") || listName.isNullOrBlank()) return null
            form.addQueryParameter("dns_report_source", "filter")
                .addQueryParameter("dns_report_domain", entry.domain)
                .addQueryParameter("dns_report_filter_name", listName.trim())
                .addQueryParameter("dns_report_rule", rule)
        }
        // The "rule" is then the well-known name that this one looks like.
        AdGuardLogSource.Typosquatting ->
            form.addQueryParameter("dns_report_source", "typosquatting")
                .addQueryParameter("dns_report_domain", entry.domain)
                .addQueryParameter("dns_report_matched_domain", rule)
        else -> return null
    }
    return form.build().toString()
}

/** International names as people read them, as on the website. */
private fun readable(rule: String) = PUNYCODE.replace(rule) { IDN.toUnicode(it.value) }
