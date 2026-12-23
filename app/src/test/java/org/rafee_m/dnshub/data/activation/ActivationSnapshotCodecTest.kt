package org.rafee_m.dnshub.data.activation

import org.junit.Assert.assertEquals
import org.junit.Test

class ActivationSnapshotCodecTest {
    @Test
    fun `activation codec round trips persisted intent independently of permission`() {
        val snapshot = StoredActivationSnapshot(
            migrationVersion = 1,
            onboardingComplete = true,
            mode = ActivationMode.DashboardOnly.storageValue,
            needsModeChoice = false,
        )

        assertEquals(
            snapshot,
            ActivationSnapshotCodec.decode(ActivationSnapshotCodec.encode(snapshot)),
        )
    }

    @Test
    fun `the stored names of the modes never change`() {
        assertEquals(
            listOf("privileged_dns_control", "nextdns_control_only"),
            ActivationMode.entries.map(ActivationMode::storageValue),
        )
    }
}
