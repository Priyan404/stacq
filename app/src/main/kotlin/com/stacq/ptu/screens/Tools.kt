package com.stacq.ptu.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.graphicsLayer
import com.stacq.ptu.data.short
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.stacq.ptu.StacqState
import com.stacq.ptu.data.Asked
import com.stacq.ptu.data.Library
import com.stacq.ptu.data.Repeat
import com.stacq.ptu.data.Subject
import com.stacq.ptu.data.official
import com.stacq.ptu.data.repeats
import com.stacq.ptu.data.semesters
import com.stacq.ptu.data.subjects
import com.stacq.ptu.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Pages that do more with the papers than list them. They open from the three dots. */
enum class Tool(val title: String, val icon: ImageVector) {
    Repeated("Repeated questions", Icons.repeated), Find("Find in papers", Icons.find), Department("Department", Icons.grid),
}

/** What the papers of one semester ask. */
class Asking(val subjects: List<Subject>?, val groups: Map<String, List<Repeat>>, val waiting: Boolean, val trouble: String?)

@Composable
fun rememberAsking(state: StacqState, library: Library, sem: Int): Asking {
    val bank = state.bank
    val papers = library.papers(sem)?.filter { !it.note }
    val ids = papers?.map { it.id }
    var loaded by remember(sem) { mutableStateOf(false) }
    LaunchedEffect(bank, ids) {
        if (papers != null) {
            bank?.load(papers)
            loaded = true
        }
    }
    val listed = state.office?.lists?.get(state.course).orEmpty()
    // With the syllabus beside them, papers of an older curriculum come under the subject as it is called now.
    val subjects = remember(papers, listed) { papers?.let { l -> subjects(l, official(state.course, listed).filter { it.first == sem }).filter { it.papers.isNotEmpty() } } }
    val had = papers?.count { bank?.of(it) != null } ?: 0
    // Comparing every question with every other takes a moment, so it is done out of the way.
    val groups by produceState(emptyMap<String, List<Repeat>>(), subjects, had) {
        val asked = subjects.orEmpty().associate { it.key to bank?.asked(it.papers).orEmpty() }
        value = withContext(Dispatchers.Default) { asked.mapValues { repeats(it.value) } }
    }
    return Asking(subjects, groups, papers == null && library.trouble == null || papers != null && had == 0 && !loaded, if (papers == null) library.trouble else if (had == 0) bank?.trouble else null)
}

/** Nothing to show on a page, and why. [trouble] is why it could not be fetched, if that is the reason. */
@Composable
fun Nothing(head: String, hint: String, sign: ImageVector, trouble: String? = null) =
    Vacant(if (trouble != null) "Can't connect right now" else head, trouble ?: hint, if (trouble != null) Icons.waves else sign, Modifier.padding(top = 30.dp))

fun Asked.where() = "${paper.detail}, Q ${q.n}" + if (q.marks > 0) ", ${q.marks} marks" else ""

/** One subject of a page of subjects. */
private class Card(val subject: Subject, val line: String)

