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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.stacq.ptu.glass.GlassBar
import com.stacq.ptu.glass.overPaper
import com.stacq.ptu.ui.Label
import com.stacq.ptu.ui.Theme
import com.stacq.ptu.ui.fades
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val HIGH = 44.dp

/** Every page's height is known before it is drawn, so any place in the file is known to the pixel. */
private class Way(shapes: List<Float>, width: Int, gap: Int, ends: Int, view: Int) {
    private val tops = IntArray(shapes.size + 1).also { for (i in shapes.indices) it[i + 1] = it[i] + (width * shapes[i]).roundToInt() + gap }
    /** How far it can be scrolled at all. */
    val far = (tops.last() - gap + ends - view).coerceAtLeast(0)

    fun at(list: LazyListState) = when {
        far == 0 || !list.canScrollBackward -> 0f
        !list.canScrollForward -> 1f
        else -> ((tops[list.firstVisibleItemIndex.coerceIn(0, tops.size - 2)] + list.firstVisibleItemScrollOffset) / far.toFloat()).coerceIn(0f, 1f)
    }

    /** The page on top and how much of it is above the edge. */
    fun place(at: Float): Pair<Int, Int> {
        val y = (at.toDouble() * far).roundToInt()
        val i = tops.binarySearch(y).let { if (it >= 0) it else -it - 2 }.coerceIn(0, tops.size - 2)
        return i to y - tops[i]
    }
}

/** The page number at the edge, for any file of two pages or more. It comes while the pages move, and pulling it goes through the whole file. */
@Composable
fun BoxScope.Grip(list: LazyListState, shapes: List<Float>, top: Dp, bottom: Dp, backdrop: Backdrop, pulls: (Boolean) -> Unit) {
    val count = shapes.size
    var held by remember { mutableStateOf(false) }
    var at by remember { mutableFloatStateOf(0f) }
    var room by remember { mutableIntStateOf(0) }
    // Seen for a moment when the file opens too, so everyone finds it.
    var here by remember { mutableStateOf(true) }
    val seen = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val view by remember(list) { derivedStateOf { list.layoutInfo.viewportSize } }
    val way = remember(shapes, view, top, bottom) { with(density) { Way(shapes, view.width - GAP.roundToPx() * 2, GAP.roundToPx(), top.roundToPx() + bottom.roundToPx(), view.height) } }
    // Its pages may turn out to be of another shape while someone pulls.
    val path by rememberUpdatedState(way)
    val moving by remember(list) { derivedStateOf { held || list.isScrollInProgress } }
    LaunchedEffect(moving) {
        if (moving) {
            here = true
            seen.animateTo(1f, tween(180))
        } else if (here) {
            if (seen.value < 1f) seen.animateTo(1f, tween(260))
            delay(1600)
            seen.animateTo(0f, tween(320))
            here = false
        }
    }
    // Counted at a line that goes from the top of the screen to its bottom on the way, so a short file has all its numbers too.
    val page by remember(list, way) {
        derivedStateOf {
            val l = list.layoutInfo
            val line = l.viewportStartOffset + ((l.viewportEndOffset - l.viewportStartOffset) * way.at(list)).roundToInt()
            (l.visibleItemsInfo.minByOrNull { maxOf(it.offset - line, line - it.offset - it.size, 0) }?.index ?: 0) + 1
        }
    }

    Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().navigationBarsPadding().padding(top = 76.dp, bottom = 92.dp, end = 10.dp).fillMaxHeight().onSizeChanged { room = it.height }) {
        if (!here || way.far == 0) return@Box
        GlassBar(
            backdrop,
            Modifier.offset { IntOffset(0, ((if (held) at else way.at(list)) * (room - HIGH.roundToPx())).roundToInt().coerceAtLeast(0)) }.fades { alpha = seen.value }
                .pointerInput(list) {
                    awaitEachGesture {
                        awaitFirstDown().consume()
                        at = path.at(list)
                        held = true
                        pulls(true)
                        var moved = false
                        try {
                            while (true) {
                                val e = awaitPointerEvent().changes.firstOrNull { it.pressed } ?: break
                                val by = e.positionChange().y
                                e.consume()
                                if (by == 0f) continue
                                moved = true
                                at = (at + by / (room - size.height).coerceAtLeast(1)).coerceIn(0f, 1f)
                                path.place(at).let { (i, down) -> list.requestScrollToItem(i, down) }
                            }
                        } finally {
                            held = false
                            pulls(false)
                            // A real scroll at the end, so the place is kept like after any other.
                            if (moved) path.place(at).let { (i, down) -> scope.launch { list.scrollToItem(i, down) } }
                        }
                    }
                }.semantics(mergeDescendants = true) { contentDescription = "Page $page of $count" },
            overPaper(), HIGH / 2, { 0.3f },
        ) {
            Box(Modifier.height(HIGH).widthIn(min = 58.dp).padding(horizontal = 14.dp), Alignment.Center) { Label("$page", Theme.type.strong.copy(fontFeatureSettings = "tnum"), align = TextAlign.Center, maxLines = 1) }
        }
    }
}
