package org.rafee_m.dnshub.data.account

import java.security.GeneralSecurityException
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountStore
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsManagementSession
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/** How saving a finished sign-in ended. */
sealed interface SaveSignInResult {
    /**
     * @param replaced the credential this account had until now, or `null` (a new or a signed-out account). An AdGuard
     *   token pair in it still works at AdGuard and must be ended by the caller; its `toString()` hides the secret.
     */
    data class Saved(val id: AccountId, val replaced: AccountCredential? = null) : SaveSignInResult

    /** 20 accounts exist and this sign-in matches none of them. */
    data object LimitReached : SaveSignInResult

    /** Encryption or the disk write failed; nothing was changed. */
    data object StorageFailed : SaveSignInResult
}

/**
 * The list of accounts and which one is active: the single place that knows every account's secret
 * (design "Storage", PROJECT.md §5.3).
 *
 * **On disk** (one SharedPreferences file, [ACCOUNTS_FILE]): `order` = the account ids in list order, `active` = the
 * active id, and one `entry.<id>` per account holding Base64(AEAD(JSON)) with the id as associated data
 * ([SecretCipher]). Ids are random UUIDs, so nothing personal is in plain text. Each change is written in one atomic
 * commit, so a killed process leaves either the old or the new state, never half of each.
 *
 * **In memory** the decrypted accounts are kept in [snapshot]. Reads ([credential], [activeId]) are cheap and
 * non-blocking, which matters because OkHttp interceptors call them on network threads for every request. Changes
 * take [lock] (a plain JVM monitor: only one change at a time, so two sign-ins can't overwrite each other) and are
 * published through [StateFlow]s that the UI and the HTTP layer observe.
 *
 * Why one repository for the whole app (an exception to CLAUDE.md §8's "no new singleton that holds account
 * data"): that rule exists so per-account data isn't kept as "the" current value in a singleton. This class is the
 * registry the rule leads to: everything in it is keyed by [AccountId], and two instances would disagree about the
 * list.
 *
 * Suspend functions are main-safe: encryption (Keystore) and the disk write run on [ioDispatcher].
 * The `…Blocking` functions are for OkHttp threads, which may block.
 */
