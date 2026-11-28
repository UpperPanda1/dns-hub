package org.rafee_m.dnshub.data.adguard.api

/** Reads `src/test/resources/adguard/<path>` (scrubbed real answers, see the README there). */
internal fun adGuardFixture(path: String): String =
    checkNotNull(object {}.javaClass.getResource("/adguard/$path")) {
        "Missing AdGuard fixture: $path"
    }.readText()
