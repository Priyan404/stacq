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
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.stacq.ptu.Last
import com.stacq.ptu.data.Asked
import com.stacq.ptu.data.Paper
import com.stacq.ptu.data.Repeat
import com.stacq.ptu.data.Subject
import com.stacq.ptu.data.Term
import com.stacq.ptu.data.short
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

/** The questions worth showing first, and whether all of them came back in another paper. */
class Picked(val list: List<Repeat>, val again: Boolean)

/** Those asked most often. While hardly any came back, also the long ones of the newest papers, each subject in turn. */
fun pick(groups: Collection<List<Repeat>>): Picked {
    fun readable(r: Repeat) = r.lead.q.text.let { t -> t.length >= 24 && t.count { it.isLetter() || it == ' ' } > t.length * 0.75f }
    val often = groups.flatten().filter { it.times > 1 && readable(it) }.sortedWith(compareByDescending<Repeat> { it.times }.thenByDescending { it.years.first() })
    if (often.size > 2) return Picked(often.take(10), true)
    val once = groups.map { g -> g.filter { it.times == 1 && !it.lead.q.short && readable(it) }.sortedByDescending { it.years.first() }.take(10) }
    return Picked((often + (0 until 10).flatMap { i -> once.mapNotNull { it.getOrNull(i) } }).take(10), false)
}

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
            Label(p.subject, Theme.type.strong, maxLines = 2)
            Label(if (last.count > 1) "${p.detail}, page ${last.page + 1} of ${last.count}" else p.detail, Theme.type.small, c.muted, maxLines = 2)
        }
        Icon(Icons.next, c.muted, 17.dp)
    }
}

/** Questions to slide through. A tap opens the paper at that question. */
@Composable
fun Practice(picked: Picked, openAt: (Asked) -> Unit, all: () -> Unit) = Column {
    val c = Theme.colors
    Titled(if (picked.again) "Most asked" else "Questions to practise", all)
    val state = rememberLazyListState()
    val tall = (62 + 106 * LocalDensity.current.fontScale).dp
    LazyRow(Modifier.fillMaxWidth().sideFade(state), state, PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Start)) {
        items(picked.list, { "${it.lead.paper.id} ${it.lead.q.page} ${it.lead.q.part} ${it.lead.q.n} ${it.lead.q.top}" }) { r ->
            val a = r.lead
            Column(Modifier.size(284.dp, tall).press { openAt(a) }.clip(RoundedRectangle(28.dp)).background(c.card).padding(horizontal = 18.dp, vertical = 16.dp), Arrangement.SpaceBetween) {
                Label(a.q.text, Theme.type.strong.copy(fontWeight = FontWeight(500), lineHeight = 21.sp), maxLines = 4)
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Label(a.paper.subject, Theme.type.small.copy(fontWeight = FontWeight(600)), maxLines = 1)
                    Label(if (r.times > 1) "Asked ${r.times} times: ${r.years.take(3).joinToString()}" else a.where(), Theme.type.small, c.muted, maxLines = 1)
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
