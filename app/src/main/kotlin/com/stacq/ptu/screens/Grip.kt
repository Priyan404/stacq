package com.stacq.ptu.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.stacq.ptu.glass.GlassBar
import com.stacq.ptu.glass.overPaper
import com.stacq.ptu.ui.Label
import com.stacq.ptu.ui.Theme
import com.stacq.ptu.ui.fades
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** From this many pages on, a file is a book and gets a [Grip]. */
const val BOOK = 15

private val HIGH = 44.dp

/** How far down a list of [count] pages is, 0 to 1. */
private fun LazyListState.way(count: Int): Float {
    if (!canScrollForward) return 1f
    val size = layoutInfo.visibleItemsInfo.find { it.index == firstVisibleItemIndex }?.size ?: 0
    return ((firstVisibleItemIndex + if (size > 0) firstVisibleItemScrollOffset.toFloat() / size else 0f) / (count - 1)).coerceIn(0f, 1f)
}

/** The page number at the edge. It comes while the pages move, and pulling it goes through the whole book. */
@Composable
fun BoxScope.Grip(list: LazyListState, count: Int, backdrop: Backdrop) {
    var held by remember { mutableStateOf(false) }
    var at by remember { mutableFloatStateOf(0f) }
    var room by remember { mutableIntStateOf(0) }
    var here by remember { mutableStateOf(false) }
    val seen = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val moving by remember(list) { derivedStateOf { held || list.isScrollInProgress } }
    LaunchedEffect(moving) {
        if (moving) {
            here = true
            seen.animateTo(1f, tween(180))
        } else if (here) {
            delay(1600)
            seen.animateTo(0f, tween(320))
            here = false
        }
    }
    val page by remember(list, count) {
        derivedStateOf {
            val l = list.layoutInfo
            val middle = (l.viewportStartOffset + l.viewportEndOffset) / 2
            when {
                !list.canScrollForward -> count
                !list.canScrollBackward -> 1
                else -> (l.visibleItemsInfo.minByOrNull { maxOf(it.offset - middle, middle - it.offset - it.size, 0) }?.index ?: 0) + 1
            }
        }
    }

    Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().navigationBarsPadding().padding(top = 76.dp, bottom = 92.dp, end = 10.dp).fillMaxHeight().onSizeChanged { room = it.height }) {
        if (!here) return@Box
        GlassBar(
            backdrop,
            Modifier.offset { IntOffset(0, ((if (held) at else list.way(count)) * (room - HIGH.roundToPx())).toInt().coerceAtLeast(0)) }.fades { alpha = seen.value }
                .pointerInput(list, count) {
                    fun go() = (at * (count - 1)).let { to ->
                        val size = list.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0
                        to.toInt() to ((to - to.toInt()) * size).toInt()
                    }
                    awaitEachGesture {
                        awaitFirstDown().consume()
                        at = list.way(count)
                        held = true
                        var moved = false
                        try {
                            while (true) {
                                val e = awaitPointerEvent().changes.firstOrNull { it.pressed } ?: break
                                val by = e.positionChange().y
                                e.consume()
                                if (by == 0f) continue
                                moved = true
                                at = (at + by / (room - size.height).coerceAtLeast(1)).coerceIn(0f, 1f)
                                go().let { (i, down) -> list.requestScrollToItem(i, down) }
                            }
                        } finally {
                            held = false
                            // A real scroll at the end, so the place is kept like after any other.
                            if (moved) go().let { (i, down) -> scope.launch { list.scrollToItem(i, down) } }
                        }
                    }
                }.semantics(mergeDescendants = true) { contentDescription = "Page $page of $count" },
            overPaper(), HIGH / 2, { 0.3f },
        ) {
            Box(Modifier.height(HIGH).widthIn(min = 58.dp).padding(horizontal = 14.dp), Alignment.Center) { Label("$page", Theme.type.strong.copy(fontFeatureSettings = "tnum"), align = TextAlign.Center, maxLines = 1) }
        }
    }
}
