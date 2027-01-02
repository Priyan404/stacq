package com.stacq.ptu.screens

import androidx.compose.runtime.CompositionLocalProvider
import com.stacq.ptu.ui.LocalThumbs
import com.stacq.ptu.ui.LocalLift
import com.stacq.ptu.ui.SHADE
import com.stacq.ptu.ui.outset
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ImageBitmap
import com.stacq.ptu.ui.sideFade
import com.stacq.ptu.ui.NoteCard
import com.stacq.ptu.ui.PaperCard
import com.stacq.ptu.Last
import com.stacq.ptu.data.terms
import androidx.compose.runtime.produceState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import com.stacq.ptu.data.Subject
import com.stacq.ptu.data.Problem
import com.stacq.ptu.data.answers
import com.stacq.ptu.data.brief
import com.stacq.ptu.ui.Vacant
import com.stacq.ptu.data.Eyes
import com.stacq.ptu.data.everySubject
import com.stacq.ptu.data.orderly
import com.stacq.ptu.data.mixed
import com.stacq.ptu.data.rank
import com.stacq.ptu.data.together
import com.stacq.ptu.data.Asked
import com.stacq.ptu.data.EVERYONE
import com.stacq.ptu.ui.Toast
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.stacq.ptu.glass.Still
import com.stacq.ptu.glass.rememberStill
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.stacq.ptu.StacqState
import com.stacq.ptu.data.Library
import com.stacq.ptu.data.Paper
import com.stacq.ptu.data.ago
import com.stacq.ptu.glass.GlassIconButton
import com.stacq.ptu.glass.GlassPane
import com.stacq.ptu.glass.GlassTab
import com.stacq.ptu.glass.GlassTabBar
import com.stacq.ptu.ui.Icon
import com.stacq.ptu.ui.Icons
import com.stacq.ptu.ui.Label
import com.stacq.ptu.ui.Line
import com.stacq.ptu.ui.PaperRow
import com.stacq.ptu.ui.Theme
import com.stacq.ptu.ui.arrive
import com.stacq.ptu.ui.press
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.core.view.WindowCompat
import com.kyant.backdrop.Backdrop
import com.stacq.ptu.Upload
import com.stacq.ptu.ui.Glide
import com.stacq.ptu.ui.pulse
import kotlinx.coroutines.Dispatchers
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val tabs = listOf(
    GlassTab("Home", Icons.home, Icons.homeOn),
    GlassTab("Papers", Icons.paper, Icons.paperOn),
    GlassTab("Notes", Icons.book, Icons.bookOn),
    GlassTab("Saved", Icons.saved, Icons.savedOn),
)

private enum class Over { None, Search, More, Alerts, Profile, Semester, Filter, Rate, Update, Came }

/** Whole-screen pages that open above home. */
sealed interface Page {
    data object Settings : Page
    data object Uploads : Page
    data object Help : Page
    /** What one subject asks. */
    data class Asks(val key: String, val name: String) : Page
    data class At(val tool: Tool) : Page
    /** Opened at a place in it, from 0 to 1 down that page, which [mark] shows. */
    data class Read(val paper: Paper, val sheet: Int = 0, val top: Float = 0f, val mark: Boolean = true) : Page
}

@Composable
fun Home(state: StacqState) = CompositionLocalProvider(LocalThumbs provides state.thumbs) { Inside(state) }

