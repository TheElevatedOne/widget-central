package red.elevated.widgetcentral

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
        assertEquals(Formulas.BatteryTextColor.DISCHARGING, Formulas.batteryTextColor(false, -2.0, 15))
        assertEquals(Formulas.BatteryTextColor.FAST, Formulas.batteryTextColor(true, 18.0, 15))
        assertEquals(Formulas.BatteryTextColor.NORMAL, Formulas.batteryTextColor(true, 2.0, 15))
        // A phone that reports no current cannot be told to charge fast
        assertEquals(Formulas.BatteryTextColor.NORMAL, Formulas.batteryTextColor(true, null, 15))
        assertEquals(Formulas.BatteryTextColor.FAST, Formulas.batteryTextColor(true, 18.0, 18))
    }

    @Test
    fun readouts() {
        assertEquals("+2450mA", Formulas.current(2450))
        assertEquals("-380mA", Formulas.current(-380))
        assertEquals("--", Formulas.current(null))
        assertEquals("9.8W", Formulas.power(-9.84))
        assertEquals("4.35V", Formulas.voltage(4352))
        assertEquals("31°C", Formulas.temperature(312, false))
        assertEquals("88°F", Formulas.temperature(312, true))
        assertEquals("128G", Formulas.storage(128L * 1_073_741_824))
        assertEquals("9.4G", Formulas.storage((9.4 * 1_073_741_824).toLong()))
        assertEquals("512M", Formulas.storage(512L * 1_048_576))
        assertEquals(Formulas.AlarmUrgency.SHORT, Formulas.alarmUrgency(7 * 3_600_000L))
        assertEquals(Formulas.AlarmUrgency.RESTED, Formulas.alarmUrgency(7 * 3_600_000L, okHours = 7, shortHours = 5))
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
