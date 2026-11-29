package com.music.spotui.ui.navigation

import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.compose.ui.res.stringResource
import app.myspoti.engine.R

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.music.spotui.ui.components.MiniPlayer
import com.music.spotui.ui.glass.frostPanel
import com.music.spotui.ui.glass.glassPanel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

import androidx.compose.foundation.layout.navigationBarsPadding

/**
 * What re-tapping the tab you are already on does in the official app: Home and Library
 * scroll their list back to the top without reloading anything, Search focuses its field.
 * The bar only sees the tap; the list state and the text field live inside the screens,
 * so the tap is published here and each screen collects its own event.
 */
object TabReselect {
    // replay = 0 + a one-slot buffer: a tap is never held back, and a tap that lands while
    // the screen is not composed is simply dropped rather than replayed on the next visit.
    private val _home = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(
        extraBufferCapacity = 1, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    private val _library = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(
        extraBufferCapacity = 1, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    private val _search = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(
        extraBufferCapacity = 1, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )

    val home: kotlinx.coroutines.flow.SharedFlow<Unit> = _home
    val library: kotlinx.coroutines.flow.SharedFlow<Unit> = _library
    val search: kotlinx.coroutines.flow.SharedFlow<Unit> = _search

    fun emit(route: String) {
        when (route) {
            Routes.Home.route -> _home.tryEmit(Unit)
            Routes.Library.route -> _library.tryEmit(Unit)
            Routes.Search.route -> _search.tryEmit(Unit)
        }
    }
}

class NoRippleInteractionSource : MutableInteractionSource {

    override val interactions: Flow<Interaction> = emptyFlow()

    override suspend fun emit(interaction: Interaction) {}

    override fun tryEmit(interaction: Interaction) = true
}

@Composable
fun MainBottomNavigation(navController: NavHostController, bottomBarState: MutableState<Boolean>, bottomBarPlayerState : MutableState<Boolean>) {

    val navItems = listOf(
        Routes.Home,
        Routes.Search,
        Routes.Library
    )
    // Visibility follows the screen actually shown (not flags each screen sets,
    // which raced during transitions and left the mini player over the full one).
    val shownRoute = navController.currentBackStackEntryAsState().value?.destination?.route
    // The SpotiFLAC verification too: under the bar its retry and skip buttons were out of reach.
    val fullScreen = shownRoute == Routes.Player.route || shownRoute == Routes.Queue.route || shownRoute == Routes.Spotiflac.route
    val hasTrack = com.music.spotui.di.Graph.currentSongState.title.value.isNotBlank()
    // No motion of its own: the bar sits above the pages, so sliding it while the
    // player rises (or collapses behind it) made one gesture look like two.
    AnimatedVisibility(
        visible = !fullScreen,
        enter = androidx.compose.animation.EnterTransition.None,
        exit = androidx.compose.animation.ExitTransition.None,
        content = {
            Box(
                contentAlignment = Alignment.BottomCenter,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        // Solid bar setting respected as-is; otherwise the glass bar below
                        // carries the separation, so the old black fade is gone.
                        if (com.music.spotui.data.preferences.SolidNavBar.on) Modifier.background(Color(0xFF121212))
                        else Modifier
                    )
            ) {

                Column(modifier = Modifier.navigationBarsPadding().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}) {

                    AnimatedVisibility(
                        visible = hasTrack,
                        enter = slideInVertically(initialOffsetY = { it }),
                        exit = slideOutVertically(targetOffsetY = { it }),
                        content = {
                            MiniPlayer(navController)
                        }
                    )

                    Spacer(modifier = Modifier.height(4.dp))
                    val navStack by navController.currentBackStackEntryAsState()
                    val currentRoute = navStack?.destination?.route
                    // The tab the user is in, even on one of its sub-pages (album, artist…).
                    var selectedTab by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(Routes.Home.route) }
                    if (currentRoute in navItems.map { it.route }) selectedTab = currentRoute!!

                    // v1.2.2 droplet: hold the pill ~250ms and a glass lens lifts under the
                    // finger, follows the drag clamped to the pill, ticks across each tab
                    // boundary, and melts away when released. A toy only - it never opens
                    // or switches tabs; plain taps keep working exactly as before.
                    val dropletHaptic = LocalHapticFeedback.current
                    val dropletScope = rememberCoroutineScope()
                    var pillWidth by remember { mutableFloatStateOf(0f) }
                    var dropletOn by remember { mutableStateOf(false) }
                    var dropletDrag by remember { mutableStateOf(false) }
                    var dropletHover by remember { mutableStateOf(-1) }
                    val dropletX = remember { androidx.compose.animation.core.Animatable(0f) }
                    val dropletScale by androidx.compose.animation.core.animateFloatAsState(
                        targetValue = if (dropletOn) 1f else 0f,
                        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.6f, stiffness = androidx.compose.animation.core.Spring.StiffnessMedium),
                        label = "dropletScale",
                    )
                    val dropletSquash by androidx.compose.animation.core.animateFloatAsState(
                        targetValue = if (dropletDrag) 1f else 0f,
                        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow),
                        label = "dropletSquash",
                    )
                    // v1.4.0: the selection indicator glides between tabs instead of
                    // snapping - a frost capsule sliding under the selected tab's icon,
                    // same spring language as the droplet.
                    val tabGlide by androidx.compose.animation.core.animateFloatAsState(
                        targetValue = navItems.indexOfFirst { it.route == selectedTab }.coerceAtLeast(0).toFloat(),
                        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow),
                        label = "tabGlide",
                    )
                    // v1.4.1 droplet lens: at drag start we PixelCopy the pill's window
                    // rect ONCE and the droplet re-draws the strip it covers through an
                    // AGSL lens (magnify + edge distortion), so icons warp under the
                    // glass. Sampling is scoped to the pill rect, once per drag - never
                    // per frame. API 31+ with a working shader gets the lens (his A24 is
                    // API 34); anything else keeps the plain frost droplet.
                    val dropletDensity = androidx.compose.ui.platform.LocalDensity.current
                    val dropletView = androidx.compose.ui.platform.LocalView.current
                    var dropletSnap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
                    var pillWindowRect by remember { mutableStateOf<android.graphics.Rect?>(null) }
                    val lensEffect = remember {
                        if (android.os.Build.VERSION.SDK_INT >= 31) runCatching {
                            val shader = android.graphics.RuntimeShader(LENS_AGSL)
                            shader.setFloatUniform("lensRadius", 32.dp.value * dropletDensity.density)
                            android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
                        }.getOrNull() else null
                    }
                    // Liquid trail + specular tracking: recent droplet positions with their
                    // timestamps (ring buffer, no per-frame allocations beyond the drag events).
                    val trail = remember { ArrayDeque<Pair<Float, Long>>() }
                    val dragVel = remember { mutableFloatStateOf(0f) }
                    val trailTick = remember { androidx.compose.runtime.mutableLongStateOf(0L) }
                    val dropletDy = (NavBarHeight - 64.dp) / 2f - 10.dp
                    androidx.compose.runtime.LaunchedEffect(dropletOn) {
                        while (dropletOn || trail.isNotEmpty()) {
                            androidx.compose.runtime.withFrameNanos { trailTick.longValue = it }
                            val now = System.nanoTime()
                            while (trail.isNotEmpty() && now - trail.first().second > 320_000_000L) trail.removeFirst()
                        }
                    }
                    // Selection capsule geometry: per-tab width = max(label, icon) + even
                    // padding, measured once; the capsule morphs between widths mid-glide.
                    val capsuleTextMeasurer = androidx.compose.ui.text.rememberTextMeasurer()
                    val capsuleWidths = navItems.map { item ->
                        val label = if (item.labelRes != 0) stringResource(item.labelRes) else item.label
                        remember(label) {
                            val w = capsuleTextMeasurer.measure(
                                androidx.compose.ui.text.AnnotatedString(label),
                                style = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                            ).size.width.toFloat()
                            maxOf(w, 22.dp.value * dropletDensity.density) + 24.dp.value * dropletDensity.density
                        }
                    }