/** Subjects of a semester. A chosen one glides to the top and opens; it is one page all along. */
@Composable
private fun Deck(
    title: String, state: StacqState, sem: Int, onSem: (Int) -> Unit, asking: Asking, cards: List<Card>, empty: Pair<String, String>, front: Boolean, close: () -> Unit, inside: @Composable (Subject) -> Unit,
) {
    val c = Theme.colors
    var picked by remember { mutableStateOf<String?>(null) }
    val scroll = rememberScrollState()
    val back = { if (picked != null) picked = null else close() }
    LaunchedEffect(picked) { scroll.animateScrollTo(0, tween(SLIDE, easing = Glide)) }
    BackHandler(front, back)
    val all = picked == null
    GlassPage(title, Icons.back, "Back", back, scroll = scroll) {
        AnimatedVisibility(all, enter = unfold, exit = fold) {
            Column {
                Rail(semesters(state.course), sem, "Semester", onSem)
                Spacer(Modifier.height(14.dp))
                if (cards.isEmpty()) {
                    if (asking.waiting) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { repeat(3) { Box(Modifier.fillMaxWidth().height(76.dp).pulse(RoundedRectangle(26.dp))) } }
                    else Nothing(empty.first, empty.second, Icons.repeated, asking.trouble)
                }
            }
        }
        for (d in cards) key(sem, d.subject.key) {
            val s = d.subject
            val on = picked == s.key
            AnimatedVisibility(all || on, enter = unfold, exit = fold) {
                val turn by animateFloatAsState(if (on) 90f else 0f, tween(SLIDE, easing = Glide), label = "turn")
                Column(Modifier.padding(bottom = 10.dp).fillMaxWidth().press { picked = if (on) null else s.key }.clip(RoundedRectangle(26.dp)).background(c.card).padding(start = 18.dp, end = 14.dp, top = 15.dp, bottom = 15.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                            Label(s.name, Theme.type.strong.copy(fontSize = 17.5.sp, lineHeight = 22.sp), maxLines = 2)
                            Label((if (s.code.isBlank()) "" else "${s.code.uppercase()}, ") + d.line, Theme.type.small, c.muted)
                        }
                        Icon(Icons.next, c.muted, 17.dp, Modifier.graphicsLayer { rotationZ = turn })
                    }
                }
            }
            AnimatedVisibility(on, enter = fadeIn(tween(320, 50)) + slideInVertically(tween(SLIDE, easing = Glide)) { 60 }, exit = fadeOut(tween(200)) + shrinkVertically(tween(SLIDE, easing = Glide))) { inside(s) }
        }
    }
}

/** The questions that keep coming back. */
@Composable
fun Repeated(state: StacqState, library: Library, startSem: Int, front: Boolean, openAt: (Asked) -> Unit, close: () -> Unit) {
    var sem by remember { mutableIntStateOf(startSem) }
    val asking = rememberAsking(state, library, sem)
    // With a single paper nothing can have come back.
    val cards = asking.subjects.orEmpty().mapNotNull { s ->
        val groups = asking.groups[s.key].orEmpty()
        val papers = groups.flatMap { it.asked }.distinctBy { it.paper.id }.size
        val often = groups.count { it.times > 1 }
        if (papers < 2 || often == 0) null else Card(s, "${plural(often, "repeated question")} in $papers papers")
    }
    Deck("Repeated questions", state, sem, { sem = it }, asking, cards, "Nothing for semester $sem yet" to "A subject shows here once two of its papers ask the same question.", front, close) { s ->
        Repeats(asking.groups[s.key].orEmpty().filter { it.times > 1 }, openAt)
    }
}

/** One subject: what came back, then everything else its papers asked. */
@Composable
fun Asks(state: StacqState, library: Library, sem: Int, key: String, name: String, front: Boolean, openAt: (Asked) -> Unit, close: () -> Unit) {
    val asking = rememberAsking(state, library, sem)
    val all = asking.groups[key].orEmpty()
    val (often, once) = remember(all) { all.partition { it.times > 1 } }
    var most by remember { mutableIntStateOf(30) }
    BackHandler(front, close)
    GlassPage(name, Icons.back, "Back", close) {
        if (all.isEmpty()) {
            if (asking.waiting) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { repeat(3) { Box(Modifier.fillMaxWidth().height(96.dp).pulse(RoundedRectangle(26.dp))) } }
            else Nothing("No questions here yet", "They show here once a paper of this subject has been read.", Icons.repeated, asking.trouble)
        }
        Repeats(often, openAt)
        if (once.isNotEmpty()) {
            Counted(if (often.isEmpty()) "All questions" else "Asked once", "${once.size}", Modifier.padding(top = if (often.isEmpty()) 0.dp else 24.dp, bottom = 10.dp))
            // Long ones first, as they carry the marks.
            val list = remember(once) { once.map { it.lead }.sortedWith(compareBy<Asked> { it.q.short }.thenByDescending { it.paper.year }) }
            Group {
                list.take(most).forEachIndexed { i, a ->
                    if (i > 0) Line()
                    Row(Modifier.fillMaxWidth().press { openAt(a) }.padding(start = 18.dp, end = 12.dp, top = 13.dp, bottom = 13.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                            Label(a.q.text, Theme.type.body.copy(lineHeight = 21.sp, fontSize = 15.5.sp), maxLines = 4)
                            Label(a.where(), Theme.type.small, Theme.colors.muted)
                        }
                        Icon(Icons.next, Theme.colors.muted, 16.dp)
                    }
                }
            }
            if (list.size > most) Solid("Show more", Modifier.padding(top = 12.dp).fillMaxWidth()) { most += 30 }
        }
    }
}

