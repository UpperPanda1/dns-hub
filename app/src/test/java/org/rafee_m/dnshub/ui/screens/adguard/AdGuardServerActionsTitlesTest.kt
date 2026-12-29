package org.rafee_m.dnshub.ui.screens.adguard

import org.junit.Assert.assertEquals
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.domain.adguard.settingsFileName

/** The import question names every switch (plan 2026-12-29-adguard-server-actions, Task 4). */
class AdGuardServerActionsTitlesTest {

    @Test
    fun `every switch of a server has a name of its own`() {
        // A switch added to the registry without a name here would crash the question.
        assertEquals(AdGuardSettingRegistry.all.toSet(), SWITCH_TITLES.keys)
        assertEquals(SWITCH_TITLES.size, SWITCH_TITLES.values.toSet().size)
    }

    @Test
    fun `the file is named after its server`() {
        assertEquals("Kids tablet settings.json", settingsFileName("Kids/tablet".replace("/", " ")))
        assertEquals("Main settings.json", settingsFileName("Main/:*"))
        assertEquals("settings.json", settingsFileName("???"))
    }
}
