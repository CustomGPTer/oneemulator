package uk.jj.oneemulator.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import uk.jj.oneemulator.MainActivity
import uk.jj.oneemulator.R
import uk.jj.oneemulator.core.JsonStore
import uk.jj.oneemulator.core.Lang
import uk.jj.oneemulator.core.Lock
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.emu.Saves
import uk.jj.oneemulator.library.Covers
import uk.jj.oneemulator.library.Game
import uk.jj.oneemulator.library.Library
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

/**
 * Continue playing, on the home screen: the last game's picture with a play button, and beside it (on a wide one) the two
 * before that. Resizes from two squares across to the whole row. Shows no games while the app has a lock.
 */
class ContinueWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { val p = goAsync(); JsonStore.scope.launch { try { ids.forEach { draw(c, m, it) } } finally { p.finish() } } }
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: Bundle) = onUpdate(c, m, intArrayOf(id))

    companion object {
        const val PLAY = "uk.jj.oneemulator.PLAY"; const val EXTRA = "game"
        /** What a tap opens: the game, by way of the library (and its lock). Each needs an address of its own or Android would treat them as one. */
        fun play(c: Context, g: Game): Intent = Intent(c, MainActivity::class.java).setAction(PLAY).setData(Uri.parse("oneemulator://play/${g.id}")).putExtra(EXTRA, g.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        private fun recent(n: Int): List<Game> { if (Lock.on) return emptyList(); val by = Library.data.value.games.associateBy { it.id }; return Store.player.value.recent.mapNotNull(by::get).take(n) }

        /** Redraws every widget and the shortcuts on the app's icon. From any thread. */
        fun refresh(c: Context) { val app = c.applicationContext; JsonStore.scope.launch { runCatching {
            val m = AppWidgetManager.getInstance(app); m.getAppWidgetIds(ComponentName(app, ContinueWidget::class.java)).forEach { draw(app, m, it) }; shortcuts(app)
        }.onFailure { android.util.Log.w("Widget", "refresh: ${it.message}") } } }

        private fun draw(c: Context, m: AppWidgetManager, id: Int) {
            val o = m.getAppWidgetOptions(id); val d = c.resources.displayMetrics.density
            val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250).coerceIn(110, 500); val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 120).coerceIn(80, 300)
            m.updateAppWidget(id, views(c, w, h, d))
        }

        /** The widget at a size in dp. */
        fun views(c0: Context, w: Int, h: Int, d: Float): RemoteViews {
            val c = Lang.wrap(c0)
            val games = recent(if (w >= 250) 3 else 1); val v = RemoteViews(c.packageName, R.layout.widget_continue); val k = min(d, 2.6f)
            fun open(i: Intent, n: Int) = PendingIntent.getActivity(c, n, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val each = (h - 24) * 0.74f + 10; val beside = games.drop(1).take((w * 0.5f / each).toInt())
            v.setImageViewBitmap(R.id.w_back, card(c, games.firstOrNull(), (w * k).toInt(), (h * k).toInt(), k))
            val g = games.firstOrNull()
            v.setTextViewText(R.id.w_title, g?.title ?: c.getString(R.string.app_name)); v.setTextViewText(R.id.w_sub, if (g != null) c.getString(R.string.widget_continue, g.gameSystem?.short ?: "") else c.getString(if (Lock.on) R.string.widget_locked else R.string.widget_empty))
            v.setTextViewTextSize(R.id.w_title, android.util.TypedValue.COMPLEX_UNIT_SP, if (w < 170) 14f else 17f)
            v.setContentDescription(R.id.w_back, g?.let { c.getString(R.string.widget_play, it.title) } ?: c.getString(R.string.app_name))
            v.setViewVisibility(R.id.w_play, if (g != null && w >= 150) View.VISIBLE else View.GONE)
            v.setOnClickPendingIntent(R.id.w_back, open(g?.let { play(c, it) } ?: Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), 0))
            listOf(R.id.w_two, R.id.w_three).forEachIndexed { i, x -> val b = beside.getOrNull(i)
                v.setViewVisibility(x, if (b != null) View.VISIBLE else View.GONE)
                if (b != null) { v.setImageViewBitmap(x, cover(b, ((h - 24) * 0.74f * k).toInt(), ((h - 24) * k).toInt(), 12 * k)); v.setContentDescription(x, c.getString(R.string.widget_play, b.title)); v.setOnClickPendingIntent(x, open(play(c, b), i + 1)) }
            }
            return v
        }

        private fun load(f: java.io.File, w: Int): Bitmap? = runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o); if (o.outWidth <= 0) return null
            BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = max(1, Integer.highestOneBit(max(1, o.outWidth / max(1, w)))) })
        }.getOrNull()
        private fun fill(cv: Canvas, b: Bitmap, r: RectF, corner: Float, soft: Boolean) {
            val s = max(r.width() / b.width, r.height() / b.height); val m = Matrix().apply { setScale(s, s); postTranslate(r.left + (r.width() - b.width * s) / 2, r.top + (r.height() - b.height * s) / 2) }
            cv.drawRoundRect(r, corner, corner, Paint(if (soft) Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG else Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(m) } })
        }

        /** The whole card: the game's last moment, darkened where the words go, with a light edge like the app's own. */
        private fun card(c: Context, g: Game?, w: Int, h: Int, k: Float): Bitmap {
            val b = Bitmap.createBitmap(max(1, w), max(1, h), Bitmap.Config.ARGB_8888); val cv = Canvas(b); val r = RectF(0f, 0f, w.toFloat(), h.toFloat()); val round = 24 * k; val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val shot = g?.let { Saves.resumeShot(it) ?: Covers.local(it, Covers.Kind.SNAP) ?: Covers.local(it, Covers.Kind.BOX) }?.let { load(it, w) }
            if (shot != null) fill(cv, shot, r, round, soft = shot.width > 400)
            else {
                val top = g?.gameSystem?.c1?.toArgb() ?: 0xFF6E7BFF.toInt(); val low = g?.gameSystem?.c3?.toArgb() ?: 0xFF0B0E1A.toInt()
                p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), top, low, Shader.TileMode.CLAMP); cv.drawRoundRect(r, round, round, p)
                p.shader = RadialGradient(w * 0.85f, h * 0.1f, w * 0.7f, 0x99FF4FC4.toInt(), 0x00FF4FC4, Shader.TileMode.CLAMP); cv.drawRoundRect(r, round, round, p)
            }
            p.shader = LinearGradient(0f, h * 0.25f, 0f, h.toFloat(), 0x00000000, 0xD9000000.toInt(), Shader.TileMode.CLAMP); cv.drawRoundRect(r, round, round, p)
            p.shader = LinearGradient(0f, 0f, w * 0.8f, 0f, 0x73000000, 0, Shader.TileMode.CLAMP); cv.drawRoundRect(r, round, round, p)
            p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0x59FFFFFF, 0x0FFFFFFF, Shader.TileMode.CLAMP); p.style = Paint.Style.STROKE; p.strokeWidth = k * 1.2f; val e = k * 0.6f; cv.drawRoundRect(RectF(e, e, w - e, h - e), round - e, round - e, p)
            return b
        }
        /** A cover standing at the side: the box's front, or the system's colours with the game's first letter. */
        internal fun cover(g: Game, w: Int, h: Int, round: Float): Bitmap {
            val b = Bitmap.createBitmap(max(1, w), max(1, h), Bitmap.Config.ARGB_8888); val cv = Canvas(b); val r = RectF(0f, 0f, w.toFloat(), h.toFloat()); val p = Paint(Paint.ANTI_ALIAS_FLAG); val box = Covers.local(g, Covers.Kind.BOX)?.let { load(it, w) }
            if (box != null) fill(cv, box, r, round, soft = true) else {
                p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), g.gameSystem?.c1?.toArgb() ?: 0xFF6E7BFF.toInt(), g.gameSystem?.c3?.toArgb() ?: 0xFF0B0E1A.toInt(), Shader.TileMode.CLAMP); cv.drawRoundRect(r, round, round, p)
                val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF2FFFFFF.toInt(); textSize = w * 0.56f; textAlign = Paint.Align.CENTER; typeface = android.graphics.Typeface.DEFAULT_BOLD }; cv.drawText(g.title.trim().take(1).uppercase(), w / 2f, h / 2f + w * 0.2f, t)
            }
            p.shader = null; p.color = 0x40FFFFFF; p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, w / 90f); cv.drawRoundRect(RectF(1f, 1f, w - 1f, h - 1f), round, round, p); return b
        }

        /** Holding the app's icon: the last few games, straight back in. */
        private fun shortcuts(c: Context) {
            val s = c.getSystemService(ShortcutManager::class.java) ?: return; val most = min(4, s.maxShortcutCountPerActivity)
            s.dynamicShortcuts = recent(most).mapIndexed { i, g ->
                val side = 216; val b = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888); val x = cover(g, side, side, 0f); Canvas(b).drawBitmap(x, 0f, 0f, null)
                ShortcutInfo.Builder(c, "play-${g.id}").setShortLabel(g.title.take(24).ifEmpty { "?" }).setLongLabel(g.title.take(40).ifEmpty { "?" }).setIcon(Icon.createWithAdaptiveBitmap(b)).setIntent(play(c, g)).setRank(i).build()
            }
        }
    }
}
