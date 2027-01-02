package com.stacq.ptu.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import com.stacq.ptu.ui.Toast
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import com.stacq.ptu.Last
import androidx.compose.foundation.clickable
import com.stacq.ptu.glass.GlassBar
import com.stacq.ptu.glass.overPaper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.stacq.ptu.data.Arriving
import com.stacq.ptu.data.Did
import com.stacq.ptu.data.Files
import com.stacq.ptu.data.Gone
import com.stacq.ptu.data.Library
import com.stacq.ptu.data.Paper
import com.stacq.ptu.data.Problem
import com.stacq.ptu.glass.GlassIconButton
import com.stacq.ptu.glass.GlassPane
import com.stacq.ptu.BuildConfig
import com.stacq.ptu.ui.Glide
import com.stacq.ptu.ui.Icon
import com.stacq.ptu.ui.Icons
import com.stacq.ptu.ui.Label
import com.stacq.ptu.ui.Solid
import com.stacq.ptu.ui.Theme
import com.stacq.ptu.ui.press
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Beside the pages and between them. */
val GAP = 12.dp
/** Free below the last page, for the bar. */
private val FLOOR = 130.dp
/** The bar on top, at the usual size of letters. */
private val BAR = 56.dp

@Composable
fun Reader(p: Paper, library: Library, files: Files, mine: Boolean, remove: suspend () -> Unit, read: () -> Unit, page: Int = 0, top: Float = 0f, mark: Boolean = true, stopped: (Last) -> Unit = {},
    art: ImageBitmap? = null, open: Boolean = true, grown: () -> Float = { 1f }, close: (String?) -> Unit,
) {
    val c = Theme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backdrop = rememberLayerBackdrop()
    // Where the first page starts: under the bar, with room between the two.
    val roof = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + (BAR * LocalDensity.current.fontScale.coerceAtLeast(1f)) + 26.dp
    // Drawn sharper than the screen so zooming in stays readable.
    val modest = remember { context.getSystemService(android.app.ActivityManager::class.java).isLowRamDevice }
    val width = (LocalWindowInfo.current.containerSize.width * if (modest) 1.2f else 1.8f).toInt().coerceIn(200, 2200)
    var progress by remember { mutableFloatStateOf(0f) }
    var file by remember { mutableStateOf<File?>(null) }
    var pages by remember { mutableStateOf<Pages?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf<Drawer?>(null) }
    var flagging by remember { mutableStateOf(false) }
    var again by remember { mutableIntStateOf(0) }
    var list by remember { mutableStateOf<LazyListState?>(null) }
    val pulled = remember { mutableStateOf(false) }
    val peek = remember { mutableIntStateOf(-1) }
    // Opened from a search, the keyboard would stay over the pages.
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { focus.clearFocus() }
    BackHandler(open) { if (flagging) flagging = false else if (menu != null) menu = null else close(null) }

    // Nothing heavy happens while the page grows; the picture from the card stands in for it.
    val still by remember { derivedStateOf { grown() == 1f } }
    var shown by remember { mutableStateOf(false) }
    if (still && pages != null) SideEffect { shown = true }
    // Looked at, not only tapped by mistake.
    LaunchedEffect(shown) {
        if (shown) {
            delay(2000)
            read()
        }
    }

    LaunchedEffect(again) {
        problem = null
        var a: Arriving? = null
        try {
            val here = withContext(Dispatchers.IO) { files.have(p) }
            if (here != null) {
                val doc = files.opened { Pages.of(here, page) }
                pages = doc
                file = here
                doc.begin(page, width)
                doc.measure()
            } else {
                // Shown from the parts that are here, while the rest still comes.
                val on = withContext(Dispatchers.IO) { files.hold(p) }
                a = on
                val told = launch { on.progress.collect { progress = it } }
                val gone = launch { on.stalled.collect { if (it && pages != null) said = "Waiting for the internet." } }
                val early = try { files.opened { Pages.of(on, context, page) } } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w("Stacq", "early: ${e.javaClass.simpleName}: ${e.message}"); null }
                pages = early
                on.patient = early != null
                if (early != null) launch { early.begin(page, width) }
                val f = files.get(p) {}
                told.cancel()
                gone.cancel()
                if (early == null) pages = files.opened { Pages.of(f, page) }
                file = f
                if (early == null) pages?.measure() else early.settle(f)
            }
        } catch (e: Problem) {
            problem = e.message
            if (e is Gone) library.forget(p)
        } catch (_: IOException) {
            problem = "This file is damaged and cannot be opened."
        } catch (_: SecurityException) {
            problem = "This file is locked with a password."
        } finally {
            a?.let(files::drop)
        }
    }
    DisposableEffect(Unit) { onDispose { pages?.let { files.work.launch { it.close() } } } }
    // A file that opens at once shows no ring at all.
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(700); slow = true }
    LaunchedEffect(said) {
        if (said != null) {
            delay(2400)
            said = null
        }
    }

    fun act(work: suspend () -> Unit) {
        scope.launch {
            try {
                work()
            } catch (e: Problem) {
                said = e.message
            }
        }
    }

    // Reading may start before all of it is here. Passing it on may not.
    suspend fun whole(): File {
        if (file == null) said = "Getting the rest of it."
        return file ?: files.get(p) {}
    }

    Box(Modifier.fillMaxSize().background(c.bg)) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(c.bg)) {
            val doc = pages
            if (doc != null && (shown || still)) Box(Modifier.fillMaxSize().graphicsLayer {
                // It rides exactly where its picture does, so nobody sees one become the other.
                val t = grown()
                val s = if (art == null) 1f else (size.width - 24.dp.toPx() * t) / (size.width - 24.dp.toPx())
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                scaleX = s
                scaleY = s
                if (art != null) {
                    translationX = 12.dp.toPx() * (t - s)
                    translationY = roof.toPx() * (t - s)
                }
            }) { Sheets(doc, width, page, top, mark, art, roof, { pulled.value }, { peek.intValue }, { list = it }) { sheet, down, middle -> stopped(Last(p.id, sheet, down, middle, doc.count)) } }
            if (art != null) Ghost(art, grown, roof) { if (!shown) 1f else ((1 - grown()) * 4).coerceIn(0f, 1f) }
            if (still && (problem != null || slow && doc?.begun != true)) Column(Modifier.align(Alignment.Center).padding(36.dp).clip(com.kyant.shapes.RoundedRectangle(30.dp)).background(c.card).padding(20.dp), Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally) {
                if (problem == null) {
                    val ink = c.ink
                    val track = c.sunken
                    Spacer(Modifier.size(54.dp).semantics { contentDescription = "Opening" }.graphicsLayer { rotationZ = -90f }.ring(track, ink) { progress })
                } else {
                    Label(problem!!, Theme.type.strong, align = TextAlign.Center)
                    Solid("Try again") { again++ }
                }
            }
        }

        AnimatedVisibility(still && open, Modifier.fillMaxSize(), enter = fadeIn(tween(260)), exit = fadeOut(tween(110))) { Box(Modifier.fillMaxSize()) {
        pages?.takeIf { it.count > 1 }?.let { doc -> list?.let { Grip(it, doc, roof, FLOOR, backdrop, { on -> pulled.value = on }) { i -> peek.intValue = i } } }
        Row(Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            GlassIconButton(Icons.close, "Close", { close(null) }, backdrop, boost = overPaper())
            GlassBar(backdrop, Modifier.weight(1f), overPaper()) {
                Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 20.dp, vertical = 5.dp), Arrangement.Center) {
                    val head = Theme.type.strong.copy(lineHeight = Theme.type.small.lineHeight)
                    Row {
                        Label(p.subject, head, modifier = Modifier.weight(1f, false), maxLines = 1)
                        if (p.part > 0) Label(", Unit ${p.part}", head, maxLines = 1)
                    }
                    Label("${p.topic.ifEmpty { p.detail }}, by ${p.by}", Theme.type.small.copy(lineHeight = Theme.type.tiny.lineHeight * 1.2f), c.ink.copy(alpha = 0.78f), maxLines = 1)
                }
            }
            GlassIconButton(Icons.warn, "Report", { menu = null; flagging = true }, backdrop, tint = c.red, boost = overPaper())
        }

        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            Toast(said, backdrop)
            // As clear as the top. Its glass thickens only under words.
            val thick = animateFloatAsState(if (menu != null) 0.45f else 0f, tween(240), label = "thick")
            GlassBar(backdrop, Modifier.width(if (mine) 284.dp else 224.dp), overPaper(), 32.dp, { thick.value }) {
                Column {
                    val name = "${p.subject} ${p.detail}.pdf".replace(Regex("[\\\\/:*?\"<>|]"), " ")
                    fun pass(what: Intent) = try {
                        context.startActivity(Intent.createChooser(what, null))
                    } catch (_: ActivityNotFoundException) {
                        said = "No app can take this."
                    }
                    AnimatedVisibility(menu != null, enter = expandVertically(tween(340, easing = Glide)) + fadeIn(tween(240, 50)), exit = androidx.compose.animation.shrinkVertically(tween(280, easing = Glide)) + fadeOut(tween(130))) {
                        // What was last asked stays while it goes.
                        var last by remember { mutableStateOf(menu) }
                        menu?.let { last = it }
                        if (last == Drawer.Send) Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 10.dp)) {
                            Choice(Icons.link, "Send a link", "Opens right in Stacq") {
                                menu = null
                                // Their chat shows the name of the paper above the link.
                                pass(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "${p.subject}, ${p.detail}\n${BuildConfig.FILES}/p/${p.id}"))
                            }
                            Choice(Icons.paper, "Send the PDF", "Works without Stacq") {
                                menu = null
                                act {
                                    val f = whole()
                                    val copy = File(File(context.cacheDir, "send").apply { mkdirs() }, name)
                                    withContext(Dispatchers.IO) { f.copyTo(copy, overwrite = true) }
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", copy)
                                    pass(Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                                }
                            }
                        }
                        else Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 10.dp)) {
                            Label("Delete this for everyone?", Theme.type.small, c.ink.copy(alpha = 0.7f), Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                            Box(
                                Modifier.fillMaxWidth().press {
                                    menu = null
                                    act {
                                        remove()
                                        close("Deleted for everyone")
                                    }
                                }.heightIn(min = 46.dp).padding(horizontal = 14.dp),
                                Alignment.CenterStart,
                            ) { Label("Delete it", Theme.type.strong, c.red) }
                        }
                    }
                    Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                        val saved = library.isSaved(p)
                        Tool(if (saved) Icons.savedOn else Icons.saved, if (saved) "Remove from saved" else "Save") { library.toggleSaved(p) }
                        if (Build.VERSION.SDK_INT >= 29) Tool(Icons.save, "Download") {
                            act {
                                files.export(whole(), name)
                                library.tell(Did.Downloaded, p)
                                said = Did.Downloaded.words
                            }
                        }
                        Tool(Icons.send, "Send to others") { menu = if (menu == Drawer.Send) null else Drawer.Send }
                        if (mine) Tool(Icons.bin, "Delete") { menu = if (menu == Drawer.Delete) null else Drawer.Delete }
                    }
                }
            }
        }
        if (flagging) Box(Modifier.fillMaxSize().clickable(null, null, onClickLabel = "Close") { flagging = false })
        Popup(flagging, androidx.compose.ui.graphics.TransformOrigin(0.93f, 0f), Modifier.align(Alignment.TopEnd), backdrop) { behind ->
            Reasons(behind) { reason ->
                flagging = false
                act {
                    library.report(p, reason)
                    said = "Reported. Thank you."
                }
            }
        }
        } }
    }
}

