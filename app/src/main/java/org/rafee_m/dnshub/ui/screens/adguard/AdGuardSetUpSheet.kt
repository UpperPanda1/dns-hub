package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.device.AdGuardDedicatedAddresses
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceAddresses
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceDetail
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.data.adguard.device.linkType
import org.rafee_m.dnshub.data.provider.PrivateDnsHostname
import org.rafee_m.dnshub.domain.adguard.AdGuardSetUpWay
import org.rafee_m.dnshub.domain.adguard.setUpWays
import org.rafee_m.dnshub.ui.components.NavigationSettingRow
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.theme.AdnsTheme

/** What the sheet can do; part of [AdGuardDeviceActions]. */
class AdGuardSetUpActions(
    val onCopy: (String) -> Unit = {},
    val onShare: (String) -> Unit = {},
    val onProfile: () -> Unit = {},
    val onGuide: () -> Unit = {},
    val onLinkedIp: () -> Unit = {},
)

/**
 * "Set up this device" (plan 2026-12-26-adguard-device-extras, Task 5): the website's second step after adding a device. It shows only
 * what this kind of device can use, says where to enter it, and leads to AdGuard's own guide for the rest.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AdGuardSetUpSheet(
    detail: AdGuardDeviceDetail,
    dedicated: AdGuardDedicatedAddresses?,
    actions: AdGuardSetUpActions,
    linksInApp: Boolean,
    onDismiss: () -> Unit,
) = ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
) {
    AdGuardSetUpContent(detail, dedicated, actions, linksInApp)
}

/** One thing to enter on the device. */
private class SetUpRow(@StringRes val title: Int, val address: String)

/** @param linksInApp the page "Linked IPv4 address" can be used; with an API key its row opens the website. */
@Composable
internal fun AdGuardSetUpContent(
    detail: AdGuardDeviceDetail,
    dedicated: AdGuardDedicatedAddresses?,
    actions: AdGuardSetUpActions,
    linksInApp: Boolean = true,
) {
    val type = detail.device.type
    val ways = setUpWays(type.linkType, detail.device.dohPasswordOnly == true)
    val links = AdGuardSetUpWay.LinkedIp in ways
    val profile = AdGuardSetUpWay.AppleProfile in ways
    val rows = ways.flatMap { way ->
        when (way) {
            AdGuardSetUpWay.PrivateDnsHostname ->
                listOfNotNull(detail.device.privateDnsHost?.let { SetUpRow(R.string.adguard_device_private_dns_hostname, it.ascii) })
            AdGuardSetUpWay.DohAddress -> listOfNotNull(detail.addresses.dnsOverHttps?.let { SetUpRow(R.string.adguard_dns_over_https, it) })
            AdGuardSetUpWay.DotAddress -> listOfNotNull(detail.addresses.dnsOverTls?.let { SetUpRow(R.string.adguard_dns_over_tls, it) })
            AdGuardSetUpWay.PlainAddresses ->
                dedicated?.ipv4.orEmpty().map { SetUpRow(R.string.adguard_device_dedicated_ipv4, it) } +
                    dedicated?.ipv6.orEmpty().map { SetUpRow(R.string.adguard_device_dedicated_ipv6, it) }
            // Ways to another page, not something to enter: their rows stand by themselves.
            AdGuardSetUpWay.LinkedIp, AdGuardSetUpWay.AppleProfile -> emptyList()
        }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
        SheetTitle(stringResource(R.string.adguard_set_up_title, detail.device.name))
        Text(
            // "Enter this name" makes no sense without one.
            text = stringResource(
                when {
                    rows.isNotEmpty() || ways.firstOrNull() == AdGuardSetUpWay.AppleProfile -> type.setUpSteps()
                    links -> R.string.adguard_set_up_link_only
                    else -> R.string.adguard_set_up_none
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 16.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // The best way first: for a TV that is an address, for everything else Apple makes the profile.
            val profileFirst = profile && ways.first() == AdGuardSetUpWay.AppleProfile
            val before = if (profileFirst) 1 else 0
            val size = rows.size + 1 + (if (links) 1 else 0) + if (profile) 1 else 0
            if (profileFirst) ProfileRow(segmentPosition(0, size), R.string.adguard_set_up_profile_description, actions.onProfile)
            rows.forEachIndexed { index, row -> AddressRow(row.title, row.address, segmentPosition(before + index, size), actions) }
            if (links) {
                NavigationSettingRow(
                    title = stringResource(R.string.adguard_link_title),
                    description = stringResource(if (linksInApp) R.string.adguard_link_row else R.string.adguard_clear_api_key),
                    position = segmentPosition(rows.size, size),
                    trailing = {
                        Icon(if (linksInApp) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null)
                    },
                    onClick = actions.onLinkedIp,
                )
            }
            if (profile && !profileFirst) ProfileRow(segmentPosition(size - 2, size), R.string.adguard_profile_tv_description, actions.onProfile)
            NavigationSettingRow(
                title = stringResource(R.string.adguard_set_up_guide),
                description = stringResource(R.string.adguard_set_up_guide_description),
                position = segmentPosition(size - 1, size),
                trailing = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null) },
                onClick = actions.onGuide,
            )
        }
        Text(
            text = stringResource(R.string.adguard_set_up_done),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 16.dp),
        )
    }
}

