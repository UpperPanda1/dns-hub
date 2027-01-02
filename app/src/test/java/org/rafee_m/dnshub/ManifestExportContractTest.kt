package org.rafee_m.dnshub

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.services.restartsService
import org.w3c.dom.Element

/**
 * Every component another app can start is a door into the app (CLAUDE.md §11: "review on every manifest change").
 * This test pins the list of exported components, so a new door fails the build until someone reviews it and adds it
 * here on purpose.
 *
 * Gradle runs unit tests with the module directory (`app/`) as the working directory, so the manifest is read from
 * `src/main/`. Library manifests are merged later and are not covered (only our own declarations).
 */
class ManifestExportContractTest {

    private val manifest: Element =
        DocumentBuilderFactory.newInstance()
            .apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(File("src/main/AndroidManifest.xml"))
            .documentElement

    @Test
    fun `only the reviewed components are exported`() {
        assertEquals(
            setOf(
                ".MainActivity", // launcher; must not act on any action from other apps (C10)
                ".services.BootReceiver", // acts only on its two actions, which only the system may send
                ".services.AdnsTileService", // guarded by BIND_QUICK_SETTINGS_TILE (system only)
                "rikka.shizuku.ShizukuProvider", // Shizuku's own binder hand-off
            ),
            components().filter { it.attr("exported") == "true" }.map { it.attr("name") }.toSet(),
        )
    }

    @Test
    fun `the shortcut toggle activity is not exported`() {
        val toggle = components().single { it.attr("name") == ".services.ShortcutToggleActivity" }
        assertEquals("false", toggle.attr("exported"))
    }

    /** One without the other does nothing: an action only in the manifest is ignored, one only in the code never arrives. */
    @Test
    fun `after a reboot and after an update of the app the service gets its start`() {
        val receiver = components().single { it.attr("name") == ".services.BootReceiver" }
        val actions = receiver.getElementsByTagName("action")
        val declared = (0 until actions.length).map { (actions.item(it) as Element).attr("name") }

        assertEquals(
            setOf("android.intent.action.BOOT_COMPLETED", "android.intent.action.MY_PACKAGE_REPLACED"),
            declared.toSet(),
        )
        assertTrue(declared.all(::restartsService))
        assertFalse(restartsService("android.intent.action.MAIN"))
        assertFalse(restartsService(null))
    }

    private fun components(): List<Element> =
        listOf("activity", "receiver", "service", "provider").flatMap { tag ->
            val nodes = manifest.getElementsByTagName(tag)
            (0 until nodes.length).map { nodes.item(it) as Element }
        }

    private fun Element.attr(name: String): String = getAttributeNS(ANDROID_NS, name)

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }
}
