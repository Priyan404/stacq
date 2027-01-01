// GlassButton and GlassTabBar are adapted from AndroidLiquidGlass by Kyant
// (Apache License 2.0, see LICENSE-backdrop.txt).
package com.stacq.ptu.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastCoerceAtMost
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.isRenderEffectSupported
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.stacq.ptu.ui.Icon
import com.stacq.ptu.ui.Label
import com.stacq.ptu.ui.Theme
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.tanh
import kotlinx.coroutines.launch

/** How frosted the glass is: 0 is clear, 1 is milky. Set by the user. */
val LocalFrost = compositionLocalOf { 0.35f }

/** Glass body colour. Phones that cannot blur get a nearly solid one. */
@Composable
private fun glassBody(boost: Float = 0f): Color {
    val base = if (Theme.dark) Color(0xFF1B1B1F) else Color.White
    if (!isRenderEffectSupported()) return base.copy(alpha = 0.95f)
    return base.copy(alpha = (lerp(0.06f, 0.7f, LocalFrost.current) + boost + if (Theme.dark) 0.34f else 0f).coerceAtMost(0.95f))
}

/** More body for dark glass over white paper, or its words would fade into it. */
@Composable
fun overPaper(): Float = if (Theme.dark) 0.36f else 0f

@Composable
fun GlassButton(
    onClick: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
    padding: Dp = 16.dp,
    enabled: Boolean = true,
    boost: Float = 0f,
    content: @Composable RowScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val touch = remember(scope) { InteractiveHighlight(scope) }
    val frost = LocalFrost.current
    val body = glassBody(boost)

    Row(
        modifier
            .drawBackdrop(
                backdrop = backdrop,
                shape = { Capsule() },
                effects = {
                    vibrancy()
                    blur(lerp(1.5f, 14f, frost).dp.toPx())
                    lens(16.dp.toPx(), 34.dp.toPx(), chromaticAberration = true)
                },
                layerBlock = {
                    // Swells under the finger and leans towards it, held back
                    // by tanh so it always feels attached.
                    // Something wide swells less, or it would leave the screen.
                    val scale = lerp(1f, 1f + 5.dp.toPx() / maxOf(size.height, size.width * 0.4f), touch.pressProgress)
                    val reach = size.minDimension
                    val drag = touch.offset
                    translationX = reach * tanh(0.05f * drag.x / reach)
                    translationY = reach * tanh(0.05f * drag.y / reach)
                    val stretch = 5.dp.toPx() / size.height
                    val angle = atan2(drag.y, drag.x)
                    scaleX = scale + stretch * abs(cos(angle) * drag.x / size.maxDimension) *
                        (size.width / size.height).fastCoerceAtMost(1f)
                    scaleY = scale + stretch * abs(sin(angle) * drag.y / size.maxDimension) *
                        (size.height / size.width).fastCoerceAtMost(1f)
                },
                onDrawSurface = { drawRect(body) },
            )
            .clickable(
                interactionSource = null,
                indication = null,
                enabled = enabled,
                role = Role.Button,
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            }
            .then(if (enabled) touch.modifier.then(touch.gestureModifier) else Modifier)
            .height(height)
            .defaultMinSize(minWidth = height)
            .padding(horizontal = padding),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
fun GlassIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    tint: Color = Theme.colors.ink,
    boost: Float = 0f,
) = GlassButton(
    onClick, backdrop,
    modifier.semantics(mergeDescendants = true) { contentDescription = label },
    height = size, padding = 0.dp, boost = boost,
) {
    Box(Modifier.size(size), Alignment.Center) {
        Icon(icon, tint, size * 0.46f)
    }
}

/** The same clear glass as the round buttons, for something wider. [more] body can come and go with what is on it. */
@Composable
fun GlassBar(backdrop: Backdrop, modifier: Modifier = Modifier, boost: Float = 0f, radius: Dp = 24.dp, more: () -> Float = { 0f }, content: @Composable BoxScope.() -> Unit) {
    val frost = LocalFrost.current
    val body = glassBody(boost)
    Box(
        modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { RoundedRectangle(radius) },
            effects = {
                vibrancy()
                blur(lerp(1.5f, 14f, frost).dp.toPx())
                lens(16.dp.toPx(), 34.dp.toPx(), chromaticAberration = true)
            },
            onDrawSurface = { drawRect(body.copy(alpha = (body.alpha + more()).coerceAtMost(0.95f))) },
        ),
        contentAlignment = Alignment.CenterStart,
        content = content,
    )
}

