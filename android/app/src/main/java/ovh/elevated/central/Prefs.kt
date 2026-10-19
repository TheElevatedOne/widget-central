package ovh.elevated.central

import android.app.WallpaperManager
import android.content.Context
import android.content.SharedPreferences

/** Settings, mirroring the globals of the original Kustom preset. */
class Prefs(context: Context) {
    private val app = context.applicationContext

    /** Same file the former androidx.preference screen used, so existing settings are kept. */
    val sp: SharedPreferences = app.getSharedPreferences(app.packageName + "_preferences", Context.MODE_PRIVATE)

    private fun color(key: String, def: Int) = KColor.parse(sp.getString(key, null)) ?: def
    private fun int(s: Setting) = sp.getInt(s.key, s.default as Int)
    private fun bool(s: Setting) = sp.getBoolean(s.key, s.default as Boolean)

    /** `bg_color` global. */
    val bgColor get() = color(KEY_BG_COLOR, DEFAULT_BG)

    /** `sep_bar` global. */
    val sepColor get() = color(KEY_SEP_COLOR, DEFAULT_SEP)

    /** `accent` global: `$si(wpcolor1)$` unless the user picked a custom colour. */
    val accent: Int
        get() {
            if (bool(ACCENT_FROM_WALLPAPER)) {
                val colors = runCatching {
                    WallpaperManager.getInstance(app).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                }.getOrNull()
                colors?.primaryColor?.toArgb()?.let { return it }
            }
            return color(KEY_ACCENT_COLOR, DEFAULT_ACCENT)
        }

    /** `r_radius` global (0..50). */
    val radius get() = int(RADIUS)

    /** `r_stroke` global (0..10). */
    val stroke get() = int(STROKE)

    /** `ct_size` global. */
    val clockSize get() = int(CLOCK_SIZE)

    /** `dt_size` global. */
    val dateSize get() = int(DATE_SIZE)

    /** The preset uses `df(hh)` (12 h); this switch allows 24 h instead. */
    val use24h get() = bool(CLOCK_24H)

    /** `opacity` global: true = panels visible. Toggled by the eye button. */
    var panelsVisible
        get() = bool(PANELS_VISIBLE)
        set(v) = sp.edit().putBoolean(KEY_PANELS_VISIBLE, v).apply()

    /**
     * Percent of the size reported by the launcher that the layout is fitted into. Launchers
     * (Pixel Launcher measured: 342 dp of 358 dp reported) can give the widget less height than
     * they report, which would clip the bottom row at 100 %.
     */
    val fitMargin get() = int(FIT_MARGIN).coerceIn(50, 100)

    /** Redraw the clock every second (JetBrains Mono bitmaps); see [ClockTicker]. */
    val liveClock get() = bool(LIVE_CLOCK)

    val useDeviceLocation get() = bool(USE_DEVICE_LOCATION)
    val manualLat get() = sp.getString(KEY_MANUAL_LAT, "")?.trim()?.toDoubleOrNull()
    val manualLon get() = sp.getString(KEY_MANUAL_LON, "")?.trim()?.toDoubleOrNull()
    val manualName get() = sp.getString(KEY_MANUAL_NAME, "")?.trim().orEmpty()