@Composable
private fun Inside(state: StacqState) {
    val c = Theme.colors
    // The last one stays on screen while signing out animates away.
    val held = remember { arrayOfNulls<Library>(1) }
    state.library?.let { held[0] = it }
    val library = held[0] ?: return
    val files = state.files

    var over by rememberSaveable { mutableStateOf(Over.None) }
    // One page may open another; the last is in front.
    var pages by remember { mutableStateOf<List<Page>>(emptyList()) }
    val page = pages.lastOrNull()
    val shut = { pages = pages.dropLast(1) }
    // Counts the times sharing was opened, so each starts afresh.
    var shares by remember { mutableIntStateOf(0) }
    var sharing by remember { mutableStateOf(false) }
    val grow = remember { Animatable(0f) }
    var note by remember { mutableStateOf<String?>(null) }
    // What was looked for in vain, while the student is asking for it.
    var missed by remember { mutableStateOf<Missed?>(null) }
    // Whether something came up by itself since the app was last opened. Once is enough.
    var greeted by remember { mutableStateOf(false) }
    // Looking through another semester does not change which one the student is in.
    var sem by rememberSaveable(state.sem) { mutableIntStateOf(state.sem) }
    val content = rememberLayerBackdrop()
    val everything = rememberLayerBackdrop()
    val keep = rememberSaveableStateHolder()
    // Home is short, so all of it stays ready: nothing has to be built while it is scrolled.
    @OptIn(ExperimentalFoundationApi::class)
    val feed = rememberLazyListState(LazyLayoutCacheWindow(aheadFraction = 1.5f, behindFraction = 1.5f))
    // Papers first, then notes.
    val grids = listOf(rememberLazyGridState(), rememberLazyGridState())
    val marks = rememberLazyListState()
    // By tab. Home has neither.
    val filters = remember { mutableStateListOf(Filter(), Filter(), Filter(), Filter()) }
    val asked = remember { mutableStateListOf("", "", "", "") }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val top = { if (tab == 3) marks.requestScrollToItem(0) else if (tab > 0) grids[tab - 1].requestScrollToItem(0) }
    val sift = remember { Animatable(0f) }
    // Changes only twice. Reading the movement itself would have the page behind drawn and blurred again for every frame.
    val sifting by remember { derivedStateOf { sift.value > 0f } }
    LaunchedEffect(over == Over.Filter) { sift.animateTo(if (over == Over.Filter) 1f else 0f, tween(if (over == Over.Filter) 440 else 340, easing = Glide)) }

    // The list is kept up to date, and a newer Stacq looked for, while the app is in front.
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(library) {
        life.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            greeted = false
            launch { state.updater.look() }
            launch { state.reach?.look() }
            launch {
                try {
                    state.office?.own()
                } catch (_: Problem) {
                    // What this phone knows is good enough until the next time.
                }
            }
            library.stay()
        }
    }
    val updater = state.updater
    // It arrived while the student was doing something else.
    var step by remember { mutableStateOf(updater.step) }
    LaunchedEffect(updater.step) {
        if (step == com.stacq.ptu.data.Updater.Step.Getting && updater.step == com.stacq.ptu.data.Updater.Step.Ready && over != Over.Update) note = "The update is ready. It is in the menu."
        step = updater.step
    }
    LaunchedEffect(state.said) {
        state.said?.let { note = it }
        state.said = null
    }
    LaunchedEffect(note) {
        if (note != null) {
            delay(2600)
            note = null
        }
    }
    // Looking through what was found puts the keyboard away.
    val keys = LocalFocusManager.current
    val moving by remember { derivedStateOf { marks.isScrollInProgress || grids.any { it.isScrollInProgress } } }
    LaunchedEffect(moving) { if (moving) keys.clearFocus() }
    BackHandler(tab != 0) { tab = 0 }
    BackHandler(over != Over.None) {
        if (over == Over.Update) state.updater.later()
        over = Over.None
    }

    // Where the next paper grows from, and its picture if that is what was tapped.
    val lift = LocalLift.current
    var from by remember { mutableStateOf<Rect?>(null) }
    var art by remember { mutableStateOf<ImageBitmap?>(null) }
    val open: (Paper) -> Unit = {
        val picture = lift.picture(it.id, page == Page.Uploads)
        art = if (picture != null) state.thumbs.ready(it.id) else null
        from = if (art != null) picture else lift.tapped
        state.open(it)
        pages = pages + Page.Read(it)
    }
    // Papers, Notes and Search draw on everything ever shared, in this student's own order.
    LaunchedEffect(library, tab, over == Over.Search) { library.refresh() }
    val pool = library.everyone()
    val stale = pool?.any { it.uid == state.auth.user?.uid && it.by != state.name } == true
    LaunchedEffect(stale) { if (stale) state.sign() }
    val ranked = remember(pool, state.course, state.sem) {
        pool?.let { rank(it, state.course, state.sem, (state.opened + library.saved.map { s -> s.subject }).toSet()) }
    }
    var blank by remember { mutableStateOf<Paper?>(null) }
    var brought by remember { mutableStateOf<List<Uri>>(emptyList()) }
    // A link that was tapped opens its paper, over whatever was on the screen.
    LaunchedEffect(state.link, library) {
        val id = state.link ?: return@LaunchedEffect
        over = Over.None
        missed = null
        val slow = launch {
            delay(600)
            note = "Opening the paper…"
        }
        val (p, why) = try {
            library.find(id) to "This paper is no longer on Stacq."
        } catch (e: Problem) {
            null to e.message
        }
        slow.cancel()
        if (p == null) note = why
        else {
            note = null
            art = null
            from = null
            state.open(p)
            pages = listOf(Page.Read(p))
        }
        state.link = null
    }
    // Something shared into the app opens the sheet with it, whatever was on the screen.
    LaunchedEffect(state.incoming) {
        if (state.incoming.isEmpty()) return@LaunchedEffect
        brought = state.incoming
        state.incoming = emptyList()
        blank = null
        over = Over.None
        pages = emptyList()
        shares++
        sharing = true
    }
    // Both are needed the moment a file is chosen, so they are made ready while nobody waits.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.Default) { everySubject.size }
        Eyes.open(300_000)
    }
    val share = {
        blank = null
        brought = emptyList()
        shares++
        sharing = true
    }
    val openAt: (Asked) -> Unit = {
        art = null
        from = lift.tapped
        state.open(it.paper)
        pages = pages + Page.Read(it.paper, it.q.page, it.q.top)
    }
    val resume: (Paper, Last) -> Unit = { p, at ->
        art = null
        from = lift.tapped
        state.open(p)
        pages = pages + Page.Read(p, at.sheet, at.top, false)
    }
    // A missing paper someone has: the sheet opens with its name filled in.
    val fill: (Paper) -> Unit = {
        pages = emptyList()
        blank = it
        brought = emptyList()
        shares++
        sharing = true
    }
    // Now and then, while Home rests and nothing else is going on, the student is asked how it is.
    val resting by remember { derivedStateOf { tab == 0 && over == Over.None && missed == null && state.link == null && pages.isEmpty() && !sharing && state.uploads.isEmpty() && !feed.isScrollInProgress } }
    // What this student asked for and others have shared since.
    val wants = state.office?.mine.orEmpty()
    val answered = remember(pool, wants) { wants.map { it to it.answers(pool.orEmpty()) }.filter { it.second.isNotEmpty() } }
    val came = remember(answered) { answered.flatMap { it.second }.distinctBy { it.id }.sortedByDescending { it.at } }
    LaunchedEffect(over == Over.Came) {
        if (over != Over.Came) return@LaunchedEffect
        // Nothing of it is left after the phone has closed the app in between.
        if (came.isEmpty()) over = Over.None
    }
    // However that pane was left, it has been seen.
    val leave = { if (over == Over.Came) state.office?.settle(answered.map { it.first }, came) }
    BackHandler(over == Over.Came) {
        leave()
        over = Over.None
    }
    LaunchedEffect(resting, greeted, updater.found, came.isEmpty()) {
        if (!resting || greeted) return@LaunchedEffect
        if (came.isNotEmpty()) {
            delay(1100)
            greeted = true
            over = Over.Came
            return@LaunchedEffect
        }
        if (updater.due) {
            delay(1400)
            greeted = true
            over = Over.Update
            return@LaunchedEffect
        }
        if (!state.timeToAsk()) return@LaunchedEffect
        delay(3000)
        state.asked()
        greeted = true
        over = Over.Rate
    }
    // Older papers of this student that nobody has read yet are read now, one after another.
    LaunchedEffect(library, pool == null) { pool?.let { all -> state.bank?.load(all.filter { it.uid == state.auth.user?.uid }) } }
    // What each page holds, before anything is sifted out of it.
    val holds = remember(ranked, library.saved) { listOf(ranked, ranked?.filter { !it.note }, ranked?.filter { it.note }, library.saved) }
    val finds = holds.mapIndexed { i, list ->
        remember(list, filters[i], asked[i]) {
            val words = asked[i].lowercase().split(' ').filter { it.isNotBlank() }
            list?.filter { filters[i].fits(it) && it.matches(words) }?.let { if (words.isNotEmpty() || filters[i].count > 0) it.sortedWith(orderly(state.course)) else if (i == 2) together(it) else it }
        }
    }
    fun sifted(i: Int): (@Composable () -> Unit)? = if (asked[i].isBlank() && filters[i].count == 0) null else {
        { Lost(asked[i], filters[i].count > 0, brief(state.course), Modifier.padding(top = 12.dp), i == 2, missed != null, if (i == 3) null else { m -> missed = m }) }
    }
    val all = library.papers(sem)
    val news = library.news(state.sem).filter { it.at > state.cleared }

    // How far settings has opened, and a page that slides over everything.
    val side = remember { Animatable(0f) }
    val zoom = remember { Animatable(0f) }

    val dark = Theme.dark
    val window = LocalActivity.current?.window
    LaunchedEffect(dark) { window?.let { WindowCompat.getInsetsController(it, it.decorView).isAppearanceLightStatusBars = !dark } }

    Box(Modifier.fillMaxSize().background(c.bg)) {
        // Screen readers should not wander behind an open page.
        Box(Modifier.fillMaxSize().graphicsLayer {
            // While a page moves, home is one still picture: its glass is not worked out again for every frame.
            if (side.value > 0f || zoom.value > 0f || page != null || grow.value > 0f || over != Over.None || missed != null) compositingStrategy = CompositingStrategy.Offscreen
            if (side.value == 1f || zoom.value == 1f) alpha = 0f
        }.layerBackdrop(everything).then(if (page != null || sharing || over != Over.None || missed != null) Modifier.clearAndSetSemantics {} else Modifier)) {
            Box(Modifier.fillMaxSize().layerBackdrop(content).background(c.bg)) {
                AnimatedContent(
                    tab,
                    transitionSpec = {
                        val way = if (targetState > initialState) 1 else -1
                        (fadeIn(tween(220, 50)) + slideInHorizontally(spring(1f, 380f)) { it / 14 * way }) togetherWith fadeOut(tween(110))
                    },
                    label = "tab",
                ) { t ->
                    keep.SaveableStateProvider(t) {
                        when (t) {
                            0 -> Front(state, library, all, sem, feed, over == Over.None && page == null && !sharing && tab == 0, open, share, { pages = listOf(Page.At(it)) }, { pages = listOf(Page.Asks(it.key, it.name)) }, resume, fill) { tab = it }
                            1 -> Feed(finds[1], library.trouble, grids[0], true, sifted(1), pagePadding(136.dp), open) { Vacant("No question papers yet", "Have one from last year? Share it and everyone gets it.", Icons.paper, Modifier.padding(top = 30.dp), act = "Share a paper", go = share) }
                            2 -> Feed(finds[2], library.trouble, grids[1], false, sifted(2), pagePadding(136.dp), open) { Vacant("No study material yet", "Share your notes and everyone gets them.", Icons.book, Modifier.padding(top = 30.dp), act = "Share notes", go = share) }
                            else -> Saved(library, finds[3].orEmpty(), marks, sifted(3), open)
                        }
                    }
                }
                TopFade(tab != 0)
            }

            Head(
                state, tab, sem, news.any { it.at > state.seen } || updater.found != null || state.reach?.fresh == true, content, asked[tab], {
                    if (it != asked[tab]) {
                        asked[tab] = it
                        top()
                    }
                }, filters[tab].count, tab == 3 || holds[tab].orEmpty().isNotEmpty(), { sifting },
                { over = Over.Profile }, { over = Over.Semester }, { over = Over.Search }, { over = Over.More }, { over = Over.Filter },
            )

            Row(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 18.dp, vertical = 12.dp).widthIn(max = 480.dp).arrive(3),
                Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
            ) {
                GlassTabBar(tabs, tab, { tab = it }, content, Modifier.weight(1f))
                GlassIconButton(Icons.plus, "Share a paper", share, content, Modifier.graphicsLayer { alpha = if (grow.value > 0f) 0f else 1f }, size = 64.dp)
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 18.dp, end = 18.dp, bottom = 88.dp).widthIn(max = 480.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
        ) {
            state.uploads.filter { !it.watched }.forEach { u -> key(u) { Going(u, everything, { state.retry(u) }) { state.drop(u) } } }
            Toast(note, everything)
        }

        // Anything over the page dims it and closes on an outside tap.
        AnimatedVisibility(over != Over.None && over != Over.Search, enter = fadeIn(tween(220)), exit = fadeOut(tween(200))) {
            // The filter changes the cards behind it, so those stay clear to see.
            val light = remember { over == Over.Filter }
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = (if (Theme.dark) 0.5f else 0.16f) * if (light) 0.4f else 1f))
                    .clickable(null, null, onClickLabel = "Close") {
                        if (over == Over.Update) updater.later()
                        leave()
                        over = Over.None
                    }
            )
        }
        AnimatedVisibility(over == Over.Search, enter = fadeIn(tween(260)), exit = fadeOut(tween(220))) {
            Search(state, library, ranked.orEmpty(), open, { note = it }) { over = Over.None }
        }
        if (over == Over.Filter || sifting) Sift(holds[tab].orEmpty(), filters[tab], rememberStill(everything), { sift.value }) {
            filters[tab] = it
            top()
        }
        Popup(over == Over.Alerts, TransformOrigin(0.95f, 0f), Modifier.align(Alignment.TopEnd), everything) { behind ->
            Alerts(news, state.office?.came.orEmpty().toSet(), state, behind, {
                over = Over.None
                pages = listOf(Page.Uploads)
            }) { over = Over.None; open(it) }
        }
        Popup(over == Over.More, TransformOrigin(0.93f, 0f), Modifier.align(Alignment.TopEnd), everything) { behind ->
            val to = { p: Page ->
                over = Over.None
                pages = listOf(p)
            }
            More(news.count { it.at > state.seen } + if (state.reach?.fresh == true) 1 else 0, updater.found?.name, { over = Over.Update }, behind, { over = Over.Alerts }, { to(Page.At(it)) }, { to(Page.Uploads) }, { to(Page.Help) }) { to(Page.Settings) }
        }
        Popup(over == Over.Semester, TransformOrigin(0.3f, 0f), Modifier.align(Alignment.TopStart), everything) { behind ->
            SemesterMenu(state, sem, behind) {
                sem = it
                over = Over.None
            }
        }
        Popup(over == Over.Profile, TransformOrigin(0.06f, 0f), Modifier.align(Alignment.TopStart), everything) { behind ->
            Profile(state, behind) {
                over = Over.None
                pages = listOf(Page.Settings)
            }
        }

        AnimatedVisibility(
            over == Over.Update, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(10.dp).widthIn(max = 480.dp).outset(SHADE),
            enter = fadeIn(tween(260)) + slideInVertically(tween(520, easing = Glide)) { it / 3 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(320, easing = Glide)) { it / 3 },
        ) {
            Box(Modifier.padding(SHADE).pointerInput(Unit) { detectTapGestures {} }) {
                Update(updater, rememberStill(everything)) {
                    updater.later()
                    over = Over.None
                }
            }
        }

        AnimatedVisibility(
            over == Over.Came && came.isNotEmpty(), Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(10.dp).widthIn(max = 480.dp).outset(SHADE),
            enter = fadeIn(tween(260)) + slideInVertically(tween(520, easing = Glide)) { it / 3 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(320, easing = Glide)) { it / 3 },
        ) {
            // They stay on the pane while it goes.
            val shown = remember { came }
            Box(Modifier.padding(SHADE).pointerInput(Unit) { detectTapGestures {} }) {
                Came(shown, rememberStill(everything), {
                    leave()
                    over = Over.None
                    open(it)
                }) {
                    leave()
                    over = Over.None
                }
            }
        }

        // From below, so the stars are near the thumb and the keyboard lifts it.
        AnimatedVisibility(
            over == Over.Rate, Modifier.align(Alignment.BottomCenter).imePadding().navigationBarsPadding().padding(10.dp).widthIn(max = 480.dp).outset(SHADE),
            enter = fadeIn(tween(260)) + slideInVertically(tween(440, easing = Glide)) { it / 3 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(300, easing = Glide)) { it / 3 },
        ) {
            Box(Modifier.padding(SHADE).pointerInput(Unit) { detectTapGestures {} }) {
                Rate(state, rememberStill(everything), {
                    over = Over.None
                    note = "Sent. Thank you."
                }) { over = Over.None }
            }
        }

        Asker(missed, state, library, everything, { missed = null }) {
            missed = null
            note = it
        }

        key(shares) {
            Composer(sharing, grow, state, library, sem, everything, start = blank, brought = brought) { sent ->
                sharing = false
                if (sent != null && (sent.course == state.course || sent.course == EVERYONE)) sem = sent.sem
            }
        }

        // Built while home rests, so opening it is only a change of size.
        var ready by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            delay(1200)
            ready = true
        }
        Layer(Page.Settings in pages, side, ready) { Settings(state, files, Page.Settings in pages, page is Page.Settings, { pages = pages + Page.Uploads }, {
            pages = emptyList()
            over = Over.Update
        }, shut) }
        Layer(Page.Uploads in pages) { Uploads(state, library, page is Page.Uploads, open, shut) }
        Layer(Page.Help in pages) {
            Help(state, page == Page.Help, {
                shut()
                note = "Sent. Thank you."
            }, shut)
        }
        // The last one stays while its page goes.
        val asks = pages.firstNotNullOfOrNull { it as? Page.Asks }
        val askedOf = remember { arrayOfNulls<Page.Asks>(1) }
        if (asks != null) askedOf[0] = asks
        Layer(asks != null) { askedOf[0]?.let { s -> key(s) { Asks(state, library, sem, s.key, s.name, page == s, openAt, shut) } } }
        for (t in Tool.entries) Layer(Page.At(t) in pages) {
            val front = page == Page.At(t)
            when (t) {
                Tool.Repeated -> Repeated(state, library, sem, front, openAt, shut)
                Tool.Find -> Find(state, library, sem, front, openAt, shut)
                Tool.Department -> Department(state, library, sem, front, open, fill, shut)
            }
        }
        val read = page as? Page.Read
        val kept = remember { arrayOfNulls<Page.Read>(1) }
        if (read != null) kept[0] = read
        LaunchedEffect(read != null) {
            if (read != null) repeat(2) { withFrameNanos {} }
            zoom.animateTo(if (read != null) 1f else 0f, tween(if (read != null) 480 else 400, easing = Glide))
        }
        val zooming by remember { derivedStateOf { zoom.value > 0f } }
        val r = kept[0]
        if (r != null && (read != null || zooming)) Spacer(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = 0.3f * zoom.value) })
        if (r != null && (read != null || zooming)) Box(Modifier.fillMaxSize().grown(from, art != null) { zoom.value }.pointerInput(Unit) { detectTapGestures {} }) {
            key(r) {
                val p = r.paper
                Reader(p, library, files, p.uid == state.auth.user?.uid, { state.remove(p) }, { state.reach?.read(p) }, r.sheet, r.top, r.mark, state::stopped, art, read != null, { zoom.value }) { said ->
                    shut()
                    if (said != null) note = said
                }
            }
        }
    }
}

