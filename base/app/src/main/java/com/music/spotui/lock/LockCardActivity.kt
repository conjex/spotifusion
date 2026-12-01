package com.music.spotui.lock

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Color as AColor
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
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
 * the glass card (cover, title, artist, progress, previous / play-pause / next). It has no
 * navigation, no library, no app pages and no menus: the only things reachable are the three
 * transport controls, a tap on the card (which asks for unlock, then opens the full player) and
 * a swipe sideways or a tap outside (which close it). Screen off, unlock, pause or stop close it.
 */
class LockCardActivity : ComponentActivity() {
    private var leaving = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(false) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        window.setBackgroundDrawable(ColorDrawable(AColor.TRANSPARENT))
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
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

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
private fun LockCard(onExpand: () -> Unit, onClose: () -> Unit) {
    val st = Graph.currentSongState
    val title = st.title.value
    val artist = st.singer.value
    val cover = st.coverUri.value
    val playing = st.playingState.value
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
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 16.dp, top = 8.dp)
            .offset { IntOffset(dragX.roundToInt(), 0) }
            .graphicsLayer {
                scaleX = grow; scaleY = grow
                transformOrigin = TransformOrigin(0.5f, 1f)
                alpha = (1f - abs(dragX) / 900f).coerceIn(0.2f, 1f) * (if (tapped) 0.55f + 0.45f * fade else 1f)
            }
            .clip(shape)
            .background(Color(0xFF1B1B1B))
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = { if (abs(dragX) > 160f) onClose() else dragX = 0f },
                    onDragCancel = { dragX = 0f },
                ) { _, d -> dragX += d }
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { tapped = true },
    ) {
        // Frosted backdrop: the cover, blurred and darkened.
        GlideImage(
            model = cover,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .matchParentSize()
                .then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(36.dp) else Modifier)
                .scale(1.2f),
        )
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.58f)))
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlideImage(
                    model = cover,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)),
                )
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(artist, color = Color.White.copy(alpha = 0.65f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Box(Modifier.padding(top = 16.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.22f))) {
                val f = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
                Box(Modifier.fillMaxWidth(f).height(4.dp).background(Color.White))
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(fmt(pos), color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                Text("-" + fmt((dur - pos).coerceAtLeast(0)), color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val prevS = remember { MutableInteractionSource() }
                val playS = remember { MutableInteractionSource() }
                val nextS = remember { MutableInteractionSource() }
                Image(
                    painter = painterResource(R.drawable.ic_player_back),
                    contentDescription = null,
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color.White),
                    modifier = Modifier.size(52.dp).pressScale(prevS, 0.9f).pressGlow(prevS)
                        .clickable(prevS, indication = null) { SongPlayer.previous() }.padding(12.dp),
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(64.dp).pressScale(playS, 0.9f).pressGlow(playS)
                        .clickable(playS, indication = null) { if (SongPlayer.isPlaying()) SongPlayer.pause() else SongPlayer.play() },
                ) {
                    PlayPauseIcon(playing = playing, contentDescription = null, tint = Color.White, modifier = Modifier.size(38.dp))
                }
                Image(
                    painter = painterResource(R.drawable.ic_player_skip),
                    contentDescription = null,
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color.White),
                    modifier = Modifier.size(52.dp).pressScale(nextS, 0.9f).pressGlow(nextS)
                        .clickable(nextS, indication = null) { SongPlayer.next() }.padding(12.dp),
                )
            }
        }
    }
}

