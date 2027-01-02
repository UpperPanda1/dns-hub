package org.rafee_m.dnshub.ui.components.settings

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.provider.DnsProviderCatalog
import org.rafee_m.dnshub.data.provider.DnsProviderSelection
import org.rafee_m.dnshub.data.provider.ProviderDefinition
import org.rafee_m.dnshub.data.provider.ResolverPresetId
import org.rafee_m.dnshub.data.provider.StandardProviderDefinition
import org.rafee_m.dnshub.data.provider.providerId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.ui.components.RadioSettingRow
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.theme.AdnsTheme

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
    /**
     * Settings only: one row on top for the accounts of both services, which opens them. `null` (first run) lists NextDNS instead, whose
     * row starts its own sign-in.
     */
    onAccountsClick: (() -> Unit)? = null,
    /** First run only: a row below NextDNS that signs in to an AdGuard DNS account; `null` leaves it out. */
    onAdGuardAccountClick: (() -> Unit)? = null,
    adGuardAccountSelected: Boolean = false,
) {
    val providers: List<ProviderDefinition> = if (onAccountsClick != null) catalog.standardProviders else catalog.listedProviders
    val offset = if (onAccountsClick != null) 1 else 0
    val total = offset + providers.size + 1 + if (onAdGuardAccountClick != null) 1 else 0
    val nextDnsIndex = providers.indexOfFirst { it.id == DnsProviderCatalog.NEXTDNS }
    if (onAccountsClick != null) {
        item(key = "accounts") {
            AccountsProviderRow(
                chosen = accountServiceOf(currentSelection).takeIf { !isCustomSelected },
                position = segmentPosition(0, total),
                onClick = onAccountsClick,
            )
        }
    }

    providers.forEachIndexed { index, provider ->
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

/**
 * NextDNS and AdGuard DNS in one row, because the accounts of both are managed in one place.
 *
 * @param chosen whose account the phone is set to use; `null` when it is another provider.
 */
@Composable
private fun AccountsProviderRow(chosen: DnsService?, position: SegmentPosition, onClick: () -> Unit) {
    ResourceSettingRow(
        title = stringResource(R.string.provider_accounts_title),
        description = when (chosen) {
            DnsService.NEXTDNS -> stringResource(R.string.provider_accounts_chosen, stringResource(R.string.nextdns_name))
            DnsService.ADGUARD -> stringResource(R.string.provider_accounts_chosen, stringResource(R.string.adguard_dns_service_name))
            null -> stringResource(R.string.provider_accounts_description)
        },
        selected = chosen != null,
        onClick = onClick,
        leading = { RadioButton(selected = chosen != null, onClick = null) },
        trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        position = position,
        alignment = Alignment.CenterVertically,
    )
}

/** Whose account the phone's provider belongs to; `null` for a public server, a custom hostname or no choice. */
fun accountServiceOf(selection: DnsProviderSelection?): DnsService? = when ((selection as? DnsProviderSelection.Enhanced)?.providerId) {
    DnsProviderCatalog.NEXTDNS -> DnsService.NEXTDNS
    DnsProviderCatalog.ADGUARD_ACCOUNT -> DnsService.ADGUARD
    else -> null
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

@Preview(name = "Change Provider · light", showBackground = true)
@Preview(name = "Change Provider · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Change Provider · 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun ProviderSelectionWithAccountsPreview() {
    AdnsTheme {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ProviderSelection(
                catalog = DnsProviderCatalog.default,
                currentSelection = DnsProviderSelection.Enhanced(DnsProviderCatalog.ADGUARD_ACCOUNT),
                isCustomSelected = false,
                onProviderClick = {},
                customHostname = "",
                onCustomHostnameChange = {},
                onCustomClick = {},
                onCustomConfirm = {},
                isCustomHostnameValid = false,
                onAccountsClick = {},
            )
        }
    }
}
