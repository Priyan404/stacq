package com.stacq.ptu.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.stacq.ptu.StacqState
import com.stacq.ptu.data.EVERYONE
import com.stacq.ptu.data.Library
import com.stacq.ptu.data.Paper
import com.stacq.ptu.data.Problem
import com.stacq.ptu.data.Seat
import com.stacq.ptu.data.brief
import com.stacq.ptu.data.examYears
import com.stacq.ptu.data.examined
import com.stacq.ptu.data.official
import com.stacq.ptu.data.root
import com.stacq.ptu.data.sought
import com.stacq.ptu.data.subjects
import com.stacq.ptu.glass.GlassPane
import com.stacq.ptu.glass.rememberStill
import com.stacq.ptu.ui.FirstPage
import com.stacq.ptu.ui.Glide
import com.stacq.ptu.ui.Icon
import com.stacq.ptu.ui.Icons
import com.stacq.ptu.ui.Label
import com.stacq.ptu.ui.SHADE
import com.stacq.ptu.ui.Solid
import com.stacq.ptu.ui.Theme
import com.stacq.ptu.ui.Vacant
import com.stacq.ptu.ui.outset
import com.stacq.ptu.ui.press
import kotlinx.coroutines.launch

/** What somebody looked for in vain: the words, and whether they were among the notes. */
class Missed(val words: String, val note: Boolean)

/** A search that found nothing. With [ask] it goes on from here instead of ending. */
@Composable
fun Lost(typed: String, sifted: Boolean, where: String, modifier: Modifier = Modifier, note: Boolean = false, away: Boolean = false, ask: ((Missed) -> Unit)? = null) {
    val words = typed.trim()
    Vacant(
        if (words.isEmpty()) "Nothing fits this filter" else "Nothing for “$words”",
        if (words.isEmpty()) "Take something out of the filter to see more." else if (sifted) "The filter is on as well. Try it without, or ask for it." else if (ask != null) "Nobody has shared this yet. Ask for it, and everyone in $where can see that you need it." else "Try another word, or fewer of them.",
        modifier = modifier, act = if (ask != null && words.isNotEmpty()) (if (note) "Ask for these notes" else "Ask for this paper") else null, away = away,
    ) { ask?.invoke(Missed(words, note)) }
}

