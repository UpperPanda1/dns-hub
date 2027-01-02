package org.rafee_m.dnshub.ui.screens.settings

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.AccountOrder
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.account.MAX_ACCOUNTS
import org.rafee_m.dnshub.domain.account.PhoneAccountChoice
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.dialogs.BaseDialog
import org.rafee_m.dnshub.ui.components.dialogs.DestructiveConfirmationDialog
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.ui.theme.pageTitle
import org.rafee_m.dnshub.ui.theme.settingsLabel
import org.rafee_m.dnshub.viewmodel.AccountsUiState
import org.rafee_m.dnshub.viewmodel.AccountsViewModel

/**
 * Settings → Change Account: the account list, built like the Change Provider screen (owner, 2026-11-28).
 *
 * This screen-level composable only connects the ViewModel; everything visible is drawn by the stateless
 * [AccountsContent] ("state hoisting": values in, events out), which is what the previews render.
 *
 * @param onAddAccount opens the sign-in of the chosen service to add an account.
 *   Choosing a signed-out account opens its sign-in too; `MainActivity` does that for every place where accounts are chosen.
 * @param onCustomOrder opens the page where the accounts are dragged.
 * @param onChoiceForPhone Change Provider led here, so an account is chosen to put it on this phone; `null` when it is only chosen to
 *   look at it.
 */
@Composable
fun AccountsScreen(
    onBack: () -> Unit,
    onAddAccount: (DnsService) -> Unit,
    onCustomOrder: () -> Unit,
    modifier: Modifier = Modifier,
    onChoiceForPhone: ((PhoneAccountChoice) -> Unit)? = null,
) {
    val viewModel: AccountsViewModel = viewModel(factory = AccountsViewModel.Factory)
    val state by viewModel.state.collectAsState()
    // Whether the "which service?" dialog is open: UI state only, so plain `remember` (it closes on rotation, which
    // loses nothing: nothing was chosen yet).
    var choosingService by remember { mutableStateOf(false) }
    // The signed-out account whose removal is being confirmed; also UI state only.
    var removing by remember { mutableStateOf<Account?>(null) }

    AccountsContent(
        state = state,
        forPhone = onChoiceForPhone != null,
        onSelect = { id ->
            viewModel.select(id)
            onChoiceForPhone?.invoke(PhoneAccountChoice.Chosen(id))
        },
        onAddAccount = { choosingService = true },
        onRemove = { removing = it },
        onOrder = viewModel::setOrder,
        onCustomOrder = onCustomOrder,
        onBack = onBack,
        modifier = modifier,
    )

    if (choosingService) {
        ServiceChoiceDialog(
            onChoose = { service ->
                choosingService = false
                onChoiceForPhone?.invoke(PhoneAccountChoice.Adding(known = state.accounts.map { it.id }.toSet()))
                onAddAccount(service)
            },
            onDismiss = { choosingService = false },
        )
    }

    removing?.let { account ->
        RemoveAccountDialog(
            account = account,
            onConfirm = {
                viewModel.remove(account.id)
                removing = null
            },
            onDismiss = { removing = null },
        )
    }
}

