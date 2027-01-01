package com.stacq.ptu.screens

import com.stacq.ptu.data.brief
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.RoundedRectangle
import com.stacq.ptu.StacqState
import com.stacq.ptu.data.isNew
import com.stacq.ptu.data.programmes
import com.stacq.ptu.data.yearsOf
import com.stacq.ptu.glass.GlassIconButton
import com.stacq.ptu.glass.GlassPane
import com.stacq.ptu.ui.Icon
import com.stacq.ptu.ui.Icons
import com.stacq.ptu.ui.Label
import com.stacq.ptu.ui.Theme
import com.stacq.ptu.ui.press
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.stacq.ptu.Gate
import com.stacq.ptu.data.COLLEGE
import com.stacq.ptu.data.Problem
import com.stacq.ptu.ui.Field
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import java.util.Calendar
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private enum class Step { Splash, Welcome, Login, Email, Verify, Name, Programme, Course, Year }

private fun firstStep(gate: Gate) = when (gate) {
    Gate.Unverified -> Step.Verify
    Gate.NoName -> Step.Name
    Gate.NoCourse -> Step.Programme
    else -> Step.Welcome
}

/**
 * One drop of glass runs through all of this: it sweeps the name into view,
 * falls to become the first button, then reshapes into each step after it.
 */
