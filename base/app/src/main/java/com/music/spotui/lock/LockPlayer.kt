package com.music.spotui.lock

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings

/**
 * Lock screen player: while a track plays and the setting is on, the screen coming on over the
 * lock screen brings the app's own full player up (MainActivity, shown when locked); screen off,
 * unlock or the player closing puts it away. The receiver exists only while something plays:
 * [sync] registers it on play and unregisters it on pause/stop, so nothing is held or polled
 * while idle. No wake locks, no timers.
 */
object LockPlayer {
    private const val PREFS = "myspoti_prefs"
    private const val KEY = "lock_player_on"
    private var registeredOn: Context? = null

    /** Set by MainActivity while it is showing the player over the lock screen. */
    @Volatile var exitHook: (() -> Unit)? = null
    @Volatile var unlockHook: (() -> Unit)? = null

    fun hasPermission(ctx: Context) = Settings.canDrawOverlays(ctx)

    fun isOn(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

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
            runCatching { app.registerReceiver(receiver, f); registeredOn = app }
        } else if (!want && registeredOn != null) {
            runCatching { app.unregisterReceiver(receiver) }
            registeredOn = null
            exit()
        }
    }

    fun exit() { exitHook?.invoke() }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> {
                    val km = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                    if (km.isKeyguardLocked) runCatching {
                        context.startActivity(Intent(context, app.myspoti.MainActivity::class.java)
                            .putExtra("lock_player", true)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                    }
                }
                Intent.ACTION_SCREEN_OFF -> exit()
                Intent.ACTION_USER_PRESENT -> unlockHook?.invoke()
            }
        }
    }
}
