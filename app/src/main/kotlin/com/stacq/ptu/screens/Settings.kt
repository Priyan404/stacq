package com.stacq.ptu.screens

import com.stacq.ptu.data.brief
import androidx.compose.foundation.shape.CircleShape
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.stacq.ptu.BuildConfig
import com.stacq.ptu.Look
import com.stacq.ptu.StacqState
import com.stacq.ptu.data.Files
import com.stacq.ptu.data.Problem
import com.stacq.ptu.data.courses
import com.stacq.ptu.data.isNew
import com.stacq.ptu.data.semesters
import com.stacq.ptu.data.sizeText
import com.stacq.ptu.ui.Avatar
import com.stacq.ptu.ui.Group
import com.stacq.ptu.ui.Icon
import com.stacq.ptu.ui.Icons
import com.stacq.ptu.ui.Label
import com.stacq.ptu.ui.Line
import com.stacq.ptu.ui.GlassPage
import com.stacq.ptu.ui.Glide
import com.stacq.ptu.ui.Segments
import com.stacq.ptu.ui.Solid
import com.stacq.ptu.ui.Chip
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import com.stacq.ptu.ui.Field
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import com.stacq.ptu.ui.Theme
import com.stacq.ptu.ui.press
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Part { Main, Profile, Course, Semester, Licences }

private val frosts = listOf(0f, 0.35f, 1f)

@Composable
fun Settings(state: StacqState, files: Files, open: Boolean, front: Boolean, uploads: () -> Unit, update: () -> Unit, close: () -> Unit) {
    val c = Theme.colors
    var part by remember { mutableStateOf(Part.Main) }
    LaunchedEffect(open) {
        if (!open) {
            delay(400)
            part = Part.Main
        }
    }
    BackHandler(front) { if (part == Part.Main) close() else part = Part.Main }
    var cropping by remember { mutableStateOf<Bitmap?>(null) }
    Box(Modifier.fillMaxSize()) {
    AnimatedContent(
        part, Modifier.fillMaxSize().background(c.bg),
        transitionSpec = {
            // Going in comes closer; going back settles away.
            val into = targetState > initialState
            (fadeIn(tween(300, 40)) + scaleIn(tween(440, easing = Glide), if (into) 0.94f else 1.04f)) togetherWith
                (fadeOut(tween(200)) + scaleOut(tween(440, easing = Glide), if (into) 1.04f else 0.94f))
        },
        label = "part",
    ) { p ->
        GlassPage(
            when (p) { Part.Main -> "Settings"; Part.Profile -> "Your profile"; Part.Course -> "Course"; Part.Semester -> "Semester"; Part.Licences -> "Licences" },
            Icons.back, "Back", { if (p == Part.Main) close() else part = Part.Main },
        ) {
            when (p) {
                Part.Main -> Main(state, files, open, uploads, update) { part = it }
                Part.Profile -> {
                    Face(state, { cropping = it })
                    Rename(state) { part = Part.Main }
                }
                Part.Course -> Pick(courses.map(::brief), courses.indexOf(state.course), { part = Part.Main }, { isNew(courses[it]) }) {
                    state.finishSetup(courses[it], state.sem.coerceAtMost(semesters(courses[it])))
                }
                Part.Semester -> Pick((1..semesters(state.course)).map { "Semester $it" }, state.sem - 1, { part = Part.Main }) { state.finishSetup(state.course, it + 1) }
                Part.Licences -> {
                    val res = LocalContext.current.resources
                    val text = remember { res.openRawResource(com.stacq.ptu.R.raw.license_backdrop).bufferedReader().readText() }
                    Group {
                        Column(Modifier.padding(18.dp)) {
                            Label("Glass effects are adapted from AndroidLiquidGlass by Kyant. The Schibsted Grotesk typeface is used under the SIL Open Font License 1.1.")
                            Label(text, Theme.type.small, c.muted, Modifier.padding(top = 14.dp))
                        }
                    }
                }
            }
        }
    }
        AnimatedVisibility(cropping != null, enter = fadeIn(tween(280)), exit = fadeOut(tween(260))) {
            val held = remember { cropping }
            val scope = rememberCoroutineScope()
            var busy by remember { mutableStateOf(false) }
            var problem by remember { mutableStateOf<String?>(null) }
            if (held != null) Crop(held, busy, problem, { cut ->
                if (!busy) {
                    busy = true
                    problem = null
                    scope.launch {
                        try {
                            state.changePhoto(cut)
                            cropping = null
                        } catch (e: Problem) {
                            problem = e.message
                        } finally {
                            busy = false
                        }
                    }
                }
            }) { cropping = null }
        }
    }
}

