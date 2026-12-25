package org.rafee_m.dnshub.ui.screens.adguard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.data.adguard.device.linkType
import org.rafee_m.dnshub.domain.adguard.AdGuardLinkInput
import org.rafee_m.dnshub.domain.adguard.AdGuardLinkNameError
import org.rafee_m.dnshub.domain.adguard.AdGuardLinkProtocol
import org.rafee_m.dnshub.domain.adguard.autoConnectLink
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.theme.AdnsTheme

/**
 * Makes the link with which another device adds itself to the server (plan 2026-12-25-adguard-advanced, Task 4; website: "Link
 * generator and instructions"). Nothing is asked or created at AdGuard: the device appears with its first request.
 *
 * Shown only while "Connect devices automatically" is on, because without it a link works unfiltered; [autoConnectLink] checks
 * that once more.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AdGuardLinkSheet(autoConnect: Boolean?, serverId: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val copied = stringResource(R.string.copied_to_clipboard)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        AdGuardLinkContent(
            autoConnect = autoConnect,
            serverId = serverId,
            onCopy = { link ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("link", link))
                Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
            },
        )
    }
}

@Composable
internal fun AdGuardLinkContent(autoConnect: Boolean?, serverId: String, onCopy: (String) -> Unit, initialName: String = "") {
    var type by rememberSaveable { mutableStateOf(AdGuardDeviceType.Android) }
    var protocol by rememberSaveable { mutableStateOf(AdGuardLinkProtocol.DoT) }
    var name by rememberSaveable { mutableStateOf(initialName) }
    val link = autoConnectLink(autoConnect, protocol, type.linkType, serverId, name)
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
    ) {
        SheetTitle(stringResource(R.string.adguard_advanced_link))
        Hint(stringResource(R.string.adguard_advanced_link_description))
        ChipGroup(stringResource(R.string.adguard_device_type)) {
            AdGuardDeviceType.entries.forEach { AdGuardChoiceChip(typeLabel(it), it == type) { type = it } }
        }
        ChipGroup(stringResource(R.string.adguard_advanced_link_protocol)) {
            AdGuardLinkProtocol.entries.forEach { AdGuardChoiceChip(stringResource(it.label()), it == protocol) { protocol = it } }
        }
        val problem = (link as? AdGuardLinkInput.Invalid)?.let { stringResource(it.error.message()) }
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(R.string.adguard_device_name)) },
            isError = problem != null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done,
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics { if (problem != null) error(problem) },
            supportingText = { Text(problem ?: stringResource(R.string.adguard_advanced_link_name_hint)) },
        )
        if (link is AdGuardLinkInput.Valid) {
            LinkRows(link, protocol, forAndroid = type == AdGuardDeviceType.Android, onCopy)
            Hint(stringResource(R.string.adguard_advanced_link_use))
        }
        Hint(stringResource(R.string.adguard_advanced_link_wait))
        Hint(stringResource(R.string.adguard_advanced_link_full))
    }
}

/** The link; a tap copies it. For Android with DNS-over-TLS first the name alone, because its Private DNS setting takes only that. */
@Composable
private fun LinkRows(link: AdGuardLinkInput.Valid, protocol: AdGuardLinkProtocol, forAndroid: Boolean, onCopy: (String) -> Unit) {
    val rows = listOfNotNull(
        link.hostname?.takeIf { forAndroid }?.let { stringResource(R.string.adguard_device_private_dns_hostname) to it },
        stringResource(protocol.label()) to link.address,
    )
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        rows.forEachIndexed { index, (label, value) -> AdGuardAddressRow(label, value, segmentPosition(index, rows.size), onCopy) }
    }
}

@Composable
private fun ChipGroup(title: String, chips: @Composable () -> Unit) = Column(Modifier.padding(top = 16.dp)) {
    AdGuardGroupLabel(title)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.selectableGroup().padding(horizontal = 4.dp)) { chips() }
}

@Composable
private fun Hint(text: String) = Text(
    text = text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp),
)

private fun AdGuardLinkProtocol.label(): Int = when (this) {
    AdGuardLinkProtocol.DoT -> R.string.adguard_dns_over_tls
    AdGuardLinkProtocol.DoH -> R.string.adguard_dns_over_https
    AdGuardLinkProtocol.DoQ -> R.string.adguard_dns_over_quic
}

private fun AdGuardLinkNameError.message(): Int = when (this) {
    AdGuardLinkNameError.Characters -> R.string.adguard_advanced_link_error_characters
    AdGuardLinkNameError.Hyphen -> R.string.adguard_advanced_link_error_hyphen
    AdGuardLinkNameError.TooLong -> R.string.adguard_advanced_link_error_long
}

// --- Previews (not seen on a phone; plan Task 4) ---

@Composable
private fun PreviewLink(name: String) = AdnsTheme {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        AdGuardLinkContent(autoConnect = true, serverId = "d37dacd6", onCopy = {}, initialName = name)
    }
}

@Preview(name = "AdGuard link · light", heightDp = 900)
@Preview(name = "AdGuard link · dark", heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLinkPreview() = PreviewLink("Living room TV")

@Preview(name = "AdGuard link, wrong name · light", heightDp = 900)
@Preview(name = "AdGuard link, wrong name · dark", heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardLinkWrongPreview() = PreviewLink("Büro")

@Preview(name = "AdGuard link · 200 % font", heightDp = 1700, widthDp = 360, fontScale = 2f)
@Composable
private fun AdGuardLinkLargeFontPreview() = PreviewLink("Living room TV")
