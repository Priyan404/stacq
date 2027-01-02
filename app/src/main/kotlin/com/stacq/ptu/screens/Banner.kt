package com.stacq.ptu.screens

import androidx.compose.runtime.remember
import com.stacq.ptu.ui.whole
import com.stacq.ptu.ui.joined
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.TextUnit
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.stacq.ptu.R
import com.stacq.ptu.StacqState
import com.stacq.ptu.data.Library
import com.stacq.ptu.data.Paper
import com.stacq.ptu.data.ago
import com.stacq.ptu.data.terms
import com.stacq.ptu.ui.FirstPage
import com.stacq.ptu.ui.Glide
import com.stacq.ptu.ui.Label
import com.stacq.ptu.ui.Theme
import com.stacq.ptu.ui.press
import com.stacq.ptu.ui.pulse
import com.stacq.ptu.ui.short
import java.util.Calendar
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal fun greeting(hour: Int) = when (hour) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    else -> "Good evening"
}

private val INK = Color(0xFF0C0C0F)
private val GOLD = Color(0xFFFFB20A)

/** How a banner is painted. The only places in the app with colour. */
private enum class Coat(@DrawableRes val art: Int, val ground: Color, val ink: Color, val pill: Color, val onPill: Color) {
    Paper(R.drawable.ad_paper, Color(0xFF1546E6), Color.White, Color.White, INK),
    Notes(R.drawable.ad_notes, Color(0xFF0A7048), Color.White, Color.White, INK),
    Welcome(R.drawable.ad_welcome, Color(0xFFE0380E), Color.White, Color.White, INK),
    Missing(R.drawable.ad_progress, Color(0xFF131316), Color.White, GOLD, INK),
    Find(R.drawable.ad_find, Color(0xFFD4D4DB), INK, INK, Color.White),
    Share(R.drawable.ad_share, Color(0xFF64101B), Color.White, GOLD, INK),
}

private class Ad(val key: String, val coat: Coat, val over: String, val head: String, val act: String, val paper: Paper? = null, val go: () -> Unit)

/** How long something shared counts as new here. */
private const val NEW = 14L * 86_400_000
private const val STAY = 5200L
/** How long the banners wait for the papers, so that any of them can be the first. */
private const val WAIT = 900L

/** The order of the banners and the two papers on them: others each time the student comes to Home. */
private object Turn {
    var seed by mutableIntStateOf(Random.nextInt())
    var at = System.currentTimeMillis()
    /** What came first last time, then the papers that were shown. */
    var last: List<String>? = null

    fun next(front: String) {
        last = front.split(' ')
        at = System.currentTimeMillis()
        seed = Random.nextInt()
    }
}

/**
 * The one paper of [list] that gets a banner: any of the new ones, or of all if none is new, but not
 * one of [last] time while there are others. One that was shared after [came] goes before all.
 */
internal fun pick(list: List<Paper>, seed: Int, last: List<String>, came: Long, now: Long): Paper? {
    list.filter { it.at > came }.maxByOrNull { it.at }?.let { return it }
    val new = list.filter { it.at > now - NEW }.ifEmpty { list }
    // By id, so that one more in the list does not change which it is.
    return new.filter { it.id !in last }.ifEmpty { new }.minByOrNull { Random(seed xor it.id.hashCode()).nextFloat() }
}

/** Where a banner stands in the order of [seed]. Each has a place of its own, so one that comes later does not move the others. The one that was first [last] time goes to the end. */
internal fun place(key: String, seed: Int, last: String?): Float = Random(seed * 31 + key.hashCode()).nextFloat() + if (key == last) 1f else 0f

/**
 * Banners that take turns at the top of home, in a new order each time. One is a question paper and
 * one is study material, never more; the others lead to what the app can do.
 */
