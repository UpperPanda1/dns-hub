package org.rafee_m.dnshub.ui.screens.adguard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.device.AdGuardSecretAddress
import org.rafee_m.dnshub.domain.adguard.AdGuardCounts
import org.rafee_m.dnshub.ui.components.ExpressiveCard
import org.rafee_m.dnshub.ui.components.RadioSettingRow
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.components.settings.LoadingError
import org.rafee_m.dnshub.ui.theme.settingsLabel
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardLoadError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingWriteError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsNotice
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSettingsPageUiState

// Pieces every AdGuard server-settings page shows the same way (moved from the Security page, plan
// 2026-12-18-adguard-user-rules, Task 1): the first load's spinner and error card, a notice card, and the text of a
// write's failure message.

/** The first load's spinner, and the error card (with "Sign in" when AdGuard refused the account); as on Devices. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun LazyListScope.adGuardLoadStateItems(
    state: AdGuardSettingsPageUiState,
    onRetry: () -> Unit,
    onSignInAgain: () -> Unit,
) = adGuardLoadStateItems(state.loading, state.error, onRetry, onSignInAgain)

/** The same, for a page with its own state type (Blocklists: settings and catalog). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun LazyListScope.adGuardLoadStateItems(
    loading: Boolean,
    error: AdGuardLoadError?,
    onRetry: () -> Unit,
    onSignInAgain: () -> Unit,
) {
    if (loading) {
        item {
            Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                CircularWavyProgressIndicator(modifier = Modifier.size(64.dp))
            }
        }
    }
    error?.let { shown ->
        item {
            Column(Modifier.padding(bottom = 16.dp)) {
                when (shown) {
                    AdGuardLoadError.SignedOut -> LoadingError(
                        message = stringResource(R.string.adguard_error_signed_out),
                        onAction = onSignInAgain,
                        actionLabel = stringResource(R.string.sign_in),
                    )
                    AdGuardLoadError.Offline -> LoadingError(
                        message = stringResource(R.string.network_error_please_try_again),
                        onAction = onRetry,
                    )
                    AdGuardLoadError.Unknown -> LoadingError(
                        message = stringResource(R.string.unknown_error),
                        onAction = onRetry,
                    )
                }
            }
        }
    }
}

/**
 * A card with an icon and a short text (e.g. "Blocklists are disabled"). With [actionLabel] and [onAction] it also has
 * a text button, e.g. "Enable" on Parental's sub-pages (plan 2026-12-19-adguard-parental, Task 4).
 */
@Composable
internal fun AdGuardNoticeCard(
    text: String,
    icon: ImageVector,
    actionLabel: String? = null,
    actionEnabled: Boolean = true,
    onAction: (() -> Unit)? = null,
    bottomSpace: Dp = 16.dp,
) {
    Column(Modifier.padding(bottom = bottomSpace)) {
        ExpressiveCard {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                if (actionLabel != null && onAction != null) {
                    TextButton(onClick = onAction, enabled = actionEnabled) { Text(actionLabel) }
                }
            }
        }
    }
}

/** A group's name above its rows or cards, written like the NextDNS settings pages' group labels. */
@Composable
internal fun AdGuardGroupLabel(text: String) = Text(
    text = text,
    style = MaterialTheme.typography.settingsLabel,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(start = 8.dp, bottom = 8.dp).semantics { heading() },
)

/** A group label (and an optional explanation) above its rows, as on the account and device pages. */
@Composable
internal fun AdGuardGroup(title: String, description: String? = null, content: @Composable () -> Unit) {
    Column(Modifier.padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.settingsLabel,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp, bottom = if (description == null) 8.dp else 4.dp).semantics { heading() },
        )
        description?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
            )
        }
        content()
    }
}

/** "Blocked 17 of 2,412 requests", with the phone's own way of writing numbers. */
@Composable
internal fun blockedOfRequests(counts: AdGuardCounts): String {
    val number = remember { NumberFormat.getIntegerInstance() }
    return stringResource(R.string.adguard_home_server_blocked, number.format(counts.blocked), number.format(counts.requests))
}

/** One option of a radio list; [description] says what it does, where the title alone doesn't. */
internal class AdGuardChoice<T>(val value: T, val title: String, val description: String? = null)

/** A radio list for a dialog. It doesn't scroll by itself: a dialog scrolls its whole content, fields included. */
@Composable
internal fun <T> AdGuardRadioRows(options: List<AdGuardChoice<T>>, selected: T?, enabled: Boolean, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEachIndexed { index, option ->
            RadioSettingRow(
                title = option.title,
                description = option.description,
                selected = option.value == selected,
                position = segmentPosition(index, options.size),
                enabled = enabled,
                radio = { isSelected, onClick -> RadioButton(selected = isSelected, onClick = onClick) },
                onClick = { onSelect(option.value) },
            )
        }
    }
}

