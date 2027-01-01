package org.rafee_m.dnshub.data.nextdns.api

import com.google.gson.annotations.SerializedName

data class NextDnsProfilesResponse(
    @SerializedName("data") val data: List<NextDnsProfile>,
)

data class NextDnsProfile(
    @SerializedName("id") val id: String,
    @SerializedName("fingerprint") val fingerprint: String? = null,
    @SerializedName("role") val role: String? = null,
    @SerializedName("name") val name: String,
)

/** What NextDNS's own website gives a new profile (its code, read 2027-01-01). ADNS sends more, of which the website drops some before sending. */
data class NextDnsCreateProfileRequest(
    @SerializedName("name") val name: String,
    @SerializedName("security") val security: Map<String, Boolean> = mapOf(
        "threatIntelligenceFeeds" to true,
        "cryptojacking" to true,
    ),
    @SerializedName("privacy") val privacy: Map<String, Any> = mapOf(
        "blocklists" to listOf(mapOf("id" to "nextdns-recommended")),
        "rotatingAdDomains" to true,
        "disguisedTrackers" to true,
        "allowAffiliate" to true,
    ),
    @SerializedName("settings") val settings: Map<String, Any> = mapOf(
        "logs" to mapOf("enabled" to true),
        "performance" to mapOf("ecs" to true),
        "csam" to true,
    ),
) {
    companion object {
        fun withName(name: String) = NextDnsCreateProfileRequest(name = name)
    }
}
