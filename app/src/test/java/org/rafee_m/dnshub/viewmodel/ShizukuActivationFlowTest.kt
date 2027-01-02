package org.rafee_m.dnshub.viewmodel

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.data.activation.ShizukuGateway
import org.rafee_m.dnshub.viewmodel.PermissionAcquisitionState.Denied
import org.rafee_m.dnshub.viewmodel.PermissionAcquisitionState.Failed
import org.rafee_m.dnshub.viewmodel.PermissionAcquisitionState.Granted
import org.rafee_m.dnshub.viewmodel.PermissionAcquisitionState.Granting
import org.rafee_m.dnshub.viewmodel.PermissionAcquisitionState.RequestingShizuku
import org.rafee_m.dnshub.viewmodel.PermissionAcquisitionState.ShizukuUnavailable

/** Getting the permission through Shizuku, step by step (plan 2027-01-02-provider-row-and-activation, Task 1). */
@OptIn(ExperimentalCoroutinesApi::class)
class ShizukuActivationFlowTest {

    private var permission = false

    private suspend fun steps(gateway: FakeGateway) = shizukuActivation(gateway) { permission }.toList()

    @Test
    fun `it asks, grants and then reads the permission`() = runTest {
        val gateway = FakeGateway(grant = { permission = true })

        assertEquals(listOf(RequestingShizuku, Granting, Granted), steps(gateway))
    }

    @Test
    fun `without Shizuku running nothing is asked`() = runTest {
        val gateway = FakeGateway(running = false)

        assertEquals(listOf(RequestingShizuku, ShizukuUnavailable), steps(gateway))
        assertFalse(gateway.asked)
    }

    @Test
    fun `a refusal grants nothing`() = runTest {
        val gateway = FakeGateway(access = { false })

        assertEquals(listOf(RequestingShizuku, Denied), steps(gateway))
        assertFalse(gateway.granted)
    }

    @Test
    fun `Shizuku ending while it is asked counts as not running`() = runTest {
        assertEquals(
            listOf(RequestingShizuku, ShizukuUnavailable),
            steps(FakeGateway(access = { throw IllegalStateException("binder haven't been received") })),
        )
    }

    @Test
    fun `a helper that fails is a failure`() = runTest {
        assertEquals(
            listOf(RequestingShizuku, Granting, Failed),
            steps(FakeGateway(grant = { throw IOException("pm grant failed") })),
        )
    }

    @Test
    fun `a helper that reports success without the permission is a failure`() = runTest {
        assertEquals(listOf(RequestingShizuku, Granting, Failed), steps(FakeGateway(grant = {})))
    }

    @Test
    fun `the permission counts even when the helper ended with an error`() = runTest {
        val gateway = FakeGateway(grant = {
            permission = true
            throw IllegalStateException("the helper was ended by the attempt before")
        })

        assertEquals(listOf(RequestingShizuku, Granting, Granted), steps(gateway))
    }

    @Test
    fun `a helper that never answers ends in a failure`() = runTest {
        assertEquals(listOf(RequestingShizuku, Granting, Failed), steps(FakeGateway(grant = { awaitCancellation() })))
        assertEquals(SHIZUKU_GRANT_TIMEOUT_MILLIS, currentTime)
    }

    @Test
    fun `the user may take any time to answer, and leaving the page ends the question`() = runTest {
        val closed = CompletableDeferred<Unit>()
        val seen = mutableListOf<PermissionAcquisitionState>()
        val job = launch {
            shizukuActivation(
                FakeGateway(access = {
                    try {
                        awaitCancellation()
                    } finally {
                        closed.complete(Unit)
                    }
                }),
            ) { permission }.collect(seen::add)
        }
        testScheduler.advanceTimeBy(SHIZUKU_GRANT_TIMEOUT_MILLIS * 10)
        runCurrent()
        assertEquals(listOf<PermissionAcquisitionState>(RequestingShizuku), seen)

        job.cancel()
        runCurrent()

        assertTrue(closed.isCompleted)
        assertEquals("no failure is reported for a page that is gone", listOf<PermissionAcquisitionState>(RequestingShizuku), seen)
    }

    private class FakeGateway(
        private val running: Boolean = true,
        private val access: suspend () -> Boolean = { true },
        private val grant: suspend () -> Unit = {},
    ) : ShizukuGateway {
        var asked = false
        var granted = false

        override fun isRunning() = running

        override suspend fun requestAccess(): Boolean {
            asked = true
            return access()
        }

        override suspend fun grantSecureSettings() {
            granted = true
            grant()
        }
    }
}
