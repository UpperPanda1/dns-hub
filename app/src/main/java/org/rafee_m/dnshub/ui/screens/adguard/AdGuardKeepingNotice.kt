package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.adguard.AdGuardCounting
import org.rafee_m.dnshub.domain.adguard.AdGuardKeeping
import org.rafee_m.dnshub.domain.adguard.AdGuardRetention
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogGap

// What Logs, Stats and Home say when the account keeps less than the page seems to show (plan 2026-12-30-adguard-account-settings, Task 1).
// One tap leads to the setting, and Back to the page again.

/** Above the numbers of Stats, its pages and Home. */
@Composable
internal fun AdGuardCountingNotice(counting: AdGuardCounting, onOpenAccount: () -> Unit) = KeepingNotice(
    text = stringResource(
        when (counting) {
            AdGuardCounting.Stopped -> R.string.adguard_keeping_stats_stopped
            AdGuardCounting.CurrentHour -> R.string.adguard_keeping_stats_hour
        },
    ),
    onOpenAccount = onOpenAccount,
)

/** Above the requests in Logs. */
@Composable
internal fun AdGuardLogGapNotice(gap: AdGuardLogGap, keeping: AdGuardKeeping?, onOpenAccount: () -> Unit) = KeepingNotice(
    text = when (gap) {
        AdGuardLogGap.LoggingOff -> stringResource(R.string.adguard_keeping_logging_off)
        AdGuardLogGap.KeptForNoTime -> stringResource(R.string.adguard_keeping_log_none)
        AdGuardLogGap.ShorterThanPeriod ->
            stringResource(R.string.adguard_keeping_log_shorter, stringResource((keeping?.log ?: AdGuardRetention.None).label()))
    },
    onOpenAccount = onOpenAccount,
)

@Composable
private fun KeepingNotice(text: String, onOpenAccount: () -> Unit) = AdGuardNoticeCard(
    text = text,
    icon = Icons.Filled.Info,
    actionLabel = stringResource(R.string.adguard_keeping_change),
    onAction = onOpenAccount,
)

/** The website's names. */
internal fun AdGuardRetention.label(): Int = when (this) {
    AdGuardRetention.None -> R.string.adguard_retention_none
    AdGuardRetention.Hour1 -> R.string.adguard_stats_last_hour
    AdGuardRetention.Hours24 -> R.string.adguard_stats_last_24_hours
    AdGuardRetention.Days7 -> R.string.adguard_stats_last_7_days
    AdGuardRetention.Days30 -> R.string.adguard_stats_last_30_days
    AdGuardRetention.Days90 -> R.string.adguard_stats_last_90_days
}

// --- Previews (not seen on a phone) ---

@Preview(name = "What is kept · light", showBackground = true)
@Preview(name = "What is kept · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "What is kept · 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun AdGuardKeepingNoticePreview() = AdnsTheme {
    Column {
        AdGuardCounting.entries.forEach { AdGuardCountingNotice(it) {} }
        AdGuardLogGap.entries.forEach { AdGuardLogGapNotice(it, AdGuardKeeping(true, AdGuardRetention.Days7, AdGuardRetention.Days90)) {} }
    }
}
