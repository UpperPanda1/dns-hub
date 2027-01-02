package org.rafee_m.dnshub.ui.screens.adguard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Rule
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.QuestionAnswer
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.adguard.AdGuardCategoryLink
import org.rafee_m.dnshub.domain.adguard.AdGuardLogClient
import org.rafee_m.dnshub.domain.adguard.AdGuardLogContent
import org.rafee_m.dnshub.domain.adguard.AdGuardLogEntry
import org.rafee_m.dnshub.domain.adguard.AdGuardLogResult
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRow
import org.rafee_m.dnshub.domain.adguard.AdGuardLogSource
import org.rafee_m.dnshub.domain.adguard.AdGuardParentalCategory
import org.rafee_m.dnshub.domain.adguard.adGuardAsciiDomain
import org.rafee_m.dnshub.domain.adguard.adGuardCategoryLink
import org.rafee_m.dnshub.domain.adguard.adGuardResponseCode
import org.rafee_m.dnshub.domain.adguard.blockingReportUrl
import org.rafee_m.dnshub.ui.components.BottomSheetDetailRow
import org.rafee_m.dnshub.ui.components.DomainTitleText
import org.rafee_m.dnshub.ui.components.ExpressiveCard
import org.rafee_m.dnshub.ui.components.LetterBadge
import org.rafee_m.dnshub.ui.components.NavigationSettingRow
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogNames
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogRuleUiState

/**
 * Everything about one row (plan 2026-12-23-adguard-logs, Task 6): what happened and why, what to do about it
 * ([AdGuardLogRuleSection]), then the rest in the order of the website's "Request details". What the folded lookups share is
 * shown once; what differs (time, type, answer) is listed for each. Open while [state] has a row.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdGuardLogDetailsSheet(
    state: AdGuardLogRuleUiState,
    names: AdGuardLogNames,
    account: Account?,
    actions: AdGuardLogRuleActions,
    onDismiss: () -> Unit,
) {
    val open = state.row != null
    val sheetState = rememberModalBottomSheetState()
    // After a change the ViewModel closes the details at once; the sheet still slides away, showing what it showed last.
    var visible by remember { mutableStateOf(open) }
    var last by remember { mutableStateOf(state) }
    LaunchedEffect(state) { if (state.row != null) last = state }
    LaunchedEffect(open) {
        when {
            !open -> sheetState.hide()
            // Opened again while it was still sliding away: the sheet shows itself only when it is new.
            visible -> sheetState.show()
        }
        visible = open
    }
    if (!open && !visible) return
    val shown = if (open) state else last
    val row = shown.row ?: return
    val context = LocalContext.current
    val copied = stringResource(R.string.copied_to_clipboard)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        AdGuardLogDetails(
            row = row,
            names = names,
            serverName = logServer(row.newest, names, account),
            rule = shown,
            category = adGuardCategoryLink(row.newest, account?.profileId, website = account?.hasAdGuardWebApi == true),
            actions = actions,
            onCopy = { domain ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("domain", domain))
                Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
            },
        )
    }
}

@Composable
internal fun AdGuardLogDetails(
    row: AdGuardLogRow,
    names: AdGuardLogNames,
    serverName: String?,
    rule: AdGuardLogRuleUiState,
    category: AdGuardCategoryLink?,
    actions: AdGuardLogRuleActions,
    onCopy: (String) -> Unit,
) {
    val entry = row.newest
    val realName = remember(entry.domain) { adGuardAsciiDomain(entry.domain) }
    // Asked for each time a sheet opens: whose network it was is personal data (screens design §4.5).
    var networkShown by remember(row.key) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LetterBadge(logBadgeName(entry.domain), Modifier.size(36.dp))
            Spacer(Modifier.width(12.dp))
            // Never cut off here: the end of a name is what tells a real site from a fake one.
            DomainTitleText(
                domain = entry.domain,
                style = MaterialTheme.typography.titleLarge,
                maxLines = Int.MAX_VALUE,
                modifier = Modifier.weight(1f),
            )
        }
        // What happened and what to do about it come first: they fit the sheet while it is half open.
        DetailsCard { OutcomeDetails(entry, names, realName) }
        AdGuardLogRuleSection(rule, serverName, actions)
        category?.let { CategoryLink(it) { actions.onCategory(it) } }
        val report = remember(entry, names, rule.activeLists) {
            blockingReportUrl(entry, entry.blocklistId?.let(names.blocklists::get), rule.activeLists.mapNotNull(names.blocklistNumbers::get))
        }
        report?.let { url -> ReportLink { actions.onReport(url) } }
        DetailsCard { RequestDetails(row, names, serverName) }
        if (row.entries.size > 1) DetailsCard { FoldedRequests(row) }
        if (!entry.client.isEmpty) {
            if (networkShown) {
                DetailsCard { ClientDetails(entry.client) }
            } else {
                TextButton(onClick = { networkShown = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.adguard_logs_network_show))
                }
            }
        }
        LogSheetButton(
            text = stringResource(R.string.adguard_logs_copy_domain),
            icon = Icons.Outlined.ContentCopy,
            // The form that works everywhere; a lookalike name pasted as shown would keep looking like the real one.
            onClick = { onCopy(realName ?: entry.domain) },
        )
    }
}

/**
 * The website's "Do not block this category". As there it changes nothing yet but leads to the category, hence a row with an arrow and not a
 * button like "Unblock domain" above it.
 */
