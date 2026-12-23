package red.elevated.widgetcentral

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config as RConfig

@RunWith(RobolectricTestRunner::class)
@RConfig(sdk = [34])
class SettingsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = Prefs(context)

    @Test
    fun everySettingHasAUniqueKeyAndAValidDefault() {
        assertEquals(S.ALL.size, S.ALL.map { it.key }.toSet().size)
        for (s in S.ALL) {
            assertTrue("${s.key} has a title", s.title.isNotBlank())
            assertTrue("default of ${s.key} is accepted", prefs.set(s, s.default))
            assertEquals(s.default, prefs.value(s))
            s.needs?.let { assertTrue("${s.key} depends on a setting that exists", S.setting(it.first) != null) }
        }
        prefs.sp.edit().clear().commit()
    }

    @Test
    fun whatATapOpensIsOnThePageOfItsPanelToo() {
        val taps = S.ALL.filter { it.type == Setting.Type.ACTION }
        assertEquals(listOf(S.TAP_CLOCK, S.TAP_DATE, S.TAP_ALARM, S.TAP_MUSIC, S.TAP_WEATHER), taps)
        assertEquals(listOf(Cat.CLOCK, Cat.DATE, Cat.DATE, Cat.MUSIC, Cat.WEATHER), taps.map { it.also })
        for (t in taps) {
            assertEquals(Cat.TAPS, t.cat)
            assertTrue("${t.key} names its default", t.unset.isNotBlank())
        }
        // On the page of a panel the tap comes first, except for music, where the preferred player does.
        fun page(cat: Cat) = S.ALL.filter { it.cat == cat || it.also == cat }
        assertEquals(S.TAP_CLOCK, page(Cat.CLOCK).first())
        assertEquals(listOf(S.TAP_DATE, S.TAP_ALARM), page(Cat.DATE).take(2))
        assertEquals(listOf(S.MEDIA_APPS, S.TAP_MUSIC), page(Cat.MUSIC).take(2))
        assertEquals(S.TAP_WEATHER, page(Cat.WEATHER).first())
        // Every row of such a page is under a heading, so nothing reads as part of "Tap".
        for (cat in listOf(Cat.CLOCK, Cat.DATE, Cat.MUSIC, Cat.WEATHER)) {
            for (s in page(cat)) assertTrue("${s.key} is under a heading", s.section.isNotBlank())
        }
    }

    @Test
    fun thePreferredPlayersAloneDecideWhatIsShown() {
        assertFalse(MediaReader.onlySelected(prefs.config()))
        assertTrue(prefs.set(S.MEDIA_APPS, "com.maxmpz.audioplayer"))
        assertTrue(MediaReader.onlySelected(prefs.config()))
        assertTrue(prefs.set(S.MEDIA_APPS, ""))
        assertFalse(MediaReader.onlySelected(prefs.config()))
        prefs.sp.edit().clear().commit()
    }

    @Test
    fun playersOfAnOlderVersionCountOnlyIfTheyWereSwitchedOn() {
        // 0.0.1: a list of players and a separate choice that switched it on.
        prefs.sp.edit().putString("media_source", "any").putString("media_apps", "com.maxmpz.audioplayer").commit()
        assertEquals(emptyList<String>(), Prefs(context).config().list(S.MEDIA_APPS))
        assertFalse(prefs.sp.contains("media_source"))
        prefs.sp.edit().putString("media_source", "selected").putString("media_apps", "com.maxmpz.audioplayer").commit()
        assertEquals(listOf("com.maxmpz.audioplayer"), Prefs(context).config().list(S.MEDIA_APPS))
        assertFalse(prefs.sp.contains("media_source"))
        // The same for settings copied out of 0.0.1 and pasted here.
        val off = """{"app":"widget-central","version":1,"settings":{"media_apps":"com.maxmpz.audioplayer"}}"""
        val on = """{"app":"widget-central","version":1,"settings":{"media_source":"selected","media_apps":"com.maxmpz.audioplayer"}}"""
        assertEquals(0, prefs.import(off))
        assertEquals(emptyList<String>(), prefs.config().list(S.MEDIA_APPS))
        assertEquals(1, prefs.import(on))
        assertEquals(listOf("com.maxmpz.audioplayer"), prefs.config().list(S.MEDIA_APPS))
        prefs.sp.edit().clear().commit()
    }

    @Test
    fun invalidValuesAreRefused() {
        assertFalse(prefs.set(S.RADIUS, 500))
        assertFalse(prefs.set(S.BG_COLOR, "blue"))
        assertFalse(prefs.set(S.CLOCK_FORMAT, "13"))
        assertFalse(prefs.set(S.STATS, "brightness,nonsense"))
        assertFalse(prefs.set(S.WX_ITEMS, "rain,cloud,humidity,wind,gusts,direction,pressure")) // seven of six
        assertFalse(prefs.set(S.TAP_CLOCK, "app:"))
        assertFalse(prefs.set(S.DATE_CUSTOM, "'unclosed"))
        assertTrue(prefs.set(S.TAP_CLOCK, "app:com.maxmpz.audioplayer"))
        assertTrue(prefs.set(S.STATS, "ram, brightness"))
        assertEquals(listOf("ram", "brightness"), prefs.config().list(S.STATS))
        prefs.sp.edit().clear().commit()
    }

    @Test
    fun exportAndImportRoundTrip() {
        prefs.set(S.RADIUS, 0)
        prefs.set(S.MEDIA_APPS, "com.maxmpz.audioplayer")
        prefs.set(S.PANELS_VISIBLE, false)
        val json = prefs.export()
        prefs.sp.edit().clear().commit()
        prefs.set(S.STROKE, 12) // not in the export: goes back to its default
        assertEquals(3, prefs.import(json))
        val cfg = prefs.config()
        assertEquals(0, cfg.int(S.RADIUS))
        assertEquals(listOf("com.maxmpz.audioplayer"), cfg.list(S.MEDIA_APPS))
        assertFalse(cfg.bool(S.PANELS_VISIBLE))
        assertEquals(6, cfg.int(S.STROKE))
        assertEquals(-1, prefs.import("not json"))
        prefs.sp.edit().clear().commit()
    }

    @Test
    fun chargeTimeIsNotTakenFromAnEstimateThatIsFarOff() {
        val sp = context.getSharedPreferences("battery_test", Context.MODE_PRIVATE)
        fun est(now: Long, level: Int, system: Long?, source: String = "auto", ua: Long? = 6_000_000, counter: Int? = null) =
            BatteryEstimator.secondsRemaining(sp, now, level, true, ua, counter, system, source)
        sp.edit().clear().commit()
        // Just plugged in at 40 %: nothing measured yet, so Android's number is all there is
        assertEquals(3000L, est(0, 40, 3000))
        // Ten minutes later at 60 %: 30 s per percent, 20 minutes to go. Android says 9 hours.
        assertEquals(1200L, est(600_000, 60, 9 * 3600L))
        // An estimate in the same range is believed
        assertEquals(1500L, est(600_000, 60, 1500))
        assertEquals(9 * 3600L, est(600_000, 60, 9 * 3600L, source = "system"))
        assertEquals(1200L, est(600_000, 60, 1500, source = "measured"))
        // Full is full
        assertEquals(0L, est(900_000, 100, 500))

        // Without a level change yet: charge counter over current (2000 mAh in at 50 %, 4 A)
        sp.edit().clear().commit()
        val byCounter = est(0, 50, null, ua = 4_000_000, counter = 2_000_000)!!
        assertTrue("about 35 minutes, was $byCounter s", byCounter in 1900..2200)
        // No current, no counter, no estimate: unknown
        sp.edit().clear().commit()
        assertNull(est(0, 50, null, ua = null))
        // Unplugging starts the measurement again
        sp.edit().clear().commit()
        assertNull(BatteryEstimator.secondsRemaining(sp, 0, 80, false, null, null, null, "auto"))
        assertEquals(8 * 3600L, BatteryEstimator.secondsRemaining(sp, 3_600_000, 70, false, null, null, null, "auto")!! + 3600)
    }
}