/** The whole screen seen through what was tapped, growing until it fills the screen. */
private fun Modifier.grown(from: Rect?, solid: Boolean, at: () -> Float): Modifier = graphicsLayer {
    val t = at()
    if (t == 1f) return@graphicsLayer
    val start = from ?: Rect(size.width * 0.1f, size.height * 0.35f, size.width * 0.9f, size.height * 0.65f)
    val s = androidx.compose.ui.util.lerp(start.width, size.width, t) / size.width
    val high = androidx.compose.ui.util.lerp(start.height, size.height, t) / s
    val round = (20 + 16 * t).dp.toPx() / s
    transformOrigin = TransformOrigin(0f, 0f)
    scaleX = s
    scaleY = s
    translationX = start.left * (1 - t)
    translationY = start.top * (1 - t)
    alpha = if (t == 0f) 0f else (t * if (solid) 14 else 3).coerceAtMost(1f)
    compositingStrategy = CompositingStrategy.Offscreen
    shape = GenericShape { size, _ -> addRoundRect(RoundRect(0f, 0f, size.width, high, CornerRadius(round))) }
    clip = true
}

/** A whole page that settles over home. Home clears first and what is on the page follows, so their words never lie over each other. */
@Composable
private fun Layer(open: Boolean, at: Animatable<Float, AnimationVector1D> = remember { Animatable(0f) }, ready: Boolean = false, content: @Composable () -> Unit) {
    LaunchedEffect(open) {
        // Its first frames are spent on building it, not on moving.
        if (open) repeat(2) { withFrameNanos {} }
        at.animateTo(if (open) 1f else 0f, tween(if (open) 420 else 300, easing = if (open) Settle else Glide))
    }
    val there by remember(at) { derivedStateOf { at.value > 0f } }
    if (!open && !there && !ready) return
    val bg = Theme.colors.bg
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            val t = at.value
            // Shut, it waits out of reach.
            translationX = if (t == 0f && !open) size.width else 0f
        }.drawBehind { drawRect(bg, alpha = (at.value * 2.2f).coerceAtMost(1f)) }.pointerInput(Unit) { detectTapGestures {} }.then(if (open) Modifier else Modifier.clearAndSetSemantics {}),
    ) { Box(Modifier.fillMaxSize().graphicsLayer {
        val t = at.value
        alpha = ((t - 0.3f) / 0.7f).coerceIn(0f, 1f)
        translationY = 30.dp.toPx() * (1 - t)
        if (t < 1f) compositingStrategy = CompositingStrategy.Offscreen
    }) { content() } }
}

