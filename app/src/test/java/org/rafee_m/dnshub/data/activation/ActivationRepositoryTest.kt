package org.rafee_m.dnshub.data.activation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivationRepositoryTest {
    @Test
    fun `a fresh install starts onboarding even when the permission is already granted`() {
        // ADNS treated a granted permission on first start as an old install and skipped onboarding. DNS Hub is
        // installed fresh, so the user always goes through onboarding (which then finds the permission granted).
        val store = FakeActivationStore()

        val repository = ActivationRepository(
            store = store,
            permissionObserver = FakePermissionObserver(granted = true),
        )

        assertFalse(repository.state.value.onboardingComplete)
        assertEquals(null, repository.state.value.mode)
        assertFalse(repository.state.value.needsModeChoice)
        assertEquals(ActivationMigration.CURRENT_VERSION, store.snapshot.migrationVersion)
    }

    @Test
    fun `permission refresh never rewrites selected mode`() {
        val permission = FakePermissionObserver(granted = false)
        val repository = ActivationRepository(
            store = FakeActivationStore(
                StoredActivationSnapshot(
                    migrationVersion = ActivationMigration.CURRENT_VERSION,
                    onboardingComplete = true,
                    mode = ActivationMode.PrivilegedDnsControl.storageValue,
                )
            ),
            permissionObserver = permission,
        )

        permission.granted = true
        repository.refreshPermission()
        permission.granted = false
        repository.refreshPermission()

        assertEquals(ActivationMode.PrivilegedDnsControl, repository.state.value.mode)
        assertEquals(PermissionState.Missing, repository.state.value.permission)
        assertTrue(repository.state.value.needsReactivation)
    }

    @Test
    fun `completing onboarding persists deliberate control-only mode`() {
        val store = FakeActivationStore()
        val repository = ActivationRepository(
            store = store,
            permissionObserver = FakePermissionObserver(granted = false),
        )

        repository.completeOnboarding(ActivationMode.NextDnsControlOnly)

        assertTrue(repository.state.value.onboardingComplete)
        assertEquals(ActivationMode.NextDnsControlOnly, repository.state.value.mode)
        assertFalse(repository.state.value.needsModeChoice)
        assertEquals(
            ActivationMode.NextDnsControlOnly.storageValue,
            store.snapshot.mode,
        )
    }

    private class FakePermissionObserver(var granted: Boolean) : PermissionObserver {
        override fun current(): PermissionState =
            if (granted) PermissionState.Granted else PermissionState.Missing
    }

    private class FakeActivationStore(
        initial: StoredActivationSnapshot = StoredActivationSnapshot(),
    ) : ActivationStore {
        var snapshot = initial

        override fun read(): StoredActivationSnapshot = snapshot

        override fun write(value: StoredActivationSnapshot) {
            snapshot = value
        }
    }
}
