package ovh.elevated.central

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.provider.AlarmClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

enum class Panel { CLOCK, DATE, MUSIC, WEATHER, EXTRA }

/** Snapshot of the preset's global variables. */
data class Theme(
    val accent: Int,
    val bg: Int,
    val sep: Int,
    val radius: Int,
    val stroke: Int,
    val clockSize: Int,
    val dateSize: Int,
    val use24h: Boolean,
    val panelsVisible: Boolean,
    /** Share of the reported widget size the layout is fitted into (percent), see [Prefs.fitMargin]. */
    val fit: Int = 100,
) {
    fun sat(v: Int) = KColor.sat(accent, v)

    companion object {
        fun from(prefs: Prefs) = Theme(
            accent = prefs.accent,
            bg = prefs.bgColor,
            sep = prefs.sepColor,
            radius = prefs.radius,
            stroke = prefs.stroke,
            clockSize = prefs.clockSize,
            dateSize = prefs.dateSize,
            use24h = prefs.use24h,
            panelsVisible = prefs.panelsVisible,
            fit = prefs.fitMargin,
        )
    }
}

class RenderInput(
    val kind: WidgetKind,
    val widthPx: Float,
    val heightPx: Float,
    val theme: Theme,
    val state: DeviceState,
    val weather: WeatherNow?,
    val locationName: String,
    /** Notification access granted (needed to read media sessions). */
    val mediaAccess: Boolean = true,
    val now: Long = System.currentTimeMillis(),
)

/**
 * Builds the RemoteViews for a widget. All sizes are expressed in the preset's own units and
 * multiplied by a scale factor so the whole layout fits the widget like KWGT's scaling does.
 */
class WidgetRenderer(private val context: Context, private val input: RenderInput) {

    private val theme = input.theme
    private val state = input.state
    private val panels = input.kind.panels
    private val hasAlarm = state.nextAlarm != null
    private val hidden = input.kind == WidgetKind.CENTRAL && !theme.panelsVisible
    private val s = theme.stroke.toFloat()

    /** Pixels per preset unit. */
    val u: Float = run {
        val (w, h) = designSize()
        max(0.05f, minOf(input.widthPx / w, input.heightPx / h) * theme.fit / 100f)
    }

    private val rv = RemoteViews(context.packageName, input.kind.layout)

    // ---- sizing helpers ----------------------------------------------------------------------

    private fun outer(units: Float) = units + 1.5f * s
    private fun px(units: Number) = units.toFloat() * u
    private val px = TypedValue.COMPLEX_UNIT_PX

    private fun size(id: Int, w: Number?, h: Number?) {
        w?.let { rv.setViewLayoutWidth(id, px(it), px) }
        h?.let { rv.setViewLayoutHeight(id, px(it), px) }
    }

    private fun margin(id: Int, start: Number = 0, top: Number = 0, end: Number = 0, bottom: Number = 0) {
        rv.setViewLayoutMargin(id, RemoteViews.MARGIN_START, px(start), px)
        rv.setViewLayoutMargin(id, RemoteViews.MARGIN_TOP, px(top), px)
        rv.setViewLayoutMargin(id, RemoteViews.MARGIN_END, px(end), px)
        rv.setViewLayoutMargin(id, RemoteViews.MARGIN_BOTTOM, px(bottom), px)
    }

    /** A single line of text, drawn as a bitmap in the view's JetBrains Mono weight (see [TextBitmaps]). */
    private fun text(id: Int, size: Number, value: CharSequence, color: Int = defaultTextColor(id), maxWidth: Number? = null) =
        textBitmap(id, value, TextBitmaps.line(context, value, fontOf(id), px(size), color, maxWidth?.let { px(it) }))

    /** Wrapped text of a fixed width (`maxLines` + `ellipsize="end"`). */
    private fun textBlock(id: Int, size: Number, value: CharSequence, width: Number, maxLines: Int, color: Int = defaultTextColor(id)) =
        textBitmap(id, value, TextBitmaps.block(context, value, fontOf(id), px(size), color, px(width), maxLines))

