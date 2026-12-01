package com.music.spotui.ui.glass

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp

/**
 * A liquid-glass disc for the player's transport controls (v1.5): a soft drop shadow so it sits
 * above the sheet, a vertical gradient body picking up the backdrop colour, a soft inner glow and
 * a blurred highlight at the top-left, a rim only where light would hit (bright over the top-left
 * ~120 degrees, a faint 0.5dp edge bottom-right), and for the puck an inner shadow on the bottom
 * edge plus a specular that follows the circle's curve and is clipped to it. Drawn with plain
 * gradients: no blur pass, no offscreen layer except the glyph shadow.
 */
fun Modifier.liquidDisc(tint: Color, puck: Boolean = false): Modifier = this
    // 1. Drop shadow (outside the clip): a radial falloff below the disc.
    .drawBehind {
        val r = size.minDimension / 2f
        val lift = (if (puck) 5.dp else 3.dp).toPx()
        val spread = (if (puck) 12.dp else 8.dp).toPx()
        drawCircle(
            brush = Brush.radialGradient(
                0.60f to Color.Black.copy(alpha = if (puck) 0.42f else 0.32f),
                1f to Color.Transparent,
                center = Offset(size.width / 2f, size.height / 2f + lift),
                radius = r + spread,
            ),
            radius = r + spread,
            center = Offset(size.width / 2f, size.height / 2f + lift),
        )
    }
    .clip(CircleShape)
    // 2. Body, inner glow, highlight, inner shadow.
    .drawBehind {
        val w = size.width
        val h = size.height
        val r = size.minDimension / 2f
        val top = lerp(Color.White, tint, 0.28f)
        val bottom = lerp(tint, Color.Black, 0.55f)
        drawRect(Brush.verticalGradient(listOf(
            top.copy(alpha = if (puck) 0.30f else 0.24f),
            bottom.copy(alpha = if (puck) 0.42f else 0.36f),
        )))
        // Broad soft inner glow.
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color.White.copy(alpha = if (puck) 0.14f else 0.10f), Color.Transparent),
                center = Offset(w * 0.5f, h * 0.36f), radius = r * 0.95f),
            radius = r, center = Offset(w / 2f, h / 2f),
        )
        // Soft blurred highlight near the top-left, inside the circle.
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color.White.copy(alpha = if (puck) 0.30f else 0.22f), Color.Transparent),
                center = Offset(w * 0.34f, h * 0.27f), radius = r * 0.55f),
            radius = r, center = Offset(w / 2f, h / 2f),
        )
        if (puck) {
            // Inner shadow hugging the bottom edge.
            drawCircle(
                brush = Brush.radialGradient(
                    0f to Color.Transparent, 0.74f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.38f),
                    center = Offset(w / 2f, h * 0.44f), radius = r * 1.08f),
                radius = r, center = Offset(w / 2f, h / 2f),
            )
        }
    }
    // 3. Rim and specular, over the content.
    .drawWithContent {
        drawContent()
        val rimW = (if (puck) 1.5.dp else 1.dp).toPx()
        val half = rimW / 2f
        val box = Size(size.width - rimW, size.height - rimW)
        val at = Offset(half, half)
        // Bright rim over the top-left ~120 degrees (centred on 225deg), fading out at both ends.
        val lit = Brush.sweepGradient(
            0f to Color.Transparent,
            0.458f to Color.Transparent,
            0.625f to Color.White.copy(alpha = if (puck) 0.95f else 0.85f),
            0.792f to Color.Transparent,
            1f to Color.Transparent,
            center = Offset(size.width / 2f, size.height / 2f),
        )
        drawArc(lit, startAngle = 165f, sweepAngle = 120f, useCenter = false, topLeft = at, size = box,
            style = Stroke(width = rimW, cap = StrokeCap.Butt))
        // A much fainter 0.5dp light along the bottom-right edge (centred on ~40deg).
        val faintW = 0.5.dp.toPx()
        val faintBox = Size(size.width - faintW, size.height - faintW)
        val faint = Brush.sweepGradient(
            0f to Color.Transparent,
            0.03f to Color.Transparent,
            0.11f to Color.White.copy(alpha = 0.20f),
            0.22f to Color.Transparent,
            1f to Color.Transparent,
            center = Offset(size.width / 2f, size.height / 2f),
        )
        drawArc(faint, startAngle = 0f, sweepAngle = 100f, useCenter = false, topLeft = Offset(faintW / 2f, faintW / 2f), size = faintBox,
            style = Stroke(width = faintW))
        if (puck) {
            // Specular: a wide arc that follows the circle's curve just inside the rim, clipped
            // to the circle by the clip above, fading out at its ends (no floating crescent).
            val sw = 3.dp.toPx()
            val inset = rimW + sw / 2f + 1.dp.toPx()
            val spec = Brush.sweepGradient(
                0f to Color.Transparent,
                0.50f to Color.Transparent,
                0.625f to Color.White.copy(alpha = 0.40f),
                0.75f to Color.Transparent,
                1f to Color.Transparent,
                center = Offset(size.width / 2f, size.height / 2f),
            )
            drawArc(spec, startAngle = 180f, sweepAngle = 90f, useCenter = false,
                topLeft = Offset(inset, inset), size = Size(size.width - 2 * inset, size.height - 2 * inset),
                style = Stroke(width = sw, cap = StrokeCap.Butt))
        }
    }

/** A faint dark copy of the glyph just below it, so it sits on the glass. */
fun Modifier.glyphShadow(): Modifier = this.drawWithContent {
    drawIntoCanvas { c ->
        val paint = Paint().apply { colorFilter = ColorFilter.tint(Color.Black.copy(alpha = 0.35f)) }
        c.saveLayer(Rect(0f, 0f, size.width, size.height + 4.dp.toPx()), paint)
        translate(0f, 1.5.dp.toPx()) { this@drawWithContent.drawContent() }
        c.restore()
    }
    drawContent()
}
