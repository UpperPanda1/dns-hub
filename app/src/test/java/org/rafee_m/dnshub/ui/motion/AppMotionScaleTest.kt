package org.rafee_m.dnshub.ui.motion

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppMotionScaleTest {

    private class TestFrames(private val scope: TestScope) : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            delay(16)
            return onFrame(scope.currentTime * 1_000_000)
        }
    }

    @Test
    fun `without the setting Android's own speed counts`() {
        val scale = AppMotionScale()

        assertEquals("until Android's is read", 1f, scale.scaleFactor, 0f)
        scale.system = 0.5f
        assertEquals(0.5f, scale.scaleFactor, 0f)
        scale.system = 0f
        assertEquals("Android's 'Remove animations'", 0f, scale.scaleFactor, 0f)
    }

    @Test
    fun `the setting stops everything, and gives Android's speed back afterwards`() {
        val scale = AppMotionScale().apply { system = 1.5f }

        scale.reduced = true
        assertEquals(0f, scale.scaleFactor, 0f)

        scale.reduced = false
        assertEquals(1.5f, scale.scaleFactor, 0f)
    }

    @Test
    fun `a reduced animation is at its end at once`() = runTest {
        val seen = mutableListOf<Float>()

        launch(TestFrames(this) + AppMotionScale().apply { reduced = true }) {
            animate(0f, 1f, animationSpec = tween(300)) { value, _ -> seen += value }
        }
        advanceUntilIdle()

        assertEquals("one step", listOf(1f), seen.distinct())
    }

    @Test
    fun `a loop that draws by itself can ask whether anything may move`() = runTest {
        val answers = mutableListOf<Boolean>()

        launch(AppMotionScale().apply { reduced = true } as MotionDurationScale) { answers += currentCoroutineContext().allowsMotion }
        launch(AppMotionScale()) { answers += currentCoroutineContext().allowsMotion }
        launch { answers += currentCoroutineContext().allowsMotion }
        advanceUntilIdle()

        assertFalse(answers[0])
        assertTrue(answers[1])
        assertTrue("a preview has no scale at all", answers[2])
    }
}
