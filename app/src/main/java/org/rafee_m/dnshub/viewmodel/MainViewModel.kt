package org.rafee_m.dnshub.viewmodel

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import org.rafee_m.dnshub.BuildConfig
import org.rafee_m.dnshub.data.AppRuntimeRepositories
import org.rafee_m.dnshub.data.DnsRepository
import org.rafee_m.dnshub.data.activation.ActivationRepositories
import org.rafee_m.dnshub.data.dns.DnsConfigurationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale


/** GitHub's API for this repository's releases: the only non-DNS host the app contacts (`normal` flavor only). */
internal const val RELEASES_API_URL = "https://api.github.com/repos/UpperPanda1/dns-hub/releases"

/** The page the "update available" dialog opens in the browser. */
internal const val RELEASES_PAGE_URL = "https://github.com/UpperPanda1/dns-hub/releases"

/**
 * The `foss` flavor (F-Droid) must make no request except to DNS services, so it never checks for updates.
 * A plain function, so the rule is unit-tested (`UpdateCheckTest`) instead of hidden in a composable.
 */
internal fun shouldCheckForUpdates(isFoss: Boolean): Boolean = !isFoss

/**
 * The version of the highest published release in GitHub's answer [releasesJson] when it is higher than [current],
 * without the tag's `v`; otherwise `null`. Drafts, pre-releases and tags that aren't `x.y.z` don't count, and an answer
 * that can't be read is "no update", never an exception. Compared as numbers: as text, 0.10.0 would be older than 0.9.0.
 *
 * Parsed with Gson and not `org.json`: that one is part of Android, so in JVM unit tests it is only an empty stub.
 */
internal fun newerReleaseVersion(current: String, releasesJson: String?): String? {
    val own = AppVersion.of(current) ?: return null
    val releases = try {
        JsonParser.parseString(releasesJson.orEmpty()) as? JsonArray
    } catch (_: JsonParseException) {
        null
    } ?: return null
    return releases.asSequence()
        .filterIsInstance<JsonObject>()
        .filterNot { it.isTrue("draft") || it.isTrue("prerelease") }
        .mapNotNull { release -> (release.get("tag_name") as? JsonPrimitive)?.asString?.let(AppVersion::of) }
        .maxOrNull()
        ?.takeIf { it > own }
        ?.toString()
}

private fun JsonObject.isTrue(field: String): Boolean = (get(field) as? JsonPrimitive)?.let { it.isBoolean && it.asBoolean } == true

/** `x.y.z`, as in `versionName` and in a release's tag. */
private data class AppVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<AppVersion> {
    override fun compareTo(other: AppVersion): Int = compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch })
    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        private val FORM = Regex("""v?([0-9]+)\.([0-9]+)\.([0-9]+)""")

        /** `null` for any other text, also for a number too large for an [Int]. */
        fun of(text: String): AppVersion? {
            val (major, minor, patch) = FORM.matchEntire(text)?.destructured ?: return null
            return AppVersion(major.toIntOrNull() ?: return null, minor.toIntOrNull() ?: return null, patch.toIntOrNull() ?: return null)
        }
    }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = DnsRepository(application)
    private val sharedPrefs = application.getSharedPreferences("adns_settings", Context.MODE_PRIVATE)
    private val activationRepository = ActivationRepositories.getInstance(application)
    val capabilities = AppRuntimeRepositories.capabilities(application).state
    private val _lastDnsResult = MutableStateFlow<DnsConfigurationResult?>(null)
    val lastDnsResult = _lastDnsResult.asStateFlow()

    val dnsUrlFlow: StateFlow<String> = repository.getDnsUrlFlow()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = repository.getDnsUrl() ?: ""
        )

    val adBlockingState: StateFlow<Boolean> = repository.getDnsStatusFlow()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = repository.isAdBlockingActive()
        )

    fun toggleDns() {
        activationRepository.refreshPermission()
        if (!activationRepository.state.value.canControlPrivateDns) {
            _lastDnsResult.value = DnsConfigurationResult.PermissionMissing
            return
        }
        viewModelScope.launch {
            _lastDnsResult.value = repository.toggle()
        }
    }

    val runningTimeFlow: StateFlow<String> = flow {
        while (true) {
            val start = repository.getStartTime()
            if (start > 0 && repository.isAdBlockingActive()) {
                val duration = System.currentTimeMillis() - start
                emit(formatDuration(duration))
            } else {
                emit("00:00:00")
            }
            delay(1000)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "00:00:00")

    private fun formatDuration(durationMs: Long): String {
        val seconds = (durationMs / 1000) % 60
        val minutes = (durationMs / (1000 * 60)) % 60
        val hours = (durationMs / (1000 * 60 * 60))
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }

    fun checkForUpdate(onResult: (String?) -> Unit) {
        if (!shouldCheckForUpdates(BuildConfig.IS_FOSS)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val request = Request.Builder().url(RELEASES_API_URL).build()
                // `use` closes the answer in every case; an open one would keep its connection.
                val (answered, body) = OkHttpClient().newCall(request).execute().use { it.isSuccessful to it.body.string() }
                val newer = if (answered) newerReleaseVersion(BuildConfig.VERSION_NAME, body) else null
                val alreadyShown = sharedPrefs.getBoolean("isNewUpdateDismissed", false)
                // An error answer (e.g. GitHub's rate limit) says nothing about versions, so it changes nothing.
                if (answered) sharedPrefs.edit { putBoolean("isNewUpdateDismissed", newer != null) }
                withContext(Dispatchers.Main) { onResult(newer.takeUnless { alreadyShown }) }
            } catch (e: java.io.IOException) {
                Log.e("MainViewModel", "Network error checking update", e)
                withContext(Dispatchers.Main) { onResult(null) }
            }
        }
    }
}