/** The pane for asking, over the page where nothing was found. [page] is that page. */
@Composable
fun Asker(missed: Missed?, state: StacqState, library: Library, page: LayerBackdrop, close: () -> Unit, done: (String) -> Unit) {
    val focus = LocalFocusManager.current
    BackHandler(missed != null, close)
    LaunchedEffect(missed) { if (missed != null) focus.clearFocus() }
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(missed != null, enter = fadeIn(tween(220)), exit = fadeOut(tween(200))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (Theme.dark) 0.5f else 0.16f)).clickable(null, null, onClickLabel = "Close", onClick = close))
        }
        AnimatedVisibility(
            missed != null, Modifier.align(Alignment.BottomCenter).imePadding().navigationBarsPadding().padding(10.dp).widthIn(max = 480.dp).outset(SHADE),
            enter = fadeIn(tween(260)) + slideInVertically(tween(480, easing = Glide)) { it / 3 }, exit = fadeOut(tween(180)) + slideOutVertically(tween(300, easing = Glide)) { it / 3 },
        ) {
            // What was asked stays while the pane goes.
            val held = remember { arrayOf(missed) }
            missed?.let { held[0] = it }
            Box(Modifier.padding(SHADE).pointerInput(Unit) { detectTapGestures { focus.clearFocus() } }) { held[0]?.let { Form(it, state, library, rememberStill(page), close, done) } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Form(missed: Missed, state: StacqState, library: Library, backdrop: Backdrop, close: () -> Unit, done: (String) -> Unit) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val course = state.course
    val soft = c.ink.copy(alpha = 0.68f)
    val listed = state.office?.lists?.get(course).orEmpty()
    val first = remember { sought(missed.words, course, state.sem, listed) }
    var text by remember { mutableStateOf(first.words) }
    val now = remember(text) { if (text == first.words) first else sought(text, course, state.sem, listed) }
    val own = remember(listed) { official(course, listed).filter { it.first == state.sem }.map { Seat(it.third, it.second, it.first) } }
    // With nothing recognised, the subjects of this semester are the likeliest.
    val offers = now.subjects.ifEmpty { own }
    var picked by remember { mutableStateOf(first.subjects.firstOrNull()) }
    LaunchedEffect(now) { if (now.subjects.isNotEmpty() && picked !in now.subjects) picked = now.subjects.first() else if (now.subjects.isEmpty() && picked !in own) picked = null }
    var note by remember { mutableStateOf(missed.note || first.note) }
    val pool = library.everyone().orEmpty()
    val years = remember(picked, pool) {
        picked?.let { s ->
            val span = examined(course, s.sem, s.name, s.code)
            val has = pool.filter { !it.note && (it.course == course || it.course == EVERYONE) && root(it.subject, course) == root(s.name, course) }.map { it.year }.toSet()
            (examYears(s.sem, emptyList()) + listOf(first.year).filter { it > 0 }).distinct().filter { it in span && it !in has }.sortedDescending()
        }.orEmpty()
    }
    var year by remember { mutableIntStateOf(first.year) }
    LaunchedEffect(years) { if (year !in years) year = years.firstOrNull() ?: 0 }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val subject = picked?.let { s -> remember(s) { subjects(emptyList(), listOf(Triple(s.sem, s.code, s.name))).first() } }
    val asked = subject != null && state.office?.mine.orEmpty().any { it.key == subject.key && it.sem == subject.sem && it.year == if (note) 0 else year }

    GlassPane(backdrop, Modifier.fillMaxWidth(), 35.dp) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 10.dp)) {
            Label(if (note) "Ask for notes" else "Ask for a paper", Theme.type.title.copy(fontSize = 23.sp, lineHeight = 28.sp), modifier = Modifier.semantics { heading() })
            Label("Everyone in ${brief(course)} sees what is missing, and you are told when it comes.", Theme.type.small, soft, Modifier.padding(top = 3.dp, bottom = 14.dp))
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                val focus = LocalFocusManager.current
                Box(Modifier.fillMaxWidth().clip(RoundedRectangle(20.dp)).background(c.ink.copy(alpha = 0.07f)).height(52.dp).padding(horizontal = 16.dp), Alignment.CenterStart) {
                    if (text.isEmpty()) Label("Subject name or code", color = soft, maxLines = 1)
                    BasicTextField(
                        text, { text = it.take(60) }, Modifier.fillMaxWidth().semantics { contentDescription = "Subject name or code" }, textStyle = Theme.type.body.copy(color = c.ink), singleLine = true, cursorBrush = SolidColor(c.ink),
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    )
                }
                if (now.subjects.isEmpty()) Label(if (text.isBlank()) "Your semester" else "No subject in ${brief(course)} sounds like that. Pick one from your semester.", Theme.type.small, soft, Modifier.padding(start = 2.dp, top = 12.dp))
                FlowRow(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { offers.forEach { s -> Pick(s.name, s == picked) { picked = s; focus.clearFocus() } } }
                Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(8.dp)) {
                    Pick("Question paper", !note, Modifier.weight(1f)) { note = false }
                    Pick("Notes", note, Modifier.weight(1f)) { note = true }
                }
                AnimatedVisibility(!note && years.isNotEmpty(), enter = expandVertically(tween(340, easing = Glide)) + fadeIn(tween(240, 60)), exit = shrinkVertically(tween(300, easing = Glide)) + fadeOut(tween(140))) {
                    FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { years.forEach { y -> Pick("$y", y == year, Modifier.weight(1f), 8.dp) { year = y } } }
                }
                if (!note && picked != null && years.isEmpty()) Label("The papers of the last five exams are all on Stacq. Look under ${picked?.name}.", Theme.type.small, soft, Modifier.padding(start = 2.dp, top = 12.dp))
                problem?.let { Label(it, Theme.type.small, c.red, Modifier.padding(start = 2.dp, top = 12.dp)) }
            }
            Solid(if (asked) "You asked for this" else "Ask everyone", Modifier.padding(top = 18.dp).fillMaxWidth(), busy, subject != null && !asked && (note || year > 0)) {
                busy = true
                problem = null
                scope.launch {
                    try {
                        state.office?.ask(course, subject!!, if (note) 0 else year) ?: throw Problem("You are signed out. Sign in and try again.")
                        done("Asked. Stacq tells you when it is here.")
                    } catch (e: Problem) {
                        problem = e.message
                    }
                    busy = false
                }
            }
            Box(Modifier.align(Alignment.CenterHorizontally).press(close).heightIn(min = 48.dp).padding(horizontal = 24.dp), Alignment.Center) { Label("Not now", Theme.type.strong, soft) }
        }
    }
}

@Composable
private fun Pick(text: String, on: Boolean, modifier: Modifier = Modifier, side: Dp = 16.dp, onClick: () -> Unit) {
    val c = Theme.colors
    val fill by animateColorAsState(if (on) c.pen else c.ink.copy(alpha = 0.07f), tween(200), label = "pick")
    val ink by animateColorAsState(if (on) c.onPen else c.ink, tween(200), label = "pick ink")
    Box(modifier.press(onClick).clip(Capsule()).background(fill).heightIn(min = 42.dp).padding(horizontal = side, vertical = 8.dp).semantics { selected = on }, Alignment.Center) {
        Label(text, Theme.type.strong.copy(fontSize = 15.sp, lineHeight = 19.sp), ink, maxLines = 2, align = TextAlign.Center)
    }
}

