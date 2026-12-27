package org.rafee_m.dnshub.ui.screens.adguard

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardLogResult
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLogsUiState

// What stands between the title and the rows of the Logs tab: search, the filter button, the status, the filters that are set,
// and when the log was last refreshed (plan 2026-12-23-adguard-log-filters, Task 4).

/** What the bar can do; one object, because it is passed through three composables. */
internal class AdGuardLogBarActions(
    val onSearch: (String) -> Unit,
    val onSearchNow: () -> Unit,
    val onStatus: (AdGuardLogResult?) -> Unit,
    val onOpenFilters: () -> Unit,
    val onFilter: (AdGuardLogFilter) -> Unit,
)

@Composable
internal fun AdGuardLogFilterBar(state: AdGuardLogsUiState, actions: AdGuardLogBarActions) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SearchField(state.filter.search, actions, Modifier.weight(1f))
            FilterButton(state.filter.count, actions.onOpenFilters)
        }
        StatusChips(state.filter.status, actions.onStatus)
        if (state.filter.count > 0) SetFilters(state.filter, actions.onFilter)
        RefreshLine(state)
    }
}

/** Looks like the search of the NextDNS Logs tab. */
@Composable
private fun SearchField(text: String, actions: AdGuardLogBarActions, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    TextField(
        value = text,
        onValueChange = actions.onSearch,
        placeholder = { Text(stringResource(R.string.adguard_logs_search)) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = if (text.isEmpty()) {
            null
        } else {
            {
                IconButton(onClick = { actions.onSearch("") }) {
                    Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.adguard_logs_clear_search))
                }
            }
        },
        singleLine = true,
        // Site names: no capital first letter, no dictionary.
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Search,
        ),
        keyboardActions = KeyboardActions(
            onSearch = {
                actions.onSearchNow()
                focus.clearFocus()
            },
        ),
        shape = RoundedCornerShape(12.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = modifier,
    )
}

/** The number on it is how many kinds of filter are set; TalkBack says it as a sentence. */
@Composable
internal fun FilterButton(count: Int, onClick: () -> Unit) {
    val description = if (count == 0) {
        stringResource(R.string.adguard_logs_filters)
    } else {
        pluralStringResource(R.plurals.adguard_logs_filters_set, count, count)
    }
    BadgedBox(badge = { if (count > 0) Badge { Text(count.toString()) } }) {
        FilledTonalIconButton(
            onClick = onClick,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.size(56.dp).semantics { contentDescription = description },
        ) {
            Icon(Icons.Filled.FilterList, contentDescription = null)
        }
    }
}

/** One choice of five, so a group of selectable chips: TalkBack says which one is selected. */
@Composable
private fun StatusChips(status: AdGuardLogResult?, onStatus: (AdGuardLogResult?) -> Unit) {
    val scroll = rememberScrollState()
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fadeWhereMoreFollows(scroll).horizontalScroll(scroll).selectableGroup(),
    ) {
        STATUS_CHOICES.forEach { choice ->
            val chosen = choice == status
            FilterChip(
                selected = chosen,
                onClick = { onStatus(choice) },
                label = { Text(stringResource(choice?.label() ?: R.string.adguard_logs_filter_all)) },
                // The check mark as well as the colour says which one is on.
                leadingIcon = if (chosen) {
                    { Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(FilterChipDefaults.IconSize)) }
                } else {
                    null
                },
                modifier = Modifier.semantics { role = Role.RadioButton },
            )
        }
    }
}

/** `null` = all. What people look for first comes first; "Processed" is nearly everything, so it is last. */
private val STATUS_CHOICES = listOf(
    null, AdGuardLogResult.Blocked, AdGuardLogResult.Unblocked, AdGuardLogResult.Modified, AdGuardLogResult.Processed,
)

/**
 * Fades the end of a sideways scrolling row while something is hidden there. Without it a chip that happens to end at the edge
 * looks like the last one. The picture is drawn on its own layer first (`Offscreen`), so that only the chips fade and not what is
 * behind them. https://developer.android.com/develop/ui/compose/graphics/draw/brush
 */
internal fun Modifier.fadeWhereMoreFollows(scroll: ScrollState): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val width = 40.dp.toPx()
        if (scroll.canScrollForward) {
            val rtl = layoutDirection == LayoutDirection.Rtl
            val brush = if (rtl) {
                Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = width)
            } else {
                Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - width, endX = size.width)
            }
            drawRect(brush, blendMode = BlendMode.DstIn)
        }
    }

/** Why the list is short, always in sight, so it wraps instead of scrolling; a tap takes that filter away. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SetFilters(filter: AdGuardLogFilter, onFilter: (AdGuardLogFilter) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        AdGuardLogFilterKind.entries.forEach { kind ->
            val text = filter.chosenText(kind) ?: return@forEach
            val remove = stringResource(R.string.adguard_logs_remove_filter, text)
            InputChip(
                selected = true,
                onClick = { onFilter(filter.without(kind)) },
                label = { Text(text) },
                trailingIcon = { Icon(Icons.Filled.Clear, contentDescription = null, Modifier.size(InputChipDefaults.IconSize)) },
                modifier = Modifier.semantics { contentDescription = remove },
            )
        }
        TextButton(onClick = { onFilter(AdGuardLogFilter()) }) { Text(stringResource(R.string.adguard_logs_reset)) }
    }
}

@Composable
private fun RefreshLine(state: AdGuardLogsUiState) {
    val interval = state.autoRefresh ?: return
    val readAt = state.readAtMillis ?: return
    if (!state.websiteLog || !state.canGrow) return
    val locale = LocalConfiguration.current.locales[0]
    Text(
        text = if (state.error != null) {
            stringResource(R.string.adguard_logs_refresh_paused)
        } else {
            stringResource(R.string.adguard_logs_refreshed, autoRefreshText(interval), logTime(readAt, locale))
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp),
    )
}
