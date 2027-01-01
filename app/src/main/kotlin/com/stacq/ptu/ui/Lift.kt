package com.stacq.ptu.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.toSize

/** Remembers where the last thing tapped stood, so that what it opens can grow out of it. */
class Lift {
    class Spot(val id: String) { var at: LayoutCoordinates? = null }
    val spots = mutableListOf<Spot>()
    var tapped: Rect? = null

    /** The picture of a paper inside what was tapped, or with [anywhere] wherever it is. */
    fun picture(id: String, anywhere: Boolean): Rect? = spots.filter { it.id == id }.mapNotNull { it.at?.place() }.lastOrNull { anywhere || tapped?.contains(it.center) == true }
}

fun LayoutCoordinates.place(): Rect? = if (isAttached) Rect(positionInRoot(), size.toSize()).takeIf { it.size != Size.Zero } else null

val LocalLift = staticCompositionLocalOf { Lift() }

/** Lets what is inside reach [room] past the edges without taking more space on the page. */
fun Modifier.outset(room: Dp): Modifier = layout { m, c ->
    val r = room.roundToPx()
    val p = m.measure(c.offset(2 * r, 2 * r))
    layout((p.width - 2 * r).coerceAtLeast(0), (p.height - 2 * r).coerceAtLeast(0)) { p.place(-r, -r) }
}

/** As far as the shadow of glass falls. */
val SHADE = 44.dp

/** A layer for glass that fades. Anything see-through is cut off at the edge of its layer, which turned the soft shadow into a dark box. */
fun Modifier.fades(layer: GraphicsLayerScope.() -> Unit): Modifier = outset(SHADE).graphicsLayer(layer).padding(SHADE)
