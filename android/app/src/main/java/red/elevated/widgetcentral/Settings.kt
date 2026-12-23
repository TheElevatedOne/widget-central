package red.elevated.widgetcentral

import android.app.WallpaperManager
import android.content.Context
import android.content.SharedPreferences
import android.text.format.DateFormat
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

/** The pages of the configuration app. */
enum class Cat(val title: String, val summary: String) {
    LOOK("Look", "Colours, borders, corners, lines, font"),
    LAYOUT("Layout", "Which panels are shown, their order and spacing"),
    CLOCK("Clock", "12 or 24 hours, seconds, size, what a tap opens"),
    STATS("Status modules", "The readouts under the clock, and how the battery is measured"),
    DATE("Date and alarm", "Date format, next alarm, what a tap opens"),
    MUSIC("Music", "Preferred player, what a tap opens, what the panel contains"),
    WEATHER("Weather", "Location, units, which values, what a tap opens"),
    BUTTONS("Buttons", "Edit, refresh and hide"),
    TAPS("Taps and vibration", "Which app a tap on each panel opens, vibration on tap"),
}

data class Choice(val value: String, val label: String)

/**
 * One editable setting, with everything the configuration app needs to show it.
 *
 * ENUM stores one of [choices]; ORDER stores the enabled [choices] in their order, comma separated;
 * ACTION stores a tap action ("default", "none", "settings" or "app:<package>"); APPS stores package
 * names, comma separated.
 *
 * A setting belongs to the page [cat] and can be shown on a second one, [also]: what a tap on a
 * panel opens is on the page of all taps and on the page of that panel.
 */
class Setting(
    val key: String,
    val type: Type,
    val default: Any,
    val cat: Cat,
    val title: String,
    val summary: String = "",
    val section: String = "",
    val min: Double = Double.NEGATIVE_INFINITY,
    val max: Double = Double.POSITIVE_INFINITY,
    val unit: String = "",
    val choices: List<Choice> = emptyList(),
    /** Only editable while the setting named first has the value second. */
    val needs: Pair<String, String>? = null,
    /** ORDER: how many entries may be enabled at once. */
    val maxItems: Int = Int.MAX_VALUE,
    val also: Cat? = null,
    /** What the row says while nothing is chosen (APPS) or the default is kept (ACTION). */
    val unset: String = "",
) {
    enum class Type { BOOL, INT, COLOR, NUMBER, TEXT, ENUM, ORDER, ACTION, APPS }
}

/** All settings. The keys of the original Kustom globals are kept so earlier installs keep their values. */
object S {
    private val all = ArrayList<Setting>()

    private fun add(s: Setting) = s.also { all += it }

    private fun bool(key: String, def: Boolean, cat: Cat, title: String, summary: String = "", section: String = "", needs: Pair<String, String>? = null) =
        add(Setting(key, Setting.Type.BOOL, def, cat, title, summary, section, needs = needs))

    private fun int(key: String, def: Int, min: Int, max: Int, cat: Cat, title: String, summary: String = "", section: String = "", unit: String = "", needs: Pair<String, String>? = null) =
        add(Setting(key, Setting.Type.INT, def, cat, title, summary, section, min.toDouble(), max.toDouble(), unit, needs = needs))

    private fun color(key: String, def: String, cat: Cat, title: String, summary: String = "", section: String = "", needs: Pair<String, String>? = null) =
        add(Setting(key, Setting.Type.COLOR, def, cat, title, summary, section, needs = needs))

    private fun pick(key: String, def: String, cat: Cat, title: String, choices: List<Choice>, summary: String = "", section: String = "", needs: Pair<String, String>? = null) =
        add(Setting(key, Setting.Type.ENUM, def, cat, title, summary, section, choices = choices, needs = needs))

    private fun order(key: String, def: String, cat: Cat, title: String, choices: List<Choice>, summary: String = "", section: String = "", maxItems: Int = Int.MAX_VALUE) =
        add(Setting(key, Setting.Type.ORDER, def, cat, title, summary, section, choices = choices, maxItems = maxItems))

