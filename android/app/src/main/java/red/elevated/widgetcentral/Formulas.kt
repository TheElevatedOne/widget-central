package red.elevated.widgetcentral

import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Plain-Kotlin ports of the Kustom formulas used by the original "Kwgt Central" preset.
 * Everything here is pure so it can be unit tested on the JVM.
 */
object Formulas {

    /** Kustom `mu(round, x, 1)`: one decimal place. */
    private fun round1(x: Double): String = String.format(java.util.Locale.US, "%.1f", x)

    /**
     * Uptime text (`df(S)-df(S,si(boot))` branch of the preset):
     * s < 60 -> "Ns", < 1h -> minutes, < 10h -> hours with one decimal,
     * < 1d -> hours, < 10d -> days with one decimal, otherwise days.
     */
    fun uptime(seconds: Long): String = when {
        seconds < 60 -> "${seconds}s"
        seconds < 3600 -> "${(seconds / 60.0).roundToLong()}m"
        seconds < 36000 -> "${round1(seconds / 3600.0)}h"
        seconds < 86400 -> "${(seconds / 3600.0).roundToLong()}h"
        seconds < 864000 -> "${round1(seconds / 86400.0)}d"
        else -> "${(seconds / 86400.0).roundToLong()}d"
    }

    /** Battery time-to-full / time-to-empty text (`bi(fullempty)-dp()` branch). */
    fun batteryTime(seconds: Long?): String = when {
        seconds == null || seconds < 0 -> "--"
        seconds < 60 -> "${seconds}s"
        seconds < 3600 -> "${(seconds / 60.0).roundToLong()}m"
        seconds < 36000 -> "${round1(seconds / 3600.0)}h"
        else -> "${(seconds / 3600.0).roundToLong()}h"
    }

    enum class BatteryTextColor { DISCHARGING, FAST, NORMAL }

    /**
     * The preset: `if(watts < 0, red, if(bi(fast)=1, green, white))`. Android has no public "fast
     * charging" flag, so charging with at least [fastWatts] counts as fast.
     */
    fun batteryTextColor(charging: Boolean, watts: Double?, fastWatts: Int): BatteryTextColor = when {
        !charging -> BatteryTextColor.DISCHARGING
        watts != null && watts >= fastWatts -> BatteryTextColor.FAST
        else -> BatteryTextColor.NORMAL
    }

    /** "+2450mA" while charging, "-380mA" while discharging. */
    fun current(milliAmps: Int?): String = when {
        milliAmps == null -> "--"
        milliAmps > 0 -> "+${milliAmps}mA"
        else -> "${milliAmps}mA"
    }

    fun power(watts: Double?): String = if (watts == null) "--" else "${round1(kotlin.math.abs(watts))}W"

    fun voltage(milliVolts: Int): String =
        if (milliVolts <= 0) "--" else String.format(java.util.Locale.US, "%.2fV", milliVolts / 1000.0)

    fun temperature(tenthsCelsius: Int, fahrenheit: Boolean): String {
        val c = tenthsCelsius / 10.0
        return if (fahrenheit) "${(c * 9 / 5 + 32).roundToInt()}°F" else "${c.roundToInt()}°C"
    }

    /** Free storage: "128G", "9.4G", "512M". */
    fun storage(bytes: Long): String {
        val gb = bytes / 1_073_741_824.0
        return when {
            gb >= 10 -> "${gb.roundToInt()}G"
            gb >= 1 -> "${round1(gb)}G"
            else -> "${(bytes / 1_048_576.0).roundToInt()}M"
        }
    }

    /** Time until the alarm: "45m", "7.5h", "2.1d". */
    fun until(millis: Long): String = uptime((millis / 1000).coerceAtLeast(0))

    /** Battery icon resource for the level / charging state (exact thresholds of the preset). */
    fun batteryIcon(level: Int, charging: Boolean): Int {
        if (level >= 100) return R.drawable.ic_clock_battery_7_full
        val step = when {
            level >= 90 -> 7
            level >= 85 -> 6
            level >= 70 -> 5
            level >= 55 -> 4
            level >= 40 -> 3
            level >= 25 -> 2
            level >= 10 -> 1
            else -> 0
        }
        return if (charging) BATTERY_UP[step] else BATTERY_DN[step]
    }

    private val BATTERY_UP = intArrayOf(
        R.drawable.ic_clock_battery_0_up, R.drawable.ic_clock_battery_1_up,
        R.drawable.ic_clock_battery_2_up, R.drawable.ic_clock_battery_3_up,
        R.drawable.ic_clock_battery_4_up, R.drawable.ic_clock_battery_5_up,
        R.drawable.ic_clock_battery_6_up, R.drawable.ic_clock_battery_7_up,
    )
    private val BATTERY_DN = intArrayOf(
        R.drawable.ic_clock_battery_0_dn, R.drawable.ic_clock_battery_1_dn,
        R.drawable.ic_clock_battery_2_dn, R.drawable.ic_clock_battery_3_dn,
        R.drawable.ic_clock_battery_4_dn, R.drawable.ic_clock_battery_5_dn,
        R.drawable.ic_clock_battery_6_dn, R.drawable.ic_clock_battery_7_dn,
    )

