package com.stacq.ptu.screens

import android.net.Uri
import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.activity.result.IntentSenderRequest
import androidx.compose.ui.platform.LocalDensity
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.tasks.await
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.stacq.ptu.glass.rememberStill
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.stacq.ptu.StacqState
import com.stacq.ptu.Upload
import com.stacq.ptu.data.*
import com.stacq.ptu.glass.GlassPane
import com.stacq.ptu.ui.*
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val FIRST_YEAR = 2000

private enum class Ask(val title: String) {
    File("Share"), Pages("Pages"), Kind("What is it?"), Subject("Subject"), Code("Subject code"), Year("Exam year"), Type("Type"), Unit("Which part?"),
    Course("Course"), Semester("Semester"), Review("Ready to share"), Sending("")
}

/** Dims the page and holds the sharing pane. With [edit] it changes the details of a paper already shared. */
@Composable
fun Composer(
    open: Boolean, grow: Animatable<Float, AnimationVector1D>, state: StacqState, library: Library, startSem: Int, page: LayerBackdrop,
    edit: Paper? = null, start: Paper? = null, brought: List<Uri> = emptyList(), close: (Paper?) -> Unit,
) {
    LaunchedEffect(open) { grow.animateTo(if (open) 1f else 0f, tween(if (open) 520 else 420, easing = Glide)) }
    // Everything that moves is read while placing or drawing, so nothing here is rebuilt from frame to frame.
    val there by remember { derivedStateOf { grow.value > 0f } }
    if (!open && !there) return
    val young by remember { derivedStateOf { grow.value < 0.5f } }
    var leave by remember { mutableStateOf<() -> Unit>({}) }
    val dim = if (Theme.dark) 0.55f else 0.2f
    val behind = rememberStill(page)
    val bars = WindowInsets.navigationBars
    val keys = WindowInsets.ime
    val size: () -> Float = { if (edit != null) 1f else grow.value }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = dim * grow.value) }.pointerInput(open) { detectTapGestures { if (open) leave() } })
        Box(
            Modifier.align(Alignment.BottomCenter).widthIn(max = 480.dp).fillMaxWidth().offset {
                val t = size()
                IntOffset(-lerp(18.dp, 10.dp, t).roundToPx(), -lerp(12.dp, 10.dp, t).roundToPx() - maxOf(bars.getBottom(this), keys.getBottom(this)))
            }.fades {
                // An edit has no button to grow from, so it rises instead.
                if (edit != null) {
                    alpha = (grow.value * 1.6f).coerceAtMost(1f)
                    translationY = 90.dp.toPx() * (1 - grow.value)
                }
            },
            Alignment.BottomEnd,
        ) {
            GlassPane(behind, radius = 35.dp, thick = size) {
                Box(Modifier.clip(RoundedCornerShape(35.dp)).layout { m, limits ->
                    // Measured at its full size from the first frame; only the window onto it grows.
                    val inner = m.measure(Constraints.fixedWidth(limits.maxWidth - 20.dp.roundToPx()))
                    val least = 64.dp.toPx()
                    val w = least + (inner.width - least) * size()
                    val h = least + (inner.height - least) * size()
                    layout(w.roundToInt(), h.roundToInt()) { inner.place(((w - inner.width) / 2).roundToInt(), (h - inner.height).roundToInt()) }
                }.pointerInput(Unit) { detectTapGestures {} }) {
                    Box(Modifier.graphicsLayer { alpha = ((size() - 0.3f) / 0.6f).coerceIn(0f, 1f) }) {
                        Steps(open, state, library, startSem, edit, start, brought, { leave = it }, close)
                    }
                }
                if (edit == null && young) Box(Modifier.align(Alignment.BottomEnd).size(64.dp).graphicsLayer {
                    alpha = (1 - grow.value / 0.4f).coerceIn(0f, 1f)
                    rotationZ = 90f * grow.value
                }, Alignment.Center) { Icon(Icons.plus, Theme.colors.ink, 29.dp) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Steps(open: Boolean, state: StacqState, library: Library, startSem: Int, edit: Paper?, start: Paper?, brought: List<Uri>, onLeave: (() -> Unit) -> Unit, close: (Paper?) -> Unit) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var step by remember { mutableStateOf(if (edit == null) Ask.File else Ask.Review) }
    // The way here, for going back.
    var trail by remember { mutableStateOf(emptyList<Ask>()) }
    // What the student has answered, and what was read from the paper. Only the rest is asked.
    val given = (edit ?: start)?.let { p -> Ask.entries.filter { it > Ask.Pages && it < Ask.Review && (it != Ask.Type || edit != null) }.toSet() }.orEmpty()
    // Where sharing was started from gives a first answer too, but the paper itself knows better.
    var said by remember { mutableStateOf(if (edit != null) given else emptySet()) }
    var found by remember { mutableStateOf(emptySet<Ask>()) }

    var file by remember { mutableStateOf<File?>(null) }
    // Several photos in the order of their pages, and those the file was made of.
    var sheets by remember { mutableStateOf(emptyList<Uri>()) }
    var made by remember { mutableStateOf(emptyList<Uri>()) }
    var hint by remember { mutableStateOf<String?>(null) }
    var moved by remember { mutableStateOf(false) }
    var work by remember { mutableStateOf<Job?>(null) }
    var art by remember { mutableStateOf<ImageBitmap?>(null) }
    var fileText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf((edit ?: start)?.note) }
    var subject by remember { mutableStateOf((edit ?: start)?.subject.orEmpty()) }
    var code by remember { mutableStateOf((edit ?: start)?.code.orEmpty()) }
    var year by remember { mutableIntStateOf((edit ?: start)?.year ?: 0) }
    var type by remember { mutableStateOf(edit?.type.orEmpty()) }
    var part by remember { mutableIntStateOf(edit?.part ?: 0) }
    var topic by remember { mutableStateOf(edit?.topic.orEmpty()) }
    var course by remember { mutableStateOf((edit ?: start)?.course ?: state.course) }
    var sem by remember { mutableIntStateOf((edit ?: start)?.sem ?: startSem) }

    val lists = state.office?.lists
    LaunchedEffect(course) { if (course != EVERYONE && lists?.containsKey(course) != true) try { state.office?.list(course) } catch (_: Problem) {} }

    var reading by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf(false) }
    var looking by remember { mutableStateOf(false) }
    var lent by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf<Upload?>(null) }

    fun go(to: Ask, back: Boolean = false) {
        problem = null
        if (step == Ask.Code) code = code.uppercase().filter(Char::isLetterOrDigit).take(12)
        if (!back) trail = if (to == Ask.Review) trail.takeWhile { it != Ask.Review } + listOfNotNull(step.takeIf { Ask.Review !in trail && it < Ask.Review }) else trail + step
        // Taken as it is already called here, so one subject never becomes two.
        if (to == Ask.Review && edit == null) subjects(
            library.everyone().orEmpty().filter { it.sem == sem && (it.course == course || it.course == EVERYONE) }, official(course, lists?.get(course).orEmpty()).filter { it.first == sem },
        ).called(subject)?.let { s ->
            subject = s.name.take(60)
            if (code.isBlank() && s.code.isNotBlank()) code = codeIn(year, s.name, s.code.uppercase().filter { it.isLetterOrDigit() }.take(12), course)
        }
        // One that came with a suggestion may belong to another curriculum than the paper.
        if (to == Ask.Review && lent && code.isNotEmpty() && note == false) code = codeIn(year, subject, code, course)
        if (to != Ask.Subject && to != Ask.Code) focus.clearFocus()
        if (to == Ask.Year && year == 0) year = examYears(sem, emptyList()).first()
        step = to
    }

    /** The first thing neither answered nor read. */
    fun missing(): Ask? = when {
        edit == null && file == null -> Ask.File
        note == null -> Ask.Kind
        else -> Ask.entries.firstOrNull { a ->
            a > Ask.Kind && a < Ask.Review && when (a) {
                Ask.Subject -> subject.isBlank() || a !in said + found + given
                Ask.Year -> note == false && (year == 0 || a !in said + found + given)
                // Optional, so it is only asked when the subject had to be typed. Otherwise the last page offers it.
                Ask.Code -> a !in said + found + given && Ask.Subject !in found
                Ask.Type -> type.isEmpty()
                Ask.Unit -> note == true && a !in said + found + given
                Ask.Semester -> a !in said + found + given || sem > semesters(course)
                else -> a !in said + found + given
            }
        }
    }

    fun answered(from: Ask) {
        if (step != from) return
        said = said + from
        go(missing() ?: Ask.Review)
    }

    fun back() {
        when {
            saving -> {}
            reading && step == Ask.Pages -> work?.cancel()
            step == Ask.Sending -> if (sending?.problem != null) {
                state.drop(sending!!, keepFile = true)
                sending = null
                go(Ask.Review)
            } else close(null)
            trail.isEmpty() || step == Ask.Review && edit != null -> close(null)
            else -> {
                val to = trail.last()
                trail = trail.dropLast(1)
                go(to, back = true)
            }
        }
    }
    BackHandler(open) { back() }
    // A tap outside closes it while there is nothing to lose.
    SideEffect { onLeave { if (file == null && sheets.isEmpty() && edit == null && !reading) close(null) else focus.clearFocus() } }
    DisposableEffect(Unit) { onDispose { if (sending == null) file?.delete() } }

    /** Nothing read from one file may stay on another. Only what was answered by hand is kept. */
    fun forget() {
        val from = edit ?: start
        if (Ask.Kind !in said) note = from?.note
        if (Ask.Subject !in said) subject = from?.subject.orEmpty()
        if (Ask.Code !in said) code = from?.code.orEmpty()
        if (Ask.Year !in said) year = from?.year ?: 0
        if (Ask.Type !in said) type = edit?.type.orEmpty()
        if (Ask.Unit !in said) { part = edit?.part ?: 0; topic = edit?.topic.orEmpty() }
        if (Ask.Course !in said) course = from?.course ?: state.course
        if (Ask.Semester !in said) sem = from?.sem ?: startSem
        found = emptySet()
    }

    /** Fills in what the paper itself says, and nothing it leaves in doubt. */
    fun fill(c: Cover) {
        val new = mutableSetOf<Ask>()
        fun put(a: Ask, there: Boolean, set: () -> Unit) {
            if (there && a !in said) { set(); new += a }
        }
        put(Ask.Kind, c.exam) { note = false }
        put(Ask.Subject, c.subject.isNotEmpty()) { subject = c.subject }
        put(Ask.Code, c.code.isNotEmpty()) { code = c.code; lent = false }
        if (note != true) {
            put(Ask.Year, c.year > 0) { year = c.year }
            put(Ask.Type, c.type.isNotEmpty()) { type = c.type }
        }
        put(Ask.Course, c.course.isNotEmpty()) { course = c.course }
        put(Ask.Semester, c.sem > 0) { sem = c.sem }
        found = new
    }

    fun take(uris: List<Uri>) {
        val from = step
        if (uris.isEmpty() || reading) return
        if (uris == made && file != null) return answered(from)
        work = scope.launch {
            reading = true
            problem = null
            try {
                val f = state.files.prepare(uris)
                art = state.thumbs.peek(f)
                file?.delete()
                fileText = (if (state.files.photos(uris)) plural(uris.size, "photo") + ", " else "PDF, ") + sizeText(f.length())
                file = f
                forget()
                // The very same file is here already: its details are known, and the last page says so.
                val same = library.everyone().orEmpty().find { it.size == f.length() }
                if (same != null && said.none { it in Ask.Kind..Ask.Semester }) {
                    note = same.note
                    subject = same.subject
                    code = same.code
                    lent = false
                    year = same.year
                    type = same.type
                    part = same.part
                    topic = same.topic
                    course = same.course
                    sem = same.sem
                    found = Ask.entries.filter { it in Ask.Kind..Ask.Semester }.toSet()
                } else if (Ask.entries.any { it > Ask.Pages && it < Ask.Review && it !in said }) {
                    looking = true
                    readCover(f, known(library.everyone().orEmpty(), lists.orEmpty()), state.course)?.let(::fill)
                }
                made = uris
                reading = false
                answered(from)
            } catch (e: Problem) {
                problem = e.message
            } finally {
                reading = false
                looking = false
            }
        }
    }
    /** One file is taken as it is. Several photos are first put in order. */
    fun choose(uris: List<Uri>) {
        val all = uris.distinct().take(40)
        if (all.isEmpty() || reading) return
        if (all.size == 1) {
            sheets = emptyList()
            return take(all)
        }
        scope.launch {
            try {
                if (!state.files.photos(all)) throw Problem("Choose one PDF, or photos only.")
                sheets = all
                moved = false
                hint = null
                if (step != Ask.Pages) go(Ask.Pages)
            } catch (e: Problem) {
                problem = e.message
            }
        }
    }
    LaunchedEffect(Unit) { choose(brought) }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { choose(listOfNotNull(it)) }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(40)) { choose(if (step == Ask.Pages) sheets + it else it) }
    val pickPhotos = { photos.launch(PickVisualMediaRequest.Builder().setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly).setOrderedSelection(true).build()) }
    val scanner = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        // Already put in order while scanning.
        GmsDocumentScanningResult.fromActivityResultIntent(r.data)?.pages.orEmpty().map { it.imageUri }.let { all ->
            sheets = if (all.size > 1) all else emptyList()
            moved = true
            take(all)
        }
    }
    val activity = LocalActivity.current
    fun scan() {
        if (activity == null || opening) return
        opening = true
        problem = null
        val how = GmsDocumentScannerOptions.Builder().setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL).setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG).setGalleryImportAllowed(false).setPageLimit(40).build()
        scope.launch {
            try {
                scanner.launch(IntentSenderRequest.Builder(GmsDocumentScanning.getClient(how).getStartScanIntent(activity).await()).build())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Stacq", "scan: ${e.javaClass.simpleName}: ${e.message}")
                problem = "The scanner isn't ready on this phone. Take photos and add them instead."
            } finally {
                opening = false
            }
        }
    }

    fun result() = Paper(
        edit?.id.orEmpty(), note == true, subject.trim().replace(Regex("\\s+"), " "), code, course, sem, type, if (note == true) 0 else year,
        edit?.size ?: file?.length() ?: 0, edit?.uid ?: state.auth.user?.uid.orEmpty(), edit?.by ?: state.name, edit?.at ?: System.currentTimeMillis(),
        unit = if (note == true) unitOf(part, topic) else "",
    )

    fun finish() {
        missing()?.let { return go(it) }
        val p = result()
        if (edit == null) {
            sending = state.share(p.copy(id = library.newId()), file!!)
            go(Ask.Sending)
        } else if (!saving) {
            saving = true
            problem = null
            scope.launch {
                try {
                    if (p != edit) library.edit(p)
                    close(p)
                } catch (e: Problem) {
                    problem = e.message
                } finally {
                    saving = false
                }
            }
        }
    }

    /** Lets the mark land before moving on. */
    fun pick(from: Ask, set: () -> Unit) {
        set()
        scope.launch {
            delay(190)
            answered(from)
        }
    }

    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            AnimatedVisibility(
                step != Ask.File && step != Ask.Sending && !(step == Ask.Review && edit != null),
                enter = fadeIn(tween(260)) + expandHorizontally(tween(420, easing = Glide)), exit = fadeOut(tween(140)) + shrinkHorizontally(tween(380, easing = Glide)),
            ) { Round(Icons.back, "Back", Modifier.padding(end = 8.dp)) { back() } }
            AnimatedContent(
                if (step == Ask.Review && edit != null) "Edit details" else step.title, Modifier.weight(1f),
                transitionSpec = { fadeIn(tween(340, 60)) togetherWith fadeOut(tween(180)) using SizeTransform(clip = false) { _, _ -> tween(0) } },
                contentAlignment = Alignment.CenterStart, label = "title",
            ) { t ->
                Label(t, Theme.type.title.copy(fontSize = 22.sp), modifier = melt().padding(start = 4.dp).semantics { heading(); liveRegion = LiveRegionMode.Polite }, maxLines = 1)
            }
            Round(Icons.close, if (step == Ask.Sending) "Close, it keeps going" else "Close") { if (!saving) close(null) }
        }
        AnimatedVisibility(problem != null, enter = expandVertically(tween(360, easing = Glide)) + fadeIn(), exit = shrinkVertically(tween(300, easing = Glide)) + fadeOut()) {
            var last by remember { mutableStateOf("") }
            problem?.let { last = it }
            Label(last, Theme.type.body, c.red, Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite })
        }
        Spacer(Modifier.height(14.dp))
        AnimatedContent(
            step, Modifier.fillMaxWidth(),
            transitionSpec = {
                fadeIn(tween(300, 70)) togetherWith fadeOut(tween(130)) using SizeTransform(clip = false) { _, _ -> spring(1f, 260f, IntSize.VisibilityThreshold) }
            },
            contentAlignment = Alignment.TopCenter, label = "step",
        ) { s ->
            Column(melt().fillMaxWidth()) {
                when (s) {
                    Ask.File -> AnimatedContent(reading, Modifier.fillMaxWidth(), transitionSpec = { fadeIn(tween(320, 60)) togetherWith fadeOut(tween(160)) }, label = "file") { busy ->
                        if (busy) Row(melt().fillMaxWidth().height(56.dp), Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                            Spinner(c.ink)
                            Label(if (looking) "Reading the paper" else "Getting it ready", Theme.type.strong)
                        } else {
                            val three: @Composable (Modifier) -> Unit = { m ->
                                Slim(Icons.paper, "PDF", m) { pdf.launch(arrayOf("application/pdf")) }
                                Slim(Icons.photo, "Photos", m) { pickPhotos() }
                                Slim(Icons.scan, "Scan", m) { scan() }
                            }
                            // Large letters need a line each.
                            if (LocalDensity.current.fontScale > 1.15f) Column(melt(), Arrangement.spacedBy(8.dp)) { three(Modifier.fillMaxWidth()) }
                            else Row(melt(), Arrangement.spacedBy(8.dp)) { three(Modifier.weight(1f)) }
                        }
                    }

                    Ask.Pages -> {
                        // The page with the heading of the paper belongs in front.
                        LaunchedEffect(Unit) {
                            val first = firstPage(sheets, state.files)
                            if (first != null && !moved && first in sheets) {
                                sheets = listOf(first) + (sheets - first)
                                hint = "The first page was moved to the front."
                            }
                        }
                        Label(hint ?: "Hold a page and drag it to change the order.", Theme.type.body, c.ink.copy(alpha = 0.7f), Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp).semantics { liveRegion = LiveRegionMode.Polite })
                        Sheets(sheets, state.files, !reading, pickPhotos) {
                            sheets = it
                            moved = true
                            hint = null
                        }
                        Next(if (reading) if (looking) "Reading the paper" else "Getting it ready" else plural(sheets.size, "page").let { "Use $it" }, busy = reading) { take(sheets) }
                    }

                    Ask.Kind -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for ((is_, name) in listOf(false to "Question paper", true to "Study material")) Tile(name, note == is_, Modifier.weight(1f)) {
                            pick(Ask.Kind) {
                                if (note != is_) {
                                    type = ""
                                    said = said - Ask.Type
                                    found = found - Ask.Type
                                }
                                note = is_
                            }
                        }
                    }

                    Ask.Subject -> {
                        val here = remember { FocusRequester() }
                        LaunchedEffect(Unit) { here.requestFocus() }
                        Field("Subject name", subject, { subject = it }, last = true, focus = here, most = 60) { if (subject.isNotBlank()) answered(Ask.Subject) }
                        // Reusing a name keeps one subject together, and brings its code along.
                        val all = remember(library.everyone(), lists?.toMap(), note) { toChoose(library.everyone().orEmpty(), lists.orEmpty(), state.course, startSem, note == true) }
                        val typed = subject.trim()
                        val known = remember(all, typed) { all.filter { it.name != typed && (it.name.contains(typed, true) || typed.length > 1 && (it.code.startsWith(typed, true) || initials(it.name).startsWith(typed, true))) }.take(8) }
                        AnimatedVisibility(known.isNotEmpty(), enter = expandVertically(tween(320, easing = Glide)) + fadeIn(), exit = shrinkVertically(tween(280, easing = Glide)) + fadeOut()) {
                            val row = rememberLazyListState()
                            LaunchedEffect(typed) { row.scrollToItem(0) }
                            LazyRow(Modifier.padding(top = 10.dp).fillMaxWidth().sideFade(row), row, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(known, { it.name.lowercase() }) { k ->
                                    Chip(k.name, false) {
                                        subject = k.name
                                        code = k.code
                                        lent = k.from > 0
                                        // What is known of a subject need not be asked again. The last page shows it.
                                        val of = (if (k.from > 0 && k.course == state.course) shared(k.name, k.course) else null) ?: (k.course to k.sem)
                                        if (Ask.Course !in said + found) { course = of.first; found = found + Ask.Course }
                                        if (Ask.Semester !in said + found && of.second > 0) { sem = of.second; found = found + Ask.Semester }
                                        if (code.isNotEmpty()) found = found + Ask.Code
                                        answered(Ask.Subject)
                                    }
                                }
                            }
                        }
                        Next("Next", subject.isNotBlank()) { answered(Ask.Subject) }
                    }

                    Ask.Code -> {
                        val here = remember { FocusRequester() }
                        LaunchedEffect(Unit) { here.requestFocus() }
                        Field("Such as MA101", code, { code = it; lent = false }, last = true, caps = KeyboardCapitalization.Characters, focus = here, most = 14) { answered(Ask.Code) }
                        Next(if (code.isEmpty()) "Skip" else "Next") { answered(Ask.Code) }
                    }

                    Ask.Year -> {
                        Wheel(thisYear() - FIRST_YEAR + 1, (year.takeIf { it >= FIRST_YEAR } ?: thisYear()) - FIRST_YEAR, { year = FIRST_YEAR + it }) {
                            Label("${FIRST_YEAR + it}", Theme.type.title.copy(fontSize = 27.sp, letterSpacing = (-0.8).sp))
                        }
                        Next("Next") { answered(Ask.Year) }
                    }

                    Ask.Type -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        (if (note == true) noteTypes else paperTypes).chunked(2).forEach { two ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { two.forEach { t -> Tile(t, type.substringBefore(',') == t, Modifier.weight(1f)) { pick(Ask.Type) { type = t } } } }
                        }
                    }

                    Ask.Unit -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            (0..5).chunked(2).forEach { two ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { two.forEach { n -> Tile(if (n == 0) "Whole subject" else "Unit $n", part == n, Modifier.weight(1f)) { part = n } } }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Field("Lesson name, if you like", topic, { topic = it }, last = true, most = 48) { answered(Ask.Unit) }
                        Next("Next") { answered(Ask.Unit) }
                    }

                    Ask.Course -> {
                        val tall = (LocalConfiguration.current.screenHeightDp * 0.42f).dp
                        val all = remember { listOf(state.course, EVERYONE) + (courses - state.course) }
                        Column(Modifier.heightIn(max = tall).clip(RoundedRectangle(24.dp)).verticalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                            all.forEach { k -> Tile(courseName(k), course == k, Modifier.fillMaxWidth(), start = true) { pick(Ask.Course) { course = k } } }
                        }
                    }

                    Ask.Semester -> {
                        val count = semesters(course)
                        LaunchedEffect(count) { if (sem > count) sem = count }
                        AnimatedContent(((sem + 1) / 2).coerceIn(1, 4), Modifier.fillMaxWidth(), transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(140)) }, contentAlignment = Alignment.Center, label = "year") { y ->
                            Label(listOf("First", "Second", "Third", "Fourth")[y - 1] + " year", Theme.type.strong, c.muted, melt().padding(bottom = 12.dp), TextAlign.Center)
                        }
                        Rail(count, sem.coerceAtMost(count), "Semester") { sem = it }
                        Next("Next") { answered(Ask.Semester) }
                    }

                    Ask.Review -> {
                        val p = result()
                        val card = Modifier.fillMaxWidth()
                        if (p.note) NoteCard(p, card, courseName(p.course), art) {} else PaperCard(p, card, null, art) {}
                        if (found.isNotEmpty()) Label("Filled in for you. Tap anything that is wrong.", Theme.type.small, c.ink.copy(alpha = 0.65f), Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp))
                        Spacer(Modifier.height(12.dp))
                        // Anything can be changed by tapping it.
                        val tall = (LocalConfiguration.current.screenHeightDp * 0.28f).dp
                        FlowRow(Modifier.heightIn(max = tall).verticalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            if (edit == null) Fix("File", fileText) { go(if (sheets.size > 1) Ask.Pages else Ask.File) }
                            Fix("Kind", if (p.note) "Study material" else "Question paper") { go(Ask.Kind) }
                            Fix("Subject", p.subject) { go(Ask.Subject) }
                            Fix("Code", p.code.ifEmpty { "Add code" }) { go(Ask.Code) }
                            if (!p.note) Fix("Year", "${p.year}") { go(Ask.Year) }
                            Fix("Type", p.type) { go(Ask.Type) }
                            if (p.note) Fix("Part", p.unit.ifEmpty { "Whole subject" }) { go(Ask.Unit) }
                            Fix("Course", courseName(p.course)) { go(Ask.Course) }
                            Fix("Semester", "Semester ${p.sem}") { go(Ask.Semester) }
                        }
                        val twin = if (edit == null) remember(p.subject, p.code, p.type, p.year, p.note, p.size) { library.everyone().orEmpty().let { all -> all.find { it.size == p.size && it.note == p.note } ?: twin(p, all) } } else null
                        AnimatedVisibility(twin != null) {
                            val t = remember { twin } ?: return@AnimatedVisibility
                            Row(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedRectangle(20.dp)).background(c.ink.copy(alpha = 0.07f)).padding(horizontal = 14.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                                Icon(Icons.warn, c.ink, 21.dp)
                                Column(Modifier.weight(1f)) {
                                    Label(if (t.size == p.size) "This file is already on Stacq" else "This paper is already on Stacq", Theme.type.strong.copy(fontSize = 15.sp))
                                    Label("${t.subject}, ${t.detail}, from ${t.by}", Theme.type.small, c.ink.copy(alpha = 0.65f), maxLines = 2)
                                }
                            }
                        }
                        Next(if (edit == null && twin != null) "Share it anyway" else if (edit == null) "Share" else if (saving) "Saving" else "Save changes", busy = saving) { finish() }
                    }

                    Ask.Sending -> {
                        val held = remember { sending }
                        if (held != null) Sending(held, { state.retry(held) }, ::back) { close(held.paper) }
                    }
                }
            }
        }
    }
}