@Composable
fun Banners(
    state: StacqState, library: Library, sem: Int, awake: Boolean, gone: () -> Float, modifier: Modifier,
    open: (Paper) -> Unit, papers: () -> Unit, department: () -> Unit, find: () -> Unit, share: () -> Unit,
) {
    val all = library.papers(sem)
    val own = library.papers(state.sem)
    val hour by produceState(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        while (true) {
            delay(30_000)
            value = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        }
    }
    val listed = state.office?.lists?.get(state.course).orEmpty()
    var counted by remember { mutableStateOf(false) }
    val missing by produceState<Int?>(null, state.course, sem, all, listed) {
        value = all?.let { l -> withContext(Dispatchers.Default) { terms(state.course, l, listed).find { it.sem == sem }?.takeIf { it.all > 0 }?.let { it.all - it.have } } }
        if (all != null) counted = true
    }
    if (Turn.last == null) Turn.last = state.front.split(' ')
    val fresh = remember(all, own, Turn.seed) {
        val now = System.currentTimeMillis()
        val here = (own.orEmpty() + all.orEmpty()).distinctBy { it.id }
        here.partition { !it.note }.toList().mapNotNull { pick(it, Turn.seed, Turn.last.orEmpty(), Turn.at - 60_000, now) }
    }
    val next = buildList {
        for (p in fresh) add(Ad(p.id, if (p.note) Coat.Notes else Coat.Paper, lead(p), p.subject, if (p.note) "Read it" else "Open paper", p) { open(p) })
        add(Ad("welcome", Coat.Welcome, "${greeting(hour)}, ${state.name.trim().substringBefore(' ')}", "Let’s learn together.", "Browse papers", go = papers))
        missing?.let { n ->
            add(Ad("missing", Coat.Missing, "Semester $sem", if (n == 0) "Every paper is here." else if (n == 1) "One paper still missing." else "$n papers still missing.", if (n == 0) "Have a look" else "See which", go = department))
        }
        add(Ad("find", Coat.Find, "Find in papers", "Search inside every paper.", "Try it", go = find))
        add(Ad("share", Coat.Share, "Help your juniors", "Got last year’s paper?", "Share it", go = share))
    }.sortedBy { place(it.key, Turn.seed, Turn.last?.firstOrNull()) }
    // Changed while nobody sees it: as Stacq is left, and as another tab is opened.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { Turn.next(state.front) }
    DisposableEffect(Unit) { onDispose { Turn.next(state.front) } }

    val d = LocalDensity.current
    val grown = d.fontScale.coerceIn(1f, 1.1f)
    val tall = (198 * grown).dp
    var ready by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(counted) {
        if (!counted) delay(WAIT)
        ready = true
    }
    // One column for both, so that what is inside arrives with the page only once.
    Column(modifier) {
        if (ready) key(Turn.seed) { Turning(next, fresh, tall, grown, awake, gone) { first -> state.front = (listOf(first) + fresh.map { it.id }).joinToString(" ") } }
        else {
            Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(tall).pulse(RoundedRectangle(32.dp)))
            Spacer(Modifier.height(19.dp))
        }
    }
}

private fun lead(p: Paper): String {
    val new = System.currentTimeMillis() - p.at < NEW
    return when {
        p.unit.isNotEmpty() -> if (new) "New, ${p.unit}" else p.unit
        p.note -> if (new) "New ${p.type.lowercase()}, ${ago(p.at)}" else p.type
        else -> (if (new) "New, " else "") + "${short(p.type)} ${p.year}"
    }
}

