package com.stacq.ptu.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule
import androidx.compose.foundation.shape.RoundedCornerShape
import com.stacq.ptu.StacqState
import com.stacq.ptu.data.EVERYONE
import com.stacq.ptu.data.Paper
import com.stacq.ptu.data.brief
import com.stacq.ptu.data.noteTypes
import com.stacq.ptu.data.paperTypes
import com.stacq.ptu.glass.GlassButton
import com.stacq.ptu.glass.GlassIconButton
import com.stacq.ptu.glass.GlassPane
import com.stacq.ptu.ui.*
import kotlin.math.roundToInt

/** Between the row of the heading and the search bar under it. */
private val DROP = 58.dp
private val ROUND = 48.dp
private val EDGE = 16.dp

private enum class Face { Sift, Count, Close }

/**
 * The profile and the three dots stay where they are on every page. Leaving home, the
 * semester between them becomes the heading, the search button comes down and
 * widens, and the filter slips out from behind its end.
 */
@Composable
fun Head(
    state: StacqState, tab: Int, sem: Int, fresh: Boolean, back: Backdrop, text: String, type: (String) -> Unit, on: Int, some: Boolean, hidden: () -> Boolean,
    profile: () -> Unit, semesters: () -> Unit, search: () -> Unit, more: () -> Unit, sift: () -> Unit,
) {
    val c = Theme.colors
    val home = tab == 0
    val name = listOf("", "Papers", "Notes", "Saved")[tab]
    val way by animateFloatAsState(if (home) 0f else 1f, tween(480, easing = Glide), label = "way")
    val keys = LocalFocusManager.current
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val seeking = !home && (focused || text.isNotEmpty())
    val stop = {
        keys.clearFocus()
        if (text.isNotEmpty()) type("")
    }
    BackHandler(seeking) { stop() }
    LaunchedEffect(tab) { keys.clearFocus() }
    // With nothing to filter, the bar has the whole width.
    val side by animateFloatAsState(if (some || seeking) 1f else 0f, tween(380, easing = Glide), label = "side")

    BoxWithConstraints(Modifier.statusBarsPadding().padding(top = 8.dp).fillMaxWidth().height(DROP + ROUND).arrive(0)) {
        Row(Modifier.padding(horizontal = EDGE).fillMaxWidth().height(ROUND), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Box(Modifier.size(ROUND).press(profile).semantics(mergeDescendants = true) { contentDescription = "Your profile" }, Alignment.Center) { Avatar(42.dp, state) }
            Box(Modifier.weight(1f).height(ROUND), Alignment.CenterStart) {
                val leaving by remember { derivedStateOf { way > 0.42f } }
                if (!leaving) GlassButton(semesters, back, Modifier.fades { alpha = (1 - way * 2.6f).coerceIn(0f, 1f) }.semantics { contentDescription = "Semester $sem, change" }, padding = 17.dp, enabled = home) {
                    Label("Sem $sem", Theme.type.strong)
                    Icon(Icons.down, c.ink, 15.dp)
                }
                AnimatedContent(
                    name, transitionSpec = { fadeIn(tween(300, 130)) togetherWith fadeOut(tween(150)) using SizeTransform(false) { _, _ -> tween(0) } },
                    contentAlignment = Alignment.CenterStart, label = "name",
                ) { n -> if (n.isNotEmpty()) Label(n, Theme.type.large.copy(fontSize = 28.sp, lineHeight = 34.sp), modifier = Modifier.padding(start = 3.dp).semantics { heading() }, maxLines = 1) }
            }
            Box {
                GlassIconButton(Icons.more, if (fresh) "More, new notifications" else "More", more, back)
                // On the rim, clear of the three dots, and outside the glass, which would cut it off.
                androidx.compose.animation.AnimatedVisibility(fresh, Modifier.align(Alignment.TopEnd), fadeIn(tween(260)) + scaleIn(tween(320, easing = Glide)), fadeOut(tween(180)) + scaleOut(tween(220))) {
                    Box(Modifier.size(15.dp).background(c.bg, CircleShape).padding(2.dp).background(c.ink, CircleShape))
                }
            }
        }

        // Under the bar until it has room beside it; set out first, so the bar covers it.
        val rested by remember { derivedStateOf { way == 0f } }
        val face = if (seeking) Face.Close else if (on > 0) Face.Count else Face.Sift
        if (!home || !rested) GlassButton(
            { if (face == Face.Close) stop() else { keys.clearFocus(); sift() } }, back,
            Modifier.layout { m, size ->
                val r = ROUND.roundToPx()
                val p = m.measure(Constraints.fixed(r, r))
                val out = ((way - 0.3f) / 0.7f).coerceIn(0f, 1f) * side
                layout(r, r) { p.place((size.maxWidth - EDGE.toPx() - r - DROP.toPx() * (1 - out)).roundToInt(), (DROP.toPx() * way).roundToInt()) }
            }.fades { alpha = if (hidden()) 0f else ((way - 0.25f) * 5).coerceIn(0f, 1f) * side }.semantics(mergeDescendants = true) {
                contentDescription = when (face) {
                    Face.Close -> "Close search"
                    Face.Count -> "Filter, $on on"
                    Face.Sift -> "Filter"
                }
            },
            padding = 0.dp, enabled = !home && (some || seeking),
        ) {
            AnimatedContent(face, transitionSpec = { (fadeIn(tween(240, 70)) + scaleIn(tween(360, 40, Glide), 0.6f)) togetherWith (fadeOut(tween(140)) + scaleOut(tween(200), 0.6f)) }, label = "face") { Looks(it, on) }
        }

        val full = maxWidth - EDGE * 2 - if (some || seeking) DROP else 0.dp
        GlassButton(
            { if (home) search() else focus.requestFocus() }, back,
            Modifier.layout { m, size ->
                val r = ROUND.toPx()
                val gap = DROP.toPx()
                val w = lerp(r, size.maxWidth - 2 * EDGE.toPx() - gap * if (home) 1f else side, way).roundToInt()
                val p = m.measure(Constraints.fixed(w, r.roundToInt()))
                layout(w, p.height) { p.place(lerp(size.maxWidth - EDGE.toPx() - gap - r, EDGE.toPx(), way).roundToInt(), (gap * way).roundToInt()) }
            }.semantics { if (home) contentDescription = "Search" },
            padding = 0.dp,
        ) {
            Box(Modifier.fillMaxSize().clip(Capsule())) {
                // Set out at its final width from the start, so the words stand still while the glass opens around them.
                Row(Modifier.fillMaxHeight().wrapContentWidth(Alignment.Start, true).width(full).padding(start = 13.dp, end = 16.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
                    Icon(Icons.search, c.ink, 22.dp)
                    if (!home) Box(Modifier.weight(1f).fillMaxHeight().graphicsLayer { alpha = ((way - 0.4f) / 0.6f).coerceIn(0f, 1f) }, Alignment.CenterStart) {
                        if (text.isEmpty()) Label("Search ${name.lowercase()}", color = c.muted, maxLines = 1)
                        BasicTextField(
                            text, type, Modifier.fillMaxSize().focusRequester(focus).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = "Search ${name.lowercase()}" },
                            textStyle = Theme.type.body.copy(color = c.ink), singleLine = true, cursorBrush = SolidColor(c.ink),
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keys.clearFocus() }),
                            decorationBox = { Box(Modifier.fillMaxSize(), Alignment.CenterStart) { it() } },
                        )
                    }
                }
            }
        }

    }
}

