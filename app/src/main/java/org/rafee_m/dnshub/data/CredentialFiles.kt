package org.rafee_m.dnshub.data

import org.rafee_m.dnshub.data.account.AccountRepository

/**
 * Every SharedPreferences file that holds secrets or the key that decrypts them. `BackupRulesContractTest` checks that
 * each one is excluded from cloud backup and device-to-device transfer (`res/xml/data_extraction_rules.xml`,
 * `res/xml/backup_rules.xml`): restored on another phone they would be unreadable, because the Android Keystore key
 * that wraps Tink's keyset never leaves the original device.
 */
internal object CredentialFiles {
    /** Where Tink keeps its keyset, itself encrypted by the Android Keystore key (`KeystoreAead`). */
    const val TINK_KEYSET_FILE = "tink_prefs_internal"

    val ALL: List<String> = listOf(
        TINK_KEYSET_FILE,
        AccountRepository.ACCOUNTS_FILE,
    )
}
