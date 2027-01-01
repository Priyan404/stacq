package com.stacq.ptu.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import kotlin.math.roundToInt

/** Numbers from 1 on one track. The mark follows the finger and settles on the nearest. */
@Composable
fun Rail(count: Int, picked: Int, name: String, onPick: (Int) -> Unit) {
    val c = Theme.colors
    val haptics = LocalHapticFeedback.current
    val latest by rememberUpdatedState(onPick)
    val now by rememberUpdatedState(picked)
    var finger by remember { mutableStateOf<Float?>(null) }
    val at by animateFloatAsState(finger ?: (picked - 1f), spring(0.9f, if (finger != null) 1400f else 420f), label = "rail")

    fun mark(size: Size): RoundRect {
        val cell = size.width / count
        return RoundRect(Rect(Offset(cell * at, 0f), Size(cell, size.height)), CornerRadius(size.height * 0.36f))
    }

    @Composable
    fun Numbers(color: Color, modifier: Modifier) = Row(modifier.fillMaxSize()) {
        repeat(count) { i -> Box(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) { Label("${i + 1}", Theme.type.title, color) } }
    }

    Box(
        Modifier.fillMaxWidth().height(64.dp).clip(RoundedRectangle(26.dp)).background(c.ink.copy(alpha = 0.07f)).padding(5.dp)
            .pointerInput(count) {
                awaitEachGesture {
                    fun follow(x: Float) {
                        val f = (x / size.width * count - 0.5f).coerceIn(0f, count - 1f)
                        finger = f
                        val n = f.roundToInt() + 1
                        if (n != now) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            latest(n)
                        }
                    }
                    follow(awaitFirstDown().also { it.consume() }.position.x)
                    while (true) {
                        val e = awaitPointerEvent().changes.firstOrNull { it.pressed } ?: break
                        e.consume()
                        follow(e.position.x)
                    }
                    finger = null
                }
            },
    ) {
        Numbers(c.muted, Modifier.clearAndSetSemantics {})
        Numbers(c.onPen, Modifier.clearAndSetSemantics {}.drawWithContent {
            val path = Path().apply { addRoundRect(mark(size)) }
            drawPath(path, c.pen)
            clipPath(path) { this@drawWithContent.drawContent() }
        })
        // What a screen reader sees.
        Row(Modifier.fillMaxSize()) {
            repeat(count) { i ->
                Box(Modifier.weight(1f).fillMaxHeight().clearAndSetSemantics {
                    contentDescription = "$name ${i + 1}"
                    selected = picked == i + 1
                    onClick { latest(i + 1); true }
                })
            }
        }
    }
}
