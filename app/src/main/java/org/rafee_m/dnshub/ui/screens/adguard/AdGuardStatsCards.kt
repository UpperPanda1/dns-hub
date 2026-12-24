package org.rafee_m.dnshub.ui.screens.adguard

import android.icu.text.NumberFormat
import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.nextdns.model.ListIcon
import org.rafee_m.dnshub.data.nextdns.model.countryFlag
import org.rafee_m.dnshub.domain.adguard.AdGuardParentalCategory
import org.rafee_m.dnshub.domain.adguard.AdGuardStats
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsPick
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsRow
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan
import org.rafee_m.dnshub.domain.adguard.percentOf
import org.rafee_m.dnshub.ui.components.DomainTitleText
import org.rafee_m.dnshub.ui.components.LetterBadge
import org.rafee_m.dnshub.ui.components.ListIconView
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.StatCardEmpty
import org.rafee_m.dnshub.ui.components.StatCardShell
import org.rafee_m.dnshub.ui.components.TotalQueriesCard
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.components.shape

// The cards of the AdGuard Stats tab (plan 2026-12-23-adguard-stats, Task 5): the shared card shapes of the NextDNS Stats tab,
// filled with AdGuard's numbers and words. No icons from the internet (AG-22): letters and flags.

/** One row as a card shows it. [pick] is where a tap leads; `null` for a row the log can't be asked for. */
internal data class StatsCardRow(
    val key: String,
    val title: String,
    val requests: Long,
    val description: String? = null,
    val pick: AdGuardStatsPick? = null,
    val leading: (@Composable () -> Unit)? = null,
    val isDomain: Boolean = false,
)

@Composable
internal fun AdGuardStatsTotalCard(
    stats: AdGuardStats,
    onPick: ((AdGuardStatsPick) -> Unit)?,
    details: (@Composable () -> Unit)? = null,
) {
    val number = remember { NumberFormat.getIntegerInstance() }
    val locale = LocalConfiguration.current.locales[0]
    val peak = remember(stats) { stats.points.maxOfOrNull { it.requests } ?: 0 }
    TotalQueriesCard(
        title = stats.points.firstOrNull()?.takeIf { stats.wholeHours }
            // More than the last hour: say since when, or the log seems to have lost some.
            ?.let { stringResource(R.string.adguard_stats_requests_since, statsPointLabel(stats.span, it.startMillis, locale)) }
            ?: stringResource(R.string.adguard_stats_requests),
        totalCount = number.format(stats.requests),
        blockedCount = stringResource(R.string.blocked, number.format(stats.blocked), percentOf(stats.blocked, stats.requests)),
        totalQueriesPoints = remember(stats) { stats.points.map { it.requests.toFloat() } },
        // Without a single blocked request there is no second line, as in the NextDNS tab.
        blockedQueriesPoints = remember(stats) { if (stats.blocked == 0L) emptyList() else stats.points.map { it.blocked.toFloat() } },
        maxQueries = peak.coerceAtLeast(1).toFloat(),
        onClick = { onPick?.invoke(AdGuardStatsPick.All) },
        onBlockedClick = { onPick?.invoke(AdGuardStatsPick.Blocked) },
        enabled = onPick != null,
        // Nothing blocked: the log would only be empty.
        blockedEnabled = onPick != null && stats.blocked > 0,
        details = details,
        caption = { ChartCaption(stats, number.format(peak)) },
    )
}

