package org.rafee_m.dnshub

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.ui.screens.providerLogin.Login
import org.rafee_m.dnshub.data.Locales
import org.rafee_m.dnshub.data.localization.AppLocaleRepository
import org.rafee_m.dnshub.ui.screens.providerLogin.ProfileOptionPage
import org.rafee_m.dnshub.ui.screens.providerLogin.SuccessLoginScreen
import org.rafee_m.dnshub.ui.motion.setAppContent
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.viewmodel.ProviderLoginViewModel
import org.rafee_m.dnshub.viewmodel.ProviderLoginResult
import org.rafee_m.dnshub.viewmodel.ProviderLoginStep
import org.rafee_m.dnshub.viewmodel.ProviderLoginPurpose

class ProviderLoginActivity : AppCompatActivity() {

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Locales.select(this, AppLocaleRepository(this).selectedTag())
        enableEdgeToEdge()


        setAppContent {

            val viewModel: ProviderLoginViewModel = viewModel()

            AdnsTheme(service = DnsService.NEXTDNS) {
                val flowState by viewModel.flowState.collectAsState()
                val step = flowState.step
                val profiles = viewModel.profiles

                LaunchedEffect(viewModel) {
                    viewModel.results.collect { result ->
                        when (result) {
                            is ProviderLoginResult.Completed,
                            ProviderLoginResult.Cancelled,
                            -> finish()
                        }
                    }
                }


                Surface(modifier = Modifier.fillMaxSize()) {
                    AnimatedContent(
                        targetState = step,
                        transitionSpec = {
                            if (targetState.ordinal > initialState.ordinal) {
                                (fadeIn(animationSpec = tween(220, delayMillis = 90)) +
                                        scaleIn(
                                            initialScale = 0.92f,
                                            animationSpec = tween(300)
                                        ) +
                                        slideIntoContainer(
                                            towards = AnimatedContentTransitionScope.SlideDirection.Up,
                                            animationSpec = tween(
                                                300,
                                                easing = FastOutSlowInEasing
                                            ),
                                            initialOffset = { it / 8 }
                                        )) togetherWith
                                        (fadeOut(animationSpec = tween(90)) +
                                                scaleOut(
                                                    targetScale = 1.08f,
                                                    animationSpec = tween(300)
                                                ))
                            } else {
                                (fadeIn(animationSpec = tween(220, delayMillis = 90)) +
                                        scaleIn(
                                            initialScale = 1.08f,
                                            animationSpec = tween(300)
                                        )) togetherWith
                                        (fadeOut(animationSpec = tween(90)) +
                                                scaleOut(
                                                    targetScale = 0.92f,
                                                    animationSpec = tween(300)
                                                ) +
                                                slideOutOfContainer(
                                                    towards = AnimatedContentTransitionScope.SlideDirection.Down,
                                                    animationSpec = tween(
                                                        300,
                                                        easing = FastOutSlowInEasing
                                                    ),
                                                    targetOffset = { it / 8 }
                                                ))
                            }.using(
                                SizeTransform(clip = false)
                            )
                        },
                        label = "onboarding_step_transition"
                    ) { targetStep ->
                        when (targetStep) {
                            ProviderLoginStep.Login -> {
                                Login(
                                    onBackClick = {
                                        viewModel.cancel()
                                    }
                                )
                            }

                            ProviderLoginStep.Profile -> {
                                BackHandler { viewModel.back() }
                                ProfileOptionPage(
                                    profiles = profiles,
                                    onNextClick = { profile ->
                                        viewModel.setProfile(profile)
                                    },
                                    createProfile = { name ->
                                        viewModel.createProfile(name)
                                    }
                                )
                            }

                            ProviderLoginStep.Success -> {
                                BackHandler { viewModel.back() }
                                SuccessLoginScreen(
                                    onFinishClicked = {
                                        viewModel.commitSelectedProfile()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        /** Opens the NextDNS sign-in for [purpose] (what finishing it does: [ProviderLoginPurpose]). */
        fun intent(context: Context, purpose: ProviderLoginPurpose): Intent =
            Intent(context, ProviderLoginActivity::class.java)
                .putExtra(ProviderLoginPurpose.EXTRA, purpose.storageValue)
    }
}
