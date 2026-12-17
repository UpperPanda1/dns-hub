package org.rafee_m.dnshub.data.adguard.settings

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.rafee_m.dnshub.domain.account.AccountId

/**
 * One AdGuard settings write at a time per (account, server), across every screen (CLAUDE.md §9 "AdGuard code").
 * A caller runs its write **and** the re-read that decides what is shown inside [run], so another screen's write to
 * the same server can't land between them and be shown as this one's result.
 *
 * A coroutine [Mutex] (it suspends instead of blocking a thread), one per key, kept in a map like
 * `AdGuardRefreshLocks`. Created once in `ApiClient` and shared; it holds nothing but the keys. Not reentrant: a
 * block must not call [run] for the same key again.
 */
class AdGuardServerWrites {

    private data class Key(val account: AccountId, val serverId: String)

    private val locks = ConcurrentHashMap<Key, Mutex>()

    suspend fun <T> run(account: AccountId, serverId: String, block: suspend () -> T): T =
        locks.computeIfAbsent(Key(account, serverId)) { Mutex() }.withLock { block() }
}
