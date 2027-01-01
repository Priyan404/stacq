package com.stacq.ptu.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role

/** Solid things sink a little when pressed, then spring back. */
fun Modifier.press(onClick: () -> Unit): Modifier = composed {
    val lift = LocalLift.current
    val at = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) 0.965f else 1f, spring(0.55f, if (down) 900f else 380f), label = "press")
    onPlaced { at[0] = it }.graphicsLayer {
        scaleX = s
        scaleY = s
    }.clickable(source, null, role = Role.Button, onClick = {
        lift.tapped = at[0]?.place()
        onClick()
    })
}
