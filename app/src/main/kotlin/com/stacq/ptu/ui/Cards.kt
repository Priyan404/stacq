package com.stacq.ptu.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.stacq.ptu.data.Paper
import com.stacq.ptu.data.Thumbs
import kotlinx.coroutines.delay

val LocalThumbs = staticCompositionLocalOf<Thumbs> { error("no thumbs") }

private val shorter = mapOf("End semester" to "End sem", "Mid semester" to "Mid sem", "Model exam" to "Model")
fun short(type: String) = type.substringBefore(',').let { b -> (shorter[b] ?: b) + type.drop(b.length) }

/** The real first page, from its top. [art] is used for a file that is not shared yet. */
@Composable
fun FirstPage(p: Paper, modifier: Modifier, radius: Dp = 18.dp, art: ImageBitmap? = null) {
    val c = Theme.colors
    val thumbs = LocalThumbs.current
    var picture by remember(p.id) { mutableStateOf(art ?: thumbs.ready(p.id)) }
    var none by remember(p.id) { mutableStateOf(false) }
    val atOnce = remember(p.id) { picture != null }
    LaunchedEffect(p.id) {
        if (picture == null) {
            if (p.id.isNotEmpty()) picture = thumbs.of(p)
            none = picture == null
        }
        // Looked at for a moment, so it may be opened next.
        delay(1000)
        thumbs.ahead(p)
    }
    val shown by animateFloatAsState(if (picture != null) 1f else 0f, tween(if (atOnce) 0 else 380), label = "page")
    // White pages stay visible on white cards, and do not glare at night.
    val shade = if (Theme.dark) Color.Black.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.05f)
    val lift = LocalLift.current
    val spot = remember(p.id) { Lift.Spot(p.id) }
    DisposableEffect(spot) {
        lift.spots += spot
        onDispose { lift.spots -= spot }
    }
    Box(modifier.onPlaced { spot.at = it }.clip(RoundedRectangle(radius)), Alignment.Center) {
        if (shown < 1f) Box(Modifier.fillMaxSize().then(if (none) Modifier.background(c.sunken) else Modifier.pulse(RoundedRectangle(radius))), Alignment.Center) {
            if (none) Icon(if (p.note) Icons.book else Icons.paper, c.muted, 28.dp)
        }
        picture?.let {
            Image(
                it, null, Modifier.fillMaxSize().graphicsLayer { alpha = shown }.drawWithContent { drawContent(); drawRect(shade) },
                Alignment.TopCenter, ContentScale.Crop,
            )
        }
    }
}

@Composable
private fun Tag(text: String) = Box(Modifier.clip(Capsule()).background(Theme.colors.sunken).padding(horizontal = 10.dp, vertical = 5.dp)) {
    Label(text, Theme.type.small.copy(fontSize = 12.5.sp, lineHeight = 15.sp, fontWeight = Theme.type.strong.fontWeight), maxLines = 1)
}

/** Sits in the picture's corner as if the picture were cut around it. */
@Composable
private fun BoxScope.Corner(text: String) {
    val fill = Theme.colors.card
    Box(Modifier.align(Alignment.BottomEnd).drawBehind {
        val r = 13.dp.toPx()
        val (w, h) = size
        drawPath(Path().apply {
            moveTo(w + 1, -r)
            arcTo(Rect(w - 2 * r, -2 * r, w, 0f), 0f, 90f, false)
            lineTo(r, 0f)
            arcTo(Rect(0f, 0f, 2 * r, 2 * r), 270f, -90f, false)
            lineTo(0f, h - r)
            arcTo(Rect(-2 * r, h - 2 * r, 0f, h), 0f, 90f, false)
            lineTo(-r, h + 1)
            lineTo(w + 1, h + 1)
            close()
        }, fill)
    }.padding(start = 12.dp, end = 5.dp, top = 7.dp, bottom = 1.dp)) {
        Label(text, Theme.type.strong.copy(fontSize = 13.5.sp, lineHeight = 17.sp), maxLines = 1)
    }
}

