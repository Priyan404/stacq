package com.stacq.ptu.screens

import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.stacq.ptu.StacqState
import com.stacq.ptu.data.Library
import com.stacq.ptu.data.Paper
import com.stacq.ptu.data.Problem
import com.stacq.ptu.data.ago
import com.stacq.ptu.data.orderly
import com.stacq.ptu.glass.rememberStill
import com.stacq.ptu.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Everything this student has shared: open it, correct it or take it down. */
@Composable
fun Uploads(state: StacqState, library: Library, front: Boolean, open: (Paper) -> Unit, close: () -> Unit) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val back = rememberLayerBackdrop()
    val grow = remember { Animatable(0f) }
    var picked by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Paper?>(null) }
    var changing by remember { mutableStateOf(false) }
    var going by remember { mutableStateOf<String?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var again by remember { mutableIntStateOf(0) }
    LaunchedEffect(library, again) {
        state.reach?.look()
        state.reach?.told()
    }
    LaunchedEffect(library, again) {
        problem = null
        try {
            library.refreshShared()
        } catch (e: Problem) {
            problem = e.message
        }
    }
    LaunchedEffect(said) {
        if (said != null) {
            delay(2600)
            said = null
        }
    }
    BackHandler(front && !changing) { close() }

    // Found by words and the filter, as on the pages of home.
    val page = rememberLayerBackdrop()
    val rows = rememberLazyListState()
    val keys = LocalFocusManager.current
    var text by rememberSaveable { mutableStateOf("") }
    var filter by remember { mutableStateOf(Filter()) }
    var sorting by remember { mutableStateOf(false) }
    val sift = remember { Animatable(0f) }
    val sifting by remember { derivedStateOf { sift.value > 0f } }
    LaunchedEffect(sorting) { sift.animateTo(if (sorting) 1f else 0f, tween(if (sorting) 440 else 340, easing = Glide)) }
    LaunchedEffect(rows.isScrollInProgress) { if (rows.isScrollInProgress) keys.clearFocus() }
    val list = library.shared
    val words = text.lowercase().split(' ').filter { it.isNotBlank() }
    val finds = remember(list, text, filter) {
        list?.filter { filter.fits(it) && it.matches(words) }?.let { if (words.isEmpty() && filter.count == 0) it else it.sortedWith(orderly(state.course)) }
    }
    LaunchedEffect(list) { if (!list.isNullOrEmpty()) state.bank?.load(list) }
    BackHandler(front && sorting) { sorting = false }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val low = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize()) {
        // One still picture while a pane moves over it.
        Box(Modifier.fillMaxSize().graphicsLayer { if (grow.value > 0f || sifting) compositingStrategy = CompositingStrategy.Offscreen }.layerBackdrop(back).then(if (changing || sorting) Modifier.clearAndSetSemantics {} else Modifier)) {
            Box(Modifier.fillMaxSize().layerBackdrop(page).background(c.bg)) {
                LazyColumn(Modifier.fillMaxSize().imePadding(), rows, PaddingValues(start = 16.dp, end = 16.dp, top = top + 136.dp, bottom = low + 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    when {
                        list == null && problem != null -> item { Vacant("Can't connect right now", problem!!, Icons.waves, Modifier.padding(top = 30.dp), act = "Try again") { again++ } }
                        finds == null -> items(4) { Box(Modifier.padding(bottom = 10.dp).widthIn(max = 560.dp).fillMaxWidth().height(82.dp).pulse(RoundedRectangle(26.dp))) }
                        list!!.isEmpty() -> item { Vacant("Nothing shared yet", "Share a paper or your notes, and see here how many students open them.", Icons.send, Modifier.padding(top = 30.dp)) }
                        finds.isEmpty() -> item { Lost(text, filter.count > 0, "") }
                        else -> {
                            val readers = state.reach?.students ?: 0
                            val each = state.reach?.papers.orEmpty()
                            if (readers > 0 && words.isEmpty() && filter.count == 0) item(key = "readers") {
                                Readers(readers, list.mapNotNull { p -> each[p.id]?.let { p to it } }.maxByOrNull { it.second }?.takeIf { list.size > 1 }, Modifier.padding(bottom = 12.dp).widthIn(max = 560.dp).animateItem(), open)
                            }
                            itemsIndexed(finds, { _, p -> p.id }) { i, p ->
                            val r = 26.dp
                            val above = if (i == 0) r else 0.dp
                            val below = if (i == finds.lastIndex) r else 0.dp
                            Column(Modifier.animateItem(fadeInSpec = null, placementSpec = tween(360, easing = Glide)).widthIn(max = 560.dp).clip(RoundedCornerShape(above, above, below, below)).background(c.card)) {
                                if (i > 0) Line(116.dp)
                                Mine(p, each[p.id] ?: 0, picked == p.id, going == p.id, { picked = if (picked == p.id) null else p.id }, { open(p) }, {
                                    editing = p
                                    changing = true
                                }) {
                                    if (going == null) scope.launch {
                                        going = p.id
                                        said = try {
                                            state.remove(p)
                                            "Deleted for everyone"
                                        } catch (e: Problem) {
                                            e.message
                                        }
                                        going = null
                                    }
                                }
                            }
                            }
                        }
                    }
                }
                TopFade(true)
            }
            Seek("Your uploads", page, text, {
                text = it
                rows.requestScrollToItem(0)
            }, filter.count, !list.isNullOrEmpty(), { sifting }, close) { sorting = true }
        }
        AnimatedVisibility(sorting, enter = fadeIn(tween(220)), exit = fadeOut(tween(200))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (Theme.dark) 0.2f else 0.064f)).clickable(null, null, onClickLabel = "Close") { sorting = false })
        }
        if (sorting || sifting) Sift(list.orEmpty(), filter, rememberStill(back), { sift.value }) {
            filter = it
            rows.requestScrollToItem(0)
        }
        Toast(said, back, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp))
        editing?.let { p ->
            key(p) {
                Composer(changing, grow, state, library, p.sem, back, p) { done ->
                    changing = false
                    if (done != null && done != p) said = "Changes saved"
                }
            }
        }
    }
}

