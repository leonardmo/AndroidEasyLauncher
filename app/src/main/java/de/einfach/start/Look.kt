package de.einfach.start

import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Text is always dark on light or white on a strong colour, at least 4.5:1.
val Ink = Color(0xFF1B2130)
val Soft = Color(0xFF4C5463)
val Paper = Color(0xFFF4F1EA)

// What a button's colour means: green = the main thing to do, or "is on"; red = ends or removes something,
// or is new; blue = everything else.
val Blue = Color(0xFF1D5196)
val Green = Color(0xFF1A7440)
val Red = Color(0xFFB3261E)
val Slate = Color(0xFF4A5568)

fun pale(c: Color) = lerp(Color.White, c, 0.15f)
fun edge(c: Color) = lerp(Color.White, c, 0.34f)
fun deep(c: Color) = lerp(c, Color.Black, 0.25f)

/** Open Sans: large, open letters. The same on both devices, whatever font Samsung is set to. */
@OptIn(ExperimentalTextApi::class)
val Legible = FontFamily(listOf(FontWeight.Normal, FontWeight.Bold).map {
    Font(R.font.open_sans, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)))
})

/** Our pages are always light, so the clock and symbols at the top must be dark even in the system's dark mode. */
fun ComponentActivity.lightEdges() {
    val style = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
    enableEdgeToEdge(style, style)
}

@Composable
fun Look(content: @Composable () -> Unit) = MaterialTheme(lightColorScheme(primary = Blue, onSurface = Ink)) {
    CompositionLocalProvider(
        LocalTextStyle provides TextStyle(fontFamily = Legible, letterSpacing = 0.sp),
        LocalContentColor provides Ink, content = content,
    )
}

/** Plain and warm, so that only the things to tap have colour. */
fun Modifier.backdrop() = background(Paper)

/** Solid surface with a slight fall of light, a clear edge and a soft shadow. */
fun Modifier.panel(radius: Dp, fill: Color = Color.White, edge: Color = Color(0xFFDDD8CC), raised: Boolean = true, line: Dp = 1.5.dp): Modifier {
    val shape = RoundedCornerShape(radius)
    return this
        .then(if (raised) Modifier.softShadow(radius) else Modifier)
        .clip(shape)
        .background(Brush.verticalGradient(listOf(lerp(fill, Color.White, 0.06f), lerp(fill, Color.Black, if (fill.luminance() > 0.5f) 0f else 0.05f))))
        .border(line, edge, shape)
}

private fun Modifier.softShadow(radius: Dp) = drawBehind {
    val r = CornerRadius(radius.toPx())
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.White.toArgb()
        setShadowLayer(6.dp.toPx(), 0f, 2.dp.toPx(), Color(0x2E3A3020).toArgb())
    }
    drawContext.canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r.x, r.y, paint)
}

/** Everything that can be tapped; sinks in slightly while pressed. */
@Composable
fun PanelButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, radius: Dp = 20.dp, fill: Color = Color.White,
    edge: Color = Color(0xFFDDD8CC), ink: Color = Ink, enabled: Boolean = true, line: Dp = 1.5.dp,
    align: Alignment = Alignment.Center, content: @Composable () -> Unit,
) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, spring(0.6f, 700f), label = "press")
    Box(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale }
            .panel(radius, fill, edge, raised = enabled, line = line)
            .clickable(touch, ripple(), enabled, role = Role.Button, onClick = onClick),
        contentAlignment = align, propagateMinConstraints = false,
    ) { CompositionLocalProvider(LocalContentColor provides ink, content = content) }
}