class AccountRepository internal constructor(
    private val storage: KeyValueStorage,
    private val cipher: SecretCipher,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AdGuardAccountStore {
    private data class Snapshot(val accounts: List<StoredAccount>, val activeId: AccountId?) {
        fun find(id: AccountId): StoredAccount? = accounts.firstOrNull { it.id == id }
        fun active(): StoredAccount? = activeId?.let(::find)
        fun replace(account: StoredAccount): Snapshot =
            copy(accounts = accounts.map { if (it.id == account.id) account else it })
    }

    private val lock = Any()

    @Volatile
    private var snapshot = Snapshot(emptyList(), null)

    /**
     * Ids whose entry exists but couldn't be read when the app started. The Android Keystore can fail for a moment (a
     * busy secure chip), and such an entry is fine a little later. Until it reads, the account isn't listed and doesn't
     * count, but every write keeps its id in `order`; without that, the first change made meanwhile would lose it for
     * good. A sign-in tries these entries again first ([recoverUnreadable]). An entry that never reads again stays on
     * disk, encrypted and unseen. Changed only with [lock] held.
     */
    @Volatile
    private var unreadable: Set<AccountId> = emptySet()

    private val _accounts = MutableStateFlow<List<Account>>(emptyList())

    /** Every account in list order, without secrets. */
    val accounts: StateFlow<List<Account>> = _accounts.asStateFlow()

    private val _active = MutableStateFlow<Account?>(null)

    /** The account whose data the screens show; `null` when there is none. */
    val active: StateFlow<Account?> = _active.asStateFlow()

    private val _nextDnsSession = MutableStateFlow<NextDnsManagementSession>(NextDnsManagementSession.SignedOut)

    /**
     * The active account seen as a NextDNS session: `Active` with a key, `Expired` when NextDNS refused its key,
     * `SignedOut` when there is no active NextDNS account. Updated in the same step as [active].
     */
    val nextDnsSession: StateFlow<NextDnsManagementSession> = _nextDnsSession.asStateFlow()

    init {
        // Runs where the repository is first created (app start). The decryption is small: at most 20 entries.
        val ids = storedOrder()
        val readable = ids.mapNotNull(::readEntry)
        val readableIds = readable.map(StoredAccount::id).toSet()
        unreadable = ids.filter { it !in readableIds && storage.read(entryKey(it)) != null }.toSet()
        snapshot = Snapshot(readable, storedActiveAmong(readable))
        publish(snapshot)
    }

    fun activeId(): AccountId? = snapshot.activeId

    override fun account(id: AccountId): Account? = snapshot.find(id)?.toAccount()

    fun credential(id: AccountId): AccountCredential? = snapshot.find(id)?.credential

    /** The `X-Account-Id` for an AdGuard account reached through another login; `null` otherwise. */
    fun adGuardAccountId(id: AccountId): Long? = snapshot.find(id)?.adGuardAccountId

    /** The NextDNS API key of [id], or `null` if it has none (or isn't a NextDNS account). */
    fun nextDnsKey(id: AccountId): String? = (credential(id) as? AccountCredential.NextDnsApiKey)?.key

    /**
     * Where a sign-in would go, asked **before** the network: a 21st password sign-in would otherwise create an API
     * key on the user's NextDNS account only to be refused here ([admitSignIn]).
     */
    override fun admission(
        service: DnsService,
        email: String?,
        credential: AccountCredential?,
        target: AccountId?,
    ): AccountAdmission = admitSignIn(snapshot.accounts, service, email, credential, target)

    /**
     * Stores a finished sign-in: into the matching account if there is one ([admitSignIn]), else as a new one.
     * The remembered profile of a matched account is kept. The account becomes active if [activate] is true or if
     * no account is active yet.
     */
    override suspend fun saveSignIn(
        service: DnsService,
        email: String?,
        credential: AccountCredential,
        activate: Boolean,
        target: AccountId?,
    ): SaveSignInResult = withContext(ioDispatcher) {
        synchronized(lock) {
            // An empty list after a failed start makes the user sign in again: match against the accounts that are
            // really there, or the same login would be stored twice, and come back after signing out of it.
            recoverUnreadable()
            val current = snapshot
            val cleanEmail = email?.trim()?.takeIf(String::isNotEmpty)
            val account = when (val admission = admitSignIn(current.accounts, service, cleanEmail, credential, target)) {
                AccountAdmission.LimitReached -> return@withContext SaveSignInResult.LimitReached
                AccountAdmission.New -> StoredAccount(
                    id = AccountId(newId()),
                    service = service,
                    email = cleanEmail,
                    profileId = null,
                    profileName = null,
                    adGuardAccountId = null,
                    credential = credential,
                )

                is AccountAdmission.Existing -> current.accounts.first { it.id == admission.id }.let { existing ->
                    existing.copy(email = cleanEmail ?: existing.email, credential = credential)
                }
            }
            val accounts = if (current.find(account.id) != null) {
                current.replace(account).accounts
            } else {
                current.accounts + account
            }
            val next = Snapshot(
                accounts = accounts,
                activeId = if (activate || current.activeId == null) account.id else current.activeId,
            )
            if (commit(next, changed = listOf(account))) {
                SaveSignInResult.Saved(account.id, replaced = current.find(account.id)?.credential)
            } else {
                SaveSignInResult.StorageFailed
            }
        }
    }

    /** Makes [id] the active account. Never touches Private DNS (owner decision A3). False if [id] is unknown. */
    suspend fun activate(id: AccountId): Boolean = withContext(ioDispatcher) {
        synchronized(lock) {
            val current = snapshot
            when {
                current.find(id) == null -> false
                current.activeId == id -> true
                else -> commit(current.copy(activeId = id))
            }
        }
    }

    /**
     * Puts the accounts into the order of [ids]. The list on screen can be older than this one: an account it didn't have is kept, at the
     * bottom, and one that is gone stays gone. False if it couldn't be written; then everything is as before.
     */
    suspend fun reorder(ids: List<AccountId>): Boolean = withContext(ioDispatcher) {
        synchronized(lock) {
            val current = snapshot
            val chosen = ids.distinct().mapNotNull(current::find)
            commit(current.copy(accounts = chosen + (current.accounts - chosen.toSet())))
        }
    }

    /** Remembers which profile [id] manages (and its name, for the account list). */
    override suspend fun setProfile(id: AccountId, profileId: String?, profileName: String?) {
        withContext(ioDispatcher) {
            synchronized(lock) {
                val account = snapshot.find(id) ?: return@synchronized
                val updated = account.copy(profileId = profileId, profileName = profileName)
                if (updated != account) commit(snapshot.replace(updated), changed = listOf(updated))
            }
        }
    }

    /**
     * [setProfile], but only while the account's profile is still the expected one. For an answer that took a while (a list of servers):
     * what the user chose meanwhile must win over what the answer says about the old choice. Returns false if nothing was changed.
     */
    suspend fun replaceProfile(
        id: AccountId,
        expectedId: String?,
        expectedName: String?,
        profileId: String,
        profileName: String,
    ): Boolean = withContext(ioDispatcher) {
        synchronized(lock) {
            val account = snapshot.find(id)
            if (account == null || account.profileId != expectedId || account.profileName != expectedName) return@synchronized false
            val updated = account.copy(profileId = profileId, profileName = profileName)
            commit(snapshot.replace(updated), changed = listOf(updated))
            true
        }
    }

    /**
     * Removes [id] and its secret from the phone (ADNS's sign-out: nothing is revoked at the service). If it was
     * active, the first remaining account becomes active.
     */
    suspend fun signOut(id: AccountId) {
        withContext(ioDispatcher) {
            synchronized(lock) {
                val current = snapshot
                if (current.find(id) == null) return@synchronized
                val remaining = current.accounts.filterNot { it.id == id }
                val activeId = if (current.activeId == id) remaining.firstOrNull()?.id else current.activeId
                commit(Snapshot(remaining, activeId), removed = listOf(id))
            }
        }
    }

    /**
     * The service refused [sent] for [id]: drop that credential, but only if it is **still** the account's current
     * one. A late 401 for a key that was already replaced (the user signed in again meanwhile) must not delete the
     * new key (CLAUDE.md §11 "Expiry"). The account stays in the list, signed out. Returns true if it expired.
     */
    fun expireBlocking(id: AccountId, sent: AccountCredential): Boolean = synchronized(lock) {
        val account = snapshot.find(id)
        if (account?.credential == null || account.credential != sent) return false
        val expired = account.copy(credential = null)
        commit(snapshot.replace(expired), changed = listOf(expired))
    }

    /**
     * Replaces the credential of [id] (an AdGuard token refresh; called on an OkHttp thread). False if the account is
     * gone or the write failed.
     */
    fun replaceCredentialBlocking(id: AccountId, new: AccountCredential): Boolean = synchronized(lock) {
        val account = snapshot.find(id) ?: return false
        val updated = account.copy(credential = new)
        commit(snapshot.replace(updated), changed = listOf(updated))
    }

    /** Reads the [unreadable] entries once more and lists the ones that work now. Call with [lock] held. */
    private fun recoverUnreadable() {
        val recovered = unreadable.mapNotNull(::readEntry)
        if (recovered.isEmpty()) return
        unreadable = unreadable - recovered.map(StoredAccount::id).toSet()
        val byId = (snapshot.accounts + recovered).associateBy(StoredAccount::id)
        val accounts = storedOrder().mapNotNull(byId::get)
        snapshot = Snapshot(accounts, snapshot.activeId ?: storedActiveAmong(accounts))
        publish(snapshot)
    }

    /** The account stored as active if it is among [accounts], else the first one. */
    private fun storedActiveAmong(accounts: List<StoredAccount>): AccountId? {
        val stored = storage.read(KEY_ACTIVE)?.let(::AccountId)
        return stored?.takeIf { id -> accounts.any { it.id == id } } ?: accounts.firstOrNull()?.id
    }

    private fun storedOrder(): List<AccountId> =
        storage.read(KEY_ORDER).orEmpty().split(',').filter(String::isNotBlank).distinct().map(::AccountId)

    /** One entry, or `null` if it is missing, not Base64, fails to decrypt (wrong id, Keystore lost) or to parse. */
    private fun readEntry(id: AccountId): StoredAccount? {
        val encoded = storage.read(entryKey(id)) ?: return null
        return try {
            val plain = cipher.decrypt(Base64.getDecoder().decode(encoded), id.associatedData())
            AccountEntryCodec.decode(id, plain.toString(Charsets.UTF_8))
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** Writes [next] and, only if that worked, makes it the current state. Call with [lock] held. */
    private fun commit(
        next: Snapshot,
        changed: List<StoredAccount> = emptyList(),
        removed: List<AccountId> = emptyList(),
    ): Boolean {
        if (!write(next, changed, removed)) return false
        snapshot = next
        publish(next)
        return true
    }

    private fun write(
        next: Snapshot,
        changed: List<StoredAccount> = emptyList(),
        removed: List<AccountId> = emptyList(),
    ): Boolean {
        val changes = mutableMapOf<String, String?>()
        try {
            changed.forEach { account -> changes[entryKey(account.id)] = encrypt(account) }
        } catch (_: GeneralSecurityException) {
            return false
        }
        removed.forEach { id -> changes[entryKey(id)] = null }
        val accountIds = next.accounts.map(StoredAccount::id)
        // The accounts in their order, put into the places of the stored list: unreadable accounts keep theirs, and what was removed
        // leaves none. New accounts come after the last place.
        val listed = accountIds.iterator()
        val places = storedOrder().filter { it in accountIds || it in unreadable }
            .map { if (it in unreadable) it else listed.next() }
        changes[KEY_ORDER] = (places + listed.asSequence()).joinToString(",") { it.value }.ifEmpty { null }
        changes[KEY_ACTIVE] = next.activeId?.value
        return storage.write(changes)
    }

    private fun encrypt(account: StoredAccount): String {
        val plain = AccountEntryCodec.encode(account).toByteArray(Charsets.UTF_8)
        return Base64.getEncoder().encodeToString(cipher.encrypt(plain, account.id.associatedData()))
    }

    private fun publish(state: Snapshot) {
        val active = state.active()
        _accounts.value = state.accounts.map(StoredAccount::toAccount)
        _active.value = active?.toAccount()
        _nextDnsSession.value = nextDnsSessionOf(active)
    }

    companion object {
        /** SharedPreferences file name; listed in `CredentialFiles.ALL` (never backed up or transferred). */
        internal const val ACCOUNTS_FILE = "accounts"
        private const val KEY_ORDER = "order"
        private const val KEY_ACTIVE = "active"

        private fun entryKey(id: AccountId) = "entry.${id.value}"
        private fun AccountId.associatedData(): ByteArray = value.toByteArray(Charsets.UTF_8)
    }
}

/** How the active account looks to the NextDNS screens (see [AccountRepository.nextDnsSession]). */
internal fun nextDnsSessionOf(active: StoredAccount?): NextDnsManagementSession = when {
    active == null || active.service != DnsService.NEXTDNS -> NextDnsManagementSession.SignedOut
    active.credential is AccountCredential.NextDnsApiKey -> NextDnsManagementSession.Active
    else -> NextDnsManagementSession.Expired
}
