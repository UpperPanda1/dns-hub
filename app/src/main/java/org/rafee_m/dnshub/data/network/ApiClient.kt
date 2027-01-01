package org.rafee_m.dnshub.data.network

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import java.util.UUID
import org.rafee_m.dnshub.BuildConfig
import org.rafee_m.dnshub.data.account.AccountAdGuardCredentialSource
import org.rafee_m.dnshub.data.account.AccountRepositories
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.auth.AdGuardAuthApi
import org.rafee_m.dnshub.data.adguard.auth.AdGuardAuthRepository
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.web.AdGuardLinkIpApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.data.nextdns.api.NextDnsApi
import org.rafee_m.dnshub.data.nextdns.api.NextDnsApiKeyAuthApi
import org.rafee_m.dnshub.data.nextdns.api.NextDnsCookieAuthApi
import org.rafee_m.dnshub.data.nextdns.api.NextDnsIpv4Api
import org.rafee_m.dnshub.data.nextdns.api.NextDnsLinkIpApi
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsSessionManager
import org.rafee_m.dnshub.data.nextdns.connection.NextDnsConnectionApi
import org.rafee_m.dnshub.domain.account.AccountId
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.Locale
import java.util.concurrent.TimeUnit

object ApiClient {

    private const val API_BASE_URL = "https://api.nextdns.io/"
    private const val API_HOST = "api.nextdns.io"
    private const val IPV4_API_BASE_URL = "https://ipv4.api.nextdns.io/"
    private const val IPV4_API_HOST = "ipv4.api.nextdns.io"
    private const val LINK_IP_BASE_URL = "https://link-ip.nextdns.io/"
    private const val ADGUARD_BASE_URL = "https://$ADGUARD_API_HOST/"
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/148.0.0.0 Safari/537.36"

    private lateinit var nextDnsApiInternal: NextDnsApi
    private lateinit var nextDnsIpv4ApiInternal: NextDnsIpv4Api
    private lateinit var nextDnsCookieAuthApiInternal: NextDnsCookieAuthApi
    private lateinit var nextDnsApiKeyAuthApiInternal: NextDnsApiKeyAuthApi
    private lateinit var nextDnsLinkIpApiInternal: NextDnsLinkIpApi
    private lateinit var nextDnsConnectionApiInternal: NextDnsConnectionApi
    private lateinit var accountClient: (account: () -> AccountId?) -> OkHttpClient
    private lateinit var nextDnsAccountApis: SingleSlotCache<AccountId, NextDnsApi>
    private lateinit var adGuardApis: SingleSlotCache<AccountId, AdGuardApis>
    private lateinit var adGuardAuthRepositoryInternal: AdGuardAuthRepository
    private lateinit var adGuardLinkIpApiInternal: AdGuardLinkIpApi
    private lateinit var adGuardProbeApis: (FixedAdGuardCredentialSource) -> AdGuardApi

    private lateinit var appContext: Context

    /**
     * True once everything above is there. `@Volatile` and set last: a thread that reads `true` then also sees what was written before it, which
     * plain fields don't promise between threads. https://kotlinlang.org/api/core/kotlin-stdlib/kotlin.jvm/-volatile/
     */
    @Volatile
    private var built = false

    /**
     * Remembers the app's context; call it once, from `Application.onCreate()`. The clients themselves are built by the first call that needs one, or by
     * [prepare]: building them here held up every start of the process, also those for the tile and after a reboot, which use no network.
     */
    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /** Builds the clients now, if they aren't there yet. Takes a while: for a background thread, while the first page is being built. */
    @Synchronized
    fun prepare() {
        if (built) return
        check(::appContext.isInitialized) { "ApiClient not initialized. Call ApiClient.init(context) before using it." }
        build()
        built = true
    }

