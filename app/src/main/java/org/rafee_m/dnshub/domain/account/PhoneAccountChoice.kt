package org.rafee_m.dnshub.domain.account

/**
 * What the user did on the accounts page when Change Provider had led there, to put an account on this phone. Choosing an account only
 * makes it the one the app shows; the page with "Use on this phone" is opened next, as soon as [isMade] says so. That can take a while:
 * a signed-out account opens its sign-in first.
 */
sealed interface PhoneAccountChoice {

    /** An account of the list. */
    data class Chosen(val id: AccountId) : PhoneAccountChoice

    /** "Add account"; [known] are the accounts that were there before. */
    data class Adding(val known: Set<AccountId>) : PhoneAccountChoice
}

/** Whether [active], the account the app shows now, is the one the user meant, and can be used. */
fun PhoneAccountChoice.isMade(active: Account?): Boolean = active != null && active.signedIn && when (this) {
    is PhoneAccountChoice.Chosen -> active.id == id
    is PhoneAccountChoice.Adding -> active.id !in known
}