    /** Brightness text: `mu(round,(si(system,screen_brightness)/255)*100)%`. */
    fun brightnessPercent(raw: Int): Int = (raw / 255.0 * 100).roundToInt()

    /**
     * Brightness icon. The preset divides by 176 (not 255) for the icon thresholds;
     * that quirk is kept on purpose so the icon matches the original widget.
     */
    fun brightnessIcon(raw: Int, auto: Boolean): Int {
        if (auto) return R.drawable.ic_clock_brightness_auto
        val pct = (raw / 176.0 * 100).roundToInt()
        return when {
            pct >= 75 -> R.drawable.ic_clock_brightness_3
            pct >= 50 -> R.drawable.ic_clock_brightness_2
            pct >= 25 -> R.drawable.ic_clock_brightness_1
            else -> R.drawable.ic_clock_brightness_0
        }
    }

    fun volumeIcon(pct: Int): Int = when {
        pct > 70 -> R.drawable.ic_clock_volume_3
        pct > 35 -> R.drawable.ic_clock_volume_2
        pct > 0 -> R.drawable.ic_clock_volume_1
        else -> R.drawable.ic_clock_volume_0
    }

    enum class Ringer { NORMAL, VIBRATE, SILENT }

    fun ringerIcon(ringer: Ringer): Int = when (ringer) {
        Ringer.NORMAL -> R.drawable.ic_clock_ring_2
        Ringer.VIBRATE -> R.drawable.ic_clock_ring_1
        Ringer.SILENT -> R.drawable.ic_clock_ring_0
    }

    fun alarmVolumeIcon(pct: Int): Int =
        if (pct >= 70) R.drawable.ic_clock_alarm else R.drawable.ic_clock_alarm_off

    /** Media position / length text: mm:ss below one hour, hh:mm:ss otherwise. */
    fun mediaTime(ms: Long, lengthMs: Long, stopped: Boolean): String {
        if (stopped) return "00:00"
        val total = (ms.coerceAtLeast(0) / 1000)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (lengthMs < 3_600_000) {
            String.format(java.util.Locale.US, "%02d:%02d", total / 60, s)
        } else {
            String.format(java.util.Locale.US, "%02d:%02d:%02d", h, m, s)
        }
    }

    /** Cardinal list from the preset's `windDir` global (kept verbatim, including NEE/SEE/...). */
    val WIND_DIRECTIONS = listOf(
        "N", "NNE", "NE", "NEE", "E", "SEE", "SE", "SSE",
        "S", "SSW", "SW", "SWW", "W", "NWW", "NW", "NNW",
    )

    /** `gv(winddir, mu(round, (deg/22.5)%16))` with the 360°→index 16 overflow wrapped to N. */
    fun windDirection(degrees: Double): String =
        WIND_DIRECTIONS[(degrees / 22.5).roundToInt().mod(16)]

    /** Open-Meteo WMO weather code -> icon, exactly as mapped in the preset (0 = no icon). */
    fun weatherIcon(code: Int, isDay: Boolean): Int = when (code) {
        0 -> if (isDay) R.drawable.ic_weather_clear_day else R.drawable.ic_weather_clear_night
        1 -> if (isDay) R.drawable.ic_weather_cloudy_day else R.drawable.ic_weather_cloudy_night
        2 -> R.drawable.ic_weather_cloudy
        3 -> R.drawable.ic_weather_overcast
        45, 48 -> R.drawable.ic_weather_fog
        51, 53, 55, 56, 57 -> R.drawable.ic_weather_rain_drizzle
        61, 63, 65, 66, 67 -> R.drawable.ic_weather_rain_heavy
        71, 73, 75 -> R.drawable.ic_weather_snow_heavy
        77, 85, 86 -> R.drawable.ic_weather_snow
        80, 81, 82 -> R.drawable.ic_weather_rain
        95, 96, 99 -> R.drawable.ic_weather_thunderstorm
        else -> 0
    }

    enum class AlarmUrgency { RESTED, SHORT, VERY_SHORT }

    /**
     * Alarm colour rule: `tf(si(alarmd), H)` is the number of whole hours until the alarm.
     * The preset: >= 8 h -> accent, >= 6 h -> orange mix, otherwise red mix.
     */
    fun alarmUrgency(millisUntilAlarm: Long, okHours: Int = 8, shortHours: Int = 6): AlarmUrgency {
        val hours = millisUntilAlarm / 3_600_000
        return when {
            hours >= okHours -> AlarmUrgency.RESTED
            hours >= shortHours -> AlarmUrgency.SHORT
            else -> AlarmUrgency.VERY_SHORT
        }
    }
}