    private fun build() {
        val accounts = AccountRepositories.getInstance(appContext)
        val sessionManager = NextDnsSessionManager.getInstance(appContext)

        val dispatcher = okhttp3.Dispatcher().apply {
            maxRequests = 30
            maxRequestsPerHost = 15
        }

        val baseClient = OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .addInterceptor { chain ->
                val originalRequest = chain.request()
                val request = originalRequest.newBuilder()
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json, text/plain, */*")
                    .build()
                chain.proceed(request)
            }
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        // Every call belongs to the account that is active when it starts (design approach A).
        accountClient = { account ->
            nextDnsAccountClient(
                base = baseClient,
                account = account,
                apiKey = accounts::nextDnsKey,
                onUnauthorized = sessionManager::unauthorized,
                allowedHosts = setOf(API_HOST, IPV4_API_HOST),
            )
        }
        val authenticatedClient = accountClient { accounts.activeId() }

        val cookieAuthClient = baseClient.newBuilder()
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("Origin", "https://my.nextdns.io")
                    .header("Referer", "https://my.nextdns.io/")
                    .build()
                chain.proceed(request)
            }
            .build()

        nextDnsApiInternal = retrofit(API_BASE_URL, authenticatedClient)
            .create(NextDnsApi::class.java)
        nextDnsIpv4ApiInternal = retrofit(IPV4_API_BASE_URL, authenticatedClient)
            .create(NextDnsIpv4Api::class.java)
        nextDnsCookieAuthApiInternal = retrofit(API_BASE_URL, cookieAuthClient)
            .create(NextDnsCookieAuthApi::class.java)
        nextDnsApiKeyAuthApiInternal = retrofit(API_BASE_URL, baseClient)
            .create(NextDnsApiKeyAuthApi::class.java)
        nextDnsLinkIpApiInternal = retrofit(LINK_IP_BASE_URL, baseClient)
            .create(NextDnsLinkIpApi::class.java)
        nextDnsConnectionApiInternal = retrofit(API_BASE_URL, baseClient)
            .create(NextDnsConnectionApi::class.java)

        // AdGuard (plan §0.7 Slice 3e). Exactly one of each for the whole app: the lock set (see
        // adGuardAccountClient), the credential source and the auth repository whose refresh the authenticator uses.
        val adGuardHeaders = AdGuardHeadersInterceptor(
            userAgent = adGuardUserAgent(BuildConfig.VERSION_NAME),
            language = ::appLanguageTag,
        )
        val adGuardAuthApi = retrofit(ADGUARD_BASE_URL, adGuardAuthClient(baseClient, adGuardHeaders))
            .create(AdGuardAuthApi::class.java)
        val adGuardAuth = AdGuardAuthRepository(adGuardAuthApi)
        val adGuardCredentials = AccountAdGuardCredentialSource(accounts)
        val adGuardLocks = AdGuardRefreshLocks()
        adGuardAuthRepositoryInternal = adGuardAuth
        adGuardLinkIpApiInternal = retrofit(ADGUARD_LINK_BASE_URL, adGuardLinkClient(baseClient, adGuardHeaders))
            .create(AdGuardLinkIpApi::class.java)
        adGuardApis = SingleSlotCache { account ->
            val client = adGuardAccountClient(
                base = baseClient,
                account = account,
                credentials = adGuardCredentials,
                locks = adGuardLocks,
                refresh = adGuardAuth::refreshBlocking,
                headers = adGuardHeaders,
            )
            // Two interfaces on one client: the same credential, refresh lock and connections (plan Task 1b).
            val retrofit = retrofit(ADGUARD_BASE_URL, client)
            AdGuardApis(retrofit.create(AdGuardApi::class.java), retrofit.create(AdGuardWebApi::class.java))
        }
        adGuardProbeApis = { source ->
            val client = adGuardAccountClient(
                base = baseClient,
                account = AccountId("probe-${UUID.randomUUID()}"),
                credentials = source,
                locks = adGuardLocks,
                refresh = adGuardAuth::refreshBlocking,
                headers = adGuardHeaders,
            )
            retrofit(ADGUARD_BASE_URL, client).create(AdGuardApi::class.java)
        }
        nextDnsAccountApis = SingleSlotCache { account ->
            retrofit(API_BASE_URL, accountClient { account }).create(NextDnsApi::class.java)
        }
    }

    /**
     * The language the app shows, as a BCP 47 tag ("de-DE"): the one picked in DNS Hub's language setting
     * (AppCompat per-app language), else the phone's. Same order as `localizedContext` uses.
     */
    private fun appLanguageTag(): String? =
        AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag() ?: Locale.getDefault().toLanguageTag()

    /**
     * One JSON converter for every Retrofit object. `GsonConverterFactory.create()` makes a new `Gson` each time
     * (read in converter-gson 3.0.0), and each `Gson` learns every DTO class by reflection on first use and keeps
     * that in its own cache (`typeTokenCache`, gson 2.11.0). Sharing one means each DTO is learned once per app
     * run. `Gson` is thread-safe, so all clients may use it at once. Same default configuration as before.
     */
    private val gsonConverter: GsonConverterFactory = GsonConverterFactory.create()

    private fun retrofit(baseUrl: String, client: OkHttpClient): Retrofit =
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(gsonConverter)
            .build()

    val nextDnsApi: NextDnsApi
        get() = initialized { nextDnsApiInternal }

    val nextDnsIpv4Api: NextDnsIpv4Api
        get() = initialized { nextDnsIpv4ApiInternal }

    val nextDnsCookieAuthApi: NextDnsCookieAuthApi
        get() = initialized { nextDnsCookieAuthApiInternal }

    val nextDnsApiKeyAuthApi: NextDnsApiKeyAuthApi
        get() = initialized { nextDnsApiKeyAuthApiInternal }

    val nextDnsLinkIpApi: NextDnsLinkIpApi
        get() = initialized { nextDnsLinkIpApiInternal }

    val nextDnsConnectionApi: NextDnsConnectionApi
        get() = initialized { nextDnsConnectionApiInternal }

    /**
     * A NextDNS API whose calls always use [account]'s key, whichever account is active. Used where the account is
     * not the active one, e.g. creating a profile while adding an account. The object for the last account asked
     * for is kept ([SingleSlotCache]), so asking again costs nothing; its client shares the main connection pool.
     */
    fun nextDnsApiFor(account: AccountId): NextDnsApi = initialized { nextDnsAccountApis.get(account) }

    /**
     * The AdGuard API of one account: every call carries [account]'s credential and refreshes its token when
     * AdGuard answers 401 (plan §3.3). The object for the last account asked for is kept ([SingleSlotCache]):
     * screens of the account in use share one object, and asking for another account replaces it. It holds no secret
     * (credentials are read from the encrypted store per request), and its client shares the main connection pool.
     */
    fun adGuardApiFor(account: AccountId): AdGuardApi = initialized { adGuardApis.get(account).official }

    /**
     * The calls AdGuard's own website makes, for the same account and through the same client as [adGuardApiFor]
     * (D16, D23). Only useful when `Account.hasAdGuardWebApi`: an API key is never sent to them.
     */
    fun adGuardWebApiFor(account: AccountId): AdGuardWebApi = initialized { adGuardApis.get(account).web }

    /**
     * An AdGuard API for a credential that is **not stored yet** (the sign-in checks a key, reads the e-mail and
     * the servers before saving anything). Built by the same factory as [adGuardApiFor], so the same host allow-list
     * and headers apply; the credential comes from [source], which also receives a refreshed token. Build one per
     * sign-in and drop it afterwards.
     */
    fun adGuardProbeApi(source: FixedAdGuardCredentialSource): AdGuardApi = initialized { adGuardProbeApis(source) }

    /** AdGuard's host for linking an IP address; its client carries no account credential. */
    val adGuardLinkIpApi: AdGuardLinkIpApi
        get() = initialized { adGuardLinkIpApiInternal }

    /** Sign-in, refresh and sign-out against AdGuard; its client carries no account credential. */
    val adGuardAuthRepository: AdGuardAuthRepository
        get() = initialized { adGuardAuthRepositoryInternal }

    /**
     * The one set of AdGuard settings-write locks for the whole app: every screen that writes a server's settings
     * takes its (account, server) lock from here, so two screens never write the same server at once.
     */
    val adGuardServerWrites: AdGuardServerWrites = AdGuardServerWrites()

    /** One account's two AdGuard interfaces, kept together so asking for both builds one client. */
    private class AdGuardApis(val official: AdGuardApi, val web: AdGuardWebApi)

    private fun <T> initialized(api: () -> T): T {
        if (!built) prepare()
        return api()
    }
}
