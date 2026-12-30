package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountChange
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountSettings
import org.rafee_m.dnshub.data.adguard.account.AdGuardTimezone
import org.rafee_m.dnshub.data.adguard.account.matching
import org.rafee_m.dnshub.domain.adguard.AdGuardKeeping
import org.rafee_m.dnshub.ui.components.RadioSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.screens.settings.SettingsScreenScaffold
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardAccountSettingsUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardTimezones

/**
 * The account's time zone, from AdGuard's 518 (plan 2026-12-30-adguard-account-settings, Task 3): a search, and this phone's own on top, for that is
 * what most people want. Opened from the account page and from the pause schedule, which goes by it. A tap saves at once.
 */
@Composable
fun AdGuardTimezoneScreen(onBack: () -> Unit) {
    val viewModel = adGuardAccountSettingsViewModel()
    val state by viewModel.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(viewModel) {
        viewModel.open()
        viewModel.openTimezones()
    }
    AdGuardTimezoneContent(
        state = state,
        phoneZone = remember { ZoneId.systemDefault().id },
        query = query,
        onQueryChange = { query = it },
        onChoose = { viewModel.set(AdGuardAccountChange.Timezone(it)) },
        onRetry = {
            viewModel.refresh()
            viewModel.openTimezones()
        },
        onBack = onBack,
        snackbarHostState = snackbar,
    )
    AdGuardAccountSettingsHost(state, viewModel, snackbar)
}

@Composable
internal fun AdGuardTimezoneContent(
    state: AdGuardAccountSettingsUiState,
    phoneZone: String,
    query: String,
    onQueryChange: (String) -> Unit,
    onChoose: (AdGuardTimezone) -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    snackbarHostState: SnackbarHostState? = null,
) {
    val zones = state.zones.list
    val found = remember(zones, query) { zones?.matching(query).orEmpty() }
    // Only without a search: there it would be found like the others.
    val own = remember(zones, phoneZone, query) { zones?.firstOrNull { it.id == phoneZone }.takeIf { query.isBlank() } }
    SettingsScreenScaffold(
        onBack = onBack,
        title = stringResource(R.string.adguard_account_timezone),
        // The chosen one may be far down in the list.
        description = state.timezone?.label.orEmpty(),
        snackbarHostState = snackbarHostState,
    ) {
        item(key = "what") {
            Text(
                text = stringResource(R.string.adguard_account_timezone_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 12.dp),
            )
        }
        val error = state.zones.error ?: state.error.takeIf { state.settings == null }
        adGuardLoadStateItems(
            loading = error == null && (state.zones.loading || state.loading),
            error = error,
            onRetry = onRetry,
            onSignInAgain = onRetry,
        )
        // Without the settings nobody knows which one is chosen, and a tap would do nothing.
        if (zones == null || state.settings == null) return@SettingsScreenScaffold
        item(key = "search") { AdGuardSearchField(query, onQueryChange) }
        if (own != null) {
            item(key = "phone") {
                Column(Modifier.padding(bottom = 16.dp)) {
                    ZoneRow(own, state, SegmentPosition.Single, onChoose, stringResource(R.string.adguard_account_timezone_phone))
                }
            }
        }
        if (found.isEmpty()) {
            item(key = "none") { AdGuardNoticeCard(stringResource(R.string.adguard_account_timezone_none), Icons.Filled.SearchOff) }
        }
        zoneRows(found, state, onChoose)
    }
}

private fun LazyListScope.zoneRows(zones: List<AdGuardTimezone>, state: AdGuardAccountSettingsUiState, onChoose: (AdGuardTimezone) -> Unit) =
    itemsIndexed(zones, key = { _, zone -> "zone ${zone.id}" }, contentType = { _, _ -> "zone" }) { index, zone ->
        Column(Modifier.padding(bottom = 4.dp)) { ZoneRow(zone, state, segmentPosition(index, zones.size), onChoose) }
    }

@Composable
private fun ZoneRow(
    zone: AdGuardTimezone,
    state: AdGuardAccountSettingsUiState,
    position: SegmentPosition,
    onChoose: (AdGuardTimezone) -> Unit,
    description: String? = null,
) = RadioSettingRow(
    title = zone.label,
    description = description,
    selected = zone.id == state.timezone?.id,
    position = position,
    enabled = state.saving == null,
    radio = { selected, onClick ->
        // Before a time zone is taken the app looks what its pauses keep asleep: some seconds, in which it isn't chosen yet.
        if (selected && state.saving is AdGuardAccountChange.Timezone) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        } else {
            RadioButton(selected = selected, onClick = onClick)
        }
    },
    onClick = { onChoose(zone) },
)

// --- Previews (not seen on a phone) ---

private val previewZones = listOf("(UTC-05:00) America/New_York", "(UTC+01:00) Europe/Berlin", "(UTC+06:00) Asia/Dhaka").map { AdGuardTimezone(it.substringAfter(' '), it) }

@Preview(name = "Time zone · light", showBackground = true)
@Preview(name = "Time zone · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Time zone · 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun AdGuardTimezonePreview() = AdnsTheme {
    AdGuardTimezoneContent(
        state = AdGuardAccountSettingsUiState(
            settings = AdGuardAccountSettings(true, AdGuardKeeping(true, null, null), previewZones.last(), true),
            zones = AdGuardTimezones(previewZones),
        ),
        phoneZone = "Europe/Berlin",
        query = "", onQueryChange = {}, onChoose = {}, onRetry = {}, onBack = {},
    )
}
