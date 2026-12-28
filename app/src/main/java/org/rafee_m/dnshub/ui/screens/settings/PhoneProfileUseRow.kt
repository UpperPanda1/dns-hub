package org.rafee_m.dnshub.ui.screens.settings

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.nextdns.PhoneProfileUse
import org.rafee_m.dnshub.ui.components.ExpressiveCard
import org.rafee_m.dnshub.ui.theme.AdnsTheme

/**
 * The phone part of the NextDNS connection card (Slice 5, owner decisions S2/S3, 2026-12-01): choosing a profile only
 * chooses what to configure, and this row is where it is put on the phone.
 *
 * Stateless (state hoisting, CLAUDE.md §9): it shows [use] and calls [onUseOnThisPhone]; the decision is the pure
 * `phoneProfileUse` rule, the work `SettingsViewModel.useProfileOnThisPhone`.
 * - [PhoneProfileUse.UsesThisProfile]: one line; while it isn't switched on ([privateDnsOn]), a way to the switch on Home;
 * - [PhoneProfileUse.UsesOther]: one line and a full-width "Use on this phone" button (a normal Material button, so
 *   TalkBack reads its text; full width, so the text wraps at large font sizes instead of overflowing), disabled
 *   while [applying] so two taps apply once;
 * - [PhoneProfileUse.NoConfiguredProfile]: nothing.
 */
@Composable
fun PhoneProfileUseRow(
    use: PhoneProfileUse,
    applying: Boolean,
    onUseOnThisPhone: () -> Unit,
    privateDnsOn: Boolean?,
    onOpenHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (use == PhoneProfileUse.NoConfiguredProfile) return
    Column(modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(phoneProfileText(use, privateDnsOn)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when {
            use == PhoneProfileUse.UsesOther -> PhoneButton(R.string.use_on_this_phone, !applying, onUseOnThisPhone)
            privateDnsOn == false -> PhoneButton(R.string.open_home, enabled = true, onOpenHome)
        }
    }
}

/** The line itself: a saved choice is only in use while [privateDnsOn]; `null` = the app doesn't know, so it promises nothing. */
@StringRes
internal fun phoneProfileText(use: PhoneProfileUse, privateDnsOn: Boolean?): Int = when {
    use != PhoneProfileUse.UsesThisProfile -> R.string.phone_uses_other_profile
    privateDnsOn == null -> R.string.phone_choice_unknown
    privateDnsOn -> R.string.phone_uses_this_profile
    else -> R.string.phone_choice_not_on
}

@Composable
private fun PhoneButton(@StringRes label: Int, enabled: Boolean, onClick: () -> Unit) = Button(
    onClick = onClick,
    enabled = enabled,
    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    colors = ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ),
    shape = RoundedCornerShape(12.dp),
) {
    Text(stringResource(label), fontWeight = FontWeight.Bold)
}

@Preview(name = "Phone uses another profile · light", showBackground = true)
@Preview(name = "Phone uses another profile · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PhoneProfileUseRowOtherPreview() {
    AdnsTheme {
        ExpressiveCard {
            PhoneProfileUseRow(use = PhoneProfileUse.UsesOther, applying = false, onUseOnThisPhone = {}, privateDnsOn = true, onOpenHome = {})
        }
    }
}

@Preview(name = "Phone uses this profile · light", showBackground = true)
@Preview(name = "Phone uses this profile · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PhoneProfileUseRowThisPreview() {
    AdnsTheme {
        ExpressiveCard {
            PhoneProfileUseRow(use = PhoneProfileUse.UsesThisProfile, applying = false, onUseOnThisPhone = {}, privateDnsOn = true, onOpenHome = {})
        }
    }
}

@Preview(name = "This profile, not switched on · light", showBackground = true)
@Preview(name = "This profile, not switched on · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PhoneProfileUseRowNotOnPreview() {
    AdnsTheme {
        ExpressiveCard {
            PhoneProfileUseRow(PhoneProfileUse.UsesThisProfile, applying = false, onUseOnThisPhone = {}, privateDnsOn = false, onOpenHome = {})
        }
    }
}