    private fun textBitmap(id: Int, value: CharSequence, bmp: android.graphics.Bitmap) {
        rv.setImageViewBitmap(id, bmp)
        rv.setViewLayoutWidth(id, bmp.width.toFloat(), px)
        rv.setViewLayoutHeight(id, bmp.height.toFloat(), px)
        rv.setContentDescription(id, value)
    }

    private fun tint(id: Int, color: Int) =
        rv.setColorStateList(id, "setImageTintList", ColorStateList.valueOf(color))

    private fun icon(id: Int, res: Int, sizeUnits: Number, color: Int?) {
        if (res == 0) {
            rv.setViewVisibility(id, View.GONE)
            return
        }
        rv.setViewVisibility(id, View.VISIBLE)
        rv.setImageViewResource(id, res)
        size(id, sizeUnits, sizeUnits)
        color?.let { tint(id, it) }
    }

    private fun visible(id: Int, show: Boolean, gone: Boolean = true) =
        rv.setViewVisibility(id, if (show) View.VISIBLE else if (gone) View.GONE else View.INVISIBLE)

    /** JetBrains Mono advance width is 0.6 em for every glyph. */
    private fun monoWidth(chars: Int, textSize: Number) = chars * 0.6f * textSize.toFloat()

    /** The font each text layer of the preset uses. */
    private fun fontOf(id: Int): Font = when (id) {
        R.id.clock_hh, R.id.clock_c1, R.id.clock_mm, R.id.clock_c2, R.id.clock_ss,
        R.id.music_title, R.id.weather_loc, R.id.weather_temp -> Font.EXTRABOLD
        R.id.stat_bright_text, R.id.stat_uptime_text, R.id.stat_battery_text, R.id.stat_volume_text,
        R.id.stat_ring_text, R.id.stat_alarmvol_text, R.id.music_artist, R.id.wx_dir_deg -> Font.MEDIUM
        R.id.music_album -> Font.EXTRALIGHT
        else -> Font.BOLD
    }

    private fun defaultTextColor(id: Int): Int = when (id) {
        R.id.music_album -> 0xFFCBC9C9.toInt()
        R.id.weather_feels, R.id.wx_dir_deg -> 0xFF9E9E9E.toInt()
        else -> 0xFFFFFFFF.toInt()
    }

    // ---- layout ----------------------------------------------------------------------------

    private val dateInnerW get() = if (hasAlarm) 540f else 280f

    private fun innerSize(p: Panel): Pair<Float, Float> = when (p) {
        Panel.CLOCK -> 540f to 280f
        Panel.DATE -> dateInnerW to 110f
        Panel.MUSIC -> 540f to 340f
        Panel.WEATHER -> 410f to 300f
        Panel.EXTRA -> 110f to 300f
    }

    /** Vertical gap of the "Main" stack: `24 - mu(round, r_stroke * 2)`. */
    private val mainGap get() = 24f - (theme.stroke * 2f).roundToInt()
    private val bottomGap = 14f

    fun designSize(): Pair<Float, Float> {
        if (input.kind != WidgetKind.CENTRAL) {
            val (w, h) = innerSize(panels.single())
            return outer(w) to outer(h)
        }
        val bottomW = outer(410f) + bottomGap + outer(110f)
        val w = maxOf(outer(540f), outer(dateInnerW), bottomW)
        val h = outer(280f) + outer(110f) + outer(340f) + outer(300f) + 3 * mainGap
        return w to h
    }

    fun build(): RemoteViews {
        if (input.kind == WidgetKind.CENTRAL) {
            margin(R.id.date_panel, top = mainGap)
            margin(R.id.music_panel, top = mainGap)
            margin(R.id.bottom_row, top = mainGap)
            margin(R.id.extra_panel, start = bottomGap)
        }
        if (Panel.CLOCK in panels) clock()
        if (Panel.DATE in panels) date()
        if (Panel.MUSIC in panels) music()
        if (Panel.WEATHER in panels) weather()
        if (Panel.EXTRA in panels) extra()
        return rv
    }