/** The same search bar and filter under the heading of a page that opens above the others. */
@Composable
fun Seek(name: String, back: Backdrop, text: String, type: (String) -> Unit, on: Int, some: Boolean, hidden: () -> Boolean, close: () -> Unit, sift: () -> Unit) {
    val c = Theme.colors
    val keys = LocalFocusManager.current
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val seeking = focused || text.isNotEmpty()
    val stop = {
        keys.clearFocus()
        if (text.isNotEmpty()) type("")
    }
    BackHandler(seeking) { stop() }
    val side by animateFloatAsState(if (some || seeking) 1f else 0f, tween(380, easing = Glide), label = "side")
    Column(Modifier.statusBarsPadding().padding(start = EDGE, end = EDGE, top = 8.dp).fillMaxWidth(), Arrangement.spacedBy(DROP - ROUND)) {
        Row(Modifier.fillMaxWidth().height(ROUND), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
            GlassIconButton(Icons.back, "Back", close, back)
            Label(name, Theme.type.large.copy(fontSize = 28.sp, lineHeight = 34.sp), modifier = Modifier.semantics { heading() }, maxLines = 1)
        }
        Box(Modifier.fillMaxWidth().height(ROUND)) {
            val face = if (seeking) Face.Close else if (on > 0) Face.Count else Face.Sift
            // Set out first, so the bar covers it until it has room beside it.
            GlassButton(
                { if (face == Face.Close) stop() else { keys.clearFocus(); sift() } }, back,
                Modifier.align(Alignment.CenterEnd).size(ROUND).fades { alpha = if (hidden()) 0f else side }.semantics(mergeDescendants = true) {
                    contentDescription = if (face == Face.Close) "Close search" else if (face == Face.Count) "Filter, $on on" else "Filter"
                },
                padding = 0.dp, enabled = some || seeking,
            ) {
                AnimatedContent(face, transitionSpec = { (fadeIn(tween(240, 70)) + scaleIn(tween(360, 40, Glide), 0.6f)) togetherWith (fadeOut(tween(140)) + scaleOut(tween(200), 0.6f)) }, label = "face") { Looks(it, on) }
            }
            GlassButton({ focus.requestFocus() }, back, Modifier.layout { m, size ->
                val w = (size.maxWidth - DROP.toPx() * side).roundToInt()
                val p = m.measure(Constraints.fixed(w, ROUND.roundToPx()))
                layout(w, p.height) { p.place(0, 0) }
            }, padding = 0.dp) {
                Row(Modifier.fillMaxSize().padding(start = 13.dp, end = 16.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
                    Icon(Icons.search, c.ink, 22.dp)
                    Box(Modifier.weight(1f).fillMaxHeight(), Alignment.CenterStart) {
                        if (text.isEmpty()) Label("Search ${name.lowercase()}", color = c.muted, maxLines = 1)
                        BasicTextField(
                            text, type, Modifier.fillMaxSize().focusRequester(focus).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = "Search ${name.lowercase()}" },
                            textStyle = Theme.type.body.copy(color = c.ink), singleLine = true, cursorBrush = SolidColor(c.ink),
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keys.clearFocus() }),
                            decorationBox = { Box(Modifier.fillMaxSize(), Alignment.CenterStart) { it() } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Looks(face: Face, on: Int) {
    val c = Theme.colors
    // Keeps its number while it fades away.
    val last = remember { intArrayOf(on) }
    if (on > 0) last[0] = on
    Box(Modifier.size(ROUND).then(if (face == Face.Count) Modifier.clip(CircleShape).background(c.pen) else Modifier), Alignment.Center) {
        when (face) {
            Face.Sift -> Icon(Icons.filter, c.ink, 22.dp)
            Face.Count -> Label("${last[0]}", Theme.type.strong.copy(fontSize = 17.sp), c.onPen)
            Face.Close -> Icon(Icons.close, c.ink, 18.dp)
        }
    }
}

/** What to keep of a page. An empty group keeps everything. */
data class Filter(val types: Set<String> = emptySet(), val sems: Set<Int> = emptySet(), val years: Set<Int> = emptySet(), val courses: Set<String> = emptySet(), val kinds: Set<String> = emptySet()) {
    val count get() = kinds.size + types.size + sems.size + years.size + courses.size
    fun fits(p: Paper) = (kinds.isEmpty() || p.kind in kinds) && (types.isEmpty() || p.base in types) && (sems.isEmpty() || p.sem in sems) && (years.isEmpty() || p.year in years) &&
        // Something shared for every course is in each of them.
        (courses.isEmpty() || p.course in courses || p.course == EVERYONE)
}

private val Paper.kind get() = if (note) "Notes" else "Papers"

private enum class Sort { Kind, Semester, Type, Year, Course }

private val PANEL = 228.dp

/** The filter button itself, grown into a small pane. [grown] runs from the button at 0 to the pane at 1. */
@Composable
fun Sift(all: List<Paper>, now: Filter, back: Backdrop, grown: () -> Float, set: (Filter) -> Unit) {
    val c = Theme.colors
    var sort by remember { mutableStateOf<Sort?>(null) }
    BackHandler(sort != null) { sort = null }
    // A layer of its own, as large as the page: without it every step of the growth has the whole page drawn again.
    Box(Modifier.fillMaxSize().graphicsLayer {}.statusBarsPadding().padding(top = 8.dp), Alignment.TopEnd) {
        GlassPane(
            back, Modifier.offset { androidx.compose.ui.unit.IntOffset(-EDGE.roundToPx(), DROP.roundToPx()) }.pointerInput(Unit) { detectTapGestures {} }, ROUND / 2, depth = 16.dp,
        ) {
            Box(Modifier.clip(RoundedCornerShape(ROUND / 2)).layout { m, _ ->
                val w = PANEL.roundToPx()
                val r = ROUND.roundToPx()
                val p = m.measure(Constraints(minWidth = w, maxWidth = w))
                val t = grown()
                val x = lerp(r.toFloat(), w.toFloat(), t).roundToInt()
                layout(x, lerp(r.toFloat(), p.height.toFloat(), t).roundToInt()) {
                    // The rows grow with the glass, so none is ever cut off.
                    p.placeWithLayer(x - w, 0) {
                        alpha = ((t - 0.15f) / 0.5f).coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin(1f, 0f)
                        // As one picture: letters are slow to draw at a new size for every frame.
                        compositingStrategy = CompositingStrategy.Offscreen
                        scaleX = x / w.toFloat()
                        scaleY = scaleX
                    }
                }
            }) {
                AnimatedContent(
                    sort,
                    transitionSpec = {
                        fadeIn(tween(260, 90)) togetherWith fadeOut(tween(130)) using SizeTransform { _, _ -> tween(380, easing = Glide) }
                    },
                    contentAlignment = Alignment.TopCenter, label = "sort",
                ) { s ->
                    Column(Modifier.fillMaxWidth().padding(6.dp)) {
                        if (s == null) {
                            if (all.isEmpty()) Label("Nothing to filter yet.", Theme.type.body.copy(fontSize = 15.sp), c.ink.copy(alpha = 0.6f), Modifier.padding(horizontal = 12.dp, vertical = 14.dp))
                            Sort.entries.forEach { o ->
                                val chosen = now.of(o)
                                if (all.offers(o).isNotEmpty()) Choice(o.name, { sort = o }, wide = false) {
                                    Label(chosen.firstOrNull()?.let(::brief) ?: "All", Theme.type.body.copy(fontSize = 15.sp), if (chosen.isEmpty()) c.ink.copy(alpha = 0.55f) else c.ink, Modifier.weight(1f), TextAlign.End, 1)
                                    Icon(Icons.next, c.ink.copy(alpha = 0.55f), 14.dp)
                                }
                            }
                            AnimatedVisibility(now.count > 0, enter = expandVertically(tween(320, easing = Glide)) + fadeIn(tween(260, 60)), exit = shrinkVertically(tween(280, easing = Glide)) + fadeOut(tween(120))) {
                                Box(Modifier.padding(4.dp).fillMaxWidth().press { set(Filter()) }.clip(Capsule()).background(c.ink.copy(alpha = 0.08f)).height(42.dp), Alignment.Center) { Label("Clear", Theme.type.strong) }
                            }
                        } else {
                            Row(Modifier.fillMaxWidth().press { sort = null }.heightIn(min = 46.dp).padding(horizontal = 8.dp).semantics { contentDescription = "${s.name}, back" }, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                                Icon(Icons.back, c.ink, 17.dp)
                                Label(s.name, Theme.type.strong)
                            }
                            fun pick(o: String?) {
                                set(now.with(s, o))
                                sort = null
                            }
                            val chosen = now.of(s)
                            val tall = (LocalConfiguration.current.screenHeightDp * 0.42f).dp
                            Column(Modifier.heightIn(max = tall).verticalScroll(rememberScrollState())) {
                                Choice("All", { pick(null) }, chosen.isEmpty()) { if (chosen.isEmpty()) Icon(Icons.check, c.ink, 17.dp) }
                                if (s == Sort.Semester) all.offers(s).chunked(4).forEach { line ->
                                    Row(Modifier.padding(horizontal = 5.dp, vertical = 4.dp), Arrangement.spacedBy(9.dp)) {
                                        line.forEach { o ->
                                            val on = o in chosen
                                            Box(Modifier.size(44.dp).press { pick(o) }.clip(CircleShape).background(if (on) c.pen else c.ink.copy(alpha = 0.08f)).semantics { selected = on; contentDescription = "Semester $o" }, Alignment.Center) {
                                                Label(o, Theme.type.strong, if (on) c.onPen else c.ink)
                                            }
                                        }
                                    }
                                } else all.offers(s).forEach { o -> Choice(brief(o), { pick(o) }, o in chosen) { if (o in chosen) Icon(Icons.check, c.ink, 17.dp) } }
                            }
                        }
                    }
                }
            }
            // What the button showed, giving way to the pane.
            Box(Modifier.align(Alignment.TopEnd).graphicsLayer { alpha = (1 - grown() * 4).coerceIn(0f, 1f) }) { Looks(if (now.count > 0) Face.Count else Face.Sift, now.count) }
        }
    }
}

@Composable
private fun Choice(name: String, onClick: () -> Unit, on: Boolean = false, wide: Boolean = true, end: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().press(onClick).heightIn(min = 46.dp).padding(horizontal = 12.dp, vertical = 6.dp).semantics { selected = on }, Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
        Label(name, Theme.type.strong, maxLines = 3, modifier = if (wide) Modifier.weight(1f) else Modifier)
        end()
    }

/** Only what is really there to be found. */
private fun List<Paper>.offers(s: Sort): List<String> = when (s) {
    // Only the saved page holds both.
    Sort.Kind -> map { it.kind }.distinct().sortedDescending().takeIf { it.size > 1 }.orEmpty()
    Sort.Semester -> map { it.sem }.distinct().sorted().map { "$it" }
    Sort.Type -> (paperTypes + noteTypes).filter { t -> any { it.base == t } }
    Sort.Year -> map { it.year }.filter { it > 0 }.distinct().sortedDescending().map { "$it" }
    Sort.Course -> map { it.course }.filter { it != EVERYONE }.distinct().sorted()
}

private fun Filter.of(s: Sort): List<String> = when (s) {
    Sort.Kind -> kinds.toList()
    Sort.Semester -> sems.map { "$it" }
    Sort.Type -> types.toList()
    Sort.Year -> years.map { "$it" }
    Sort.Course -> courses.toList()
}

private fun Filter.with(s: Sort, o: String?): Filter = when (s) {
    Sort.Kind -> copy(kinds = setOfNotNull(o))
    Sort.Semester -> copy(sems = setOfNotNull(o?.toInt()))
    Sort.Type -> copy(types = setOfNotNull(o))
    Sort.Year -> copy(years = setOfNotNull(o?.toInt()))
    Sort.Course -> copy(courses = setOfNotNull(o))
}