    /** What a tap on a panel opens; [unset] names the default, [summary] says more about it where needed. */
    private fun action(key: String, title: String, panel: Cat, unset: String, summary: String = "") =
        add(Setting(key, Setting.Type.ACTION, "default", Cat.TAPS, title, summary, "Tap", also = panel, unset = unset))

    private fun c(vararg pairs: Pair<String, String>) = pairs.map { Choice(it.first, it.second) }

    private val ACCENT_OR_CUSTOM = c("accent" to "Shades of the accent", "custom" to "One colour of my own")

    // ---- Look ------------------------------------------------------------------------------------
    val ACCENT_FROM_WALLPAPER = bool("accent_from_wallpaper", true, Cat.LOOK, "Accent from wallpaper", "Follows the main colour of your wallpaper", "Accent")
    val ACCENT_COLOR = color("accent_color", "#FFB85744", Cat.LOOK, "Accent colour", "Used when the accent does not follow the wallpaper", "Accent", "accent_from_wallpaper" to "false")
    val ACCENT_MIN_LIGHT = int("accent_min_light", 60, 0, 100, Cat.LOOK, "Lighten a dark wallpaper colour", "A darker colour is made at least this bright, so it stays readable on a dark panel. 0 leaves it as it is", "Accent", "%", "accent_from_wallpaper" to "true")
    val BG_COLOR = color("bg_color", "#C1000000", Cat.LOOK, "Panel background", "Its alpha is the transparency of the panels", "Panels")
    val RADIUS = int("r_radius", 40, 0, 80, Cat.LOOK, "Corner radius", "0 gives square corners, also on buttons and bars", "Panels")
    val STROKE = int("r_stroke", 6, 0, 20, Cat.LOOK, "Border width", "0 removes the border", "Panels")
    val BORDER_MODE = pick("border_mode", "accent", Cat.LOOK, "Border colour", c("accent" to "Shades of the accent", "custom" to "One colour of my own"), section = "Panels")
    val BORDER_COLOR = color("border_color", "#FFB85744", Cat.LOOK, "Border colour of my own", section = "Panels", needs = "border_mode" to "custom")
    val BORDER_OPACITY = int("border_opacity", 100, 0, 100, Cat.LOOK, "Border opacity", section = "Panels", unit = "%")
    val SEP_COLOR = color("sep_bar", "#35FFFFFF", Cat.LOOK, "Lines and bars", "Separator lines, time pills and the track of the progress bar", "Lines")
    val LINE_SCALE = int("line_scale", 100, 0, 300, Cat.LOOK, "Line thickness", "Separators, the divider next to the date, the progress bar. 0 removes them", "Lines", "%")
    val PROGRESS_MODE = pick("progress_color_mode", "accent", Cat.LOOK, "Progress bar", ACCENT_OR_CUSTOM, section = "Lines")
    val PROGRESS_COLOR = color("progress_color", "#FFFFFFFF", Cat.LOOK, "Progress colour of my own", section = "Lines", needs = "progress_color_mode" to "custom")
    val TEXT_COLOR = color("text_color", "#FFFFFFFF", Cat.LOOK, "Text", section = "Text and icons")
    val TEXT_DIM_COLOR = color("text_dim_color", "#FF9E9E9E", Cat.LOOK, "Secondary text", "Feels-like temperature, wind degrees, album", "Text and icons")
    val TIME_MODE = pick("time_color_mode", "accent", Cat.LOOK, "Clock and date digits", ACCENT_OR_CUSTOM, section = "Text and icons")
    val TIME_COLOR = color("time_color", "#FFFFFFFF", Cat.LOOK, "Digit colour of my own", section = "Text and icons", needs = "time_color_mode" to "custom")
    val ICON_MODE = pick("icon_color_mode", "accent", Cat.LOOK, "Icons", ACCENT_OR_CUSTOM, section = "Text and icons")
    val ICON_COLOR = color("icon_color", "#FFB85744", Cat.LOOK, "Icon colour of my own", section = "Text and icons", needs = "icon_color_mode" to "custom")
    val FONT = pick("font", "jetbrains", Cat.LOOK, "Font", c("jetbrains" to "JetBrains Mono", "system" to "System", "system_mono" to "System monospace", "serif" to "Serif"), section = "Text and icons")
    val BUTTON_BG = color("button_bg", "#E4494949", Cat.LOOK, "Button background", "Edit, refresh and hide", "Buttons")
    val BUTTON_ICON_MODE = pick("button_icon_mode", "accent", Cat.LOOK, "Button icons", ACCENT_OR_CUSTOM, section = "Buttons")
    val BUTTON_ICON_COLOR = color("button_icon_color", "#FFFFFFFF", Cat.LOOK, "Button icon colour of my own", section = "Buttons", needs = "button_icon_mode" to "custom")
    val HIDDEN_OPACITY = int("hidden_opacity", 50, 10, 100, Cat.LOOK, "Eye button while hidden", "How visible the eye stays when the panels are hidden", "Buttons", "%")
    val CONTROLS_MODE = pick("controls_color_mode", "accent", Cat.LOOK, "Music buttons", ACCENT_OR_CUSTOM, section = "Buttons")
    val CONTROLS_COLOR = color("controls_color", "#FF4A4747", Cat.LOOK, "Music button colour of my own", section = "Buttons", needs = "controls_color_mode" to "custom")

