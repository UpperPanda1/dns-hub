package org.rafee_m.dnshub.ui.screens.adguard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.ui.components.ExpressiveCard
import org.rafee_m.dnshub.ui.components.settings.LoadingError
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

@Composable
internal fun AdGuardNoticeCard(text: String, icon: ImageVector) {
    Column(Modifier.padding(bottom = 16.dp)) {
        ExpressiveCard {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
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
            AdGuardSettingWriteError.Invalid -> R.string.adguard_settings_error_invalid
            AdGuardSettingWriteError.ChangedElsewhere -> R.string.adguard_settings_error_changed_elsewhere
            AdGuardSettingWriteError.Unknown -> R.string.unknown_error
        },
    )
}
