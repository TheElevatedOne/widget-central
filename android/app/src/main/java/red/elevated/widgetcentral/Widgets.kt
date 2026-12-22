package red.elevated.widgetcentral

import android.widget.RemoteViews
import android.view.View
import android.util.TypedValue
import android.content.Intent
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.util.Log

/** The widgets of the app: the one that does everything, and each panel on its own. */
enum class WidgetKind(val panel: Panel?, val provider: Class<out AppWidgetProvider>) {
    CENTRAL(null, CentralWidget::class.java),
    CLOCK(Panel.CLOCK, ClockWidget::class.java),
    DATE(Panel.DATE, DateWidget::class.java),
    MUSIC(Panel.MUSIC, MusicWidget::class.java),
    WEATHER(Panel.WEATHER, WeatherWidget::class.java),
}

abstract class BaseWidget(private val kind: WidgetKind) : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Widgets.update(context, kind, ids)
        WeatherWorker.schedule(context)
        ClockService.ensure(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        Widgets.update(context, kind, intArrayOf(id))
    }

    override fun onEnabled(context: Context) {
        ClockService.ensure(context)
        WeatherWorker.schedule(context)
        if (WeatherStore.json(context) == null) WeatherWorker.refreshNow(context)
    }

    override fun onDeleted(context: Context, ids: IntArray) = Widgets.forget(ids)

    override fun onDisabled(context: Context) {
        if (!Widgets.hasAny(context)) WeatherWorker.cancel(context)
        ClockService.ensure(context)
    }
}

class CentralWidget : BaseWidget(WidgetKind.CENTRAL)
class ClockWidget : BaseWidget(WidgetKind.CLOCK)
class DateWidget : BaseWidget(WidgetKind.DATE)
class MusicWidget : BaseWidget(WidgetKind.MUSIC)
class WeatherWidget : BaseWidget(WidgetKind.WEATHER)

object Widgets {
    private const val TAG = "Widgets"