/** Even from start to end, so a fade is seen as one. */
private val Settle = CubicBezierEasing(0.3f, 0.1f, 0.15f, 1f)

/** A file on its way up. */
@Composable
private fun Going(u: Upload, backdrop: Backdrop, retry: () -> Unit, drop: () -> Unit) {
    val c = Theme.colors
    GlassPane(backdrop, Modifier.fillMaxWidth(), 26.dp) {
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(start = 18.dp, end = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            val problem = u.problem
            if (problem == null) {
                val at by animateFloatAsState(u.progress, spring(1f, 120f), label = "progress")
                Spacer(Modifier.size(22.dp).drawBehind {
                    val s = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                    drawArc(c.ink.copy(alpha = 0.15f), 0f, 360f, false, style = s)
                    drawArc(c.ink, -90f, 360f * at.coerceAtLeast(0.03f), false, style = s)
                })
                Label("Sharing ${u.paper.subject}", Theme.type.strong, modifier = Modifier.weight(1f), maxLines = 1)
                Label("${(at * 100).toInt()}%", Theme.type.strong, c.muted, Modifier.padding(end = 12.dp))
            } else {
                Label("Couldn't share ${u.paper.subject}", Theme.type.strong.copy(fontSize = 15.sp), modifier = Modifier.weight(1f), maxLines = 1)
                Label("Try again", Theme.type.strong.copy(fontSize = 15.sp), c.muted, Modifier.press(retry).padding(vertical = 10.dp))
                Box(Modifier.size(44.dp).press(drop).semantics { contentDescription = "Forget this file" }, Alignment.Center) { Icon(Icons.close, c.ink, 16.dp) }
            }
        }
    }
}

