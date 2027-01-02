package com.stacq.ptu.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.RoundedRectangle
import com.stacq.ptu.glass.GlassBar
import com.stacq.ptu.glass.GlassPane
import com.stacq.ptu.glass.overPaper
import com.stacq.ptu.ui.Glide
import com.stacq.ptu.ui.Label
import com.stacq.ptu.ui.SHADE
import com.stacq.ptu.ui.Theme
import com.stacq.ptu.ui.fades
import com.stacq.ptu.ui.outset
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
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

/** How long the page number is held still before the small pages come. */
private const val HOLD = 240L

/**
 * The page number at the edge, for any file of two pages or more. It comes while the pages move, and pulling it goes
 * through the whole file. Held still for a moment it brings a strip of small pages to slide along.
 */
@Composable
internal fun BoxScope.Grip(list: LazyListState, doc: Pages, top: Dp, bottom: Dp, backdrop: Backdrop, pulls: (Boolean) -> Unit, peeks: (Int) -> Unit) {
    val shapes = doc.shapes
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
    val now by remember(list, way) {
        derivedStateOf {
            val l = list.layoutInfo
            val line = l.viewportStartOffset + ((l.viewportEndOffset - l.viewportStartOffset) * way.at(list)).roundToInt()
            l.visibleItemsInfo.minByOrNull { maxOf(it.offset - line, line - it.offset - it.size, 0) }?.index ?: 0
        }
    }

    // The strip: where the finger has got to in pages, and the strip gliding after it.
    var strip by remember { mutableStateOf(false) }
    var goal by remember { mutableFloatStateOf(0f) }
    var from by remember { mutableFloatStateOf(0f) }
    val look = remember { Animatable(0f) }
    LaunchedEffect(strip) { if (strip) snapshotFlow { goal }.collectLatest { look.animateTo(it, spring(1f, 620f)) } }
    val haptics = LocalHapticFeedback.current
    // The page picked from the strip is the one that counts until the file is moved again.
    var picked by remember { mutableIntStateOf(-1) }
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) picked = -1 }
    val page by remember { derivedStateOf { (if (strip) goal.roundToInt() else if (picked >= 0) picked else now) + 1 } }

    Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().navigationBarsPadding().padding(top = 76.dp, bottom = 92.dp, end = 10.dp).fillMaxHeight().onSizeChanged { room = it.height }) {
        AnimatedVisibility(
            strip, Modifier.align(Alignment.TopEnd).padding(end = 74.dp).outset(SHADE),
            enter = fadeIn(tween(200)) + scaleIn(tween(360, easing = Glide), 0.82f, TransformOrigin(1f, from)), exit = fadeOut(tween(170)) + scaleOut(tween(260, easing = Glide), 0.9f, TransformOrigin(1f, from)),
        ) { Box(Modifier.padding(SHADE)) { Strip(doc, { look.value }, from, room, backdrop) } }
        if (!here || way.far == 0) return@Box
        GlassBar(
            backdrop,
            Modifier.align(Alignment.TopEnd).offset { IntOffset(0, ((if (held) at else way.at(list)) * (room - HIGH.roundToPx())).roundToInt().coerceAtLeast(0)) }.fades { alpha = seen.value }
                .pointerInput(list) {
                    awaitEachGesture {
                        awaitFirstDown().consume()
                        at = path.at(list)
                        held = true
                        val track = (room - size.height).coerceAtLeast(1)
                        var moved = false
                        /** Follows the finger to its end, or until [enough] has passed. */
                        suspend fun AwaitPointerEventScope.follow(enough: () -> Boolean = { false }, by: (Float) -> Unit) {
                            while (!enough()) {
                                val e = awaitPointerEvent().changes.firstOrNull { it.pressed } ?: break
                                e.positionChange().y.let { if (it != 0f) by(it) }
                                e.consume()
                            }
                        }
                        try {
                            var gone = 0f
                            val slop = viewConfiguration.touchSlop
                            val still = withTimeoutOrNull(HOLD) { follow({ abs(gone) > slop }) { gone += it } } == null
                            if (still) {
                                goal = now.toFloat()
                                from = at
                                scope.launch { look.snapTo(goal) }
                                peeks(now)
                                strip = true
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                // The whole file in one sweep, but never so far that two pages lie an arm's length apart.
                                val step = (track / (count - 1f)).coerceAtMost(64.dp.toPx())
                                follow { y ->
                                    val before = goal.roundToInt()
                                    goal = (goal + y / step).coerceIn(0f, count - 1f)
                                    at = (at + y / track).coerceIn(0f, 1f)
                                    val next = goal.roundToInt()
                                    if (next != before) {
                                        moved = true
                                        peeks(next)
                                        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                                    }
                                }
                            } else if (abs(gone) > slop) {
                                pulls(true)
                                moved = true
                                val pull = { y: Float ->
                                    at = (at + y / track).coerceIn(0f, 1f)
                                    path.place(at).let { (i, down) -> list.requestScrollToItem(i, down) }
                                }
                                pull(gone)
                                follow(by = pull)
                            }
                        } finally {
                            val chosen = if (strip) goal.roundToInt() else -1
                            held = false
                            strip = false
                            pulls(false)
                            peeks(-1)
                            // A real scroll at the end, so the place is kept like after any other.
                            if (moved) (if (chosen >= 0) chosen to 0 else path.place(at)).let { (i, down) -> scope.launch {
                                list.scrollToItem(i, down)
                                picked = chosen
                            } }
                        }
                    }
                }.semantics(mergeDescendants = true) { contentDescription = "Page $page of $count" },
            overPaper(), HIGH / 2, { 0.3f },
        ) {
            Box(Modifier.height(HIGH).widthIn(min = 58.dp).padding(horizontal = 14.dp), Alignment.Center) { Label("$page", Theme.type.strong.copy(fontFeatureSettings = "tnum"), align = TextAlign.Center, maxLines = 1) }
        }
    }
}

