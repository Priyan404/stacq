package com.stacq.ptu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.RoundedRectangle
import com.stacq.ptu.glass.GlassPane
import kotlin.math.abs
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Choices roll under a glass lens and click into place. */
@Composable
fun Wheel(count: Int, picked: Int, onPick: (Int) -> Unit, cell: Dp = 96.dp, item: @Composable (Int) -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val latest by rememberUpdatedState(onPick)
    val list = rememberLazyListState(picked)
    val back = rememberLayerBackdrop()
    val cellPx = with(LocalDensity.current) { cell.toPx() }
    LaunchedEffect(list) {
        snapshotFlow { list.firstVisibleItemIndex + if (list.firstVisibleItemScrollOffset > cellPx / 2) 1 else 0 }.distinctUntilChanged().drop(1).collect {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            latest(it.coerceIn(0, count - 1))
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().height(84.dp).clip(RoundedRectangle(28.dp))) {
        val edge = (maxWidth - cell) / 2
        Box(Modifier.fillMaxSize().layerBackdrop(back).background(Theme.colors.card)) {
            LazyRow(Modifier.fillMaxSize(), list, PaddingValues(horizontal = edge), flingBehavior = rememberSnapFlingBehavior(list)) {
                items(count) { i ->
                    Box(
                        Modifier.width(cell).fillMaxHeight().press { scope.launch { list.animateScrollToItem(i) } }.semantics { selected = i == picked }.graphicsLayer {
                            val at = (i - list.firstVisibleItemIndex) * cellPx - list.firstVisibleItemScrollOffset
                            val far = (abs(at) / cellPx).coerceAtMost(2f)
                            scaleX = 1f - 0.17f * far
                            scaleY = scaleX
                            alpha = 1f - 0.36f * far
                        },
                        Alignment.Center,
                    ) { item(i) }
                }
            }
        }
        GlassPane(back, Modifier.align(Alignment.Center).width(cell + 10.dp).height(66.dp), 30.dp, clarity = 1f, depth = 9.dp) {}
    }
}
