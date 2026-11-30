package org.rafee_m.dnshub.data

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * The encrypted credential files must never leave the phone (CLAUDE.md §11). Android copies app files in two ways:
 * cloud backup and device-to-device transfer. On some devices `allowBackup="false"` stops only the first, so each
 * file is excluded explicitly in both rule files [live 2026-11-28,
 * https://developer.android.com/identity/data/autobackup].
 *
 * Why it matters: the files would arrive on the new phone without the Android Keystore key that decrypts them
 * (Keystore keys never leave the device), and Tink's keyset loader then throws on every sign-in.
 *
 * Gradle runs unit tests with the module directory (`app/`) as the working directory, so the resource files are
 * read from `src/main/res/xml/`.
 */
class BackupRulesContractTest {

    @Test
    fun `credential files are excluded from cloud backup, device transfer and old backup`() {
        val extraction = parse("src/main/res/xml/data_extraction_rules.xml")
        val oldBackup = parse("src/main/res/xml/backup_rules.xml")

        CredentialFiles.ALL.forEach { name ->
            val path = "$name.xml"
            assertTrue("cloud-backup must exclude $path", extraction.excludes("cloud-backup", path))
            assertTrue("device-transfer must exclude $path", extraction.excludes("device-transfer", path))
            assertTrue("full-backup-content must exclude $path", oldBackup.excludes(null, path))
        }
    }

    private fun parse(path: String): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path)).documentElement

    /** True if an `<exclude domain="sharedpref" path=…>` sits under [section] (or directly under the root). */
    private fun Element.excludes(section: String?, path: String): Boolean {
        val parents = if (section == null) {
            listOf(this)
        } else {
            getElementsByTagName(section).let { nodes -> (0 until nodes.length).map { nodes.item(it) as Element } }
        }
        return parents.any { parent ->
            val excludes = parent.getElementsByTagName("exclude")
            (0 until excludes.length).map { excludes.item(it) as Element }.any { exclude ->
                exclude.getAttribute("domain") == "sharedpref" && exclude.getAttribute("path") == path
            }
        }
    }
}
