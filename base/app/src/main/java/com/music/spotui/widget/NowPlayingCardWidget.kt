package com.music.spotui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.widget.RemoteViews
import app.myspoti.engine.R
import com.music.spotui.di.SongPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Now-playing card for the home screen and the Samsung lock screen (Good Lock): the cover on a
 * frosted, darkened, blurred copy of itself, title, artist, progress, previous / play-pause / next.
 * State comes from [SongPlayer] through [show]; widgets cannot animate, so the progress bar is a
 * snapshot that is refreshed every few seconds while a track plays.
 */
class NowPlayingCardWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = render(context, manager, ids)

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_PREVIOUS -> SongPlayer.previous()
            ACTION_TOGGLE -> if (SongPlayer.isPlaying()) SongPlayer.pause() else SongPlayer.play()
            ACTION_NEXT -> SongPlayer.next()
            else -> super.onReceive(context, intent)
        }
    }

    companion object {
        private const val ACTION_PREVIOUS = "app.myspoti.cardwidget.PREVIOUS"
        private const val ACTION_TOGGLE = "app.myspoti.cardwidget.TOGGLE"
        private const val ACTION_NEXT = "app.myspoti.cardwidget.NEXT"
        private const val REFRESH_MS = 5_000L

        private data class Shown(val title: String, val artist: String, val coverUrl: String?, val playing: Boolean)

        @Volatile private var shown = Shown("", "", null, false)
        @Volatile private var art: Bitmap? = null
        @Volatile private var frost: Bitmap? = null
        @Volatile private var artUrl: String? = null
        private var ticker: Job? = null
        private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val http by lazy { OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build() }

        /** The track or play state changed: redraw the cards, if any are placed. */
        fun show(context: Context, title: String, artist: String, coverUrl: String?, playing: Boolean) {
            val next = Shown(title, artist, coverUrl, playing)
            val changed = next != shown
            shown = next
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, NowPlayingCardWidget::class.java))
            if (ids.isEmpty()) { ticker?.cancel(); ticker = null; return }
            if (changed) render(app, manager, ids)
            startTicker(app, playing)
            if (coverUrl != null && coverUrl != artUrl) io.launch {
                val src = runCatching {
                    http.newCall(Request.Builder().url(coverUrl).build()).execute().use { r ->
                        BitmapFactory.decodeStream(r.body.byteStream())
                    }
                }.getOrNull() ?: return@launch
                val density = app.resources.displayMetrics.density
                val a = roundedArt(src, 360, 16f * density)
                val f = frosted(src, 360, 420, 28f * density, density)
                if (shown.coverUrl != coverUrl) return@launch
                art = a; frost = f; artUrl = coverUrl
                render(app, manager, manager.getAppWidgetIds(ComponentName(app, NowPlayingCardWidget::class.java)))
            }
        }

        private fun startTicker(app: Context, playing: Boolean) {
            if (!playing) { ticker?.cancel(); ticker = null; return }
            if (ticker?.isActive == true) return
            ticker = io.launch {
                while (isActive) {
                    delay(REFRESH_MS)
                    val m = AppWidgetManager.getInstance(app)
                    val ids = m.getAppWidgetIds(ComponentName(app, NowPlayingCardWidget::class.java))
                    if (ids.isEmpty()) break
                    render(app, m, ids)
                }
            }
        }

        private fun fmt(ms: Long): String {
            val s = (ms / 1000).coerceAtLeast(0)
            return "%d:%02d".format(s / 60, s % 60)
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            if (ids.isEmpty()) return
            val s = shown
            val dur = runCatching { SongPlayer.getDuration() }.getOrDefault(0L)
            val pos = runCatching { SongPlayer.getCurrentPosition() }.getOrDefault(0L).coerceIn(0L, if (dur > 0) dur else Long.MAX_VALUE)
            val ready = artUrl == s.coverUrl
            val views = RemoteViews(context.packageName, R.layout.widget_now_playing_card).apply {
                setTextViewText(R.id.card_title, s.title.ifBlank { context.getString(R.string.app_name) })
                setTextViewText(R.id.card_artist, s.artist)
                val a = art.takeIf { ready }
                if (a != null) setImageViewBitmap(R.id.card_art, a) else setImageViewResource(R.id.card_art, R.mipmap.ic_launcher)
                // Opaque charcoal card unless the frosted cover is ready.
                val f = frost.takeIf { ready }
                if (f != null) setImageViewBitmap(R.id.card_frost, f) else setImageViewResource(R.id.card_frost, R.drawable.widget_card_fallback)
                setProgressBar(R.id.card_progress, 1000, if (dur > 0) (pos * 1000 / dur).toInt() else 0, false)
                setTextViewText(R.id.card_elapsed, fmt(pos))
                setTextViewText(R.id.card_remaining, if (dur > 0) "-" + fmt(dur - pos) else "")
                setImageViewResource(R.id.card_play, if (s.playing) app.myspoti.host.android.R.drawable.msp_ic_pause else app.myspoti.host.android.R.drawable.msp_ic_play)
                setOnClickPendingIntent(R.id.card_previous, action(context, ACTION_PREVIOUS, 11))
                setOnClickPendingIntent(R.id.card_play, action(context, ACTION_TOGGLE, 12))
                setOnClickPendingIntent(R.id.card_next, action(context, ACTION_NEXT, 13))
                val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
                    ?.putExtra("open_player", true)
                if (open != null) setOnClickPendingIntent(R.id.card_root,
                    PendingIntent.getActivity(context, 14, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            }
            manager.updateAppWidget(ids, views)
        }

        private fun action(context: Context, action: String, code: Int) = PendingIntent.getBroadcast(
            context, code, Intent(context, NowPlayingCardWidget::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /** Square cover with rounded corners. */
        private fun roundedArt(src: Bitmap, size: Int, radius: Float): Bitmap {
            val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            val side = minOf(src.width, src.height)
            val crop = android.graphics.Rect((src.width - side) / 2, (src.height - side) / 2, (src.width + side) / 2, (src.height + side) / 2)
            val dst = RectF(0f, 0f, size.toFloat(), size.toFloat())
            val r = radius * size / 220f
            c.clipPath(Path().apply { addRoundRect(dst, r, r, Path.Direction.CW) })
            c.drawBitmap(src, crop, dst, Paint(Paint.FILTER_BITMAP_FLAG))
            return out
        }

        /** The cover blown up, blurred (down to 12px and back up), darkened, clipped to a rounded card with a hairline edge. */
        private fun frosted(src: Bitmap, w: Int, h: Int, radius: Float, density: Float): Bitmap {
            var tiny = Bitmap.createScaledBitmap(src, 12, 12, true)
            tiny = Bitmap.createScaledBitmap(tiny, 48, 48, true)
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            val r = radius * w / 360f * 1.2f
            val rect = RectF(0f, 0f, w.toFloat(), h.toFloat())
            c.save()
            c.clipPath(Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) })
            c.drawBitmap(tiny, null, rect, Paint(Paint.FILTER_BITMAP_FLAG))
            c.drawColor(0x99101010.toInt())
            c.restore()
            val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; color = 0x2BFFFFFF }
            c.drawRoundRect(RectF(1f, 1f, w - 1f, h - 1f), r, r, stroke)
            return out
        }
    }
}
