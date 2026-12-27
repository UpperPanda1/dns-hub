package org.rafee_m.dnshub.viewmodel

/**
 * Remembers that a page sent the user to another one, so that Back leads back to it.
 *
 * The settings pages have fixed parents: Back from Blocklists always opens the main list. That is right for somebody who came from there. But
 * *Check a domain* leads to the page that holds what it found, and whoever looked there wants to go on checking, not to look for the way.
 *
 * A plain class of its own because `SettingsViewModel` needs an `Application` and can't be built in a unit test.
 *
 * @param home the page where every way starts; whoever is there again is on no detour any more.
 */
class SettingsDetour<P>(private val home: P) {

    private var from: P? = null
    private var to: P? = null

    /** [from] leads to [to]. Call it after [to] was opened, for [arrived] and [clear] end what came before. */
    fun start(from: P, to: P) {
        this.from = from
        this.to = to
    }

    /** Where Back leads from [page]; [usual] unless a detour ends there. */
    fun backFrom(page: P, usual: P): P = from?.takeIf { page == to } ?: usual

    /** The user is on [page] now, whichever way they came. */
    fun arrived(page: P) {
        if (page == from || page == home) clear()
    }

    /** [page] was opened anew from somewhere else, for instance another tab: Back from it has nothing to do with the detour any more. */
    fun opened(page: P) {
        if (page == to) clear()
    }

    fun clear() {
        from = null
        to = null
    }
}