/** The picture everyone knows from messaging apps: large, round, with what can be done to it below. */
@Composable
private fun Face(state: StacqState, crop: (Bitmap) -> Unit) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    fun act(work: suspend () -> Unit) {
        if (busy) return
        busy = true
        problem = null
        scope.launch {
            try {
                work()
            } catch (e: Problem) {
                problem = e.message
            } finally {
                busy = false
            }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) act { crop(state.files.look(uri)) } }
    val choose = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.press(choose).semantics { contentDescription = "Choose a new picture" }, Alignment.Center) {
            Avatar(132.dp, state)
            if (busy) Box(Modifier.size(132.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)), Alignment.Center) { Spinner(Color.White) }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(if (state.photo == null) "Add photo" else "Change photo", false, onClick = choose)
            if (state.photo != null) Chip("Remove", false) { act { state.changePhoto(null) } }
        }
        problem?.let { Label(it, Theme.type.small, c.red, Modifier.padding(start = 18.dp, end = 18.dp, top = 12.dp), TextAlign.Center) }
    }
}

@Composable
private fun Main(state: StacqState, files: Files, open: Boolean, uploads: () -> Unit, update: () -> Unit, go: (Part) -> Unit) {
    val c = Theme.colors
    val context = LocalContext.current
    // Outlives this page, which goes the moment the student is signed out.
    val life = LocalLifecycleOwner.current.lifecycleScope
    var cleared by remember { mutableLongStateOf(0) }
    val used by produceState(0L, cleared, open) { value = withContext(Dispatchers.IO) { files.used() } }
    var asking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    Group {
        Row(Modifier.press { go(Part.Profile) }.padding(16.dp).semantics { contentDescription = "Change your picture and name" }, verticalAlignment = Alignment.CenterVertically) {
            Avatar(56.dp, state)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Label(state.name, Theme.type.title, maxLines = 1)
                Label(state.mail, Theme.type.small, c.muted, maxLines = 1)
            }
            Label("Edit", Theme.type.strong, c.muted, Modifier.padding(start = 12.dp, end = 2.dp))
        }
        Line()
        Entry("Your uploads", "", onClick = uploads)
    }
    Section("Studies") {
        Entry("Course", brief(state.course)) { go(Part.Course) }
        Line()
        Entry("Semester", "${state.sem}") { go(Part.Semester) }
    }
    Section("Appearance") {
        Column(Modifier.padding(16.dp)) {
            Label("Theme", Theme.type.strong)
            Spacer(Modifier.height(10.dp))
            Segments(listOf("Automatic", "Light", "Dark"), state.look.ordinal) { state.chooseLook(Look.entries[it]) }
            Spacer(Modifier.height(20.dp))
            Label("Glass", Theme.type.strong)
            Spacer(Modifier.height(10.dp))
            Segments(listOf("Clear", "Balanced", "Frosted"), frosts.indexOf(state.frost).coerceAtLeast(0)) { state.chooseFrost(frosts[it]) }
        }
    }
    Section("Storage", "Papers you open are kept on this phone so they open without internet.") {
        Entry("Kept on this phone", if (used == 0L) "Nothing" else sizeText(used))
        if (used > 0) {
            Line()
            Entry("Remove them", color = c.ink) {
                files.clear()
                cleared++
            }
        }
    }
    Section("About") {
        val new = state.updater.found
        var looking by remember(open) { mutableStateOf<String?>(null) }
        if (new != null) Entry("Update to ${new.name}", "You have ${BuildConfig.VERSION_NAME}", onClick = update)
        else Entry("Version", looking ?: BuildConfig.VERSION_NAME) {
            looking = "Looking for a newer one"
            life.launch {
                looking = try {
                    state.updater.look(asked = true)
                    "${BuildConfig.VERSION_NAME}, the newest"
                } catch (e: Problem) {
                    "Could not check"
                }
            }
        }
        Line()
        Entry("Licences", "") { go(Part.Licences) }
    }
    Section(null) {
        Entry("Log out", color = c.red) { life.launch { state.signOut(context) } }
    }
    Section(null, "Papers you shared stay up unless you remove them first.") {
        Entry(if (busy) "Deleting" else "Delete account", color = c.red) { if (!busy) asking = !asking }
        AnimatedVisibility(asking, enter = expandVertically(spring(0.9f, 400f)) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column {
                Line()
                Label("This removes your account, course and saved list. It cannot be undone.", Theme.type.small, c.muted, Modifier.padding(start = 18.dp, end = 18.dp, top = 12.dp))
                Row {
                    Box(Modifier.weight(1f)) { Entry("Keep it", color = c.ink) { asking = false } }
                    Box(Modifier.weight(1f)) {
                        Entry("Delete it", color = c.red) {
                            asking = false
                            busy = true
                            problem = null
                            life.launch {
                                try {
                                    state.deleteAccount(context)
                                } catch (e: Problem) {
                                    problem = e.message
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    }
                }
            }
        }
        problem?.let { Label(it, Theme.type.small, c.red, Modifier.padding(start = 18.dp, end = 18.dp, bottom = 14.dp)) }
    }
}

@Composable
private fun Section(title: String?, foot: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Spacer(Modifier.height(if (title == null) 18.dp else 26.dp))
    if (title != null) Label(title, Theme.type.small.copy(fontWeight = Theme.type.strong.fontWeight), Theme.colors.muted, Modifier.padding(start = 18.dp, bottom = 8.dp).semantics { heading() })
    Group(content = content)
    if (foot != null) Label(foot, Theme.type.small, Theme.colors.muted, Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp))
}

/** One row. With a [value] and an action it shows an arrow; with a [color] it is a plain action. */
@Composable
private fun Entry(text: String, value: String? = null, color: Color? = null, onClick: (() -> Unit)? = null) {
    val c = Theme.colors
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.press(onClick) else Modifier).heightIn(min = 54.dp).padding(horizontal = 18.dp, vertical = 8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Label(text, Theme.type.strong, color ?: c.ink)
        if (value != null) Label(value, Theme.type.body, c.muted, Modifier.weight(1f), TextAlign.End, 2)
        if (onClick != null && color == null) Icon(Icons.next, c.muted, 16.dp)
    }
}