    /**
     * Only the values that change often (stats, alarm colour, play state, progress). Sent with
     * partiallyUpdateAppWidget so the panel bitmaps are not re-sent on every battery/volume tick.
     * Callers must do a full [build] whenever [Widgets] structure key changes.
     */
    fun buildDynamic(): RemoteViews {
        if (Panel.CLOCK in panels) clockStats()
        if (Panel.DATE in panels) alarmColor()
        if (Panel.MUSIC in panels) musicDynamic()
        return rv
    }

    private fun panelBackground(
        panelId: Int, bgId: Int, p: Panel, strokeColor: Int,
        fillRadius: Float = theme.radius.toFloat(), fade: Float = 1f,
    ) {
        val (w, h) = innerSize(p)
        size(panelId, outer(w), outer(h))
        rv.setImageViewBitmap(
            bgId,
            Shapes.panel(
                px(w), px(h), px(s), px(fillRadius), px(theme.radius),
                KColor.fade(theme.bg, fade), KColor.fade(strokeColor, fade),
            ),
        )
        if (input.kind == WidgetKind.CENTRAL && p != Panel.EXTRA) {
            // `config_visible = if(gv(opacity)=1, ALWAYS, NEVER)`: hidden but keeps its space.
            visible(panelId, !hidden, gone = false)
        }
    }

    // ---- Clock --------------------------------------------------------------------------------

    private fun clock() {
        // Background radius here is `r_radius - r_stroke` (only the clock does this in the preset).
        panelBackground(
            R.id.clock_panel, R.id.clock_bg, Panel.CLOCK,
            KColor.lum(theme.sat(70), 80), fillRadius = (theme.radius - theme.stroke).toFloat(),
        )
        rv.setOnClickPendingIntent(R.id.clock_panel, activity(1, Intents.clock(context)))

        val ct = theme.clockSize
        text(R.id.clock_c1, ct, ":", theme.sat(5))
        text(R.id.clock_c2, ct, ":", theme.sat(5))
        clockTime()
        // clock_stack margin is -10
        for (id in intArrayOf(R.id.clock_c1, R.id.clock_mm, R.id.clock_c2, R.id.clock_ss)) margin(id, start = -10)

        size(R.id.clock_sep, 399, 8)
        margin(R.id.clock_sep, bottom = 13)
        tint(R.id.clock_sep, theme.sep)

        margin(R.id.stats_row2, top = 5)
        clockStats()
    }

    /** `df(hh)`, `df(mm)`, `df(ss)`: re-sent every second by [ClockTicker]. */
    private fun clockTime() {
        val ct = theme.clockSize
        text(R.id.clock_hh, ct, format(if (theme.use24h) "HH" else "hh"), theme.sat(70))
        text(R.id.clock_mm, ct, format("mm"), theme.sat(50))
        text(R.id.clock_ss, ct, format("ss"), theme.sat(30))
    }

    /** `df(yy/MM/dd)`, coloured per part. */
    private fun dateText() {
        val dt = theme.dateSize
        text(R.id.date_yy, dt, format("yy"), theme.sat(30))
        text(R.id.date_mm, dt, format("MM"), theme.sat(50))
        text(R.id.date_dd, dt, format("dd"), theme.sat(70))
    }

    private fun format(pattern: String) = SimpleDateFormat(pattern, Locale.getDefault()).format(Date(input.now))

