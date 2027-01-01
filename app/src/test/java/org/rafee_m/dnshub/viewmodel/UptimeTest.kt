package org.rafee_m.dnshub.viewmodel

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UptimeTest {
    private val on = MutableStateFlow(false)
    private val seen = mutableListOf<String>()
    private var startReads = 0
    private var start = 0L

    private fun TestScope.watch() = uptime(on, startTime = { startReads++; start }, clock = { currentTime }).onEach { seen += it }.launchIn(backgroundScope)

    @Test
    fun `counts the seconds while Private DNS is on, and asks for the start only once`() = runTest {
        on.value = true
        watch()
        advanceTimeBy(3_001)
        assertEquals(listOf("00:00:00", "00:00:01", "00:00:02", "00:00:03"), seen)
        assertEquals("each read would go to Android's settings", 1, startReads)
    }

    @Test
    fun `nothing runs while Private DNS is off`() = runTest {
        watch()
        advanceTimeBy(10_000)
        assertEquals(listOf("00:00:00"), seen)
        assertEquals(0, startReads)
    }

    @Test
    fun `off and on again starts from the new time`() = runTest {
        on.value = true
        watch()
        advanceTimeBy(5_001)
        on.value = false
        runCurrent()
        assertEquals("00:00:00", seen.last())
        advanceTimeBy(1_000)
        start = currentTime
        on.value = true
        advanceTimeBy(2_001)
        assertEquals("00:00:02", seen.last())
        assertEquals(2, startReads)
    }

    /** A delay of a whole second each time would fall behind and now and then skip one. */
    @Test
    fun `ticks when the second changes, wherever it began`() = runTest {
        start = -400
        on.value = true
        watch()
        runCurrent()
        assertEquals(listOf("00:00:00"), seen)
        advanceTimeBy(601)
        assertEquals("00:00:01", seen.last())
    }

    @Test
    fun `hours go on past a day, and a clock set back shows zero`() = runTest {
        start = -(26 * 3_600_000L + 3 * 60_000L + 4_000L)
        on.value = true
        watch()
        runCurrent()
        assertEquals("26:03:04", seen.last())
        on.value = false
        runCurrent()
        start = currentTime + 60_000
        on.value = true
        runCurrent()
        assertEquals("00:00:00", seen.last())
    }

    @Test
    fun `without a start time it shows zero and waits`() = runTest {
        start = 0
        on.value = true
        uptime(on, startTime = { null }, clock = { currentTime }).onEach { seen += it }.launchIn(backgroundScope)
        advanceTimeBy(5_000)
        assertEquals(listOf("00:00:00"), seen)
    }
}
