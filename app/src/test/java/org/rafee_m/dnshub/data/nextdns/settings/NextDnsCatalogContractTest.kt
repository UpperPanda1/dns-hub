package org.rafee_m.dnshub.data.nextdns.settings

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * NextDNS's texts are a file that is replaced as a whole now and then. A text that is gone from it isn't noticed by the compiler: the page would show
 * the last part of its path.
 */
class NextDnsCatalogContractTest {
    // Unit tests run in the module's folder (app/).
    private val english: JsonObject = JsonParser.parseString(File("src/main/assets/locales/nextdns/en.json").readText()).asJsonObject

    private fun has(path: List<String>): Boolean {
        var at: JsonObject? = english
        path.dropLast(1).forEach { key -> at = at?.get(key)?.takeIf { it.isJsonObject }?.asJsonObject }
        return at?.get(path.last())?.takeIf { it.isJsonPrimitive }?.asString?.isNotBlank() == true
    }

    @Test
    fun `every switch has its name and description in the English texts`() {
        val paths = listOf(NextDnsSettingRegistry.security, NextDnsSettingRegistry.privacy, NextDnsSettingRegistry.parentalControl, NextDnsSettingRegistry.settings)
            .flatMap { it.settings }
            .flatMap { setting -> listOfNotNull(setting.locale.titlePath, setting.locale.descriptionPath) }
            .filter { it.isNotEmpty() }
        assertTrue("the test looks at something", paths.size > 30)
        assertEquals(emptyList<List<String>>(), paths.filterNot(::has))
    }
}