@Composable
private fun Counted(name: String, count: String, modifier: Modifier) = Row(modifier.fillMaxWidth().padding(start = 4.dp, end = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Label(name, Theme.type.title, modifier = Modifier.semantics { heading() })
    Label(count, Theme.type.strong, Theme.colors.muted)
}

private const val SLIDE = 460
private val unfold = expandVertically(tween(SLIDE, easing = Glide)) + fadeIn(tween(320, 100))
private val fold = shrinkVertically(tween(SLIDE, easing = Glide)) + fadeOut(tween(180))

fun plural(n: Int, what: String) = if (n == 1) "1 $what" else "$n ${what}s"

/** Long questions apart from short ones, as in the paper, the most repeated first. */
@Composable
private fun Repeats(often: List<Repeat>, openAt: (Asked) -> Unit) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
    var open by remember { mutableStateOf<Repeat?>(null) }
    val (short, long) = often.partition { it.lead.q.short }
    for ((name, those) in listOf("Long questions" to long, "Short questions" to short)) if (those.isNotEmpty()) {
        Counted(name, "${those.size}", Modifier.padding(top = 12.dp))
        for (r in those.take(40)) key(r.lead.paper.id, r.lead.q.n, r.lead.q.page) { Often(r, open === r, { open = if (open === r) null else r }, openAt) }
    }
}

/** One question that came back, with each time it was asked inside. */
@Composable
private fun Often(r: Repeat, open: Boolean, toggle: () -> Unit, openAt: (Asked) -> Unit) {
    val c = Theme.colors
    Column(Modifier.fillMaxWidth().clip(RoundedRectangle(26.dp)).background(c.card)) {
        Row(Modifier.fillMaxWidth().press(toggle).padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 16.dp), Arrangement.spacedBy(14.dp)) {
            Label("${r.times}×", Theme.type.large.copy(fontSize = 30.sp, lineHeight = 32.sp), modifier = Modifier.widthIn(min = 44.dp))
            Column(Modifier.weight(1f), Arrangement.spacedBy(10.dp)) {
                Label(r.lead.q.text, Theme.type.strong.copy(fontWeight = FontWeight(500)), maxLines = if (open) 12 else 4)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (y in r.years.take(4)) Label("$y", Theme.type.small.copy(fontWeight = FontWeight(600)), modifier = Modifier.clip(Capsule()).background(c.sunken).padding(horizontal = 10.dp, vertical = 4.dp))
                    if (r.years.size > 4) Label("+${r.years.size - 4}", Theme.type.small, c.muted, Modifier.padding(vertical = 4.dp))
                }
            }
        }
        AnimatedVisibility(open, enter = expandVertically(tween(360, easing = Glide)) + fadeIn(tween(260, 60)), exit = shrinkVertically(tween(300, easing = Glide)) + fadeOut(tween(140))) {
            Column {
                r.asked.sortedByDescending { it.paper.year }.forEach {
                    Line()
                    Original(it, openAt)
                }
            }
        }
    }
}