fun courseName(course: String) = if (course == EVERYONE) "All courses" else brief(course)

@Composable
private fun Round(icon: ImageVector, name: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier.press(onClick).size(44.dp).clip(Capsule()).background(Theme.colors.ink.copy(alpha = 0.07f)).semantics { contentDescription = name }, Alignment.Center) {
        Icon(icon, Theme.colors.ink, 19.dp)
    }

/** The subjects to offer, nearest first: this course and semester, the rest of the course, then everything else. */
private fun toChoose(papers: List<Paper>, lists: Map<String, List<Triple<Int, String, String>>>, course: String, sem: Int, note: Boolean): List<Known> =
    known(papers, lists).filter { note || it.asked }.map { k ->
        val near = k.course == course || k.course == EVERYONE
        k to (if (near) 0 else 4) + (if (k.sem == sem) 0 else 2) + if (k.current(thisYear())) 0 else 1
    }.sortedBy { it.second }.map { it.first }.distinctBy { it.name.lowercase() }

@Composable
private fun Slim(icon: ImageVector, name: String, modifier: Modifier, onClick: () -> Unit) {
    val c = Theme.colors
    Row(modifier.press(onClick).clip(Capsule()).background(c.pen).heightIn(min = 56.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        Icon(icon, c.onPen, 20.dp)
        Label(name, Theme.type.strong, c.onPen, maxLines = 1)
    }
}

@Composable
private fun Tile(name: String, on: Boolean, modifier: Modifier, start: Boolean = false, onClick: () -> Unit) {
    val c = Theme.colors
    val fill by animateColorAsState(if (on) c.pen else c.ink.copy(alpha = 0.07f), tween(180), label = "tile")
    val ink by animateColorAsState(if (on) c.onPen else c.ink, tween(180), label = "tile ink")
    Box(
        modifier.press(onClick).clip(RoundedRectangle(20.dp)).background(fill).heightIn(min = if (start) 52.dp else 58.dp).padding(horizontal = 16.dp, vertical = 8.dp).semantics { selected = on },
        if (start) Alignment.CenterStart else Alignment.Center,
    ) { Label(name, Theme.type.strong, ink, align = if (start) TextAlign.Start else TextAlign.Center) }
}

@Composable
private fun Fix(what: String, text: String, onClick: () -> Unit) = Box(
    Modifier.press(onClick).clip(RoundedRectangle(19.dp)).background(Theme.colors.ink.copy(alpha = 0.07f)).heightIn(min = 40.dp).padding(horizontal = 14.dp, vertical = 8.dp)
        .semantics(mergeDescendants = true) { contentDescription = "$what, $text, change" },
    Alignment.Center,
) { Label(text, Theme.type.strong.copy(fontSize = 14.5.sp)) }

@Composable
private fun Next(text: String, on: Boolean = true, busy: Boolean = false, onClick: () -> Unit) {
    Spacer(Modifier.height(14.dp))
    Solid(text, Modifier.fillMaxWidth(), busy, on, onClick)
}
