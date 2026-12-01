package com.music.spotui.lock

import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import app.myspoti.engine.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lock screen player: while a track plays and the setting is on, the screen coming on over the
 * lock screen brings the app's own full player up (MainActivity, shown when locked); screen off,
 * unlock or the player closing puts it away. The receiver exists only while something plays:
 * [sync] registers it on play and unregisters it on pause/stop, so nothing is held or polled
 * while idle. No wake locks, no timers.
 *
 * v1.5.2: every step is recorded in [lastResult] (shown in Settings) and the launch has a
 * fallback: if the direct start is not delivered, a full-screen-intent notification is posted.
 */
object LockPlayer {
    private const val TAG = "LockPlayer"
    private const val PREFS = "myspoti_prefs"
    private const val KEY = "lock_player_on"
    private const val KEY_LAST = "lock_player_last"
    private const val CHANNEL = "lock_player"
    private const val NOTIF_ID = 7421
    private var registeredOn: Context? = null
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var attemptAt = 0L
    @Volatile private var shownAt = 0L

    /** Set by MainActivity while it is showing the player over the lock screen. */
    @Volatile var exitHook: (() -> Unit)? = null
    @Volatile var unlockHook: (() -> Unit)? = null

    fun hasPermission(ctx: Context) = Settings.canDrawOverlays(ctx)

    fun isOn(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    /** True while the screen-wake receiver is registered (only while a track plays and the setting is on). */
    fun isListening() = registeredOn != null

    fun canFullScreen(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 34) (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).canUseFullScreenIntent() else true

    fun lastResult(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LAST, null) ?: "no attempt yet"

    private fun record(ctx: Context, msg: String) {
        val line = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()) + " " + msg
        Log.d(TAG, line)
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LAST, line).apply()
        resultTick.value = resultTick.value + 1
    }

    /** Bumped whenever [lastResult] changes, so Settings recomposes. */
    val resultTick = androidx.compose.runtime.mutableStateOf(0)

    fun setOn(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
        if (!on) sync(ctx, false)
    }

    /** Called with every playback state change. */
    @Synchronized
    fun sync(ctx: Context, playing: Boolean) {
        val app = ctx.applicationContext
        val want = playing && isOn(app) && hasPermission(app)
        if (want && registeredOn == null) {
            val f = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED)
                else app.registerReceiver(receiver, f)
                registeredOn = app
            }
                .onSuccess { record(app, "listening for screen wake (music playing)") }
                .onFailure { record(app, "could not register the screen receiver: ${it.javaClass.simpleName}") }
        } else if (!want && registeredOn != null) {
            runCatching { app.unregisterReceiver(receiver) }
            registeredOn = null
            record(app, "stopped listening (music stopped or setting off)")
            exit()
        } else if (!want && playing && isOn(app) && !hasPermission(app)) {
            record(app, "not listening: Appear on top is not granted")
        }
    }

    fun exit() {
        exitHook?.invoke()
        runCatching { notificationManager()?.cancel(NOTIF_ID) }
    }

    private var appCtx: Context? = null
    private fun notificationManager() = appCtx?.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    fun markFailed(ctx: Context, msg: String) = record(ctx, msg)

    /** MainActivity confirms the player really came up over the lock screen. */
    fun markShown(ctx: Context) {
        shownAt = System.currentTimeMillis()
        record(ctx, "player shown over the lock screen")
        runCatching { notificationManager()?.cancel(NOTIF_ID) }
    }

    /** Preview button: launches exactly like a screen wake, after a short delay so the phone can be locked first. */
    fun previewIn(ctx: Context, seconds: Int) {
        val app = ctx.applicationContext
        record(app, "preview: launching in ${seconds}s, lock the phone now")
        main.postDelayed({ launch(app, "preview") }, seconds * 1000L)
    }

    private fun launchIntent(ctx: Context) = Intent(ctx, LockCardActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)

    private fun launch(ctx: Context, why: String) {
        appCtx = ctx.applicationContext
        attemptAt = System.currentTimeMillis()
        val overlay = hasPermission(ctx)
        record(ctx, "$why: launching (Appear on top ${if (overlay) "granted" else "NOT granted"})")
        runCatching { ctx.startActivity(launchIntent(ctx)) }
            .onFailure { record(ctx, "$why: startActivity threw ${it.javaClass.simpleName}") }
        // If the activity did not report in, the system blocked the background start: fall back to a full-screen notification.
        val started = attemptAt
        main.postDelayed({
            if (shownAt >= started) return@postDelayed
            postFullScreen(ctx, why, overlay)
        }, 1200)
    }

    private fun postFullScreen(ctx: Context, why: String, overlay: Boolean) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!canFullScreen(ctx)) {
            record(ctx, "$why: launch blocked (overlay ${if (overlay) "granted" else "missing"}) and full-screen notifications are not allowed for the app")
            return
        }
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Lock screen player", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null); enableVibration(false); setShowBadge(false)
            })
        }
        val pi = PendingIntent.getActivity(ctx, 21, launchIntent(ctx), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Now playing")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(false)
            .setAutoCancel(true)
            .setTimeoutAfter(15_000)
            .setContentIntent(pi)
            .setFullScreenIntent(pi, true)
            .build()
        runCatching { nm.notify(NOTIF_ID, n) }
            .onSuccess { record(ctx, "$why: direct launch blocked, posted full-screen notification as fallback") }
            .onFailure { record(ctx, "$why: direct launch blocked and notification failed: ${it.javaClass.simpleName}") }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> {
                    val km = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                    if (km.isKeyguardLocked) launch(context, "screen woke")
                    else record(context, "screen woke, keyguard not showing: nothing to do")
                }
                Intent.ACTION_SCREEN_OFF -> exit()
                Intent.ACTION_USER_PRESENT -> unlockHook?.invoke()
            }
        }
    }
}