    private fun clockStats() {
        val iconColor = theme.sat(70)
        val st = state

        stat(R.id.stat_bright_cell, R.id.stat_bright_icon, R.id.stat_bright_text, first = true,
            icon = Formulas.brightnessIcon(st.brightnessRaw, st.brightnessAuto), iconColor = iconColor,
            iconPad = 5, text = "${Formulas.brightnessPercent(st.brightnessRaw)}%")
        stat(R.id.stat_uptime_cell, R.id.stat_uptime_icon, R.id.stat_uptime_text, first = false,
            icon = R.drawable.ic_clock_uptime_1, iconColor = iconColor,
            iconPad = 5, text = Formulas.uptime(st.uptimeSeconds))
        val battColor = when (st.batteryColor) {
            Formulas.BatteryTextColor.DISCHARGING -> 0xFFFF6363.toInt()
            Formulas.BatteryTextColor.FAST -> 0xFF67FF63.toInt()
            Formulas.BatteryTextColor.NORMAL -> 0xFFFFFFFF.toInt()
        }
        stat(R.id.stat_battery_cell, R.id.stat_battery_icon, R.id.stat_battery_text, first = false,
            icon = Formulas.batteryIcon(st.batteryLevel, st.charging), iconColor = iconColor,
            iconPad = 3, text = Formulas.batteryTime(st.batterySeconds), textColor = battColor, textPadEnd = 10)

        stat(R.id.stat_volume_cell, R.id.stat_volume_icon, R.id.stat_volume_text, first = true,
            icon = Formulas.volumeIcon(st.mediaVolume), iconColor = iconColor,
            iconPad = 8, text = "${st.mediaVolume}%")
        stat(R.id.stat_ring_cell, R.id.stat_ring_icon, R.id.stat_ring_text, first = false,
            icon = Formulas.ringerIcon(st.ringer), iconColor = iconColor,
            iconPad = 8, text = "${st.ringVolume}%")
        stat(R.id.stat_alarmvol_cell, R.id.stat_alarmvol_icon, R.id.stat_alarmvol_text, first = false,
            icon = Formulas.alarmVolumeIcon(st.alarmVolume), iconColor = iconColor,
            iconPad = 8, text = "${st.alarmVolume}%")
    }

    /** One 135 x 45 overlap cell: icon (35) + text (35, font_two). Cells are 15 apart. */
    private fun stat(
        cell: Int, iconId: Int, textId: Int, first: Boolean,
        icon: Int, iconColor: Int, iconPad: Int, text: String,
        textColor: Int = 0xFFFFFFFF.toInt(), textPadEnd: Int = 0,
    ) {
        val content = 35 + iconPad + monoWidth(text.length, 35) + textPadEnd
        size(cell, max(135f, content), 45)
        margin(cell, start = if (first) 0 else 15)
        icon(iconId, icon, 35, iconColor)
        margin(iconId, end = iconPad)
        text(textId, 35, text, textColor)
        margin(textId, end = textPadEnd)
    }

    // ---- Date / Alarm ------------------------------------------------------------------------

    private fun date() {
        panelBackground(R.id.date_panel, R.id.date_bg, Panel.DATE, KColor.lum(theme.sat(70), 73))
        val dt = theme.dateSize
        text(R.id.date_s1, dt, "/", theme.sat(5))
        text(R.id.date_s2, dt, "/", theme.sat(5))
        dateText()
        rv.setViewPadding(R.id.date_group, px(if (hasAlarm) 0 else 15).roundToInt(), 0, 0, 0)
        rv.setOnClickPendingIntent(R.id.date_group, activity(2, Intents.calendar(context)))

        visible(R.id.date_divider, hasAlarm)
        visible(R.id.alarm_group, hasAlarm)
        val alarm = state.nextAlarm ?: return
        size(R.id.date_divider, 6, 60)
        margin(R.id.date_divider, start = 10, end = 10)
        tint(R.id.date_divider, theme.sep)

        icon(R.id.alarm_icon, R.drawable.ic_clock_alarm, 45, null)
        margin(R.id.alarm_time, start = 5)
        margin(R.id.alarm_ampm, start = 10)
        visible(R.id.alarm_ampm, !theme.use24h)
        rv.setOnClickPendingIntent(R.id.alarm_group, activity(3, Intents.clock(context)))
        alarmColor()
    }

