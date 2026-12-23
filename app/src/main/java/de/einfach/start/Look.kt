package de.einfach.start

import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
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
val Ink = Color(0xFF1A1C22)
val Soft = Color(0xFF44474F)
val Paper = Color(0xFFF8F9FE)
val Surface = Color(0xFFE3E7F0)

// What a button's colour means: green = the main thing to do, or "is on"; red = ends or removes something,
// or is new; blue = everything else.
val Blue = Color(0xFF0B57D0)
val Green = Color(0xFF146C2E)
val Red = Color(0xFFB3261E)
val Slate = Color(0xFF4A5568)

/** The two tones of a Material 3 container: its surface, and what stands on it. */
fun pale(c: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(c.toArgb(), hsv)
    return Color.hsv(hsv[0], hsv[1] * 0.2f, if (hsv[1] < 0.4f) 0.86f else 0.93f) // grey needs to be darker to stand out
}
fun deep(c: Color) = lerp(c, Color.Black, 0.35f)

val OffFill = Color(0xFFEDEFF5)
val OffInk = Color(0xFF5F6470)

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

/** Plain, so that only the things to tap have colour. */
fun Modifier.backdrop() = background(Paper)

/** A flat Material 3 surface: told apart by its tone alone, without border, gradient or shadow. */
fun Modifier.panel(radius: Dp, fill: Color = Surface) = clip(RoundedCornerShape(radius)).background(fill)

/** Everything that can be tapped; sinks in slightly while pressed. */
@Composable
fun PanelButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, radius: Dp = 28.dp, fill: Color = Surface,
    ink: Color = Ink, enabled: Boolean = true, align: Alignment = Alignment.Center, content: @Composable () -> Unit,
) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, spring(0.6f, 700f), label = "press")
    Box(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale }
            .panel(radius, fill)
            .clickable(touch, ripple(), enabled, role = Role.Button, onClick = onClick),
        contentAlignment = align, propagateMinConstraints = false,
    ) { CompositionLocalProvider(LocalContentColor provides ink, content = content) }
}
