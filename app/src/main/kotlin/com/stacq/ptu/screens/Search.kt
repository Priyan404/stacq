package com.stacq.ptu.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import com.stacq.ptu.data.brief
import com.stacq.ptu.data.Library
import com.stacq.ptu.StacqState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.stacq.ptu.data.Paper
import com.stacq.ptu.glass.GlassPane
import com.stacq.ptu.ui.*

/** The search button widens into the field while the page settles in under it. [ranked] is everything, most related first. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Search(state: StacqState, library: Library, ranked: List<Paper>, open: (Paper) -> Unit, said: (String) -> Unit, close: () -> Unit) {
    val c = Theme.colors
    var text by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keys = LocalSoftwareKeyboardController.current
    val wide = remember { Animatable(0f) }
    var missed by remember { mutableStateOf<Missed?>(null) }
    val back = rememberLayerBackdrop()
    val grid = rememberLazyGridState()
    LaunchedEffect(Unit) {
        wide.animateTo(1f, tween(440, easing = Glide))
        focus.requestFocus()
    }
    LaunchedEffect(text) { grid.scrollToItem(0) }
    LaunchedEffect(grid.isScrollInProgress) { if (grid.isScrollInProgress) keys?.hide() }
    val words = text.lowercase().split(" ").filter { it.isNotBlank() }
    val hits = remember(text, ranked) { if (words.isEmpty()) emptyList() else ranked.filter { it.matches(words) } }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(Modifier.fillMaxSize().background(c.bg).pointerInput(Unit) { detectTapGestures { keys?.hide() } }) {
        Box(Modifier.fillMaxSize().layerBackdrop(back).background(c.bg)) {
            Box(Modifier.fillMaxSize().graphicsLayer {
                alpha = ((wide.value - 0.35f) / 0.65f).coerceIn(0f, 1f)
                translationY = 26.dp.toPx() * (1 - wide.value)
            }) {
                if (words.isEmpty()) Column(Modifier.padding(start = 16.dp, end = 16.dp, top = top + 84.dp)) {
                    val subjects = remember(ranked) { ranked.map { it.subject }.distinct().take(12) }
                    if (subjects.isEmpty()) Vacant("Nothing here yet", "Papers and notes show here as students share them.", modifier = Modifier.padding(top = 30.dp))
                    else {
                        Label("For you", Theme.type.title, modifier = Modifier.padding(start = 4.dp, bottom = 14.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            subjects.forEach { Chip(it, false) { text = it } }
                        }
                    }
                }
                else if (hits.isEmpty()) Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(top = top + 92.dp, bottom = 24.dp)) {
                    Lost(text, false, brief(state.course), away = missed != null) { missed = it }
                }
                else Cards(hits, grid, PaddingValues(start = 24.dp, end = 24.dp, top = top + 78.dp, bottom = 40.dp), Modifier.imePadding(), { "Sem ${it.sem}, ${it.by}" }) { keys?.hide(); open(it) }
            }
            TopFade()
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = top + 8.dp), Alignment.CenterEnd) {
            GlassPane(back, Modifier.width(lerp(48.dp, maxWidth, wide.value)).height(48.dp), 24.dp, depth = 14.dp) {
                Row(Modifier.fillMaxSize().padding(start = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.search, c.ink, 22.dp)
                    Box(Modifier.weight(1f).padding(start = 12.dp).graphicsLayer { alpha = ((wide.value - 0.5f) * 2).coerceIn(0f, 1f) }) {
                        if (text.isEmpty()) Label("Search everything", color = c.muted, maxLines = 1)
                        BasicTextField(
                            text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Search everything" },
                            textStyle = Theme.type.body.copy(color = c.ink), singleLine = true, cursorBrush = SolidColor(c.ink),
                        )
                    }
                    if (wide.value > 0.5f) Box(Modifier.size(48.dp).clip(Capsule()).press { keys?.hide(); close() }.semantics { contentDescription = "Close search" }, Alignment.Center) { Icon(Icons.close, c.ink, 18.dp) }
                }
            }
        }
        Asker(missed, state, library, back, { missed = null }) {
            missed = null
            close()
            said(it)
        }
    }
}
