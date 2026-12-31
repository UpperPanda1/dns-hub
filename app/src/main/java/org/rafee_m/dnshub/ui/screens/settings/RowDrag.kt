package org.rafee_m.dnshub.ui.screens.settings

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlin.math.abs

// Dragging a row of a LazyColumn to another place. Compose has no ready-made piece for it, and a library only for this isn't worth it.

/** Where a row stands in the list right now, in the list's own pixels. */
internal data class RowSlot(val id: String, val top: Int, val height: Int) {
    val middle: Float get() = top + height / 2f
}

/**
 * The row whose place the dragged one takes, or `null` for none: the furthest one whose middle the dragged row's [middle] has passed.
 * Middle against middle, not "do they touch": rows can have different heights, and a small one inside the place of a tall one would
 * otherwise swap back and forth with it for as long as the finger rests.
 */
internal fun dropTarget(dragged: String, middle: Float, slots: List<RowSlot>): String? {
    val own = slots.firstOrNull { it.id == dragged } ?: return null
    return slots.lastOrNull { it.top > own.top && it.middle < middle }?.id
        ?: slots.firstOrNull { it.top < own.top && it.middle > middle }?.id
}

/** How far the list scrolls in one frame while a row is held within [zone] px of its [start] (upwards, negative) or [end]. */
internal fun edgeScroll(top: Float, bottom: Float, start: Int, end: Int, zone: Float, fastest: Float): Float = when {
    top < start + zone -> -fastest * ((start + zone - top) / zone).coerceAtMost(1f)
    bottom > end - zone -> fastest * ((bottom - (end - zone)) / zone).coerceAtMost(1f)
    else -> 0f
}

/**
 * One row being dragged through [list].
 *
 * The row really changes its place in the list on the way (that is [onMove]), so it is remembered where the **finger** holds it ([top]),
 * not how far it is from its place: whatever the list does meanwhile, swap or scroll, [shiftOf] brings the row back under the finger.
 *
 * @param isRow tells the rows that can be dragged from the texts above them, by their key in the list.
 * @param onMove one row takes the place of another, by their keys.
 */
internal class RowDrag(
    private val list: LazyListState,
    private val isRow: (Any) -> Boolean,
    private val onMove: (dragged: String, target: String) -> Unit,
) {
    var dragged by mutableStateOf<String?>(null)
        private set
    private var top by mutableFloatStateOf(0f)

    private fun slots(): List<RowSlot> =
        list.layoutInfo.visibleItemsInfo.filter { isRow(it.key) }.map { RowSlot(it.key as String, it.offset, it.size) }

    fun start(id: String) {
        val slot = slots().firstOrNull { it.id == id } ?: return
        top = slot.top.toFloat()
        dragged = id
    }

    fun by(pixels: Float) {
        top += pixels
        takePlace()
    }

    fun stop() {
        dragged = null
    }

    /** How far the row is drawn from its place. Read it while drawing (`graphicsLayer`): it changes with every frame. */
    fun shiftOf(id: String): Float {
        if (id != dragged) return 0f
        return slots().firstOrNull { it.id == id }?.let { top - it.top } ?: 0f
    }

    /** Scrolls while the row is held near an end of the list; runs until its coroutine is cancelled. */
    suspend fun scrollAtEdges(zone: Float, fastest: Float) {
        while (true) {
            withFrameNanos { }
            val slot = slots().firstOrNull { it.id == dragged } ?: continue
            val info = list.layoutInfo
            val step = edgeScroll(top, top + slot.height, info.viewportStartOffset, info.viewportEndOffset, zone, fastest)
            if (step != 0f && abs(list.scrollBy(step)) > 0f) takePlace()
        }
    }

    private fun takePlace() {
        val id = dragged ?: return
        val slots = slots()
        val height = slots.firstOrNull { it.id == id }?.height ?: return
        val target = dropTarget(id, middle = top + height / 2f, slots) ?: return
        // A LazyColumn keeps its first visible row in place, whatever happens around it. If that one is swapped, the whole list would
        // jump after it; so the place is held instead of the row.
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        onMove(id, target)
    }
}