                    Box {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { coords ->
                                val b = coords.boundsInWindow()
                                pillWindowRect = android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
                            }
                            .onSizeChanged { pillWidth = it.width.toFloat() }
                            .then(
                                if (com.music.spotui.data.preferences.SolidNavBar.on) Modifier
                                else Modifier
                                    .padding(start = 12.dp, end = 12.dp, bottom = 4.dp)
                                    // v1.3.0: a charcoal scrim in the glass so busy artwork
                                    // scrolling under it no longer washes the icons out.
                                    .glassPanel(
                                        com.music.spotui.ui.glass.Glass.BarShape,
                                        tintColor = Color(0xFF0E0E0E).copy(alpha = 0.55f),
                                    )
                                    // v1.4.1: the selection capsule is drawn here, sized to
                                    // the selected tab's real bounds (icon + label + even
                                    // padding), centred, morphing width through the whole
                                    // glide. The old bubble Box double-counted the 12dp pad
                                    // and wrapped the icon only (his "misalignment" shots).
                                    .drawBehind {
                                        val count = navItems.size
                                        if (count > 0 && capsuleWidths.isNotEmpty()) {
                                            val tabW = size.width / count
                                            val i0 = tabGlide.toInt().coerceIn(0, count - 1)
                                            val i1 = (i0 + 1).coerceAtMost(count - 1)
                                            val frac = (tabGlide - i0).coerceIn(0f, 1f)
                                            val w0 = capsuleWidths.getOrElse(i0) { 0f }
                                            val w1 = capsuleWidths.getOrElse(i1) { 0f }
                                            val w = (w0 + (w1 - w0) * frac).coerceAtLeast(0f)
                                            val h = 44.dp.toPx()
                                            val cx = tabW * (tabGlide + 0.5f)
                                            val left = (cx - w / 2f).coerceIn(0f, (size.width - w).coerceAtLeast(0f))
                                            val top = (size.height - h) / 2f
                                            val cr = CornerRadius(h / 2f, h / 2f)
                                            drawRoundRect(
                                                color = Color.White.copy(alpha = 0.10f),
                                                topLeft = Offset(left, top),
                                                size = Size(w, h),
                                                cornerRadius = cr,
                                            )
                                            drawRoundRect(
                                                color = Color.White.copy(alpha = 0.16f),
                                                topLeft = Offset(left, top),
                                                size = Size(w, h),
                                                cornerRadius = cr,
                                                style = Stroke(width = 1.dp.toPx()),
                                            )
                                        }
                                    }
                            )
                            .pointerInput(com.music.spotui.data.preferences.SolidNavBar.on) {
                                if (com.music.spotui.data.preferences.SolidNavBar.on || navItems.isEmpty()) return@pointerInput
                                val pad = 12.dp.toPx()
                                val half = 32.dp.toPx()
                                fun clampX(x: Float) = x.coerceIn(pad + half, (pillWidth - pad - half).coerceAtLeast(pad + half))
                                fun tabAt(x: Float): Int {
                                    val inner = (pillWidth - 2 * pad).coerceAtLeast(1f)
                                    return (((x - pad) / inner) * navItems.size).toInt().coerceIn(0, navItems.size - 1)
                                }
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { offset ->
                                        dropletOn = true
                                        dropletDrag = true
                                        dropletHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        dropletHover = tabAt(offset.x)
                                        dropletScope.launch { dropletX.snapTo(clampX(offset.x)) }
                                        trail.clear()
                                        dragVel.floatValue = 0f
                                        // One snapshot per drag, taken as the lens lifts -
                                        // never re-captured per frame. Async: the droplet
                                        // shows its frost fallback for the first frames.
                                        val w = pillWindowRect
                                        val activity = dropletView.context.findActivity()
                                        if (w != null && activity != null) {
                                            val bmp = android.graphics.Bitmap.createBitmap(
                                                (w.right - w.left).coerceAtLeast(1),
                                                (w.bottom - w.top).coerceAtLeast(1),
                                                android.graphics.Bitmap.Config.ARGB_8888,
                                            )
                                            runCatching {
                                                android.view.PixelCopy.request(
                                                    activity.window, w, bmp,
                                                    { result -> if (result == android.view.PixelCopy.SUCCESS) dropletSnap = bmp.asImageBitmap() },
                                                    android.os.Handler(android.os.Looper.getMainLooper()),
                                                )
                                            }
                                        }
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        val x = clampX(change.position.x)
                                        dragVel.floatValue = dragVel.floatValue * 0.6f + dragAmount.x * 0.4f
                                        trail.addLast(x to System.nanoTime())
                                        while (trail.size > 14) trail.removeFirst()
                                        dropletScope.launch { dropletX.snapTo(x) }
                                        val t = tabAt(x)
                                        if (t != dropletHover) {
                                            dropletHover = t
                                            dropletHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    },
                                    onDragEnd = {
                                        // Melts away in place; releasing never selects a tab.
                                        dropletDrag = false
                                        dropletOn = false
                                        dropletHover = -1
                                    },
                                    onDragCancel = {
                                        dropletDrag = false
                                        dropletOn = false
                                        dropletHover = -1
                                    },
                                )
                            }
                            .height(NavBarHeight)
                            .padding(top = 6.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        navItems.forEachIndexed { tabIndex, item ->
                            val isSelected = selectedTab == item.route
                            val iconDrawable = when (item.route) {
                                Routes.Home.route -> if (isSelected) R.drawable.ic_spot_home_filled else R.drawable.ic_spot_home_outline
                                Routes.Search.route -> if (isSelected) R.drawable.ic_spot_search_filled else R.drawable.ic_spot_search_outline
                                Routes.Library.route -> if (isSelected) R.drawable.ic_spot_library_filled else R.drawable.ic_spot_library_outline
                                else -> item.icon
                            }
                            NavBarTab(
                                iconRes = iconDrawable,
                                label = if (item.labelRes != 0) stringResource(item.labelRes) else item.label,
                                selected = isSelected,
                                hovered = dropletHover == tabIndex,
                                onClick = {
                                    if (item.route == selectedTab) {
                                        if (currentRoute == item.route) {
                                            TabReselect.emit(item.route)
                                        } else if (!navController.popBackStack(item.route, inclusive = false)) {
                                            navController.navigate(item.route) { launchSingleTop = true }
                                        }
                                    } else {
                                        selectedTab = item.route
                                        navController.navigate(item.route) {
                                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = item.route != Routes.Home.route
                                        }
                                    }
                                },
                            )
                        }
                    }

                    // v1.4.1: the liquid trail - a soft glassy smear behind the drag that
                    // thins and fades over ~300ms. Drawn under the droplet, over the pill.
                    if (dropletScale > 0.01f) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .drawBehind {
                                    trailTick.longValue
                                    val now = System.nanoTime()
                                    val cy = (dropletDy + 32.dp).toPx()
                                    trail.forEach { (x, t) ->
                                        val f = (1f - (now - t) / 320_000_000f).coerceIn(0f, 1f)
                                        if (f > 0f) {
                                            val r = 30.dp.toPx() * (0.45f + 0.55f * f)
                                            drawCircle(Color.White.copy(alpha = 0.09f * f), radius = r, center = Offset(x, cy))
                                            drawCircle(
                                                Color.White.copy(alpha = 0.10f * f),
                                                radius = r,
                                                center = Offset(x, cy),
                                                style = Stroke(1.dp.toPx()),
                                            )
                                        }
                                    }
                                },
                        )
                    }

                    // The droplet lens: refracts the strip of pill it covers (snapshot from
                    // drag start) through the AGSL shader; the specular follows the touch and
                    // stretches with the drag direction. Fallback below API 31 or if the
                    // capture/shader fails: the plain frost droplet. Squash at the ends,
                    // haptics and the melt are unchanged.
                    if (dropletScale > 0.01f) {
                        Box(
                            contentAlignment = Alignment.TopStart,
                            modifier = Modifier
                                .offset {
                                    IntOffset(
                                        (dropletX.value - 32.dp.toPx()).toInt(),
                                        dropletDy.toPx().toInt(),
                                    )
                                }
                                .size(64.dp)
                                .graphicsLayer {
                                    val padPx = 12.dp.toPx() + 32.dp.toPx()
                                    val span = (pillWidth - 2 * padPx).coerceAtLeast(1f)
                                    val tPos = ((dropletX.value - padPx) / span).coerceIn(0f, 1f)
                                    val endSquash = (1f - (minOf(tPos, 1f - tPos) / 0.18f)).coerceIn(0f, 1f)
                                    val sq = maxOf(dropletSquash * 0.7f, endSquash)
                                    scaleX = dropletScale * (1f + 0.20f * sq)
                                    scaleY = dropletScale * (1f - 0.14f * sq)
                                    alpha = dropletScale
                                    shadowElevation = if (dropletScale > 0.5f) 10.dp.toPx() else 0f
                                    shape = CircleShape
                                }
                                .border(
                                    1.5.dp,
                                    Brush.verticalGradient(
                                        listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.28f)),
                                    ),
                                    CircleShape,
                                )
                        ) {
                            val snap = dropletSnap
                            if (snap != null && lensEffect != null) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .graphicsLayer { renderEffect = lensEffect }
                                        .drawBehind {
                                            val left = dropletX.value - size.width / 2f
                                            drawImage(snap, topLeft = Offset(-left, -dropletDy.toPx()))
                                        },
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.14f)),
                                )
                            }
                            // A glassy wash over the lens.
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(
                                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.03f))),
                                    ),
                            )
                            // Specular streak: follows the touch point and stretches in the
                            // drag direction instead of sitting fixed.
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .offset(y = 11.dp)
                                    .graphicsLayer {
                                        val v = dragVel.floatValue.coerceIn(-26f, 26f)
                                        translationX = -v * 0.7f
                                        scaleX = 1f + kotlin.math.abs(v) * 0.05f
                                    }
                                    .size(width = 26.dp, height = 9.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color.Transparent, Color.White.copy(alpha = 0.5f), Color.Transparent),
                                        ),
                                    ),
                            )
                        }
                    }
                    }

                }

            }
        }
    )
}

