package org.rafee_m.dnshub.ui.screens.onboarding
import org.rafee_m.dnshub.R
import androidx.compose.ui.res.stringResource


import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.ui.components.IconVisual
import org.rafee_m.dnshub.ui.components.OnboardingTemplate
import org.rafee_m.dnshub.ui.components.StandardBottomBar
import org.rafee_m.dnshub.ui.theme.AdnsTheme
import org.rafee_m.dnshub.ui.theme.pageTitle

@Preview
@Composable
fun SuccessScreen(
    onFinishClicked: () -> Unit = {},
    /** An AdGuard set-up: the devices page opens next, so the user knows what to do there. */
    chooseDeviceNext: Boolean = false,
) {
    OnboardingTemplate(
        bottomBarContent = {
            StandardBottomBar(
                onNextClick = onFinishClicked,
                buttonText = stringResource(R.string.finish),
                message = stringResource(R.string.youre_almost_there)
            )
        },
        content = { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = stringResource(R.string.congratulations),
                    style = MaterialTheme.typography.pageTitle,
                    modifier = Modifier.padding(top = 16.dp)
                )

                Text(
                    text = stringResource(R.string.application_activated_successfully),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (chooseDeviceNext) {
                    Text(
                        text = stringResource(R.string.setup_adguard_choose_device),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconVisual(Icons.Filled.CheckCircle)
            }
        }
    )
}

@Preview(name = "Success · AdGuard, device next", showBackground = true)
@Preview(name = "Success · AdGuard, 200 % font", showBackground = true, fontScale = 2f)
@Composable
private fun SuccessScreenAdGuardPreview() {
    AdnsTheme { SuccessScreen(chooseDeviceNext = true) }
}
