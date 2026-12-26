package org.rafee_m.dnshub.ui.screens.adguard

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceAddresses
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceDetail
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.data.adguard.device.AdGuardSecretAddress
import org.rafee_m.dnshub.data.provider.PrivateDnsHostname
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardDeviceUiState
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardPhoneSetting

/** The address with a password: on the screen, and in what a screen reader is told, only after a tap (AG-21). */
class AdGuardDohPasswordGroupTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun state(password: String) = AdGuardDeviceUiState(
        detail = AdGuardDeviceDetail(
            AdGuardDevice(
                "d1", "PC", AdGuardDeviceType.Windows, "s1", true, PrivateDnsHostname.parse("d1.d.adguard-dns.com"),
                dohPassword = true, dohPasswordOnly = false,
            ),
            AdGuardDeviceAddresses(null, null, null),
            AdGuardSecretAddress("https://d1:$password@d.adguard-dns.com/dns-query"),
        ),
    )

    private fun shown() = composeRule.onAllNodesWithText("d.adguard-dns.com", substring = true)

    @Test
    fun addressShowsAfterATapAndANewOneIsHiddenAgain() {
        var state by mutableStateOf(state("first"))
        val copied = mutableListOf<AdGuardSecretAddress>()
        composeRule.setContent {
            MaterialTheme { Column { AdGuardDohPasswordGroup(state, AdGuardDohActions(onCopy = { copied += it })) } }
        }
        shown().assertCountEquals(0)

        composeRule.onNodeWithText("Address with password").performClick()
        composeRule.onNodeWithText("https://d1:first@d.adguard-dns.com/dns-query").assertExists()
        composeRule.onNodeWithContentDescription("Copy").performClick()
        composeRule.runOnIdle { assertEquals(listOf(AdGuardSecretAddress("https://d1:first@d.adguard-dns.com/dns-query")), copied) }

        state = state("second")
        composeRule.waitForIdle()
        shown().assertCountEquals(0)
    }

    @Test
    fun denyingOthersIsNoChoiceForThisPhone() {
        composeRule.setContent {
            MaterialTheme {
                Column {
                    AdGuardDohPasswordGroup(
                        state("first").copy(phone = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "d1.d.adguard-dns.com")),
                        AdGuardDohActions(),
                    )
                }
            }
        }

        composeRule.onNodeWithText("Deny other protocols").assertIsNotEnabled()
    }
}
