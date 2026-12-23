package org.rafee_m.dnshub.ui.screens.onboarding

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.activation.ActivationMode
import org.rafee_m.dnshub.data.provider.DnsProviderCatalog
import org.rafee_m.dnshub.data.provider.DnsProviderSelection
import org.rafee_m.dnshub.data.provider.PrivateDnsHostname
import org.rafee_m.dnshub.data.provider.StandardProviderDefinition
import org.rafee_m.dnshub.ui.components.OnboardingTemplate
import org.rafee_m.dnshub.ui.components.RadioSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.StandardBottomBar
import org.rafee_m.dnshub.ui.components.settings.ProviderPresetSelection
import org.rafee_m.dnshub.ui.components.settings.ProviderSelection
import org.rafee_m.dnshub.ui.components.settings.ProviderSelectionAction
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.ui.theme.pageTitle

@Composable
fun OnboardingProviderScreen(
    currentSelection: DnsProviderSelection?,
    onBack: () -> Unit,
    onSelected: (DnsProviderSelection) -> Unit,
    onAdGuardAccount: () -> Unit = {},
    adGuardAccountSelected: Boolean = false,
) {
    val catalog = remember { DnsProviderCatalog.default }
    var isCustomSelected by remember(currentSelection) {
        mutableStateOf(currentSelection is DnsProviderSelection.Custom)
    }
    var customHostname by remember(currentSelection) {
        mutableStateOf(
            (currentSelection as? DnsProviderSelection.Custom)?.hostname.orEmpty()
        )
    }
    val normalizedCustom = remember(customHostname) {
        PrivateDnsHostname.parse(customHostname)?.ascii
    }
    OnboardingTemplate(
        onBackClick = onBack,
        bottomBarContent = {
            StandardBottomBar(
                buttonText = stringResource(R.string.confirm),
                enabled = isCustomSelected && normalizedCustom != null,
                onNextClick = {
                    normalizedCustom?.let {
                        onSelected(DnsProviderSelection.Custom(it))
                    }
                },
                message = "",
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.choose_provider),
                    style = MaterialTheme.typography.pageTitle,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
            ProviderSelection(
                catalog = catalog,
                currentSelection = currentSelection,
                isCustomSelected = isCustomSelected,
                onProviderClick = { action ->
                    isCustomSelected = false
                    onSelected(
                        when (action) {
                            is ProviderSelectionAction.Apply -> action.selection
                            is ProviderSelectionAction.OpenPresets ->
                                DnsProviderSelection.Standard(
                                    action.provider.id,
                                    action.selectedPresetId
                                        ?: action.provider.defaultPresetId,
                                )
                        }
                    )
                },
                customHostname = customHostname,
                onCustomHostnameChange = { customHostname = it },
                onCustomClick = { isCustomSelected = true },
                onCustomConfirm = {
                    normalizedCustom?.let {
                        onSelected(DnsProviderSelection.Custom(it))
                    }
                },
                isCustomHostnameValid = normalizedCustom != null,
                showCustomConfirmButton = false,
                onAdGuardAccountClick = {
                    isCustomSelected = false
                    onAdGuardAccount()
                },
                adGuardAccountSelected = adGuardAccountSelected,
            )
        }
    }
}

@Composable
fun OnboardingPresetScreen(
    provider: StandardProviderDefinition,
    current: DnsProviderSelection.Standard,
    onBack: () -> Unit,
    onSelected: (DnsProviderSelection.Standard) -> Unit,
) {
    var selected by remember(current) { mutableStateOf(current.presetId) }
    OnboardingTemplate(
        onBackClick = onBack,
        bottomBarContent = {
            StandardBottomBar(
                message = stringResource(R.string.choose_preset),
                onNextClick = {
                    onSelected(DnsProviderSelection.Standard(provider.id, selected))
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.choose_preset),
                    style = MaterialTheme.typography.pageTitle,
                    modifier = Modifier.padding(vertical = 20.dp),
                )
            }
            ProviderPresetSelection(
                provider = provider,
                selectedPresetId = selected,
                onPresetClick = { selected = it },
            )
        }
    }
}

@Composable
fun OnboardingActivationModeScreen(
    selectedMode: ActivationMode?,
    onBack: () -> Unit,
    onSelected: (ActivationMode) -> Unit,
) {
    var selected by remember(selectedMode) {
        mutableStateOf(selectedMode ?: ActivationMode.PrivilegedDnsControl)
    }
    OnboardingTemplate(
        onBackClick = onBack,
        bottomBarContent = {
            StandardBottomBar(
                message = stringResource(R.string.choose_activation_mode),
                onNextClick = { onSelected(selected) },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.choose_activation_mode),
                    style = MaterialTheme.typography.pageTitle,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
            item {
                val isSelected = selected == ActivationMode.PrivilegedDnsControl
                RadioSettingRow(
                    title = stringResource(R.string.privileged_dns_control),
                    description = stringResource(R.string.privileged_dns_control_description),
                    selected = isSelected,
                    onClick = { selected = ActivationMode.PrivilegedDnsControl },
                    radio = { _, onClick ->
                        RadioButton(selected = isSelected, onClick = onClick)
                    },
                    position = SegmentPosition.First,
                )
            }
            item {
                val isSelected = selected == ActivationMode.DashboardOnly
                RadioSettingRow(
                    title = stringResource(R.string.dashboard_only_mode),
                    description = stringResource(R.string.dashboard_only_mode_description),
                    selected = isSelected,
                    onClick = { selected = ActivationMode.DashboardOnly },
                    radio = { _, onClick ->
                        RadioButton(selected = isSelected, onClick = onClick)
                    },
                    position = SegmentPosition.Last,
                )
            }
        }
    }
}

@Preview(name = "Providers · light", showBackground = true)
@Preview(name = "Providers · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Providers · 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun OnboardingProviderScreenPreview() {
    AdnsTheme { OnboardingProviderScreen(currentSelection = null, onBack = {}, onSelected = {}) }
}

@Preview(name = "Mode · light", showBackground = true)
@Preview(name = "Mode · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun OnboardingActivationModeScreenPreview() {
    AdnsTheme { OnboardingActivationModeScreen(ActivationMode.DashboardOnly, onBack = {}, onSelected = {}) }
}