@Composable
private fun Turning(next: List<Ad>, fresh: List<Paper>, tall: Dp, grown: Float, awake: Boolean, gone: () -> Float, first: (String) -> Unit) {
    val opened = remember { System.currentTimeMillis() - 60_000 }

    var ads by remember { mutableStateOf(next) }
    // So many pages that nobody reaches an end.
    val start = { n: Int -> n * 2000 }
    val pager = rememberPagerState(start(next.size)) { Int.MAX_VALUE / 4 }
    val keys = next.map { it.key }
    LaunchedEffect(keys) {
        first(keys.first())
        val before = ads.map { it.key }
        if (before == keys) return@LaunchedEffect
        // The one on show stays where it is while the others are put in order around it.
        val at = keys.indexOf(before[pager.currentPage % before.size]).coerceAtLeast(0)
        ads = next
        pager.requestScrollToPage(start(keys.size) + at)
        // Something was shared just now: show it.
        val new = keys.indexOf(fresh.firstOrNull { it.id !in before && it.at > opened }?.id)
        if (new >= 0) {
            delay(500)
            pager.animateScrollToPage(start(keys.size) + if (new < at) new + keys.size else new, animationSpec = tween(760, easing = Glide))
        }
    }
    // The words may change while the banners stay the same ones.
    val live = if (ads.map { it.key } == keys) next else ads

    val context = LocalContext.current
    val still = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f ||
            (context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager).isTouchExplorationEnabled
    }
    val held by pager.interactionSource.collectIsDraggedAsState()
    val life = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(awake, held, keys) {
        if (awake && !held && !still) life.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(STAY)
                if (!pager.isScrollInProgress) pager.animateScrollToPage(pager.currentPage + 1, animationSpec = tween(820, easing = Glide))
            }
        }
    }

    // The words share the banner with a picture, so the very largest letters are held back a little.
    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, grown)) {
        HorizontalPager(pager, Modifier.fillMaxWidth().height(tall), contentPadding = PaddingValues(horizontal = 16.dp), pageSpacing = 10.dp, beyondViewportPageCount = 1) { page ->
            Banner(live[page % live.size], gone) { pager.getOffsetDistanceInPages(page) }
        }
    }
    Dots(live.size, pager.targetPage % live.size)
}

/** What is left of a banner whose top [gone] pixels have been scrolled away, with all its corners round. */
private class Rolled(private val gone: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val left = (size.height - gone).coerceAtLeast(1f)
        val round = RoundedRectangle(with(density) { minOf(32.dp, (left / 2).toDp()) }).createOutline(Size(size.width, left), layoutDirection, density)
        return if (gone <= 0f) round else Outline.Generic(Path().apply { addOutline(round); translate(Offset(0f, gone)) })
    }
}

/** The largest letters in which no word is cut or broken in two. */
private object Whole : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit =
        ((28 downTo 18).firstOrNull { performLayout(constraints, text, it.sp).whole() } ?: 17).sp

    override fun equals(other: Any?) = other === this
    override fun hashCode() = 17
}

/** It never goes under the header, where the page fades to white: it rolls up below it instead. */
@Composable
private fun Banner(ad: Ad, gone: () -> Float, away: () -> Float) {
    val coat = ad.coat
    Box(Modifier.fillMaxSize().press(ad.go).semantics(mergeDescendants = true) { role = Role.Button }.graphicsLayer {
        val g = gone().coerceIn(0f, size.height)
        shape = Rolled(g)
        clip = true
        alpha = ((size.height - g) / 64.dp.toPx()).coerceIn(0f, 1f)
    }.background(coat.ground)) {
        // What is on it follows at half the speed, and is gone before the edge cuts far into it.
        Box(Modifier.fillMaxSize().graphicsLayer {
            val g = gone().coerceIn(0f, size.height)
            translationY = g * 0.5f
            alpha = (1f - (g / size.height - 0.36f) / 0.32f).coerceIn(0f, 1f)
        }) {
            Image(painterResource(coat.art), null, Modifier.fillMaxSize(), Alignment.CenterEnd, ContentScale.Crop)
            ad.paper?.let { p -> if (p.note) Notebook(p, away) else Clipped(p, away) }
            Column(Modifier.fillMaxHeight().fillMaxWidth(if (ad.paper?.note == true) 0.52f else if (coat == Coat.Find && LocalConfiguration.current.screenWidthDp < 390) 0.46f else if (ad.paper != null) 0.55f else 0.60f).padding(start = 22.dp, top = 20.dp, bottom = 18.dp).graphicsLayer { translationX = away() * 26.dp.toPx() }) {
                Label(ad.over, Theme.type.strong.copy(fontSize = 14.sp, lineHeight = 18.sp), coat.ink, maxLines = 2)
                Box(Modifier.weight(1f).padding(top = 5.dp, bottom = 8.dp)) {
                    BasicText(
                        remember(ad.head) { joined(ad.head) }, style = Theme.type.hero.copy(color = coat.ink, fontSize = 28.sp, lineHeight = 1.06.em(), letterSpacing = (-0.9).sp), maxLines = 3, overflow = TextOverflow.Ellipsis,
                        autoSize = Whole,
                    )
                }
                Box(Modifier.clip(Capsule()).background(coat.pill).heightIn(min = 38.dp).padding(horizontal = 16.dp), Alignment.Center) {
                    Label(ad.act, Theme.type.strong.copy(fontSize = 15.sp, lineHeight = 19.sp), coat.onPill, maxLines = 1)
                }
            }
        }
    }
}

