package com.stacq.ptu.screens

import com.stacq.ptu.ui.Vacant
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.widthIn
import com.kyant.shapes.Capsule
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.RoundedRectangle
import com.stacq.ptu.StacqState
import com.stacq.ptu.data.Paper
import com.stacq.ptu.data.ago
import com.stacq.ptu.data.semesters
import com.stacq.ptu.glass.GlassPane
import com.stacq.ptu.ui.Avatar
import com.stacq.ptu.ui.Label
import com.stacq.ptu.ui.Theme
import com.stacq.ptu.ui.press
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.text.style.TextAlign
import com.stacq.ptu.Event
import com.stacq.ptu.data.Did
import com.stacq.ptu.ui.FirstPage
import com.stacq.ptu.ui.Glide
import com.stacq.ptu.ui.Icon
import com.stacq.ptu.ui.Icons
import com.stacq.ptu.ui.melt
import com.stacq.ptu.ui.short

@Composable
private fun Divider() = Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(0.7.dp).background(Theme.colors.ink.copy(alpha = 0.12f)))

/** Who is signed in, and where they can go from here. */
@Composable
fun Profile(state: StacqState, backdrop: Backdrop, settings: () -> Unit) {
    val c = Theme.colors
    val context = LocalContext.current
    // Outlives this pane, which goes the moment the student is signed out.
    val life = LocalLifecycleOwner.current.lifecycleScope
    GlassPane(backdrop, Modifier.width(276.dp), 28.dp) {
        Column(Modifier.padding(6.dp)) {
            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(42.dp, state)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Label(state.name, Theme.type.strong, maxLines = 1)
                    Label(state.mail, Theme.type.small, c.ink.copy(alpha = 0.68f), maxLines = 1)
                }
            }
            Divider()
            Item("Settings", c.ink, settings)
            Item("Log out", c.red) { life.launch { state.signOut(context) } }
        }
    }
}

@Composable
private fun Item(text: String, color: Color, onClick: () -> Unit) =
    Box(Modifier.fillMaxWidth().press(onClick).heightIn(min = 48.dp).padding(horizontal = 12.dp), Alignment.CenterStart) {
        Label(text, Theme.type.strong, color)
    }

@Composable
fun SemesterMenu(state: StacqState, now: Int, backdrop: Backdrop, pick: (Int) -> Unit) {
    val c = Theme.colors
    GlassPane(backdrop, Modifier.width(284.dp), 30.dp) {
        Column(Modifier.padding(14.dp), Arrangement.spacedBy(8.dp)) {
            Label("Semester", Theme.type.strong, modifier = Modifier.padding(start = 6.dp, bottom = 2.dp).semantics { heading() })
            (1..semesters(state.course)).chunked(4).forEach { four ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    four.forEach { n ->
                        val on = n == now
                        Box(
                            Modifier.weight(1f).height(52.dp).press { pick(n) }.clip(RoundedRectangle(18.dp))
                                .background(if (on) c.pen else c.ink.copy(alpha = 0.07f)).semantics { contentDescription = "Semester $n" },
                            Alignment.Center,
                        ) { Label("$n", Theme.type.title, if (on) c.onPen else c.ink) }
                    }
                }
            }
        }
    }
}

/** Every page that is not in the tab bar. */
@Composable
fun More(news: Int, version: String?, update: () -> Unit, backdrop: Backdrop, alerts: () -> Unit, tool: (Tool) -> Unit, uploads: () -> Unit, help: () -> Unit, settings: () -> Unit) =
    GlassPane(backdrop, Modifier.width(272.dp), 30.dp) {
        Column(Modifier.padding(7.dp)) {
            if (version != null) {
                Way(Icons.save, "Update to $version", update)
                Divider()
            }
            Way(Icons.bell, "Notifications", alerts, news)
            Divider()
            for (t in listOf(Tool.Department, Tool.Repeated, Tool.Find)) Way(t.icon, t.title, { tool(t) })
            Divider()
            Way(Icons.send, "Your uploads", uploads)
            Way(Icons.gear, "Settings", settings)
            Way(Icons.warn, "Report a problem", help)
        }
    }