/** Somebody shared what this student had asked for. */
@Composable
fun Came(papers: List<Paper>, backdrop: Backdrop, open: (Paper) -> Unit, later: () -> Unit) {
    val c = Theme.colors
    val soft = c.ink.copy(alpha = 0.68f)
    val p = papers.firstOrNull() ?: return
    val land = remember { Animatable(0f) }
    LaunchedEffect(Unit) { land.animateTo(1f, tween(820, 200, Glide)) }
    GlassPane(backdrop, Modifier.fillMaxWidth(), 35.dp) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // The first page itself comes down onto the pane, and is marked as done.
            Box(Modifier.size(204.dp, 138.dp).press { open(p) }.semantics { contentDescription = "Open ${p.subject}" }) {
                Box(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, bottom = 12.dp).graphicsLayer {
                    translationY = -46.dp.toPx() * (1 - land.value)
                    rotationZ = -5f * (1 - land.value)
                    alpha = (land.value * 1.8f).coerceAtMost(1f)
                    shadowElevation = 14.dp.toPx()
                    shape = RoundedRectangle(24.dp)
                    clip = true
                }.background(c.card).padding(6.dp)) { FirstPage(p, Modifier.fillMaxSize(), 18.dp) }
                Box(Modifier.align(Alignment.BottomCenter).graphicsLayer {
                    val t = ((land.value - 0.72f) / 0.28f).coerceIn(0f, 1f)
                    scaleX = 0.5f + 0.5f * t
                    scaleY = scaleX
                    alpha = t
                }.size(40.dp).clip(Capsule()).background(c.pen), Alignment.Center) { Icon(Icons.check, c.onPen, 21.dp) }
            }
            Spacer(Modifier.height(16.dp))
            Label(if (papers.size == 1) "Your request is here" else "Your requests are here", Theme.type.title.copy(fontSize = 23.sp, lineHeight = 28.sp), modifier = Modifier.semantics { heading() }, align = TextAlign.Center)
            Label("${p.subject}, ${p.detail}", Theme.type.body, modifier = Modifier.padding(top = 6.dp), align = TextAlign.Center, maxLines = 3)
            Label("Shared by ${p.by}", Theme.type.small, soft, Modifier.padding(top = 2.dp, bottom = 18.dp), TextAlign.Center)
            if (papers.size > 1) Column(Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(RoundedRectangle(24.dp)).background(c.ink.copy(alpha = 0.06f)).heightIn(max = 190.dp).verticalScroll(rememberScrollState())) {
                papers.drop(1).take(20).forEach { q ->
                    Row(Modifier.fillMaxWidth().press { open(q) }.heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Label(q.subject, Theme.type.strong, maxLines = 1)
                            Label("${q.detail}, by ${q.by}", Theme.type.small, soft, maxLines = 1)
                        }
                        Icon(Icons.next, soft, 16.dp)
                    }
                }
            }
            Solid(if (papers.size == 1) "Open it" else "Open the first", Modifier.fillMaxWidth()) { open(p) }
            Box(Modifier.press(later).heightIn(min = 50.dp).padding(horizontal = 24.dp), Alignment.Center) { Label("Later", Theme.type.strong, soft) }
        }
    }
}

/** How many students read what this one shared. The number counts up when it is first seen. */
@Composable
fun Readers(students: Int, most: Pair<Paper, Int>?, modifier: Modifier = Modifier, open: (Paper) -> Unit) {
    val c = Theme.colors
    val up = remember { Animatable(0f) }
    LaunchedEffect(students) { up.animateTo(students.toFloat(), tween(900, 120, Glide)) }
    Column(modifier.fillMaxWidth().clip(RoundedRectangle(30.dp)).background(c.card).padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = if (most == null) 18.dp else 8.dp)) {
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = plural(students, "student") + " opened what you shared" }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Label("${up.value.toInt().coerceAtLeast(if (students > 0) 1 else 0)}", Theme.type.hero.copy(fontSize = 54.sp, lineHeight = 58.sp, letterSpacing = (-2.4).sp, fontFeatureSettings = "tnum"))
            Column(Modifier.weight(1f)) {
                Label(if (students == 1) "student opened" else "students opened", Theme.type.strong)
                Label("what you shared", Theme.type.strong)
            }
            Box(Modifier.size(44.dp).clip(Capsule()).background(c.sunken), Alignment.Center) { Icon(Icons.eye, c.ink, 22.dp) }
        }
        if (most != null) {
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(0.7.dp).background(c.line))
            Row(Modifier.fillMaxWidth().press { open(most.first) }.heightIn(min = 52.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Label("Most opened", Theme.type.small, c.muted, maxLines = 1)
                    Label("${most.first.subject}, ${most.first.detail}", Theme.type.strong.copy(fontSize = 15.5.sp), maxLines = 1)
                }
                Label("${most.second}", Theme.type.strong, c.muted)
                Icon(Icons.next, c.muted, 16.dp)
            }
        }
    }
}