/** A question paper, wide and low: its page with the exam in the corner, then subject and year on one line. With [fill] the page takes whatever height the words leave. */
@Composable
fun PaperCard(p: Paper, modifier: Modifier = Modifier, foot: String? = null, art: ImageBitmap? = null, fill: Boolean = false, onClick: () -> Unit) {
    val c = Theme.colors
    Column(modifier.press(onClick).clip(RoundedRectangle(28.dp)).background(c.card).padding(8.dp)) {
        Box(if (fill) Modifier.weight(1f) else Modifier) {
            FirstPage(p, if (fill) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(2.25f), 20.dp, art)
            Corner(short(p.type))
        }
        Row(Modifier.padding(start = 9.dp, end = 8.dp, top = 9.dp, bottom = if (foot == null) 7.dp else 0.dp), Arrangement.spacedBy(14.dp), Alignment.Bottom) {
            Label(p.subject, Theme.type.strong.copy(fontSize = 17.sp), modifier = Modifier.weight(1f), maxLines = if (fill) 2 else 1)
            Year(p.year)
        }
        if (foot != null) Label(foot, Theme.type.small, c.muted, Modifier.padding(start = 9.dp, end = 9.dp, top = 1.dp, bottom = 6.dp), maxLines = 1)
    }
}

@Composable
private fun Year(year: Int) = Label("$year", Theme.type.body.copy(fontSize = 15.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium), Theme.colors.muted, maxLines = 1)

/** The same paper at half the width, two to a row. */
@Composable
fun HalfCard(p: Paper, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = Theme.colors
    Column(modifier.press(onClick).clip(RoundedRectangle(25.dp)).background(c.card).padding(7.dp)) {
        Box {
            FirstPage(p, Modifier.fillMaxWidth().aspectRatio(1.42f), 18.dp)
            Corner(short(p.type))
        }
        Label(p.subject, Theme.type.strong.copy(fontSize = 15.5.sp), modifier = Modifier.padding(start = 7.dp, end = 7.dp, top = 8.dp), maxLines = 1)
        Row(Modifier.padding(start = 7.dp, end = 7.dp, top = 1.dp, bottom = 5.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Label("Sem ${p.sem}, ${p.by}", Theme.type.small, c.muted, Modifier.weight(1f), maxLines = 1)
            Year(p.year)
        }
    }
}

/** Study material, also wide: words on the left, its page filling the right half. */
@Composable
fun NoteCard(p: Paper, modifier: Modifier = Modifier, foot: String, art: ImageBitmap? = null, onClick: () -> Unit) {
    val c = Theme.colors
    Row(modifier.press(onClick).clip(RoundedRectangle(28.dp)).background(c.card).height((136 * LocalDensity.current.fontScale.coerceIn(1f, 1.6f)).dp).padding(8.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(start = 9.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.weight(1f, false)) { Tag(p.type) }
                if (p.part > 0) Tag("Unit ${p.part}")
            }
            Spacer(Modifier.weight(1f))
            Label(p.subject, Theme.type.strong.copy(fontSize = 18.sp, lineHeight = 21.sp), maxLines = 2)
            if (p.topic.isNotEmpty()) Label(p.topic, Theme.type.small.copy(fontWeight = FontWeight.Medium), c.ink.copy(alpha = 0.8f), Modifier.padding(top = 1.dp), maxLines = if (p.subject.length <= 14) 2 else 1)
            Label(foot, Theme.type.small, c.muted, Modifier.padding(top = if (p.topic.isEmpty()) 4.dp else 0.dp), maxLines = 1)
        }
        FirstPage(p, Modifier.weight(1.08f).fillMaxHeight(), 20.dp, art)
    }
}

/** A sliding row dissolves at both edges, on the side where there is more to see. */
fun Modifier.sideFade(row: LazyListState, wide: Dp = 24.dp): Modifier = composed {
    val left by animateFloatAsState(if (row.canScrollBackward) 1f else 0f, tween(260), label = "left")
    val right by animateFloatAsState(if (row.canScrollForward) 1f else 0f, tween(260), label = "right")
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val w = wide.toPx()
        if (left > 0f) drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 1 - left), Color.Black), 0f, w), size = Size(w, size.height), blendMode = BlendMode.DstIn)
        if (right > 0f) drawRect(
            Brush.horizontalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1 - right)), size.width - w, size.width), Offset(size.width - w, 0f), Size(w, size.height), blendMode = BlendMode.DstIn,
        )
    }
}
