package org.rafee_m.dnshub.ui.screens.settings

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.account.moved
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.components.shape
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.AccountsViewModel

/** Settings → Change Account → Custom: the accounts in the user's own order (owner, 2026-12-31). */
@Composable
fun AccountOrderScreen(onBack: () -> Unit) {
    val viewModel: AccountsViewModel = viewModel(factory = AccountsViewModel.Factory)
    val state by viewModel.state.collectAsState()
    AccountOrderContent(state.customOrder, state.failedReorders, onReorder = viewModel::reorder, onBack = onBack)
}

/**
 * @param accounts as they are stored.
 * @param failedReorders goes up each time an order couldn't be stored; the stored one is then shown again.
 * @param onReorder the whole new order, once the finger lets go: writing on the way would only be work for the disk.
 */
@Composable
internal fun AccountOrderContent(
    accounts: List<Account>,
    failedReorders: Int,
    onReorder: (List<AccountId>) -> Unit,
    onBack: () -> Unit,
) {
    val stored = accounts.map { it.id }
    // What is on screen while a row is dragged. It starts over from what is stored when that changes, or when storing it failed.
    var order by remember(stored, failedReorders) { mutableStateOf(stored) }
    val byId = accounts.associateBy { it.id }
    val rows = order.mapNotNull(byId::get)
    val save by rememberUpdatedState({ if (order != stored) onReorder(order) })
    val move by rememberUpdatedState({ dragged: String, target: String ->
        order = order.moved(order.indexOfFirst { it.value == dragged }, order.indexOfFirst { it.value == target })
    })

    val list = rememberLazyListState()
    val known by rememberUpdatedState(byId)
    val drag = remember(list) {
        RowDrag(list, isRow = { key -> key is String && AccountId(key) in known }, onMove = { dragged, target -> move(dragged, target) })
    }
    val density = LocalDensity.current
    LaunchedEffect(drag, drag.dragged != null) {
        if (drag.dragged != null) with(density) { drag.scrollAtEdges(zone = 72.dp.toPx(), fastest = 10.dp.toPx()) }
    }

    val snackbar = remember { SnackbarHostState() }
    val failedBefore = remember { failedReorders }
    val notSaved = stringResource(R.string.account_order_not_saved)
    LaunchedEffect(failedReorders) { if (failedReorders > failedBefore) snackbar.showSnackbar(notSaved) }

    SettingsScreenScaffold(
        onBack = onBack,
        title = stringResource(R.string.account_order_title),
        description = stringResource(R.string.account_order_description),
        snackbarHostState = snackbar,
        scrollState = list,
    ) {
        itemsIndexed(rows, key = { _, account -> account.id.value }) { index, account ->
            val id = account.id.value
            val held = drag.dragged == id
            AccountOrderRow(
                account = account,
                index = index,
                count = rows.size,
                held = held,
                onMove = { by ->
                    order = order.moved(index, index + by)
                    save()
                },
                // At once, without the few pixels a finger normally has to move first: a handle is for nothing else, and the row would
                // lag behind the finger by them.
                handle = Modifier.draggable(
                    state = rememberDraggableState(drag::by),
                    orientation = Orientation.Vertical,
                    startDragImmediately = true,
                    onDragStarted = { drag.start(id) },
                    onDragStopped = {
                        drag.stop()
                        save()
                    },
                ),
                modifier = (if (held) Modifier.zIndex(1f) else Modifier.animateItem())
                    .graphicsLayer { translationY = drag.shiftOf(id) },
            )
        }
    }
}

/**
 * One account with its handle. Not one of the app's setting rows: those can be tapped, and a screen reader would offer it here too.
 *
 * Dragging is nothing for a screen reader, so the row offers "Move up" and "Move down" among its actions and says its place.
 *
 * @param handle what makes the handle at the end of the row draggable.
 */
@Composable
private fun AccountOrderRow(
    account: Account,
    index: Int,
    count: Int,
    held: Boolean,
    onMove: (by: Int) -> Unit,
    modifier: Modifier = Modifier,
    handle: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val up = stringResource(R.string.account_move_up)
    val down = stringResource(R.string.account_move_down)
    val place = stringResource(R.string.account_position, index + 1, count)
    // Between the rows is a gap of 4 dp, part of the row so that its height is its whole place in the list.
    Box(modifier.padding(bottom = 4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    color = if (held) colors.secondaryContainer else colors.surfaceContainer,
                    shape = (if (held) SegmentPosition.Single else segmentPosition(index, count)).shape(),
                )
                .semantics(mergeDescendants = true) {
                    stateDescription = place
                    customActions = listOfNotNull(
                        CustomAccessibilityAction(up) { onMove(-1); true }.takeIf { index > 0 },
                        CustomAccessibilityAction(down) { onMove(1); true }.takeIf { index < count - 1 },
                    )
                }
                .padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(accountName(account), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.onSurface)
                Text(accountDescription(account), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Box(handle.size(48.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.DragHandle, contentDescription = null, tint = colors.onSurfaceVariant)
            }
        }
    }
}

@Preview(name = "Custom order · light", showBackground = true)
@Preview(name = "Custom order · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Custom order · 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun AccountOrderPreview() = AdnsTheme {
    AccountOrderContent(
        accounts = listOf(
            Account(AccountId("1"), DnsService.NEXTDNS, "alice@example.com", "abc123", "Home", signedIn = true),
            Account(AccountId("2"), DnsService.ADGUARD, "bob@example.com", "1", "Default", signedIn = true),
            Account(AccountId("3"), DnsService.NEXTDNS, null, "def456", "Kids", signedIn = false),
        ),
        failedReorders = 0,
        onReorder = {},
        onBack = {},
    )
}
