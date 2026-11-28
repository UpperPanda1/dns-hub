package org.rafee_m.dnshub.data.adguard.api

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import org.rafee_m.dnshub.domain.ApiProblem

/**
 * Reads the error codes out of an AdGuard DNS error body.
 *
 * AdGuard answers errors in several shapes (docs/API.md §3.1, seen live on 2026-11-28):
 * - `ErrorResponse` for validation errors: `{"error_code": "...", "fields": [{"field", "error_code"}]}`;
 * - OAuth errors from `/oauth_token`: `{"error": "...", "error_code": "2fa_required" | null, ...}`;
 * - a 404 for an unknown id: `{"message": "Not Found", "status": "404"}`;
 * - a 400 for a bad query parameter: `{"success": false, "error": "..."}`;
 * - an **empty** body for every 401.
 *
 * Only machine-readable codes are kept. The human `message` texts are never read, because the app shows its
 * own strings (CLAUDE.md §9 "Errors shown to users"). Anything unexpected gives an empty list rather than an
 * exception: a broken error body must never crash the screen that asked.
 */
internal object AdGuardErrorParser {

    fun parse(body: String?): List<ApiProblem> {
        val root = body
            ?.takeIf(String::isNotBlank)
            ?.let(::parseObject)
            ?: return emptyList()

        val problems = mutableListOf<ApiProblem>()
        val topCode = root.stringOrNull("error_code")
        when {
            topCode != null -> problems += ApiProblem(topCode)
            // OAuth errors such as `invalid_grant` put their only code in "error" (and error_code is null).
            // The 400 parameter shape also has "error", but next to `"success": false`, and there it is prose.
            !root.has("success") -> root.stringOrNull("error")?.let { problems += ApiProblem(it) }
        }

        root.get("fields")
            ?.takeIf(JsonElement::isJsonArray)
            ?.asJsonArray
            ?.forEach { element ->
                val field = element.takeIf(JsonElement::isJsonObject)?.asJsonObject ?: return@forEach
                val code = field.stringOrNull("error_code") ?: return@forEach
                problems += ApiProblem(code = code, field = field.stringOrNull("field"))
            }
        return problems
    }

    private fun parseObject(raw: String): JsonObject? = try {
        JsonParser.parseString(raw).takeIf(JsonElement::isJsonObject)?.asJsonObject
    } catch (_: JsonParseException) {
        null
    }

    private fun JsonObject.stringOrNull(name: String): String? =
        get(name)
            ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }
            ?.asString
            ?.takeIf(String::isNotBlank)
}
