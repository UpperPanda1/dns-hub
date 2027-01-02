package org.rafee_m.dnshub.ui.screens.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.rafee_m.dnshub.R

/** What the letters in a request's details mean (plan 2027-01-02-adguard-last-gaps, W9). */
class AdGuardRecordTypeTest {

    @Test
    fun `the common types are explained, a rare one is only named`() {
        assertEquals(R.string.adguard_record_a, recordTypeMeaning("A"))
        assertEquals(R.string.adguard_record_aaaa, recordTypeMeaning("aaaa"))
        // Two names for one kind of record.
        assertEquals(recordTypeMeaning("HTTPS"), recordTypeMeaning("SVCB"))
        assertNull(recordTypeMeaning("LOC"))
        assertNull(recordTypeMeaning(""))
    }
}