    /** Current value of a [Setting], or its default. */
    fun value(s: Setting): Any = when (s.type) {
        Setting.Type.BOOL -> bool(s)
        Setting.Type.INT -> int(s)
        Setting.Type.COLOR, Setting.Type.TEXT, Setting.Type.NUMBER -> sp.getString(s.key, null) ?: s.default
    }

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
            Setting.Type.TEXT -> e.putString(s.key, (value as? String)?.trim() ?: return false)
        }
        e.apply()
        return true
    }

    fun reset(s: Setting) = sp.edit().remove(s.key).apply()

    companion object {
        const val KEY_BG_COLOR = "bg_color"
        const val KEY_SEP_COLOR = "sep_bar"
        const val KEY_ACCENT_FROM_WALLPAPER = "accent_from_wallpaper"
        const val KEY_ACCENT_COLOR = "accent_color"
        const val KEY_RADIUS = "r_radius"
        const val KEY_STROKE = "r_stroke"
        const val KEY_CLOCK_SIZE = "ct_size"
        const val KEY_DATE_SIZE = "dt_size"
        const val KEY_24H = "clock_24h"
        const val KEY_PANELS_VISIBLE = "opacity"
        const val KEY_FIT_MARGIN = "fit_margin"
        const val KEY_LIVE_CLOCK = "live_clock"
        const val KEY_USE_DEVICE_LOCATION = "use_device_location"
        const val KEY_MANUAL_LAT = "manual_lat"
        const val KEY_MANUAL_LON = "manual_lon"
        const val KEY_MANUAL_NAME = "manual_name"

        const val DEFAULT_BG = 0xC1000000.toInt()
        const val DEFAULT_SEP = 0x35FFFFFF
        const val DEFAULT_ACCENT = 0xFFB85744.toInt()

        val ACCENT_FROM_WALLPAPER = Setting(KEY_ACCENT_FROM_WALLPAPER, Setting.Type.BOOL, true)
        val ACCENT_COLOR = Setting(KEY_ACCENT_COLOR, Setting.Type.COLOR, "#FFB85744")
        val BG_COLOR = Setting(KEY_BG_COLOR, Setting.Type.COLOR, "#C1000000")
        val SEP_COLOR = Setting(KEY_SEP_COLOR, Setting.Type.COLOR, "#35FFFFFF")
        val RADIUS = Setting(KEY_RADIUS, Setting.Type.INT, 40, 0.0, 50.0)
        val STROKE = Setting(KEY_STROKE, Setting.Type.INT, 6, 0.0, 10.0)
        val CLOCK_SIZE = Setting(KEY_CLOCK_SIZE, Setting.Type.INT, 100, 40.0, 140.0)
        val DATE_SIZE = Setting(KEY_DATE_SIZE, Setting.Type.INT, 45, 20.0, 70.0)
        val CLOCK_24H = Setting(KEY_24H, Setting.Type.BOOL, false)
        val PANELS_VISIBLE = Setting(KEY_PANELS_VISIBLE, Setting.Type.BOOL, true)
        val FIT_MARGIN = Setting(KEY_FIT_MARGIN, Setting.Type.INT, 94, 50.0, 100.0)
        val LIVE_CLOCK = Setting(KEY_LIVE_CLOCK, Setting.Type.BOOL, true)
        val USE_DEVICE_LOCATION = Setting(KEY_USE_DEVICE_LOCATION, Setting.Type.BOOL, true)
        val MANUAL_LAT = Setting(KEY_MANUAL_LAT, Setting.Type.NUMBER, "", -90.0, 90.0)
        val MANUAL_LON = Setting(KEY_MANUAL_LON, Setting.Type.NUMBER, "", -180.0, 180.0)
        val MANUAL_NAME = Setting(KEY_MANUAL_NAME, Setting.Type.TEXT, "")

        /** Everything the configuration app can edit, with the preset's defaults. */
        val ALL = listOf(
            ACCENT_FROM_WALLPAPER, ACCENT_COLOR, BG_COLOR, SEP_COLOR, RADIUS, STROKE, CLOCK_SIZE, DATE_SIZE,
            CLOCK_24H, PANELS_VISIBLE, FIT_MARGIN, LIVE_CLOCK,
            USE_DEVICE_LOCATION, MANUAL_LAT, MANUAL_LON, MANUAL_NAME,
        )

        fun setting(key: String) = ALL.firstOrNull { it.key == key }

        /** Keys whose change needs a new weather fetch. */
        val WEATHER_KEYS = setOf(KEY_USE_DEVICE_LOCATION, KEY_MANUAL_LAT, KEY_MANUAL_LON, KEY_MANUAL_NAME)
    }
}

/** One editable setting. [min]/[max] apply to INT and NUMBER. */
data class Setting(
    val key: String,
    val type: Type,
    val default: Any,
    val min: Double = Double.NEGATIVE_INFINITY,
    val max: Double = Double.POSITIVE_INFINITY,
) {
    enum class Type { BOOL, INT, COLOR, NUMBER, TEXT }
}
