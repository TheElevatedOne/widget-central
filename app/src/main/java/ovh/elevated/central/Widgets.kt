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
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        Widgets.update(context, kind, intArrayOf(id))
    }

    override fun onEnabled(context: Context) {
        WeatherWorker.schedule(context)
        if (WeatherStore.json(context) == null) WeatherWorker.refreshNow(context)
    }

    override fun onDisabled(context: Context) {
        if (!Widgets.hasAny(context)) WeatherWorker.cancel(context)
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

    fun updateAll(context: Context) {
        for (kind in WidgetKind.entries) {
            val ids = ids(context, kind)
            if (ids.isNotEmpty()) update(context, kind, ids)
        }
    }

    fun update(context: Context, kind: WidgetKind, ids: IntArray) {
        if (ids.isEmpty()) return
        val manager = AppWidgetManager.getInstance(context)
        val prefs = Prefs(context)
        val theme = Theme.from(prefs)
        val state = DeviceStateReader.read(context)
        val weather = WeatherStore.current(context)
        val loc = WeatherStore.locationName(context)
        for (id in ids) {
            try {
                val (w, h) = sizePx(context, manager, id, kind)
                val input = RenderInput(kind, w, h, theme, state, weather, loc)
                manager.updateAppWidget(id, WidgetRenderer(context, input).build())
            } catch (e: Exception) {
                Log.e(TAG, "Failed to update widget $id", e)
            }
        }
    }

    /** Cheap 1 s update of the music position / progress bar only. */
    fun updateProgress(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val media = MediaReader.read(context)
        val theme = Theme.from(Prefs(context))
        for (kind in listOf(WidgetKind.CENTRAL, WidgetKind.MUSIC)) {
            for (id in ids(context, kind)) {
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