/** Says what stays as it is: the account at the service, and this phone's Private DNS. */
@Composable
internal fun RemoveAccountDialog(account: Account, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    DestructiveConfirmationDialog(
        title = stringResource(R.string.account_remove_title),
        body = stringResource(
            R.string.account_remove_message,
            accountName(account),
            stringResource(serviceName(account.service)),
        ),
        confirmLabel = stringResource(R.string.account_remove),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

/**
 * "Add account" first asks which service (screens design §7.1). Built like the app's other choice dialogs: radio
 * rows, then "Next", enabled once a service is picked.
 */
@Composable
internal fun ServiceChoiceDialog(onChoose: (DnsService) -> Unit, onDismiss: () -> Unit) {
    var selected by remember { mutableStateOf<DnsService?>(null) }
    val choices = listOf(
        Triple(DnsService.NEXTDNS, R.string.nextdns_name, R.string.add_account_nextdns_description),
        Triple(DnsService.ADGUARD, R.string.adguard_dns_service_name, R.string.add_account_adguard_description),
    )
    BaseDialog(
        title = stringResource(R.string.add_account),
        confirmLabel = stringResource(R.string.next),
        destructive = false,
        confirmEnabled = selected != null,
        onConfirm = { selected?.let(onChoose) },
        onDismiss = onDismiss,
    ) {
        Spacer(Modifier.height(8.dp))
        choices.forEachIndexed { index, (service, title, description) ->
            ResourceSettingRow(
                title = stringResource(title),
                description = stringResource(description),
                selected = selected == service,
                onClick = { selected = service },
                leading = { RadioButton(selected = selected == service, onClick = null) },
                position = segmentPosition(index, choices.size),
                alignment = Alignment.CenterVertically,
            )
        }
    }
}

/**
 * The list of accounts (a radio row each, the active one selected) and an "Add account" button below it, in the
 * Change Provider screen's layout: page title, one line of explanation, segmented rows.
 */
@Composable
fun AccountsContent(
    state: AccountsUiState,
    onSelect: (AccountId) -> Unit,
    onAddAccount: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onRemove: (Account) -> Unit = {},
    onOrder: (AccountOrder) -> Unit = {},
    onCustomOrder: () -> Unit = {},
    forPhone: Boolean = false,
) {
    SettingsScreenLayout(
        title = stringResource(R.string.accounts),
        onBack = onBack,
        showAppBarTitle = false,
        modifier = modifier.fillMaxSize(),
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding(),
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                Text(
                    text = stringResource(R.string.accounts),
                    style = MaterialTheme.typography.pageTitle,
                    modifier = Modifier.padding(top = 24.dp),
                )
            }
            item {
                Text(
                    text = stringResource(if (forPhone) R.string.accounts_for_phone_description else R.string.accounts_description),
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            itemsIndexed(state.accounts, key = { _, account -> account.id.value }) { index, account ->
                val selected = account.id == state.activeId
                ResourceSettingRow(
                    title = accountName(account),
                    description = accountDescription(account),
                    selected = selected,
                    onClick = { onSelect(account.id) },
                    leading = { RadioButton(selected = selected, onClick = null) },
                    // Only a signed-out account: a signed-in one has Logout on its own page.
                    trailing = if (account.signedIn) null else {
                        { RemoveAccountButton(account, onClick = { onRemove(account) }) }
                    },
                    position = segmentPosition(index, state.accounts.size),
                    alignment = Alignment.CenterVertically,
                )
            }
            item {
                AddAccountButton(canAddAccount = state.canAddAccount, onClick = onAddAccount)
            }
            if (state.accounts.size > 1) item { AccountOrderGroup(state.order, onOrder, onCustomOrder) }
        }
    }
}

/** How the accounts are listed, here and wherever they can be chosen. *Custom* also opens the page where they are dragged. */
@Composable
private fun AccountOrderGroup(order: AccountOrder, onOrder: (AccountOrder) -> Unit, onCustomOrder: () -> Unit) {
    Column(Modifier.padding(top = 24.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.account_order_group),
            style = MaterialTheme.typography.settingsLabel,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
        )
        AccountOrder.entries.forEachIndexed { index, choice ->
            ResourceSettingRow(
                title = stringResource(
                    when (choice) {
                        AccountOrder.NameAscending -> R.string.account_order_a_z
                        AccountOrder.NameDescending -> R.string.account_order_z_a
                        AccountOrder.Custom -> R.string.account_order_custom
                    },
                ),
                description = if (choice == AccountOrder.Custom) stringResource(R.string.account_order_custom_description) else null,
                selected = order == choice,
                onClick = {
                    onOrder(choice)
                    if (choice == AccountOrder.Custom) onCustomOrder()
                },
                leading = { RadioButton(selected = order == choice, onClick = null) },
                trailing = {
                    Icon(
                        imageVector = when (choice) {
                            AccountOrder.NameAscending -> Icons.Filled.ArrowUpward
                            AccountOrder.NameDescending -> Icons.Filled.ArrowDownward
                            AccountOrder.Custom -> Icons.AutoMirrored.Filled.KeyboardArrowRight
                        },
                        contentDescription = null,
                    )
                },
                position = segmentPosition(index, AccountOrder.entries.size),
                alignment = Alignment.CenterVertically,
            )
        }
    }
}

/** The bin on a signed-out row, with the account's name in its TalkBack label ([IconButton] is 48 dp). */
@Composable
private fun RemoveAccountButton(account: Account, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            Icons.Filled.Delete,
            contentDescription = stringResource(R.string.account_remove_named, accountName(account)),
        )
    }
}