@Composable
private fun ProfileRow(position: SegmentPosition, @StringRes description: Int, onOpen: () -> Unit) = NavigationSettingRow(
    title = stringResource(R.string.adguard_profile_title),
    description = stringResource(description),
    position = position,
    trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
    onClick = onOpen,
)

/** Sharing comes first here: the address is needed on another device. */
@Composable
private fun AddressRow(@StringRes title: Int, address: String, position: SegmentPosition, actions: AdGuardSetUpActions) = ResourceSettingRow(
    title = stringResource(title),
    description = address,
    position = position,
    alignment = Alignment.CenterVertically,
    trailing = {
        Row {
            IconButton(onClick = { actions.onCopy(address) }) { Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.copy)) }
            IconButton(onClick = { actions.onShare(address) }) { Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.adguard_share)) }
        }
    },
    onClick = { actions.onShare(address) },
)

/** Where to enter it, after AdGuard's guides (read 2026-12-26). */
@StringRes
private fun AdGuardDeviceType.setUpSteps(): Int = when (this) {
    AdGuardDeviceType.Android -> R.string.adguard_set_up_android
    AdGuardDeviceType.Ios, AdGuardDeviceType.Mac -> R.string.adguard_set_up_apple
    AdGuardDeviceType.Windows -> R.string.adguard_set_up_windows
    AdGuardDeviceType.SmartTv, AdGuardDeviceType.GameConsole -> R.string.adguard_set_up_plain
    AdGuardDeviceType.Router, AdGuardDeviceType.Linux, AdGuardDeviceType.Other -> R.string.adguard_set_up_other
}

/** AdGuard's guide for this kind of device, opened in the browser; every address checked 2026-12-26. */
internal fun AdGuardDeviceType.guideUrl(): String = "https://adguard-dns.io/kb/private-dns/connect-devices/" + when (this) {
    AdGuardDeviceType.Android -> "mobile-and-desktop/android/"
    AdGuardDeviceType.Ios -> "mobile-and-desktop/ios/"
    AdGuardDeviceType.Mac -> "mobile-and-desktop/macos/"
    AdGuardDeviceType.Windows -> "mobile-and-desktop/windows/"
    AdGuardDeviceType.Linux -> "mobile-and-desktop/linux/"
    AdGuardDeviceType.Router -> "routers/"
    AdGuardDeviceType.GameConsole -> "game-consoles/"
    AdGuardDeviceType.SmartTv, AdGuardDeviceType.Other -> ""
}

// --- Previews (not seen on a phone) ---

@Composable
private fun PreviewSetUp(type: AdGuardDeviceType, name: String) = AdnsTheme {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        AdGuardSetUpContent(
            detail = AdGuardDeviceDetail(
                AdGuardDevice("d1", name, type, "s1", true, PrivateDnsHostname.parse("d1.d.adguard-dns.com"), false, false),
                AdGuardDeviceAddresses("tls://d1.d.adguard-dns.com", "https://d.adguard-dns.com/dns-query/d1", "quic://d1.d.adguard-dns.com"),
            ),
            dedicated = AdGuardDedicatedAddresses(emptyList(), listOf("2001:db8:c000::d1", "2001:db8:c000::1:d1")),
            actions = AdGuardSetUpActions(),
        )
    }
}

@Preview(name = "AdGuard set up · Android", heightDp = 700)
@Composable
private fun AdGuardSetUpAndroidPreview() = PreviewSetUp(AdGuardDeviceType.Android, "Tablet")

@Preview(name = "AdGuard set up · iPhone · light", heightDp = 800)
@Preview(name = "AdGuard set up · iPhone · dark", heightDp = 800, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "AdGuard set up · iPhone · 200 % font", heightDp = 1500, widthDp = 360, fontScale = 2f)
@Composable
private fun AdGuardSetUpIphonePreview() = PreviewSetUp(AdGuardDeviceType.Ios, "Mia’s iPhone")

@Preview(name = "AdGuard set up · Windows", heightDp = 700)
@Composable
private fun AdGuardSetUpWindowsPreview() = PreviewSetUp(AdGuardDeviceType.Windows, "Living room PC")

@Preview(name = "AdGuard set up · TV", heightDp = 700)
@Composable
private fun AdGuardSetUpTvPreview() = PreviewSetUp(AdGuardDeviceType.SmartTv, "Living room TV")

@Preview(name = "AdGuard set up · router", heightDp = 800)
@Composable
private fun AdGuardSetUpRouterPreview() = PreviewSetUp(AdGuardDeviceType.Router, "Router")
