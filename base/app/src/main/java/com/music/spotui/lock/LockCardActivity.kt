package com.music.spotui.lock

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color as AColor
import android.graphics.drawable.ColorDrawable
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.VolumeMute
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.myspoti.engine.R
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.music.spotui.di.Graph
import com.music.spotui.di.SongPlayer
import com.music.spotui.ui.components.PlayPauseIcon
import com.music.spotui.ui.components.pressGlow
import com.music.spotui.ui.components.pressScale
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The lock screen card: a small window over the keyguard, bottom anchored, that contains ONLY
 * the card (cover, title, artist, progress, transport, volume, output device). It has no
 * navigation, no library, no app pages and no menus: the only things reachable are the
 * transport controls, the volume slider, a tap on the card (which asks for unlock, then opens
 * the full player) and a swipe sideways or a tap outside (which close it). Screen off, unlock,
 * pause or stop close it.
 */
class LockCardActivity : ComponentActivity() {
    private var leaving = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(false) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        window.setBackgroundDrawable(ColorDrawable(AColor.TRANSPARENT))
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        window.setGravity(android.view.Gravity.BOTTOM)
        setFinishOnTouchOutside(true)
        LockPlayer.exitHook = { runOnUiThread { leave() } }
        LockPlayer.unlockHook = { runOnUiThread { leave() } }
        setContent {
            LockCard(
                onExpand = { expand() },
                onClose = { leave() },
            )
        }
        LockPlayer.markShown(this)
    }

    private fun leave() {
        if (leaving) return
        leaving = true
        finish()
    }

    /** Tap on the card: ask for unlock (the player is not shown over a locked screen), then open the full player. */
    private fun expand() {
        if (leaving) return
        leaving = true
        val km = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        val open = {
            startActivity(
                Intent(this, app.myspoti.MainActivity::class.java)
                    .putExtra("open_player", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            )
            finish()
        }
        if (!km.isKeyguardLocked) { open(); return }
        km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { open() }
            override fun onDismissCancelled() { finish() }
            override fun onDismissError() { finish() }
        })
    }

    override fun onStop() {
        super.onStop()
        if (!leaving) leave()
    }

    override fun onDestroy() {
        LockPlayer.exitHook = null
        LockPlayer.unlockHook = null
        super.onDestroy()
    }
}

private fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

/** The output device the music is actually going to, or null when the system will not say. */
private fun outputDeviceName(am: AudioManager): String? {
    val outputs = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull() ?: return null
    val headsetTypes = intArrayOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_USB_HEADSET,
    )
    val headset = outputs.firstOrNull { it.type in headsetTypes }
    if (headset != null) {
        val n = headset.productName?.toString()?.trim().orEmpty()
        return if (n.isNotBlank() && !n.equals("unknown", true)) n else null
    }
    return if (outputs.any { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }) "Phone speaker" else null
}

private fun isBluetooth(am: AudioManager): Boolean {
    val outputs = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull() ?: return false
    return outputs.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
}

