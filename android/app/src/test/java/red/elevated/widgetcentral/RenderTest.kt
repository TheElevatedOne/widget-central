package red.elevated.widgetcentral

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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config as RConfig
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/**
 * Draws every widget variant off-device with Robolectric's native graphics, writes PNGs to
 * app/build/previews/ and checks the things a look at the picture does not prove. See TESTING.md.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RConfig(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class RenderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun at(hour: Int, minute: Int = 0, second: Int = 0) = java.util.Calendar.getInstance().apply {
        set(2026, java.util.Calendar.OCTOBER, 19, hour, minute, second)
        set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Fixed render time, so the previews always show 12:00:00. */
    private val now = at(12)

    /** Same numbers as the original preset thumbnail. */
    private val weather = WeatherNow.parse(
        """{"time":"2026-08-27T01:30","interval":900,"temperature_2m":19.2,"relative_humidity_2m":63,""" +
            """"apparent_temperature":18.8,"is_day":0,"precipitation":0.0,"weather_code":3,"cloud_cover":100,""" +
            """"wind_speed_10m":6.6,"wind_direction_10m":77,"wind_gusts_10m":10.1,"surface_pressure":993.2,""" +
            """"uv_index":3.2,"visibility":24140.0,"dew_point_2m":11.6}""",
    )!!

    private fun cover(): Bitmap {
        val b = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        val p = Paint().apply {
            shader = LinearGradient(0f, 0f, 300f, 300f, Color.rgb(90, 200, 230), Color.rgb(40, 50, 120), Shader.TileMode.CLAMP)
        }
        Canvas(b).drawRect(0f, 0f, 300f, 300f, p)
        return b
    }

    private fun state(playing: Boolean, alarm: Boolean, time: Long = now) = DeviceState(
        brightnessRaw = 255, brightnessAuto = false, uptimeSeconds = 21 * 86400L,
        battery = BatteryState(level = 64, charging = false, seconds = 26 * 3600L, milliAmps = -412, milliVolts = 3950, tenthsCelsius = 312),
        mediaVolume = 66, ringVolume = 100, alarmVolume = 100, ringer = Formulas.Ringer.NORMAL,
        nextAlarm = if (alarm) time + 9 * 3_600_000L else null,
        media = if (playing) MediaState(
            MediaState.State.PLAYING, "You're Gonna Need a Bigger Ukulele", "Chris Christodoulou",
            "Risk of Rain 2 OST", cover(), 212_000, 297_000, null,
        ) else MediaState.NONE,
        notifVolume = 80, callVolume = 60, ramUsedPercent = 57, storageFreeBytes = 87L * 1_073_741_824, network = "WiFi",
    )

    /** The preset's defaults with a fixed accent (there is no wallpaper here) and a 12-hour clock. */
    private val base = Config.DEFAULT.withAccent(0xFFB85744.toInt()).with24h(false).with(S.FIT_MARGIN to 100)

    private fun renderer(kind: WidgetKind, w: Int, h: Int, st: DeviceState, cfg: Config = base, time: Long = now) =
        WidgetRenderer(context, RenderInput(kind, w.toFloat(), h.toFloat(), cfg, st, weather, "Bratislava, SK", now = time))

    private fun render(name: String, kind: WidgetKind, w: Int, h: Int, st: DeviceState, cfg: Config = base): Scene {
        val scene = renderer(kind, w, h, st, cfg).scene()
        val bmp = scene.toBitmap(w, h, 0xFF5A6470.toInt()) // stand-in wallpaper
        val dir = File("build/previews").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return scene
    }

    private fun Scene.layer(slot: Slot) = layers.firstOrNull { it.slot == slot }
    private fun Scene.spot(label: String) = hotspots.firstOrNull { it.label == label }

    /**
     * The pictures the launcher shows in its widget list (`res/drawable-nodpi/preview_*.png`), cut
     * to the widget with nothing behind it. `scripts/update-previews.sh` copies them over.
     */
    @Test
    fun pickerPreviews() {
        val dir = File("build/previews").apply { mkdirs() }
        val sizes = mapOf(
            WidgetKind.CENTRAL to (440 to 900), WidgetKind.CLOCK to (440 to 300), WidgetKind.DATE to (440 to 120),
            WidgetKind.MUSIC to (440 to 340), WidgetKind.WEATHER to (360 to 300),
        )
        for ((kind, size) in sizes) {
            val scene = renderer(kind, size.first, size.second, state(playing = true, alarm = true), base.with(S.FIT_MARGIN to 100)).scene()
            val bmp = scene.toBitmap(scene.width, scene.height)
            assertTrue("$kind fits", bmp.width <= size.first && bmp.height <= size.second)
            File(dir, "picker_${kind.name.lowercase()}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** The 512 px icon of the store listing: the launcher icon on a rounded square. */
    @Test
    fun storeIcon() {
        val size = 512
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.launcher_bg) }
        c.drawRoundRect(0f, 0f, size.toFloat(), size.toFloat(), size * 0.22f, size * 0.22f, paint)
        // An adaptive icon shows the middle 72 of the 108 units of its foreground.
        val full = size * 108 / 72
        val off = (size - full) / 2
        context.getDrawable(R.drawable.ic_launcher_fg)!!.apply {
            setBounds(off, off, off + full, off + full)
            draw(c)
        }
        File("build/previews").apply { mkdirs() }.resolve("store_icon.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(android.graphics.Color.alpha(bmp.getPixel(0, 0)) == 0)
        assertTrue(android.graphics.Color.alpha(bmp.getPixel(size / 2, 40)) == 255)
    }

    @Test
    fun renderAllVariants() {
        val full = render("central_playing_alarm", WidgetKind.CENTRAL, 1009, 1848, state(playing = true, alarm = true))
        assertTrue(full.width <= 1009 && full.height <= 1848)
        render("central_stopped_noalarm", WidgetKind.CENTRAL, 1009, 1848, state(playing = false, alarm = false))
        render("central_hidden", WidgetKind.CENTRAL, 1009, 1848, state(playing = false, alarm = false), base.with(S.PANELS_VISIBLE to false))
        render("central_small", WidgetKind.CENTRAL, 700, 1500, state(playing = true, alarm = true))
        render("clock", WidgetKind.CLOCK, 1009, 540, state(true, true))
        render("date", WidgetKind.DATE, 1009, 220, state(true, true))
        render("music", WidgetKind.MUSIC, 1009, 640, state(true, true))
        render("weather", WidgetKind.WEATHER, 760, 560, state(true, true))
        assertTrue(File("build/previews/clock.png").exists())

        // What the settings can do with it
        render(
            "central_modules", WidgetKind.CENTRAL, 1009, 2100, state(true, true),
            base.with24h(true).with(
                S.STATS to "battery_level,battery_current,battery_power,battery_temp,battery_voltage,battery_time,brightness,volume,ring,ram,storage,network",
                S.WX_ITEMS to "pressure,uv,visibility,dewpoint,wind,direction",
            ),
        )
        render(
            "central_square", WidgetKind.CENTRAL, 1009, 1848, state(true, true),
            base.with24h(true).withAccent(0xFF1A6799.toInt()).with(
                S.RADIUS to 0, S.STROKE to 3, S.BG_COLOR to "#FF101418", S.DATE_FORMAT to "dd.MM.yy",
                S.TIME_MODE to "custom", S.TIME_COLOR to "#FFE6EDF3", S.LINE_SCALE to 60, S.GAP to 8,
            ),
        )
        render(
            "central_reordered", WidgetKind.CENTRAL, 1009, 1500, state(true, false),
            base.with(
                S.PANELS to "music,clock,date", S.BUTTONS_PLACE to "row", S.CLOCK_SECONDS to false,
                S.STATS to "battery_level,volume,alarm_in", S.MUSIC_CONTROLS to false, S.FONT to "system",
            ),
        )
    }

    /** The state of the phone screenshot the user sent with preset version 17 (docs/preview_phone.png). */
    @Test
    fun phoneReference() {
        val st = state(playing = false, alarm = false).copy(brightnessRaw = 64, uptimeSeconds = 6 * 86400L + 4000, mediaVolume = 40)
        render("phone_reference", WidgetKind.CENTRAL, 1065, 2132, st, base.withAccent(0xFF1A6799.toInt()))
    }

    @Test
    fun eyeStaysWhereItIsWhenThePanelsAreHidden() {
        val st = state(playing = true, alarm = true)
        val shown = renderer(WidgetKind.CENTRAL, 1009, 1848, st).scene()
        val hidden = renderer(WidgetKind.CENTRAL, 1009, 1848, st, base.with(S.PANELS_VISIBLE to false)).scene()
        val label = context.getString(R.string.cd_hide)
        val a = shown.spot(label)!!
        val b = hidden.spot(label)!!
        assertEquals(listOf(a.x, a.y, a.width, a.height), listOf(b.x, b.y, b.width, b.height))
        // Only the eye is left, and nothing else can be tapped
        assertEquals(listOf(Slot.EXTRA), hidden.layers.map { it.slot })
        assertEquals(1, hidden.hotspots.size)
        // The button itself is drawn on the same pixels
        val red = base.with(S.BUTTON_BG to "#FFFF0000", S.HIDDEN_OPACITY to 100)
        fun button(cfg: Config): List<Int> {
            val l = renderer(WidgetKind.CENTRAL, 1009, 1848, st, cfg).layer(Slot.EXTRA)!!
            var left = Int.MAX_VALUE
            var top = Int.MAX_VALUE
            var right = -1
            var bottom = -1
            for (y in a.y - l.y until a.y - l.y + a.height) for (x in a.x - l.x until a.x - l.x + a.width) {
                val c = l.bitmap.getPixel(x, y)
                if (Color.red(c) > 230 && Color.green(c) < 40) {
                    left = minOf(left, x); right = maxOf(right, x); top = minOf(top, y); bottom = maxOf(bottom, y)
                }
            }
            return listOf(l.x + left, l.y + top, l.x + right, l.y + bottom)
        }
        val place = button(red)
        assertTrue(place[2] > place[0])
        assertEquals(place, button(red.with(S.PANELS_VISIBLE to false)))
    }

    @Test
    fun buttonIconsAreCentred() {
        val scene = renderer(WidgetKind.CENTRAL, 1009, 1848, state(true, true), base.with(S.BUTTON_ICON_MODE to "custom", S.BUTTON_ICON_COLOR to "#FF00FF00")).scene()
        val layer = scene.layer(Slot.EXTRA)!!
        for (label in listOf(R.string.cd_settings, R.string.cd_refresh, R.string.cd_hide).map(context::getString)) {
            val s = scene.spot(label)!!
            var l = Int.MAX_VALUE
            var r = -1
            var t = Int.MAX_VALUE
            var b = -1
            for (y in s.y - layer.y until s.y - layer.y + s.height) for (x in s.x - layer.x until s.x - layer.x + s.width) {
                val c = layer.bitmap.getPixel(x, y)
                if (Color.green(c) > 200 && Color.red(c) < 60) {
                    l = minOf(l, x); r = maxOf(r, x); t = minOf(t, y); b = maxOf(b, y)
                }
            }
            assertTrue("$label is drawn", r > l)
            val cx = s.x - layer.x + s.width / 2f
            val cy = s.y - layer.y + s.height / 2f
            assertTrue("$label is centred sideways: ${(l + r) / 2f} of $cx", abs((l + r) / 2f - cx) <= 1.5f)
            assertTrue("$label is centred up and down: ${(t + b) / 2f} of $cy", abs((t + b) / 2f - cy) <= 1.5f)
        }
    }

    @Test
    fun clockFollowsThe12Or24HourChoice() {
        val time = at(21, 5, 7)
        val st = state(false, false, time)
        val h12 = renderer(WidgetKind.CLOCK, 1009, 540, st, base.with24h(false), time).layer(Slot.CLOCK_HM)!!
        val h24 = renderer(WidgetKind.CLOCK, 1009, 540, st, base.with24h(true), time).layer(Slot.CLOCK_HM)!!
        assertFalse("09:05 and 21:05 are different pictures", h12.bitmap.sameAs(h24.bitmap))

        // and the choice reaches the renderer through the stored settings
        val prefs = Prefs(context)
        assertTrue(prefs.set(S.CLOCK_FORMAT, "24"))
        assertTrue(prefs.config().is24h)
        assertTrue(prefs.set(S.CLOCK_FORMAT, "12"))
        assertFalse(prefs.config().is24h)
        prefs.reset(S.CLOCK_FORMAT)
        // the switch of earlier versions
        prefs.sp.edit().putBoolean("clock_24h", true).commit()
        assertEquals("24", prefs.value(S.CLOCK_FORMAT))
        assertTrue(prefs.config().is24h)
        prefs.sp.edit().clear().commit()
    }

    @Test
    fun secondsAreALayerOfTheirOwn() {
        val st = state(false, false)
        val r = renderer(WidgetKind.CENTRAL, 1009, 1848, st)
        val ss = r.layer(Slot.CLOCK_SS)!!
        val hm = r.layer(Slot.CLOCK_HM)!!
        assertTrue("seconds are to the right of the minutes", ss.x > hm.x + hm.bitmap.width * 3 / 4 && ss.x + ss.bitmap.width > hm.x + hm.bitmap.width)
        // a tick sends about a tenth of the clock panel
        val panel = r.layer(Slot.CLOCK)!!
        assertTrue(ss.bitmap.byteCount * 8 < panel.bitmap.byteCount)
        assertNull(renderer(WidgetKind.CENTRAL, 1009, 1848, st, base.with(S.CLOCK_SECONDS to false)).layer(Slot.CLOCK_SS))
    }

    @Test
    fun modulesCanBeSwitchedOffAndAdded() {
        val st = state(false, false)
        val six = renderer(WidgetKind.CLOCK, 1009, 900, st)
        val three = renderer(WidgetKind.CLOCK, 1009, 900, st, base.with(S.STATS to "brightness,battery_current,ram"))
        val none = renderer(WidgetKind.CLOCK, 1009, 900, st, base.with(S.STATS to ""))
        val twelve = renderer(WidgetKind.CLOCK, 1009, 900, st, base.with(S.STATS to S.STATS.choices.take(12).joinToString(",") { it.value }))
        assertEquals(280f + 9f, six.designSize().second, 0.5f) // the preset's clock panel: 280 and the border
        assertTrue(three.designSize().second < six.designSize().second)
        assertTrue(none.designSize().second < three.designSize().second)
        assertTrue(twelve.designSize().second > six.designSize().second)
        assertNull(none.layer(Slot.STATS))
        assertNotNull(three.layer(Slot.STATS))
    }

    @Test
    fun panelsCanBeReorderedAndSwitchedOff() {
        val st = state(true, true)
        val scene = renderer(WidgetKind.CENTRAL, 1009, 1848, st, base.with(S.PANELS to "music,clock")).scene()
        assertTrue(scene.layer(Slot.MUSIC)!!.y < scene.layer(Slot.CLOCK)!!.y)
        assertNull(scene.layer(Slot.DATE))
        assertNull(scene.layer(Slot.WEATHER))
        // without the weather the buttons get a row of their own, below everything
        assertTrue(scene.layer(Slot.EXTRA)!!.y > scene.layer(Slot.CLOCK)!!.y)
        val off = renderer(WidgetKind.CENTRAL, 1009, 1848, st, base.with(S.BUTTONS to "")).scene()
        assertNull(off.layer(Slot.EXTRA))
        // the weather panel then takes the full width
        assertEquals(off.layer(Slot.CLOCK)!!.bitmap.width, off.layer(Slot.WEATHER)!!.bitmap.width)
    }

    @Test
    fun presetLayoutIsKept() {
        val r = renderer(WidgetKind.CENTRAL, 1009, 1848, state(true, true))
        val (w, h) = r.designSize()
        // 419 + 14 + 119 wide; 289 + 119 + 349 + 309 high and three gaps of 12
        assertEquals(552f, w, 0.01f)
        assertEquals(1102f, h, 0.6f)
    }

    @Test
    fun tapsFollowTheSettings() {
        val st = state(true, true)
        val scene = renderer(WidgetKind.CENTRAL, 1009, 1848, st, base.with(S.TAP_CLOCK to "none", S.TAP_DATE to "settings")).scene()
        assertNull(scene.spot("Clock"))
        val date = scene.spot("Date")!!.tap as Tap.Open
        assertEquals(MainActivity::class.java.name, date.intent.component?.className)
        assertTrue(scene.hotspots.size <= 16)
        assertNotNull(scene.spot(context.getString(R.string.cd_play_pause)))
    }

    @Test
    fun layoutAppliesAsRemoteViews() {
        val cfg = base
        val scene = renderer(WidgetKind.CENTRAL, 1009, 1848, state(true, true), cfg).scene()
        val v = Widgets.full(context, scene, cfg).apply(context, FrameLayout(context))
        v.measure(View.MeasureSpec.makeMeasureSpec(1009, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1848, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 1009, 1848)
        val stage = v.findViewById<View>(R.id.stage)
        assertEquals(scene.width, stage.width)
        assertEquals(scene.height, stage.height)
        for (l in scene.layers) {
            val iv = v.findViewById<ImageView>(l.slot.id)
            assertEquals(View.VISIBLE, iv.visibility)
            assertEquals("${l.slot} left", l.x, iv.left)
            assertEquals("${l.slot} top", l.y, iv.top)
            assertEquals(l.bitmap.width, iv.width)
        }
        val first = scene.hotspots.first()
        val hot = v.findViewById<View>(R.id.hot_0)
        assertEquals(first.x, hot.left)
        assertEquals(first.label, hot.contentDescription.toString())
        assertTrue(hot.hasOnClickListeners())
        assertEquals(View.GONE, v.findViewById<View>(R.id.hot_15).visibility)
    }

    @Test
    fun musicPanelAsksForAccessWhenMissing() {
        val input = RenderInput(WidgetKind.MUSIC, 1009f, 640f, base, state(false, false), weather, "", mediaAccess = false, now = now)
        val tap = WidgetRenderer(context, input).scene().spot("Music")!!.tap as Tap.Open
        assertEquals("permissions", tap.intent.getStringExtra(MainActivity.EXTRA_PAGE))
    }

    @Test
    @RConfig(sdk = [31], qualifiers = "w411dp-h891dp-xxhdpi")
    fun rendersOnMinSdk() {
        val scene = render("central_api31", WidgetKind.CENTRAL, 1009, 1848, state(playing = true, alarm = true))
        assertEquals(9, scene.layers.size)
    }
}