/** One of a few choices of which exactly one holds; put them into a `Modifier.selectableGroup()`. */
@Composable
internal fun AdGuardChoiceChip(text: String, chosen: Boolean, onClick: () -> Unit) = FilterChip(
    selected = chosen,
    onClick = onClick,
    label = { Text(text) },
    leadingIcon = if (chosen) {
        { Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(FilterChipDefaults.IconSize)) }
    } else {
        null
    },
    modifier = Modifier.semantics { role = Role.RadioButton },
)

/** One address; a tap copies it. The copy icon says so to sight and TalkBack (`Copy` + the label). */
@Composable
internal fun AdGuardAddressRow(
    label: String,
    value: String,
    position: SegmentPosition,
    onCopy: (String) -> Unit,
) {
    ResourceSettingRow(
        title = label,
        description = value,
        position = position,
        trailing = { Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.copy)) },
        alignment = Alignment.CenterVertically,
        onClick = { onCopy(value) },
    )
}

/** Copies an address with a password. Android 13 and newer then leave it out of the preview they show after copying. */
internal fun copySecret(context: Context, address: AdGuardSecretAddress) {
    val clip = ClipData.newPlainText("", address.reveal())
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
}

/** Android's "Share" sheet: the way to another device without typing. */
internal fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null))
}

@Composable
internal fun AdGuardSearchField(query: String, onQueryChange: (String) -> Unit) {
    // Styled as the NextDNS list screens' search (GenericListScreen); shared by Manage blocklists and Parental's
    // Services page (moved from the Blocklists screen, plan 2026-12-19-adguard-parental, Task 4).
    TextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(stringResource(R.string.search)) },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    )
}


/** Shows a settings page's one-off message; it is cleared when it was shown, or when the page goes. */
@Composable
internal fun AdGuardSettingsNoticeEffect(notice: AdGuardSettingsNotice?, host: SnackbarHostState, onShown: () -> Unit) {
    val text = notice?.let { adGuardSettingsNoticeText(it) }
    LaunchedEffect(text) {
        if (text == null) return@LaunchedEffect
        try {
            host.showSnackbar(text)
        } finally {
            onShown()
        }
    }
}

@Composable
internal fun adGuardSettingsNoticeText(notice: AdGuardSettingsNotice): String = when (notice) {
    is AdGuardSettingsNotice.Failed -> stringResource(
        when (notice.error) {
            AdGuardSettingWriteError.Offline -> R.string.network_error_please_try_again
            AdGuardSettingWriteError.NotAllowed -> R.string.adguard_settings_error_not_allowed
            AdGuardSettingWriteError.Gone -> R.string.adguard_settings_error_gone
            AdGuardSettingWriteError.TooManyRequests -> R.string.adguard_add_device_too_many_requests
            AdGuardSettingWriteError.LimitReached -> R.string.adguard_settings_error_limit
            AdGuardSettingWriteError.CommentLimitReached -> R.string.adguard_settings_error_comment_limit
            AdGuardSettingWriteError.Invalid -> R.string.adguard_settings_error_invalid
            AdGuardSettingWriteError.ChangedElsewhere -> R.string.adguard_settings_error_changed_elsewhere
            AdGuardSettingWriteError.Unknown -> R.string.unknown_error
        },
    )
}

/**
 * A server's settings page on the AdGuard DNS website, for what only the website can do (custom blocklists, AdGuard
 * plan §0.12 J5; parental categories, §0.13 K6). [page] is the website's path after `settings/`, e.g. `blocklist` or
 * `parental/categories` (read live 2026-12-19). Opened in the browser, never in the app (no WebView).
 *
 * @param category the page then scrolls to this one, as from the website's own log (read live 2026-12-27).
 */
internal fun adGuardServerSettingsUrl(page: String, serverId: String, category: String? = null) =
    "https://adguard-dns.io/en/dashboard/settings/$page?server_id=${Uri.encode(serverId)}" +
        category?.let { "&parental_category=${Uri.encode(it)}" }.orEmpty()

/** A device's settings page on the website. */
internal fun adGuardDeviceUrl(deviceId: String, serverId: String) =
    "https://adguard-dns.io/en/dashboard/settings/device?device_id=${Uri.encode(deviceId)}&server_id=${Uri.encode(serverId)}"

/** "2 of 5 devices on your plan", under a list; [text] takes the two numbers. */
@Composable
internal fun AdGuardUsageLine(@StringRes text: Int, usage: AdGuardUsage) {
    val format = remember { NumberFormat.getIntegerInstance() }
    Text(
        text = stringResource(text, format.format(usage.used), format.format(usage.limit)),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 8.dp, top = 12.dp),
    )
}

/** "February 1, 2027", as the phone's language writes it. */
@Composable
internal fun adGuardDay(day: LocalDate): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(day, locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale).format(day) }
}