private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

// Measured from Screenshot 3: 22.dp icon, 4.dp gap, 11.sp label, #B3B3B3 idle / #FFFFFF active.
private val NavBarHeight = 56.dp
private val NavIconSize = 22.dp

/**
 * The droplet's lens: magnifies the sampled strip toward its centre and distorts near the
 * rim so icons visibly warp, plus a faint caustic edge. Uniforms are set once; nothing is
 * recompiled per frame.
 */
private const val LENS_AGSL = """
uniform shader content;
uniform float lensRadius;
half4 main(float2 frag) {
    float2 center = float2(lensRadius, lensRadius);
    float2 d = frag - center;
    float r = length(d) / lensRadius;
    if (r >= 1.0) { return content.eval(frag); }
    float mag = mix(0.80, 1.0, r * r);
    half4 c = content.eval(center + d * mag);
    float edge = smoothstep(0.70, 0.96, r) * (1.0 - smoothstep(0.96, 1.0, r));
    c.rgb = c.rgb + half3(edge * 0.14);
    return c;
}
"""

@Composable
private fun RowScope.NavBarTab(
    iconRes: Int,
    label: String,
    selected: Boolean,
    hovered: Boolean = false,
    onClick: () -> Unit,
) {
    val tint = if (selected) Color.White else Color(0xFFB3B3B3)
    // The droplet hovering a tab lifts it and lays a faint glass bubble under it.
    val hoverBubble by androidx.compose.animation.animateColorAsState(
        targetValue = if (hovered) Color.White.copy(alpha = 0.12f) else Color.Transparent,
        animationSpec = androidx.compose.animation.core.tween(150),
        label = "tabHover",
    )
    // Fluid tab feedback: the active icon grows into place on a soft spring.
    val tabScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (selected) 1f else if (hovered) 1.12f else 0.88f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.62f, stiffness = androidx.compose.animation.core.Spring.StiffnessMedium),
        label = "tabSelect",
    )
    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = label,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .background(hoverBubble, RoundedCornerShape(50))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .size(NavIconSize)
                    .graphicsLayer { scaleX = tabScale; scaleY = tabScale },
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                color = tint,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
            )
        }
    }
}
