package com.stacq.ptu.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.stacq.ptu.R

/** Black and white. Red only warns; green marks what the department has. */
class Colors(
    val bg: Color, val card: Color, val sunken: Color, val ink: Color, val muted: Color,
    val line: Color, val pen: Color, val onPen: Color, val red: Color, val green: Color,
)

private val Light = Colors(
    Color(0xFFF2F2F5), Color.White, Color(0xFFE6E6EB), Color(0xFF0C0C0F), Color(0xFF63636C),
    Color(0xFFE4E4E9), Color(0xFF0C0C0F), Color.White, Color(0xFFD12F28), Color(0xFF137A43),
)
private val Dark = Colors(
    Color(0xFF000000), Color(0xFF19191C), Color(0xFF29292E), Color(0xFFF5F5F7), Color(0xFF9C9CA5),
    Color(0xFF2A2A2F), Color(0xFFF5F5F7), Color(0xFF0C0C0F), Color(0xFFFF6B62), Color(0xFF55D68D),
)

@OptIn(ExperimentalTextApi::class)
private val Schibsted = FontFamily(
    listOf(400, 500, 600, 700, 800).map {
        Font(R.font.schibsted, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    }
)

private fun style(size: Double, line: Double, weight: Int, track: Double = 0.0) = TextStyle(
    fontFamily = Schibsted, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight), letterSpacing = track.sp,
)

object Type {
    val hero = style(38.0, 42.0, 700, -1.3)
    val large = style(34.0, 38.0, 700, -1.0)
    val title = style(20.0, 25.0, 700, -0.35)
    val strong = style(16.5, 21.0, 600, -0.15)
    val body = style(16.0, 23.0, 400)
    val small = style(13.5, 18.0, 400)
    val tiny = style(11.0, 13.0, 600)
}

private val LocalColors = staticCompositionLocalOf { Light }
private val LocalDark = staticCompositionLocalOf { false }

object Theme {
    val colors: Colors @Composable get() = LocalColors.current
    val dark: Boolean @Composable get() = LocalDark.current
    val type get() = Type
}

@Composable
fun StacqTheme(dark: Boolean, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalColors provides if (dark) Dark else Light, LocalDark provides dark, content = content)

@Composable
fun Label(
    text: String,
    style: TextStyle = Type.body,
    color: Color = Theme.colors.ink,
    modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
) = BasicText(
    text, modifier, style.copy(color = color, textAlign = align),
    maxLines = maxLines, overflow = TextOverflow.Ellipsis,
)

@Composable
fun Icon(icon: ImageVector, color: Color, size: Dp, modifier: Modifier = Modifier) =
    Image(icon, null, modifier.size(size), colorFilter = ColorFilter.tint(color))