/**
 * A pane for sheets and popovers, more frosted than controls so text reads.
 * At full [clarity] it is a bare lens.
 */
@Composable
fun GlassPane(
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    radius: Dp = 34.dp,
    clarity: Float = 0f,
    depth: Dp = 24.dp,
    thick: () -> Float = { 1f },
    content: @Composable BoxScope.() -> Unit,
) {
    val frost = LocalFrost.current
    val thin = glassBody()
    val body = glassBody(boost = 0.36f * (1 - clarity))
    Box(
        modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { RoundedRectangle(radius) },
            effects = {
                vibrancy()
                // A still page was blurred when it was taken.
                if (backdrop !is Still) blur(lerp(lerp(12f, 28f, frost), 0.6f, clarity).dp.toPx())
                lens(lerp(depth.value, depth.value + 2, clarity).dp.toPx(), lerp(depth.value * 1.83f, depth.value * 1.42f, clarity).dp.toPx(), depthEffect = true, chromaticAberration = clarity > 0.5f)
            },
            onDrawSurface = { drawRect(androidx.compose.ui.graphics.lerp(thin, body, thick())) },
        ),
        content = content,
    )
}

class GlassTab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

/**
 * The floating tab bar. A drop of glass rides over the tabs: it lifts off when
 * touched, magnifies and tints what is under it, stretches with speed, and can
 * be dragged between tabs or caught mid-flight.
 */