@Composable
private fun Mine(p: Paper, readers: Int, on: Boolean, going: Boolean, pick: () -> Unit, open: () -> Unit, edit: () -> Unit, remove: () -> Unit) {
    val c = Theme.colors
    val turn by animateFloatAsState(if (on) 180f else 0f, tween(360, easing = Glide), label = "turn")
    val dim by animateFloatAsState(if (going) 0.4f else 1f, tween(220), label = "dim")
    Column(Modifier.graphicsLayer { alpha = dim }) {
        Row(Modifier.fillMaxWidth().press(pick).padding(start = 10.dp, end = 14.dp, top = 10.dp, bottom = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            FirstPage(p, Modifier.size(94.dp, 60.dp), 16.dp)
            Column(Modifier.weight(1f)) {
                Name(p.subject, p.course, Theme.type.strong)
                Label(p.detail, Theme.type.small, c.muted, Modifier.padding(top = 1.dp), maxLines = 1)
                Label(if (p.hidden) "Hidden, being checked" else "Sem ${p.sem}, ${ago(p.at)}", Theme.type.small, c.muted, maxLines = 1)
            }
            if (readers > 0) Row(Modifier.semantics(mergeDescendants = true) { contentDescription = "Opened by ${plural(readers, "student")}" }, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                Icon(Icons.eye, c.muted, 16.dp)
                Label("$readers", Theme.type.small.copy(fontWeight = Theme.type.strong.fontWeight), c.muted, Modifier.clearAndSetSemantics {}, maxLines = 1)
            }
            Icon(Icons.down, c.muted, 17.dp, Modifier.graphicsLayer { rotationZ = turn }.semantics { contentDescription = if (on) "Hide actions" else "Show actions" })
        }
        AnimatedVisibility(on, enter = expandVertically(tween(360, easing = Glide)) + fadeIn(tween(260, 60)), exit = shrinkVertically(tween(320, easing = Glide)) + fadeOut(tween(160))) {
            var sure by remember { mutableStateOf(false) }
            Column {
            if (readers > 0) Label("${plural(readers, "student")} opened your ${if (p.note) "notes" else "paper"}", Theme.type.strong.copy(fontSize = 15.sp), modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 2.dp, bottom = 12.dp))
            AnimatedContent(sure, Modifier.fillMaxWidth(), transitionSpec = { fadeIn(tween(300, 60)) togetherWith fadeOut(tween(160)) using SizeTransform(clip = false) }, label = "sure") { asking ->
                Row(melt().padding(start = 10.dp, end = 10.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
                    if (asking) {
                        Act("Keep it", c.ink, Modifier.weight(1f)) { sure = false }
                        Act("Delete for everyone", c.red, Modifier.weight(1.7f)) {
                            sure = false
                            remove()
                        }
                    } else {
                        Act("Open", c.ink, Modifier.weight(1f), open)
                        Act("Edit", c.ink, Modifier.weight(1f), edit)
                        Act("Delete", c.red, Modifier.weight(1f)) { sure = true }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun Act(text: String, color: Color, modifier: Modifier, onClick: () -> Unit) =
    Box(modifier.press(onClick).clip(Capsule()).background(Theme.colors.sunken).heightIn(min = 46.dp).padding(horizontal = 8.dp), Alignment.Center) {
        Label(text, Theme.type.strong.copy(fontSize = Theme.type.body.fontSize * 0.95f), color, maxLines = 1)
    }