private val WIDE = 76.dp
private val EDGE = 14.dp
private val SPACE = 10.dp
/** How much smaller the pages are that nobody looks at. */
private const val LOW = 0.6f

/** All pages of a file, small, one under another on glass. The one being looked at is larger, and those beside it a little. */
@Composable
private fun Strip(doc: Pages, look: () -> Float, from: Float, room: Int, backdrop: Backdrop) {
    val c = Theme.colors
    val dark = Theme.dark
    val density = LocalDensity.current
    val pen = rememberTextMeasurer(0)
    val numbers = remember(c) { HashMap<Int, TextLayoutResult>() }
    val shapes = doc.shapes
    val high = with(density) {
        val page = WIDE.toPx() * shapes.average().toFloat().coerceIn(0.5f, 1.7f)
        (EDGE.toPx() * 2 + page * 1.3f + (shapes.size - 1) * (page * LOW + SPACE.toPx())).roundToInt().coerceAtMost(room)
    }
    GlassPane(
        backdrop, Modifier.offset { IntOffset(0, (from * (room - high)).roundToInt().coerceAtLeast(0)) }.width(WIDE + EDGE * 2).height(with(density) { high.toDp() }), 30.dp, depth = 16.dp,
    ) {
        Box(Modifier.fillMaxSize().clip(RoundedRectangle(30.dp)).background(Color.Black.copy(alpha = if (dark) 0.25f else 0.09f)).drawBehind {
            val cur = look()
            val wide = WIDE.toPx()
            val gap = SPACE.toPx()
            fun near(i: Int): Float = (1f - abs(i - cur) / 1.6f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
            fun size(i: Int) = (wide * (LOW + (1 - LOW) * near(i))).let { w -> Size(w, w * shapes[i].coerceIn(0.5f, 1.7f)) }
            /** Draws a page around [y] and says how tall it is. */
            fun page(i: Int, y: Float, s: Size) {
                val o = Offset((size.width - s.width) / 2, y - s.height / 2)
                val r = CornerRadius(7.dp.toPx())
                val on = near(i)
                val art = doc.tiny[i] ?: doc.small[i]
                drawRoundRect(Color.Black, o + Offset(-1.dp.toPx(), 0f), Size(s.width + 2.dp.toPx(), s.height + 3.dp.toPx()), r, alpha = 0.10f)
                drawRoundRect(Color.White, o, s, r)
                if (art != null) {
                    clipPath(Path().apply { addRoundRect(RoundRect(o.x, o.y, o.x + s.width, o.y + s.height, r)) }) {
                        drawImage(art, dstOffset = IntOffset(o.x.roundToInt(), o.y.roundToInt()), dstSize = IntSize(s.width.roundToInt(), s.height.roundToInt()), filterQuality = FilterQuality.Medium)
                    }
                } else numbers.getOrPut(i) { pen.measure("${i + 1}", Theme.type.strong.copy(fontSize = 15.sp, color = Color(0xFF9C9CA5))) }.let { drawText(it, topLeft = Offset((size.width - it.size.width) / 2, y - it.size.height / 2)) }
                if (!dark) drawRoundRect(Color.Black, o, s, r, alpha = 0.10f, style = Stroke(0.7.dp.toPx()))
                if (on > 0.5f) ((on - 0.5f) * 2).let { a ->
                    val g = 3.5.dp.toPx()
                    drawRoundRect(c.ink, o - Offset(g, g), Size(s.width + 2 * g, s.height + 2 * g), CornerRadius(r.x + g), alpha = a, style = Stroke(2.5.dp.toPx()))
                }
            }
            // The place being looked at goes from the top of the strip to its bottom, as the finger goes through the file.
            val k = floor(cur).toInt().coerceIn(0, shapes.lastIndex)
            val first = size(k)
            val next = if (k < shapes.lastIndex) size(k + 1) else first
            val ends = EDGE.toPx() + lerp(first.height, next.height, cur - k) / 2
            val mid = lerp(ends, size.height - ends, if (shapes.size > 1) cur / (shapes.size - 1) else 0f) - (cur - k) * ((first.height + next.height) / 2 + gap)
            var y = mid
            var last = first
            page(k, y, first)
            for (i in k + 1..shapes.lastIndex) {
                val s = size(i)
                y += (last.height + s.height) / 2 + gap
                if (y - s.height / 2 > size.height) break
                page(i, y, s)
                last = s
            }
            y = mid
            last = first
            for (i in k - 1 downTo 0) {
                val s = size(i)
                y -= (last.height + s.height) / 2 + gap
                if (y + s.height / 2 < 0) break
                page(i, y, s)
                last = s
            }
        })
    }
}
