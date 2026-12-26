package org.rafee_m.dnshub.viewmodel.adguard

import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceDetail

// DNS-over-HTTPS with a password on a device's page (plan 2026-12-26-adguard-device-extras, Task 4; measured live, docs/API.md §3.5
// "DNS-over-HTTPS with a password, measured").

/** What can be changed about a device's password for DNS-over-HTTPS. */
enum class AdGuardDohChange { PasswordOn, PasswordOff, NewPassword, DenyOthers, AllowOthers }

/** What is asked first, because a device can stay online without any filtering afterwards, and nobody gets an error. */
enum class AdGuardDohQuestion(val change: AdGuardDohChange) {
    NewPassword(AdGuardDohChange.NewPassword),
    DenyOthers(AdGuardDohChange.DenyOthers),
}

/** Whether the device read [after] this change shows it: AdGuard's 200 alone proves nothing. */
internal fun AdGuardDohChange.isShownBy(before: AdGuardDeviceDetail, after: AdGuardDeviceDetail): Boolean = when (this) {
    AdGuardDohChange.PasswordOn -> after.device.dohPassword == true
    AdGuardDohChange.PasswordOff -> after.device.dohPassword == false
    AdGuardDohChange.NewPassword -> after.dohWithPassword != null && after.dohWithPassword != before.dohWithPassword
    AdGuardDohChange.DenyOthers -> after.device.dohPasswordOnly == true
    AdGuardDohChange.AllowOthers -> after.device.dohPasswordOnly == false
}

/** The device when nobody knows whether a change was made: an address that may be the old one mustn't be shown as valid. */
internal fun AdGuardDeviceDetail.withDohUnknown() =
    copy(device = device.copy(dohPassword = null, dohPasswordOnly = null), dohWithPassword = null)
