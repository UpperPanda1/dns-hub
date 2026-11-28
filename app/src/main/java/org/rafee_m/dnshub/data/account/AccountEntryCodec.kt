package org.rafee_m.dnshub.data.account

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/**
 * Turns one [StoredAccount] into the JSON text that is encrypted into its storage entry, and back.
 *
 * Why Gson's **tree** API (`JsonObject`) and not `gson.toJson(account)`: reflection-based Gson needs R8 keep rules
 * for every field (CLAUDE.md §9 "JSON models"), and a renamed Kotlin property would silently change the stored
 * format. Here every key is written by hand, so the format is fixed and R8-safe.
 *
 * [decode] never throws: anything it doesn't fully understand (another format version, an unknown service or
 * credential type, a missing secret) gives `null`, and the repository skips that entry.
 */
internal object AccountEntryCodec {
    private const val VERSION = 1

    fun encode(account: StoredAccount): String = JsonObject().apply {
        addProperty(KEY_VERSION, VERSION)
        addProperty(KEY_SERVICE, account.service.storageValue)
        account.email?.let { addProperty(KEY_EMAIL, it) }
        account.profileId?.let { addProperty(KEY_PROFILE_ID, it) }
        account.profileName?.let { addProperty(KEY_PROFILE_NAME, it) }
        account.adGuardAccountId?.let { addProperty(KEY_ADGUARD_ACCOUNT_ID, it) }
        account.credential?.let { add(KEY_CREDENTIAL, encodeCredential(it)) }
    }.toString()

    fun decode(id: AccountId, json: String): StoredAccount? {
        val root = try {
            JsonParser.parseString(json) as? JsonObject
        } catch (_: JsonParseException) {
            null
        } ?: return null
        if (root.int(KEY_VERSION) != VERSION) return null
        val service = DnsService.fromStorage(root.string(KEY_SERVICE)) ?: return null
        val credential = when (val element = root.get(KEY_CREDENTIAL)) {
            null -> null
            !is JsonObject -> return null
            else -> decodeCredential(element) ?: return null
        }
        return StoredAccount(
            id = id,
            service = service,
            email = root.string(KEY_EMAIL),
            profileId = root.string(KEY_PROFILE_ID),
            profileName = root.string(KEY_PROFILE_NAME),
            adGuardAccountId = root.long(KEY_ADGUARD_ACCOUNT_ID),
            credential = credential,
        )
    }

    private fun encodeCredential(credential: AccountCredential): JsonObject = JsonObject().apply {
        when (credential) {
            is AccountCredential.NextDnsApiKey -> {
                addProperty(KEY_TYPE, TYPE_NEXTDNS_API_KEY)
                addProperty(KEY_KEY, credential.key)
            }

            is AccountCredential.AdGuard -> when (val value = credential.value) {
                is AdGuardCredential.ApiKey -> {
                    addProperty(KEY_TYPE, TYPE_ADGUARD_API_KEY)
                    addProperty(KEY_KEY, value.key)
                }

                is AdGuardCredential.OAuth -> {
                    addProperty(KEY_TYPE, TYPE_ADGUARD_OAUTH)
                    addProperty(KEY_ACCESS_TOKEN, value.accessToken)
                    addProperty(KEY_REFRESH_TOKEN, value.refreshToken)
                    addProperty(KEY_EXPIRES_AT, value.expiresAtMillis)
                }
            }
        }
    }

    private fun decodeCredential(json: JsonObject): AccountCredential? = when (json.string(KEY_TYPE)) {
        TYPE_NEXTDNS_API_KEY -> json.string(KEY_KEY)?.let(AccountCredential::NextDnsApiKey)
        TYPE_ADGUARD_API_KEY -> json.string(KEY_KEY)?.let {
            AccountCredential.AdGuard(AdGuardCredential.ApiKey(it))
        }

        TYPE_ADGUARD_OAUTH -> {
            val access = json.string(KEY_ACCESS_TOKEN)
            val refresh = json.string(KEY_REFRESH_TOKEN)
            val expiresAt = json.long(KEY_EXPIRES_AT)
            if (access != null && refresh != null && expiresAt != null) {
                AccountCredential.AdGuard(AdGuardCredential.OAuth(access, refresh, expiresAt))
            } else {
                null
            }
        }

        else -> null
    }

    /** A string field, or `null` if it is missing, JSON `null`, not a string, or blank. */
    private fun JsonObject.string(key: String): String? =
        primitive(key)?.takeIf { it.isString }?.asString?.takeIf(String::isNotBlank)

    private fun JsonObject.long(key: String): Long? =
        primitive(key)?.takeIf { it.isNumber }?.asNumber?.toLong()

    private fun JsonObject.int(key: String): Int? =
        primitive(key)?.takeIf { it.isNumber }?.asNumber?.toInt()

    private fun JsonObject.primitive(key: String) =
        get(key)?.takeIf(JsonElement::isJsonPrimitive)?.asJsonPrimitive

    private const val KEY_VERSION = "v"
    private const val KEY_SERVICE = "service"
    private const val KEY_EMAIL = "email"
    private const val KEY_PROFILE_ID = "profileId"
    private const val KEY_PROFILE_NAME = "profileName"
    private const val KEY_ADGUARD_ACCOUNT_ID = "adGuardAccountId"
    private const val KEY_CREDENTIAL = "credential"
    private const val KEY_TYPE = "type"
    private const val KEY_KEY = "key"
    private const val KEY_ACCESS_TOKEN = "accessToken"
    private const val KEY_REFRESH_TOKEN = "refreshToken"
    private const val KEY_EXPIRES_AT = "expiresAtMillis"
    private const val TYPE_NEXTDNS_API_KEY = "nextdns_api_key"
    private const val TYPE_ADGUARD_API_KEY = "adguard_api_key"
    private const val TYPE_ADGUARD_OAUTH = "adguard_oauth"
}
