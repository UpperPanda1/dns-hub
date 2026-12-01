package org.rafee_m.dnshub.data.network

/**
 * Keeps the object made for the **most recently asked** key, and only that one (a cache with one slot).
 *
 * Used for the per-account API objects (`ApiClient.adGuardApiFor`, `ApiClient.nextDnsApiFor`): asking again for the
 * same account returns the same object, so Retrofit's per-object method cache is reused; asking for another account
 * builds a new object and drops the old one. One slot because the app works with one account at a time (the active
 * one, or the account being added during sign-in), so memory stays at one object whatever the number of accounts,
 * and an object for a removed account lives at most until the next account is asked for.
 *
 * Nothing secret is cached: the API objects read their account's credential from the encrypted store on every
 * request, so a refreshed token or a new sign-in is used at once.
 *
 * Thread-safe: [get] is `@Synchronized` (one JVM monitor), so two threads asking for the same key at once get one
 * object. [create] runs inside the lock: it must be quick and must not block (building a Retrofit object is).
 */
internal class SingleSlotCache<K : Any, V : Any>(private val create: (K) -> V) {
    private var slot: Pair<K, V>? = null

    @Synchronized
    fun get(key: K): V {
        slot?.let { (cachedKey, cached) -> if (cachedKey == key) return cached }
        return create(key).also { slot = key to it }
    }
}