    // ---- Layout ----------------------------------------------------------------------------------
    val PANELS = order("panels", "clock,date,music,weather", Cat.LAYOUT, "Panels and their order", c("clock" to "Clock and status", "date" to "Date and alarm", "music" to "Music", "weather" to "Weather"), "Switch panels off or drag them into another order", "Panels")
    val GAP = int("gap", 12, 0, 60, Cat.LAYOUT, "Gap between panels", section = "Panels")
    val DATE_WIDE = bool("date_wide", false, Cat.LAYOUT, "Date panel always full width", "Off: it is narrow while no alarm is set", "Panels")
    val PANELS_VISIBLE = bool("opacity", true, Cat.LAYOUT, "Show panels", "The same switch as the eye button on the widget", "Panels")
    val FIT_MARGIN = int("fit_margin", 94, 50, 100, Cat.LAYOUT, "Fit margin", "Share of the size the launcher reports that the widget is fitted into. Lower it if an edge is cut off", "Size", "%")

    // ---- Clock -----------------------------------------------------------------------------------
    val TAP_CLOCK = action("tap_clock", "Tap on the clock opens", Cat.CLOCK, "Clock app")
    val CLOCK_FORMAT = pick("clock_format", "system", Cat.CLOCK, "Hours", c("system" to "As the phone is set", "24" to "24 hours", "12" to "12 hours"), section = "Time")
    val CLOCK_SECONDS = bool("clock_seconds", true, Cat.CLOCK, "Seconds", section = "Time")
    val CLOCK_LEADING_ZERO = bool("clock_leading_zero", true, Cat.CLOCK, "Leading zero on the hour", "09:41 or 9:41", "Time")
    val CLOCK_SIZE = int("ct_size", 100, 40, 160, Cat.CLOCK, "Clock size", "Made smaller by itself when it would not fit", "Time")
    val LIVE_CLOCK = bool("live_clock", true, Cat.CLOCK, "Tick every second", "Off: the clock is redrawn once a minute, which saves battery", "Time")

    // ---- Status modules --------------------------------------------------------------------------
    val STATS = order(
        "stats", "brightness,uptime,battery_time,volume,ring,alarm_vol", Cat.STATS, "Modules and their order",
        c(
            "brightness" to "Screen brightness", "uptime" to "Time since restart", "battery_time" to "Battery: time left or time to full",
            "volume" to "Media volume", "ring" to "Ring volume and ringer mode", "alarm_vol" to "Alarm volume",
            "battery_level" to "Battery: percent", "battery_current" to "Battery: charge or discharge rate (mA)",
            "battery_power" to "Battery: power (W)", "battery_temp" to "Battery: temperature", "battery_voltage" to "Battery: voltage",
            "notif_vol" to "Notification volume", "call_vol" to "Call volume", "ram" to "Memory in use",
            "storage" to "Free storage", "network" to "Connection", "alarm_in" to "Time until the next alarm",
        ),
        "Three to a row, in this order. Up to twelve", "Modules", 12,
    )
    val STAT_SIZE = int("stat_size", 35, 20, 50, Cat.STATS, "Module text size", "Made smaller by itself when a row would not fit", "Modules")
    val BATTERY_TIME_SOURCE = pick("battery_time_source", "auto", Cat.STATS, "Charge time from", c("auto" to "Automatic", "system" to "Android's own estimate", "measured" to "Measured by the widget"), "Automatic uses Android's estimate unless it is far off what the widget measures (some fast chargers)", "Battery")
    val BATTERY_COLORS = bool("battery_colors", true, Cat.STATS, "Colour the battery time", "Red while discharging, green while fast charging", "Battery")
    val FAST_WATTS = int("fast_watts", 15, 5, 150, Cat.STATS, "Fast charging from", "Charging power from which it counts as fast", "Battery", "W")
    val CURRENT_UNIT = pick("current_unit", "auto", Cat.STATS, "The phone reports current in", c("auto" to "Find out by itself", "ua" to "Microamps", "ma" to "Milliamps"), "Change it if the mA or W module shows impossible numbers", "Battery")

