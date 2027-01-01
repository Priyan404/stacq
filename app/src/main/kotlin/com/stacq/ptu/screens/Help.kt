package com.stacq.ptu.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.RoundedRectangle
import com.stacq.ptu.StacqState
import com.stacq.ptu.data.Problem
import com.stacq.ptu.glass.GlassPane
import com.stacq.ptu.ui.*
import kotlinx.coroutines.launch

/** What a student tells whoever runs Stacq. The names are stored. */
enum class Tell(val title: String, val hint: String) {
    Problem("Problem", "What went wrong, and where?"), Idea("Idea", "What should Stacq do?"), Rating("Rating", "")
}

/** Room for a few sentences. */
@Composable
private fun Words(hint: String, value: String, fill: Color, least: Dp, change: (String) -> Unit) {
    val c = Theme.colors
    Box(Modifier.fillMaxWidth().clip(RoundedRectangle(20.dp)).background(fill).padding(16.dp)) {
        if (value.isEmpty()) Label(hint, color = c.ink.copy(alpha = 0.6f))
        BasicTextField(
            value, { change(it.take(1000)) }, Modifier.fillMaxWidth().heightIn(min = least, max = 260.dp).semantics { contentDescription = hint },
            textStyle = Theme.type.body.copy(color = c.ink), cursorBrush = SolidColor(c.ink), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
    }
}

private val unroll = expandVertically(tween(340, easing = Glide)) + fadeIn(tween(240, 80))
private val roll = shrinkVertically(tween(300, easing = Glide)) + fadeOut(tween(140))

private val reasons = listOf("Wrong subject or details", "Hard to read", "Pages are missing", "Not a paper or notes", "Should not be shared")

/** What may be wrong with a file. One tap reports it; anything else can be written. */
@Composable
fun Reasons(backdrop: Backdrop, report: (String) -> Unit) {
    val c = Theme.colors
    var other by remember { mutableStateOf(false) }
    var words by remember { mutableStateOf("") }
    GlassPane(backdrop, Modifier.width(288.dp), 30.dp) {
        Column(Modifier.padding(7.dp)) {
            Label("What is wrong with it?", Theme.type.title, modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 11.dp, bottom = 5.dp).semantics { heading() })
            // They make room for the words, which the keyboard would cover on a small screen.
            AnimatedVisibility(!other, enter = unroll, exit = roll) { Column { for (r in reasons) Choice(r) { report(r) } } }
            Choice("Something else") { other = !other }
            AnimatedVisibility(other, enter = unroll, exit = roll) {
                Column(Modifier.padding(start = 7.dp, end = 7.dp, top = 4.dp, bottom = 7.dp), Arrangement.spacedBy(10.dp)) {
                    Words("Say what is wrong", words, c.ink.copy(alpha = 0.07f), 46.dp) { words = it.take(300) }
                    Solid("Report", Modifier.fillMaxWidth(), on = words.isNotBlank()) { report(words.trim()) }
                }
            }
        }
    }
}

@Composable
private fun Choice(text: String, go: () -> Unit) =
    Box(Modifier.fillMaxWidth().press(go).heightIn(min = 48.dp).padding(horizontal = 14.dp), Alignment.CenterStart) { Label(text, Theme.type.strong) }

/** A problem with Stacq itself, or an idea for it. */
@Composable
fun Help(state: StacqState, front: Boolean, sent: () -> Unit, close: () -> Unit) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var kind by remember { mutableStateOf(Tell.Problem) }
    var words by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    BackHandler(front, close)
    GlassPage("Report a problem", Icons.back, "Back", close) {
        Segments(listOf(Tell.Problem.title, Tell.Idea.title), kind.ordinal) { kind = Tell.entries[it] }
        Spacer(Modifier.height(14.dp))
        Words(kind.hint, words, c.card, 150.dp) { words = it }
        problem?.let { Label(it, Theme.type.small, c.red, Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp)) }
        Solid("Send", Modifier.padding(top = 16.dp).fillMaxWidth(), busy, words.isNotBlank()) {
            busy = true
            problem = null
            scope.launch {
                try {
                    state.tell(kind, 0, words.trim())
                    sent()
                } catch (e: Problem) {
                    problem = e.message
                }
                busy = false
            }
        }
        Label("Your account, phone model and Stacq version are sent with it, so it can be looked into.", Theme.type.small, c.muted, Modifier.padding(start = 4.dp, end = 4.dp, top = 14.dp))
    }
}

/** Asked now and then after some use. A star is enough; words are welcome. */
@Composable
fun Rate(state: StacqState, backdrop: Backdrop, sent: () -> Unit, close: () -> Unit) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var stars by remember { mutableIntStateOf(0) }
    var words by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    GlassPane(backdrop, Modifier.fillMaxWidth(), 35.dp) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Label("How do you like Stacq?", Theme.type.title, modifier = Modifier.semantics { heading() }, align = TextAlign.Center)
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp), Arrangement.Center) {
                for (n in 1..5) Box(
                    Modifier.press { stars = n }.semantics {
                        contentDescription = plural(n, "star")
                        selected = stars == n
                    }.padding(8.dp),
                ) { Icon(if (n <= stars) Icons.starOn else Icons.star, if (n <= stars) c.ink else c.muted, 36.dp) }
            }
            AnimatedVisibility(stars > 0, enter = unroll, exit = roll) {
                Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(12.dp)) {
                    Words(if (stars in 1..3) "What should be better? (optional)" else "What should come next? (optional)", words, c.ink.copy(alpha = 0.07f), 46.dp) { words = it }
                    problem?.let { Label(it, Theme.type.small, c.red) }
                    Solid("Send", Modifier.fillMaxWidth(), busy) {
                        busy = true
                        problem = null
                        scope.launch {
                            try {
                                state.tell(Tell.Rating, stars, words.trim())
                                sent()
                            } catch (e: Problem) {
                                problem = e.message
                            }
                            busy = false
                        }
                    }
                }
            }
            Box(Modifier.press(close).heightIn(min = 48.dp).padding(horizontal = 24.dp), Alignment.Center) { Label("Not now", Theme.type.strong, c.ink.copy(alpha = 0.68f)) }
        }
    }
}
