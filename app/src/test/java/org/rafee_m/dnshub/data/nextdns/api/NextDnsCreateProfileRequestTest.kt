package org.rafee_m.dnshub.data.nextdns.api

import com.google.gson.Gson
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Test

class NextDnsCreateProfileRequestTest {
    @Test
    fun `a new profile gets what NextDNS's website gives it`() {
        assertEquals(
            JsonParser.parseString(
                """{"name":"Home","security":{"threatIntelligenceFeeds":true,"cryptojacking":true},
                    "privacy":{"blocklists":[{"id":"nextdns-recommended"}],"rotatingAdDomains":true,"disguisedTrackers":true,"allowAffiliate":true},
                    "settings":{"logs":{"enabled":true},"performance":{"ecs":true},"csam":true}}""",
            ),
            Gson().toJsonTree(NextDnsCreateProfileRequest.withName("Home")),
        )
    }
}
