package org.rafee_m.dnshub.ui.screens.adguard

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.domain.account.MAX_ACCOUNTS
import org.rafee_m.dnshub.ui.components.OnboardingTemplate
import org.rafee_m.dnshub.ui.components.ResourceSettingRow
import org.rafee_m.dnshub.ui.components.StandardBottomBar
import org.rafee_m.dnshub.ui.components.segmentPosition
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.ui.theme.pageTitle
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSignInError
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSignInMode
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSignInStep
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSignInUiState

/**
 * The AdGuard sign-in form (screens design §7.2), laid out like the NextDNS sign-in (`Login`, the reference page):
 * page title, a short note, the fields, a text button to switch between password and API key, and the bottom bar
 * with the message and the button.
 *
 * Stateless ("state hoisting"): it gets the state and reports every change through a lambda; the activity connects
 * it to `AdGuardSignInViewModel`. That is also why the previews can render it without a ViewModel.
 * https://developer.android.com/develop/ui/compose/state#state-hoisting
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AdGuardCredentialsPage(
    state: AdGuardSignInUiState,
    onEmailChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onCodeChanged: (String) -> Unit,
    onApiKeyChanged: (String) -> Unit,
    onModeChange: (AdGuardSignInMode) -> Unit,
    onSubmit: () -> Unit,
    onOpenApiKeys: () -> Unit,
    onBack: () -> Unit,
) {
    // Whether the password is shown is a UI detail, not a secret: plain `remember` is right here.
    var passwordVisible by remember { mutableStateOf(false) }
    val submitOnDone = KeyboardActions(onDone = { if (state.canSubmit) onSubmit() })

    OnboardingTemplate(
        onBackClick = onBack,
        bottomBarContent = {
            if (state.submitting) {
                LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth().padding(16.dp))
            } else {
                StandardBottomBar(
                    message = state.error?.let { adGuardSignInErrorMessage(it) }.orEmpty(),
                    buttonText = stringResource(R.string.login),
                    enabled = state.canSubmit,
                    onNextClick = onSubmit,
                )
            }
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.adguard_sign_in_title),
                style = MaterialTheme.typography.pageTitle,
                modifier = Modifier.padding(top = 16.dp),
            )
            when (state.mode) {
                AdGuardSignInMode.Password -> {
                    Note(stringResource(R.string.adguard_sign_in_password_note))
                    SignInField(
                        value = state.email,
                        onValueChange = onEmailChanged,
                        label = stringResource(R.string.email),
                        icon = Icons.Default.Email,
                        isError = state.error == AdGuardSignInError.InvalidCredentials,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                    )
                    SignInField(
                        value = state.password,
                        onValueChange = onPasswordChanged,
                        label = stringResource(R.string.password),
                        icon = Icons.Default.Lock,
                        isError = state.error == AdGuardSignInError.InvalidCredentials,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = if (state.needsCode) ImeAction.Next else ImeAction.Done,
                        ),
                        keyboardActions = submitOnDone,
                        visualTransformation = if (passwordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = stringResource(
                                        if (passwordVisible) R.string.hide_password else R.string.show_password,
                                    ),
                                )
                            }
                        },
                    )
                    if (state.needsCode) {
                        Note(stringResource(R.string.adguard_two_factor_hint))
                        SignInField(
                            value = state.code,
                            onValueChange = onCodeChanged,
                            label = stringResource(R.string.s_2fa_code),
                            icon = Icons.Default.Shield,
                            isError = state.error == AdGuardSignInError.InvalidCode,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.NumberPassword,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = submitOnDone,
                        )
                    }
                    TextButton(onClick = { onModeChange(AdGuardSignInMode.ApiKey) }) {
                        Text(stringResource(R.string.log_in_with_an_api_key_instead), fontWeight = FontWeight.Bold)
                    }
                }
                AdGuardSignInMode.ApiKey -> {
                    Note(stringResource(R.string.adguard_api_key_note))
                    TextButton(onClick = onOpenApiKeys) {
                        Text(stringResource(R.string.adguard_create_api_key), fontWeight = FontWeight.Bold)
                    }
                    SignInField(
                        value = state.apiKey,
                        onValueChange = onApiKeyChanged,
                        label = stringResource(R.string.api_key),
                        icon = Icons.Default.VpnKey,
                        isError = state.error == AdGuardSignInError.InvalidKey,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        keyboardActions = submitOnDone,
                        visualTransformation = PasswordVisualTransformation(),
                    )
                    TextButton(onClick = { onModeChange(AdGuardSignInMode.Password) }) {
                        Text(stringResource(R.string.log_in_with_credentials_instead), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/**
 * Second page: which server to configure (screens design §7.2 step 4). Radio rows like Change Account; choosing a
 * server never changes the phone's Private DNS (S2), it only decides what Settings, Stats and Logs show.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AdGuardServerPage(
    state: AdGuardSignInUiState,
    onSelect: (String) -> Unit,
    onRetry: () -> Unit,
    onFinish: () -> Unit,
    onBack: () -> Unit,
) {
    OnboardingTemplate(
        onBackClick = onBack,
        bottomBarContent = {
            if (state.submitting) {
                LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth().padding(16.dp))
            } else {
                StandardBottomBar(
                    message = state.error?.let { adGuardSignInErrorMessage(it) }
                        ?: stringResource(R.string.adguard_server_change_later),
                    buttonText = stringResource(R.string.finish),
                    enabled = state.canFinish,
                    onNextClick = onFinish,
                )
            }
        },
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(paddingValues),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                Text(stringResource(R.string.adguard_server_title), style = MaterialTheme.typography.pageTitle)
            }
            item {
                Text(
                    text = stringResource(R.string.adguard_server_description),
                    modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
                )
            }
            itemsIndexed(state.servers, key = { _, server -> server.id }) { index, server ->
                val selected = server.id == state.selectedServerId
                ResourceSettingRow(
                    title = server.name,
                    description = serverDescription(server),
                    selected = selected,
                    onClick = { onSelect(server.id) },
                    leading = { RadioButton(selected = selected, onClick = null) },
                    position = segmentPosition(index, state.servers.size),
                    alignment = Alignment.CenterVertically,
                )
            }
            if (state.servers.isEmpty() && state.error != null && !state.submitting) {
                item {
                    TextButton(onClick = onRetry) {
                        Text(stringResource(R.string.retry), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** "Default · 2 devices" or "3 devices". */
