package org.rafee_m.dnshub.data.appearance

import org.rafee_m.dnshub.domain.account.AccountOrder

enum class DarkModePreference {
    System,
    Light,
    Dark,
    Oled;

    companion object {
        fun fromStored(value: String?): DarkModePreference =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: System
    }
}

enum class ColorSchemePreference {
    Adns,
    SystemDynamic;

    companion object {
        fun fromStored(value: String?): ColorSchemePreference =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: Adns
    }
}

data class AppearancePreferences(
    val darkMode: DarkModePreference = DarkModePreference.System,
    val colorScheme: ColorSchemePreference = ColorSchemePreference.Adns,
    /** Nothing moves by itself: no transitions, no endless turning, no stretch at the end of a list (`ui/motion/AppMotion.kt`). */
    val reduceAnimations: Boolean = false,
    /** In which order accounts are listed. The custom order itself is the order of `AccountRepository`. */
    val accountOrder: AccountOrder = AccountOrder.Custom,
)

fun resolveDarkTheme(
    preference: DarkModePreference,
    systemDark: Boolean,
): Boolean = when (preference) {
    DarkModePreference.System -> systemDark
    DarkModePreference.Light -> false
    DarkModePreference.Dark, DarkModePreference.Oled -> true
}

fun supportsDynamicColor(sdkInt: Int): Boolean = sdkInt >= 31
