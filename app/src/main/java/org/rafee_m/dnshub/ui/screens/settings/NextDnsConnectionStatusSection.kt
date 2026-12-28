package org.rafee_m.dnshub.ui.screens.settings

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.Locales
import org.rafee_m.dnshub.data.nextdns.api.NextDnsProfile
import org.rafee_m.dnshub.data.nextdns.connection.NextDnsConnectionStatus
import org.rafee_m.dnshub.domain.nextdns.PhoneProfileUse
import org.rafee_m.dnshub.ui.components.ExpressiveCard
import org.rafee_m.dnshub.ui.components.ExpressiveCardHeader

@Composable
fun NextDnsConnectionStatusSection(
    status: NextDnsConnectionStatus?,
    profiles: List<NextDnsProfile>,
    refreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    /** The phone part (Slice 5): whether the phone uses the configured profile, and the button to make it so. */
    phoneProfileUse: PhoneProfileUse = PhoneProfileUse.NoConfiguredProfile,
    applying: Boolean = false,
    onUseOnThisPhone: () -> Unit = {},
    privateDnsOn: Boolean? = null,
    onOpenHome: () -> Unit = {},
) {
    ExpressiveCard {
        ExpressiveCardHeader(
            title = connectionTitle(status),
            description = connectionDescription(status, profiles),
            trailing = if (onRefresh != null) {
                {
                    IconButton(
                        onClick = onRefresh,
                        enabled = !refreshing,
                    ) {
                        if (refreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else null,
        )
        PhoneProfileUseRow(phoneProfileUse, applying, onUseOnThisPhone, privateDnsOn, onOpenHome)
    }
}

@Composable
private fun statusIcon(status: NextDnsConnectionStatus?): ImageVector = when (status) {
    null -> Icons.Filled.Refresh
    is NextDnsConnectionStatus.UsingSelectedProfile -> Icons.Filled.CheckCircle
    is NextDnsConnectionStatus.UsingDifferentProfile -> Icons.Filled.SyncProblem
    is NextDnsConnectionStatus.UsingNextDnsWithoutProfile -> Icons.Filled.Info
    is NextDnsConnectionStatus.NotUsingNextDns -> Icons.Filled.Dns
    is NextDnsConnectionStatus.Offline -> Icons.Filled.WifiOff
    is NextDnsConnectionStatus.Unavailable -> Icons.Filled.Error
}

@Composable
private fun statusIconColor(status: NextDnsConnectionStatus?): Color = when (status) {
    null -> MaterialTheme.colorScheme.onSurfaceVariant
    is NextDnsConnectionStatus.UsingSelectedProfile -> MaterialTheme.colorScheme.primary
    is NextDnsConnectionStatus.UsingDifferentProfile -> MaterialTheme.colorScheme.tertiary
    is NextDnsConnectionStatus.UsingNextDnsWithoutProfile -> MaterialTheme.colorScheme.secondary
    is NextDnsConnectionStatus.NotUsingNextDns -> MaterialTheme.colorScheme.error
    is NextDnsConnectionStatus.Offline -> MaterialTheme.colorScheme.onSurfaceVariant
    is NextDnsConnectionStatus.Unavailable -> MaterialTheme.colorScheme.error
}

@Composable
private fun connectionTitle(status: NextDnsConnectionStatus?): String = when (status) {
    null -> stringResource(R.string.nextdns_checking_connection)
    is NextDnsConnectionStatus.UsingSelectedProfile ->
        Locales.getString("setup", "status", "ok", "primary")
    is NextDnsConnectionStatus.UsingNextDnsWithoutProfile ->
        Locales.getString("setup", "status", "mismatch", "withoutConfiguration", "primary")
    is NextDnsConnectionStatus.UsingDifferentProfile ->
        Locales.getString("setup", "status", "mismatch", "withConfiguration", "primary")
    is NextDnsConnectionStatus.NotUsingNextDns ->
        Locales.getString("setup", "status", "unconfigured", "primary")
    is NextDnsConnectionStatus.Offline -> stringResource(R.string.nextdns_connection_offline)
    is NextDnsConnectionStatus.Unavailable ->
        Locales.getString("setup", "status", "error", "primary")
}

@Composable
private fun connectionDescription(
    status: NextDnsConnectionStatus?,
    profiles: List<NextDnsProfile>,
): String = when (status) {
    null -> stringResource(R.string.nextdns_checking_connection_description)
    is NextDnsConnectionStatus.UsingSelectedProfile ->
        Locales.getString("setup", "status", "ok", "secondary")
    is NextDnsConnectionStatus.UsingNextDnsWithoutProfile -> Locales.getString(
        "setup", "status", "mismatch", "withoutConfiguration", "secondary", "clients"
    )
    is NextDnsConnectionStatus.UsingDifferentProfile -> {
        val profileName = profiles.firstOrNull {
            it.fingerprint == status.profileFingerprint
        }?.name
        if (profileName != null) {
            Locales.getPlainString(
                path = arrayOf(
                    "setup",
                    "status",
                    "mismatch",
                    "withConfiguration",
                    "secondary",
                    "sameAccount",
                ),
                values = mapOf("name" to profileName),
            )
        } else {
            Locales.getString(
                "setup",
                "status",
                "mismatch",
                "withConfiguration",
                "secondary",
                "otherAccount",
            )
        }
    }
    is NextDnsConnectionStatus.NotUsingNextDns -> Locales.getPlainString(
        path = arrayOf("setup", "status", "unconfigured", "secondary"),
        values = mapOf(
            "resolver" to (
                status.resolverName ?: status.probe.resolver
                    ?: stringResource(R.string.nextdns_unknown_resolver)
                )
        ),
    )
    is NextDnsConnectionStatus.Offline ->
        stringResource(R.string.nextdns_connection_offline_description)
    is NextDnsConnectionStatus.Unavailable ->
        Locales.getString("setup", "status", "error", "secondary")
}