@Composable
private fun CategoryLink(link: AdGuardCategoryLink, onClick: () -> Unit) = NavigationSettingRow(
    title = stringResource(R.string.adguard_logs_category_link),
    description = AdGuardParentalCategory.fromApi(link.category)?.let { stringResource(it.label()) } ?: link.category,
    trailing = {
        Icon(
            when (link) {
                is AdGuardCategoryLink.InApp -> Icons.AutoMirrored.Filled.KeyboardArrowRight
                is AdGuardCategoryLink.Website -> Icons.AutoMirrored.Outlined.OpenInNew
            },
            contentDescription = null,
        )
    },
    onClick = onClick,
)

/** The website's "Report blocking issue": AdGuard's own form, in the browser, with what it needs filled in. */
@Composable
private fun ReportLink(onClick: () -> Unit) = NavigationSettingRow(
    title = stringResource(R.string.adguard_logs_report),
    description = stringResource(R.string.adguard_logs_report_description),
    trailing = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null) },
    onClick = onClick,
)

@Composable
internal fun DetailsCard(content: @Composable () -> Unit) {
    ExpressiveCard(modifier = Modifier.fillMaxWidth(), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

/** What happened and why. */
@Composable
private fun OutcomeDetails(entry: AdGuardLogEntry, names: AdGuardLogNames, realName: String?) {
    BottomSheetDetailRow(
        icon = Icons.Outlined.Shield,
        label = "${stringResource(R.string.adguard_logs_status)}:",
        value = stringResource(entry.result.label()),
        valueColor = if (entry.result == AdGuardLogResult.Blocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
    )
    Detail(Icons.AutoMirrored.Outlined.Rule, R.string.adguard_logs_reason, logReason(entry, names))
    // For adult sites, safe search and YouTube the "rule" is only the name again (docs/API.md §3.3).
    Detail(Icons.Outlined.Code, R.string.adguard_logs_rule, entry.rule?.takeIf { it != entry.domain })
    Detail(Icons.Outlined.Language, R.string.adguard_logs_real_name, realName?.takeIf { it != entry.domain })
}

@Composable
private fun RequestDetails(row: AdGuardLogRow, names: AdGuardLogNames, serverName: String?) {
    val entry = row.newest
    val locale = LocalConfiguration.current.locales[0]
    Detail(Icons.Outlined.Schedule, R.string.adguard_logs_date, dateTime(entry.timeMillis, locale))
    Detail(Icons.Filled.Devices, R.string.device, logDevice(entry, names))
    Detail(Icons.Outlined.Dns, R.string.adguard_logs_dns_server, serverName)
    RecordTypes(row.requestTypes)
    Detail(Icons.Outlined.Public, R.string.country, entry.destinationCountry?.let { logCountry(it) })
    Detail(Icons.Outlined.Category, R.string.adguard_logs_request_type, entry.content?.let { stringResource(it.label()) })
    Detail(Icons.Outlined.Business, R.string.adguard_logs_company, entry.company)
    securedProtocol(entry.protocol)?.let { protocol ->
        BottomSheetDetailRow(Icons.Outlined.Lock, label = "", value = stringResource(R.string.adguard_logs_secured, protocol))
    }
    if (isPlainProtocol(entry.protocol)) {
        BottomSheetDetailRow(Icons.Outlined.LockOpen, label = "", value = stringResource(R.string.adguard_logs_plain))
    }
    if (row.entries.size == 1) {
        Detail(Icons.Outlined.Code, R.string.adguard_logs_response_code, adGuardResponseCode(entry.responseCode))
    }
}

/** Which kinds of DNS record were asked for, and below it what each of them is: the letters say nothing to most people. */
@Composable
private fun RecordTypes(types: List<String>) {
    if (types.isEmpty()) return
    Column {
        Detail(Icons.Outlined.QuestionAnswer, R.string.adguard_logs_type, types.joinToString(", "))
        types.forEach { type ->
            recordTypeMeaning(type)?.let { meaning ->
                Text(
                    text = stringResource(R.string.adguard_record_type, type, stringResource(meaning)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    // Below the value, past the icon.
                    modifier = Modifier.padding(start = 32.dp, top = 2.dp),
                )
            }
        }
    }
}

/** The lookups folded into this row, each with its time, record type and answer: nothing the website lists is lost. */
@Composable
private fun FoldedRequests(row: AdGuardLogRow) {
    val locale = LocalConfiguration.current.locales[0]
    Text(
        text = pluralStringResource(R.plurals.adguard_logs_requests, row.entries.size, row.entries.size),
        style = MaterialTheme.typography.titleSmall,
    )
    row.entries.forEach { entry ->
        Text(
            text = listOfNotNull(logTime(entry.timeMillis, locale), entry.requestType, adGuardResponseCode(entry.responseCode))
                .joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun ClientDetails(client: AdGuardLogClient) {
    Text(stringResource(R.string.client), style = MaterialTheme.typography.titleSmall)
    Detail(Icons.Outlined.Dns, R.string.adguard_logs_ip_address, client.ipAddress)
    Detail(
        Icons.Outlined.Public,
        R.string.country,
        listOfNotNull(client.city, client.country?.let { logCountry(it) }).joinToString(", ").ifEmpty { null },
    )
    Detail(
        Icons.Outlined.Router,
        R.string.adguard_logs_network,
        listOfNotNull(client.network, client.asn?.let { "AS$it" }).joinToString(" · ").ifEmpty { null },
    )
}

/** One line of a card; nothing at all when AdGuard didn't say. */
@Composable
internal fun Detail(icon: ImageVector, label: Int, value: String?) {
    if (value != null) BottomSheetDetailRow(icon = icon, label = "${stringResource(label)}:", value = value)
}

/** Date and time with seconds, as the website shows them, in the app's language and the phone's time zone. */
private fun dateTime(millis: Long, locale: Locale): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withLocale(locale).format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

/** The time of day with seconds, in the app's language and the phone's time zone. */
internal fun logTime(millis: Long, locale: Locale): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withLocale(locale).format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

// --- Previews (not seen on a phone) ---

@Composable
private fun PreviewDetails(row: AdGuardLogRow, rules: List<String> = emptyList(), category: AdGuardCategoryLink? = null) = AdnsTheme {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        AdGuardLogDetails(
            row = row,
            names = previewLogNames,
            serverName = "Default",
            rule = previewLogRuleState(row, rules),
            category = category,
            actions = AdGuardLogRuleActions(),
            onCopy = {},
        )
    }
}

private fun AdGuardLogRow.withDetails(domain: String = newest.domain) = copy(
    entries = entries.map {
        it.copy(
            domain = domain,
            destinationCountry = "US",
            content = AdGuardLogContent.Trackers,
            company = "Example Inc.",
            protocol = "DOT",
            responseCode = "RcodeSuccess",
            client = AdGuardLogClient(country = "DE", network = "Example Network", asn = 64500),
        )
    },
)

@Preview(name = "AdGuard log details · folded · light", heightDp = 900)
@Preview(name = "AdGuard log details · folded · dark", heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLogDetailsFoldedPreview() = PreviewDetails(previewLogRows[0].withDetails())

@Preview(name = "AdGuard log details · blocked lookalike · light", heightDp = 900)
@Preview(name = "AdGuard log details · blocked lookalike · dark", heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLogDetailsBlockedPreview() = PreviewDetails(previewLogRows[1].withDetails(domain = "еріс.com"))

@Preview(name = "AdGuard log details · long name, 200 % font", heightDp = 1600, fontScale = 2f)
@Composable
private fun AdGuardLogDetailsLargeFontPreview() = PreviewDetails(previewLogRows[4].withDetails())

@Preview(name = "AdGuard log details · by category · light", showBackground = true, heightDp = 1000)
@Preview(name = "AdGuard log details · by category · dark", showBackground = true, heightDp = 1000, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLogDetailsCategoryPreview() {
    val blocked = previewLogRows.first().withDetails("news.example")
    PreviewDetails(
        blocked.copy(entries = blocked.entries.map { it.copy(result = AdGuardLogResult.Blocked, source = AdGuardLogSource.Category, categoryId = "news") }),
        category = AdGuardCategoryLink.InApp("news"),
    )
}
