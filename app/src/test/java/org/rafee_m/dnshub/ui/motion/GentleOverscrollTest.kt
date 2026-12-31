package org.rafee_m.dnshub.ui.motion

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GentleOverscrollTest {

    /** A frame every 16 ms of the test's own time. */
    private class TestFrames(private val scope: TestScope) : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            delay(16)
            return onFrame(scope.currentTime * 1_000_000)
        }
    }

    private fun effect() = GentleOverscrollEffect().apply { size = Size(1000f, 2000f) }

    /** A list at its end takes nothing. */
    private val stuck: (Offset) -> Offset = { Offset.Zero }

    private fun GentleOverscrollEffect.drag(y: Float, performScroll: (Offset) -> Offset = stuck) =
        applyToScroll(Offset(0f, y), NestedScrollSource.UserInput, performScroll)

    /** The stretch in every frame after a list that was at its end has been flung with [speed] px/s. */
    private fun frames(speed: Float): List<Float> {
        val effect = effect()
        val seen = mutableListOf<Float>()
        runTest {
            val fling = launch(TestFrames(this)) { effect.applyToFling(Velocity(0f, speed)) { Velocity.Zero } }
            while (fling.isActive) {
                advanceTimeBy(16)
                seen += effect.pull.y
                check(seen.size < 500) { "never comes to rest" }
            }
        }
        assertEquals("exactly at rest", Offset.Zero, effect.pull)
        assertFalse(effect.isInProgress)
        return seen
    }

    @Test
    fun `a fast swipe into the end stretches, returns to rest and never swings to the other side`() {
        val seen = frames(speed = 8000f)

        assertTrue("stretched: ${seen.max()}", seen.max() > 0.3f)
        assertTrue("never the other way: ${seen.min()}", seen.min() >= 0f)
        assertTrue("mirrored at the other end", frames(speed = -8000f).all { it <= 0f })
    }

    @Test
    fun `it returns slower than Android's own stretch, but doesn't drag on`() {
        val seen = frames(speed = 8000f)
        val visible = seen.indexOfLast { abs(stretchOf(it)) * 2000 > 1f } * 16

        // Android's spring (24.7 rad/s) is there after about 250 ms.
        assertTrue("$visible ms", visible in 350..700)
        val biggestStep = seen.zipWithNext { a, b -> abs(stretchOf(a) - stretchOf(b)) * 2000 }.drop(seen.indexOf(seen.max())).max()
        assertTrue("on the way back at most $biggestStep px a frame", biggestStep < 5f)
    }

    @Test
    fun `however fast the swipe, the stretch stays small`() {
        assertTrue(stretchOf(frames(speed = 60_000f).max()) <= 0.032f)
        assertEquals(0f, stretchOf(0f), 0f)
    }

    @Test
    fun `dragging back takes the stretch away before the list moves`() {
        val effect = effect()
        effect.drag(200f)
        val scrolled = mutableListOf<Float>()

        val consumed = effect.drag(-300f) { scrolled += it.y; it }

        assertEquals("the stretch took 200 of the 300", listOf(-100f), scrolled)
        assertEquals("the finger is followed all the way", -300f, consumed.y, 0.01f)
        assertEquals(Offset.Zero, effect.pull)
    }

    @Test
    fun `a list that can still scroll isn't stretched`() {
        val effect = effect()

        assertEquals(Offset(0f, 50f), effect.drag(50f) { it })

        assertEquals(Offset.Zero, effect.pull)
    }

    @Test
    fun `only a finger stretches, a fling on its way doesn't`() {
        val effect = effect()

        effect.applyToScroll(Offset(0f, 50f), NestedScrollSource.SideEffect, stuck)

        assertEquals(Offset.Zero, effect.pull)
    }

    @Test
    fun `a finger that touches again catches the list where it is`() = runTest {
        val effect = effect()
        val fling = launch(TestFrames(this)) { effect.applyToFling(Velocity(0f, 8000f)) { Velocity.Zero } }
        advanceTimeBy(100)
        val caught = effect.pull.y
        assertTrue(caught > 0f)

        effect.drag(20f)
        advanceUntilIdle()

        assertTrue("the old return has ended", fling.isCompleted)
        assertEquals("stretched on from there", caught + 20f / 2000f, effect.pull.y, 0.001f)
    }

    @Test
    fun `letting go of a stretched list without a swipe brings it back too`() = runTest {
        val effect = effect()
        effect.drag(300f)

        launch(TestFrames(this)) { effect.applyToFling(Velocity.Zero) { Velocity.Zero } }
        advanceUntilIdle()

        assertEquals(Offset.Zero, effect.pull)
    }

    @Test
    fun `the fling itself is performed exactly once, also before the list has a size`() = runTest {
        val flings = mutableListOf<Velocity>()
        val perform: suspend (Velocity) -> Velocity = { flings += it; it }

        launch(TestFrames(this)) {
            effect().applyToFling(Velocity(0f, 700f), perform)
            GentleOverscrollEffect().applyToFling(Velocity(0f, 700f), perform)
        }
        advanceUntilIdle()

        assertEquals(List(2) { Velocity(0f, 700f) }, flings)
    }
}
