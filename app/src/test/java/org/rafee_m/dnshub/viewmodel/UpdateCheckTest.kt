package org.rafee_m.dnshub.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The update check is the app's only request to a host that isn't a DNS service (CLAUDE.md §7), so two rules are
 * pinned here: it asks **this** repository, and the `foss` flavor never asks at all.
 */
class UpdateCheckTest {

    @Test
    fun `update check asks our repository`() {
        assertEquals("https://api.github.com/repos/UpperPanda1/dns-hub/releases", RELEASES_API_URL)
        assertEquals("https://github.com/UpperPanda1/dns-hub/releases", RELEASES_PAGE_URL)
    }

    @Test
    fun `foss builds never check for updates`() {
        assertFalse(shouldCheckForUpdates(isFoss = true))
        assertTrue(shouldCheckForUpdates(isFoss = false))
    }

    private fun release(tag: String, extra: String = "") = """{"tag_name":"$tag"$extra}"""

    @Test
    fun `a newer release is reported without its v`() {
        assertEquals("0.2.0", newerReleaseVersion("0.1.0", "[${release("v0.2.0")}]"))
        assertEquals("0.2.0", newerReleaseVersion("0.1.0", "[${release("0.2.0")}]"))
    }

    @Test
    fun `versions are compared as numbers, not as text`() {
        assertEquals("0.10.0", newerReleaseVersion("0.9.0", "[${release("v0.10.0")}]"))
        assertNull(newerReleaseVersion("0.10.0", "[${release("v0.9.0")}]"))
    }

    @Test
    fun `the same or an older version is no update`() {
        assertNull(newerReleaseVersion("0.1.0", "[${release("v0.1.0")}]"))
        assertNull(newerReleaseVersion("0.1.0", "[${release("v0.0.9")}]"))
    }

    @Test
    fun `the highest version counts, wherever it stands in the list`() {
        val json = "[${release("v0.1.1")},${release("v0.3.0")},${release("v0.2.0")}]"
        assertEquals("0.3.0", newerReleaseVersion("0.1.0", json))
    }

    @Test
    fun `drafts, pre-releases and other tags are ignored`() {
        val json = "[" + listOf(
            release("v0.9.0", ""","prerelease":true"""),
            release("v0.8.0", ""","draft":true"""),
            release("nightly"),
            release("v0.7.0-rc1"),
            release("v99999999999999999999.0.0"),
            release("v0.2.0", ""","draft":false,"prerelease":false"""),
        ).joinToString(",") + "]"
        assertEquals("0.2.0", newerReleaseVersion("0.1.0", json))
    }

    @Test
    fun `an answer that can't be read is no update and no crash`() {
        val answers = listOf(
            null, "", "null", "[]", "[null]", "[{}]", "[1]", "not json", "[{\"tag_name\":", """{"message":"API rate limit exceeded"}""",
            release(""), "[${release("")}]", """[{"tag_name":null}]""", """[{"tag_name":{"a":1}}]""", """[{"tag_name":"v9.9.9","draft":"?"}]""",
        )
        answers.dropLast(1).forEach { assertNull("answer: $it", newerReleaseVersion("0.1.0", it)) }
        // An unreadable flag isn't "true": the release still counts.
        assertEquals("9.9.9", newerReleaseVersion("0.1.0", answers.last()))
    }

    @Test
    fun `an own version that isn't x y z never reports an update`() {
        assertNull(newerReleaseVersion("dev", "[${release("v0.2.0")}]"))
    }
}
