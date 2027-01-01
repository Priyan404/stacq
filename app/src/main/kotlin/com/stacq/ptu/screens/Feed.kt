package com.stacq.ptu.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import com.stacq.ptu.data.Paper
import com.stacq.ptu.data.Subject
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.stacq.ptu.ui.*

/** Content dissolves before it reaches the top buttons. [more] is the search bar under them, which takes the fade down with it. */
@Composable
fun TopFade(more: Boolean = false) {
    val c = Theme.colors
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val way by animateFloatAsState(if (more) 1f else 0f, tween(480, easing = Glide), label = "fade")
    Box(Modifier.fillMaxWidth().height(top + 136.dp).drawBehind {
        val drop = 58.dp.toPx() * way
        val end = top.toPx() + 78.dp.toPx() + drop
        val solid = (top.toPx() + 78.dp.toPx()) * 0.62f + drop
        drawRect(Brush.verticalGradient(0f to c.bg, solid / end to c.bg.copy(alpha = 0.95f), 1f to c.bg.copy(alpha = 0f), endY = end), size = size.copy(height = end))
    })
}

private val whole: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }

private fun LazyGridScope.cards(list: List<Paper>, foot: (Paper) -> String, open: (Paper) -> Unit) =
    items(list, { it.id }, contentType = { it.note }) { p ->
        if (p.note) NoteCard(p, Modifier.animateItem(), foot(p)) { open(p) } else PaperCard(p, Modifier.animateItem(), foot(p)) { open(p) }
    }

/** One wide card to a line; more on tablets. */
@Composable
fun Cards(list: List<Paper>, state: LazyGridState, padding: PaddingValues, modifier: Modifier, foot: (Paper) -> String, open: (Paper) -> Unit) =
    LazyVerticalGrid(GridCells.Adaptive(300.dp), modifier.fillMaxSize(), state, padding, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { cards(list, foot, open) }

/** The name of a subject, and where it belongs. */
@Composable
fun Heading(s: Subject, own: String, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 2.dp)) {
    Label(s.name, Theme.type.title, modifier = Modifier.semantics { heading() }, maxLines = 2)
    val from = s.papers.firstOrNull()?.course.orEmpty()
    Label(listOf(s.code, "Semester ${s.sem}", if (from == own || from.isEmpty()) "" else courseName(from)).filter { it.isNotBlank() }.joinToString(", "), Theme.type.small, Theme.colors.muted, maxLines = 1)
}

/** Everything anyone has shared, most related to this student first. Papers stand two to a row. */
@Composable
fun Feed(list: List<Paper>?, late: String?, state: LazyGridState, two: Boolean, sifted: String?, padding: PaddingValues, open: (Paper) -> Unit, empty: @Composable () -> Unit) {
    // Large text needs the whole width.
    val least = if (two) (150 * LocalDensity.current.fontScale.coerceAtLeast(1f)).dp else 300.dp
    val side = if (two) 16.dp else 24.dp
    val gap = if (two) 10.dp else 12.dp
    LazyVerticalGrid(
        // Question papers never go below two to a row, however small the screen or large the letters.
        GridCells.Fixed(((LocalConfiguration.current.screenWidthDp.dp - side * 2 + gap) / (least + gap)).toInt().coerceAtLeast(if (two) 2 else 1)), Modifier.fillMaxSize().imePadding(), state, PaddingValues(side, padding.calculateTopPadding(), side, padding.calculateBottomPadding()),
        horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        when {
            list == null && late != null -> item(span = whole) { Label(late, Theme.type.body, Theme.colors.muted, Modifier.padding(horizontal = 4.dp)) }
            list == null -> items(6) { Box(Modifier.fillMaxWidth().height(if (two) 176.dp else 136.dp).pulse(RoundedRectangle(27.dp))) }
            list.isEmpty() && sifted != null -> item(span = whole) { Label(sifted, Theme.type.body, Theme.colors.muted, Modifier.padding(horizontal = 4.dp)) }
            list.isEmpty() -> item(span = whole) { empty() }
            two -> items(list, { it.id }) { p -> HalfCard(p, Modifier.animateItem()) { open(p) } }
            else -> cards(list, { "Sem ${it.sem}, ${it.by}" }, open)
        }
    }
}
