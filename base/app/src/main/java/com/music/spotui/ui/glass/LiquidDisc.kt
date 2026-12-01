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
fun Modifier.liquidDisc(tint: Color, puck: Boolean = false): Modifier =
    // v1.5.2: no disc at all (bare glyphs on the sheet, like the reference). Only the play
    // button keeps a soft radial glow behind its glyph.
    if (!puck) this else this.drawBehind {
        val r = size.minDimension * 0.95f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.07f), Color.Transparent),
                center = center,
                radius = r,
            ),
            radius = r,
            center = center,
        )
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
