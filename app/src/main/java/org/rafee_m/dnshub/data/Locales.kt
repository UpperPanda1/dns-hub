package org.rafee_m.dnshub.data

import android.content.Context
import org.rafee_m.dnshub.BuildConfig
import org.rafee_m.dnshub.data.localization.canonicalLocaleTag
import org.rafee_m.dnshub.data.localization.mergeCatalog
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

object Locales {
    private const val DIRECTORY = "locales/nextdns"
    private const val ENGLISH_ASSET = "$DIRECTORY/en.json"

    private lateinit var appContext: Context
    private val catalog = LazyCatalog(::read)

    /**
     * Chooses the language; cheap, for nothing is read yet. Each file is about 57 KB of JSON and was read on the main thread before the first frame until
     * 2027-01-01, also when Android had started the app only for its tile.
     */
    fun select(context: Context, languageTag: String) {
        appContext = context.applicationContext
        catalog.use(canonicalLocaleTag(languageTag))
    }

    /** Reads the texts now, if they aren't there yet. Blocks: for a background thread, while the first page is being built. */
    fun prepare() {
        catalog.get()
    }

    private fun read(tag: String): Map<String, Any> {
        val english = readCatalog(appContext, ENGLISH_ASSET)
        if (tag == "en") return english
        val asset = appContext.assets.list(DIRECTORY)
            ?.firstOrNull { file ->
                file.endsWith(".json", ignoreCase = true) &&
                    canonicalLocaleTag(file.substringBeforeLast('.')) == tag
            } ?: return english
        return mergeCatalog(english, readCatalog(appContext, "$DIRECTORY/$asset"))
    }

    private fun readCatalog(context: Context, path: String): Map<String, Any> =
        context.assets.open(path).bufferedReader().use { reader ->
            Gson().fromJson(
                reader,
                object : TypeToken<Map<String, Any>>() {}.type,
            )
        }

    private fun missing(path: Array<out String>): String =
        if (BuildConfig.DEBUG) {
            "[missing:${path.joinToString(".")}]"
        } else {
            path.lastOrNull().orEmpty()
        }

    fun getString(vararg path: String): String =
        (getNode(*path) as? String)?.takeIf { it.isNotBlank() } ?: missing(path)

    fun getPlainString(
        path: Array<out String>,
        values: Map<String, String> = emptyMap(),
    ): String {
        val input = getString(*path)
        val builder = StringBuilder()
        var index = 0
        while (index < input.length) {
            val char = input[index]
            when {
                char == '{' && index + 1 < input.length && input[index + 1] == '{' -> {
                    val end = input.indexOf("}}", index + 2)
                    if (end != -1) {
                        val key = input.substring(index + 2, end)
                        builder.append(values[key].orEmpty())
                        index = end + 2
                    } else {
                        builder.append(char)
                        index++
                    }
                }

                char == '<' -> {
                    var cursor = index + 1
                    if (cursor < input.length && input[cursor] == '/') cursor++
                    val startDigits = cursor
                    while (cursor < input.length && input[cursor].isDigit()) cursor++
                    if (cursor > startDigits && cursor < input.length && input[cursor] == '>') {
                        index = cursor + 1
                    } else {
                        builder.append(char)
                        index++
                    }
                }

                else -> {
                    builder.append(char)
                    index++
                }
            }
        }
        return builder.toString()
    }

    @Suppress("UNCHECKED_CAST")
    fun getMap(vararg path: String): Map<String, Any>? = getNode(*path) as? Map<String, Any>

    fun getNode(vararg path: String): Any? {
        var current: Any? = catalog.get()
        for (key in path) {
            current = if (current is Map<*, *>) current[key] else return null
        }
        return current
    }
}

/**
 * The texts of one language, read when somebody first asks for them, and only once: a second thread waits for the first one's answer instead of
 * reading too.
 *
 * @param load reads the texts of a language; slow.
 */
internal class LazyCatalog(private val load: (tag: String) -> Map<String, Any>) {
    private class Loaded(val tag: String, val texts: Map<String, Any>)

    @Volatile
    private var wanted: String? = null

    @Volatile
    private var loaded: Loaded? = null

    fun use(tag: String) {
        wanted = tag
    }

    fun get(): Map<String, Any> {
        val tag = wanted ?: return emptyMap()
        loaded?.let { if (it.tag == tag) return it.texts }
        return synchronized(this) {
            loaded?.takeIf { it.tag == tag }?.texts ?: load(tag).also { loaded = Loaded(tag, it) }
        }
    }
}
