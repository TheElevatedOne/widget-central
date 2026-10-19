package ovh.elevated.central

import android.app.WallpaperManager
import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager

/** Settings, mirroring the globals of the original Kustom preset. */
class Prefs(context: Context) {
    private val app = context.applicationContext
    val sp: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(app)

    private fun color(key: String, def: Int) = KColor.parse(sp.getString(key, null)) ?: def

    /** `bg_color` global. */
    val bgColor get() = color(KEY_BG_COLOR, DEFAULT_BG)

    /** `sep_bar` global. */
    val sepColor get() = color(KEY_SEP_COLOR, DEFAULT_SEP)

    /** `accent` global: `$si(wpcolor1)$` unless the user picked a custom colour. */
    val accent: Int
        get() {
            if (sp.getBoolean(KEY_ACCENT_FROM_WALLPAPER, true)) {
                val colors = runCatching {
                    WallpaperManager.getInstance(app).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                }.getOrNull()
                colors?.primaryColor?.toArgb()?.let { return it }
            }
            return color(KEY_ACCENT_COLOR, DEFAULT_ACCENT)
        }

    /** `r_radius` global (0..50). */
    val radius get() = sp.getInt(KEY_RADIUS, 40)

    /** `r_stroke` global (0..10). */
    val stroke get() = sp.getInt(KEY_STROKE, 6)

    /** `ct_size` global. */
    val clockSize get() = sp.getInt(KEY_CLOCK_SIZE, 100)

    /** `dt_size` global. */
    val dateSize get() = sp.getInt(KEY_DATE_SIZE, 45)

    /** The preset uses `df(hh)` (12 h); this switch allows 24 h instead. */
    val use24h get() = sp.getBoolean(KEY_24H, false)

    /** `opacity` global: true = panels visible. Toggled by the eye button. */
    var panelsVisible
        get() = sp.getBoolean(KEY_PANELS_VISIBLE, true)
        set(v) = sp.edit().putBoolean(KEY_PANELS_VISIBLE, v).apply()

    val useDeviceLocation get() = sp.getBoolean(KEY_USE_DEVICE_LOCATION, true)
    val manualLat get() = sp.getString(KEY_MANUAL_LAT, "")?.trim()?.toDoubleOrNull()
    val manualLon get() = sp.getString(KEY_MANUAL_LON, "")?.trim()?.toDoubleOrNull()
    val manualName get() = sp.getString(KEY_MANUAL_NAME, "")?.trim().orEmpty()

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
        const val KEY_USE_DEVICE_LOCATION = "use_device_location"
        const val KEY_MANUAL_LAT = "manual_lat"
        const val KEY_MANUAL_LON = "manual_lon"
        const val KEY_MANUAL_NAME = "manual_name"

        const val DEFAULT_BG = 0xC1000000.toInt()
        const val DEFAULT_SEP = 0x35FFFFFF
        const val DEFAULT_ACCENT = 0xFFB85744.toInt()
    }
}
