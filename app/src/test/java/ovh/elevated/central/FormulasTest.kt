package ovh.elevated.central

import org.junit.Assert.assertEquals
import org.junit.Test

class FormulasTest {

    @Test
    fun uptimeMatchesPresetBranches() {
        assertEquals("59s", Formulas.uptime(59))
        assertEquals("3m", Formulas.uptime(150)) // 2.5 rounds half up
        assertEquals("2.5h", Formulas.uptime(9000))
        assertEquals("12h", Formulas.uptime(43200))
        assertEquals("1.5d", Formulas.uptime(129600))
        assertEquals("21d", Formulas.uptime(21 * 86400L))
    }

    @Test
    fun batteryTime() {
        assertEquals("--", Formulas.batteryTime(null))
        assertEquals("45s", Formulas.batteryTime(45))
        assertEquals("30m", Formulas.batteryTime(1800))
        assertEquals("1.5h", Formulas.batteryTime(5400))
        assertEquals("26h", Formulas.batteryTime(26 * 3600L))
    }

    @Test
    fun batteryColour() {
        assertEquals(Formulas.BatteryTextColor.DISCHARGING, Formulas.batteryTextColor(4000, -500_000, false))
        assertEquals(Formulas.BatteryTextColor.FAST, Formulas.batteryTextColor(9000, 2_000_000, true))
        assertEquals(Formulas.BatteryTextColor.NORMAL, Formulas.batteryTextColor(4000, 500_000, true))
        // -0.04 W rounds to 0.0 in the preset, so it is not "red"
        assertEquals(Formulas.BatteryTextColor.NORMAL, Formulas.batteryTextColor(4000, -10_000, false))
    }

    @Test
    fun windDirectionUsesPresetList() {
        assertEquals("NEE", Formulas.windDirection(77.0)) // value shown in the original thumbnail
        assertEquals("N", Formulas.windDirection(355.0))
        assertEquals("S", Formulas.windDirection(180.0))
    }

    @Test
    fun mediaTime() {
        assertEquals("03:32", Formulas.mediaTime(212_000, 297_000, false))
        assertEquals("00:00", Formulas.mediaTime(212_000, 297_000, true))
        assertEquals("01:02:03", Formulas.mediaTime(3_723_000, 4_000_000, false))
    }

    @Test
    fun alarmUrgency() {
        assertEquals(Formulas.AlarmUrgency.RESTED, Formulas.alarmUrgency(8 * 3_600_000L))
        assertEquals(Formulas.AlarmUrgency.SHORT, Formulas.alarmUrgency(7 * 3_600_000L))
        assertEquals(Formulas.AlarmUrgency.VERY_SHORT, Formulas.alarmUrgency(5 * 3_600_000L + 3_599_999))
    }

    @Test
    fun weatherIcons() {
        assertEquals(R.drawable.ic_weather_overcast, Formulas.weatherIcon(3, false))
        assertEquals(R.drawable.ic_weather_clear_night, Formulas.weatherIcon(0, false))
        assertEquals(R.drawable.ic_weather_rain_heavy, Formulas.weatherIcon(63, true))
        assertEquals(0, Formulas.weatherIcon(42, true))
    }
}
