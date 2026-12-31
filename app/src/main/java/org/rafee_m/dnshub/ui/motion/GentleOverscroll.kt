package org.rafee_m.dnshub.ui.motion

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign

/**
 * What a list does when it is pulled or flung beyond its end: it stretches a little and eases back.
 *
 * Android's own stretch does the same, but its spring is so stiff (24.7 rad/s, `EdgeEffect.NATURAL_FREQUENCY`) that after a fast swipe
 * the list has stretched and is back within a quarter of a second, which looks like a jolt (owner, 2026-12-31). Its speed can't be set,
 * so this effect takes Android's size of the stretch and a softer spring.
 *
 * An [OverscrollEffect] stands between the finger and the list: every scroll and every fling passes through it, and it decides what
 * happens with the part the list can't use. `AdnsTheme` hands [GentleOverscrollFactory] to every scrolling part of the app.
 * https://developer.android.com/develop/ui/compose/touch-input/pointer-input/scroll
 */
internal class GentleOverscrollEffect : OverscrollEffect {

    /**
     * How far each direction is pulled beyond its end, as a part of the list's size: `y > 0` at the top, `y < 0` at the bottom. A Compose
     * state that only the drawing reads, so a frame of the return redraws and doesn't lay anything out again.
     */
    var pull by mutableStateOf(Offset.Zero)
        private set

    /** The size of the list on screen; known once it has been drawn. */
    var size = Size.Zero

    /** Counts up with every touch and every return, so that an older return notices that it isn't its turn any more. */
    private var turn = 0

    override val isInProgress: Boolean get() = pull != Offset.Zero

    override fun applyToScroll(delta: Offset, source: NestedScrollSource, performScroll: (Offset) -> Offset): Offset {
        if (size.isEmpty()) return performScroll(delta)
        if (source == NestedScrollSource.UserInput) turn++
        // Back towards the list: the stretch goes first, then the list moves.
        val relaxed = Offset(relaxedBy(delta.x, pull.x, size.width), relaxedBy(delta.y, pull.y, size.height))
        if (relaxed != Offset.Zero) {
            pull = Offset(
                x = if (relaxed.x == -pull.x * size.width) 0f else pull.x + relaxed.x / size.width,
                y = if (relaxed.y == -pull.y * size.height) 0f else pull.y + relaxed.y / size.height,
            )
        }
        val rest = delta - relaxed
        val scrolled = performScroll(rest)
        val left = rest - scrolled
        // A fling that arrives at the end isn't a pull: its speed comes with `applyToFling`.
        if (source != NestedScrollSource.UserInput || left == Offset.Zero) return relaxed + scrolled
        pull = Offset(
            x = (pull.x + left.x / size.width).coerceIn(-1f, 1f),
            y = (pull.y + left.y / size.height).coerceIn(-1f, 1f),
        )
        return delta
    }

    override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) {
        val left = velocity - performFling(velocity)
        if (size.isEmpty()) return
        if (pull == Offset.Zero && abs(left.x) < 1f && abs(left.y) < 1f) return
        val mine = ++turn
        AnimationState(
            typeConverter = Offset.VectorConverter,
            initialValue = pull,
            initialVelocityVector = AnimationVector2D(kick(left.x, pull.x, size.width), kick(left.y, pull.y, size.height)),
        ).animateTo(
            targetValue = Offset.Zero,
            animationSpec = spring(Spring.DampingRatioNoBouncy, STIFFNESS, visibilityThreshold = Offset(REST, REST)),
        ) {
            // Caught by a finger: it goes on from where the list is now.
            if (turn != mine) cancelAnimation() else pull = value
        }
    }

    override val node: DelegatableNode = object : Modifier.Node(), DrawModifierNode {
        override fun ContentDrawScope.draw() {
            this@GentleOverscrollEffect.size = size
            val now = pull
            if (now == Offset.Zero) {
                drawContent()
                return
            }
            // The end that was reached stays where it is, and the rest moves away from it.
            scale(
                scaleX = 1 + stretchOf(abs(now.x)),
                scaleY = 1 + stretchOf(abs(now.y)),
                pivot = Offset(if (now.x < 0) size.width else 0f, if (now.y < 0) size.height else 0f),
            ) { this@draw.drawContent() }
        }
    }
}

/** One effect for each scrolling part; `null` in its place means none at all (*Reduce animations*). */
internal data object GentleOverscrollFactory : OverscrollFactory {
    override fun createOverscrollEffect(): OverscrollEffect = GentleOverscrollEffect()
}

/** The part of [delta] (px) that takes a stretch of [pull] back; 0 when it goes the same way or there is none. */
private fun relaxedBy(delta: Float, pull: Float, size: Float): Float = when {
    delta == 0f || pull == 0f || delta.sign == pull.sign -> 0f
    else -> delta.sign * minOf(abs(delta), abs(pull) * size)
}

/** The speed the stretch starts with (list sizes per second) after a fling with [left] px/s to spare. */
private fun kick(left: Float, pull: Float, size: Float): Float =
    // Against the stretch it would only swing through to the other side.
    if (pull != 0f && left.sign != pull.sign) 0f else (left * KICK / size).coerceIn(-MAX_KICK, MAX_KICK)

/** How much longer the list is drawn for a pull of [distance] list sizes: Android's own formula, 3.2 % at most. */
internal fun stretchOf(distance: Float): Float = 0.016f * distance + 0.016f * (1 - exp(-distance * 8.24f))

/** 14.1 rad/s instead of Android's 24.7: the list is back after about half a second instead of a quarter. */
private const val STIFFNESS = Spring.StiffnessLow

/**
 * Android multiplies the speed by 13. A spring that is 1.74 times as slow goes 1.74 times as far with the same start, so this is 13 / 1.74:
 * the stretch has Android's size, only its time is another.
 */
private const val KICK = 7.5f

/** With this start the pull just reaches one list size (speed / (e · 14.1)), which is as far as Android goes. */
private const val MAX_KICK = 38f

/** Below this the stretch is less than a fifth of a pixel on a phone. */
private const val REST = 0.0005f
