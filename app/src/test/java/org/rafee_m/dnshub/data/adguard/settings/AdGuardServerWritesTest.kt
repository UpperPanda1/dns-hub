package org.rafee_m.dnshub.data.adguard.settings

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.rafee_m.dnshub.domain.account.AccountId

/**
 * One AdGuard settings write at a time per (account, server), across screens (CLAUDE.md §9 "AdGuard code"; plan
 * 2026-12-17 Task 1). A write and its re-read run together under the lock, so another screen's write to the same
 * server can't land between them and be shown as this one's result.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardServerWritesTest {

    private val alice = AccountId("alice")
    private val bob = AccountId("bob")

    @Test
    fun `two writes to the same server never overlap`() = runTest {
        val writes = AdGuardServerWrites()
        val firstMayEnd = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()

        launch {
            writes.run(alice, "s1") {
                events += "first start"
                firstMayEnd.await()
                events += "first end"
            }
        }
        launch { writes.run(alice, "s1") { events += "second start" } }
        runCurrent()

        assertEquals(listOf("first start"), events)
        firstMayEnd.complete(Unit)
        runCurrent()
        assertEquals(listOf("first start", "first end", "second start"), events)
    }

    @Test
    fun `another server or another account doesn't wait`() = runTest {
        val writes = AdGuardServerWrites()
        val held = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()

        launch { writes.run(alice, "s1") { held.await() } }
        launch { writes.run(alice, "s2") { events += "alice s2" } }
        launch { writes.run(bob, "s1") { events += "bob s1" } }
        runCurrent()

        assertEquals(listOf("alice s2", "bob s1"), events)
        held.complete(Unit)
    }

    @Test
    fun `the lock is free again after a write that failed`() = runTest {
        val writes = AdGuardServerWrites()

        runCatching { writes.run(alice, "s1") { error("write failed") } }

        assertEquals("next", writes.run(alice, "s1") { "next" })
    }
}
