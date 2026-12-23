package org.rafee_m.dnshub.ui.components.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.provider.DnsProviderCatalog
import org.rafee_m.dnshub.data.provider.DnsProviderSelection
import org.rafee_m.dnshub.data.provider.ProviderDefinition
import org.rafee_m.dnshub.data.provider.ResolverPresetId
import org.rafee_m.dnshub.data.provider.StandardProviderDefinition
import org.rafee_m.dnshub.data.provider.providerId
import org.rafee_m.dnshub.ui.components.RadioSettingRow
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.segmentPosition

fun LazyListScope.ProviderSelection(
    catalog: DnsProviderCatalog,
    currentSelection: DnsProviderSelection?,
    isCustomSelected: Boolean,
    onProviderClick: (ProviderSelectionAction) -> Unit,
    customHostname: String,
    onCustomHostnameChange: (String) -> Unit,
    onCustomClick: () -> Unit,
    onCustomConfirm: () -> Unit,
    isCustomHostnameValid: Boolean,
    showCustomConfirmButton: Boolean = true,
    /** First run only: a row below NextDNS that signs in to an AdGuard DNS account; `null` leaves it out. */
    onAdGuardAccountClick: (() -> Unit)? = null,
    adGuardAccountSelected: Boolean = false,
) {
    // The AdGuard device this phone uses (D19) is never offered in the list, but when it is the current choice it is
    // shown on top as selected, so the page never looks as if nothing were chosen. Choosing it again happens on the
    // device's page; any row below switches away from it.
    val unlisted = currentUnlistedProvider(catalog, currentSelection)
    val offset = if (unlisted != null) 1 else 0
    val total = offset + catalog.listedProviders.size + 1 + if (onAdGuardAccountClick != null) 1 else 0
    val nextDnsIndex = catalog.listedProviders.indexOfFirst { it.id == DnsProviderCatalog.NEXTDNS }
    unlisted?.let { provider ->
        item(key = provider.id.value) {
            ResourceSettingRow(
                title = stringResource(provider.titleRes),
                description = stringResource(R.string.provider_adguard_device_current),
                selected = true,
                leading = { RadioButton(selected = true, onClick = null) },
                position = segmentPosition(0, total),
                alignment = Alignment.CenterVertically,
            )
        }
    }

    catalog.listedProviders.forEachIndexed { index, provider ->
        val selected = currentSelection?.providerId == provider.id && !isCustomSelected
        val rowsAbove = offset + if (onAdGuardAccountClick != null && index > nextDnsIndex) 1 else 0
        item(key = provider.id.value) {
            ResourceSettingRow(
                title = stringResource(provider.titleRes) +
                    if (provider.id == DnsProviderCatalog.NEXTDNS) {
                        " ${stringResource(R.string.recommended)}"
                    } else {
                        ""
                    },
                description = stringResource(provider.descriptionRes),
                selected = selected,
                onClick = {
                    onProviderClick(
                        resolveProviderSelectionAction(provider, currentSelection)
                    )
                },
                leading = {
                    RadioButton(
                        selected = selected,
                        onClick = null,
                    )
                },
                trailing = if (shouldShowProviderOptionsHint(provider, currentSelection)) {
                    {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                        )
                    }
                } else {
                    null
                },
                position = segmentPosition(index + rowsAbove, total),
                alignment = Alignment.CenterVertically
            )
        }
        if (onAdGuardAccountClick != null && index == nextDnsIndex) {
            item(key = DnsProviderCatalog.ADGUARD_ACCOUNT.value) {
                ResourceSettingRow(
                    title = stringResource(R.string.adguard_account_title),
                    description = stringResource(R.string.setup_adguard_account_description),
                    selected = adGuardAccountSelected && !isCustomSelected,
                    onClick = onAdGuardAccountClick,
                    leading = {
                        RadioButton(selected = adGuardAccountSelected && !isCustomSelected, onClick = null)
                    },
                    position = segmentPosition(index + offset + 1, total),
                    alignment = Alignment.CenterVertically,
                )
            }
        }
    }

    item(key = "custom") {
        ResourceSettingRow(
            supporting = {
                if (isCustomSelected) {
                    Column {
                        OutlinedTextField(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp),
                            value = customHostname,
                            onValueChange = onCustomHostnameChange,
                            isError = customHostname.isNotEmpty() && !isCustomHostnameValid,
                            placeholder = {
                                Text(stringResource(R.string.enter_a_hostname))
                            },
                            shape = RoundedCornerShape(12.dp),
                            singleLine = true,
                        )
                        if (showCustomConfirmButton) {
                            Button(
                                onClick = onCustomConfirm,
                                enabled = isCustomHostnameValid,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp, bottom = 8.dp)
                                    .height(48.dp),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text(
                                    stringResource(R.string.confirm),
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            },
            selected = isCustomSelected,
            onClick = onCustomClick,
            leading = {
                RadioButton(
                    selected = isCustomSelected,
                    onClick = null,
                )
            },
            title = stringResource(R.string.custom_hostname_advanced),
            description = stringResource(R.string.use_a_custom_hostname_for_the_dns_server),
            position = SegmentPosition.Last,
        )
    }
}

/** The selected provider when the lists don't offer it (the AdGuard device provider, D19), else `null`. */
fun currentUnlistedProvider(
    catalog: DnsProviderCatalog,
    currentSelection: DnsProviderSelection?,
): ProviderDefinition? {
    val selected = currentSelection?.providerId ?: return null
    return catalog.providers.firstOrNull { it.id == selected && catalog.listedProviders.none { listed -> listed.id == selected } }
}

fun LazyListScope.ProviderPresetSelection(
    provider: StandardProviderDefinition,
    selectedPresetId: ResolverPresetId?,
    onPresetClick: (ResolverPresetId) -> Unit,
) {
    provider.presets.forEachIndexed { index, preset ->
        val selected = selectedPresetId == preset.id
        item(key = preset.id.value) {
            RadioSettingRow(
                title = stringResource(preset.titleRes),
                description = stringResource(preset.descriptionRes),
                selected = selected,
                onClick = { onPresetClick(preset.id) },
                radio = { _, onClick ->
                    RadioButton(
                        selected = selected,
                        onClick = onClick,
                    )
                },
                position = segmentPosition(index, provider.presets.size),
            )
            Spacer(Modifier.height(4.dp))
        }
    }
}

sealed interface ProviderSelectionAction {
    data class Apply(
        val selection: DnsProviderSelection,
    ) : ProviderSelectionAction

    data class OpenPresets(
        val provider: StandardProviderDefinition,
        val selectedPresetId: ResolverPresetId?,
    ) : ProviderSelectionAction
}

fun resolveProviderSelectionAction(
    provider: ProviderDefinition,
    currentSelection: DnsProviderSelection?,
): ProviderSelectionAction = when (provider) {
    is StandardProviderDefinition -> {
        val selectedPresetId = (currentSelection as? DnsProviderSelection.Standard)
            ?.takeIf { it.providerId == provider.id }
            ?.presetId
            ?.takeIf { presetId -> provider.presets.any { it.id == presetId } }
        if (provider.presets.size > 1) {
            ProviderSelectionAction.OpenPresets(provider, selectedPresetId)
        } else {
            ProviderSelectionAction.Apply(
                DnsProviderSelection.Standard(
                    provider.id,
                    selectedPresetId ?: provider.defaultPresetId,
                )
            )
        }
    }

    is org.rafee_m.dnshub.data.provider.EnhancedProviderDefinition ->
        ProviderSelectionAction.Apply(DnsProviderSelection.Enhanced(provider.id))
}

fun shouldShowProviderOptionsHint(
    provider: ProviderDefinition,
    currentSelection: DnsProviderSelection?,
): Boolean = provider is StandardProviderDefinition &&
    provider.presets.size > 1 &&
    (currentSelection as? DnsProviderSelection.Standard)?.providerId == provider.id
