package com.stacq.ptu.screens

import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.zIndex
import com.kyant.shapes.RoundedRectangle
import com.stacq.ptu.data.Files
import com.stacq.ptu.data.Problem
import com.stacq.ptu.ui.*
import kotlinx.coroutines.launch

/** The photos that become the pages of one file. Holding one and dragging it changes their order. */
@Composable
fun Sheets(all: List<Uri>, files: Files, on: Boolean, more: () -> Unit, set: (List<Uri>) -> Unit) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val grid = rememberLazyGridState()
    val pictures = remember { mutableStateMapOf<Uri, ImageBitmap>() }
    val now by rememberUpdatedState(all)
    val change by rememberUpdatedState(set)
    // The one under the finger, and how far it is from where it would rest.
    var held by remember { mutableStateOf<Uri?>(null) }
    var down by remember { mutableStateOf(false) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    var finger by remember { mutableFloatStateOf(0f) }

    fun move(from: Int, to: Int) = change(now.toMutableList().apply { add(to, removeAt(from)) })

    /** Gives way as soon as the middle of the held page is over another one. */
    fun settle() {
        val items = grid.layoutInfo.visibleItemsInfo
        val me = items.find { it.key == held } ?: return
        // Wait for the last change to be on the screen.
        if (now.getOrNull(me.index) != held) return
        val middle = me.offset.toOffset() + shift + Offset(me.size.width / 2f, me.size.height / 2f)
        val to = items.find { it.key != held && it.index < now.size && middle.x > it.offset.x && middle.x < it.offset.x + it.size.width && middle.y > it.offset.y && middle.y < it.offset.y + it.size.height } ?: return
        shift += (me.offset - to.offset).toOffset()
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        // A list follows its first item when that moves; it should stay where it is.
        if (me.index == grid.firstVisibleItemIndex || to.index == grid.firstVisibleItemIndex) grid.requestScrollToItem(grid.firstVisibleItemIndex, grid.firstVisibleItemScrollOffset)
        move(me.index, to.index)
    }
    fun drop() {
        down = false
        val one = held
        scope.launch {
            animate(Offset.VectorConverter, shift, Offset.Zero, animationSpec = tween(260, easing = Glide)) { v, _ -> if (held == one && !down) shift = v }
            if (held == one && !down) held = null
        }
    }
    // Near the top or the bottom edge, the pages scroll along.
    LaunchedEffect(down) {
        while (down) {
            withFrameNanos {}
            val tall = grid.layoutInfo.viewportSize.height
            val edge = tall * 0.16f
            val by = if (finger < edge) finger - edge else if (finger > tall - edge) finger - tall + edge else 0f
            if (by != 0f) {
                shift += Offset(0f, grid.scrollBy(by.coerceIn(-edge, edge) * 0.14f))
                settle()
            }
        }
    }

    LazyVerticalGrid(
        GridCells.Fixed(3),
        Modifier.fillMaxWidth().animateContentSize(tween(360, easing = Glide)).heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.44f).dp).clip(RoundedRectangle(20.dp)).pointerInput(on) {
            if (on) detectDragGesturesAfterLongPress(
                { at ->
                    grid.layoutInfo.visibleItemsInfo.find { it.index < now.size && at.x > it.offset.x && at.x < it.offset.x + it.size.width && at.y > it.offset.y && at.y < it.offset.y + it.size.height }?.let {
                        held = now[it.index]
                        shift = Offset.Zero
                        finger = at.y
                        down = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                }, ::drop, ::drop,
            ) { p, by ->
                if (down) {
                    p.consume()
                    finger = p.position.y
                    shift += by
                    settle()
                }
            }
        },
        grid, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(all, { _, u -> u }) { i, u ->
            val mine = held == u
            val lifted by animateFloatAsState(if (mine && down) 1f else 0f, tween(220, easing = Glide), label = "lifted")
            LaunchedEffect(u) { if (u !in pictures) try { pictures[u] = files.small(u).asImageBitmap() } catch (_: Problem) {} }
            Box(
                (if (mine) Modifier.zIndex(1f) else Modifier.animateItem(placementSpec = tween(300, easing = Glide))).graphicsLayer {
                    if (held == u) {
                        translationX = shift.x
                        translationY = shift.y
                    }
                    scaleX = 1f + 0.05f * lifted
                    scaleY = scaleX
                    alpha = 1f - 0.08f * lifted
                }.aspectRatio(0.78f).clip(RoundedRectangle(18.dp)).background(c.ink.copy(alpha = 0.07f)).semantics {
                    contentDescription = "Page ${i + 1} of ${all.size}"
                    customActions = listOfNotNull(
                        if (i > 0) CustomAccessibilityAction("Move earlier") { move(i, i - 1); true } else null,
                        if (i < all.lastIndex) CustomAccessibilityAction("Move later") { move(i, i + 1); true } else null,
                    )
                },
            ) {
                pictures[u]?.let { Image(it, null, Modifier.fillMaxSize(), Alignment.TopCenter, contentScale = ContentScale.Crop) }
                Box(Modifier.align(Alignment.BottomStart).padding(7.dp).heightIn(min = 26.dp).widthIn(min = 26.dp).clip(CircleShape).background(c.pen), Alignment.Center) {
                    Label("${i + 1}", Theme.type.strong.copy(fontSize = 13.sp, lineHeight = 16.sp), c.onPen, Modifier.padding(horizontal = 6.dp))
                }
                if (all.size > 1) Box(Modifier.align(Alignment.TopEnd).size(44.dp).press { if (on) change(now - u) }.semantics { contentDescription = "Remove page ${i + 1}" }, Alignment.Center) {
                    Box(Modifier.size(26.dp).clip(CircleShape).background(c.pen.copy(alpha = 0.82f)), Alignment.Center) { Icon(Icons.close, c.onPen, 12.dp) }
                }
            }
        }
        if (all.size < 40) item("more") {
            Box(Modifier.animateItem(placementSpec = tween(300, easing = Glide)).aspectRatio(0.78f).press { if (on) more() }.clip(RoundedRectangle(18.dp)).background(c.ink.copy(alpha = 0.07f)).semantics { contentDescription = "Add photos" }, Alignment.Center) {
                Icon(Icons.plus, c.ink, 24.dp)
            }
        }
    }
}
