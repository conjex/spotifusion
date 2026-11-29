package com.music.spotui.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass

/**
 * Liquid Glass for sigma spotify, translated from taurus's redesign (SGGlass/SGRKit):
 * real blur behind translucent panels, a bright specular edge, a hairline outline and
 * layered depth. Visual layer only — nothing here touches playback, sign-in, search,
 * downloads or the API. Where glass cannot render (no capture source in scope, an old
 * Android, reduced transparency), the same modifier draws a plain opaque panel instead.
 */
object Glass {
    // Taurus SGRTokens, in dp.
    val CardRadius = 16.dp
    val CoverRadius = 8.dp
    val BarRadius = 28.dp
    val CircleSize = 44.dp
    val ActionHeight = 48.dp
    val SideMargin = 16.dp

    // Taurus palette: white fill at 16%, hairline at 12%, prominent film +14%.
    val Fill = Color.White.copy(alpha = 0.16f)
    val Hairline = Color.White.copy(alpha = 0.12f)
    /** The plain opaque panel a glass surface degrades to. */
    val Panel = Color(0xFF242424)

    val CardShape = RoundedCornerShape(CardRadius)
    val BarShape = RoundedCornerShape(BarRadius)
    val CapsuleShape = RoundedCornerShape(50)
}

/**
 * The capture source the app's glass reads. Provided by App() (the pages) and overridden by
 * the full player (its own backdrop). Null outside those: glass falls back to an opaque panel.
 */
val LocalGlassState: ProvidableCompositionLocal<HazeState?> = compositionLocalOf { null }

/**
 * One liquid-glass surface: blurred, tinted, specular-edged when a [LocalGlassState] source is
 * in scope; an opaque [fallback] panel with a hairline border when it is not.
 */
/**
 * Static frost: the same translucent fill + hairline with NO blur pass. Used where nothing
 * behind the surface moves enough to notice, or where live capture costs too much (screens
 * rebuilt on every tab switch). Over the app's ambient field it reads as the same glass for
 * a fraction of the frame cost.
 */
fun Modifier.frostPanel(
    cornerShape: RoundedCornerShape = Glass.CardShape,
    tintColor: Color = Glass.Fill,
): Modifier = this.clip(cornerShape).background(tintColor).border(1.dp, Glass.Hairline, cornerShape)

/**
 * Static frost with a soft vertical gradient and a top-bright hairline: over near-black a
 * flat tint reads as a solid box (his Library/Search screenshots), while this still reads
 * as glass. Same cost as [frostPanel] - one gradient fill, one gradient stroke, no blur.
 */
fun Modifier.frostGlass(
    cornerShape: RoundedCornerShape = Glass.CardShape,
    topAlpha: Float = 0.14f,
    bottomAlpha: Float = 0.07f,
): Modifier = this
    .clip(cornerShape)
    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = topAlpha), Color.White.copy(alpha = bottomAlpha))))
    .border(
        1.dp,
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.07f))),
        cornerShape,
    )

@Composable
fun Modifier.glassPanel(
    cornerShape: RoundedCornerShape = Glass.CardShape,
    tintColor: Color = Glass.Fill,
    fallback: Color = Glass.Panel,
): Modifier {
    val state = LocalGlassState.current
    val style = remember(cornerShape, tintColor, fallback) {
        GlassStyle.regular.then {
            shape(cornerShape)
            tint(tintColor)
            // Haze 2.1 has no fallbackColor: on devices where the runtime glass path is
            // unavailable, the fallback delegate composites backgroundColor + tint, so the
            // opaque panel below keeps these surfaces readable there.
            backgroundColor(fallback)
        }
    }
    return if (state != null) {
        hazeGlass(HazeInput.Sources(state), style = style)
    } else {
        clip(cornerShape)
            .background(fallback)
            .border(1.dp, Glass.Hairline, cornerShape)
    }
}