    /**
     * `tf(si(alarmd), H)` changes every hour, so the colour is part of the light updates. The
     * alarm texts are bitmaps, so they are drawn again in the new colour.
     */
    private fun alarmColor() {
        val alarm = state.nextAlarm ?: return
        val color = when (Formulas.alarmUrgency(alarm - input.now)) {
            Formulas.AlarmUrgency.RESTED -> theme.sat(75)
            Formulas.AlarmUrgency.SHORT -> KColor.sat(KColor.mix(0xFFFF6000.toInt(), theme.accent, 40), 75)
            Formulas.AlarmUrgency.VERY_SHORT -> KColor.sat(KColor.mix(0xFFFF0000.toInt(), theme.accent, 40), 75)
        }
        tint(R.id.alarm_icon, color)
        val time = SimpleDateFormat(if (theme.use24h) "HH:mm" else "hh:mm", Locale.getDefault()).format(Date(alarm))
        text(R.id.alarm_time, theme.dateSize, time, color)
        if (!theme.use24h) text(R.id.alarm_ampm, theme.dateSize, SimpleDateFormat("a", Locale.US).format(Date(alarm)), color)
    }

    // ---- Music --------------------------------------------------------------------------------

    private fun music() {
        val m = state.media
        panelBackground(R.id.music_panel, R.id.music_bg, Panel.MUSIC, KColor.lum(theme.sat(70), 68))
        // Without notification access no media session is visible: point the user to Settings.
        val musicClick = if (input.mediaAccess) Intents.musicPlayer(context, m.packageName) else Intents.settings(context, "permissions")
        rv.setOnClickPendingIntent(R.id.music_panel, activity(4, musicClick))

        margin(R.id.music_content, top = 20)

        // Cover: 188 frame (accent lum 50), 180 inner (lum 30) with the note icon, cover on top.
        size(R.id.art_frame, 188, 188)
        rv.setImageViewBitmap(R.id.art_border, Shapes.roundRect(px(188), px(188), px(24), KColor.lum(theme.accent, 50)))
        size(R.id.art_inner, 180, 180)
        rv.setImageViewBitmap(R.id.art_inner, Shapes.roundRect(px(180), px(180), px(20), KColor.lum(theme.accent, 30)))
        icon(R.id.art_note, R.drawable.ic_music_note, 115, KColor.lum(theme.accent, 70))
        val art = m.art?.takeIf { !m.stopped }
        if (art != null) {
            size(R.id.art_cover, 180, 180)
            rv.setImageViewBitmap(R.id.art_cover, Shapes.roundedCover(art, px(180), px(20)))
        }
        visible(R.id.art_cover, art != null)

        margin(R.id.music_info, start = 20)
        val stoppedTitle = context.getString(if (input.mediaAccess) R.string.no_music else R.string.no_music_access)
        textBlock(R.id.music_title, 25, if (m.stopped) stoppedTitle else m.title, 305, 2)
        // Stopped: the artist line holds the two-line hint (preset version 17) and the album has text
        // size 0, i.e. it disappears. Without notification access the title already says what to do.
        val hint = if (input.mediaAccess) context.getString(R.string.no_music_hint) else ""
        val artist = if (m.stopped) hint else m.artist
        textBlock(R.id.music_artist, 20, artist, 305, 2)
        textBlock(R.id.music_album, 20, m.album, 305, 2)
        visible(R.id.music_artist, artist.isNotEmpty())
        visible(R.id.music_album, !m.stopped && m.album.isNotEmpty())

        margin(R.id.music_progress_row, top = 8)
        tint(R.id.pos_bg, theme.sep)
        tint(R.id.len_bg, theme.sep)
        rv.setColorStateList(R.id.music_progress, "setProgressTintList", ColorStateList.valueOf(theme.sat(70)))
        rv.setColorStateList(R.id.music_progress, "setProgressBackgroundTintList", ColorStateList.valueOf(theme.sep))

        margin(R.id.music_controls, top = 4)
        val small = KColor.lum(KColor.sat(theme.accent, 5), 30)
        val big = KColor.lum(KColor.sat(theme.accent, 5), 50)
        control(R.id.btn_prev, R.id.btn_prev_bg, R.id.btn_prev_icon, 55, 45, small, R.drawable.ic_media_previous, 0)
        control(R.id.btn_play, R.id.btn_play_bg, R.id.btn_play_icon, 70, 60, big, R.drawable.ic_media_play, 40)
        control(R.id.btn_next, R.id.btn_next_bg, R.id.btn_next_icon, 55, 45, small, R.drawable.ic_media_next, 40)
        rv.setOnClickPendingIntent(R.id.btn_prev, broadcast(ActionReceiver.ACTION_PREVIOUS))
        rv.setOnClickPendingIntent(R.id.btn_play, broadcast(ActionReceiver.ACTION_PLAY_PAUSE))
        rv.setOnClickPendingIntent(R.id.btn_next, broadcast(ActionReceiver.ACTION_NEXT))
        musicDynamic()
    }

