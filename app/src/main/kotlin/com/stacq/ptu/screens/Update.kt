package com.stacq.ptu.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.stacq.ptu.BuildConfig
import com.stacq.ptu.data.Updater
import com.stacq.ptu.data.sizeText
import com.stacq.ptu.glass.GlassPane
import com.stacq.ptu.ui.*

/** Tells of a newer Stacq and brings it: what is new, one button that fills as it arrives, and the phone's own page for installing. */
@Composable
fun Update(updater: Updater, backdrop: Backdrop, later: () -> Unit) {
    val c = Theme.colors
    val context = LocalContext.current
    // What was last found stays while the pane goes.
    val held = remember { arrayOf(updater.found) }
    updater.found?.let { held[0] = it }
    val r = held[0] ?: return
    val step = updater.step
    // Straight on to installing, if the student watched it arrive.
    var watched by remember { mutableStateOf(false) }
    LaunchedEffect(step) {
        if (step == Updater.Step.Getting) watched = true
        if (step == Updater.Step.Ready && watched) {
            watched = false
            kotlinx.coroutines.delay(420)
            updater.install(context)
        }
    }
    GlassPane(backdrop, Modifier.fillMaxWidth(), 35.dp) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Pieces(updater)
            Spacer(Modifier.height(16.dp))
            Label("Stacq ${r.name} is here", Theme.type.title.copy(fontSize = 23.sp, lineHeight = 28.sp), modifier = Modifier.semantics { heading() }, align = TextAlign.Center)
            Label("You have ${BuildConfig.VERSION_NAME}. The update is ${sizeText(r.size)}.", Theme.type.small, c.ink.copy(alpha = 0.62f), Modifier.padding(top = 3.dp), TextAlign.Center)
            Column(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 20.dp, start = 4.dp, end = 4.dp), Arrangement.spacedBy(11.dp)) {
                r.notes.forEach {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.padding(top = 1.dp).size(22.dp).clip(Capsule()).background(c.pen), Alignment.Center) { Icon(Icons.check, c.onPen, 13.dp) }
                        Label(it, Theme.type.body, modifier = Modifier.weight(1f))
                    }
                }
            }
            // Android's own words for this sound alarming, so the student is told first.
            val may = remember(step) { context.packageManager.canRequestPackageInstalls() }
            if (!may) Label("The first time, your phone asks if Stacq may install updates. Tap Settings, then Allow.", Theme.type.small, c.ink.copy(alpha = 0.62f), Modifier.padding(bottom = 14.dp, start = 8.dp, end = 8.dp), TextAlign.Center)
            AnimatedVisibility(updater.problem != null) { Label(updater.problem.orEmpty(), Theme.type.small, c.red, Modifier.padding(bottom = 12.dp), TextAlign.Center) }
            Filling(
                when (step) {
                    Updater.Step.Found -> if (updater.problem == null) "Update now" else "Try again"
                    Updater.Step.Getting -> "Getting it"
                    Updater.Step.Ready -> "Install"
                }, step == Updater.Step.Getting, { updater.progress },
            ) { if (step == Updater.Step.Ready) updater.install(context) else updater.get() }
            Box(Modifier.press(later).heightIn(min = 50.dp).padding(horizontal = 24.dp), Alignment.Center) {
                Label(if (step == Updater.Step.Getting) "Carry on reading, it keeps going" else "Later", Theme.type.strong, c.ink.copy(alpha = 0.62f), align = TextAlign.Center)
            }
        }
    }
}

/** The two sheets of the logo. The upper one comes to rest on the other, and lifts a little again while the new one is on its way. */
@Composable
private fun Pieces(updater: Updater) {
    val land = remember { Animatable(0f) }
    LaunchedEffect(Unit) { land.animateTo(1f, tween(900, 160, Glide)) }
    val c = Theme.colors
    val away by animateFloatAsState(if (updater.step == Updater.Step.Getting) 1f else 0f, tween(620, easing = Glide), label = "away")
    Box(Modifier.size(84.dp).clip(RoundedRectangle(25.dp)).background(c.pen).drawBehind {
        val u = size.width / 60f
        val on = c.onPen
        // As in the icon: each 37 wide and 15.5 high, the upper further to the right.
        fun sheet(x: Float, y: Float, alpha: Float) = drawRoundRect(on, Offset(x * u, y * u), Size(37f * u, 15.5f * u), CornerRadius(7.75f * u), alpha = alpha)
        val up = (1 - land.value) * 20f + away * 3.5f * (1 - updater.progress)
        sheet(6.5f, 32f, 0.72f)
        sheet(16.5f, 12.5f - up, land.value.coerceIn(0f, 1f))
    }.clearAndSetSemantics {})
}

/** A button that fills from the left as the file arrives. Its words change colour exactly where the filling has come to. */
@Composable
private fun Filling(text: String, going: Boolean, at: () -> Float, onClick: () -> Unit) {
    val c = Theme.colors
    val open by animateFloatAsState(if (going) 1f else 0f, tween(420, easing = Glide), label = "open")
    val part by animateFloatAsState(if (going) at() else 1f, spring(1f, 90f), label = "part")
    val edge = { if (open == 0f) 1f else 1f - open * (1f - part) }
    val percent by remember { derivedStateOf { (at() * 100).toInt() } }
    val said = if (going) "$text, $percent%" else text
    Box(Modifier.fillMaxWidth().press { if (!going) onClick() }.clip(Capsule()).background(c.ink.copy(alpha = 0.1f)).height(56.dp).semantics { liveRegion = LiveRegionMode.Polite }, Alignment.Center) {
        for (over in listOf(false, true)) Box(
            Modifier.fillMaxSize().then(if (over) Modifier.clearAndSetSemantics {} else Modifier).drawWithContent {
                val x = size.width * edge()
                if (over) clipRect(right = x) { this@drawWithContent.drawContent() } else clipRect(left = x) { this@drawWithContent.drawContent() }
            }.then(if (over) Modifier.background(c.pen) else Modifier), Alignment.Center,
        ) {
            AnimatedContent(text, transitionSpec = { fadeIn(tween(260, 60)) togetherWith fadeOut(tween(140)) using SizeTransform(clip = false) { _, _ -> tween(0) } }, contentAlignment = Alignment.Center, label = "text") { t ->
                Label(if (t == text) said else t, Theme.type.strong, if (over) c.onPen else c.ink, align = TextAlign.Center)
            }
        }
    }
}