/** Panes grow out of the button that opened them. */
@Composable
internal fun Popup(visible: Boolean, from: TransformOrigin, modifier: Modifier, page: LayerBackdrop, content: @Composable (Still) -> Unit) =
    AnimatedVisibility(
        visible, modifier.statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp).outset(SHADE),
        enter = fadeIn(tween(220)) + scaleIn(tween(380, easing = Glide), 0.8f, from),
        exit = fadeOut(tween(180)) + scaleOut(tween(260, easing = Glide), 0.88f, from),
    ) { Box(Modifier.padding(SHADE).pointerInput(Unit) { detectTapGestures {} }) { content(rememberStill(page)) } }

@Composable
private fun pagePadding(head: Dp = 78.dp) = PaddingValues(
    top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + head,
    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 108.dp,
)

/** Home: banners, question papers and study materials to slide through, then what helps with this semester. */
@Composable
private fun Front(
    state: StacqState, library: Library, all: List<Paper>?, sem: Int, feed: LazyListState, awake: Boolean, open: (Paper) -> Unit, share: () -> Unit, use: (Tool) -> Unit,
    ask: (Subject) -> Unit, resume: (Paper, Last) -> Unit, fill: (Paper) -> Unit, go: (Int) -> Unit,
) {
    // After a few seconds without an answer, say so instead of keeping people waiting.
    var late by remember(sem) { mutableStateOf(false) }
    LaunchedEffect(sem, all == null) {
        late = false
        if (all == null) {
            delay(4000)
            late = true
        }
    }
    val waiting = all == null && !late
    val papers = remember(all) { mixed(all.orEmpty().filter { !it.note }) }
    val notes = remember(all) { mixed(all.orEmpty().filter { it.note }) }
    val tall = (118 + 40 * LocalDensity.current.fontScale).dp
    val asking = rememberAsking(state, library, sem)
    val topics = remember(asking.subjects, asking.groups) { askers(asking.subjects.orEmpty(), asking.groups) }
    val last = state.last
    val pool = library.everyone()
    val reading = remember(pool, last?.id) { pool?.find { it.id == last?.id } }
    val listed = state.office?.lists?.get(state.course).orEmpty()
    val gaps by produceState(emptyList<Gap>(), state.course, sem, all, listed) {
        value = all?.let { l -> withContext(Dispatchers.Default) { terms(state.course, l, listed).find { it.sem == sem }?.let(::gaps) } }.orEmpty()
    }
    LazyColumn(Modifier.fillMaxSize().background(Theme.colors.bg), feed, pagePadding()) {
        item(key = "top") { Banners(state, library, sem, awake, { if (feed.firstVisibleItemIndex > 0) Float.MAX_VALUE else feed.firstVisibleItemScrollOffset.toFloat() }, Modifier.arrive(0), open, { go(1) }, { use(Tool.Department) }, { use(Tool.Find) }, share) }
        if (all == null && late) item(key = "late") {
            Vacant("Can't connect right now", library.trouble ?: "Check your internet. This fills in by itself.", Icons.waves, Modifier.padding(top = 22.dp, bottom = 4.dp), small = true)
        }
        item(key = "papers") { Slider("Question papers", papers, waiting, (192 * LocalDensity.current.fontScale.coerceIn(1f, 1.3f)).dp, tall, "Add a question paper", { go(1) }, share, 1) { p, m -> PaperCard(p, m.height(tall), fill = true) { open(p) } } }
        item(key = "notes") { Slider("Study materials", notes, waiting, 304.dp, 136.dp, "Add study material", { go(2) }, share, 2) { p, m -> NoteCard(p, m, "${p.by}, ${ago(p.at)}") { open(p) } } }
        if (last != null && reading != null) item(key = "reading") { Box(Modifier.animateItem().arrive(3)) { Resume(reading, last) { resume(reading, last) } } }
        if (topics.isNotEmpty()) item(key = "questions") { Box(Modifier.animateItem().arrive(4)) { Practice(topics, ask) } }
        if (gaps.isNotEmpty()) item(key = "missing") {
            Box(Modifier.animateItem().arrive(5)) {
                Lacking(gaps, { g -> fill(Paper("", false, g.subject.name.take(60), g.subject.code.take(12), state.course, g.subject.sem, "", g.years.first(), 0, state.auth.user?.uid.orEmpty(), "", 0)) }) { use(Tool.Department) }
            }
        }
    }
}

