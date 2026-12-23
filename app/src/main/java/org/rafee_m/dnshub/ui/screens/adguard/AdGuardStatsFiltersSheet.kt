package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.ui.components.NavigationSettingRow
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogChoiceKind
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardStatsUiState

/** What statistics can be narrowed to; the period has its own menu. */
private val STATS_FILTERS = listOf(AdGuardLogFilterKind.Servers, AdGuardLogFilterKind.Devices, AdGuardLogFilterKind.Countries)

/**
 * The Stats tab's filters, a smaller twin of [AdGuardLogFiltersSheet] made of the same pages and pieces. Every way of closing it
 * uses what was chosen, and AdGuard is asked once.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AdGuardStatsFiltersSheet(
    state: AdGuardStatsUiState,
    onDraft: (AdGuardLogFilter) -> Unit,
    onLoadChoices: (AdGuardLogChoiceKind) -> Unit,
    onClose: () -> Unit,
) {
    // Its name, not the kind itself: a String can be saved over a rotation. Empty = the sheet's start.
    var pageName by rememberSaveable { mutableStateOf("") }
    val page = STATS_FILTERS.firstOrNull { it.name == pageName }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = page == null),
    ) {
        BackHandler(enabled = page != null) { pageName = "" }
        AdGuardStatsSheetContent(
            state = state,
            page = page,
            onPage = { pageName = it?.name.orEmpty() },
            onDraft = onDraft,
            onLoadChoices = onLoadChoices,
            // Slides away first, like a swipe; applied even if the slide is cut short (rotation).
            onShow = { scope.launch { sheetState.hide() }.invokeOnCompletion { onClose() } },
        )
    }
}

@Composable
internal fun AdGuardStatsSheetContent(
    state: AdGuardStatsUiState,
    page: AdGuardLogFilterKind?,
    onPage: (AdGuardLogFilterKind?) -> Unit,
    onDraft: (AdGuardLogFilter) -> Unit,
    onLoadChoices: (AdGuardLogChoiceKind) -> Unit,
    onShow: () -> Unit,
) {
    val draft = state.draft ?: return
    if (page != null) {
        AdGuardFilterChoicePage(
            kind = page,
            draft = draft,
            currentServer = state.account?.profileId.orEmpty(),
            choices = state.choices,
            onDraft = onDraft,
            onLoadChoices = onLoadChoices,
            onBack = { onPage(null) },
        )
        return
    }
    SheetList {
        item(key = "title") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                SheetTitle(stringResource(R.string.adguard_logs_filters), Modifier.weight(1f))
                if (draft.count > 0) {
                    TextButton(onClick = { onDraft(AdGuardLogFilter()) }) { Text(stringResource(R.string.adguard_logs_reset)) }
                }
            }
        }
        itemsIndexed(STATS_FILTERS, key = { _, kind -> kind.name }) { index, kind ->
            val own = if (kind == AdGuardLogFilterKind.Servers) state.account?.profileName else null
            Column(Modifier.padding(bottom = 4.dp)) {
                NavigationSettingRow(
                    title = stringResource(kind.title()),
                    description = draft.chosenText(kind) ?: own ?: stringResource(kind.allLabel()),
                    position = segmentPosition(index, STATS_FILTERS.size),
                    trailing = { SheetChevron() },
                    onClick = { onPage(kind) },
                )
            }
        }
        item(key = "show") {
            Button(
                onClick = onShow,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 52.dp),
            ) {
                Text(
                    text = stringResource(R.string.adguard_logs_show),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

// --- Previews (not seen on a phone) ---

@Preview(name = "AdGuard stats filters · light")
@Preview(name = "AdGuard stats filters · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardStatsFiltersPreview() = AdnsTheme {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        AdGuardStatsSheetContent(
            state = previewStatsState.copy(draft = AdGuardLogFilter(devices = mapOf("d1" to "Pixel 9"))),
            page = null,
            onPage = {},
            onDraft = {},
            onLoadChoices = {},
            onShow = {},
        )
    }
}
