package com.stacq.ptu.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import com.stacq.ptu.data.shortName
import com.stacq.ptu.data.trimmed

/** A short last word, such as the "I" of "Mathematics I", stays beside the word before it. */
internal fun joined(s: String): String = s.trim().let { t -> t.lastIndexOf(' ').let { if (it > 0 && t.length - it <= 4) t.replaceRange(it, it + 1, "\u00A0") else t } }

/** Whether all of it is there, with no word broken in two. */
internal fun TextLayoutResult.whole(): Boolean {
    val s = layoutInput.text
    return !hasVisualOverflow && (0 until lineCount - 1).all { i -> getLineEnd(i).let { it > 0 && (s[it - 1] == ' ' || s[it - 1] == '-' || s[it - 1] == '/') } }
}

/** The fullest way to write a subject that fits: its name, then the short form students use, then somewhat smaller letters. */
private fun fit(pen: TextMeasurer, name: String, course: String, style: TextStyle, lines: Int, wide: Int): TextLayoutResult {
    fun set(s: String, size: Float) = pen.measure(
        joined(s), style.copy(fontSize = style.fontSize * size, lineHeight = style.lineHeight * size), TextOverflow.Ellipsis, maxLines = lines, constraints = Constraints(maxWidth = wide),
    )
    val full = set(name, 1f)
    if (full.whole()) return full
    val short = shortName(name, course)
    if (short.isNotEmpty()) set(short, 1f).let { if (it.whole()) return it }
    val less = trimmed(name)
    for (s in listOf(name, less).distinct()) for (size in listOf(0.94f, 0.88f, 0.82f)) set(s, size).let { if (it.whole()) return it }
    return set(less, 0.88f)
}

/** The subject on a card. Long names get smaller or shorter instead of being cut off; a screen reader always says all of it. */
@Composable
fun Name(name: String, course: String, style: TextStyle, modifier: Modifier = Modifier, lines: Int = 1) {
    val pen = rememberTextMeasurer(0)
    val ink = Theme.colors.ink
    val density = LocalDensity.current
    var set by remember { mutableStateOf<TextLayoutResult?>(null) }
    // Worked out again only for another name or width.
    val made = remember(name, course, style, density, lines) { HashMap<Int, TextLayoutResult>(2) }
    Layout({ Spacer(Modifier) }, modifier.semantics { text = AnnotatedString(name) }.drawBehind { set?.let { drawText(it, ink) } }) { _, c ->
        val t = made.getOrPut(c.maxWidth) { fit(pen, name, course, style, lines, c.maxWidth) }
        if (set !== t) set = t
        layout(t.size.width.coerceIn(c.minWidth, c.maxWidth), t.size.height.coerceIn(c.minHeight, c.maxHeight)) {}
    }
}
