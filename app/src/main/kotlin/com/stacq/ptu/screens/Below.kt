package com.stacq.ptu.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.stacq.ptu.Last
import com.stacq.ptu.data.Paper
import com.stacq.ptu.data.Repeat
import com.stacq.ptu.data.Subject
import com.stacq.ptu.data.Term
import com.stacq.ptu.ui.*

/** The name of a section of Home. With [all], the way to the rest of it. */
@Composable
fun Titled(title: String, all: (() -> Unit)?) {
    val c = Theme.colors
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 20.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(title, Theme.type.title.copy(fontSize = 22.sp), modifier = Modifier.weight(1f).semantics { heading() })
        if (all != null) Row(Modifier.press(all).heightIn(min = 44.dp).padding(horizontal = 10.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
            Label("See all", Theme.type.strong, c.muted)
            Icon(Icons.next, c.muted, 15.dp)
        } else Spacer(Modifier.height(44.dp))
    }
}

/** A subject whose papers have been read: how many of its questions came back, and how many there are. */
class Asker(val subject: Subject, val again: Int, val all: Int)

/** Those with the most questions that came back first. */
fun askers(subjects: List<Subject>, groups: Map<String, List<Repeat>>): List<Asker> =
    subjects.map { s -> groups[s.key].orEmpty().let { g -> Asker(s, g.count { it.times > 1 }, g.size) } }.filter { it.all > 0 }.sortedWith(compareByDescending<Asker> { it.again }.thenByDescending { it.all })

/** Where the student stopped reading. */
@Composable
fun Resume(p: Paper, last: Last, go: () -> Unit) = Column {
    val c = Theme.colors
    Titled("Continue reading", null)
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().press(go).clip(RoundedRectangle(26.dp)).background(c.card).padding(start = 14.dp, end = 16.dp, top = 13.dp, bottom = 13.dp),
        Arrangement.spacedBy(13.dp), Alignment.CenterVertically,
    ) {
        Mark(p)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            // One line each. The page comes first, as the end is what a narrow phone leaves out.
            val what = if (p.year > 0) "${short(p.type)} ${p.year}" else p.unit.ifEmpty { p.type }
            Name(p.subject, p.course, Theme.type.strong)
            Label(if (last.count > 1) "Page ${last.page + 1} of ${last.count}, $what" else what, Theme.type.small, c.muted, maxLines = 1)
        }
        Icon(Icons.next, c.muted, 17.dp)
    }
}

/** Subjects to slide through. A tap shows what each one asks. */
@Composable
fun Practice(topics: List<Asker>, go: (Subject) -> Unit) = Column {
    val c = Theme.colors
    // While no two papers of a subject ask the same, nothing is the most asked.
    Titled(if (topics.any { it.again > 0 }) "Most asked" else "Questions to practise", null)
    val state = rememberLazyListState()
    val letters = LocalDensity.current.fontScale
    LazyRow(Modifier.fillMaxWidth().sideFade(state), state, PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Start)) {
        items(topics, { it.subject.key }) { t ->
            val n = if (t.again > 0) t.again else t.all
            Column(
                Modifier.size((192 * letters.coerceIn(1f, 1.3f)).dp, (40 + 94 * letters).dp).press { go(t.subject) }.clip(RoundedRectangle(28.dp)).background(c.card).semantics(mergeDescendants = true) {}.padding(horizontal = 18.dp, vertical = 16.dp),
                Arrangement.SpaceBetween,
            ) {
                Name(t.subject.name, t.subject.papers.firstOrNull()?.course.orEmpty(), Theme.type.strong.copy(fontSize = 17.5.sp, lineHeight = 22.sp), lines = 2)
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Label("$n", Theme.type.large.copy(fontSize = 30.sp, lineHeight = 34.sp))
                    Label(if (t.again > 0) "asked again" else if (n == 1) "question" else "questions", Theme.type.small, c.muted, Modifier.weight(1f), maxLines = 1)
                    Icon(Icons.next, c.muted, 16.dp)
                }
            }
        }
    }
}

/** A subject and the years nobody has shared a paper of, newest first. */
class Gap(val subject: Subject, val years: List<Int>)

/** The subjects missing the most come first. */
fun gaps(t: Term): List<Gap> = t.subjects.map { s -> Gap(s, t.years(s).filter { t.papers(s, it).isEmpty() }) }.filter { it.years.isNotEmpty() }.sortedByDescending { it.years.size }

/** Papers nobody has shared yet. A tap shares one, with its name already filled in. */
@Composable
fun Lacking(gaps: List<Gap>, have: (Gap) -> Unit, all: () -> Unit) = Column {
    val c = Theme.colors
    Titled("Papers still missing", all)
    Group(Modifier.padding(horizontal = 16.dp)) {
        gaps.take(5).forEachIndexed { i, g ->
            if (i > 0) Line()
            val more = g.years.size - 3
            Row(
                Modifier.fillMaxWidth().press { have(g) }.clearAndSetSemantics { contentDescription = "${g.subject.name}, missing ${g.years.joinToString()}. Share it" }.padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                    Label(g.subject.name, Theme.type.strong, maxLines = 2)
                    Label(g.years.take(3).joinToString() + if (more > 0) " and $more more" else "", Theme.type.small, c.muted, maxLines = 1)
                }
                Box(Modifier.size(38.dp).clip(Capsule()).background(c.sunken), Alignment.Center) { Icon(Icons.plus, c.ink, 17.dp) }
            }
        }
    }
}
