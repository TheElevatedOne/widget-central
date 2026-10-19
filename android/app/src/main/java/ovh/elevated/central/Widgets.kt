package ovh.elevated.central

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.util.Log

enum class WidgetKind(val layout: Int, val panels: Set<Panel>, val provider: Class<out AppWidgetProvider>) {
    CENTRAL(R.layout.widget_central, Panel.entries.toSet(), CentralWidget::class.java),
    CLOCK(R.layout.widget_clock, setOf(Panel.CLOCK), ClockWidget::class.java),
    DATE(R.layout.widget_date, setOf(Panel.DATE), DateWidget::class.java),
    MUSIC(R.layout.widget_music, setOf(Panel.MUSIC), MusicWidget::class.java),
    WEATHER(R.layout.widget_weather, setOf(Panel.WEATHER), WeatherWidget::class.java),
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
     * Last structure key sent with a full update, per widget id. While the key stays the same
     * only a light partial update is sent (no bitmaps). Lost on process death, which simply
     * means the next update is a full one.
     */
    private val lastKey = HashMap<Int, List<Any?>>()

    /** Last input per widget id, reused by the clock ticks (size, scale and theme). */
    private val lastInput = HashMap<Int, RenderInput>()

    /** Date text last sent per widget id; the date part is only re-sent when it changes. */
    private val lastDate = HashMap<Int, String>()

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
                val (w, h) = sizePx(context, manager, id, kind)
                val input = RenderInput(kind, w, h, snap.theme, snap.state, snap.weather, snap.loc, snap.mediaAccess)
                val key = structureKey(input, snap.weatherJson)
                val renderer = WidgetRenderer(context, input)
                if (forceFull || lastKey[id] != key) {
                    manager.updateAppWidget(id, renderer.build())
                    lastKey[id] = key
                    lastDate[id] = dateKey(input.now)
                } else {
                    manager.partiallyUpdateAppWidget(id, renderer.buildDynamic())
                }
                lastInput[id] = input
            } catch (e: Exception) {
                lastKey.remove(id)
                lastInput.remove(id)
                Log.e(TAG, "Failed to update widget $id", e)
            }
        }
    }

    /** Everything a full update depends on that [WidgetRenderer.buildDynamic] does not set. */
    private fun structureKey(input: RenderInput, weatherJson: String?): List<Any?> {
        val m = input.state.media
        return listOf(
            input.kind, input.widthPx, input.heightPx, input.theme, input.mediaAccess,
            input.state.nextAlarm, weatherJson, input.locationName,
            m.stopped, m.title, m.artist, m.album, m.packageName, m.art?.width, m.art?.height,
        )
    }

    private class Snapshot(
        val theme: Theme,
        val state: DeviceState,
        val weatherJson: String?,
        val weather: WeatherNow?,
        val loc: String,
        val mediaAccess: Boolean,
    ) {
        companion object {
            fun read(context: Context): Snapshot {
                val json = WeatherStore.json(context)
                return Snapshot(
                    theme = Theme.from(Prefs(context)),
                    state = DeviceStateReader.read(context),
                    weatherJson = json,
                    weather = json?.let(WeatherNow::parse),
                    loc = WeatherStore.locationName(context),
                    mediaAccess = LiveUpdateService.isEnabled(context),
                )
            }
        }
    }

    /** Renders [kind] at [w] x [h] px with the current settings and device state (configuration app preview). */
    fun preview(context: Context, kind: WidgetKind, w: Int, h: Int): android.graphics.Bitmap {
        val snap = Snapshot.read(context)
        val input = RenderInput(kind, w.toFloat(), h.toFloat(), snap.theme, snap.state, snap.weather, snap.loc, snap.mediaAccess)
        val view = WidgetRenderer(context, input).build().apply(context, android.widget.FrameLayout(context))
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, w, h)
        val bmp = android.graphics.Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        return bmp
    }

    @Synchronized
    fun forget(ids: IntArray) = ids.forEach {
        lastKey.remove(it)
        lastInput.remove(it)
        lastDate.remove(it)
    }

    private fun dateKey(now: Long) = java.text.SimpleDateFormat("yyMMdd", java.util.Locale.US).format(java.util.Date(now))

    /**
     * Redraws the clock digits of every widget showing them (light partial update with three small
     * bitmaps; the date only when it changed). Widgets without a full layout from this process get
     * a full update first.
     */
    @Synchronized
    fun tickClock(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val now = System.currentTimeMillis()
        val date = dateKey(now)
        var needFull = false
        for (kind in CLOCK_KINDS) {
            for (id in ids(context, kind)) {
                val last = lastInput[id]
                if (last == null || id !in lastKey) {
                    needFull = true
                    continue
                }
                val withDate = lastDate[id] != date
                val input = RenderInput(
                    last.kind, last.widthPx, last.heightPx, last.theme, last.state, last.weather,
                    last.locationName, last.mediaAccess, now,
                )
                val views = WidgetRenderer.clockOnly(context, input, withDate) ?: continue
                try {
                    manager.partiallyUpdateAppWidget(id, views)
                    if (withDate) lastDate[id] = date
                } catch (e: Exception) {
                    Log.e(TAG, "Clock tick failed for widget $id", e)
                }
            }
        }
        if (needFull) updateAll(context, forceFull = true)
    }

    /** Cheap 1 s update of the music position / progress bar only. */
    @Synchronized
    fun updateProgress(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val media = MediaReader.read(context)
        val theme = Theme.from(Prefs(context))
        for (kind in listOf(WidgetKind.CENTRAL, WidgetKind.MUSIC)) {
            for (id in ids(context, kind)) {
                if (id !in lastKey) continue // no full layout sent by this process yet
                val (w, h) = sizePx(context, manager, id, kind)
                val state = PROGRESS_STATE.copy(media = media, nextAlarm = alarmHint(context))
                val input = RenderInput(kind, w, h, theme, state, null, "")
                manager.partiallyUpdateAppWidget(id, WidgetRenderer.progressOnly(context, input))
            }
        }
    }

    /** Only [DeviceState.nextAlarm] affects the scale (date panel width); the rest is unused here. */
    private fun alarmHint(context: Context) =
        context.getSystemService(android.app.AlarmManager::class.java).nextAlarmClock?.triggerTime

    private val PROGRESS_STATE = DeviceState(
        0, false, 0, 0, false, null, Formulas.BatteryTextColor.NORMAL,
        0, 0, 0, Formulas.Ringer.NORMAL, null, MediaState.NONE,
    )

    /** Widget size in px for the current orientation (portrait: min width x max height). */
    private fun sizePx(context: Context, manager: AppWidgetManager, id: Int, kind: WidgetKind): Pair<Float, Float> {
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