    // ---- Date and alarm --------------------------------------------------------------------------
    val TAP_DATE = action("tap_date", "Tap on the date opens", Cat.DATE, "Calendar")
    val TAP_ALARM = action("tap_alarm", "Tap on the alarm opens", Cat.DATE, "Clock app")
    val DATE_FORMAT = pick(
        "date_format", "yy/MM/dd", Cat.DATE, "Date format",
        c("yy/MM/dd" to "26/12/22", "dd/MM/yy" to "22/12/26", "MM/dd/yy" to "12/22/26", "dd.MM.yy" to "22.12.26", "yyyy-MM-dd" to "2026-12-22", "EEE dd.MM." to "Tue 22.12.", "custom" to "My own pattern"),
        section = "Date",
    )
    val DATE_CUSTOM = add(Setting("date_custom", Setting.Type.TEXT, "EEE dd MMM", Cat.DATE, "My own pattern", "Letters as in Java date patterns: d day, M month, y year, E weekday", "Date", needs = "date_format" to "custom"))
    val DATE_SIZE = int("dt_size", 45, 20, 80, Cat.DATE, "Date size", section = "Date")
    val SHOW_ALARM = bool("show_alarm", true, Cat.DATE, "Next alarm", section = "Alarm")
    val ALARM_COLORS = bool("alarm_colors", true, Cat.DATE, "Warn about short sleep", "The alarm turns orange, then red, the less time is left until it rings", "Alarm")
    val ALARM_HOURS_OK = int("alarm_hours_ok", 8, 1, 16, Cat.DATE, "Enough sleep from", section = "Alarm", unit = " h", needs = "alarm_colors" to "true")
    val ALARM_HOURS_SHORT = int("alarm_hours_short", 6, 1, 16, Cat.DATE, "Red below", section = "Alarm", unit = " h", needs = "alarm_colors" to "true")

    // ---- Music -----------------------------------------------------------------------------------
    val MEDIA_APPS = add(Setting("media_apps", Setting.Type.APPS, "", Cat.MUSIC, "Preferred music player", "Only the players chosen here are shown, and the buttons only control these. Other players, videos and browsers are ignored", "Player", unset = "Any app that plays"))
    val TAP_MUSIC = action("tap_music", "Tap on the music panel opens", Cat.MUSIC, "The player", "The app that plays, else your preferred player")
    val MUSIC_ALBUM = bool("music_album", true, Cat.MUSIC, "Album", section = "Panel")
    val MUSIC_PROGRESS = bool("music_progress", true, Cat.MUSIC, "Progress bar and times", section = "Panel")
    val MUSIC_CONTROLS = bool("music_controls", true, Cat.MUSIC, "Previous, play and next", section = "Panel")