    private fun musicDynamic() {
        val m = state.media
        rv.setImageViewResource(
            R.id.btn_play_icon,
            if (m.state == MediaState.State.PLAYING) R.drawable.ic_media_pause else R.drawable.ic_media_play,
        )
        progress(this, m)
    }

    private fun control(frame: Int, bg: Int, iconId: Int, d: Int, iconSize: Int, color: Int, res: Int, start: Int) {
        size(frame, d, d)
        margin(frame, start = start)
        tint(bg, color)
        icon(iconId, res, iconSize, null)
    }

    // ---- Weather ------------------------------------------------------------------------------

    private fun weather() {
        panelBackground(R.id.weather_panel, R.id.weather_bg, Panel.WEATHER, KColor.lum(theme.sat(70), 65))
        val w = input.weather
        val click = if (w == null) Intents.settings(context, "weather") else Intents.weatherApp(context) ?: Intents.settings(context, "weather")
        rv.setOnClickPendingIntent(R.id.weather_panel, activity(5, click))

        margin(R.id.weather_content, start = 25, top = 25)
        val loc = input.locationName.ifEmpty { if (w == null) context.getString(R.string.no_location) else "" }
        text(R.id.weather_loc, 25, loc, maxWidth = 360)

        margin(R.id.weather_main, top = 0)
        icon(R.id.weather_icon, w?.let { Formulas.weatherIcon(it.code, it.isDay) } ?: 0, 55, theme.sat(70))
        margin(R.id.weather_icon, end = 5 + 10) // padding_right 5 + stack margin 10
        text(R.id.weather_temp, 50, w?.tempText ?: "--°C")
        if (w != null) text(R.id.weather_feels, 40, w.apparentText, 0xFF9E9E9E.toInt())
        else text(R.id.weather_feels, 25, context.getString(R.string.no_weather), 0xFF9E9E9E.toInt())
        margin(R.id.weather_feels, start = 10, top = 1)

        size(R.id.weather_sep, 366, 5)
        margin(R.id.weather_sep, top = 10, bottom = 10)
        tint(R.id.weather_sep, theme.sep)

        margin(R.id.weather_col2, start = 20)
        val c = theme.sat(50)
        wx(R.id.wx_rain_row, R.id.wx_rain_icon, R.id.wx_rain, w?.let { "${it.precipitation} mm" }, c, true)
        wx(R.id.wx_cloud_row, R.id.wx_cloud_icon, R.id.wx_cloud, w?.let { "${it.cloudCover}%" }, c, false)
        wx(R.id.wx_hum_row, R.id.wx_hum_icon, R.id.wx_hum, w?.let { "${it.humidity}%" }, c, false)
        wx(R.id.wx_wind_row, R.id.wx_wind_icon, R.id.wx_wind, w?.let { "${it.windSpeed} km/h" }, c, true)
        wx(R.id.wx_gust_row, R.id.wx_gust_icon, R.id.wx_gust, w?.let { "${it.gusts} km/h" }, c, false)
        wx(R.id.wx_dir_row, R.id.wx_dir_icon, R.id.wx_dir, w?.let { Formulas.windDirection(it.windDirection) }, c, false)
        text(R.id.wx_dir_deg, 20, w?.let { "${it.windDirectionText}°" }.orEmpty())
        margin(R.id.wx_dir_deg, start = 10, top = 1)
    }