@Composable
private fun Way(icon: ImageVector, name: String, go: () -> Unit, news: Int = 0) {
    val c = Theme.colors
    Row(
        Modifier.fillMaxWidth().press(go).heightIn(min = 50.dp).padding(horizontal = 14.dp).semantics(mergeDescendants = true) { if (news > 0) contentDescription = "$name, $news new" },
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Icon(icon, c.ink, 22.dp)
        Label(name, Theme.type.strong, modifier = Modifier.weight(1f), maxLines = 1)
        if (news > 0) Box(Modifier.heightIn(min = 23.dp).widthIn(min = 23.dp).clip(Capsule()).background(c.pen).padding(horizontal = 7.dp), Alignment.Center) {
            Label(if (news > 99) "99+" else "$news", Theme.type.tiny.copy(fontSize = 12.5.sp, lineHeight = 15.sp), c.onPen)
        }
    }
}

private class Notice(val at: Long, val paper: Paper?, val event: Event?)

/** What others shared for this student and what the student did, newest first. */
@Composable
fun Alerts(news: List<Paper>, asked: Set<String>, state: StacqState, backdrop: Backdrop, uploads: () -> Unit, open: (Paper) -> Unit) {
    val c = Theme.colors
    val before = remember { state.seen }
    LaunchedEffect(news.size) { state.markSeen() }
    val reach = state.reach
    val readers = reach?.students ?: 0
    val more = remember { reach?.fresh == true }
    LaunchedEffect(readers) { reach?.told() }
    val list = (news.map { Notice(it.at, it, null) } + state.events.map { Notice(it.at, null, it) }).sortedByDescending { it.at }
    GlassPane(backdrop, Modifier.width(332.dp), 30.dp) {
        AnimatedContent(list.isEmpty() && readers == 0, transitionSpec = { fadeIn(tween(320, 80)) togetherWith fadeOut(tween(180)) using SizeTransform(clip = false) { _, _ -> tween(420, easing = Glide) } }, label = "alerts") { none ->
            if (none) Vacant("No new notifications", "What others share for your semester shows here.", Icons.bell, melt().padding(top = 18.dp, bottom = 22.dp), small = true)
            else Column(melt().padding(6.dp)) {
                Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label("Notifications", Theme.type.title, modifier = Modifier.weight(1f).semantics { heading() })
                    if (list.isEmpty()) Spacer(Modifier.height(44.dp)) else Box(Modifier.press { state.clearEvents() }.heightIn(min = 44.dp).padding(horizontal = 10.dp), Alignment.Center) { Label("Clear", Theme.type.strong, c.ink.copy(alpha = 0.68f)) }
                }
                Column(Modifier.heightIn(max = 460.dp).clip(RoundedRectangle(24.dp)).verticalScroll(rememberScrollState())) {
                    if (readers > 0) Told("${plural(readers, "student")} opened your files", "See it under Your uploads", more, uploads) {
                        Box(Modifier.size(46.dp).clip(RoundedRectangle(14.dp)).background(c.ink.copy(alpha = 0.08f)), Alignment.Center) { Icon(Icons.eye, c.ink, 22.dp) }
                    }
                    list.forEach { n ->
                        val p = n.paper
                        if (p != null) Told(p.subject, "${p.by} shared ${if (p.note) p.unit.ifEmpty { p.type.lowercase() } else "${short(p.type)} ${p.year}"}${if (p.id in asked) ", as you asked" else ""}, ${ago(p.at)}", p.at > before, { open(p) }) {
                            FirstPage(p, Modifier.size(46.dp), 14.dp)
                        }
                        else n.event?.let { e ->
                            Told(e.did.words, "${e.about}, ${ago(e.at)}", false, null) {
                                Box(Modifier.size(46.dp).clip(RoundedRectangle(14.dp)).background(c.ink.copy(alpha = 0.08f)), Alignment.Center) { Icon(sign(e.did), c.ink, 21.dp) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun sign(did: Did) = when (did) {
    Did.Shared, Did.Edited -> Icons.check
    Did.Removed -> Icons.bin
    Did.Saved -> Icons.savedOn
    Did.Unsaved -> Icons.saved
    Did.Downloaded -> Icons.save
}

@Composable
private fun Told(head: String, sub: String, fresh: Boolean, open: (() -> Unit)?, sign: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().then(if (open != null) Modifier.press(open) else Modifier).semantics(mergeDescendants = true) {}.padding(start = 10.dp, end = 14.dp, top = 9.dp, bottom = 9.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    sign()
    Column(Modifier.weight(1f)) {
        Label(head, Theme.type.strong, maxLines = 1)
        Label(sub, Theme.type.small, Theme.colors.ink.copy(alpha = 0.68f), Modifier.padding(top = 1.dp), maxLines = 2)
    }
    if (fresh) Box(Modifier.size(8.dp).clip(RoundedRectangle(4.dp)).background(Theme.colors.ink).semantics { contentDescription = "New" })
}