/**
 * The card, matched to the iOS expanded-player reference: one tall dark frosted sheet, the
 * cover nearly card-wide at the top, title and artist under it, a thin progress bar with a
 * round knob and the two times below, three large bare transport glyphs, a volume row and the
 * output device pill at the bottom.
 */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun LockCard(onExpand: () -> Unit, onClose: () -> Unit) {
    val st = Graph.currentSongState
    val title = st.title.value
    val artist = st.singer.value
    val cover = st.coverUri.value
    val playing = st.playingState.value
    val context = LocalContext.current
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    var pos by remember { mutableStateOf(0L) }
    var dur by remember { mutableStateOf(0L) }
    // Progress ticks once a second, only while this card is on screen and playing.
    LaunchedEffect(playing) {
        while (true) {
            pos = SongPlayer.getCurrentPosition()
            dur = SongPlayer.getDuration()
            if (!playing) break
            delay(1000)
        }
    }
    val maxVol = remember { audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 0 }
    var volume by remember { mutableIntStateOf(audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0) }
    val device = remember { audio?.let { outputDeviceName(it) } }
    val deviceIsBt = remember { audio?.let { isBluetooth(it) } ?: false }

    var dragX by remember { mutableFloatStateOf(0f) }
    var tapped by remember { mutableStateOf(false) }
    val grow by animateFloatAsState(
        if (tapped) 1.07f else 1f,
        spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
        label = "grow",
    )
    val fade by animateFloatAsState(if (tapped) 0f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "fade")
    LaunchedEffect(tapped) { if (tapped) { delay(140); onExpand() } }

    val shape = RoundedCornerShape(28.dp)
    Box(Modifier.fillMaxSize()) {
        // Tap anywhere off the card puts it away.
        Box(
            Modifier
                .matchParentSize()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClose() },
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(0.88f)
                .padding(bottom = 22.dp)
                .offset { IntOffset(dragX.roundToInt(), 0) }
                .graphicsLayer {
                    scaleX = grow
                    scaleY = grow
                    transformOrigin = TransformOrigin(0.5f, 1f)
                    alpha = (1f - abs(dragX) / 900f).coerceIn(0.2f, 1f) * (if (tapped) 0.55f + 0.45f * fade else 1f)
                }
                .clip(shape)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = { if (abs(dragX) > 160f) onClose() else dragX = 0f },
                        onDragCancel = { dragX = 0f },
                    ) { _, d -> dragX += d }
                }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { tapped = true },
        ) {
            // Dark frosted sheet: the cover blurred at a high radius (RenderEffect on 12+),
            // a strong near-black scrim so it reads dark like the reference, then the rim.
            GlideImage(
                model = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .scale(1.5f)
                    .then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(80.dp) else Modifier),
            )
            Box(Modifier.matchParentSize().background(Color(0xFF101010).copy(alpha = 0.80f)))
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.06f),
                                Color.White.copy(alpha = 0.01f),
                                Color.Black.copy(alpha = 0.12f),
                            ),
                        ),
                    ),
            )
            Box(
                Modifier
                    .matchParentSize()
                    .border(
                        1.dp,
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.16f),
                                Color.White.copy(alpha = 0.08f),
                                Color.White.copy(alpha = 0.05f),
                            ),
                        ),
                        shape,
                    ),
            )
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 14.dp)) {
                GlideImage(
                    model = cover,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)),
                )
                Text(
                    title,
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 16.dp),
                )
                Text(
                    artist,
                    color = Color(0xFF8E8E93),
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
                val fraction = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
                Canvas(Modifier.fillMaxWidth().padding(top = 18.dp).height(12.dp)) {
                    val cy = size.height / 2f
                    val r = 5.dp.toPx()
                    val track = 4.dp.toPx()
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.30f),
                        topLeft = Offset(0f, cy - track / 2f),
                        size = Size(size.width, track),
                        cornerRadius = CornerRadius(track / 2f, track / 2f),
                    )
                    val x = size.width * fraction
                    if (x > 0f) {
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(0f, cy - track / 2f),
                            size = Size(x.coerceAtLeast(track), track),
                            cornerRadius = CornerRadius(track / 2f, track / 2f),
                        )
                        drawCircle(Color.White, radius = r, center = Offset(x, cy))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(fmt(pos), color = Color(0xFF8E8E93), fontSize = 12.sp)
                    Text("-" + fmt((dur - pos).coerceAtLeast(0)), color = Color(0xFF8E8E93), fontSize = 12.sp)
                }
                // Large bare glyphs, no discs.
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val prevS = remember { MutableInteractionSource() }
                    val playS = remember { MutableInteractionSource() }
                    val nextS = remember { MutableInteractionSource() }
                    Image(
                        painter = painterResource(R.drawable.ic_player_back),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(Color.White),
                        modifier = Modifier
                            .size(64.dp)
                            .pressScale(prevS, 0.9f)
                            .pressGlow(prevS)
                            .clickable(prevS, indication = null) { SongPlayer.previous() }
                            .padding(15.dp),
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .padding(horizontal = 24.dp)
                            .size(76.dp)
                            .pressScale(playS, 0.9f)
                            .pressGlow(playS)
                            .clickable(playS, indication = null) { if (SongPlayer.isPlaying()) SongPlayer.pause() else SongPlayer.play() },
                    ) {
                        PlayPauseIcon(playing = playing, contentDescription = null, tint = Color.White, modifier = Modifier.size(48.dp))
                    }
                    Image(
                        painter = painterResource(R.drawable.ic_player_skip),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(Color.White),
                        modifier = Modifier
                            .size(64.dp)
                            .pressScale(nextS, 0.9f)
                            .pressGlow(nextS)
                            .clickable(nextS, indication = null) { SongPlayer.next() }
                            .padding(15.dp),
                    )
                }
                // Volume: wired to the media stream, so dragging it really changes the volume.
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.VolumeMute,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.size(18.dp),
                    )
                    if (maxVol > 0) {
                        VolumeBar(
                            fraction = volume.toFloat() / maxVol,
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                            onChange = { f ->
                                val v = (f * maxVol).roundToInt().coerceIn(0, maxVol)
                                if (v != volume) {
                                    volume = v
                                    runCatching { audio?.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0) }
                                }
                            },
                        )
                    } else {
                        Box(Modifier.weight(1f).padding(horizontal = 12.dp))
                    }
                    Icon(
                        Icons.Filled.VolumeUp,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.size(18.dp),
                    )
                }
                if (device != null) {
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.Center) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.08f))
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                if (deviceIsBt) Icons.Filled.Bluetooth else Icons.Filled.VolumeUp,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                device,
                                color = Color.White.copy(alpha = 0.9f),
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A plain volume slider: thin track, white played part and a round thumb, dragged or tapped. */
@Composable
private fun VolumeBar(fraction: Float, modifier: Modifier = Modifier, onChange: (Float) -> Unit) {
    var local by remember { mutableFloatStateOf(fraction) }
    LaunchedEffect(fraction) { local = fraction }
    Canvas(
        modifier
            .height(24.dp)
            .pointerInput(Unit) {
                detectTapGestures { o -> onChange((o.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    onChange((change.position.x / size.width).coerceIn(0f, 1f))
                }
            },
    ) {
        val cy = size.height / 2f
        val track = 4.dp.toPx()
        val r = 6.dp.toPx()
        drawRoundRect(
            color = Color.White.copy(alpha = 0.28f),
            topLeft = Offset(0f, cy - track / 2f),
            size = Size(size.width, track),
            cornerRadius = CornerRadius(track / 2f, track / 2f),
        )
        val x = size.width * local.coerceIn(0f, 1f)
        if (x > 0f) {
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(0f, cy - track / 2f),
                size = Size(x.coerceAtLeast(track), track),
                cornerRadius = CornerRadius(track / 2f, track / 2f),
            )
            drawCircle(Color.White, radius = r, center = Offset(x, cy))
        }
    }
}
