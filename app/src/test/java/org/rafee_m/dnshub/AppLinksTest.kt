package org.rafee_m.dnshub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The app's own links must point at DNS Hub, never at the ADNS project it started from. */
class AppLinksTest {

    @Test
    fun `repository link is this repository`() {
        assertEquals("https://github.com/UpperPanda1/dns-hub", AppLinks.REPOSITORY)
    }

    @Test
    fun `no translation project until DNS Hub has one`() {
        assertNull(AppLinks.TRANSLATIONS)
    }
}