/** Which time the lines show, and how high the highest point is: ADNS's chart has no axes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChartCaption(stats: AdGuardStats, peak: String) {
    val locale = LocalConfiguration.current.locales[0]
    val first = stats.points.firstOrNull() ?: return
    val style = MaterialTheme.typography.bodySmall
    val color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
    // With a large font the three texts don't fit beside each other: then they stand on lines of their own.
    FlowRow(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        Text(statsPointLabel(stats.span, first.startMillis, locale), style = style, color = color)
        Text(stringResource(R.string.adguard_stats_peak, peak), style = style, color = color)
        Text(statsPointLabel(stats.span, stats.points.last().startMillis, locale), style = style, color = color)
    }
}

/** "Dec 16", "Tue 17:00" or "16:17", in the app's language and the phone's time zone. */
private fun statsPointLabel(span: AdGuardStatsSpan, startMillis: Long, locale: Locale): String {
    val time = Instant.ofEpochMilli(span.labelMillis(startMillis)).atZone(ZoneId.systemDefault())
    val clock = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
    return when {
        span.isDaily -> time.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "MMMd"), locale))
        // Both ends of 24 hours have the same time of day.
        span == AdGuardStatsSpan.Hours24 -> "${time.format(DateTimeFormatter.ofPattern("EEE", locale))} ${time.format(clock)}"
        else -> time.format(clock)
    }
}

/** A titled list. `null` rows: this card couldn't be read. */
@Composable
internal fun AdGuardStatsListCard(@StringRes title: Int, rows: List<StatsCardRow>?, onPick: ((AdGuardStatsPick) -> Unit)?) {
    val number = remember { NumberFormat.getIntegerInstance() }
    StatCardShell(title = stringResource(title), description = null) {
        if (rows == null) {
            StatCardEmpty(stringResource(R.string.adguard_stats_card_failed))
        } else {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp, start = 16.dp, end = 16.dp),
            ) {
                rows.forEachIndexed { index, row ->
                    val pick = row.pick?.takeIf { row.requests > 0 }
                    StatsRow(row, number.format(row.requests), segmentPosition(index, rows.size), pick?.let { onPick?.let { open -> { open(pick) } } })
                }
            }
        }
    }
}

/**
 * Looks like the rows of the NextDNS cards, but those are "selected" setting rows: TalkBack reads "selected" and "double tap to
 * activate" even where nothing happens. This one is a button only when it leads somewhere.
 */