/** Shows new arrivals from the start of the row, unless someone is part-way through it. */
@Composable
private fun FromStart(state: LazyListState, first: Any?) = LaunchedEffect(first) { if (!state.isScrollInProgress) state.scrollToItem(0) }

/** One row to slide through. It keeps its place on the page even when empty. */
@Composable
private fun Slider(
    title: String, list: List<Paper>, waiting: Boolean, wide: Dp, tall: Dp, add: String, all: () -> Unit, share: () -> Unit, order: Int,
    tile: @Composable (Paper, Modifier) -> Unit,
) = Column(Modifier.arrive(order)) {
    val c = Theme.colors
    Titled(title, if (list.isNotEmpty()) all else null)
    if (list.isEmpty() && !waiting) Row(
        Modifier.padding(horizontal = 16.dp).press(share).fillMaxWidth().clip(RoundedRectangle(28.dp)).background(c.card).heightIn(min = 76.dp).padding(horizontal = 18.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).clip(Capsule()).background(c.sunken), Alignment.Center) { Icon(Icons.plus, c.ink, 20.dp) }
        Label(add, Theme.type.strong)
    }
    else {
        val state = rememberLazyListState()
        FromStart(state, list.firstOrNull()?.id)
        LazyRow(Modifier.fillMaxWidth().sideFade(state), state, PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Start)) {
            if (waiting) items(3) { Box(Modifier.size(wide, tall).pulse(RoundedRectangle(28.dp))) }
            else items(list.take(15), { it.id }) { p -> tile(p, Modifier.width(wide).animateItem()) }
        }
    }
}

