package com.stacq.ptu.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

/** How many cards pass before the scene begins again, and how long each takes. */
private const val CARDS = 12
private const val EACH = 2100

/**
 * What a page shows while there is nothing on it. A stack of cards goes round without end: the front one slides away
 * and comes back at the end. With the search [sign] a lens looks them through; any other rides on the front card and nods at each.
 */
@Composable
fun Vacant(head: String, hint: String = "", sign: ImageVector = Icons.search, modifier: Modifier = Modifier, small: Boolean = false, act: String? = null, away: Boolean = false, go: () -> Unit = {}) {
    val c = Theme.colors
    // Black under glass would be a smudge, so the button goes while what it opened lies over it.
    val there by animateFloatAsState(if (away) 0f else 1f, tween(160), label = "act")
    Column(modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Scene(sign, if (small) 0.74f else 1f)
        Spacer(Modifier.height(if (small) 8.dp else 14.dp))
        Column(Modifier.widthIn(max = 420.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
            Label(head, if (small) Theme.type.strong else Theme.type.title.copy(fontSize = 22.sp, lineHeight = 27.sp), align = TextAlign.Center, maxLines = 3)
            if (hint.isNotEmpty()) Label(hint, if (small) Theme.type.small else Theme.type.body, c.ink.copy(alpha = 0.62f), Modifier.padding(top = if (small) 4.dp else 7.dp), TextAlign.Center)
        }
        if (act != null) {
            Spacer(Modifier.height(20.dp))
            Solid(act, Modifier.graphicsLayer { alpha = there }, onClick = go)
        }
    }
}

@Composable
private fun Scene(sign: ImageVector, large: Float) {
    val c = Theme.colors
    val dark = Theme.dark
    val at by rememberInfiniteTransition(label = "vacant").animateFloat(0f, CARDS.toFloat(), infiniteRepeatable(tween(CARDS * EACH, easing = LinearEasing)), label = "card")
    val mark = rememberVectorPainter(sign)
    val lens = sign === Icons.search
    val hole = remember { Path() }
    Box(Modifier.size(236.dp * large, 168.dp * large).clearAndSetSemantics {}.drawBehind {
        // Everything that moves is read here, so that only this is drawn again for a frame.
        scale(large, large, Offset.Zero) {
            val t = at
            val mid = Offset(118.dp.toPx(), 92.dp.toPx() + 2.5.dp.toPx() * wave(t / 2))
            val step = floor(t)
            // Each card rests, then goes.
            val go = Glide.transform(((t - step - 0.42f) / 0.58f).coerceIn(0f, 1f))
            stack(mid, go, step.toInt(), c, dark)
            if (lens) {
                // An eight lying on its side, a little slower than the cards.
                val eye = mid + Offset(34.dp.toPx() * wave(t / 3), 15.dp.toPx() * wave(t / 1.5f) - 2.dp.toPx())
                val r = 31.dp.toPx()
                hole.reset()
                hole.addOval(Rect(eye, r))
                // Its handle hangs to the lower right.
                val out = eye + Offset(r, r) * 0.7071f
                drawLine(c.ink, out + Offset(3.dp.toPx(), 3.dp.toPx()), out + Offset(19.dp.toPx(), 19.dp.toPx()), 8.5.dp.toPx(), StrokeCap.Round)
                clipPath(hole) {
                    drawRect(if (dark) Color(0xFF0B0B0D) else Color(0xFFF7F7F9))
                    scale(1.5f, 1.5f, eye) { stack(mid, go, step.toInt(), c, dark) }
                }
                drawCircle(c.ink, r, eye, style = Stroke(4.5.dp.toPx()))
                drawArc(Color.White.copy(alpha = if (dark) 0.35f else 0.85f), 200f, 62f, false, eye - Offset(r - 6.dp.toPx(), r - 6.dp.toPx()), Size(2 * r - 12.dp.toPx(), 2 * r - 12.dp.toPx()), style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round))
            } else {
                // It nods as the next card comes to the front.
                val nod = sin(go * PI.toFloat())
                val to = mid + Offset(58.dp.toPx(), 36.dp.toPx() + 2.dp.toPx() * wave(t / 2 + 0.25f))
                val r = 27.dp.toPx() * (1 + 0.1f * nod)
                drawCircle(if (dark) Color.Black else c.bg, r + 4.dp.toPx(), to)
                drawCircle(c.pen, r, to)
                val half = 13.dp.toPx()
                withTransform({
                    translate(to.x - half, to.y - half)
                    rotate(13f * sin(go * 2 * PI.toFloat()) * (1 - go), Offset(half, half * 0.15f))
                }) { with(mark) { draw(Size(26.dp.toPx(), 26.dp.toPx()), colorFilter = ColorFilter.tint(c.onPen)) } }
            }
        }
    })
}

