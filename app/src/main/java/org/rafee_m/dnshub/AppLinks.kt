package org.rafee_m.dnshub

/**
 * Every web address that names this app's own project, in one place, so a move or rename is a one-line change.
 * (The service hosts — NextDNS, AdGuard — live with their API code, see docs/API.md §1.)
 */
internal object AppLinks {
    /** The source repository: shown in Settings and as the "download" link in the setup guides. */
    const val REPOSITORY = "https://github.com/UpperPanda1/dns-hub"

    /**
     * Where people help translate the app, or `null` while DNS Hub has no translation project. While it's `null`,
     * the Language screen shows no "Help translate" card (ADNS's Weblate project is ADNS's, not ours).
     */
    val TRANSLATIONS: String? = null
}
