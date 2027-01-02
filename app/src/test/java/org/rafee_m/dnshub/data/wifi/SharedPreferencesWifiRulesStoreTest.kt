package org.rafee_m.dnshub.data.wifi

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Test
import org.rafee_m.dnshub.data.PrivateDnsObservation

/** Android can end the app in the middle of a pause; what comes back afterwards is what was written here. */
class SharedPreferencesWifiRulesStoreTest {
    private val preferences = FakeSharedPreferences()

    @Test
    fun `a pause survives the end of the process, whoever had set the server`() {
        listOf(true, false).forEach { followsSelection ->
            val snapshot = StoredWifiRulesSnapshot(
                configuration = WifiRulesConfiguration(ssids = setOf(home)),
                suspension = suspension(followsSelection),
            )

            SharedPreferencesWifiRulesStore(preferences).write(snapshot)

            assertEquals(snapshot, SharedPreferencesWifiRulesStore(preferences).read())
        }
    }

    @Test
    fun `nothing of a pause is left behind when it ends`() {
        val store = SharedPreferencesWifiRulesStore(preferences)
        store.write(StoredWifiRulesSnapshot(suspension = suspension(followsSelection = false)))

        store.write(StoredWifiRulesSnapshot())

        assertEquals(setOf("wifi_rules.ssids"), preferences.values.keys)
    }

    private val home = requireNotNull(WifiSsid.fromUserInput("Home"))

    private fun suspension(followsSelection: Boolean) = WifiRuleSuspension(
        matchedSsid = home,
        restoreTarget = PrivateDnsObservation.Hostname("dns.example"),
        stateAppliedByAdns = PrivateDnsObservation.Off,
        phase = WifiSuspensionPhase.Active,
        followsSelection = followsSelection,
    )

    /** The part of Android's preferences that the store uses; written at once. */
    private class FakeSharedPreferences : SharedPreferences {
        val values = mutableMapOf<String, Any?>()

        override fun getString(key: String, defValue: String?): String? = values[key] as String? ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, defValues: Set<String>?): Set<String>? = values[key] as Set<String>? ?: defValues

        override fun getBoolean(key: String, defValue: Boolean): Boolean = values[key] as Boolean? ?: defValue

        override fun contains(key: String): Boolean = key in values
        override fun getAll(): Map<String, *> = values
        override fun getInt(key: String, defValue: Int): Int = error("not used")
        override fun getLong(key: String, defValue: Long): Long = error("not used")
        override fun getFloat(key: String, defValue: Float): Float = error("not used")
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            override fun putString(key: String, value: String?) = apply { values[key] = value }
            override fun putStringSet(key: String, value: Set<String>?) = apply { values[key] = value }
            override fun putBoolean(key: String, value: Boolean) = apply { values[key] = value }
            override fun putInt(key: String, value: Int) = error("not used")
            override fun putLong(key: String, value: Long) = error("not used")
            override fun putFloat(key: String, value: Float) = error("not used")
            override fun remove(key: String) = apply { values.remove(key) }
            override fun clear() = apply { values.clear() }
            override fun commit(): Boolean = true
            override fun apply() = Unit
        }
    }
}
