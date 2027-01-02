package com.stacq.ptu.ui

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.stacq.ptu.StacqState
import com.stacq.ptu.data.Paper
import com.stacq.ptu.data.ago
import com.stacq.ptu.screens.Spinner
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.heading
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.stacq.ptu.glass.GlassIconButton
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import com.stacq.ptu.glass.GlassPane
import kotlinx.coroutines.delay

/** The curve phones use for pages: quick to leave, gentle to land. */
val Glide = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

/** What leaves shrinks back a little and what comes settles forward. */
@Composable
fun AnimatedVisibilityScope.melt(): Modifier {
    val gone by transition.animateFloat({ tween(if (targetState == EnterExitState.Visible) 420 else 220, easing = Glide) }, label = "melt") { if (it == EnterExitState.Visible) 0f else 1f }
    return Modifier.graphicsLayer {
        // No blur here: each strength of it is a new program for the graphics chip, which stutters the first time.
        scaleX = 1f - 0.04f * gone
        scaleY = scaleX
    }
}

/** A short message that comes and goes by itself. */
@Composable
fun Toast(text: String?, backdrop: Backdrop, modifier: Modifier = Modifier) =
    AnimatedVisibility(text != null, modifier.outset(SHADE), enter = fadeIn() + scaleIn(tween(340, easing = Glide), 0.92f), exit = fadeOut()) { Box(Modifier.padding(SHADE)) {
        var last by remember { mutableStateOf("") }
        text?.let { last = it }
        GlassPane(backdrop, radius = 22.dp) {
            Label(last, Theme.type.strong.copy(fontSize = 15.sp), modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, align = TextAlign.Center, maxLines = 3)
        }
    } }

/** Rises into place once, a beat after the item before it. */
fun Modifier.arrive(order: Int): Modifier = composed {
    var done by rememberSaveable { mutableStateOf(false) }
    val a = remember { Animatable(if (done) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!done) {
            delay(90L + order.coerceAtMost(9) * 45L)
            done = true
            a.animateTo(1f, spring(0.8f, 210f))
        }
    }
    fades {
        val t = a.value
        alpha = t.coerceIn(0f, 1f)
        translationY = 34.dp.toPx() * (1 - t)
        scaleX = 0.92f + 0.08f * t
        scaleY = scaleX
    }
}

