package org.rafee_m.dnshub.domain.adguard

/** AdGuard's groups of services (docs/adguard-dashboard-inventory.md §3.11). They only narrow a list; nothing is switched by group. */
enum class AdGuardServiceGroup(val apiValue: String) {
    Ai("ai"),
    Cdn("cdn"),
    Dating("dating"),
    Gambling("gambling"),
    Gaming("gaming"),
    Hosting("hosting"),
    Messenger("messenger"),
    Privacy("privacy"),
    Shopping("shopping"),
    Social("social_network"),
    Software("software"),
    Streaming("streaming"),
    ;

    companion object {
        /** `null` for a group AdGuard adds later. */
        fun fromApi(value: String): AdGuardServiceGroup? = entries.firstOrNull { it.apiValue == value }
    }
}
