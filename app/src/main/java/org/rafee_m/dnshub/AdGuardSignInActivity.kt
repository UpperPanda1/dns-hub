package org.rafee_m.dnshub

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rafee_m.dnshub.data.Locales
import org.rafee_m.dnshub.data.localization.AppLocaleRepository
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardCredentialsPage
import org.rafee_m.dnshub.ui.screens.adguard.AdGuardServerPage
import org.rafee_m.dnshub.ui.motion.setAppContent
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSignInEvent
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSignInStep
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardSignInViewModel

/**
 * Adds an AdGuard DNS account, or signs a signed-out one in again (screens design §7.2). Not exported: only DNS Hub
 * opens it (Settings → Change Account, the "session expired" dialog, and the first-run set-up).
 *
 * The activity only connects [AdGuardSignInViewModel] to the two stateless pages; all decisions live in the
 * ViewModel (CLAUDE.md §8). The ViewModel survives rotation; the password stays in its memory only, so after the
 * system kills the process the sign-in starts again from an empty form (CLAUDE.md §11).
 */
class AdGuardSignInActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Locales.select(this, AppLocaleRepository(this).selectedTag())
        enableEdgeToEdge()
        val target = intent.getStringExtra(EXTRA_TARGET_ACCOUNT)?.let(::AccountId)

        setAppContent {
            val viewModel: AdGuardSignInViewModel = viewModel(factory = AdGuardSignInViewModel.factory(target))
            val state by viewModel.state.collectAsState()
            val uriHandler = LocalUriHandler.current

            LaunchedEffect(viewModel) {
                viewModel.events.collect { event ->
                    when (event) {
                        AdGuardSignInEvent.Finished -> {
                            // Only the first-run set-up asks for the result; without it the default is "cancelled".
                            setResult(RESULT_OK)
                            finish()
                        }
                        AdGuardSignInEvent.Cancelled -> finish()
                    }
                }
            }
            // System back: from the server page to the form, from the form out of the sign-in (revoking any unused
            // token, see AdGuardSignInViewModel.back).
            BackHandler(onBack = viewModel::back)

            AdnsTheme(service = DnsService.ADGUARD) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AnimatedContent(
                        targetState = state.step,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "adguard_sign_in_step",
                    ) { step ->
                        when (step) {
                            AdGuardSignInStep.Credentials -> AdGuardCredentialsPage(
                                state = state,
                                onEmailChanged = viewModel::onEmailChanged,
                                onPasswordChanged = viewModel::onPasswordChanged,
                                onCodeChanged = viewModel::onCodeChanged,
                                onApiKeyChanged = viewModel::onApiKeyChanged,
                                onModeChange = viewModel::setMode,
                                onSubmit = viewModel::submit,
                                onOpenApiKeys = { uriHandler.openUri(API_KEYS_URL) },
                                onBack = viewModel::cancel,
                            )
                            AdGuardSignInStep.Server -> AdGuardServerPage(
                                state = state,
                                onSelect = viewModel::selectServer,
                                onRetry = viewModel::retryServers,
                                onFinish = viewModel::finish,
                                onBack = viewModel::back,
                            )
                        }
                    }
                }
            }
        }
    }

    companion object {
        private const val EXTRA_TARGET_ACCOUNT = "org.rafee_m.dnshub.extra.ADGUARD_TARGET_ACCOUNT"

        /** AdGuard's page where a user creates API keys (docs/API.md §3.1); opened in the browser, no WebView. */
        private const val API_KEYS_URL = "https://adguard-dns.io/en/dashboard/user-settings/api-keys"

        /** @param target the signed-out account to sign in again, or `null` to add a new account. */
        fun intent(context: Context, target: AccountId? = null): Intent =
            Intent(context, AdGuardSignInActivity::class.java).apply {
                target?.let { putExtra(EXTRA_TARGET_ACCOUNT, it.value) }
            }
    }
}
