package org.rafee_m.dnshub.ui.theme

import android.os.Build
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.appearance.AppearanceRepository
import org.rafee_m.dnshub.data.appearance.ColorSchemePreference
import org.rafee_m.dnshub.data.appearance.DarkModePreference
import org.rafee_m.dnshub.data.appearance.resolveDarkTheme
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.ui.motion.GentleOverscrollFactory
import org.rafee_m.dnshub.ui.motion.LocalReduceAnimations

/**
 * The app's look.
 *
 * @param service whose page this is when that isn't the account in use: signing in to another service. `null` follows the account.
 */
@Composable
fun AdnsTheme(service: DnsService? = null, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val repository = remember(context) {
        AppearanceRepository.getInstance(context.applicationContext)
    }
    val preferences by repository.state.collectAsState()
    val darkTheme = resolveDarkTheme(
        preference = preferences.darkMode,
        systemDark = isSystemInDarkTheme(),
    )
    val baseColorScheme = if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        preferences.colorScheme == ColorSchemePreference.SystemDynamic
    ) {
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        // The repository only hands out what it already holds: no reading and no decrypting here.
        val accounts = remember(context) { AccountRepositories.getInstance(context.applicationContext) }
        val active by accounts.active.collectAsState()
        serviceColorScheme(service ?: active?.service, darkTheme)
    }

    val colorScheme = if (preferences.darkMode == DarkModePreference.Oled) {
        baseColorScheme.copy(
            background = Color(0xFF000000),
            surface = Color(0xFF000000),
            surfaceDim = Color(0xFF000000),
            surfaceContainerLowest = Color(0xFF000000),
            surfaceContainerLow = Color(0xFF0A0B0E),
            surfaceContainer = Color(0xFF121418),
            surfaceContainerHigh = Color(0xFF1B1D22),
            surfaceContainerHighest = Color(0xFF24262C),
        )
    } else {
        baseColorScheme
    }

    CompositionLocalProvider(
        LocalReduceAnimations provides preferences.reduceAnimations,
        LocalOverscrollFactory provides if (preferences.reduceAnimations) null else GentleOverscrollFactory,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content,
        )
    }
}