/** Goes once from 0 up, down and back for each whole [x]. */
private fun wave(x: Float) = sin(x * 2 * PI.toFloat())

/** The cards from the last to the first. [go] is how far the front one has gone, and [n] how many went before it. */
private fun DrawScope.stack(mid: Offset, go: Float, n: Int, c: Colors, dark: Boolean) {
    val one = 1.dp.toPx()
    for (k in 3 downTo 0) {
        val deep = k - go
        val back = deep.coerceAtLeast(0f)
        val gone = (-deep).coerceAtLeast(0f)
        val seen = (if (deep > 2f) 3f - deep else 1f - gone * gone).coerceIn(0f, 1f)
        if (seen <= 0f) continue
        withTransform({
            translate(mid.x + 96 * one * gone, mid.y - 15 * one * back + 10 * one * gone)
            rotate(9f * gone, Offset.Zero)
            val s = 1f - 0.1f * back
            scale(s, s, Offset.Zero)
        }) { card((n + k) % 3, seen, back, c, dark) }
    }
}

/** One of the app's own cards without words, around the middle of the scene. */
private fun DrawScope.card(kind: Int, seen: Float, back: Float, c: Colors, dark: Boolean) {
    val w = 152.dp.toPx()
    val h = 92.dp.toPx()
    val round = CornerRadius(22.dp.toPx())
    val o = Offset(-w / 2, -h / 2)
    if (!dark) for (i in 1..4) i.dp.toPx().let { g -> drawRoundRect(Color.Black, o + Offset(-g, 2 * g - g), Size(w + 2 * g, h + 2 * g), CornerRadius(round.x + g), alpha = 0.014f * seen) }
    drawRoundRect(if (dark) Color(0xFF1E1E22) else Color.White, o, Size(w, h), round, alpha = seen)
    // Those behind lie in the shade of the first.
    if (back > 0f) drawRoundRect(if (dark) Color.Black else Color(0xFF0C0C0F), o, Size(w, h), round, alpha = seen * (if (dark) 0.3f else 0.045f) * back.coerceAtMost(2f))
    if (dark) drawRoundRect(Color.White, o, Size(w, h), round, alpha = 0.1f * seen, style = Stroke(1.dp.toPx()))
    val grey = if (dark) Color(0xFF34343A) else Color(0xFFE6E6EB)
    fun bar(x: Float, y: Float, wide: Float, high: Float, r: Float, a: Float = 1f) =
        drawRoundRect(grey, o + Offset(x.dp.toPx(), y.dp.toPx()), Size(wide.dp.toPx(), high.dp.toPx()), CornerRadius(r.dp.toPx()), alpha = seen * a)
    when (kind) {
        // A question paper, study material, and a file in a list.
        0 -> { bar(8f, 8f, 136f, 50f, 15f); bar(14f, 69f, 74f, 10f, 5f); bar(112f, 69f, 26f, 10f, 5f, 0.7f) }
        1 -> { bar(80f, 8f, 64f, 76f, 15f); bar(14f, 15f, 34f, 14f, 7f); bar(14f, 53f, 54f, 10f, 5f); bar(14f, 69f, 38f, 8f, 4f, 0.7f) }
        else -> { bar(14f, 16f, 42f, 60f, 13f); bar(68f, 25f, 68f, 10f, 5f); bar(68f, 43f, 50f, 8f, 4f, 0.7f); bar(68f, 58f, 34f, 8f, 4f, 0.7f) }
    }
}