    // ---- Weather ---------------------------------------------------------------------------------
    val TAP_WEATHER = action("tap_weather", "Tap on the weather opens", Cat.WEATHER, "Weather app", "A weather app if one is installed, else the weather settings here")
    val USE_DEVICE_LOCATION = bool("use_device_location", true, Cat.WEATHER, "Use the phone's location", "Without a position the place below is used", "Place")
    val MANUAL_LAT = add(Setting("manual_lat", Setting.Type.NUMBER, "", Cat.WEATHER, "Latitude", "−90 … 90", "Place", -90.0, 90.0))
    val MANUAL_LON = add(Setting("manual_lon", Setting.Type.NUMBER, "", Cat.WEATHER, "Longitude", "−180 … 180", "Place", -180.0, 180.0))
    val MANUAL_NAME = add(Setting("manual_name", Setting.Type.TEXT, "", Cat.WEATHER, "Name of the place", "Shown for the place above", "Place"))
    val WX_INTERVAL = pick("wx_interval", "15", Cat.WEATHER, "Refresh every", c("15" to "15 minutes", "30" to "30 minutes", "60" to "Hour", "120" to "2 hours", "180" to "3 hours", "360" to "6 hours"), section = "Data")
    val WX_TEMP_UNIT = pick("wx_temp_unit", "c", Cat.WEATHER, "Temperature", c("c" to "°C", "f" to "°F"), "Also used for the battery temperature", "Units")
    val WX_WIND_UNIT = pick("wx_wind_unit", "kmh", Cat.WEATHER, "Wind", c("kmh" to "km/h", "ms" to "m/s", "mph" to "mph", "kn" to "Knots"), section = "Units")
    val WX_RAIN_UNIT = pick("wx_rain_unit", "mm", Cat.WEATHER, "Rain", c("mm" to "Millimetres", "inch" to "Inches"), section = "Units")
    val WX_FEELS = bool("wx_feels", true, Cat.WEATHER, "Feels-like temperature", section = "Panel")
    val WX_ITEMS = order(
        "wx_items", "rain,cloud,humidity,wind,gusts,direction", Cat.WEATHER, "Values and their order",
        c(
            "rain" to "Rain", "cloud" to "Cloud cover", "humidity" to "Humidity", "wind" to "Wind", "gusts" to "Gusts",
            "direction" to "Wind direction", "pressure" to "Air pressure", "uv" to "UV index", "visibility" to "Visibility", "dewpoint" to "Dew point",
        ),
        "Up to six, in two columns", "Panel", 6,
    )

    // ---- Buttons ---------------------------------------------------------------------------------
    val BUTTONS = order("btn_list", "edit,refresh,hide", Cat.BUTTONS, "Buttons and their order", c("edit" to "Open these settings", "refresh" to "Refresh the weather and the widget", "hide" to "Hide or show the panels"))
    val BUTTONS_PLACE = pick("buttons_place", "weather", Cat.BUTTONS, "Where", c("weather" to "Beside the weather", "row" to "In a row of their own, at the bottom"), "Without a weather panel they get a row of their own")

    // ---- Taps and vibration ----------------------------------------------------------------------
    // What a tap opens is defined with each panel above: TAP_CLOCK, TAP_DATE, TAP_ALARM, TAP_MUSIC, TAP_WEATHER.
    val HAPTICS = pick("haptics", "medium", Cat.TAPS, "Vibrate on tap", c("off" to "Off", "light" to "Light", "medium" to "Medium", "strong" to "Strong"), "Buttons on the widget answer with a short vibration", "Vibration")
    val HAPTICS_PANELS = bool("haptics_panels", true, Cat.TAPS, "Also when a tap opens an app", section = "Vibration")

    val ALL: List<Setting> = all

    private val byKey = ALL.associateBy { it.key }

    fun setting(key: String) = byKey[key]

    /** Changing one of these needs a new weather request. */
    val WEATHER_KEYS = setOf(USE_DEVICE_LOCATION, MANUAL_LAT, MANUAL_LON, MANUAL_NAME, WX_TEMP_UNIT, WX_WIND_UNIT, WX_RAIN_UNIT).map { it.key }.toSet()
}

/**
 * An immutable snapshot of every setting, as the renderer uses it. Two snapshots are equal when
 * nothing that affects the picture differs.
 */
class Config(private val values: Map<String, Any>) {
    fun bool(s: Setting) = values[s.key] as? Boolean ?: s.default as Boolean
    fun int(s: Setting) = values[s.key] as? Int ?: s.default as Int
    fun str(s: Setting) = values[s.key] as? String ?: s.default as String
    fun color(s: Setting): Int = KColor.parse(str(s)) ?: KColor.parse(s.default as String)!!

