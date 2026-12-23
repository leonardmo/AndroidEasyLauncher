package de.einfach.start

import android.graphics.Paint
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
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Calm, softly coloured backdrop that the glass surfaces pick up. */
fun Modifier.backdrop() = drawWithCache {
    val base = Brush.verticalGradient(listOf(Color(0xFFDCEBF8), Color(0xFFF3EEF6), Color(0xFFFBEBDD)))
    fun glow(color: Color, x: Float, y: Float, r: Float) = Brush.radialGradient(
        listOf(color, color.copy(alpha = 0f)), Offset(size.width * x, size.height * y), size.maxDimension * r,
    )
    val glows = listOf(
        glow(Color(0xB38CC4F0), 0.08f, 0.15f, 0.45f),
        glow(Color(0x99C9B4F2), 0.95f, 0.05f, 0.42f),
        glow(Color(0x99FFC79C), 0.85f, 0.95f, 0.45f),
        glow(Color(0x8099DDD0), 0.15f, 1.0f, 0.42f),
    )
    onDrawBehind {
        drawRect(base)
        glows.forEach { drawRect(it) }
    }
}

/**
 * Glass: see-through fill, light falling from above, bright rim, soft shadow.
 * [tint] null is clear glass for dark text; a colour is dense enough to carry white text.
 */
fun Modifier.glass(radius: Dp, tint: Color? = null, rim: Color? = null, raised: Boolean = true): Modifier {
    val shape = RoundedCornerShape(radius)
    val fill = if (tint == null) listOf(Color(0xD9FFFFFF), Color(0x8CFFFFFF), Color(0xA6FFFFFF))
    else listOf(lerp(tint, Color.White, 0.14f), tint, lerp(tint, Color.Black, 0.10f))
    val edge = if (rim != null) listOf(rim, rim)
    else if (tint == null) listOf(Color.White, Color(0x66FFFFFF), Color(0xCCFFFFFF))
    else listOf(Color(0xB3FFFFFF), Color(0x1AFFFFFF), Color(0x59FFFFFF))
    return this
        .then(if (raised) Modifier.softShadow(radius, tint ?: Color(0xFF3A5578)) else Modifier)
        .clip(shape)
        .background(Brush.verticalGradient(fill))
        .border(if (rim != null) 3.dp else 1.5.dp, Brush.linearGradient(edge), shape)
}

/** Drawn only outside the shape, so it does not shine through the glass. */
private fun Modifier.softShadow(radius: Dp, color: Color) = drawBehind {
    val r = CornerRadius(radius.toPx())
    val path = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, r)) }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = Color.White.toArgb()
        setShadowLayer(12.dp.toPx(), 0f, 5.dp.toPx(), color.copy(alpha = 0.28f).toArgb())
    }
    clipPath(path, ClipOp.Difference) {
        drawContext.canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r.x, r.y, paint)
    }
}

/** Every tappable glass element; sinks in slightly while pressed. */
@Composable
fun GlassButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, radius: Dp = 24.dp, tint: Color? = null,
    rim: Color? = null, enabled: Boolean = true, contentColor: Color = if (tint == null) Ink else Color.White,
    content: @Composable () -> Unit,
) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, spring(0.6f, 700f), label = "press")
    Box(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale }
            .glass(radius, tint, rim, raised = enabled)
            .clickable(touch, ripple(), enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center, propagateMinConstraints = false,
    ) { CompositionLocalProvider(LocalContentColor provides contentColor, content = content) }
}
