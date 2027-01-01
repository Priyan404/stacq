package com.stacq.ptu.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop

private const val LESS = 4

/**
 * A page that has already been blurred once, at a quarter of its size, and is kept
 * that way by the graphics chip. Glass that moves over it only slides a window
 * across that picture, instead of blurring the whole page again for every frame.
 */
class Still(private val small: GraphicsLayer) : Backdrop {
    override val isCoordinatesDependent = true

    override fun DrawScope.drawBackdrop(density: Density, coordinates: LayoutCoordinates?, layerBlock: (GraphicsLayerScope.() -> Unit)?) {
        val at = coordinates?.takeIf { it.isAttached }?.positionInWindow() ?: return
        translate(-at.x, -at.y) { scale(LESS.toFloat(), Offset.Zero) { drawLayer(small) } }
    }
}

/** [page] must fill the window. */
@Composable
fun rememberStill(page: LayerBackdrop): Still {
    val small = rememberGraphicsLayer()
    val density = LocalDensity.current
    val way = LocalLayoutDirection.current
    val frost = LocalFrost.current
    return remember(page, small, density, frost) {
        val whole = page.graphicsLayer
        val r = with(density) { lerp(12f, 28f, frost).dp.toPx() } / LESS
        small.compositingStrategy = CompositingStrategy.Offscreen
        small.renderEffect = BlurEffect(r, r, TileMode.Clamp)
        small.record(density, way, IntSize(whole.size.width / LESS + 1, whole.size.height / LESS + 1)) {
            scale(1f / LESS, Offset.Zero) { drawLayer(whole) }
        }
        Still(small)
    }
}