    /** The enabled entries of an ORDER or APPS setting. */
    fun list(s: Setting): List<String> {
        val known = s.choices.map { it.value }
        return str(s).split(',').map { it.trim() }.filter { it.isNotEmpty() && (known.isEmpty() || it in known) }.distinct()
    }

    /** The accent in use: the wallpaper's colour or the chosen one. */
    val accent: Int get() = values[ACCENT] as? Int ?: color(S.ACCENT_COLOR)

    /** Whether the clock shows 24 hours, with "as the phone is set" already resolved. */
    val is24h: Boolean get() = values[IS_24H] as? Boolean ?: (str(S.CLOCK_FORMAT) == "24")

    fun sat(v: Int) = KColor.sat(accent, v)

    fun with(vararg changes: Pair<Setting, Any>) = Config(values + changes.map { it.first.key to it.second })
    fun withAccent(color: Int) = Config(values + (ACCENT to color))
    fun with24h(on: Boolean) = Config(values + (IS_24H to on))

    override fun equals(other: Any?) = other is Config && other.values == values
    override fun hashCode() = values.hashCode()

    companion object {
        private const val ACCENT = "@accent"
        private const val IS_24H = "@24h"
        val DEFAULT = Config(emptyMap())
    }
}

/** Reads and writes the settings (shared preferences). */
class Prefs(context: Context) {
    private val app = context.applicationContext

    /** Same file the first versions used, so existing settings are kept. */
    val sp: SharedPreferences = app.getSharedPreferences(app.packageName + "_preferences", Context.MODE_PRIVATE)

    init {
        // Up to 0.0.1 the chosen players only counted while a second setting said "only the apps I
        // choose". Now the list alone decides, so a list that was switched off is emptied once.
        if (sp.contains(LEGACY_MEDIA_SOURCE)) {
            val used = runCatching { sp.getString(LEGACY_MEDIA_SOURCE, null) }.getOrNull() == "selected"
            val e = sp.edit().remove(LEGACY_MEDIA_SOURCE)
            if (!used) e.remove(S.MEDIA_APPS.key)
            e.apply()
        }
    }

    /** Current value of [s] (its default when unset or stored with another type by an older version). */
    fun value(s: Setting): Any = runCatching {
        when (s.type) {
            Setting.Type.BOOL -> sp.getBoolean(s.key, s.default as Boolean)
            Setting.Type.INT -> sp.getInt(s.key, s.default as Int).coerceIn(s.min.toInt(), s.max.toInt())
            else -> if (s === S.CLOCK_FORMAT && !sp.contains(s.key)) legacyClockFormat() else sp.getString(s.key, null) ?: s.default
        }
    }.getOrDefault(s.default)

    /** Earlier versions had a "24-hour clock" switch instead of the three-way choice. */
    private fun legacyClockFormat(): String =
        if (runCatching { sp.getBoolean("clock_24h", false) }.getOrDefault(false)) "24" else S.CLOCK_FORMAT.default as String

