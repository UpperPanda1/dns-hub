package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import android.icu.text.NumberFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.adguard.AdGuardCompany
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsPick
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsRow
import org.rafee_m.dnshub.domain.adguard.UNKNOWN_COUNTRY
import org.rafee_m.dnshub.domain.adguard.companyPick
import org.rafee_m.dnshub.domain.adguard.percentOf
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.theme.AdnsTheme

/** One line of the sheet; without [onClick] only something to read. */
private class SheetLine(val title: String, val value: String? = null, val description: String? = null, val onClick: (() -> Unit)? = null)

/**
 * The numbers of one company or destination, each leading to exactly those requests in Logs: the website's links beside each other in
 * a table, here one below the other and large enough for a finger (plan 2026-12-24-adguard-companies-destinations, Y3).
 *
 * @param website the account can use the website's log, which can be asked for a company.
 * @param onPick a row and whether only its blocked requests are meant.
 * @param onCompanies the companies of a destination.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AdGuardStatsRowSheet(
    row: StatsPageRow,
    website: Boolean,
    onPick: (AdGuardStatsPick, Boolean) -> Unit,
    onCompanies: (String) -> Unit,
    onDismiss: () -> Unit,
) = ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
) {
    AdGuardStatsRowDetails(row, website, onPick, onCompanies)
}

@Composable
internal fun AdGuardStatsRowDetails(
    row: StatsPageRow,
    website: Boolean,
    onPick: (AdGuardStatsPick, Boolean) -> Unit,
    onCompanies: (String) -> Unit,
) = Column(
    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
) {
    when (row) {
        is StatsPageRow.Company -> CompanyDetails(row.company, website, onPick)
        is StatsPageRow.Destination -> DestinationDetails(row, onPick, onCompanies)
    }
}

@Composable
private fun CompanyDetails(company: AdGuardCompany, website: Boolean, onPick: (AdGuardStatsPick, Boolean) -> Unit) {
    val number = remember { NumberFormat.getIntegerInstance() }
    val name = companyName(company.id, company.name)
    val pick = AdGuardStatsRow(company.id, company.name, company.requests, company.blocked).companyPick(website)
    SheetHeader(name) { StatsBadge(name) }
    SheetLines(
        requestLines(company.requests, company.blocked, pick, onPick) + listOfNotNull(
            SheetLine(stringResource(R.string.adguard_stats_row_domains), number.format(company.domains)),
            company.topDomain?.let { domain ->
                SheetLine(stringResource(R.string.adguard_stats_top_domain), description = domain) { onPick(AdGuardStatsPick.Domain(domain), false) }
            },
            company.topBlockedDomain?.let { domain ->
                SheetLine(stringResource(R.string.adguard_stats_top_blocked_domain), description = domain) { onPick(AdGuardStatsPick.Domain(domain), true) }
            },
        ),
    )
    // Else a number that leads nowhere looks broken. A password sign-in has no id either while the website's call doesn't work.
    if (pick == null && company.name != null) {
        SheetNote(stringResource(if (website) R.string.adguard_stats_company_no_id_note else R.string.adguard_stats_company_key_note))
    }
}

@Composable
private fun DestinationDetails(row: StatsPageRow.Destination, onPick: (AdGuardStatsPick, Boolean) -> Unit, onCompanies: (String) -> Unit) {
    SheetHeader(logCountry(row.code)) { DestinationBadge(row.code) }
    when {
        row.code == UNKNOWN_COUNTRY -> SheetNote(stringResource(R.string.adguard_stats_unknown_destination_note))
        row.code.equals("QN", ignoreCase = true) -> SheetNote(stringResource(R.string.adguard_stats_no_destination_note))
    }
    SheetLines(
        requestLines(row.requests, row.row.blocked, AdGuardStatsPick.Country(row.code), onPick) +
            SheetLine(stringResource(R.string.adguard_stats_view_companies)) { onCompanies(row.code) },
    )
}

/** All requests, and the blocked ones; nothing leads to an empty log. */
@Composable
private fun requestLines(requests: Long, blocked: Long, pick: AdGuardStatsPick?, onPick: (AdGuardStatsPick, Boolean) -> Unit): List<SheetLine> {
    val number = remember { NumberFormat.getIntegerInstance() }
    fun open(count: Long, onlyBlocked: Boolean): (() -> Unit)? = pick?.takeIf { count > 0 }?.let { { onPick(it, onlyBlocked) } }
    return listOf(
        SheetLine(stringResource(R.string.adguard_stats_requests), number.format(requests), onClick = open(requests, false)),
        SheetLine(
            title = stringResource(R.string.adguard_logs_blocked),
            value = number.format(blocked),
            description = stringResource(R.string.adguard_stats_share, percentOf(blocked, requests)),
            onClick = open(blocked, true),
        ),
    )
}

@Composable
private fun SheetHeader(name: String, badge: @Composable () -> Unit) = Row(
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier.padding(bottom = 12.dp),
) {
    badge()
    Text(name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
}

@Composable
private fun SheetNote(text: String) = Text(
    text = text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(vertical = 8.dp),
)

@Composable
private fun SheetLines(lines: List<SheetLine>) = lines.forEachIndexed { index, line ->
    StatsRow(
        row = StatsCardRow(key = line.title, title = line.title, requests = 0, description = line.description),
        value = line.value,
        position = segmentPosition(index, lines.size),
        onClick = line.onClick,
        trailing = line.onClick?.let { { StatsChevron() } },
    )
}

// --- Previews (not seen on a phone) ---

@Composable
private fun PreviewSheet(row: StatsPageRow, website: Boolean = true) = AdnsTheme {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { AdGuardStatsRowDetails(row, website, { _, _ -> }, {}) }
}

@Preview(name = "AdGuard company sheet · light")
@Preview(name = "AdGuard company sheet · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardCompanySheetPreview() = PreviewSheet(StatsPageRow.Company("a", previewCompanies.rows[0]))

@Preview(name = "AdGuard company sheet · API key")
@Composable
private fun AdGuardCompanyKeySheetPreview() = PreviewSheet(StatsPageRow.Company("a", previewCompanies.rows[0].copy(id = null)), website = false)

@Preview(name = "AdGuard destination sheet · light")
@Preview(name = "AdGuard destination sheet · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardDestinationSheetPreview() = PreviewSheet(StatsPageRow.Destination("a", "QN", previewDestinations.rows[1]))

@Preview(name = "AdGuard company sheet · long names, 200 % font", heightDp = 1200, fontScale = 2f)
@Composable
private fun AdGuardCompanySheetLargeFontPreview() = PreviewSheet(StatsPageRow.Company("a", previewCompanies.rows[3]))
