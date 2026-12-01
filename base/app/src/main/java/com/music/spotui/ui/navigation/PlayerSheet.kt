package com.music.spotui.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.navigation.NavController
import com.music.spotui.ui.screens.PlayerScreen
import kotlinx.coroutines.flow.drop

/**
 * The full player, shown over the pages instead of being one of them, like the official
 * app: pulled down, it uncovers the page it was opened from, with the mini player and the
 * tabs already in place, and closing it leaves them there.
 */
object PlayerSheet {
    val open = mutableStateOf(false)

    /** Set when the player is opened from the now-playing card widget: it expands up from the bottom instead of just rising. */
    val fromWidget = mutableStateOf(false)

    fun show() { open.value = true }
    /** True while the player is shown over the lock screen: closing it puts the app away instead of uncovering the pages. */
    val lockMode = mutableStateOf(false)

    fun close() {
        if (lockMode.value) { com.music.spotui.lock.LockPlayer.exit(); return }
        open.value = false
    }

    /** Tap on the widget card: open the player as an expansion of the card, if something is loaded. */
    fun showFromWidget(force: Boolean = false) {
        if (!force && com.music.spotui.di.SongPlayer.nowPlaying.value.uri.isBlank()) return
        fromWidget.value = true
        open.value = true
    }
}

@Composable
fun PlayerOverlay(navController: NavController) {
    // Any navigation from the player (album, artist, playlist…) lands on that page.
    LaunchedEffect(navController) {
        navController.currentBackStackEntryFlow.drop(1).collect { PlayerSheet.close() }
    }
    AnimatedVisibility(
        visible = PlayerSheet.open.value,
        // Liquid motion (taurus "respond"): the player rises on a spring with a little
        // bounce instead of a fixed curve; the exit stays quick and linear-ish.
        enter = if (PlayerSheet.fromWidget.value) {
            // Widget entrance: grows up from the card's place at the bottom, the frosted player fading in as it scales.
            slideInVertically(androidx.compose.animation.core.spring(dampingRatio = 0.82f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow)) { it / 2 } +
                androidx.compose.animation.scaleIn(
                    androidx.compose.animation.core.spring(dampingRatio = 0.82f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow),
                    initialScale = 0.82f,
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f),
                ) + androidx.compose.animation.fadeIn(tween(220))
        } else slideInVertically(androidx.compose.animation.core.spring(dampingRatio = 0.78f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow)) { it },
        exit = slideOutVertically(tween(SHEET_OUT_MS, easing = Accelerate)) { it },
    ) {
        BackHandler { PlayerSheet.close() }
        // The next ordinary open uses the normal rise again.
        DisposableEffect(Unit) { onDispose { PlayerSheet.fromWidget.value = false } }
        val settled = remember { derivedStateOf { transition.currentState == transition.targetState } }
        CompositionLocalProvider(LocalPageSettled provides settled) {
            // A podcast episode gets the podcast player (±15 s, speed, sleep timer, no shuffle);
            // everything else keeps the music player.
            if (com.music.spotui.di.SongPlayer.isEpisode) {
                com.music.spotui.ui.screens.PodcastPlayerScreen(navController)
            } else {
                PlayerScreen(navController)
            }
        }
    }
}