/** A question as it stood in its paper. Opens the paper there. */
@Composable
private fun Original(a: Asked, openAt: (Asked) -> Unit) {
    val c = Theme.colors
    Row(Modifier.fillMaxWidth().press { openAt(a) }.padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Label(a.where(), Theme.type.strong.copy(fontSize = 15.sp))
            Label(a.q.text, Theme.type.small, c.muted, maxLines = 2)
        }
        Icon(Icons.next, c.muted, 16.dp)
    }
}

/** Looks for words inside the papers themselves. */
@Composable
fun Find(state: StacqState, library: Library, startSem: Int, front: Boolean, openAt: (Asked) -> Unit, close: () -> Unit) {
    val c = Theme.colors
    var sem by remember { mutableIntStateOf(startSem) }
    var typed by remember { mutableStateOf("") }
    var most by remember(typed, sem) { mutableIntStateOf(30) }
    val asking = rememberAsking(state, library, sem)
    val keys = LocalFocusManager.current
    BackHandler(front) { close() }
    val all = remember(asking.groups) { asking.groups.values.flatten().flatMap { it.asked } }
    val words = typed.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
    val hits = remember(all, typed) {
        if (words.sumOf { it.length } < 2) emptyList()
        else all.filter { a -> (a.q.text + " " + a.paper.subject).lowercase().split(Regex("[^a-z0-9]+")).let { have -> words.all { w -> have.any { it.startsWith(w) } } } }.sortedByDescending { it.paper.year }
    }
    GlassPage("Find in papers", Icons.back, "Back", close) {
        Field("A word or topic", typed, { typed = it }, last = true, caps = androidx.compose.ui.text.input.KeyboardCapitalization.None) { keys.clearFocus() }
        Spacer(Modifier.height(12.dp))
        Rail(semesters(state.course), sem, "Semester") { sem = it }
        Spacer(Modifier.height(16.dp))
        when {
            all.isEmpty() && asking.waiting -> repeat(3) { Box(Modifier.padding(bottom = 10.dp).fillMaxWidth().height(84.dp).pulse(RoundedRectangle(26.dp))) }
            all.isEmpty() -> Nothing("Nothing to search yet", "Semester $sem has no question papers that can be read.", Icons.find, asking.trouble)
            words.sumOf { it.length } < 2 -> Nothing(plural(all.size, "question"), "From ${plural(all.distinctBy { it.paper.id }.size, "paper")} of semester $sem. Searching works without internet too.", Icons.find)
            hits.isEmpty() -> Nothing("Nothing for “${typed.trim()}”", "No question in semester $sem has it. Try another word or semester.", Icons.search)
            else -> {
                val shown = hits.take(most)
                for (s in asking.subjects.orEmpty()) {
                    val those = shown.filter { a -> s.papers.any { it.id == a.paper.id } }
                    if (those.isEmpty()) continue
                    Heading(s, state.course, Modifier.padding(top = 10.dp, bottom = 8.dp))
                    Group {
                        those.forEachIndexed { i, a ->
                            if (i > 0) Line()
                            Row(Modifier.fillMaxWidth().press { keys.clearFocus(); openAt(a) }.padding(start = 18.dp, end = 12.dp, top = 13.dp, bottom = 13.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                                    Rich(marked(a.q.text, words), Theme.type.body.copy(lineHeight = 21.sp, fontSize = 15.5.sp), c.ink, maxLines = 4)
                                    Label(a.where(), Theme.type.small, c.muted)
                                }
                                Icon(Icons.next, c.muted, 16.dp)
                            }
                        }
                    }
                }
                if (hits.size > most) Solid("Show more", Modifier.padding(top = 12.dp).fillMaxWidth()) { most += 30 }
            }
        }
    }
}

@Composable
private fun marked(text: String, words: List<String>) = buildAnnotatedString {
    append(text)
    val look = SpanStyle(fontWeight = FontWeight(700), background = Theme.colors.ink.copy(alpha = 0.13f))
    Regex("[A-Za-z0-9]+").findAll(text).forEach { m ->
        words.filter { m.value.lowercase().startsWith(it) }.maxByOrNull { it.length }?.let { addStyle(look, m.range.first, m.range.first + it.length) }
    }
}