@Composable
private fun Rename(state: StacqState, done: () -> Unit) {
    val scope = rememberCoroutineScope()
    val keys = LocalSoftwareKeyboardController.current
    var name by remember { mutableStateOf(state.name) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    fun save() {
        if (busy) return
        busy = true
        problem = null
        keys?.hide()
        scope.launch {
            try {
                if (name.trim() != state.name) state.rename(name)
                done()
            } catch (e: Problem) {
                problem = e.message
            } finally {
                busy = false
            }
        }
    }
    Field("Your name", name, { name = it; problem = null }, last = true, most = 40, onDone = ::save)
    Label(problem ?: "Shown on everything you share, including what is already up.", Theme.type.small, if (problem != null) Theme.colors.red else Theme.colors.muted, Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
    Spacer(Modifier.height(10.dp))
    Solid(if (busy) "Saving" else "Save", Modifier.fillMaxWidth(), busy, onClick = ::save)
}

@Composable
private fun Pick(options: List<String>, now: Int, done: () -> Unit, fresh: (Int) -> Boolean = { false }, save: suspend (Int) -> Unit) {
    val c = Theme.colors
    var picked by remember { mutableStateOf<Int?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(picked) {
        val i = picked ?: return@LaunchedEffect
        try {
            save(i)
            done()
        } catch (e: Problem) {
            problem = e.message
            picked = null
        }
    }
    problem?.let { Label(it, Theme.type.body, c.red, Modifier.padding(start = 18.dp, end = 18.dp, bottom = 12.dp)) }
    Group {
        options.forEachIndexed { i, text ->
            if (i > 0) Line()
            Row(Modifier.fillMaxWidth().press { if (picked == null) picked = i }.heightIn(min = 54.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Label(text, Theme.type.strong, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
                if (fresh(i)) Label("New", Theme.type.small, c.muted, Modifier.padding(end = 10.dp))
                if (picked == i) Spinner(c.ink) else if (picked == null && now == i) Icon(Icons.check, c.ink, 21.dp)
            }
        }
    }
}