    private fun ids(context: Context, kind: WidgetKind): IntArray =
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, kind.provider))

    fun hasAny(context: Context) = WidgetKind.entries.any { ids(context, it).isNotEmpty() }

    fun hasMusic(context: Context) =
        ids(context, WidgetKind.CENTRAL).isNotEmpty() || ids(context, WidgetKind.MUSIC).isNotEmpty()

    private val CLOCK_KINDS = listOf(WidgetKind.CENTRAL, WidgetKind.CLOCK, WidgetKind.DATE)

    fun hasClock(context: Context) = CLOCK_KINDS.any { ids(context, it).isNotEmpty() }

    /**
     * What the last full update of a widget was drawn from. While it stays the same only the layers
     * that change often are sent again. Lost on process death, which simply means the next update
     * is a full one.
     */
    private val lastKey = HashMap<Int, List<Any?>>()

    /** Last input per widget id, reused by the ticks (size and settings). */
    private val lastInput = HashMap<Int, RenderInput>()

    /** The minute whose hour and minute digits a widget shows; they are sent again when it changes. */
    private val lastMinute = HashMap<Int, Long>()

    /** Updates every widget; full updates only where something structural changed. */
    fun updateAll(context: Context, forceFull: Boolean = false) {
        val snapshot = Snapshot.read(context)
        for (kind in WidgetKind.entries) {
            val ids = ids(context, kind)
            if (ids.isNotEmpty()) update(context, kind, ids, forceFull, snapshot)
        }
    }

    /** Called by the providers (added, resized, periodic update): always a full update. */
    fun update(context: Context, kind: WidgetKind, ids: IntArray) =
        update(context, kind, ids, forceFull = true, Snapshot.read(context))

    @Synchronized
    private fun update(context: Context, kind: WidgetKind, ids: IntArray, forceFull: Boolean, snap: Snapshot) {
        val manager = AppWidgetManager.getInstance(context)
        for (id in ids) {
            try {
                val (w, h) = sizePx(context, manager, id)
                val input = RenderInput(kind, w, h, snap.cfg, snap.state, snap.weather, snap.loc, snap.mediaAccess)
                val renderer = WidgetRenderer(context, input)
                val key = renderer.structureKey(snap.weatherJson)
                if (forceFull || lastKey[id] != key) {
                    manager.updateAppWidget(id, full(context, renderer.scene(), snap.cfg))
                    lastKey[id] = key
                } else {
                    val layers = renderer.layers(Slot.CLOCK_HM, Slot.CLOCK_SS, Slot.STATS, Slot.PROGRESS)
                    if (layers.isNotEmpty()) manager.partiallyUpdateAppWidget(id, partial(context, layers))
                }
                lastMinute[id] = input.now / 60_000
                lastInput[id] = input
            } catch (e: Exception) {
                lastKey.remove(id)
                lastInput.remove(id)
                Log.e(TAG, "Failed to update widget $id", e)
            }
        }
    }

    private val HOT = intArrayOf(
        R.id.hot_0, R.id.hot_1, R.id.hot_2, R.id.hot_3, R.id.hot_4, R.id.hot_5, R.id.hot_6, R.id.hot_7,
        R.id.hot_8, R.id.hot_9, R.id.hot_10, R.id.hot_11, R.id.hot_12, R.id.hot_13, R.id.hot_14, R.id.hot_15,
    )

    private const val PX = TypedValue.COMPLEX_UNIT_PX

    private fun place(rv: RemoteViews, id: Int, x: Int, y: Int, w: Int, h: Int) {
        rv.setViewVisibility(id, View.VISIBLE)
        rv.setViewLayoutWidth(id, w.toFloat(), PX)
        rv.setViewLayoutHeight(id, h.toFloat(), PX)
        rv.setViewLayoutMargin(id, RemoteViews.MARGIN_LEFT, x.toFloat(), PX)
        rv.setViewLayoutMargin(id, RemoteViews.MARGIN_TOP, y.toFloat(), PX)
    }

    /** Everything: where each picture and each tap area is, and the pictures. */
    fun full(context: Context, scene: Scene, cfg: Config): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_canvas)
        rv.setViewLayoutWidth(R.id.stage, scene.width.toFloat(), PX)
        rv.setViewLayoutHeight(R.id.stage, scene.height.toFloat(), PX)
        for (slot in Slot.entries) {
            val l = scene.layers.firstOrNull { it.slot == slot }
            if (l == null) {
                rv.setViewVisibility(slot.id, View.GONE)
                continue
            }
            place(rv, slot.id, l.x, l.y, l.bitmap.width, l.bitmap.height)
            rv.setImageViewBitmap(slot.id, l.bitmap)
        }
        HOT.forEachIndexed { i, id ->
            val h = scene.hotspots.getOrNull(i)
            if (h == null) {
                rv.setViewVisibility(id, View.GONE)
                return@forEachIndexed
            }
            place(rv, id, h.x, h.y, h.width, h.height)
            rv.setContentDescription(id, h.label)
            rv.setOnClickPendingIntent(id, pending(context, h.tap, cfg))
        }
        return rv
    }

    /** Only new pictures for layers that keep their place. */
    private fun partial(context: Context, layers: List<Layer>): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_canvas)
        for (l in layers) rv.setImageViewBitmap(l.slot.id, l.bitmap)
        return rv
    }

    private const val PI_FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    private fun pending(context: Context, tap: Tap, cfg: Config): PendingIntent = when (tap) {
        is Tap.Send -> PendingIntent.getBroadcast(
            context, tap.action.hashCode(),
            Intent(tap.action).setComponent(ComponentName(context, ActionReceiver::class.java)), PI_FLAGS,
        )
        is Tap.Open -> {
            val target = tap.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            // A tap that opens an app is handled by Android itself, so nothing of ours runs and
            // nothing could vibrate. With vibration on, the tap goes through an invisible activity.
            val viaTap = cfg.str(S.HAPTICS) != "off" && cfg.bool(S.HAPTICS_PANELS)
            val intent = if (!viaTap) target else Intent(context, TapActivity::class.java)
                .putExtra(TapActivity.EXTRA_TARGET, target)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            PendingIntent.getActivity(context, tap.code + if (viaTap) 100 else 0, intent, PI_FLAGS)
        }
    }

    private class Snapshot(
        val cfg: Config,
        val state: DeviceState,
        val weatherJson: String?,
        val weather: WeatherNow?,
        val loc: String,
        val mediaAccess: Boolean,
    ) {
        companion object {
            fun read(context: Context): Snapshot {
                val json = WeatherStore.json(context)
                val cfg = Prefs(context).config()
                return Snapshot(
                    cfg = cfg,
                    state = DeviceStateReader.read(context, cfg),
                    weatherJson = json,
                    weather = json?.let(WeatherNow::parse),
                    loc = WeatherStore.locationName(context),
                    mediaAccess = LiveUpdateService.isEnabled(context),
                )
            }
        }
    }

    /** Draws [kind] into [w] x [h] px with the current settings and device state (configuration app preview). */
    fun preview(context: Context, kind: WidgetKind, w: Int, h: Int): android.graphics.Bitmap {
        val snap = Snapshot.read(context)
        val input = RenderInput(kind, w.toFloat(), h.toFloat(), snap.cfg.with(S.FIT_MARGIN to 100), snap.state, snap.weather, snap.loc, snap.mediaAccess)
        return WidgetRenderer(context, input).scene().toBitmap(w, h)
    }

    @Synchronized
    fun forget(ids: IntArray) = ids.forEach {
        lastKey.remove(it)
        lastInput.remove(it)
        lastMinute.remove(it)
    }

    /**
     * Redraws the clock digits of every widget showing them: the seconds every time, the hours and
     * minutes when the minute changed. A new day or an hour with another number of digits changes
     * the layout, and widgets without a full layout from this process have nothing to draw on:
     * those get a full update.
     */
    @Synchronized
    fun tickClock(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val now = System.currentTimeMillis()
        val minute = now / 60_000
        var needFull = false
        for (kind in CLOCK_KINDS) {
            for (id in ids(context, kind)) {
                val last = lastInput[id]
                val key = lastKey[id]
                if (last == null || key == null) {
                    needFull = true
                    continue
                }
                val input = RenderInput(last.kind, last.widthPx, last.heightPx, last.cfg, last.state, last.weather, last.locationName, last.mediaAccess, now)
                val renderer = WidgetRenderer(context, input)
                if (renderer.timeKey() !in key) {
                    needFull = true
                    continue
                }
                val layers = if (lastMinute[id] != minute) renderer.layers(Slot.CLOCK_HM, Slot.CLOCK_SS) else renderer.layers(Slot.CLOCK_SS)
                if (layers.isEmpty()) continue
                try {
                    manager.partiallyUpdateAppWidget(id, partial(context, layers))
                    lastMinute[id] = minute
                } catch (e: Exception) {
                    Log.e(TAG, "Clock tick failed for widget $id", e)
                }
            }
        }
        if (needFull) updateAll(context, forceFull = true)
    }

    /** Cheap 1 s update of the music position and progress bar only. */
    @Synchronized
    fun updateProgress(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        var media: MediaState? = null
        for (kind in listOf(WidgetKind.CENTRAL, WidgetKind.MUSIC)) {
            for (id in ids(context, kind)) {
                val last = lastInput[id] ?: continue // no full layout sent by this process yet
                if (id !in lastKey) continue
                val m = media ?: MediaReader.read(context, last.cfg).also { media = it }
                val input = RenderInput(last.kind, last.widthPx, last.heightPx, last.cfg, last.state.copy(media = m), last.weather, last.locationName, last.mediaAccess)
                val layers = WidgetRenderer(context, input).layers(Slot.PROGRESS)
                if (layers.isNotEmpty()) manager.partiallyUpdateAppWidget(id, partial(context, layers))
            }
        }
    }

    /** Widget size in px for the current orientation (portrait: min width x max height). */
    private fun sizePx(context: Context, manager: AppWidgetManager, id: Int): Pair<Float, Float> {
        val o = manager.getAppWidgetOptions(id)
        val portrait = context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        var wDp = o.getInt(if (portrait) AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
        var hDp = o.getInt(if (portrait) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        if (wDp <= 0 || hDp <= 0) {
            val info = manager.getAppWidgetInfo(id)
            val d = context.resources.displayMetrics.density
            wDp = ((info?.minWidth ?: 300) / d).toInt()
            hDp = ((info?.minHeight ?: 300) / d).toInt()
        }
        val density = context.resources.displayMetrics.density
        return wDp * density to hDp * density
    }
}
