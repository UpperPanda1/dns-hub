package org.rafee_m.dnshub.ui.screens.settings

import androidx.compose.foundation.layout.Spacer
import org.rafee_m.dnshub.AppLinks
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.localization.AppLocaleRepository
import org.rafee_m.dnshub.ui.components.ExpressiveCard
import org.rafee_m.dnshub.ui.components.ExpressiveCardHeader
import org.rafee_m.dnshub.ui.components.RadioSettingRow
import org.rafee_m.dnshub.ui.components.segmentPosition

@Composable
fun LanguageScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val repository = remember(context) { AppLocaleRepository(context.applicationContext) }
    val uriHandler = LocalUriHandler.current
    val currentTag = repository.selectedTag()
    val locales = remember { repository.supportedLocales() }

    SettingsScreenScaffold(
        onBack = onBack,
        title = stringResource(R.string.language),
        description = stringResource(R.string.language_description),
    ) {
        locales.forEachIndexed { index, locale ->
            item(key = locale.tag) {
                RadioSettingRow(
                    title = locale.nativeDisplayName,
                    selected = locale.tag == currentTag,
                    position = segmentPosition(index, locales.size),
                    radio = { selected, onClick ->
                        RadioButton(selected = selected, onClick = onClick)
                    },
                    onClick = { repository.select(locale.tag) },
                )
                Spacer(Modifier.height(4.dp))
            }
        }
        // Shown only once DNS Hub has its own translation project (AppLinks.TRANSLATIONS).
        AppLinks.TRANSLATIONS?.let { translationsUrl ->
            item {
                Spacer(Modifier.height(16.dp))
                ExpressiveCard {
                    ExpressiveCardHeader(
                        title = stringResource(R.string.help_translate_adns),
                        description = stringResource(R.string.help_translate_adns_description),
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { uriHandler.openUri(translationsUrl) }) {
                        Text(stringResource(R.string.open_weblate))
                    }
                }
            }
        }
    }
}
