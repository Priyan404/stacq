package com.stacq.ptu.screens

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.stacq.ptu.StacqState
import com.stacq.ptu.data.*
import com.stacq.ptu.glass.GlassButton
import com.stacq.ptu.ui.*
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the pane over the page is about. */
private sealed interface Topic {
    class Cell(val subject: Subject, val year: Int) : Topic
    data object List : Topic
}

/** Which papers a department has, and which it lacks. */
@Composable
fun Department(state: StacqState, library: Library, startSem: Int, front: Boolean, open: (Paper) -> Unit, share: (Paper) -> Unit, close: () -> Unit) {
    val c = Theme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val office = state.office
    val me = state.auth.user?.uid.orEmpty()
    var course by remember { mutableStateOf(state.course) }
    var choosing by remember { mutableStateOf(false) }
    var sem by remember { mutableIntStateOf(startSem) }
    var topic by remember { mutableStateOf<Topic?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    var making by remember { mutableStateOf(false) }
    var wants by remember(course) { mutableStateOf<List<Want>>(emptyList()) }
    var listed by remember(course) { mutableStateOf<List<Triple<Int, String, String>>>(emptyList()) }
    var far by remember(course) { mutableStateOf<List<Paper>?>(null) }
    val runs by produceState(false, office) { value = try { office?.runs() == true } catch (_: Problem) { false } }

    suspend fun quietly(work: suspend () -> Unit) = try { work() } catch (e: Problem) { said = e.message }
    LaunchedEffect(course, office) {
        launch { quietly { listed = office?.list(course).orEmpty() } }
        launch { quietly { wants = office?.wants(course).orEmpty() } }
    }
    LaunchedEffect(said) {
        if (said != null) {
            delay(2800)
            said = null
        }
    }
    val known = library.everyone()
    LaunchedEffect(course, known) { quietly { far = library.of(course) } }
    val papers = far ?: known?.across(course)
    // An elective somebody asked for stands among the subjects too, or nobody would see it.
    val terms = remember(papers, listed, course, wants) { terms(course, papers.orEmpty(), listed, wants.filter { it.subject.isNotEmpty() }.map { Triple(it.sem, if (tidy(it.subject) == it.key) "" else it.key, it.subject) }) }
    LaunchedEffect(course) { sem = sem.coerceAtMost(semesters(course)) }
    val term = terms[(sem - 1).coerceIn(terms.indices)]
    BackHandler(front && topic == null) { if (choosing) choosing = false else close() }

    Rising(topic != null, { topic = null }, said, {
        // What was last shown stays while the pane goes down.
        var last by remember { mutableStateOf(topic) }
        topic?.let { last = it }
        when (val t = last) {
            is Topic.Cell -> Cell(t, term, wants, me, open, {
                topic = null
                share(Paper("", false, t.subject.name.take(60), t.subject.code.take(12), course, t.subject.sem, "", t.year, 0, me, "", 0))
            }) { mine ->
                topic = null
                val s = t.subject
                val before = wants
                wants = if (mine) wants.filter { it.uid != me || it.key != s.key || it.year != t.year || it.sem != s.sem } else wants + Want(s.key, s.sem, t.year, me)
                scope.launch {
                    said = try {
                        if (mine) office?.unask(s, t.year) else office?.ask(course, s, t.year)
                        if (mine) "Request taken back" else "Everyone in ${brief(course)} can see you need it"
                    } catch (e: Problem) {
                        wants = before
                        e.message
                    }
                }
            }
            Topic.List -> Lines(course, sem, official(course, listed).filter { it.first == sem }) { typed ->
                val all = listed.filter { it.first != sem } + typed.map { Triple(sem, it.first, it.second) }
                office?.setList(course, all)
                listed = all
                topic = null
                said = "Subjects saved"
            }
            null -> {}
        }
    }) {
        GlassPage("Department", Icons.back, "Back", close, { behind ->
            GlassButton({
                if (making || papers == null) return@GlassButton
                making = true
                scope.launch {
                    quietly {
                        val usage = if (runs) office?.usage(course) else null
                        val file = File(File(context.cacheDir, "send").apply { mkdirs() }, "Stacq report, $course.pdf")
                        drawReport(context, course, papers.orEmpty(), terms, wants, usage, file)
                        if (!send(context, file)) said = "No app can take this file."
                    }
                    making = false
                }
            }, behind, Modifier.fillMaxWidth(), 60.dp) {
                Icon(Icons.send, c.ink, 21.dp)
                Label("Make a report", Theme.type.strong)
            }
        }) {
            Column(Modifier.offset(y = (-10).dp)) {
                val turn by animateFloatAsState(if (choosing) 180f else 0f, tween(360, easing = Glide), label = "turn")
                Row(Modifier.press { choosing = !choosing }.heightIn(min = 44.dp).padding(horizontal = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                    Label(brief(course), Theme.type.strong, c.muted, Modifier.weight(1f, false), maxLines = 1)
                    Icon(Icons.down, c.muted, 18.dp, Modifier.graphicsLayer { rotationZ = turn })
                }
                AnimatedVisibility(choosing, enter = expandVertically(tween(400, easing = Glide)) + fadeIn(tween(260, 60)), exit = shrinkVertically(tween(320, easing = Glide)) + fadeOut(tween(140))) {
                    Group(Modifier.padding(top = 6.dp, bottom = 6.dp)) {
                        courses.forEachIndexed { i, name ->
                            if (i > 0) Line()
                            Row(Modifier.fillMaxWidth().press { course = name; choosing = false }.heightIn(min = 50.dp).padding(horizontal = 18.dp).semantics { selected = name == course }, Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Label(brief(name), Theme.type.strong)
                                if (name == course) Icon(Icons.check, c.ink, 18.dp)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (papers == null) {
                    if (library.trouble != null) Nothing("", "", Icons.waves, library.trouble)
                    else repeat(2) { Box(Modifier.padding(bottom = 12.dp).fillMaxWidth().height(210.dp).pulse(RoundedRectangle(30.dp))) }
                } else {
                    Overview(terms, sem) { sem = it }
                    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 24.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Label("Semester $sem", Theme.type.title.copy(fontSize = 22.sp), modifier = Modifier.weight(1f).semantics { heading() })
                        if (runs) Chip("Edit subjects", false) { topic = Topic.List }
                    }
                    AnimatedContent(term, Modifier.animateContentSize(tween(360, easing = Glide)), transitionSpec = { fadeIn(tween(260, 50)) togetherWith fadeOut(tween(130)) }, contentKey = { course to it.sem }, label = "term") { t ->
                        if (t.subjects.isEmpty()) Vacant(
                            "No subjects here yet", if (runs) "Tap Edit subjects and paste them from the syllabus." else "They appear as papers are shared.", Icons.grid, Modifier.padding(vertical = 14.dp), small = true,
                        )
                        else Group {
                            t.subjects.forEachIndexed { i, s ->
                                if (i > 0) Line()
                                Shelf(course, t, s, wants, { topic = null; share(Paper("", true, s.name.take(60), s.code.take(12), course, s.sem, "", 0, 0, me, "", 0)) }) { topic = Topic.Cell(s, it) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** How much there is altogether, and a bar for each semester to choose from. */
@Composable
private fun Overview(terms: List<Term>, sem: Int, pick: (Int) -> Unit) {
    val c = Theme.colors
    val all = terms.sumOf { it.all }
    val have = terms.sumOf { it.have }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(160)
        shown = true
    }
    Column(Modifier.fillMaxWidth().clip(RoundedRectangle(30.dp)).background(c.card).padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Label(if (all == 0) "0%" else "${have * 100 / all}%", Theme.type.hero.copy(fontSize = 54.sp, lineHeight = 58.sp, letterSpacing = (-2.4).sp))
            Column {
                Label("$have of $all papers", Theme.type.strong)
                Label("from the last five exams", Theme.type.small, c.muted)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth()) {
            terms.forEachIndexed { i, t ->
                val on = t.sem == sem
                val full by animateFloatAsState(if (shown) t.share else 0f, tween(700, i * 45, Glide), label = "bar")
                val back by animateColorAsState(if (on) c.pen else c.pen.copy(alpha = 0f), tween(220), label = "pick")
                Column(
                    Modifier.weight(1f).press { pick(t.sem) }.padding(horizontal = 4.dp, vertical = 4.dp).clearAndSetSemantics {
                        contentDescription = "Semester ${t.sem}, ${t.have} of ${t.all} papers"
                        selected = on
                    },
                    Arrangement.spacedBy(7.dp), Alignment.CenterHorizontally,
                ) {
                    val track = c.sunken
                    val green = c.green
                    Spacer(Modifier.width(22.dp).height(74.dp).drawBehind {
                        val r = CornerRadius(8.dp.toPx())
                        drawRoundRect(track, cornerRadius = r)
                        val h = size.height * full
                        if (h > 1f) drawRoundRect(green, Offset(0f, size.height - h.coerceAtLeast(r.y * 1.4f)), Size(size.width, h.coerceAtLeast(r.y * 1.4f)), r)
                    })
                    Box(Modifier.size(28.dp).clip(Capsule()).background(back), Alignment.Center) { Label("${t.sem}", Theme.type.strong.copy(fontSize = 15.sp), if (on) c.onPen else c.muted) }
                }
            }
        }
    }
}

/** One subject and its last five exams. */
@Composable
private fun Shelf(course: String, t: Term, s: Subject, wants: List<Want>, notes: () -> Unit, pick: (Int) -> Unit) {
    val c = Theme.colors
    val older = remember(s, course) { before(s.name, s.code, course) }
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp), Arrangement.spacedBy(11.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label(s.name, Theme.type.strong, maxLines = 2)
                // Its papers from before are here as well.
                if (older != null) Label(if (same(older.name, s.name)) "With the papers of ${older.code}" else "With the papers of ${older.name}, ${older.code}", Theme.type.small, c.muted, maxLines = 2)
            }
            if (s.code.isNotBlank()) Label(s.code.uppercase(), Theme.type.small, c.muted, maxLines = 1)
        }
        val held = t.years(s)
        if (held.isEmpty()) Label("First exam in ${examined(course, s.sem, s.name, s.code).first}", Theme.type.small, c.muted, Modifier.padding(horizontal = 2.dp))
        else Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (y in t.years) {
                // Kept free, so the years stand under each other.
                if (y !in held) {
                    Spacer(Modifier.weight(1f))
                    continue
                }
                val n = t.papers(s, y).size
                val asked = wants.count { it.key == s.key && it.sem == s.sem && it.year == y }
                val fill = when {
                    n > 0 -> c.green.copy(alpha = if (Theme.dark) 0.22f else 0.15f)
                    asked > 0 -> Color.Transparent
                    else -> c.sunken
                }
                val ink = if (n > 0) c.green else if (asked > 0) c.ink else c.muted
                val shape = RoundedRectangle(15.dp)
                Column(
                    Modifier.weight(1f).press { pick(y) }.clip(shape).background(fill).then(if (n == 0 && asked > 0) Modifier.border(1.5.dp, c.ink.copy(alpha = 0.55f), shape) else Modifier).height(54.dp)
                        .clearAndSetSemantics { contentDescription = "${s.name} $y, " + if (n > 0) plural(n, "paper") else if (asked > 0) "missing, $asked asked for it" else "missing" },
                    Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.height(17.dp), Alignment.Center) {
                        if (n > 1 || n == 0 && asked > 0) Label(if (n > 1) "$n" else "$asked asked", Theme.type.strong.copy(fontSize = if (n > 1) 15.sp else 11.5.sp, lineHeight = 17.sp), ink, maxLines = 1)
                        else Icon(if (n > 0) Icons.check else Icons.plus, ink, if (n > 0) 17.dp else 14.dp)
                    }
                    Label("$y", Theme.type.small.copy(fontWeight = FontWeight(600), fontSize = 13.sp, lineHeight = 15.sp), ink)
                }
            }
        }
        val need = wants.count { it.key == s.key && it.sem == s.sem && it.year == 0 }
        if (need > 0) Row(Modifier.fillMaxWidth().press(notes).clip(RoundedRectangle(15.dp)).background(c.sunken).heightIn(min = 44.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Label("${plural(need, "student")} asked for notes", Theme.type.strong.copy(fontSize = 14.5.sp), modifier = Modifier.weight(1f), maxLines = 1)
            Label("I have them", Theme.type.strong.copy(fontSize = 14.5.sp), c.muted, maxLines = 1)
        }
    }
}

private fun same(a: String, b: String) = tidy(a) == tidy(b)

@Composable
private fun Cell(t: Topic.Cell, term: Term, wants: List<Want>, me: String, open: (Paper) -> Unit, share: () -> Unit, ask: (Boolean) -> Unit) {
    val c = Theme.colors
    val soft = c.ink.copy(alpha = 0.7f)
    Label("${t.subject.name}, ${t.year}", Theme.type.title, maxLines = 2)
    val papers = term.papers(t.subject, t.year)
    if (papers.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        papers.take(6).forEach { p ->
            Row(Modifier.fillMaxWidth().press { open(p) }.heightIn(min = 54.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Label(p.type, Theme.type.strong)
                    Label("Shared by ${p.by}" + if (p.code.isBlank() || p.code == t.subject.code) "" else ", as ${p.code}", Theme.type.small, soft, maxLines = 1)
                }
                Icon(Icons.next, soft, 16.dp)
            }
        }
        return
    }
    val those = wants.filter { it.key == t.subject.key && it.sem == t.subject.sem && it.year == t.year }
    val mine = those.any { it.uid == me }
    Label(if (those.isEmpty()) "Nobody has shared this paper yet." else if (mine && those.size == 1) "You asked for this paper." else "${plural(those.size, "student")} asked for this paper.", Theme.type.body, soft, Modifier.padding(top = 4.dp, bottom = 18.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f).press { ask(mine) }.clip(Capsule()).background(c.ink.copy(alpha = 0.09f)).heightIn(min = 54.dp), Alignment.Center) { Label(if (mine) "Take back" else "Ask for it", Theme.type.strong) }
        Solid("I have it", Modifier.weight(1f), onClick = share)
    }
}

/** Where whoever runs Stacq pastes a semester's subjects. */
@Composable
private fun ColumnScope.Lines(course: String, sem: Int, now: List<Triple<Int, String, String>>, save: suspend (List<Pair<String, String>>) -> Unit) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var typed by remember { mutableStateOf(now.joinToString("\n") { "${it.second} ${it.third}".trim() }) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val found = subjectLines(typed)
    Label("Semester $sem subjects", Theme.type.title)
    Label("${brief(course)}. One on each line, with its code first if it has one.", Theme.type.small, c.ink.copy(alpha = 0.7f), Modifier.padding(top = 3.dp, bottom = 14.dp))
    Box(Modifier.fillMaxWidth().clip(RoundedRectangle(20.dp)).background(c.ink.copy(alpha = 0.07f)).padding(16.dp)) {
        if (typed.isEmpty()) Label("CS201 Data Structures", color = c.ink.copy(alpha = 0.45f))
        BasicTextField(typed, { typed = it }, Modifier.fillMaxWidth().heightIn(min = 150.dp, max = 230.dp).semantics { contentDescription = "Subjects" }, textStyle = Theme.type.body.copy(color = c.ink), cursorBrush = SolidColor(c.ink))
    }
    problem?.let { Label(it, Theme.type.small, c.red, Modifier.padding(top = 10.dp)) }
    Solid(if (found.isEmpty()) "Save" else "Save ${plural(found.size, "subject")}", Modifier.padding(top = 14.dp).fillMaxWidth(), busy, found.isNotEmpty() || now.isNotEmpty()) {
        busy = true
        scope.launch {
            try { save(found) } catch (e: Problem) { problem = e.message }
            busy = false
        }
    }
}

private fun send(context: Context, file: File): Boolean = try {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        .apply { clipData = ClipData.newRawUri(null, uri) }
    // The sharing sheet also offers to open it.
    context.startActivity(Intent.createChooser(send, null))
    true
} catch (_: ActivityNotFoundException) {
    false
}
