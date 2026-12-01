package org.rafee_m.dnshub.data.activation

data class ActivationMigrationResult(
    val state: ActivationState,
    val stored: StoredActivationSnapshot,
)

/**
 * Turns the stored snapshot into the activation state. A snapshot without a version is a **fresh install** and gets
 * the defaults (onboarding not done, no mode). ADNS's inference of an old install's state from the permission and its
 * NextDNS sign-in was removed on 2026-12-01: DNS Hub is installed fresh, never over ADNS. The stored version stays, so
 * a future format change of ours can migrate from it.
 */
class ActivationMigration {
    fun migrate(
        snapshot: StoredActivationSnapshot,
        permission: PermissionState,
    ): ActivationMigrationResult {
        val stored = if (snapshot.migrationVersion >= CURRENT_VERSION) {
            snapshot.copy(migrationVersion = CURRENT_VERSION)
        } else {
            StoredActivationSnapshot(migrationVersion = CURRENT_VERSION)
        }
        val state = ActivationState(
            onboardingComplete = stored.onboardingComplete,
            mode = stored.mode.toActivationMode(),
            permission = permission,
            needsModeChoice = stored.needsModeChoice,
        )
        return ActivationMigrationResult(state, stored)
    }

    companion object {
        const val CURRENT_VERSION = 1
    }
}

private fun String?.toActivationMode(): ActivationMode? =
    ActivationMode.entries.firstOrNull { it.storageValue == this }
