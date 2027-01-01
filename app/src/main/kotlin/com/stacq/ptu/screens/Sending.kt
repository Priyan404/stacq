package com.stacq.ptu.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.Capsule
import com.stacq.ptu.Upload
import com.stacq.ptu.ui.Glide
import com.stacq.ptu.ui.Label
import com.stacq.ptu.ui.Solid
import com.stacq.ptu.ui.Theme
import com.stacq.ptu.ui.melt
import androidx.compose.animation.SizeTransform
import com.stacq.ptu.ui.press
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The surface of the ink at [level], as the area below it. */
private fun ink(size: Size, level: Float, phase: Float, swell: Float): Path = Path().apply {
    val y = size.height * (1 - level)
    // Flat when empty and when full, liveliest half way.
    val high = swell * (4 * level * (1 - level)).coerceIn(0f, 1f)
    moveTo(0f, size.height)
    var x = 0f
    while (x <= size.width) {
        lineTo(x, y + high * sin(phase + x / size.width * 2 * PI.toFloat()))
        x += 6f
    }
    lineTo(size.width, y + high * sin(phase + 2 * PI.toFloat()))
    lineTo(size.width, size.height)
    close()
}

/** A share on its way: ink fills the drop, then turns into a tick and the pane goes home. */
@Composable
fun Sending(u: Upload, retry: () -> Unit, edit: () -> Unit, leave: () -> Unit) {
    val c = Theme.colors
    val haptics = LocalHapticFeedback.current
    val level = remember { Animatable(0f) }
    val tick = remember { Animatable(0f) }
    val pop = remember { Animatable(1f) }
    val ring = remember { Animatable(0f) }
    val problem = u.problem

    // Leaving early hands the rest over to the small pill on home.
    DisposableEffect(u) { onDispose { u.watched = false } }

    LaunchedEffect(u.progress, problem, u.done) {
        when {
            u.done -> {
                level.animateTo(1f, tween(620, easing = Glide))
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                launch { ring.animateTo(1f, tween(900, easing = Glide)) }
                launch {
                    pop.animateTo(1.09f, tween(130))
                    pop.animateTo(1f, spring(0.45f, 300f))
                }
                tick.animateTo(1f, tween(380, easing = Glide))
                delay(850)
                leave()
            }
            problem != null -> level.animateTo(0f, tween(700, easing = Glide))
            // The last stretch belongs to the server's yes.
            else -> level.animateTo(u.progress * 0.88f, spring(1f, 45f))
        }
    }
    val phase by rememberInfiniteTransition(label = "ink").animateFloat(0f, 2 * PI.toFloat(), infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "ink")

    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(128.dp).drawBehind {
                if (ring.value > 0f) drawCircle(c.ink, size.minDimension / 2 * (1 + 0.42f * ring.value), alpha = 0.16f * (1 - ring.value))
            }.graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            }.clearAndSetSemantics {}, Alignment.Center) {
                Box(Modifier.fillMaxSize().clip(Capsule()).background(c.ink.copy(alpha = 0.08f)).drawBehind {
                    drawPath(ink(size, level.value, phase + 2.2f, 8.dp.toPx()), c.ink, alpha = 0.16f)
                    drawPath(ink(size, level.value, -phase, 6.dp.toPx()), c.pen)
                    if (tick.value > 0f) {
                        val s = size.width
                        val whole = Path().apply { moveTo(s * 0.33f, s * 0.515f); lineTo(s * 0.452f, s * 0.632f); lineTo(s * 0.68f, s * 0.385f) }
                        val part = Path()
                        PathMeasure().run { setPath(whole, false); getSegment(0f, length * tick.value, part, true) }
                        drawPath(part, c.onPen, style = Stroke(7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }, Alignment.Center) {
                    // The number changes colour exactly where the ink crosses it.
                    val style = Theme.type.hero.copy(fontSize = 30.sp, lineHeight = 34.sp, letterSpacing = (-1).sp)
                    val words = "${(level.value * 100).toInt()}%"
                    val fade = Modifier.graphicsLayer { alpha = if (u.done) ((0.99f - level.value) / 0.08f).coerceIn(0f, 1f) else 1f }
                    if (problem == null) {
                        Box(fade.fillMaxSize(), Alignment.Center) { Label(words, style, c.ink) }
                        Box(fade.fillMaxSize().drawWithContent { clipPath(ink(size, level.value, -phase, 6.dp.toPx())) { this@drawWithContent.drawContent() } }, Alignment.Center) { Label(words, style, c.onPen) }
                    } else Label("!", style.copy(fontSize = 44.sp, lineHeight = 50.sp), c.ink)
                }
            }
            Spacer(Modifier.height(20.dp))
            AnimatedContent(
                if (u.done) 2 else if (problem != null) 1 else 0,
                transitionSpec = { fadeIn(tween(340, 80)) togetherWith fadeOut(tween(180)) using SizeTransform(clip = false) { _, _ -> tween(460, easing = Glide) } },
                label = "words",
            ) { step ->
                Column(melt().fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
                    val head = Theme.type.title.copy(fontSize = 22.sp, lineHeight = 27.sp)
                    Label(when (step) { 0 -> "Sharing ${u.paper.subject}"; 1 -> "Not shared yet"; else -> "Shared" }, head, align = TextAlign.Center, maxLines = 2)
                    Spacer(Modifier.height(8.dp))
                    val last = remember { arrayOf("") }
                    problem?.let { last[0] = it }
                    Label(when (step) { 0 -> u.paper.detail; 1 -> last[0]; else -> "Now in semester ${u.paper.sem}, under ${u.paper.subject}." }, Theme.type.body, c.muted, align = TextAlign.Center)
                    if (step == 1) {
                        Spacer(Modifier.height(18.dp))
                        Solid("Try again", Modifier.fillMaxWidth(), onClick = retry)
                        Box(Modifier.press(edit).fillMaxWidth().heightIn(min = 54.dp), Alignment.Center) { Label("Back to the details", Theme.type.strong, c.muted) }
                    }
                }
            }
        }
}