@Composable
fun GlassTabBar(
    tabs: List<GlassTab>,
    selected: Int,
    onSelect: (Int) -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
) {
    val accent = Theme.colors.ink
    val dark = Theme.dark
    val body = glassBody()
    val frost = LocalFrost.current
    val haptics = LocalHapticFeedback.current
    val latestSelect by rememberUpdatedState(onSelect)
    val latestSelected by rememberUpdatedState(selected)
    val tinted = rememberLayerBackdrop()

    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        val density = LocalDensity.current
        val tabWidth = with(density) { (constraints.maxWidth - 8.dp.toPx()) / tabs.size }
        val scope = rememberCoroutineScope()

        // The whole bar gives slightly when dragged past its ends.
        val pull = remember { Animatable(0f) }
        val barShift by remember(density) {
            derivedStateOf {
                val f = (pull.value / constraints.maxWidth).fastCoerceIn(-1f, 1f)
                with(density) { 4.dp.toPx() * f.sign * EaseOut.transform(abs(f)) }
            }
        }

        val drop = remember(scope, tabWidth) {
            DampedDragAnimation(
                animationScope = scope,
                initialValue = latestSelected.toFloat(),
                valueRange = 0f..(tabs.size - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 78f / 56f,
                onDragStarted = {},
                onDragStopped = {
                    val target = targetValue.fastRoundToInt().fastCoerceIn(0, tabs.size - 1)
                    animateToValue(target.toFloat())
                    if (target != latestSelected) latestSelect(target)
                    scope.launch { pull.animateTo(0f, spring(1f, 300f, 0.5f)) }
                },
                onDrag = { _, amount ->
                    val before = targetValue.fastRoundToInt()
                    updateValue((targetValue + amount.x / tabWidth).fastCoerceIn(0f, (tabs.size - 1).toFloat()))
                    if (targetValue.fastRoundToInt() != before) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }
                    scope.launch { pull.snapTo(pull.value + amount.x) }
                },
            )
        }
        LaunchedEffect(drop, selected) {
            if (drop.targetValue.fastRoundToInt() != selected || drop.targetValue % 1f != 0f) {
                drop.animateToValue(selected.toFloat())
            }
        }
        val glow = remember(scope, tabWidth) {
            InteractiveHighlight(scope) { size, _ ->
                Offset((drop.value + 0.5f) * tabWidth + barShift, size.height / 2f)
            }
        }

        // 1. The bar.
        Row(
            Modifier
                .graphicsLayer { translationX = barShift }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { Capsule() },
                    effects = {
                        vibrancy()
                        blur(lerp(3f, 16f, frost).dp.toPx())
                        lens(24.dp.toPx(), 24.dp.toPx())
                    },
                    layerBlock = {
                        val s = lerp(1f, 1f + 16.dp.toPx() / size.width, drop.pressProgress)
                        scaleX = s
                        scaleY = s
                    },
                    onDrawSurface = { drawRect(body) },
                )
                .then(glow.modifier)
                .height(64.dp)
                .fillMaxWidth()
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { i, tab ->
                TabCell(tab, i == selected, Theme.colors.ink, { 1f }) {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    latestSelect(i)
                }
            }
        }

        // 2. An unseen copy in the accent colour, which the drop looks through.
        Row(
            Modifier
                .clearAndSetSemantics {}
                .alpha(0f)
                .layerBackdrop(tinted)
                .graphicsLayer { translationX = barShift }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { Capsule() },
                    effects = {
                        val p = drop.pressProgress
                        vibrancy()
                        blur(lerp(3f, 16f, frost).dp.toPx())
                        lens(24.dp.toPx() * p, 24.dp.toPx() * p)
                    },
                    highlight = { Highlight.Default.copy(alpha = drop.pressProgress) },
                    onDrawSurface = { drawRect(body) },
                )
                .then(glow.modifier)
                .height(56.dp)
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .graphicsLayer(colorFilter = ColorFilter.tint(accent)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { TabCell(it, true, accent, { lerp(1f, 1.2f, drop.pressProgress) }, null) }
        }

        // 3. The drop.
        Box(
            Modifier
                .padding(horizontal = 4.dp)
                .graphicsLayer { translationX = drop.value * tabWidth + barShift }
                .then(glow.gestureModifier)
                .then(drop.modifier)
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(backdrop, tinted),
                    shape = { Capsule() },
                    effects = {
                        val p = drop.pressProgress
                        lens(10.dp.toPx() * p, 14.dp.toPx() * p, chromaticAberration = true)
                    },
                    highlight = { Highlight.Default.copy(alpha = drop.pressProgress) },
                    shadow = { Shadow(alpha = drop.pressProgress) },
                    innerShadow = { InnerShadow(radius = 8.dp * drop.pressProgress, alpha = drop.pressProgress) },
                    layerBlock = {
                        val v = drop.velocity / 10f
                        scaleX = drop.scaleX / (1f - (v * 0.75f).fastCoerceIn(-0.2f, 0.2f))
                        scaleY = drop.scaleY * (1f - (v * 0.25f).fastCoerceIn(-0.2f, 0.2f))
                    },
                    onDrawSurface = {
                        val p = drop.pressProgress
                        drawRect(if (dark) Color.White.copy(0.12f) else Color.Black.copy(0.08f), alpha = 1f - p)
                        drawRect(Color.Black.copy(alpha = 0.03f * p))
                    },
                )
                .height(56.dp)
                .fillMaxWidth(1f / tabs.size)
        )
    }
}

@Composable
private fun RowScope.TabCell(tab: GlassTab, on: Boolean, color: Color, scale: () -> Float, onClick: (() -> Unit)?) {
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(Capsule())
            .then(
                if (onClick == null) Modifier
                else Modifier
                    .clickable(interactionSource = null, indication = null, role = Role.Tab, onClick = onClick)
                    .semantics { selected = on }
            )
            .graphicsLayer {
                scaleX = scale()
                scaleY = scale()
            },
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(if (on) tab.selectedIcon else tab.icon, color, 24.dp)
        Label(tab.label, Theme.type.tiny.copy(fontSize = 10.5.sp), color)
    }
}
