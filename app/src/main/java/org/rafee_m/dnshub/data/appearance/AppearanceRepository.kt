package org.rafee_m.dnshub.data.appearance

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.rafee_m.dnshub.domain.account.AccountOrder

class AppearanceRepository private constructor(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE,
    )

    private val mutableState = MutableStateFlow(readPreferences())
    val state: StateFlow<AppearancePreferences> = mutableState.asStateFlow()

    fun setDarkMode(value: DarkModePreference) {
        preferences.edit { putString(KEY_DARK_MODE, value.name) }
        mutableState.value = mutableState.value.copy(darkMode = value)
    }

    fun setColorScheme(value: ColorSchemePreference) {
        preferences.edit { putString(KEY_COLOR_SCHEME, value.name) }
        mutableState.value = mutableState.value.copy(colorScheme = value)
    }

    fun setReduceAnimations(value: Boolean) {
        preferences.edit { putBoolean(KEY_REDUCE_ANIMATIONS, value) }
        mutableState.value = mutableState.value.copy(reduceAnimations = value)
    }

    fun setAccountOrder(value: AccountOrder) {
        preferences.edit { putString(KEY_ACCOUNT_ORDER, value.name) }
        mutableState.value = mutableState.value.copy(accountOrder = value)
    }

    private fun readPreferences(): AppearancePreferences = AppearancePreferences(
        darkMode = DarkModePreference.fromStored(preferences.getString(KEY_DARK_MODE, null)),
        colorScheme = ColorSchemePreference.fromStored(
            preferences.getString(KEY_COLOR_SCHEME, null),
        ),
        reduceAnimations = preferences.getBoolean(KEY_REDUCE_ANIMATIONS, false),
        accountOrder = AccountOrder.fromStored(preferences.getString(KEY_ACCOUNT_ORDER, null)),
    )

    companion object {
        private const val PREFERENCES_NAME = "appearance_preferences"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_COLOR_SCHEME = "color_scheme"
        private const val KEY_REDUCE_ANIMATIONS = "reduce_animations"
        private const val KEY_ACCOUNT_ORDER = "account_order"

        @Volatile
        private var instance: AppearanceRepository? = null

        fun getInstance(context: Context): AppearanceRepository = instance ?: synchronized(this) {
            instance ?: AppearanceRepository(context).also { instance = it }
        }
    }
}