@Composable
internal fun serverDescription(server: AdGuardServer): String {
    val devices = pluralStringResource(R.plurals.adguard_devices_count, server.devicesCount, server.devicesCount)
    return if (server.isDefault) {
        stringResource(R.string.adguard_default_server_with, devices)
    } else {
        devices
    }
}

/** Each error in plain words with what to do next (CLAUDE.md §9 "Errors shown to users"). */
@Composable
fun adGuardSignInErrorMessage(error: AdGuardSignInError): String = when (error) {
    AdGuardSignInError.InvalidCredentials -> stringResource(R.string.adguard_error_invalid_credentials)
    AdGuardSignInError.InvalidCode -> stringResource(R.string.adguard_error_invalid_code)
    AdGuardSignInError.InvalidKey -> stringResource(R.string.invalid_api_key)
    AdGuardSignInError.TooManyAttempts -> stringResource(R.string.adguard_error_too_many_attempts)
    AdGuardSignInError.Offline -> stringResource(R.string.network_error_please_try_again)
    AdGuardSignInError.NoServers -> stringResource(R.string.adguard_error_no_servers)
    AdGuardSignInError.LimitReached -> pluralStringResource(R.plurals.account_limit_reached, MAX_ACCOUNTS, MAX_ACCOUNTS)
    AdGuardSignInError.StorageFailed -> stringResource(R.string.account_storage_failed)
    AdGuardSignInError.Unknown -> stringResource(R.string.login_failed_try_again)
}

@Composable
private fun Note(text: String) {
    Text(text = text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}

/** The NextDNS sign-in's field look (rounded outline, leading icon), so both sign-ins feel the same. */
@Composable
private fun SignInField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    icon: ImageVector,
    isError: Boolean,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
        },
        trailingIcon = trailingIcon,
        visualTransformation = visualTransformation,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        singleLine = true,
        isError = isError,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
    )
}

private val previewServers = listOf(
    AdGuardServer("s1", "Default", isDefault = true, devicesCount = 2, protectionEnabled = true),
    AdGuardServer("s2", "Kids", isDefault = false, devicesCount = 1, protectionEnabled = true),
)

@Preview(name = "AdGuard sign-in · 2FA · light", showBackground = true)
@Preview(name = "AdGuard sign-in · 2FA · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardCredentialsPagePreview() {
    AdnsTheme {
        AdGuardCredentialsPage(
            state = AdGuardSignInUiState(email = "me@example.com", password = "secret", needsCode = true),
            onEmailChanged = {}, onPasswordChanged = {}, onCodeChanged = {}, onApiKeyChanged = {},
            onModeChange = {}, onSubmit = {}, onOpenApiKeys = {}, onBack = {},
        )
    }
}

@Preview(name = "AdGuard sign-in · API key · light", showBackground = true)
@Preview(name = "AdGuard sign-in · API key · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardApiKeyPagePreview() {
    AdnsTheme {
        AdGuardCredentialsPage(
            state = AdGuardSignInUiState(mode = AdGuardSignInMode.ApiKey, error = AdGuardSignInError.InvalidKey),
            onEmailChanged = {}, onPasswordChanged = {}, onCodeChanged = {}, onApiKeyChanged = {},
            onModeChange = {}, onSubmit = {}, onOpenApiKeys = {}, onBack = {},
        )
    }
}

@Preview(name = "AdGuard server choice · light", showBackground = true)
@Preview(name = "AdGuard server choice · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AdGuardServerPagePreview() {
    AdnsTheme {
        AdGuardServerPage(
            state = AdGuardSignInUiState(step = AdGuardSignInStep.Server, servers = previewServers, selectedServerId = "s1"),
            onSelect = {}, onRetry = {}, onFinish = {}, onBack = {},
        )
    }
}
