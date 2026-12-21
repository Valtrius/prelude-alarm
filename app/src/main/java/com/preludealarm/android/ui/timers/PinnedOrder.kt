package com.preludealarm.android.ui.timers

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.preludealarm.android.timer.RecentTimer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Identifies a pinned or recent timer in the list. */
val RecentTimer.key: String get() = "$duration $label"

/** The order of the idle pinned timers of [list], which dragging one changes before it is saved. */
@Stable
class PinnedOrder(
    private val list: LazyListState,
    private val scope: CoroutineScope,
    private val saved: () -> List<RecentTimer>,
    private val save: (List<RecentTimer>) -> Unit,
) {
    private var order by mutableStateOf<List<RecentTimer>?>(null)
    private var dragged by mutableStateOf<RecentTimer?>(null)

    /** Where the dragged card is in the list, whatever its place in the order. */
    private var top by mutableFloatStateOf(0f)
    private var job: Job? = null

    /** A timer may have been started, pinned or unpinned since the order was changed. */
    val timers: List<RecentTimer> get() = order?.takeIf { it.toSet() == saved().toSet() } ?: saved()

    fun isDragged(timer: RecentTimer) = timer == dragged

    /** How far the dragged card is from its place. */
    fun offset(): Float = dragged?.let(::itemOf)?.let { top - it.offset } ?: 0f

    fun start(timer: RecentTimer) {
        val item = itemOf(timer) ?: return
        order = timers
        dragged = timer
        top = item.offset.toFloat()
        job?.cancel()
        job = scope.launch {
            while (true) {
                withFrameNanos { }
                scrollAtEdges(timer)
            }
        }
    }

    fun drag(delta: Float) {
        top += delta
        reorder()
    }

    fun drop() {
        val timer = dragged ?: return
        save(timers)
        job?.cancel()
        job = scope.launch {
            itemOf(timer)?.let { item -> animate(top, item.offset.toFloat()) { value, _ -> top = value } }
            dragged = null
            if (order == saved()) order = null
        }
    }

    fun move(timer: RecentTimer, by: Int) = save(timers.moved(timer, timers.indexOf(timer) + by))

    /** The saved order takes over again, unless a card is still being moved. */
    fun onSaved() {
        if (dragged == null) order = null
    }

    private fun reorder() {
        val timer = dragged ?: return
        val item = itemOf(timer) ?: return
        val middle = (top + item.size / 2f).toInt()
        val current = timers
        val target = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key != item.key && middle in it.offset until it.offset + it.size } ?: return
        val to = current.indexOfFirst { it.key == target.key }
        // Until the list is laid out again after a change, the target would be taken for a new one.
        if (to < 0 || (to > current.indexOf(timer)) != (target.index > item.index)) return
        order = current.moved(timer, to)
        // Otherwise the list follows its first visible item when that one moves.
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
    }

    private suspend fun scrollAtEdges(timer: RecentTimer) {
        val item = itemOf(timer) ?: return
        val bottom = list.layoutInfo.run { viewportEndOffset - afterContentPadding }
        val beyond = when {
            top < 0 && (timer != timers.first() || item.offset < 0) -> top
            top + item.size > bottom && (timer != timers.last() || item.offset + item.size > bottom) -> top + item.size - bottom
            else -> return
        }
        list.scrollBy((beyond * SCROLL_RATIO).coerceIn(-MAX_SCROLL, MAX_SCROLL))
        reorder()
    }

    private fun itemOf(timer: RecentTimer): LazyListItemInfo? = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == timer.key }

    private companion object {
        /** Per frame, in pixels. */
        const val MAX_SCROLL = 24f
        const val SCROLL_RATIO = 0.15f
    }
}

private fun List<RecentTimer>.moved(timer: RecentTimer, to: Int): List<RecentTimer> = (this - timer).toMutableList().apply { add(to, timer) }
