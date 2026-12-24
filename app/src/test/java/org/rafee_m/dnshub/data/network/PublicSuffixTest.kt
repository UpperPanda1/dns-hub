package org.rafee_m.dnshub.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * In a JVM test OkHttp's Android build can't read its list (it is an Android asset), which is exactly the failure this has to
 * survive. That the list loads and knows `co.uk` was checked in a throwaway Robolectric copy (CHANGES 2026-12-23).
 */
class PublicSuffixTest {

    @Test(timeout = 10_000)
    fun `without the list nothing is called a public suffix, and nothing throws`() {
        assertFalse(isPublicSuffix("co.uk"))
        assertFalse(isPublicSuffix("example.com"))
    }

    @Test
    fun `text that is no host name is no suffix`() {
        assertFalse(isPublicSuffix("not a host"))
        assertFalse(isPublicSuffix(""))
    }

    @Test(timeout = 10_000)
    fun `without the list a domain is its own site`() {
        assertEquals("grpc.chat.signal.org", siteOf("grpc.chat.signal.org"))
        assertEquals("not a host", siteOf("not a host"))
        assertEquals("", siteOf(""))
    }
}
