package org.rafee_m.dnshub.viewmodel.adguard

import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEdit
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.domain.adguard.KEEP_ADGUARD_OPEN
import org.rafee_m.dnshub.domain.adguard.activeForm
import org.rafee_m.dnshub.domain.adguard.addUserRule
import org.rafee_m.dnshub.domain.adguard.keepsOpen
import org.rafee_m.dnshub.domain.adguard.setUserRuleOn

/**
 * Puts [KEEP_ADGUARD_OPEN] among the user rules, then runs [then]; when that didn't work (the rule limit is reached, no connection) [otherwise],
 * and the page says why. In that order and never both at once: a list switched on although its exception failed is the very thing the user
 * said no to (plan 2026-12-27-adguard-custom-blocklists, Task 2).
 */
internal fun AdGuardServerSettingsPage<*>.keepAdGuardOpen(apiHost: String, then: () -> Unit, otherwise: () -> Unit) {
    val started = editList(
        AdGuardSettingRegistry.userRules,
        edit = { rules ->
            val asleep = rules.firstOrNull { activeForm(it) == KEEP_ADGUARD_OPEN }
            when {
                // Added elsewhere meanwhile, or a wider one: nothing to write.
                keepsOpen(rulesOn = true, rules, apiHost) -> rules
                // There, but switched off: adding it once more would be refused.
                asleep != null -> setUserRuleOn(asleep, on = true)(rules)
                else -> addUserRule(KEEP_ADGUARD_OPEN)(rules)
            }
        },
        explain = { error, before, after -> if (error == AdGuardSettingWriteError.LimitReached) userRulesLimitError(before, after) else error },
        onDone = { done -> if (done.applied || done.outcome is AdGuardListEdit.Unchanged) then() else otherwise() },
    )
    if (!started) otherwise()
}