@Composable
fun Onboarding(state: StacqState, skipSplash: Boolean, onOpened: () -> Unit) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableStateOf(if (skipSplash) firstStep(state.gate) else Step.Splash) }
    var programme by rememberSaveable { mutableStateOf(0) }
    var branch by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Message?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var mail by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val activity = LocalActivity.current
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val backdrop = rememberLayerBackdrop()
    val born = remember { Animatable(if (skipSplash) 1f else 0f) }
    val sweep = remember { Animatable(if (skipSplash) 1f else 0f) }
    val fall = remember { Animatable(if (skipSplash) 1f else 0f) }

    LaunchedEffect(Unit) {
        if (step != Step.Splash) return@LaunchedEffect
        val wait = launch {
            launch { born.animateTo(1f, spring(0.7f, 260f)) }
            delay(160)
            sweep.animateTo(1f, tween(950, easing = CubicBezierEasing(0.55f, 0f, 0.15f, 1f)))
        }
        // Something is missing here; it may have been filled in on another phone since.
        if (state.gate == Gate.NoCourse || state.gate == Gate.Ready && !state.named) try {
            withTimeoutOrNull(5000) { state.refresh() }
        } catch (_: Problem) {
            // Offline: carry on, saving the course will say so.
        }
        wait.join()
        if (state.gate != Gate.Ready) {
            step = firstStep(state.gate)
            launch { fall.animateTo(1f, spring(0.86f, 110f)) }
        }
        onOpened()
    }

    fun go(to: Step) {
        message = null
        step = to
    }

    fun attempt(work: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                work()
            } catch (e: Problem) {
                message = Message(e.message.orEmpty(), bad = true)
            } finally {
                busy = false
            }
        }
    }

    /** Signed in; go to whatever is still missing. Home opens by itself once nothing is. */
    suspend fun enter() {
        state.refresh()
        if (state.gate != Gate.Ready) go(firstStep(state.gate))
    }

    // Moves on by itself once the link has been opened, here or on any other device.
    LaunchedEffect(step) {
        if (step == Step.Verify) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                try {
                    if (state.auth.checkVerified()) enter()
                } catch (_: Problem) {
                    // Try again on the next round.
                }
                delay(4000)
            }
        }
    }

    fun back() {
        // Leaving these two means using another account.
        if (step == Step.Name || step == Step.Verify) attempt { state.signOut(context) }
        go(
            when (step) {
                Step.Year -> if (programmes[programme].branches.isEmpty()) Step.Programme else Step.Course
                Step.Course -> Step.Programme
                Step.Programme -> Step.Name
                Step.Name, Step.Email -> Step.Login
                Step.Verify -> Step.Email
                else -> Step.Welcome
            }
        )
    }
    BackHandler(step > Step.Welcome && !busy) { back() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenH = maxHeight
        val h = constraints.maxHeight.toFloat()
        val density = LocalDensity.current
        val ime = WindowInsets.ime
        val floor = WindowInsets.safeDrawing.getBottom(density)
        val wordY = h * 0.42f
        var wordW by remember { mutableFloatStateOf(0f) }

        // Everything the glass looks through.
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(c.bg)) {
            // A soft light that drifts as the steps go by.
            val drift by animateFloatAsState(step.ordinal.toFloat(), spring(1f, 30f), label = "light")
            val glow = if (Theme.dark) Color(0xFF26262C) else Color.White
            Box(Modifier.fillMaxSize().drawBehind {
                val at = Offset(size.width * (0.5f + 0.42f * sin(drift * 1.3f)), size.height * (0.44f + 0.05f * drift))
                drawRect(Brush.radialGradient(listOf(glow, glow.copy(alpha = 0f)), at, size.width * 0.95f))
            })

            // The name. Each letter clears as the drop passes over it.
            val named by animateFloatAsState(if (step <= Step.Welcome) 1f else 0f, spring(1f, 180f), label = "name")
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 32.dp).graphicsLayer {
                    translationY = wordY - 46.dp.toPx()
                    alpha = named
                    scaleX = 1f + 0.12f * (1 - named)
                    scaleY = scaleX
                    transformOrigin = TransformOrigin(0.5f, 0f)
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.onSizeChanged { wordW = it.width.toFloat() }.clearAndSetSemantics { if (step <= Step.Welcome) contentDescription = "Stacq" }) {
                    "Stacq".forEachIndexed { i, ch ->
                        Label("$ch", Theme.type.hero.copy(fontSize = 80.sp, lineHeight = 92.sp, letterSpacing = (-3.5).sp), modifier = Modifier.graphicsLayer {
                            val t = ((sweep.value * 1.35f - i * 0.2f) / 0.3f).coerceIn(0f, 1f)
                            alpha = t
                            translationX = -14.dp.toPx() * (1 - t)
                        })
                    }
                }
                AnimatedVisibility(
                    step == Step.Welcome,
                    enter = fadeIn(tween(500, 260)) + slideInVertically(spring(1f, 120f)) { it / 2 }, exit = fadeOut(tween(140)),
                ) {
                    Label(
                        "Question papers and notes for PTU, shared by its students.", Theme.type.body.copy(fontSize = 17.sp, lineHeight = 24.sp), c.muted,
                        Modifier.widthIn(max = 300.dp), TextAlign.Center,
                    )
                }
            }

            // The question for this step. It steps aside when the keyboard leaves no room.
            val cramped by remember(h) { derivedStateOf { ime.getBottom(density).let { it > 0 && h - it < with(density) { 600.dp.toPx() } } } }
            val words by animateFloatAsState(if (cramped) 0f else 1f, label = "words")
            AnimatedContent(
                step,
                Modifier.graphicsLayer { alpha = words }.fillMaxWidth().statusBarsPadding().padding(start = 26.dp, end = 26.dp, top = 84.dp),
                transitionSpec = {
                    val way = if (targetState > initialState) 1 else -1
                    (fadeIn(tween(380, 110)) + slideInHorizontally(spring(1f, 170f)) { it / 6 * way }) togetherWith
                        (fadeOut(tween(160)) + slideOutHorizontally(spring(1f, 260f)) { -it / 8 * way }) using SizeTransform(clip = false)
                },
                label = "words",
            ) { s ->
                val (head, sub) = when (s) {
                    Step.Splash, Step.Welcome -> "" to ""
                    Step.Login -> "Sign in" to "Use your @ptuniv.edu.in account."
                    Step.Email -> (if (creating) "Create your account" else "Welcome back") to "Use your @ptuniv.edu.in mail."
                    Step.Verify -> "Check your mail" to "Open the link we sent to ${state.mail}. This screen moves on by itself."
                    Step.Name -> "What's your name?" to "It shows on what you share. You can change it in settings."
                    Step.Programme -> "What are you studying?" to ""
                    Step.Course -> "Which course?" to ""
                    Step.Year -> "Which year?" to ""
                }
                Column(Modifier.fillMaxWidth()) {
                    if (head.isNotEmpty()) Label(head, Theme.type.hero, modifier = Modifier.semantics { heading() })
                    if (sub.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Label(sub, Theme.type.body, c.muted, Modifier.widthIn(max = 420.dp))
                    }
                }
            }
        }

        AnimatedVisibility(
            step > Step.Welcome && !busy,
            Modifier.statusBarsPadding().padding(start = 18.dp, top = 12.dp),
            enter = fadeIn() + scaleIn(spring(0.7f, 320f), 0.5f), exit = fadeOut() + scaleOut(),
        ) { GlassIconButton(Icons.back, "Back", ::back, backdrop) }

        // Controls at the bottom.
        val clarity by animateFloatAsState(if (step <= Step.Welcome) 1f else 0f, spring(1f, 160f), label = "clarity")
        val radius by animateDpAsState(if (step == Step.Splash) 48.dp else if (step == Step.Welcome) 31.dp else 34.dp, spring(1f, 200f), label = "radius")
        GlassPane(
            backdrop,
            Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(18.dp).widthIn(max = 460.dp)
                .offset {
                    val up = 1 - fall.value
                    val rest = h - floor - (18 + 48).dp.toPx()
                    IntOffset(((wordW + 16.dp.toPx()) * (sweep.value - 0.5f) * up).roundToInt(), ((wordY - rest) * up).roundToInt())
                }
                .graphicsLayer {
                    scaleX = born.value
                    scaleY = born.value
                },
            radius, clarity,
        ) {
            AnimatedContent(
                step,
                transitionSpec = {
                    fadeIn(tween(300, 130)) togetherWith fadeOut(tween(130)) using
                        SizeTransform(clip = false) { _, _ -> spring(0.84f, 190f, IntSize.VisibilityThreshold) }
                },
                contentAlignment = Alignment.Center,
                label = "controls",
            ) { s ->
            when (s) {
                Step.Splash -> Spacer(Modifier.size(96.dp))

                Step.Welcome -> Box(Modifier.fillMaxWidth().press { go(Step.Login) }.height(62.dp), Alignment.Center) {
                    Label("Get started", Theme.type.title)
                }

                Step.Login -> Pane(message) {
                    Primary("Continue with Google", "Signing in", busy, {
                        val host = activity
                        if (host != null) attempt { if (state.auth.google(host)) enter() }
                    })
                    TextButton("Use email and password") { if (!busy) go(Step.Email) }
                }

                Step.Email -> Pane(message) {
                    val submit = {
                        attempt {
                            if (creating) state.auth.create(mail, password) else state.auth.signIn(mail, password)
                            password = ""
                            enter()
                        }
                    }
                    Field("name@$COLLEGE", mail, { mail = it; message = null }, ContentType.EmailAddress)
                    Spacer(Modifier.height(10.dp))
                    Field(
                        if (creating) "Password, 8 or more characters" else "Password", password, { password = it; message = null },
                        if (creating) ContentType.NewPassword else ContentType.Password, secret = true, last = true, onDone = submit,
                    )
                    Spacer(Modifier.height(14.dp))
                    Primary(if (creating) "Create account" else "Sign in", if (creating) "Creating" else "Signing in", busy, submit)
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        TextButton(if (creating) "I have an account" else "Create account") {
                            if (!busy) {
                                creating = !creating
                                message = null
                            }
                        }
                        if (!creating) TextButton("Forgot password?") {
                            attempt {
                                state.auth.resetPassword(mail)
                                message = Message("If that mail has an account, a reset link is on its way. Check spam too.")
                            }
                        }
                    }
                }

                Step.Verify -> Pane(message) {
                    Primary("Open mail app", "Sending", busy, {
                        try {
                            context.startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_EMAIL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (_: ActivityNotFoundException) {
                            message = Message("No mail app found. Open the link on any device; this screen moves on by itself.")
                        }
                    })
                    TextButton("Send the link again") {
                        attempt {
                            state.auth.sendLink()
                            message = Message("Sent again. Check spam too.")
                        }
                    }
                }

                Step.Name -> Pane(message) {
                    var name by rememberSaveable { mutableStateOf(if (state.named) state.name else state.suggested) }
                    val submit = {
                        attempt {
                            state.rename(name)
                            if (state.gate != Gate.Ready) go(Step.Programme)
                        }
                    }
                    Field("Your name", name, { name = it; message = null }, last = true, most = 40, onDone = submit)
                    Spacer(Modifier.height(14.dp))
                    Primary("Continue", "Saving", busy, submit)
                    Spacer(Modifier.height(12.dp))
                }

                Step.Programme -> Choices(programmes.map { it.name }, screenH * 0.6f, message, busy) {
                    programme = it
                    branch = null
                    go(if (programmes[it].branches.isEmpty()) Step.Year else Step.Course)
                }

                Step.Course -> Choices(programmes[programme].branches.map(::brief), screenH * 0.6f, message, busy, { isNew(programmes[programme].branches[it]) }) {
                    branch = programmes[programme].branches[it]
                    go(Step.Year)
                }

                Step.Year -> Choices(
                    listOf("First year", "Second year", "Third year", "Fourth year").take(yearsOf(branch ?: programmes[programme].name)), screenH * 0.6f,
                    message, busy,
                ) { attempt { state.finishSetup(branch ?: programmes[programme].name, thisSem(it + 1)) } }
            }
            }
        }
    }
}

