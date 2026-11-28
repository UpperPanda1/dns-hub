package org.rafee_m.dnshub.domain.account

/**
 * Identifies one account the user added to DNS Hub (a NextDNS login, or one AdGuard account reachable through a
 * login). Every account-specific request and stored secret is keyed by it, so several accounts never mix
 * (PROJECT.md §5.3, plan §3.2).
 *
 * A wrapper type, so the compiler refuses a plain `String` where an account is meant. Deliberately **not** a
 * `value class`: OkHttp request tags and Retrofit `@Tag` are looked up by Java class, and a value class is erased
 * to `String` in many JVM signatures, so `request.tag(AccountId::class.java)` could silently find nothing (review
 * finding #1, 2026-11-28).
 */
data class AccountId(val value: String)