/** Bookmarks, as a plain list. */
@Composable
private fun Saved(library: Library, list: List<Paper>, state: LazyListState, sifted: (@Composable () -> Unit)?, open: (Paper) -> Unit) = LazyColumn(Modifier.fillMaxSize().imePadding(), state, pagePadding(136.dp)) {
    if (library.saved.isEmpty()) item { Vacant("Nothing saved yet", "Tap the bookmark on a paper to keep it here.", Icons.saved, Modifier.padding(top = 30.dp)) }
    else if (list.isEmpty()) item { sifted?.invoke() }
    else rows(library, list, open)
}

/** Read as one rounded group while staying lazy. */
private fun LazyListScope.rows(library: Library, papers: List<Paper>, open: (Paper) -> Unit) =
    itemsIndexed(papers, { _, p -> p.id }) { i, p ->
        val r = 26.dp
        val first = i == 0
        val last = i == papers.lastIndex
        Column(
            Modifier.padding(horizontal = 16.dp).animateItem(fadeInSpec = null)
                .clip(RoundedCornerShape(if (first) r else 0.dp, if (first) r else 0.dp, if (last) r else 0.dp, if (last) r else 0.dp))
                .background(Theme.colors.card),
        ) {
            PaperRow(p, library.isSaved(p), { library.toggleSaved(p) }, { open(p) })
            if (!last) Line(73.dp)
        }
    }
