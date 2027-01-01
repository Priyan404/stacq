package com.stacq.ptu.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.stacq.ptu.glass.GlassPane
import com.stacq.ptu.glass.rememberStill

/** A page over which a glass pane can rise from below, and a short message can show. */
@Composable
fun Rising(open: Boolean, close: () -> Unit, said: String?, pane: @Composable ColumnScope.() -> Unit, page: @Composable () -> Unit) {
    val back = rememberLayerBackdrop()
    val up = remember { Animatable(0f) }
    LaunchedEffect(open) { up.animateTo(if (open) 1f else 0f, tween(if (open) 440 else 300, easing = Glide)) }
    val there by remember { derivedStateOf { up.value > 0f } }
    Box(Modifier.fillMaxSize()) {
        // One still picture while the pane moves over it.
        Box(Modifier.fillMaxSize().graphicsLayer { if (up.value > 0f) compositingStrategy = CompositingStrategy.Offscreen }.layerBackdrop(back)) { page() }
        Toast(said, back, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 96.dp))
        BackHandler(open, close)
        if (open || there) {
            val dim = if (Theme.dark) 0.55f else 0.2f
            val still = rememberStill(back)
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = dim * up.value) }.pointerInput(open) { detectTapGestures { if (open) close() } })
            Box(
                Modifier.align(Alignment.BottomCenter).widthIn(max = 480.dp).fillMaxWidth().imePadding().navigationBarsPadding().padding(10.dp).fades {
                    alpha = (up.value * 1.6f).coerceAtMost(1f)
                    translationY = 90.dp.toPx() * (1 - up.value)
                },
            ) { GlassPane(still, Modifier.fillMaxWidth(), 35.dp) { Column(Modifier.fillMaxWidth().pointerInput(Unit) { detectTapGestures {} }.padding(22.dp), content = pane) } }
        }
    }
}

/** Text with parts of it marked. */
@Composable
fun Rich(text: AnnotatedString, style: TextStyle, color: Color, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) =
    BasicText(text, modifier, style.copy(color = color), maxLines = maxLines, overflow = TextOverflow.Ellipsis)