@Composable
internal fun accountName(account: Account): String = account.email ?: stringResource(R.string.api_key_account)

internal fun serviceName(service: DnsService): Int = when (service) {
    DnsService.NEXTDNS -> R.string.nextdns_name
    DnsService.ADGUARD -> R.string.adguard_dns_service_name
}

/** "NextDNS · Home", "NextDNS · No profile chosen", or "Signed out · tap to sign in". */
@Composable
internal fun accountDescription(account: Account): String {
    if (!account.signedIn) return stringResource(R.string.account_signed_out)
    val service = stringResource(serviceName(account.service))
    val profile = account.profileName ?: account.profileId ?: stringResource(R.string.account_no_profile)
    return stringResource(R.string.account_service_and_profile, service, profile)
}

/** Written like "Create new profile" under the profile list; disabled with the reason once 20 accounts exist. */
@Composable
private fun AddAccountButton(canAddAccount: Boolean, onClick: () -> Unit) {
    Spacer(modifier = Modifier.height(12.dp))
    Button(
        onClick = onClick,
        enabled = canAddAccount,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        shape = RoundedCornerShape(12.dp),
    ) {
        Text(stringResource(R.string.add_account), fontWeight = FontWeight.Bold)
    }
    if (!canAddAccount) {
        Text(
            text = pluralStringResource(R.plurals.account_limit_reached, MAX_ACCOUNTS, MAX_ACCOUNTS),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

private val previewState = AccountsUiState(
    accounts = listOf(
        Account(AccountId("1"), DnsService.NEXTDNS, "alice@example.com", "abc123", "Home", signedIn = true),
        Account(AccountId("2"), DnsService.NEXTDNS, "bob@example.com", null, null, signedIn = true),
        Account(AccountId("3"), DnsService.NEXTDNS, null, "def456", "Kids", signedIn = false),
    ),
    activeId = AccountId("1"),
)

@Preview(name = "Accounts · light", showBackground = true)
@Preview(name = "Accounts · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AccountsContentPreview() {
    AdnsTheme {
        AccountsContent(state = previewState, onSelect = {}, onAddAccount = {}, onBack = {})
    }
}

@Preview(name = "Accounts · for this phone · light", showBackground = true)
@Preview(name = "Accounts · for this phone · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AccountsContentForPhonePreview() {
    AdnsTheme {
        AccountsContent(state = previewState, onSelect = {}, onAddAccount = {}, onBack = {}, forPhone = true)
    }
}

@Preview(name = "Accounts · limit reached", showBackground = true)
@Composable
private fun AccountsContentLimitPreview() {
    AdnsTheme {
        AccountsContent(
            state = AccountsUiState(
                accounts = (1..MAX_ACCOUNTS).map {
                    Account(AccountId("$it"), DnsService.NEXTDNS, "user$it@example.com", "p$it", "Profile $it", true)
                },
                activeId = AccountId("1"),
            ),
            onSelect = {},
            onAddAccount = {},
            onBack = {},
        )
    }
}

@Preview(name = "Remove account · light", showBackground = true)
@Preview(name = "Remove account · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun RemoveAccountDialogPreview() {
    AdnsTheme {
        RemoveAccountDialog(previewState.accounts.first { !it.signedIn }, onConfirm = {}, onDismiss = {})
    }
}

@Preview(name = "Accounts · 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun AccountsContentLargeFontPreview() {
    AdnsTheme {
        AccountsContent(state = previewState, onSelect = {}, onAddAccount = {}, onBack = {})
    }
}

@Preview(name = "Add account · choose service · light", showBackground = true)
@Preview(name = "Add account · choose service · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ServiceChoiceDialogPreview() {
    AdnsTheme {
        ServiceChoiceDialog(onChoose = {}, onDismiss = {})
    }
}
