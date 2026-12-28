package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklistCategory
import org.rafee_m.dnshub.data.adguard.settings.AdGuardCustomListState
import org.rafee_m.dnshub.domain.adguard.ADGUARD_LIST_DESCRIPTION_MAX
import org.rafee_m.dnshub.ui.components.ActionSettingRow
import org.rafee_m.dnshub.ui.components.dialogs.DestructiveConfirmationDialog
import org.rafee_m.dnshub.ui.components.dialogs.FormDialog
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardListChange
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardListRemoval

/**
 * What there is to know about one blocklist, and for an own one to change (plan 2026-12-27-adguard-custom-blocklists, Tasks 5 and 6). The
 * website puts its links and icons on every row; here a tap on the row opens them, large enough for a finger.
 *
 * @param canManage the list is an own one and the account may use the website's calls.
 * @param onOpen a web address, for the browser.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AdGuardBlocklistSheet(
    list: AdGuardBlocklist,
    canManage: Boolean,
    onOpen: (String) -> Unit,
    onChange: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) = ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
) {
    AdGuardBlocklistDetails(list, canManage, onOpen, onChange, onRemove)
}

@Composable
internal fun AdGuardBlocklistDetails(
    list: AdGuardBlocklist,
    canManage: Boolean,
    onOpen: (String) -> Unit,
    onChange: () -> Unit,
    onRemove: () -> Unit,
) = Column(
    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Text(list.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
    list.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    blocklistDetails(list)?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val rows = listOfNotNull(
        list.homepage?.takeIf(::isWebAddress)?.let { SheetAction(R.string.adguard_blocklist_homepage, it, Icons.Filled.Home, website = true) { onOpen(it) } },
        // One with a login comes masked, and the browser couldn't open that.
        list.source?.takeIf(::isWebAddress)?.let { SheetAction(R.string.adguard_blocklist_source, it, Icons.Filled.Link, website = true) { onOpen(it) } },
        if (canManage) SheetAction(R.string.adguard_custom_list_edit, null, Icons.Filled.Edit, onClick = onChange) else null,
        if (canManage) SheetAction(R.string.adguard_custom_list_remove, null, Icons.Filled.Delete, onClick = onRemove) else null,
    )
    list.source?.takeUnless(::isWebAddress)?.let {
        Text(
            text = stringResource(R.string.adguard_blocklist_source_text, it),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        rows.forEachIndexed { index, row ->
            ActionSettingRow(
                title = stringResource(row.title),
                description = row.description,
                position = segmentPosition(index, rows.size),
                leading = { Icon(row.icon, contentDescription = null) },
                trailing = {
                    Icon(if (row.website) Icons.AutoMirrored.Outlined.OpenInNew else Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                },
                onClick = row.onClick,
            )
        }
    }
}

private class SheetAction(
    val title: Int,
    val description: String?,
    val icon: ImageVector,
    val website: Boolean = false,
    val onClick: () -> Unit,
)

/** Only what a browser opens; the address comes from the network, or from whoever typed it. */
private fun isWebAddress(address: String): Boolean =
    (address.startsWith("https://", ignoreCase = true) || address.startsWith("http://", ignoreCase = true)) && "***@" !in address

/** The website's "Edit custom blocklist": name and description. The address can't be changed there either. */
@Composable
internal fun AdGuardListChangeDialog(
    change: AdGuardListChange,
    onName: (String) -> Unit,
    onDescription: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) = FormDialog(
    title = stringResource(R.string.adguard_custom_list_edit_title),
    confirmLabel = stringResource(R.string.save),
    submitting = change.busy,
    confirmEnabled = change.canSave,
    errorMessage = change.problem?.let { stringResource(it.text) },
    onConfirm = onSave,
    onDismiss = onDismiss,
) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = change.name,
            onValueChange = onName,
            label = { Text(stringResource(R.string.adguard_custom_list_name)) },
            enabled = !change.busy,
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = change.description,
            onValueChange = onDescription,
            label = { Text(stringResource(R.string.adguard_custom_list_description)) },
            enabled = !change.busy,
            maxLines = 4,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            supportingText = if (change.description.isEmpty()) null else ({ Text("${change.description.length}/$ADGUARD_LIST_DESCRIPTION_MAX") }),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun AdGuardListRemovalDialog(removal: AdGuardListRemoval, onConfirm: () -> Unit, onDismiss: () -> Unit) = DestructiveConfirmationDialog(
    title = stringResource(R.string.adguard_custom_list_remove_title),
    body = stringResource(R.string.adguard_custom_list_remove_body, removal.list.name),
    confirmLabel = stringResource(R.string.adguard_custom_list_remove_confirm),
    submitting = removal.busy,
    errorMessage = removal.problem?.let { stringResource(it.text) },
    onConfirm = onConfirm,
    onDismiss = onDismiss,
)

// --- Previews ---

private val previewOwn = AdGuardBlocklist(
    "custom_1", "Family list", "Kept by hand", 40, System.currentTimeMillis() - 7_200_000L, customState = AdGuardCustomListState.OverLimit,
    source = "https://example.org/list.txt",
)

private val previewAdGuards = AdGuardBlocklist(
    "adguard_dns_filter", "AdGuard DNS filter", "Ads and trackers, simplified for DNS-level blocking", 207_344, System.currentTimeMillis() - 7_200_000L,
    AdGuardBlocklistCategory.General, homepage = "https://example.org/", source = "https://example.org/filter.txt",
)

@Composable
private fun PreviewSheet(list: AdGuardBlocklist, canManage: Boolean = list.custom) = AdnsTheme {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { AdGuardBlocklistDetails(list, canManage, {}, {}, {}) }
}

@Preview(name = "Own blocklist sheet · light")
@Preview(name = "Own blocklist sheet · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Own blocklist sheet · 200 % font", fontScale = 2f)
@Composable
private fun AdGuardOwnListSheetPreview() = PreviewSheet(previewOwn)

@Preview(name = "Own blocklist sheet · login, API key")
@Composable
private fun AdGuardOwnListLoginSheetPreview() = PreviewSheet(previewOwn.copy(source = "https://***@example.org/list.txt"), canManage = false)

@Preview(name = "AdGuard's blocklist sheet · light")
@Preview(name = "AdGuard's blocklist sheet · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardBlocklistSheetPreview() = PreviewSheet(previewAdGuards)

@Preview(name = "Edit custom blocklist · light", showBackground = true)
@Preview(name = "Edit custom blocklist · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardListChangeDialogPreview() = AdnsTheme { AdGuardListChangeDialog(AdGuardListChange(previewOwn), {}, {}, {}, {}) }

@Preview(name = "Remove blocklist? · light", showBackground = true)
@Preview(name = "Remove blocklist? · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardListRemovalDialogPreview() = AdnsTheme { AdGuardListRemovalDialog(AdGuardListRemoval(previewOwn), {}, {}) }
