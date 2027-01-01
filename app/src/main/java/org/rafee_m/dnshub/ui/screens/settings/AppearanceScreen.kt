package org.rafee_m.dnshub.ui.screens.settings

import android.os.Build
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.rafee_m.dnshub.R
import org.rafee_m.dnshub.data.appearance.AppearanceRepository
import org.rafee_m.dnshub.data.appearance.ColorSchemePreference
import org.rafee_m.dnshub.data.appearance.DarkModePreference
import org.rafee_m.dnshub.data.appearance.supportsDynamicColor
import org.rafee_m.dnshub.ui.components.RadioSettingRow
import org.rafee_m.dnshub.ui.components.SegmentPosition
import org.rafee_m.dnshub.ui.components.ToggleSettingRow

@Composable
fun AppearanceScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val repository = remember(context) {
        AppearanceRepository.getInstance(context.applicationContext)
    }
    val preferences by repository.state.collectAsState()

    SettingsScreenScaffold(
        onBack = onBack,
        title = stringResource(R.string.appearance),
        description = stringResource(R.string.appearance_description),
    ) {
        item {
            RadioSettingRow(
                title = stringResource(R.string.theme_system_default),
                selected = preferences.darkMode == DarkModePreference.System,
                position = SegmentPosition.First,
                radio = { selected, onClick ->
                    RadioButton(selected = selected, onClick = onClick)
                },
                onClick = { repository.setDarkMode(DarkModePreference.System) },
            )
        }
        item { Spacer(Modifier.height(4.dp)) }
        item {
            RadioSettingRow(
                title = stringResource(R.string.theme_light),
                selected = preferences.darkMode == DarkModePreference.Light,
                position = SegmentPosition.Middle,
                radio = { selected, onClick ->
                    RadioButton(selected = selected, onClick = onClick)
                },
                onClick = { repository.setDarkMode(DarkModePreference.Light) },
            )
        }
        item { Spacer(Modifier.height(4.dp)) }
        item {
            RadioSettingRow(
                title = stringResource(R.string.theme_dark),
                selected = preferences.darkMode == DarkModePreference.Dark,
                position = SegmentPosition.Middle,
                radio = { selected, onClick ->
                    RadioButton(selected = selected, onClick = onClick)
                },
                onClick = { repository.setDarkMode(DarkModePreference.Dark) },
            )
        }
        item { Spacer(Modifier.height(4.dp)) }
        item {
            RadioSettingRow(
                title = stringResource(R.string.theme_oled),
                selected = preferences.darkMode == DarkModePreference.Oled,
                position = SegmentPosition.Last,
                radio = { selected, onClick ->
                    RadioButton(selected = selected, onClick = onClick)
                },
                onClick = { repository.setDarkMode(DarkModePreference.Oled) },
            )
        }

        if (supportsDynamicColor(Build.VERSION.SDK_INT)) {
            item { Spacer(Modifier.height(20.dp)) }
            item {
                RadioSettingRow(
                    title = stringResource(R.string.color_scheme_adns),
                    description = stringResource(R.string.color_scheme_adns_description),
                    selected = preferences.colorScheme == ColorSchemePreference.Adns,
                    position = SegmentPosition.First,
                    radio = { selected, onClick ->
                        RadioButton(selected = selected, onClick = onClick)
                    },
                    onClick = { repository.setColorScheme(ColorSchemePreference.Adns) },
                )
            }
            item { Spacer(Modifier.height(4.dp)) }
            item {
                RadioSettingRow(
                    title = stringResource(R.string.color_scheme_system),
                    selected = preferences.colorScheme == ColorSchemePreference.SystemDynamic,
                    position = SegmentPosition.Last,
                    radio = { selected, onClick ->
                        RadioButton(selected = selected, onClick = onClick)
                    },
                    onClick = {
                        repository.setColorScheme(ColorSchemePreference.SystemDynamic)
                    },
                )
            }
        }

        item { Spacer(Modifier.height(20.dp)) }
        item {
            ToggleSettingRow(
                title = stringResource(R.string.reduce_animations),
                description = stringResource(R.string.reduce_animations_description),
                checked = preferences.reduceAnimations,
                toggle = { checked, change -> Switch(checked = checked, onCheckedChange = change) },
                onCheckedChange = repository::setReduceAnimations,
            )
        }
    }
}
