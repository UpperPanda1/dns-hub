package org.rafee_m.dnshub.ui.screens.onboarding

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.ui.components.OnboardingTemplate
import org.rafee_m.dnshub.ui.components.StandardBottomBar
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.ui.theme.pageTitle
import org.rafee_m.dnshub.viewmodel.PermissionAcquisitionState

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ShizukuActivationScreen(
    state: PermissionAcquisitionState,
    onBack: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    DisposableEffect(Unit) {
        onStart()
        onDispose(onStop)
    }

    OnboardingTemplate(
        onBackClick = onBack,
        bottomBarContent = {
            if (
                state == PermissionAcquisitionState.RequestingShizuku ||
                state == PermissionAcquisitionState.Granting
            ) {
                LinearWavyProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                )
            }
            if (state.canTryAgain) {
                StandardBottomBar(message = "", buttonText = stringResource(R.string.retry), onNextClick = onStart)
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.shizuku),
                style = MaterialTheme.typography.pageTitle,
                modifier = Modifier.padding(top = 16.dp),
            )
            when (state) {
                PermissionAcquisitionState.ShizukuUnavailable -> Text(
                    stringResource(R.string.shizuku_unavailable),
                    color = MaterialTheme.colorScheme.error,
                )

                PermissionAcquisitionState.Denied -> Text(
                    stringResource(R.string.shizuku_permission_denied),
                    color = MaterialTheme.colorScheme.error,
                )

                PermissionAcquisitionState.Failed -> {
                    Text(
                        stringResource(R.string.shizuku_failed),
                        color = MaterialTheme.colorScheme.error,
                    )
                    Text(
                        stringResource(R.string.activation_manufacturer_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                else -> Text(
                    stringResource(R.string.waiting_for_permission),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Something the user can put right, in Shizuku or in the phone's settings, and then come back. */
private val PermissionAcquisitionState.canTryAgain: Boolean
    get() = when (this) {
        PermissionAcquisitionState.ShizukuUnavailable,
        PermissionAcquisitionState.Denied,
        PermissionAcquisitionState.Failed,
        -> true

        PermissionAcquisitionState.Idle,
        PermissionAcquisitionState.WaitingForAdb,
        PermissionAcquisitionState.RequestingShizuku,
        PermissionAcquisitionState.Granting,
        PermissionAcquisitionState.Granted,
        -> false
    }

@Preview(name = "Shizuku failed · light", showBackground = true)
@Preview(name = "Shizuku failed · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Shizuku failed · 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun ShizukuActivationFailedPreview() {
    AdnsTheme { ShizukuActivationScreen(PermissionAcquisitionState.Failed, onBack = {}, onStart = {}, onStop = {}) }
}