    private fun wx(row: Int, iconId: Int, textId: Int, value: String?, color: Int, first: Boolean) {
        margin(row, top = if (first) 0 else 15)
        size(iconId, 35, 35)
        tint(iconId, color)
        margin(iconId, end = 10)
        text(textId, 25, value ?: "--")
    }

    // ---- Extra --------------------------------------------------------------------------------

    private fun extra() {
        val fade = if (hidden) 0.5f else 1f
        val boxH = if (hidden) 110f else 300f
        size(R.id.extra_panel, outer(110f), outer(300f))
        size(R.id.extra_box, outer(110f), outer(boxH))
        rv.setImageViewBitmap(
            R.id.extra_bg,
            Shapes.panel(
                px(110), px(boxH), px(s), px(theme.radius), px(theme.radius),
                KColor.fade(theme.bg, fade), KColor.fade(KColor.lum(theme.sat(70), 65), fade),
            ),
        )
        val btnBg = KColor.fade(0xE4494949.toInt(), fade)
        val iconColor = KColor.fade(theme.sat(35), fade)
        extraButton(R.id.btn_edit, R.id.btn_edit_bg, R.id.btn_edit_icon, R.drawable.ic_extra_edit, 55, 0, btnBg, iconColor)
        extraButton(R.id.btn_refresh, R.id.btn_refresh_bg, R.id.btn_refresh_icon, R.drawable.ic_extra_refresh, 65, 5, btnBg, iconColor)
        extraButton(R.id.btn_hide, R.id.btn_hide_bg, R.id.btn_hide_icon,
            if (hidden) R.drawable.ic_extra_hide_off else R.drawable.ic_extra_hide, 55, 5, btnBg, iconColor)
        margin(R.id.btn_refresh, top = 15)
        margin(R.id.btn_hide, top = if (hidden) 0 else 15)
        visible(R.id.btn_edit, !hidden)
        visible(R.id.btn_refresh, !hidden)

        rv.setOnClickPendingIntent(R.id.btn_edit, activity(6, Intents.settings(context)))
        rv.setOnClickPendingIntent(R.id.btn_refresh, broadcast(ActionReceiver.ACTION_REFRESH))
        rv.setOnClickPendingIntent(R.id.btn_hide, broadcast(ActionReceiver.ACTION_TOGGLE_PANELS))
    }

    /**
     * The button shapes have no shape_type, i.e. Kustom's default SQUARE: shape_height (60) is
     * ignored and they are 80 x 80 (confirmed on a device screenshot).
     */
    private fun extraButton(frame: Int, bg: Int, iconId: Int, res: Int, iconSize: Int, padTop: Int, bgColor: Int, iconColor: Int) {
        size(frame, 80, 80)
        rv.setImageViewBitmap(bg, Shapes.roundRect(px(80), px(80), px(25), bgColor))
        icon(iconId, res, iconSize, iconColor)
        margin(iconId, top = padTop)
    }

    // ---- intents ------------------------------------------------------------------------------

