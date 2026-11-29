package com.music.spotui.ui.glass

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/**
 * Glass for the app's bottom sheets (v1.4.1). ModalBottomSheet lives in its own window, so
 * the live Haze capture cannot see the app behind it. Instead the sheet snapshots the
 * activity window ONCE when it opens (PixelCopy excludes the sheet's own dialog window),
 * blurs the shot with a cheap 8x downscale, and draws it bottom-aligned behind a dark tint:
 * real frosted glass over the app, computed once per open, never per frame. If the capture
 * fails the sheet is a plain translucent dark panel in the same shape.
 */
private val SheetTint = Color(0xFF101010).copy(alpha = 0.62f)
private val SheetTintFallback = Color(0xFF161616).copy(alpha = 0.94f)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun blur(src: Bitmap): Bitmap {
    val w = (src.width / 8).coerceAtLeast(1)
    val h = (src.height / 8).coerceAtLeast(1)
    val small = Bitmap.createScaledBitmap(src, w, h, true)
    val out = Bitmap.createScaledBitmap(small, src.width, src.height, true)
    if (small !== out) small.recycle()
    src.recycle()
    return out
}

@Composable
private fun rememberSheetBackdrop(): ImageBitmap? {
    val context = LocalContext.current
    val backdrop = remember { mutableStateOf<ImageBitmap?>(null) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val activity = context.findActivity() ?: return@LaunchedEffect
        val view = activity.window?.decorView ?: return@LaunchedEffect
        val w = view.width
        val h = view.height
        if (w <= 0 || h <= 0) return@LaunchedEffect
        runCatching {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            PixelCopy.request(activity.window, Rect(0, 0, w, h), bmp, { result ->
                if (result == PixelCopy.SUCCESS) {
                    backdrop.value = runCatching { blur(bmp).asImageBitmap() }.getOrNull()
                } else {
                    bmp.recycle()
                }
            }, Handler(Looper.getMainLooper()))
        }
    }
    return backdrop.value
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = Color.Transparent,
    ) {
        val backdrop = rememberSheetBackdrop()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val shot = backdrop
                    if (shot != null) {
                        // Bottom-aligned: the sheet is bottom-anchored and full-width, so the
                        // capture's bottom edge lines up with the sheet's bottom edge and the
                        // app appears to continue, frosted, inside the sheet.
                        drawImage(
                            image = shot,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(shot.width, shot.height),
                            dstOffset = IntOffset(0, size.height.toInt() - shot.height),
                            dstSize = IntSize(size.width.toInt(), shot.height),
                        )
                        drawRect(SheetTint)
                    } else {
                        drawRect(SheetTintFallback)
                    }
                },
        ) {
            content()
        }
    }
}
