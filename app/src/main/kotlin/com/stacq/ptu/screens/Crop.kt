package com.stacq.ptu.screens

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.stacq.ptu.glass.GlassIconButton
import com.stacq.ptu.glass.GlassPane
import com.stacq.ptu.ui.*
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private const val MOST = 5f
private const val SIDE = 512

/** Moves and zooms a photo under a round window; what shows through is the new profile picture. */
@Composable
fun Crop(photo: Bitmap, busy: Boolean, problem: String?, save: (Bitmap) -> Unit, close: () -> Unit) {
    val dark = Theme.dark
    val window = LocalActivity.current?.window
    // The page is black in both themes.
    DisposableEffect(Unit) {
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        bars?.isAppearanceLightStatusBars = false
        onDispose { bars?.isAppearanceLightStatusBars = !dark }
    }
    BackHandler { if (!busy) close() }
    StacqTheme(true) {
        val c = Theme.colors
        val scope = rememberCoroutineScope()
        val back = rememberLayerBackdrop()
        val image = remember(photo) { photo.asImageBitmap() }
        val open = remember { Animatable(0f) }
        LaunchedEffect(Unit) { open.animateTo(1f, tween(520, easing = Glide)) }
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
            val hole = with(LocalDensity.current) { (minOf(maxWidth, maxHeight * 0.55f) - 44.dp).toPx() }
            val least = hole / minOf(photo.width, photo.height)
            var zoom by remember { mutableFloatStateOf(1f) }
            var at by remember { mutableStateOf(Offset.Zero) }

            // The photo always covers the whole window.
            fun held(o: Offset, z: Float): Offset {
                val x = ((photo.width * least * z - hole) / 2).coerceAtLeast(0f)
                val y = ((photo.height * least * z - hole) / 2).coerceAtLeast(0f)
                return Offset(o.x.coerceIn(-x, x), o.y.coerceIn(-y, y))
            }
            fun zoomTo(z: Float, about: Offset = Offset.Zero) {
                val next = z.coerceIn(1f, MOST)
                // Whatever is under the fingers stays there.
                at = held(about + (at - about) * (next / zoom), next)
                zoom = next
            }

            Canvas(
                Modifier.fillMaxSize().layerBackdrop(back).background(Color.Black)
                    .pointerInput(photo) {
                        detectTransformGestures { middle, pan, by, _ ->
                            at = held(at + pan, zoom)
                            zoomTo(zoom * by, middle - Offset(size.width / 2f, size.height * 0.43f))
                        }
                    }
                    .pointerInput(photo) {
                        detectTapGestures(onDoubleTap = { p ->
                            val from = zoom
                            val to = if (zoom > 1.4f) 1f else 2.4f
                            scope.launch { Animatable(from).animateTo(to, tween(420, easing = Glide)) { zoomTo(value, p - Offset(size.width / 2f, size.height * 0.43f)) } }
                        })
                    }
                    .semantics { contentDescription = "Your photo. Drag to move it, pinch to zoom." },
            ) {
                val middle = Offset(size.width / 2, size.height * 0.43f)
                val s = least * zoom * (1.12f - 0.12f * open.value)
                val w = photo.width * s
                val h = photo.height * s
                drawImage(
                    image, dstOffset = IntOffset((middle.x + at.x - w / 2).roundToInt(), (middle.y + at.y - h / 2).roundToInt()),
                    dstSize = IntSize(w.roundToInt(), h.roundToInt()), alpha = open.value, filterQuality = FilterQuality.Medium,
                )
                val r = hole / 2
                drawPath(Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(Rect(Offset.Zero, size))
                    addOval(Rect(middle, r))
                }, Color.Black, alpha = 0.62f * open.value)
                drawCircle(Color.White, r, middle, alpha = 0.9f * open.value, style = Stroke(1.5.dp.toPx()))
            }

            Row(Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Icons.close, "Cancel", { if (!busy) close() }, back)
                Label("Move and zoom", Theme.type.title, modifier = Modifier.weight(1f), align = TextAlign.Center)
                Spacer(Modifier.width(48.dp))
            }
            GlassPane(back, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(14.dp).widthIn(max = 460.dp).fillMaxWidth(), 36.dp) {
                Column(Modifier.padding(16.dp)) {
                    if (problem != null) Label(problem, Theme.type.body, c.red, Modifier.padding(start = 4.dp, end = 4.dp, bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite })
                    // Each step along it feels like the same amount of zoom.
                    Slide(ln(zoom) / ln(MOST), "Zoom") { zoomTo(MOST.pow(it)) }
                    Spacer(Modifier.height(12.dp))
                    Solid(if (busy) "Saving" else "Use this photo", Modifier.fillMaxWidth(), busy) {
                        val s = least * zoom
                        val side = hole / s
                        val x = photo.width / 2f - at.x / s - side / 2
                        val y = photo.height / 2f - at.y / s - side / 2
                        val out = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
                        android.graphics.Canvas(out).run {
                            drawColor(android.graphics.Color.WHITE)
                            scale(SIDE / side, SIDE / side)
                            drawBitmap(photo, null, RectF(-x, -y, photo.width - x, photo.height - y), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
                        }
                        save(out)
                    }
                }
            }
        }
    }
}

/** A plain slider from 0 to 1. */
@Composable
private fun Slide(value: Float, name: String, onChange: (Float) -> Unit) {
    val c = Theme.colors
    val latest by rememberUpdatedState(onChange)
    Canvas(
        Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 14.dp)
            .pointerInput(Unit) { detectTapGestures { latest((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    latest((change.position.x / size.width).coerceIn(0f, 1f))
                }
            }
            .semantics {
                contentDescription = name
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                setProgress { latest(it.coerceIn(0f, 1f)); true }
            },
    ) {
        val y = size.height / 2
        val x = size.width * value
        val thick = 5.dp.toPx()
        drawLine(c.ink.copy(alpha = 0.22f), Offset(0f, y), Offset(size.width, y), thick, StrokeCap.Round)
        drawLine(c.ink, Offset(0f, y), Offset(x, y), thick, StrokeCap.Round)
        drawCircle(c.ink, 12.dp.toPx(), Offset(x, y))
    }
}
