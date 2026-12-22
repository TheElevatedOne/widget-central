package ovh.elevated.central

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders every widget variant off-device with Robolectric's native graphics and writes PNGs to
 * app/build/previews/. Used to check the layout without an emulator; see TESTING.md.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class RenderPreviewTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Fixed render time, so the previews always show 12:00:00 (the clock is drawn, not a TextClock). */
    private val now = java.util.Calendar.getInstance().apply {
        set(2026, java.util.Calendar.OCTOBER, 19, 12, 0, 0)
        set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Same numbers as the original preset thumbnail. */
    private val weather = WeatherNow.parse(
        """{"time":"2026-08-27T01:30","interval":900,"temperature_2m":19.2,"relative_humidity_2m":63,""" +
            """"apparent_temperature":18.8,"is_day":0,"precipitation":0.0,"weather_code":3,"cloud_cover":100,""" +
            """"wind_speed_10m":6.6,"wind_direction_10m":77,"wind_gusts_10m":10.1}""",
    )!!

    private fun cover(): Bitmap {
        val b = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        val p = Paint().apply {
            shader = LinearGradient(0f, 0f, 300f, 300f, Color.rgb(90, 200, 230), Color.rgb(40, 50, 120), Shader.TileMode.CLAMP)
        }
        Canvas(b).drawRect(0f, 0f, 300f, 300f, p)
        return b
    }

    private fun state(playing: Boolean, alarm: Boolean) = DeviceState(
        brightnessRaw = 255, brightnessAuto = false, uptimeSeconds = 21 * 86400L,
        batteryLevel = 64, charging = false, batterySeconds = 26 * 3600L,
        batteryColor = Formulas.BatteryTextColor.NORMAL,
        mediaVolume = 66, ringVolume = 100, alarmVolume = 100, ringer = Formulas.Ringer.NORMAL,
        nextAlarm = if (alarm) now + 9 * 3_600_000L else null,
        media = if (playing) MediaState(
            MediaState.State.PLAYING, "You're Gonna Need a Bigger Ukulele", "Chris Christodoulou",
            "Risk of Rain 2 OST", cover(), 212_000, 297_000, null,
        ) else MediaState.NONE,
    )

    private val theme = Theme(
        accent = 0xFFB85744.toInt(), bg = Prefs.DEFAULT_BG, sep = Prefs.DEFAULT_SEP,
        radius = 40, stroke = 6, clockSize = 100, dateSize = 45, use24h = false, panelsVisible = true,
    )

    private fun render(name: String, kind: WidgetKind, w: Int, h: Int, st: DeviceState, th: Theme = theme): Bitmap =
        drawToFile(name, RenderInput(kind, w.toFloat(), h.toFloat(), th, st, weather, "Bratislava, SK", now = now), w, h)

    private fun drawToFile(name: String, input: RenderInput, w: Int, h: Int, backdrop: Int = 0xFF5A6470.toInt()): Bitmap {
        val views = WidgetRenderer(context, input).build()
        val parent = FrameLayout(context)
        val v = views.apply(context, parent)
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(backdrop) // stand-in wallpaper
        v.draw(c)
        val dir = File("build/previews").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bmp
    }

    @Test
    fun renderAllVariants() {
        val full = render("central_playing_alarm", WidgetKind.CENTRAL, 1009, 1848, state(playing = true, alarm = true))
        assertEquals(1009, full.width)
        render("central_stopped_noalarm", WidgetKind.CENTRAL, 1009, 1848, state(playing = false, alarm = false))
        render("central_hidden", WidgetKind.CENTRAL, 1009, 1848, state(playing = false, alarm = false), theme.copy(panelsVisible = false))
        render("central_small", WidgetKind.CENTRAL, 700, 1500, state(playing = true, alarm = true))
        render("clock", WidgetKind.CLOCK, 1009, 540, state(true, true))
        render("date", WidgetKind.DATE, 1009, 220, state(true, true))
        render("music", WidgetKind.MUSIC, 1009, 640, state(true, true))
        render("weather", WidgetKind.WEATHER, 760, 560, state(true, true))
        assertTrue(File("build/previews/clock.png").exists())
        // Same pixel scale as a 1150 px wide KWGT screenshot (2.095 px per unit)
        render("compare_real", WidgetKind.CENTRAL, 1157, 2309, state(playing = true, alarm = true))
        compareWithDeviceScreenshot()
    }

    /**
     * Same data as a device screenshot of the original KWGT widget (used to check alignment by
     * blending the two images): 1157 x 2309 px is 2.095 px per preset unit.
     */
    private fun compareWithDeviceScreenshot() {
        val w = WeatherNow.parse(
            """{"temperature_2m":13.2,"relative_humidity_2m":46,"apparent_temperature":11.0,"is_day":0,""" +
                """"precipitation":0.0,"weather_code":2,"cloud_cover":82,"wind_speed_10m":1.1,""" +
                """"wind_direction_10m":18,"wind_gusts_10m":5.0}""",
        )!!
        val st = state(playing = true, alarm = true).copy(
            uptimeSeconds = 22 * 86400L, batterySeconds = 35 * 3600L, batteryLevel = 80, mediaVolume = 60,
            media = MediaState(
                MediaState.State.PAUSED, "14:52 Ready When You Are!", "Danger", "Haven (Original Game Soundtrack)",
                cover(), 26_000, 265_000, null,
            ),
        )
        val th = theme.copy(accent = 0xFFAD5B3D.toInt())
        val input = RenderInput(WidgetKind.CENTRAL, 1157f, 2309f, th, st, w, "Bratislava, SK", now = now)
        drawToFile("compare_real_data", input, 1157, 2309)
    }

    /**
     * The state of the user's phone in the screenshot of 2026-12-22 (KWGT preset version 17 on a dark blue
     * wallpaper, nothing playing): 1065 x 2132 px is the widget's size in that 1189 px wide screenshot.
     * The accent is what `wpcolor1` was there, read back from the cover placeholder (accent at lum 70 and 30)
     * after converting the screenshot from Display P3 to sRGB; without that every colour reads 20 % less
     * saturated than it is.
     */
    @Test
    fun phoneReference() {
        val at = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 22, 6, 11, 52)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val w = WeatherNow.parse(
            """{"temperature_2m":7.0,"relative_humidity_2m":94,"apparent_temperature":5.0,"is_day":0,""" +
                """"precipitation":0.0,"weather_code":2,"cloud_cover":75,"wind_speed_10m":6.9,""" +
                """"wind_direction_10m":276,"wind_gusts_10m":11.2}""",
        )!!
        val st = DeviceState(
            brightnessRaw = 66, brightnessAuto = false, uptimeSeconds = 14 * 86400L,
            batteryLevel = 41, charging = false, batterySeconds = (5.6 * 3600).toLong(),
            batteryColor = Formulas.BatteryTextColor.NORMAL,
            mediaVolume = 40, ringVolume = 46, alarmVolume = 100, ringer = Formulas.Ringer.NORMAL,
            nextAlarm = at + (20 * 3600 + 58 * 60 + 8) * 1000L, // 03:10 the next morning
            media = MediaState.NONE,
        )
        val th = theme.copy(accent = 0xFF1A6799.toInt(), bg = 0xC1000000.toInt())
        val input = RenderInput(WidgetKind.CENTRAL, 1065f, 2132f, th, st, w, "Bratislava, SK", now = at)
        val bmp = drawToFile("phone_reference", input, 1065, 2132, backdrop = 0xFF1B3A5C.toInt())
        assertEquals(1065, bmp.width)
        val view = WidgetRenderer(context, input).build().apply(context, FrameLayout(context))
        assertEquals("No Music Playing", view.findViewById<ImageView>(R.id.music_title).contentDescription.toString())
        assertEquals(
            "Play Something to\nShow Music Details",
            view.findViewById<ImageView>(R.id.music_artist).contentDescription.toString(),
        )
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.music_artist).visibility)
        assertEquals(View.GONE, view.findViewById<View>(R.id.music_album).visibility)
    }

    /** The light partial update must apply on top of a full layout and change only live values. */
    @Test
    fun dynamicUpdateReappliesOnFullLayout() {
        val full = RenderInput(WidgetKind.CENTRAL, 1009f, 1848f, theme, state(playing = true, alarm = true), weather, "X")
        val view = WidgetRenderer(context, full).build().apply(context, FrameLayout(context))

        val changed = state(playing = false, alarm = true).copy(mediaVolume = 7, batteryLevel = 5)
        val partial = RenderInput(WidgetKind.CENTRAL, 1009f, 1848f, theme, changed, weather, "X")
        WidgetRenderer(context, partial).buildDynamic().reapply(context, view)

        assertEquals("7%", view.findViewById<ImageView>(R.id.stat_volume_text).contentDescription.toString())
        // The title is structural: untouched by the partial update.
        assertEquals("You're Gonna Need a Bigger Ukulele", view.findViewById<ImageView>(R.id.music_title).contentDescription.toString())
        assertEquals("00:00", view.findViewById<ImageView>(R.id.music_pos).contentDescription.toString())
    }

    /** The 1 s clock update draws only the digits (and the date when asked) on top of the full layout. */
    @Test
    fun clockTickUpdatesDigits() {
        val full = RenderInput(WidgetKind.CENTRAL, 1009f, 1848f, theme, state(true, true), weather, "X", now = now)
        val view = WidgetRenderer(context, full).build().apply(context, FrameLayout(context))
        fun desc(id: Int) = view.findViewById<ImageView>(id).contentDescription.toString()
        assertEquals("12", desc(R.id.clock_hh))
        assertEquals("00", desc(R.id.clock_ss))

        val later = now + 86_400_000L + 3_723_000L // next day, 13:02:03
        val tick = RenderInput(WidgetKind.CENTRAL, 1009f, 1848f, theme, state(true, true), weather, "X", now = later)
        WidgetRenderer.clockOnly(context, tick, withDate = false)!!.reapply(context, view)
        assertEquals("01", desc(R.id.clock_hh)) // 12 h clock, df(hh)
        assertEquals("02", desc(R.id.clock_mm))
        assertEquals("03", desc(R.id.clock_ss))
        assertEquals("19", desc(R.id.date_dd)) // date untouched without withDate

        WidgetRenderer.clockOnly(context, tick, withDate = true)!!.reapply(context, view)
        assertEquals("20", desc(R.id.date_dd))

        // Widgets without clock or date get nothing to send.
        val music = RenderInput(WidgetKind.MUSIC, 1009f, 640f, theme, state(true, true), weather, "X", now = later)
        assertEquals(null, WidgetRenderer.clockOnly(context, music, withDate = true))
    }

    @Test
    fun fitMarginShrinksTheLayout() {
        val full = WidgetRenderer(context, RenderInput(WidgetKind.CENTRAL, 1009f, 1848f, theme, state(true, true), weather, "X"))
        val fitted = WidgetRenderer(
            context, RenderInput(WidgetKind.CENTRAL, 1009f, 1848f, theme.copy(fit = 94), state(true, true), weather, "X"),
        )
        assertEquals(full.u * 0.94f, fitted.u, 1e-4f)
    }

    @Test
    fun musicPanelAsksForAccessWhenMissing() {
        val input = RenderInput(WidgetKind.MUSIC, 1009f, 640f, theme, state(false, false), weather, "", mediaAccess = false)
        val view = WidgetRenderer(context, input).build().apply(context, FrameLayout(context))
        assertEquals(
            context.getString(R.string.no_music_access),
            view.findViewById<ImageView>(R.id.music_title).contentDescription.toString(),
        )
    }

    /** minSdk is 31: make sure every RemoteViews call used is accepted there too. */
    @Test
    @Config(sdk = [31])
    fun rendersOnMinSdk() {
        render("central_api31", WidgetKind.CENTRAL, 1009, 1848, state(playing = true, alarm = true))
    }
}