@Composable
fun Avatar(size: Dp, state: StacqState, modifier: Modifier = Modifier) {
    val c = Theme.colors
    val photo by rememberPhoto(state.photo, state.files)
    Box(modifier.size(size).clip(CircleShape).background(c.pen), Alignment.Center) {
        Label(state.name.take(1).uppercase(), Theme.type.title.copy(fontSize = (size.value * 0.42f).sp), c.onPen)
        photo?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** The one loud button on a screen. */
@Composable
fun Solid(text: String, modifier: Modifier = Modifier, busy: Boolean = false, on: Boolean = true, onClick: () -> Unit) {
    val c = Theme.colors
    Row(
        modifier.press { if (!busy && on) onClick() }.clip(Capsule()).background(if (on) c.pen else c.sunken).heightIn(min = 54.dp).padding(horizontal = 26.dp),
        Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        if (busy) Spinner(c.onPen)
        Label(text, Theme.type.strong, if (on) c.onPen else c.muted)
    }
}

@Composable
fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, off: Color = Theme.colors.card, onClick: () -> Unit) {
    val c = Theme.colors
    val fill by animateColorAsState(if (on) c.pen else off, spring(1f, 500f), label = "chip")
    Box(
        modifier.press(onClick).clip(Capsule()).background(fill).heightIn(min = 40.dp).padding(horizontal = 16.dp).semantics { selected = on },
        Alignment.Center,
    ) { Label(text, Theme.type.strong.copy(fontSize = 14.5.sp), if (on) c.onPen else c.ink) }
}

/** A rounded group of rows, as in a phone's own settings. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedRectangle(26.dp)).background(Theme.colors.card), content = content)

@Composable
fun Line(start: Dp = 18.dp) = Box(Modifier.padding(start = start).fillMaxWidth().height(0.7.dp).background(Theme.colors.line))

/** The exam year; notes show a book. */
@Composable
fun Mark(p: Paper) = Box(Modifier.size(46.dp).clip(RoundedRectangle(14.dp)).background(Theme.colors.sunken), Alignment.Center) {
    if (p.year > 0) Label("${p.year}", Theme.type.strong.copy(fontSize = 13.sp, letterSpacing = (-0.2).sp))
    else Icon(Icons.book, Theme.colors.ink, 22.dp)
}

@Composable
fun PaperRow(p: Paper, saved: Boolean?, onSave: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier,
    title: String = p.subject, sub: String = "${p.detail}, ${ago(p.at)}",
) {
    val c = Theme.colors
    Row(modifier.fillMaxWidth().press(onOpen).padding(start = 14.dp, end = 4.dp, top = 11.dp, bottom = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Mark(p)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            if (title == p.subject) Name(title, p.course, Theme.type.strong, lines = 2) else Label(title, Theme.type.strong, maxLines = 2)
            Spacer(Modifier.height(2.dp))
            Label(sub, Theme.type.small, c.muted, maxLines = 2)
        }
        if (saved != null) Box(
            Modifier.size(48.dp).press(onSave).semantics { contentDescription = if (saved) "Remove ${p.subject} from saved" else "Save ${p.subject}" },
            Alignment.Center,
        ) { Icon(if (saved) Icons.savedOn else Icons.saved, if (saved) c.ink else c.muted, 21.dp) }
        else Spacer(Modifier.width(10.dp))
    }
}

/** A segmented switch with a sliding thumb. Below 0, nothing is picked yet. */
@Composable
fun Segments(options: List<String>, picked: Int, onSelect: (Int) -> Unit) {
    val c = Theme.colors
    val thumb = if (Theme.dark) Color(0xFF55555E) else Color.White
    val at by androidx.compose.animation.core.animateFloatAsState(picked.coerceAtLeast(0).toFloat(), spring(0.78f, 420f), label = "segment")
    val there by androidx.compose.animation.core.animateFloatAsState(if (picked < 0) 0f else 1f, tween(200), label = "chosen")
    Row(
        Modifier.fillMaxWidth().height(44.dp).clip(Capsule()).background(c.sunken).padding(4.dp).drawBehind {
            val w = this.size.width / options.size
            drawRoundRect(thumb, Offset(at * w, 0f), Size(w, this.size.height), CornerRadius(this.size.height / 2), alpha = there)
        }
    ) {
        options.forEachIndexed { i, text ->
            Box(Modifier.weight(1f).fillMaxSize().press { onSelect(i) }.semantics { selected = i == picked }, Alignment.Center) {
                Label(text, Theme.type.strong.copy(fontSize = 14.5.sp), if (i == picked) c.ink else c.muted, maxLines = 1)
            }
        }
    }
}

/**
 * A whole-screen page. The page scrolls under a glass button, dissolving as it
 * goes, and the large title hands over to a small one.
 */
@Composable
fun GlassPage(
    title: String, icon: ImageVector, label: String, close: () -> Unit,
    foot: (@Composable (Backdrop) -> Unit)? = null, scroll: ScrollState = rememberScrollState(), content: @Composable ColumnScope.() -> Unit,
) {
    val c = Theme.colors
    val back = rememberLayerBackdrop()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val low = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(Modifier.fillMaxSize().background(c.bg).imePadding()) {
        Box(Modifier.fillMaxSize().layerBackdrop(back).background(c.bg)) {
            Column(
                Modifier.fillMaxSize().verticalScroll(scroll).padding(start = 16.dp, end = 16.dp, top = top + 74.dp, bottom = low + if (foot != null) 110.dp else 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                    Label(title, Theme.type.large, modifier = Modifier.padding(start = 4.dp, bottom = 16.dp).semantics { heading() })
                    content()
                }
            }
            Box(Modifier.fillMaxWidth().height(top + 100.dp).graphicsLayer { alpha = (scroll.value / 40.dp.toPx()).coerceIn(0f, 1f) }.drawBehind {
                drawRect(Brush.verticalGradient(0f to c.bg, 0.66f to c.bg.copy(alpha = 0.96f), 1f to c.bg.copy(alpha = 0f)))
            })
            if (foot != null) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(low + 120.dp).drawBehind {
                drawRect(Brush.verticalGradient(0f to c.bg.copy(alpha = 0f), 0.5f to c.bg.copy(alpha = 0.88f), 1f to c.bg))
            })
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = top + 8.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(icon, label, close, back)
            Label(
                title, Theme.type.title, align = TextAlign.Center,
                modifier = Modifier.weight(1f).clearAndSetSemantics {}.graphicsLayer {
                    val t = ((scroll.value - 30.dp.toPx()) / 30.dp.toPx()).coerceIn(0f, 1f)
                    alpha = t
                    translationY = 10.dp.toPx() * (1 - t)
                },
            )
            Spacer(Modifier.width(48.dp))
        }
        if (foot != null) Box(Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = low + 14.dp)) { foot(back) }
    }
}

/** Stands in for something on its way. */
fun Modifier.pulse(shape: Shape): Modifier = composed {
    val a by rememberInfiniteTransition(label = "pulse").animateFloat(0.55f, 1f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "pulse")
    val fill = Theme.colors.sunken
    graphicsLayer { alpha = a }.clip(shape).background(fill)
}