    private fun activity(code: Int, intent: Intent?): PendingIntent? = intent?.let {
        PendingIntent.getActivity(
            context, code, it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun broadcast(action: String): PendingIntent = PendingIntent.getBroadcast(
        context, action.hashCode(),
        Intent(action).setComponent(ComponentName(context, ActionReceiver::class.java)),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        /** Position text, length text and progress; also used for the 1 s partial updates. */
        fun progress(r: WidgetRenderer, m: MediaState) = with(r) {
            val long = !m.stopped && m.lengthMs >= 3_600_000
            val pill = if (long) 110 else 80
            size(R.id.pos_pill, pill, 30)
            size(R.id.len_pill, pill, 30)
            text(R.id.music_pos, 20, Formulas.mediaTime(m.positionMs, m.lengthMs, m.stopped))
            text(R.id.music_len, 20, Formulas.mediaTime(m.lengthMs, m.lengthMs, m.stopped))
            // Measured on a device screenshot of the preset: 306 x 9.5 units for style_size 300;
            // the long-track size (245) is scaled the same way.
            val barWidth = if (long) 250 else 306
            size(R.id.music_progress, barWidth, 9.5f)
            margin(R.id.music_progress, start = 10, top = 15, end = 10, bottom = 15)
            val p = if (m.lengthMs > 0) (m.positionMs * 1000 / m.lengthMs).toInt().coerceIn(0, 1000) else 0
            // The preset's line has round caps, so at 0 it still shows a dot as wide as the bar is high.
            val dot = (9.5f / barWidth * 1000).roundToInt()
            rv.setProgressBar(R.id.music_progress, 1000, p.coerceAtLeast(dot), false)
        }

        /** A RemoteViews containing only the progress row, for partiallyUpdateAppWidget. */
        fun progressOnly(context: Context, input: RenderInput): RemoteViews {
            val r = WidgetRenderer(context, input)
            progress(r, input.state.media)
            return r.rv
        }

        /**
         * Only the clock digits (and the date when [withDate]), for the 1 s partial updates of
         * [ClockTicker]. Null when the widget has neither panel.
         */
        fun clockOnly(context: Context, input: RenderInput, withDate: Boolean): RemoteViews? {
            val r = WidgetRenderer(context, input)
            val clock = Panel.CLOCK in r.panels
            val date = withDate && Panel.DATE in r.panels
            if (!clock && !date) return null
            if (clock) r.clockTime()
            if (date) r.dateText()
            return r.rv
        }
    }
}

/** Tap targets of the preset, with generic fallbacks when the original app is missing. */
object Intents {
    private fun launcher(pkg: String, cls: String) = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(ComponentName(pkg, cls))

    private fun Context.resolves(i: Intent) = packageManager.resolveActivity(i, 0) != null

    fun clock(c: Context): Intent =
        launcher("com.android.deskclock", "com.android.deskclock.DeskClockTabActivity").takeIf { c.resolves(it) }
            ?: Intent(AlarmClock.ACTION_SHOW_ALARMS)

    fun calendar(c: Context): Intent =
        launcher("com.google.android.calendar", "com.android.calendar.AllInOneActivity").takeIf { c.resolves(it) }
            ?: Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)

    /** The active player (`MUSIC / OPEN_APP`), else Poweramp, else the default music app. */
    fun musicPlayer(c: Context, activePackage: String?): Intent =
        activePackage?.let { c.packageManager.getLaunchIntentForPackage(it) }
            ?: launcher("com.maxmpz.audioplayer", "com.maxmpz.audioplayer.standard_adaptive").takeIf { c.resolves(it) }
            ?: Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)

    fun weatherApp(c: Context): Intent? =
        launcher("com.accuweather.android", "com.accuweather.android.splashscreen.ui.SplashActivity")
            .takeIf { c.resolves(it) }

    /** The configuration app, optionally opened on one of its pages ([MainActivity.EXTRA_PAGE]). */
    fun settings(c: Context, page: String? = null): Intent =
        Intent(c, MainActivity::class.java).apply { page?.let { putExtra(MainActivity.EXTRA_PAGE, it) } }
}