private fun Modifier.ring(track: Color, ink: Color, at: () -> Float) = drawBehind {
    val s = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
    drawArc(track, 0f, 360f, false, style = s)
    drawArc(ink, 0f, 360f * at().coerceAtLeast(0.04f), false, style = s)
}

/** What the bar at the bottom is opened for. */
private enum class Drawer { Send, Delete }

@Composable
private fun Choice(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, sub: String, go: () -> Unit) =
    Row(Modifier.fillMaxWidth().press(go).heightIn(min = 54.dp).padding(horizontal = 14.dp, vertical = 5.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
        Icon(icon, Theme.colors.ink, 22.dp)
        Column {
            Label(name, Theme.type.strong, maxLines = 1)
            Label(sub, Theme.type.small, Theme.colors.ink.copy(alpha = 0.7f), maxLines = 1)
        }
    }

@Composable
private fun Tool(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) =
    Box(Modifier.size(52.dp).press(onClick).clip(Capsule()).semantics { contentDescription = label }, Alignment.Center) { Icon(icon, Theme.colors.ink, 24.dp) }

/** The picture of the first page, on its way from the card to where the real page will be. */
@Composable
private fun Ghost(art: ImageBitmap, grown: () -> Float, roof: Dp, seen: () -> Float) = Box(Modifier.fillMaxWidth().aspectRatio(1f / 1.414f).graphicsLayer {
    val t = grown()
    alpha = seen()
    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
    scaleX = 1 - 24.dp.toPx() / size.width * t
    scaleY = scaleX
    translationX = 12.dp.toPx() * t
    translationY = roof.toPx() * t
    shape = com.kyant.shapes.RoundedRectangle(10.dp)
    clip = true
}.background(Color.White)) { Image(art, null, Modifier.fillMaxWidth(), Alignment.TopCenter, ContentScale.FillWidth) }

/** The pages, one under another. Two fingers zoom; when zoomed, one finger moves around. It opens at [top] of page [from], and with [mark] shows the place for a moment. */
@Composable
private fun Sheets(doc: Pages, width: Int, from: Int, top: Float, mark: Boolean, art: ImageBitmap?, roof: Dp, pulled: () -> Boolean, peek: () -> Int, has: (LazyListState) -> Unit, rests: (Int, Float, Int) -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(
        Modifier.fillMaxSize().clipToBounds().pointerInput(Unit) {
            // Seen before the list, so zooming never turns into scrolling.
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                do {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    val two = e.changes.count { it.pressed } > 1
                    if (two || scale > 1.01f) {
                        val before = scale
                        val after = if (two) (before * e.calculateZoom()).coerceIn(1f, 5f) else before
                        val centre = if (two) e.calculateCentroid(useCurrent = false) - Offset(size.width / 2f, size.height / 2f) else Offset.Zero
                        val pan = e.calculatePan()
                        val limX = size.width * (after - 1) / 2
                        val limY = size.height * (after - 1) / 2
                        val wanted = (shift - centre) * (after / before) + centre + pan
                        val kept = Offset(wanted.x.coerceIn(-limX, limX), wanted.y.coerceIn(-limY, limY))
                        // At the top or bottom edge, let one finger scroll on to the next page.
                        val edge = !two && kept.y == shift.y && kotlin.math.abs(pan.y) > kotlin.math.abs(pan.x)
                        shift = kept
                        scale = after
                        if (!edge) e.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                } while (e.changes.any { it.pressed })
            }
        }
    ) {
        val density = LocalDensity.current
        val list = rememberSaveable(saver = LazyListState.Saver) {
            val start = from.coerceIn(0, (doc.count - 1).coerceAtLeast(0))
            val tall = with(density) { (constraints.maxWidth - 24.dp.toPx()) * (doc.shapes.getOrNull(start) ?: 1f) }
            LazyListState(start, with(density) { (tall * top - if (mark) 16.dp.toPx() else 0f).toInt().coerceAtLeast(0) })
        }
        LaunchedEffect(list) { has(list) }
        LaunchedEffect(doc, width) {
            doc.follow(width) {
                val seen = list.layoutInfo.visibleItemsInfo
                val at = list.firstVisibleItemIndex
                Look(seen.firstOrNull()?.index ?: at, seen.lastOrNull()?.index ?: at, !list.lastScrolledBackward, list.isScrollInProgress, pulled(), peek())
            }
        }
        val here = remember { Animatable(if (mark && top > 0f) 1f else 0f) }
        LaunchedEffect(Unit) {
            delay(1500)
            here.animateTo(0f, tween(900))
        }
        // Told each time the pages come to rest, so the place is kept however the app is left.
        LaunchedEffect(list) {
            // A jump moves them without ever being seen to move, so the place itself is watched too.
            snapshotFlow { if (list.isScrollInProgress || pulled() || list.layoutInfo.visibleItemsInfo.isEmpty()) null else list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }.collect { rest ->
                if (rest == null) return@collect
                val seen = list.layoutInfo.visibleItemsInfo
                val first = seen.find { it.index == list.firstVisibleItemIndex } ?: return@collect
                val middle = (list.layoutInfo.viewportStartOffset + list.layoutInfo.viewportEndOffset) / 2
                // The end of the last page cannot be brought to the middle.
                val page = if (!list.canScrollForward) doc.shapes.lastIndex else seen.minBy { maxOf(it.offset - middle, middle - it.offset - it.size, 0) }.index
                rests(first.index, (list.firstVisibleItemScrollOffset.toFloat() / first.size.coerceAtLeast(1)).coerceIn(0f, 1f), page)
            }
        }
        LazyColumn(
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = shift.x
                translationY = shift.y
            }, list,
            contentPadding = PaddingValues(start = GAP, end = GAP, top = roof, bottom = FLOOR), verticalArrangement = Arrangement.spacedBy(GAP),
        ) {
            items(doc.count) { i ->
                // Only this page is done again when its picture comes, not its neighbours.
                val seen by remember(doc, i) { derivedStateOf { doc.sharp[i] ?: doc.small[i] ?: doc.tiny[i] } }
                val ready = remember { seen != null }
                Box(Modifier.fillMaxWidth().aspectRatio(1f / doc.shapes[i]).clip(com.kyant.shapes.RoundedRectangle(10.dp)).background(Color.White).semantics { contentDescription = "Page ${i + 1} of ${doc.count}" }) {
                    val clear by animateFloatAsState(if (seen != null) 1f else 0f, tween(if (ready || pulled()) 0 else 200), label = "page")
                    if (i == 0 && art != null && clear < 1f) Image(art, null, Modifier.fillMaxWidth(), Alignment.TopCenter, ContentScale.FillWidth)
                    seen?.let { Image(it, null, Modifier.fillMaxSize().graphicsLayer { alpha = clear }, contentScale = ContentScale.Fit) }
                    if (i == from) Box(Modifier.fillMaxSize().drawBehind {
                        if (here.value > 0f) drawRoundRect(Color.Black, Offset(4.dp.toPx(), size.height * top - 5.dp.toPx()), Size(size.width - 8.dp.toPx(), 30.dp.toPx()), CornerRadius(8.dp.toPx()), alpha = 0.13f * here.value)
                    })
                }
            }
        }
    }
}
