package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleImportMode.Add
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleImportMode.Replace

/** User rules as text: files and the editor (plan 2026-12-26-adguard-rules-import-export, Task 2). */
class AdGuardRuleTextTest {

    private fun lines(text: String, freeComments: Boolean = false) = adGuardRuleLines(text, freeComments)

    // --- text to rules ---

    @Test
    fun `line ends of every system, a byte order mark, blank lines and outer spaces make no difference`() {
        assertEquals(listOf("||a.example^", "||b.example^", "||c.example^"), lines("\uFEFF||a.example^\r\n\r\n ||b.example^ \r||c.example^").rules)
        assertEquals(listOf("||a.example^"), lines("||a.example^\n").rules)
        assertEquals(emptyList<String>(), lines(" \r\n\t\n").rules)
    }

    @Test
    fun `every kind of stored rule survives the way to text and back`() {
        val stored = listOf("||a.example^", "@@||b.example^", "! note", "!", "# note", "!rule||c.example^", "/^ad[0-9]+/", "0.0.0.0 d.example", "||a.example^", "example.org##.ad")
        assertEquals(stored, lines(adGuardRulesText(stored)).rules)
    }

    @Test
    fun `names are written as DNS carries them, comments stay`() {
        assertEquals(listOf("! münchen", "||xn--mnchen-3ya.de^"), lines("! münchen\n||münchen.de^").rules)
    }

    @Test
    fun `a line that can't be stored is named by its number, the others are kept`() {
        val read = lines("||a.example^\n\n" + "x".repeat(1025) + "\n||straße.de^\n" + "x".repeat(1024))

        assertEquals(mapOf(3 to AdGuardRuleLineProblem.TooLong, 4 to AdGuardRuleLineProblem.NoAsciiForm), read.problems)
        assertEquals(listOf("||a.example^", "x".repeat(1024)), read.rules)
    }

    @Test
    fun `the length counts as it is stored, in ASCII`() {
        // 1,020 characters as typed, more once the name is xn--….
        assertEquals(mapOf(1 to AdGuardRuleLineProblem.TooLong), lines("||ü.example^\$" + "x".repeat(1008)).problems)
    }

    @Test
    fun `an import can store hash comments as free ones, the editor leaves them`() {
        val text = "# hosts\n#rule||a.example^\n0.0.0.0 b.example # why\n##.banner"

        val free = lines(text, freeComments = true)
        assertEquals(listOf("! hosts", "!rule||a.example^", "0.0.0.0 b.example # why", "!#.banner"), free.rules)
        assertEquals(3, free.freedComments)
        assertEquals(1, countedUserRules(free.rules))

        assertEquals(text.lines(), lines(text).rules)
        assertEquals(0, lines(text).freedComments)
    }

    @Test
    fun `the rules never show up in a log line`() {
        assertFalse(lines("||secret.example^").toString().contains("secret"))
        assertFalse(AdGuardRuleFile.Text("||secret.example^").toString().contains("secret"))
        assertFalse(adGuardRuleImport(emptyList(), listOf("||secret.example^"), Add).toString().contains("secret"))
    }

    // --- a file ---

    @Test
    fun `a text file is read, also with a byte order mark`() {
        assertEquals("||ü.example^", (adGuardRuleFile("||ü.example^".toByteArray()) as AdGuardRuleFile.Text).text)
        val marked = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "||a.example^".toByteArray()
        assertEquals(listOf("||a.example^"), lines((adGuardRuleFile(marked) as AdGuardRuleFile.Text).text).rules)
    }

    @Test
    fun `a photo, a PDF or another encoding is no text file`() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val zeros = "||a.example^".toByteArray() + 0
        for (bytes in listOf(png, zeros, "||a.example^".toByteArray(Charsets.UTF_16), "||ü.example^".toByteArray(Charsets.ISO_8859_1))) {
            assertEquals(AdGuardRuleFile.NotText, adGuardRuleFile(bytes))
        }
    }

    @Test
    fun `an empty file and one that is too big say so`() {
        assertEquals(AdGuardRuleFile.Empty, adGuardRuleFile(ByteArray(0)))
        assertEquals(AdGuardRuleFile.Empty, adGuardRuleFile("\uFEFF\r\n \n".toByteArray()))
        assertEquals(AdGuardRuleFile.TooBig, adGuardRuleFile(ByteArray(ADGUARD_RULE_FILE_MAX + 1) { 'x'.code.toByte() }))
        assertTrue(adGuardRuleFile(ByteArray(ADGUARD_RULE_FILE_MAX) { 'x'.code.toByte() }) is AdGuardRuleFile.Text)
    }

    // --- what an import does ---

    private val own = listOf("||a.example^", "! note", "!rule||off.example^")

    @Test
    fun `adding appends what isn't there yet, on or off, and only once`() {
        val import = adGuardRuleImport(own, listOf("||a.example^", "||off.example^", "||new.example^", "!rule||new.example^", "! note", "! other"), Add)

        assertEquals(own + listOf("||new.example^", "! other"), import.after)
        assertEquals(1, import.addedRules)
        assertEquals(1, import.addedComments)
        assertEquals(4, import.alreadyThere)
        assertEquals(0, import.removed)
    }

    @Test
    fun `comments that repeat inside a file are kept, they are its structure`() {
        assertEquals(listOf("!", "||a.example^", "!"), adGuardRuleImport(emptyList(), listOf("!", "||a.example^", "!"), Add).after)
        assertEquals(listOf("!", "||a.example^", "!"), adGuardRuleImport(own, listOf("!", "||a.example^", "!", "||a.example^"), Replace).after)
    }

    @Test
    fun `replacing leaves only the file, and says how many go`() {
        val import = adGuardRuleImport(own, listOf("||b.example^", "||a.example^"), Replace)

        assertEquals(listOf("||b.example^", "||a.example^"), import.after)
        assertEquals(1, import.addedRules)
        assertEquals(1, import.alreadyThere)
        assertEquals(2, import.removed)
        assertTrue(import.changes)
    }

    @Test
    fun `a file with the same rules changes nothing`() {
        for (mode in AdGuardRuleImportMode.entries) assertFalse(mode.name, adGuardRuleImport(own, own, mode).changes)
    }

    @Test
    fun `only unblocking rules that newly apply are counted`() {
        val now = listOf("@@||old.example^", "!rule@@||off.example^")
        val file = listOf("@@||old.example^", "@@||new.example^", "!rule@@||later.example^", "! @@||c.example^", "@@/x/")

        assertEquals(2, adGuardRuleImport(now, file, Add).unblocking)
        assertEquals("switched on by replacing", 1, adGuardRuleImport(now, listOf("@@||off.example^"), Replace).unblocking)
    }

    // --- replacing the whole list ---

    @Test
    fun `the whole list is replaced only while it is what the user saw`() {
        val edit = replaceAllUserRules(expected = own, new = listOf("||b.example^"))

        assertEquals(listOf("||b.example^"), edit(own))
        for (changed in listOf(own + "||web.example^", own.reversed(), own.drop(1), emptyList())) assertNull(edit(changed))
        // The answer to an earlier try was lost, but AdGuard has it: nothing left to do, and nobody else changed anything.
        assertEquals(listOf("||b.example^"), edit(listOf("||b.example^")))
    }
}