@Composable
private fun StatsRow(row: StatsCardRow, value: String, position: SegmentPosition, onClick: (() -> Unit)?) {
    val color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    val content: @Composable () -> Unit = {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            row.leading?.invoke()
            Column(Modifier.weight(1f)) {
                if (row.isDomain) {
                    // Two lines: with a large font one would hold only half of an ordinary name.
                    DomainTitleText(row.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                } else {
                    Text(row.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                }
                row.description?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
    if (onClick != null) {
        Surface(onClick = onClick, shape = position.shape(), color = color, content = content)
    } else {
        // Read as one sentence, like a button's content.
        Surface(shape = position.shape(), color = color, modifier = Modifier.semantics(mergeDescendants = true) {}, content = content)
    }
}

@Composable
internal fun AdGuardStatsEncryptedCard(encrypted: Long, requests: Long) {
    val number = remember { NumberFormat.getIntegerInstance() }
    StatCardShell(title = stringResource(R.string.adguard_stats_encrypted), description = null) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp).semantics(mergeDescendants = true) {},
        ) {
            LinearProgressIndicator(
                progress = { if (requests > 0) (encrypted.toFloat() / requests).coerceIn(0f, 1f) else 0f },
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
            )
            Text(
                text = stringResource(
                    R.string.adguard_stats_encrypted_of, number.format(encrypted), number.format(requests), percentOf(encrypted, requests),
                ),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

// --- what each card's rows say ---

@Composable
private fun blockedText(blocked: Long, requests: Long): String {
    val number = remember { NumberFormat.getIntegerInstance() }
    return stringResource(R.string.blocked, number.format(blocked), percentOf(blocked, requests))
}

@Composable
internal fun contentRows(stats: AdGuardStats): List<StatsCardRow>? {
    // Of all types together: that is every request once.
    val all = stats.contents?.sumOf { it.requests } ?: 0
    return stats.contents?.map {
        val name = stringResource(it.content.label())
        StatsCardRow(
            key = it.content.apiValue,
            title = name,
            requests = it.requests,
            description = stringResource(R.string.adguard_stats_share, percentOf(it.requests, all)),
            pick = AdGuardStatsPick.Content(it.content),
            leading = { StatsBadge(name) },
        )
    }
}

/** @param website only there can the log be asked for a company (`forStatsPick`). */
@Composable
internal fun companyRows(rows: List<AdGuardStatsRow>?, website: Boolean): List<StatsCardRow>? = rows?.map { row ->
    val name = row.name ?: row.id ?: stringResource(R.string.adguard_stats_unknown_company)
    StatsCardRow(
        key = "${row.id} ${row.name}",
        title = name,
        requests = row.requests,
        description = blockedText(row.blocked, row.requests),
        pick = AdGuardStatsPick.Company(row.id, row.name).takeIf { website && row.id != null },
        leading = { StatsBadge(name) },
    )
}

@Composable
internal fun destinationRows(rows: List<AdGuardStatsRow>?): List<StatsCardRow>? = rows?.mapNotNull { row ->
    val code = row.id ?: return@mapNotNull null
    StatsCardRow(
        key = code,
        title = logCountry(code),
        requests = row.requests,
        description = blockedText(row.blocked, row.requests),
        pick = AdGuardStatsPick.Country(code),
        leading = {
            // "Unknown" and "Not applicable" are no countries and have no flag.
            val known = countryName(code, Locale.ENGLISH) != null && !code.equals("QN", ignoreCase = true)
            if (known) ListIconView(ListIcon.Text(countryFlag(code)), Modifier.size(badgeSize())) else StatsBadge("?")
        },
    )
}

@Composable
internal fun domainRows(rows: List<AdGuardStatsRow>?): List<StatsCardRow>? = rows?.mapNotNull { row ->
    val domain = row.id ?: return@mapNotNull null
    StatsCardRow(
        key = domain,
        title = domain,
        requests = row.requests,
        description = blockedText(row.blocked, row.requests),
        pick = AdGuardStatsPick.Domain(domain),
        leading = { StatsBadge(logBadgeName(domain)) },
        isDomain = true,
    )
}

@Composable
internal fun categoryRows(stats: AdGuardStats, website: Boolean): List<StatsCardRow>? = stats.categories?.map { row ->
    val known = AdGuardParentalCategory.fromApi(row.id)
    val name = known?.let { stringResource(it.label()) } ?: row.id
    StatsCardRow(
        key = row.id,
        title = name,
        requests = row.blocked,
        pick = AdGuardStatsPick.Category(row.id).takeIf { website && known != null },
        leading = { StatsBadge(name) },
    )
}

@Composable
internal fun clientRows(stats: AdGuardStats): List<StatsCardRow>? {
    val language = LocalConfiguration.current.locales[0]
    return stats.clients?.map { row ->
        val place = listOfNotNull(row.network, row.country?.let { countryName(it, language) }).joinToString(" · ")
        StatsCardRow(
            key = "${row.asn} ${row.country} ${row.network}",
            title = "AS${row.asn}",
            requests = row.requests,
            description = listOf(place, blockedText(row.blocked, row.requests)).filter(String::isNotEmpty).joinToString("\n"),
            pick = AdGuardStatsPick.Client(row.asn),
        )
    }
}

/** No tap: the log can't be asked for a blocklist, and the website has no link here either. */
@Composable
internal fun blocklistRows(stats: AdGuardStats, names: Map<String, String>): List<StatsCardRow>? = stats.blocklists?.map { row ->
    val name = names[row.id] ?: row.id
    StatsCardRow(
        key = row.id,
        title = name,
        requests = row.blocked,
        // Several lists can stop the same request, so the shares may add up to more than 100 %, as on the website.
        description = stringResource(R.string.adguard_stats_share, percentOf(row.blocked, stats.blocked)),
        leading = { StatsBadge(name) },
    )
}

@Composable
private fun StatsBadge(name: String) = LetterBadge(name, Modifier.size(badgeSize()))

/** Grows with the font, or a large letter would be cut off by its circle. */
@Composable
private fun badgeSize(): Dp = with(LocalDensity.current) { 28.sp.toDp() }
