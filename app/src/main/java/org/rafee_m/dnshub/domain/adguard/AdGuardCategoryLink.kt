package org.rafee_m.dnshub.domain.adguard

/** Where the category can be changed that blocked a request in the log. */
sealed interface AdGuardCategoryLink {
    val category: String

    /** On the Categories page: the request was on the server being configured. */
    data class InApp(override val category: String) : AdGuardCategoryLink

    /** On AdGuard's website: another server's request, whose page the app doesn't have open, or an API key, which sees no categories. */
    data class Website(val serverId: String, override val category: String) : AdGuardCategoryLink
}

/**
 * The website's link "Do not block this category" for [entry]; `null` when no category blocked it.
 *
 * @param website whether the account is signed in with e-mail and password.
 */
fun adGuardCategoryLink(entry: AdGuardLogEntry, configuredServer: String?, website: Boolean): AdGuardCategoryLink? {
    val category = entry.categoryId?.takeIf { entry.source == AdGuardLogSource.Category } ?: return null
    val server = entry.serverId ?: configuredServer ?: return null
    return if (website && server == configuredServer) AdGuardCategoryLink.InApp(category) else AdGuardCategoryLink.Website(server, category)
}
