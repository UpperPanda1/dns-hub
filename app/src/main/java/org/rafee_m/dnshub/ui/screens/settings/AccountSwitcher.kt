package org.rafee_m.dnshub.ui.screens.settings

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.ui.theme.AdnsTheme

/** The accounts an arrow offers, in the user's order, and what choosing one does. */
class AccountChoices(
    val accounts: List<Account>,
    val activeId: AccountId?,
    val onSelect: (AccountId) -> Unit,
) {
    val active: Account? get() = accounts.firstOrNull { it.id == activeId }

    /** With one account there is nothing to change to, so no arrow is shown. */
    val offered: Boolean get() = accounts.size > 1

    companion object {
        /** No arrow: for previews, and where nothing can be chosen. */
        val None = AccountChoices(emptyList(), null) {}
    }
}

/**
 * The list of accounts that drops down from whatever [anchor] draws (owner, 2026-12-31). Choosing one does the same as on Change Account:
 * the app shows that account, the phone's Private DNS stays as it is, and a signed-out account opens its sign-in.
 *
 * @param anchor gets what opens the list, or `null` when there is nothing to choose from; it then shows no arrow.
 */
@Composable
fun AccountSwitcher(choices: AccountChoices, modifier: Modifier = Modifier, anchor: @Composable (open: (() -> Unit)?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    // The Box is what the menu hangs from.
    Box(modifier) {
        anchor(if (choices.offered) ({ expanded = true }) else null)
        DropdownMenu(expanded = expanded && choices.offered, onDismissRequest = { expanded = false }) {
            choices.accounts.forEach { account ->
                val active = account.id == choices.activeId
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(accountName(account))
                            Text(
                                text = accountDescription(account),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    trailingIcon = if (active) {
                        { Icon(Icons.Filled.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        choices.onSelect(account.id)
                    },
                    modifier = Modifier.semantics { selected = active },
                )
            }
        }
    }
}

/**
 * A title with the arrow right beside it, and what belongs to it [below]. All of it opens the list, not only the small arrow.
 *
 * @param open as [AccountSwitcher] gives it; `null` is just the title.
 */
@Composable
fun AccountSwitcherTitle(
    text: String,
    style: TextStyle,
    open: (() -> Unit)?,
    modifier: Modifier = Modifier,
    below: @Composable () -> Unit = {},
) {
    val tap = if (open == null) {
        Modifier
    } else {
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(
            onClickLabel = stringResource(R.string.change_account),
            role = Role.DropdownList,
            onClick = open,
        )
    }
    Column(tap.then(modifier)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Long words and large fonts wrap, and leave the arrow its room.
            Text(text, style = style, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f, fill = false))
            if (open != null) Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(32.dp))
        }
        below()
    }
}

private val previewChoices = AccountChoices(
    accounts = listOf(
        Account(AccountId("1"), DnsService.ADGUARD, "alice@example.com", "1", "Default", signedIn = true),
        Account(AccountId("2"), DnsService.NEXTDNS, "bob@example.com", "abc123", "Home", signedIn = true),
    ),
    activeId = AccountId("1"),
    onSelect = {},
)

@Preview(name = "Account arrow · light", showBackground = true)
@Preview(name = "Account arrow · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Account arrow · 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun AccountSwitcherTitlePreview() = AdnsTheme {
    Surface {
        AccountSwitcher(previewChoices) { open ->
            AccountSwitcherTitle("AdGuard DNS", MaterialTheme.typography.titleLarge, open) { Text("alice@example.com") }
        }
    }
}