    /** Stores [value] for [s] if it is valid; returns false (and stores nothing) otherwise. */
    fun set(s: Setting, value: Any?): Boolean {
        val e = sp.edit()
        when (s.type) {
            Setting.Type.BOOL -> e.putBoolean(s.key, value as? Boolean ?: return false)
            Setting.Type.INT -> {
                val v = (value as? Number)?.toInt() ?: return false
                if (v < s.min || v > s.max) return false
                e.putInt(s.key, v)
            }
            Setting.Type.COLOR -> {
                val v = (value as? String)?.trim()?.uppercase()?.let { if (it.startsWith("#")) it else "#$it" } ?: return false
                if (KColor.parse(v) == null) return false
                e.putString(s.key, v)
            }
            Setting.Type.NUMBER -> {
                val v = (value as? String)?.trim() ?: return false
                val d = v.toDoubleOrNull()
                if (v.isNotEmpty() && (d == null || d < s.min || d > s.max)) return false
                e.putString(s.key, v)
            }
            Setting.Type.TEXT -> {
                val v = (value as? String)?.trim() ?: return false
                if (s === S.DATE_CUSTOM && (v.isEmpty() || runCatching { SimpleDateFormat(v, Locale.getDefault()) }.isFailure)) return false
                e.putString(s.key, v)
            }
            Setting.Type.ENUM -> {
                val v = value as? String ?: return false
                if (s.choices.none { it.value == v }) return false
                e.putString(s.key, v)
            }
            Setting.Type.ORDER -> {
                val v = (value as? String ?: return false).split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                if (v.any { id -> s.choices.none { it.value == id } } || v.size > s.maxItems) return false
                e.putString(s.key, v.joinToString(","))
            }
            Setting.Type.ACTION -> {
                val v = (value as? String)?.trim() ?: return false
                if (v !in setOf("default", "none", "settings") && !Regex("app:[A-Za-z0-9_.]+").matches(v)) return false
                e.putString(s.key, v)
            }
            Setting.Type.APPS -> {
                val v = (value as? String ?: return false).split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                if (v.any { !Regex("[A-Za-z0-9_.]+").matches(it) }) return false
                e.putString(s.key, v.joinToString(","))
            }
        }
        e.apply()
        return true
    }

    fun reset(s: Setting) = sp.edit().remove(s.key).apply()

    /** Snapshot of everything, with the wallpaper accent and the phone's 12/24 h choice resolved. */
    fun config(): Config {
        val values = HashMap<String, Any>(S.ALL.size + 2)
        for (s in S.ALL) values[s.key] = value(s)
        var cfg = Config(values)
        if (cfg.bool(S.ACCENT_FROM_WALLPAPER)) {
            val colors = runCatching { WallpaperManager.getInstance(app).getWallpaperColors(WallpaperManager.FLAG_SYSTEM) }.getOrNull()
            colors?.primaryColor?.toArgb()?.let { cfg = cfg.withAccent(KColor.atLeastLum(it, cfg.int(S.ACCENT_MIN_LIGHT))) }
        }
        val is24 = when (cfg.str(S.CLOCK_FORMAT)) {
            "24" -> true
            "12" -> false
            else -> DateFormat.is24HourFormat(app)
        }
        return cfg.with24h(is24)
    }

    /** `opacity` global: true = panels visible. Toggled by the eye button. */
    var panelsVisible
        get() = value(S.PANELS_VISIBLE) as Boolean
        set(v) = sp.edit().putBoolean(S.PANELS_VISIBLE.key, v).apply()

    val liveClock get() = value(S.LIVE_CLOCK) as Boolean
    val useDeviceLocation get() = value(S.USE_DEVICE_LOCATION) as Boolean
    val manualLat get() = (value(S.MANUAL_LAT) as String).toDoubleOrNull()
    val manualLon get() = (value(S.MANUAL_LON) as String).toDoubleOrNull()
    val manualName get() = value(S.MANUAL_NAME) as String

    /** Every setting that differs from its default, as JSON (backup, moving to another phone). */
    fun export(): String {
        val o = JSONObject()
        for (s in S.ALL) {
            val v = value(s)
            if (v != s.default) o.put(s.key, v)
        }
        return JSONObject().put("app", "widget-central").put("version", EXPORT_VERSION).put("settings", o).toString(2)
    }

    /** Applies an [export]; settings it does not name go back to their defaults. Returns how many were set, or -1 when [json] is not an export. */
    fun import(json: String): Int {
        val o = runCatching { JSONObject(json).getJSONObject("settings") }.getOrNull() ?: return -1
        // An export of 0.0.1 names the players even when they were switched off (see init).
        val old = runCatching { JSONObject(json).optInt("version", 1) }.getOrDefault(1) < 2
        if (old && o.optString(LEGACY_MEDIA_SOURCE) != "selected") o.remove(S.MEDIA_APPS.key)
        var n = 0
        for (s in S.ALL) {
            if (!o.has(s.key)) {
                reset(s)
                continue
            }
            if (set(s, o.get(s.key))) n++
        }
        return n
    }

    private companion object {
        const val LEGACY_MEDIA_SOURCE = "media_source"
        const val EXPORT_VERSION = 2
    }
}