/** A question paper: its page hangs from a clip and reaches past the lower edge. */
@Composable
private fun BoxScope.Clipped(p: Paper, away: () -> Float) = Box(
    Modifier.align(Alignment.TopEnd).padding(end = 26.dp, top = 38.dp).wrapContentHeight(Alignment.Top, true).graphicsLayer {
        translationX = away() * 46.dp.toPx()
        rotationZ = 7f
    }.fillMaxWidth(0.37f).aspectRatio(0.56f),
) {
    Sheet(p, Modifier.fillMaxSize(), RoundedRectangle(9.dp))
    Image(painterResource(R.drawable.ad_clip), null, Modifier.align(Alignment.TopCenter).offset(y = (-31).dp).width(96.dp).aspectRatio(1.5f))
}

/** Study material: its page is the front of a spiral notebook that leans the other way. */
@Composable
private fun BoxScope.Notebook(p: Paper, away: () -> Float) = Box(
    Modifier.align(Alignment.TopEnd).padding(end = 16.dp, top = 24.dp).wrapContentHeight(Alignment.Top, true).graphicsLayer {
        translationX = away() * 46.dp.toPx()
        rotationZ = -7f
    }.fillMaxWidth(0.37f).aspectRatio(0.56f),
) {
    val edge = RoundedCornerShape(3.dp, 12.dp, 12.dp, 3.dp)
    // The sheets under the first, and the cover at the back.
    Sheet(null, Modifier.fillMaxSize().offset(7.dp, 5.dp), edge, Color(0xFFFFB20A))
    Box(Modifier.fillMaxSize().offset(3.5.dp, 2.5.dp).clip(edge).background(Color(0xFFD9DEDB)))
    // The page leaves room for the holes.
    Sheet(p, Modifier.fillMaxSize(), edge, lift = 2.dp, margin = 13.dp)
    // One ring to every 27.5 dp, as they are drawn in the picture.
    Image(painterResource(R.drawable.ad_rings), null, Modifier.align(Alignment.TopStart).offset(x = (-17).dp, y = 2.dp).wrapContentHeight(Alignment.Top, true).size(34.dp, 220.dp))
}

@Composable
private fun Sheet(p: Paper?, modifier: Modifier, shape: Shape, color: Color = Color.White, lift: Dp = 20.dp, margin: Dp = 0.dp) =
    Box(modifier.graphicsLayer {
        shadowElevation = lift.toPx()
        this.shape = shape
        clip = true
    }.background(color)) { if (p != null) FirstPage(p, Modifier.fillMaxSize().padding(start = margin), 0.dp) }

private fun Double.em() = androidx.compose.ui.unit.TextUnit(toFloat(), androidx.compose.ui.unit.TextUnitType.Em)

@Composable
private fun Dots(count: Int, at: Int) = Row(Modifier.fillMaxWidth().padding(top = 12.dp).clearAndSetSemantics {}, Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
    val ink = Theme.colors.ink
    repeat(count) { i ->
        val on by animateFloatAsState(if (i == at) 1f else 0f, tween(420, easing = Glide), label = "dot")
        // Read only while setting out and drawing, so the page is not composed again for each step.
        Box(
            Modifier.layout { m, _ ->
                val p = m.measure(Constraints.fixed(lerp(7.dp.toPx(), 22.dp.toPx(), on).roundToInt(), 7.dp.roundToPx()))
                layout(p.width, p.height) { p.place(0, 0) }
            }.graphicsLayer { alpha = lerp(0.2f, 1f, on) }.clip(Capsule()).background(ink),
        )
    }
}
