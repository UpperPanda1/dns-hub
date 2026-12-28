package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.adguard.AdGuardExceptionOffer
import org.rafee_m.dnshub.domain.adguard.KEEP_ADGUARD_OPEN
import org.rafee_m.dnshub.ui.components.dialogs.FormDialog
import org.rafee_m.dnshub.ui.theme.AdnsTheme

/**
 * Asked before one of the account's own blocklists goes on (plan 2026-12-27-adguard-custom-blocklists, CB1). Nobody can see what is in it, so
 * instead of "are you sure?" it offers what settles the matter: a rule that keeps AdGuard's own address open. That is ticked from the start, and
 * once the rule is there the question never comes again.
 *
 * @param onConfirm switch on; `true`: with the rule.
 */
@Composable
internal fun AdGuardOwnListDialog(offer: AdGuardExceptionOffer, onConfirm: (withException: Boolean) -> Unit, onDismiss: () -> Unit) {
    val offered = offer == AdGuardExceptionOffer.Offered
    var withException by rememberSaveable { mutableStateOf(true) }
    FormDialog(
        title = stringResource(R.string.adguard_own_list_title),
        confirmLabel = stringResource(R.string.adguard_own_list_confirm),
        onConfirm = { onConfirm(offered && withException) },
        onDismiss = onDismiss,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.adguard_own_list_body))
            if (offered) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(value = withException, role = Role.Checkbox, onValueChange = { withException = it }),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Checkbox(checked = withException, onCheckedChange = null)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.adguard_own_list_exception), color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            text = stringResource(R.string.adguard_own_list_exception_description, KEEP_ADGUARD_OPEN),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            if (offer == AdGuardExceptionOffer.RulesOff) Text(stringResource(R.string.adguard_own_list_rules_off, KEEP_ADGUARD_OPEN))
            if (!offered || !withException) Text(stringResource(R.string.adguard_lockout_way_back))
        }
    }
}

// --- Previews ---

@Preview(name = "Own blocklist, exception offered · light", showBackground = true)
@Preview(name = "Own blocklist, exception offered · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Own blocklist, exception offered · 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun AdGuardOwnListDialogPreview() = AdnsTheme { AdGuardOwnListDialog(AdGuardExceptionOffer.Offered, {}, {}) }

@Preview(name = "Own blocklist, user rules off · light", showBackground = true)
@Preview(name = "Own blocklist, user rules off · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardOwnListDialogRulesOffPreview() = AdnsTheme { AdGuardOwnListDialog(AdGuardExceptionOffer.RulesOff, {}, {}) }