/** July to December is the odd half of the college year. Settings can change it. */
private fun thisSem(year: Int) = year * 2 - if (Calendar.getInstance().get(Calendar.MONTH) >= Calendar.JULY) 1 else 0

private class Message(val text: String, val bad: Boolean = false)

@Composable
private fun Pane(message: Message?, content: @Composable ColumnScope.() -> Unit) =
        Column(
            Modifier.fillMaxWidth().clip(RoundedRectangle(34.dp)).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Notice(message)
            content()
        }

/** What went wrong, or what just happened. Read aloud when it appears. */
@Composable
private fun Notice(message: Message?) {
    var last by remember { mutableStateOf(message) }
    if (message != null) last = message
    AnimatedVisibility(message != null, enter = expandVertically(spring(0.8f, 400f)) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        val c = Theme.colors
        Label(
            last?.text.orEmpty(), Theme.type.body, if (last?.bad == true) c.red else c.ink,
            Modifier.fillMaxWidth().padding(bottom = 14.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun Primary(text: String, working: String, busy: Boolean, onClick: () -> Unit) {
    val c = Theme.colors
    Row(
        Modifier.fillMaxWidth().press { if (!busy) onClick() }.clip(RoundedRectangle(28.dp)).background(c.pen).height(56.dp),
        Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        if (busy) Spinner(c.onPen)
        Label(if (busy) working else text, Theme.type.strong, c.onPen)
    }
}

@Composable
private fun TextButton(text: String, onClick: () -> Unit) =
    Box(Modifier.press(onClick).heightIn(min = 48.dp).padding(horizontal = 6.dp), Alignment.Center) { Label(text, Theme.type.strong) }

@Composable
private fun Choices(
    options: List<String>, maxHeight: androidx.compose.ui.unit.Dp,
    message: Message?, busy: Boolean, fresh: (Int) -> Boolean = { false }, onPick: (Int) -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var picked by remember { mutableStateOf<Int?>(null) }
    // Saving failed: let them choose again.
    LaunchedEffect(message) { if (message?.bad == true) picked = null }
    Box(Modifier.fillMaxWidth()) {
        Column(Modifier.heightIn(max = maxHeight).clip(RoundedRectangle(34.dp)).verticalScroll(rememberScrollState()).padding(8.dp)) {
            Box(Modifier.padding(start = 18.dp, end = 18.dp, top = if (message == null) 0.dp else 12.dp)) { Notice(message) }
            options.forEachIndexed { i, text ->
                val on by animateFloatAsState(if (picked == i) 1f else 0f, spring(0.6f, 500f), label = "pick")
                Row(
                    Modifier
                        .fillMaxWidth()
                        .press {
                            // Let the tick land before moving on.
                            if (picked == null && !busy) scope.launch {
                                picked = i
                                delay(260)
                                onPick(i)
                            }
                        }
                        .clip(RoundedRectangle(26.dp))
                        .background(c.pen.copy(alpha = on.coerceIn(0f, 1f)))
                        .padding(horizontal = 18.dp)
                        .heightIn(min = 54.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val ink = androidx.compose.ui.graphics.lerp(c.ink, c.onPen, on.coerceIn(0f, 1f))
                    Label(text, Theme.type.strong, ink, Modifier.weight(1f).padding(vertical = 8.dp))
                    if (fresh(i)) Label("New", Theme.type.small, ink.copy(alpha = 0.6f), Modifier.padding(end = 10.dp))
                    Box(Modifier.size(22.dp)) {
                        Icon(Icons.next, ink.copy(alpha = 0.55f * (1 - on.coerceIn(0f, 1f))), 20.dp)
                        Icon(Icons.check, ink, 22.dp, Modifier.graphicsLayer {
                            alpha = on.coerceIn(0f, 1f)
                            scaleX = on
                            scaleY = on
                        })
                    }
                }
            }
        }
    }
}
