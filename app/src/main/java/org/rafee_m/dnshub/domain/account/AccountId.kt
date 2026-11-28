package org.rafee_m.dnshub.domain.account

/**
 * Identifies one account the user added to DNS Hub (a NextDNS login, or one AdGuard account reachable through a
 * login). Every account-specific request and stored secret is keyed by it, so several accounts never mix
 * (PROJECT.md §5.3, plan §3.2).
 *
 * A `value class` is a type-safe wrapper with no runtime cost in most places: the compiler refuses a plain
 * `String` where an `AccountId` is expected, but it is stored as the string itself.
 * https://kotlinlang.org/docs/inline-classes.html
 */
@JvmInline
value class AccountId(val value: String)
