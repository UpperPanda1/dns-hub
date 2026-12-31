package org.rafee_m.dnshub.domain.account

import java.util.Locale

/** In which order the accounts are listed (owner, 2026-12-31). The names are what is stored: never rename them. */
enum class AccountOrder {
    NameAscending,
    NameDescending,

    /** As the user dragged them; until then as they were added. New accounts come last. */
    Custom,
    ;

    companion object {
        fun fromStored(value: String?): AccountOrder = entries.firstOrNull { it.name == value } ?: Custom
    }
}

/**
 * The accounts as the user wants to see them; `this` is the stored, custom order. Sorted by e-mail, which is what the list shows as an
 * account's name. An account added with an API key has none and comes after the others, upwards and downwards: there is nothing to sort
 * it by.
 */
fun List<Account>.inOrder(order: AccountOrder): List<Account> {
    if (order == AccountOrder.Custom) return this
    val (named, unnamed) = partition { it.email != null }
    // `ROOT`: the same order in every language, and no surprise with the Turkish "i".
    val name = { account: Account -> account.email.orEmpty().lowercase(Locale.ROOT) }
    return (if (order == AccountOrder.NameAscending) named.sortedBy(name) else named.sortedByDescending(name)) + unnamed
}

/** The list with one entry taken out at [from] and put in at [to]; unchanged when one of them isn't a place in the list. */
fun <T> List<T>.moved(from: Int, to: Int): List<T> =
    if (from !in indices || to !in indices) this else toMutableList().apply { add(to, removeAt(from)) }
