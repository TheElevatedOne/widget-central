package red.elevated.widgetcentral

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.provider.AlarmClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class Panel { CLOCK, DATE, MUSIC, WEATHER, EXTRA }

/** The four weights the preset uses (JetBrains Mono files, or the same weights of a system font). */
enum class Font(val res: Int, val weight: Int) {
    EXTRALIGHT(R.font.jetbrains_mono_extralight, 200),
    MEDIUM(R.font.jetbrains_mono_medium, 500),
    BOLD(R.font.jetbrains_mono_bold, 700),
    EXTRABOLD(R.font.jetbrains_mono_extrabold, 800),
}

/**
 * The image layers of the widget layout. A panel is one picture; the parts of it that change often
 * (the clock digits, the status modules, the music position) are pictures of their own on top, so
 * that a tick of the clock sends two small digits and not the whole widget.
 */
enum class Slot(val id: Int) {
    CLOCK(R.id.l_clock), CLOCK_HM(R.id.l_clock_hm), CLOCK_SS(R.id.l_clock_ss), STATS(R.id.l_stats),
    DATE(R.id.l_date), MUSIC(R.id.l_music), PROGRESS(R.id.l_progress), WEATHER(R.id.l_weather), EXTRA(R.id.l_extra),
}

class RenderInput(
    val kind: WidgetKind,
    val widthPx: Float,
    val heightPx: Float,
    val cfg: Config,
    val state: DeviceState,
    val weather: WeatherNow?,
    val locationName: String,
    /** Notification access granted (needed to read media sessions). */
    val mediaAccess: Boolean = true,
    val now: Long = System.currentTimeMillis(),
)

/** A picture and where it goes, in pixels from the top left of the scene. */
class Layer(val slot: Slot, val x: Int, val y: Int, val bitmap: Bitmap)

/** What a tap does: open something, or send one of [ActionReceiver]'s actions. */
sealed class Tap {
    class Open(val code: Int, val intent: Intent) : Tap()
    class Send(val action: String) : Tap()
}

/** A tappable rectangle, in pixels from the top left of the scene. */
class Hotspot(val x: Int, val y: Int, val width: Int, val height: Int, val label: String, val tap: Tap)

/** A drawn widget: its size, its pictures and its tap areas. */
class Scene(val width: Int, val height: Int, val layers: List<Layer>, val hotspots: List<Hotspot>) {
    /** Everything in one bitmap of [w] x [h], centred (previews and tests). */
    fun toBitmap(w: Int, h: Int, backdrop: Int = Color.TRANSPARENT): Bitmap {
        val bmp = Bitmap.createBitmap(max(1, w), max(1, h), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (backdrop != Color.TRANSPARENT) c.drawColor(backdrop)
        val dx = (w - width) / 2f
        val dy = (h - height) / 2f
        for (l in layers) c.drawBitmap(l.bitmap, dx + l.x, dy + l.y, null)
        return bmp
    }
}

/**
 * Draws the widget. All sizes are in the units of the original Kustom preset and multiplied by [u]
 * so the whole layout fits the widget, like KWGT's scaling does.
 */
class WidgetRenderer(private val context: Context, private val input: RenderInput) {

    private val cfg = input.cfg
    private val state = input.state
    private val central = input.kind == WidgetKind.CENTRAL
    private val hidden = central && !cfg.bool(S.PANELS_VISIBLE)
    private val s = cfg.int(S.STROKE).toFloat()
    private val ins = 0.75f * s
    private val radius = cfg.int(S.RADIUS).toFloat()
    private val ls = cfg.int(S.LINE_SCALE) / 100f
    private val accent = cfg.accent
    private val textC = cfg.color(S.TEXT_COLOR)
    private val dimC = cfg.color(S.TEXT_DIM_COLOR)
    private val sepC = cfg.color(S.SEP_COLOR)

    private fun outer(units: Float) = units + 1.5f * s

    // ---- colours ---------------------------------------------------------------------------------

    private fun sat(level: Int) = KColor.sat(accent, level)
    private fun iconC(level: Int) = if (cfg.str(S.ICON_MODE) == "custom") cfg.color(S.ICON_COLOR) else sat(level)
    private val timeCustom = cfg.str(S.TIME_MODE) == "custom"
    private fun timeC(level: Int) = if (timeCustom) cfg.color(S.TIME_COLOR) else sat(level)
    private val timeSepC get() = if (timeCustom) dimC else sat(5)
    private fun borderC(lum: Int): Int {
        val base = if (cfg.str(S.BORDER_MODE) == "custom") cfg.color(S.BORDER_COLOR) else KColor.lum(sat(70), lum)
        return KColor.fade(base, cfg.int(S.BORDER_OPACITY) / 100f)
    }

    /** Fully round at the preset's radius, square at 0. */
    private fun round(r: Float) = min(r, radius * r / 25f)
    private fun pill(h: Float) = min(h / 2, radius)

    // ---- which panels ----------------------------------------------------------------------------

    private val panels: List<Panel> =
        if (!central) listOf(input.kind.panel!!)
        else cfg.list(S.PANELS).map { Panel.valueOf(it.uppercase()) }

    private val buttons: List<String> = if (central) cfg.list(S.BUTTONS) else emptyList()
    private val buttonsBeside = buttons.isNotEmpty() && cfg.str(S.BUTTONS_PLACE) == "weather" && Panel.WEATHER in panels
    private val buttonsRow = buttons.isNotEmpty() && !buttonsBeside

    private val clock by lazy { ClockPanel() }
    private val date by lazy { DatePanel() }
    private val music by lazy { MusicPanel() }
    private val weather by lazy { WeatherPanel() }
    private val extra by lazy { ExtraPanel() }

    /** A panel's place: [x], [y] of its outer edge and its inner size, in units. */
    private class Box(val panel: Panel, val w: Float, val h: Float) {
        var x = 0f
        var y = 0f
    }

    private val boxes = ArrayList<Box>()
    private var designW = 1f
    private var designH = 1f

    /** Pixels per preset unit. */
    var u: Float = 1f
        private set

    init {
        // Text is measured at 1 px per unit first (the layout does not depend on the scale).
        val rows = ArrayList<List<Box>>()
        for (p in panels) {
            when (p) {
                Panel.CLOCK -> rows += listOf(Box(p, clock.w, clock.h))
                Panel.DATE -> rows += listOf(Box(p, date.w, date.h))
                Panel.MUSIC -> rows += listOf(Box(p, music.w, music.h))
                Panel.WEATHER ->
                    if (buttonsBeside) rows += listOf(Box(p, weather.w, weather.h), Box(Panel.EXTRA, extra.w, extra.h))
                    else rows += listOf(Box(p, weather.w, weather.h))
                Panel.EXTRA -> Unit
            }
        }
        if (buttonsRow) rows += listOf(Box(Panel.EXTRA, extra.w, extra.h))
        val gap = if (central) cfg.int(S.GAP).toFloat() else 0f
        fun rowW(r: List<Box>) = r.sumOf { outer(it.w).toDouble() }.toFloat() + SIDE_GAP * (r.size - 1)
        designW = max(1f, rows.maxOfOrNull(::rowW) ?: 1f)
        var y = 0f
        for (r in rows) {
            var x = (designW - rowW(r)) / 2
            for (b in r) {
                b.x = x
                b.y = y
                x += outer(b.w) + SIDE_GAP
                boxes += b
            }
            y += r.maxOf { outer(it.h) } + gap
        }
        designH = max(1f, y - gap)
        u = max(0.05f, min(input.widthPx / designW, input.heightPx / designH) * cfg.int(S.FIT_MARGIN).coerceIn(50, 100) / 100f)
    }

    fun designSize(): Pair<Float, Float> = designW to designH

    private fun box(p: Panel) = boxes.firstOrNull { it.panel == p }

    // ---- text ------------------------------------------------------------------------------------

    private fun typeface(font: Font): Typeface = when (cfg.str(S.FONT)) {
        "system" -> Typeface.create(Typeface.DEFAULT, font.weight, false)
        "system_mono" -> Typeface.create(Typeface.MONOSPACE, font.weight, false)
        "serif" -> Typeface.create(Typeface.SERIF, font.weight, false)
        else -> Fonts.jetbrains(context, font)
    }

    private fun paint(font: Font, sizePx: Float, color: Int = Color.WHITE) =
        TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = typeface(font)
            textSize = max(1f, sizePx)
            this.color = color
        }

    /** Width of [text] in units. Text is measured at a large size, so the layout is the same at every scale. */
    private fun tw(text: CharSequence, size: Float, font: Font): Float =
        paint(font, MEASURE).measureText(text, 0, text.length) * size / MEASURE

    /** Line height in units (ascent to descent, like a TextView without font padding). */
    private fun th(size: Float, font: Font): Float = paint(font, MEASURE).fontMetrics.let { (it.descent - it.ascent) * size / MEASURE }

    private fun digitW(size: Float, font: Font) = ('0'..'9').maxOf { tw(it.toString(), size, font) }

    private fun format(pattern: String, time: Long = input.now, locale: Locale = Locale.getDefault()) =
        SimpleDateFormat(pattern, locale).format(Date(time))

    // ---- drawing ---------------------------------------------------------------------------------

    /** Draws in units, shifted by ([ox], [oy]) so the same code fills a panel or a cut-out of it. */
    private inner class G(val c: Canvas, private val ox: Float = 0f, private val oy: Float = 0f) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)

        private fun X(v: Float) = (v - ox) * u
        private fun Y(v: Float) = (v - oy) * u

        fun rrect(x: Float, y: Float, w: Float, h: Float, r: Float, color: Int) {
            if (w <= 0f || h <= 0f) return
            p.style = Paint.Style.FILL
            p.shader = null
            p.color = color
            c.drawRoundRect(X(x), Y(y), X(x + w), Y(y + h), max(0f, r) * u, max(0f, r) * u, p)
        }

        fun frame(x: Float, y: Float, w: Float, h: Float, r: Float, width: Float, color: Int) {
            if (width <= 0f) return
            p.style = Paint.Style.STROKE
            p.shader = null
            p.strokeWidth = width * u
            p.color = color
            c.drawRoundRect(X(x), Y(y), X(x + w), Y(y + h), max(0f, r) * u, max(0f, r) * u, p)
        }

        /** One line with its top left at ([x], [y]); ellipsized when wider than [maxW]. */
        fun text(str: CharSequence, x: Float, y: Float, size: Float, font: Font, color: Int, maxW: Float? = null) {
            val tp = paint(font, size * u, color)
            val shown = if (maxW != null) TextUtils.ellipsize(str, tp, maxW * u, TextUtils.TruncateAt.END) else str
            c.drawText(shown, 0, shown.length, X(x), Y(y) - tp.fontMetrics.ascent, tp)
        }

        /** [str] centred in a box of [w] starting at [x]. */
        fun textIn(str: CharSequence, x: Float, y: Float, w: Float, size: Float, font: Font, color: Int) =
            text(str, x + (w - tw(str, size, font)) / 2, y, size, font, color)

        fun block(layout: StaticLayout, x: Float, y: Float) {
            c.save()
            c.translate(X(x), Y(y))
            layout.draw(c)
            c.restore()
        }

        /** A drawable in a square box. */
        fun icon(res: Int, x: Float, y: Float, size: Float, color: Int?, dxPx: Int = 0, dyPx: Int = 0) {
            if (res == 0) return
            val d = context.getDrawable(res)?.mutate() ?: return
            val l = X(x).roundToInt() + dxPx
            val t = Y(y).roundToInt() + dyPx
            val px = max(1, (size * u).roundToInt())
            d.setBounds(l, t, l + px, t + px)
            if (color != null) d.setTint(color) else d.setTintList(null)
            d.draw(c)
        }

        /**
         * A drawable whose drawn shape (not its box) is centred on ([cx], [cy]). Icons are rarely
         * centred in their own box: a pencil sticks out to the top right, "next" leans right.
         * [shapeOf] is the icon whose shape decides, so that two states of one button (eye / crossed
         * eye) are drawn at the same place.
         */
        fun iconCentered(res: Int, cx: Float, cy: Float, size: Float, color: Int?, shapeOf: Int = res) {
            val px = max(1, (size * u).roundToInt())
            val (dx, dy) = Icons.offset(context, shapeOf, px)
            icon(res, cx - size / 2, cy - size / 2, size, color, dx, dy)
        }

        fun cover(src: Bitmap, x: Float, y: Float, size: Float, r: Float) {
            val px = size * u
            val scale = max(px / src.width, px / src.height)
            val m = Matrix().apply {
                setScale(scale, scale)
                postTranslate(X(x) + (px - src.width * scale) / 2, Y(y) + (px - src.height * scale) / 2)
            }
            p.style = Paint.Style.FILL
            p.shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(m) }
            p.isFilterBitmap = true
            p.color = Color.WHITE
            c.drawRoundRect(X(x), Y(y), X(x) + px, Y(y) + px, r * u, r * u, p)
            p.shader = null
        }

        /** The preset's Stroke and Background shapes: an outline with the translucent fill drawn over its inner half. */
        fun panel(w: Float, h: Float, lum: Int, fillRadius: Float = radius, fade: Float = 1f, x: Float = 0f, y: Float = 0f) {
            frame(x + s / 2, y + s / 2, w + s / 2, h + s / 2, radius, s, KColor.fade(borderC(lum), fade))
            rrect(x + ins, y + ins, w, h, fillRadius, KColor.fade(cfg.color(S.BG_COLOR), fade))
        }
    }

    private fun px(units: Float) = (units * u).roundToInt()

    private fun bitmap(w: Float, h: Float): Bitmap =
        Bitmap.createBitmap(max(1, ceil(w * u).toInt()), max(1, ceil(h * u).toInt()), Bitmap.Config.ARGB_8888)

    /** A whole panel as a layer. */
    private inline fun panelLayer(slot: Slot, p: Panel, draw: (G) -> Unit): Layer? {
        val b = box(p) ?: return null
        val bmp = bitmap(outer(b.w), outer(b.h))
        draw(G(Canvas(bmp)))
        return Layer(slot, px(b.x), px(b.y), bmp)
    }

    /** A cut-out of a panel ([r] in the panel's units) as a layer of its own. */
    private inline fun cutLayer(slot: Slot, p: Panel, r: RectF, draw: (G) -> Unit): Layer? {
        val b = box(p) ?: return null
        if (r.width() <= 0f || r.height() <= 0f) return null
        val bmp = bitmap(r.width(), r.height())
        draw(G(Canvas(bmp), r.left, r.top))
        return Layer(slot, px(b.x) + px(r.left), px(b.y) + px(r.top), bmp)
    }

    private fun hot(p: Panel, x: Float, y: Float, w: Float, h: Float, label: String, tap: Tap?): Hotspot? {
        val b = box(p) ?: return null
        return Hotspot(px(b.x) + px(x), px(b.y) + px(y), max(1, px(w)), max(1, px(h)), label, tap ?: return null)
    }

    // ---- result ----------------------------------------------------------------------------------

    /** One layer, or null when the widget does not have it (panel switched off or hidden). */
    fun layer(slot: Slot): Layer? {
        if (hidden && slot != Slot.EXTRA) return null
        return when (slot) {
            Slot.CLOCK -> panelLayer(slot, Panel.CLOCK) { clock.base(it) }
            Slot.CLOCK_HM -> cutLayer(slot, Panel.CLOCK, clock.hmRect) { clock.hm(it) }
            Slot.CLOCK_SS -> if (clock.seconds) cutLayer(slot, Panel.CLOCK, clock.ssRect) { clock.ss(it) } else null
            Slot.STATS -> cutLayer(slot, Panel.CLOCK, clock.statsRect) { clock.stats(it) }
            Slot.DATE -> panelLayer(slot, Panel.DATE) { date.draw(it) }
            Slot.MUSIC -> panelLayer(slot, Panel.MUSIC) { music.base(it) }
            Slot.PROGRESS -> if (music.progress) cutLayer(slot, Panel.MUSIC, music.progressRect) { music.progress(it) } else null
            Slot.WEATHER -> panelLayer(slot, Panel.WEATHER) { weather.draw(it) }
            Slot.EXTRA -> panelLayer(slot, Panel.EXTRA) { extra.draw(it) }
        }
    }

    fun layers(vararg slots: Slot): List<Layer> = slots.mapNotNull { runCatching { layer(it) }.getOrNull() }

    /** The whole widget. */
    fun scene(): Scene {
        val layers = Slot.entries.mapNotNull(::layer)
        val spots = ArrayList<Hotspot?>()
        if (!hidden) {
            if (box(Panel.CLOCK) != null) spots += clock.hotspots()
            if (box(Panel.DATE) != null) spots += date.hotspots()
            if (box(Panel.MUSIC) != null) spots += music.hotspots()
            if (box(Panel.WEATHER) != null) spots += weather.hotspots()
        }
        if (box(Panel.EXTRA) != null) spots += extra.hotspots()
        return Scene(max(1, ceil(designW * u).toInt()), max(1, ceil(designH * u).toInt()), layers, spots.filterNotNull())
    }

    /** What changes with the clock: the hour and minute digits, the seconds, and which layout that needs. */
    fun timeKey(): List<Any?> = listOf(format("yyMMdd"), clock.hourText.length)

    // ---- taps ------------------------------------------------------------------------------------

    private fun open(code: Int, setting: Setting, default: () -> Intent?): Tap? {
        val action = cfg.str(setting)
        val intent = when {
            action == "none" -> return null
            action == "settings" -> Intents.settings(context)
            action.startsWith("app:") -> context.packageManager.getLaunchIntentForPackage(action.substring(4)) ?: default()
            else -> default()
        } ?: return null
        return Tap.Open(code, intent)
    }

    // ---- Clock -----------------------------------------------------------------------------------

    private inner class ClockPanel {
        val w = PANEL_W
        val seconds = cfg.bool(S.CLOCK_SECONDS)
        private val font = Font.EXTRABOLD
        val hourText: String = format((if (cfg.is24h) "H" else "h").let { if (cfg.bool(S.CLOCK_LEADING_ZERO)) it + it else it })

        private var ct = cfg.int(S.CLOCK_SIZE).toFloat()
        private var seg = 0f
        private var colon = 0f
        private var ov = 0f
        private var hhW = 0f
        private var rowW = 0f

        private fun measure() {
            val d = digitW(ct, font)
            seg = 2 * d
            colon = tw(":", ct, font)
            // The preset's -10 margin between the parts at size 100. It closes the wide gap a
            // monospace colon leaves; a narrow colon of another font gets none of it.
            ov = min(0.1f * ct, (colon - 0.3f * ct) / 2).coerceAtLeast(0f)
            hhW = hourText.length * d
            rowW = hhW + (colon - ov) + (seg - ov) + if (seconds) (colon - ov) + (seg - ov) else 0f
        }

        init {
            measure()
            if (rowW > w - 30f) {
                ct *= (w - 30f) / rowW
                measure()
            }
        }

        private val rowH = th(ct, font)
        private val rowX = ins + (w - rowW) / 2
        private val rowY = ins + 16f
        private val c1X = rowX + hhW - ov
        private val mmX = c1X + colon - ov
        private val c2X = mmX + seg - ov
        private val ssX = c2X + colon - ov

        // Status modules: a grid of three columns. Every column is as wide as its widest module, the
        // icons of a column stand under each other, and the columns are spread over the width of the
        // line above them, so the grid and the line end at the same places.
        private val cells: List<Cell> = cfg.list(S.STATS).mapNotNull(::module)
        private var st = cfg.int(S.STAT_SIZE).toFloat()
        private val k get() = st / 35f
        private val statRows: List<List<Cell>> = cells.chunked(3)
        private val cols = min(3, cells.size)
        private fun contentW(c: Cell) = st + c.iconPad * k + tw(c.text, st, Font.MEDIUM)
        private fun colW(i: Int) = statRows.maxOf { r -> r.getOrNull(i)?.let(::contentW) ?: 0f }
        private fun colsW() = (0 until cols).sumOf { colW(it).toDouble() }.toFloat()
        private fun naturalW() = colsW() + 24f * k * (cols - 1)

        init {
            if (cols > 0 && naturalW() > w - 30f) st *= (w - 30f) / naturalW()
        }

        /** Width of the grid, and of the line above it. One column stands in the middle on its own. */
        private val gridW = if (cols <= 1) naturalW() else max(naturalW(), 399f)
        private val colGap = if (cols <= 1) 0f else (gridW - colsW()) / (cols - 1)
        private val sepW = max(399f, gridW)

        private val cellH = st + 10f * k
        private val sepH = 8f * ls
        private val sepY = rowY + rowH
        private val statsY = sepY + sepH + 13f
        private val statsH = if (statRows.isEmpty()) 0f else statRows.size * cellH + (statRows.size - 1) * 5f

        val h = 16f + rowH + (if (statRows.isEmpty()) 0f else sepH + 13f + statsH) + 16f

        val hmRect = RectF(rowX, rowY, if (seconds) c2X + colon else mmX + seg, rowY + rowH)
        val ssRect = RectF(ssX, rowY, ssX + seg, rowY + rowH)
        val statsRect = RectF(ins, statsY, ins + w, statsY + statsH)

        fun base(g: G) {
            // Only the clock's fill has the radius `r_radius - r_stroke` in the preset.
            g.panel(w, h, 80, fillRadius = radius - s)
            if (statRows.isNotEmpty()) g.rrect(ins + (w - sepW) / 2, sepY, sepW, sepH, pill(sepH), sepC)
        }

        fun hm(g: G) {
            g.textIn(hourText, rowX, rowY, hhW, ct, font, timeC(70))
            g.text(":", c1X, rowY, ct, font, timeSepC)
            g.textIn(format("mm"), mmX, rowY, seg, ct, font, timeC(50))
            if (seconds) g.text(":", c2X, rowY, ct, font, timeSepC)
        }

        fun ss(g: G) = g.textIn(format("ss"), ssX, rowY, seg, ct, font, timeC(30))

        fun stats(g: G) {
            val lineH = th(st, Font.MEDIUM)
            var y = statsY
            for (r in statRows) {
                var x = ins + (w - gridW) / 2
                for ((i, c) in r.withIndex()) {
                    g.icon(c.icon, x, y + (cellH - st) / 2, st, iconC(70))
                    g.text(c.text, x + st + c.iconPad * k, y + (cellH - lineH) / 2, st, Font.MEDIUM, c.color)
                    x += colW(i) + colGap
                }
                y += cellH + 5f
            }
        }

        fun hotspots() = listOf(
            hot(Panel.CLOCK, 0f, 0f, outer(w), outer(h), "Clock", open(1, S.TAP_CLOCK) { Intents.clock(context) }),
        )
    }

    private class Cell(val icon: Int, val text: String, val color: Int, val iconPad: Float)

    private fun module(id: String): Cell? {
        val st = state
        val b = st.battery
        return when (id) {
            "brightness" -> Cell(Formulas.brightnessIcon(st.brightnessRaw, st.brightnessAuto), "${Formulas.brightnessPercent(st.brightnessRaw)}%", textC, 5f)
            "uptime" -> Cell(R.drawable.ic_clock_uptime_1, Formulas.uptime(st.uptimeSeconds), textC, 5f)
            "battery_time" -> {
                val color = if (!cfg.bool(S.BATTERY_COLORS)) textC else when (Formulas.batteryTextColor(b.charging, b.watts, cfg.int(S.FAST_WATTS))) {
                    Formulas.BatteryTextColor.DISCHARGING -> 0xFFFF6363.toInt()
                    Formulas.BatteryTextColor.FAST -> 0xFF67FF63.toInt()
                    Formulas.BatteryTextColor.NORMAL -> textC
                }
                // A full battery on the charger has nothing left to count down.
                val text = if (b.charging && b.level >= 100) "Full" else Formulas.batteryTime(b.seconds)
                Cell(Formulas.batteryIcon(b.level, b.charging), text, color, 3f)
            }
            "volume" -> Cell(Formulas.volumeIcon(st.mediaVolume), "${st.mediaVolume}%", textC, 8f)
            "ring" -> Cell(Formulas.ringerIcon(st.ringer), "${st.ringVolume}%", textC, 8f)
            "alarm_vol" -> Cell(Formulas.alarmVolumeIcon(st.alarmVolume), "${st.alarmVolume}%", textC, 8f)
            "battery_level" -> Cell(Formulas.batteryIcon(b.level, b.charging), "${b.level}%", textC, 3f)
            "battery_current" -> Cell(R.drawable.ic_stat_bolt, Formulas.current(b.milliAmps), textC, 3f)
            "battery_power" -> Cell(R.drawable.ic_stat_power, Formulas.power(b.watts), textC, 3f)
            "battery_temp" -> Cell(R.drawable.ic_stat_temp, Formulas.temperature(b.tenthsCelsius, cfg.str(S.WX_TEMP_UNIT) == "f"), textC, 3f)
            "battery_voltage" -> Cell(R.drawable.ic_stat_voltage, Formulas.voltage(b.milliVolts), textC, 5f)
            "notif_vol" -> Cell(R.drawable.ic_stat_bell, "${st.notifVolume}%", textC, 8f)
            "call_vol" -> Cell(R.drawable.ic_stat_call, "${st.callVolume}%", textC, 8f)
            "ram" -> Cell(R.drawable.ic_stat_ram, "${st.ramUsedPercent}%", textC, 8f)
            "storage" -> Cell(R.drawable.ic_stat_storage, Formulas.storage(st.storageFreeBytes), textC, 8f)
            "network" -> Cell(R.drawable.ic_stat_network, st.network, textC, 8f)
            "alarm_in" -> Cell(R.drawable.ic_clock_alarm, st.nextAlarm?.let { Formulas.until(it - input.now) } ?: "--", textC, 8f)
            else -> null
        }
    }

    // ---- Date / Alarm ----------------------------------------------------------------------------

    private inner class DatePanel {
        private val font = Font.BOLD
        private val alarm: Long? = state.nextAlarm?.takeIf { cfg.bool(S.SHOW_ALARM) }

        /** The date in pieces: a text and the accent shade of its part (null for the characters between). */
        private val tokens: List<Pair<String, Int?>> = run {
            val pattern = cfg.str(S.DATE_FORMAT).let { if (it == "custom") cfg.str(S.DATE_CUSTOM) else it }
            val out = ArrayList<Pair<String, Int?>>()
            var i = 0
            while (i < pattern.length) {
                val ch = pattern[i]
                var j = i
                if (ch.isLetter()) {
                    while (j < pattern.length && pattern[j] == ch) j++
                    val shade = when (ch) {
                        'y', 'Y' -> 30
                        'd', 'D' -> 70
                        else -> 50
                    }
                    out += (runCatching { format(pattern.substring(i, j)) }.getOrDefault("?")) to shade
                } else {
                    while (j < pattern.length && !pattern[j].isLetter()) j++
                    out += pattern.substring(i, j) to null
                }
                i = j
            }
            out
        }

        private val alarmTime = alarm?.let { format(if (cfg.is24h) "HH:mm" else "hh:mm", it) }
        private val ampm = alarm?.takeIf { !cfg.is24h }?.let { format("a", it, Locale.US) }

        private var dt = cfg.int(S.DATE_SIZE).toFloat()
        private val k get() = dt / 45f
        private fun dateW() = tokens.sumOf { tw(it.first, dt, font).toDouble() }.toFloat()
        private fun dividerW() = 10f * k + 6f * ls + 10f * k
        private fun alarmW() = if (alarmTime == null) 0f else dt + 5f * k + tw(alarmTime, dt, font) + (ampm?.let { 10f * k + tw(it, dt, font) } ?: 0f)
        private fun contentW() = dateW() + if (alarmTime == null) 0f else dividerW() + alarmW()

        init {
            val c = contentW()
            if (c > PANEL_W - 30f) dt *= (PANEL_W - 30f) / c
        }

        val w = if (alarmTime != null || cfg.bool(S.DATE_WIDE)) PANEL_W else min(PANEL_W, max(280f, contentW() + 40f))
        private val lineH = th(dt, font)
        val h = max(110f, lineH + 50f)
        private val x0 = ins + (w - contentW()) / 2
        private val y0 = ins + (h - lineH) / 2

        private fun alarmColor(): Int {
            val urgency = if (!cfg.bool(S.ALARM_COLORS) || alarm == null) Formulas.AlarmUrgency.RESTED
            else Formulas.alarmUrgency(alarm - input.now, cfg.int(S.ALARM_HOURS_OK), cfg.int(S.ALARM_HOURS_SHORT))
            return when (urgency) {
                Formulas.AlarmUrgency.RESTED -> timeC(75)
                Formulas.AlarmUrgency.SHORT -> KColor.sat(KColor.mix(0xFFFF6000.toInt(), accent, 40), 75)
                Formulas.AlarmUrgency.VERY_SHORT -> KColor.sat(KColor.mix(0xFFFF0000.toInt(), accent, 40), 75)
            }
        }

        /** Changes with the hour, so it is part of what decides a full redraw. */
        fun urgencyKey(): Any = alarmColor()

        fun draw(g: G) {
            g.panel(w, h, 73)
            var x = x0
            for ((text, shade) in tokens) {
                g.text(text, x, y0, dt, font, if (shade == null) timeSepC else timeC(shade))
                x += tw(text, dt, font)
            }
            if (alarmTime == null) return
            val divH = 60f * k
            g.rrect(x + 10f * k, ins + (h - divH) / 2, 6f * ls, divH, pill(6f * ls), sepC)
            x += dividerW()
            val color = alarmColor()
            g.icon(R.drawable.ic_clock_alarm, x, ins + (h - dt) / 2, dt, color)
            x += dt + 5f * k
            g.text(alarmTime, x, y0, dt, font, color)
            if (ampm != null) g.text(ampm, x + tw(alarmTime, dt, font) + 10f * k, y0, dt, font, color)
        }

        fun hotspots(): List<Hotspot?> {
            val full = outer(w)
            if (alarmTime == null) return listOf(hot(Panel.DATE, 0f, 0f, full, outer(h), "Date", open(2, S.TAP_DATE) { Intents.calendar(context) }))
            val split = x0 + dateW() + dividerW() / 2
            return listOf(
                hot(Panel.DATE, 0f, 0f, split, outer(h), "Date", open(2, S.TAP_DATE) { Intents.calendar(context) }),
                hot(Panel.DATE, split, 0f, full - split, outer(h), "Next alarm $alarmTime", open(3, S.TAP_ALARM) { Intents.clock(context) }),
            )
        }
    }

    // ---- Music -----------------------------------------------------------------------------------

    private inner class MusicPanel {
        val w = PANEL_W
        private val m = state.media
        val progress = cfg.bool(S.MUSIC_PROGRESS)
        private val controls = cfg.bool(S.MUSIC_CONTROLS)

        private val stoppedTitle = context.getString(if (input.mediaAccess) R.string.no_music else R.string.no_music_access)
        // Stopped: the artist line holds the two-line hint (preset version 17) and there is no album.
        private val title = if (m.stopped) stoppedTitle else m.title
        private val artist = if (m.stopped) (if (input.mediaAccess) context.getString(R.string.no_music_hint) else "") else m.artist
        private val album = if (m.stopped || !cfg.bool(S.MUSIC_ALBUM)) "" else m.album
        private val albumC = KColor.mix(textC, dimC, 55)

        private val ART = 188f
        private val INFO_W = 305f

        /** Laid out at a fixed size and scaled when drawn, so the line breaks do not depend on the widget size. */
        private fun layout(text: String, size: Float, font: Font, color: Int): StaticLayout? {
            if (text.isEmpty()) return null
            val p = paint(font, size * u, color)
            return StaticLayout.Builder.obtain(text, 0, text.length, p, max(1, (INFO_W * u).toInt()))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .setMaxLines(2)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build()
        }

        private fun lines(text: String, size: Float, font: Font): Int {
            if (text.isEmpty()) return 0
            val p = paint(font, MEASURE)
            val l = StaticLayout.Builder.obtain(text, 0, text.length, p, (INFO_W * MEASURE / size).toInt()).setIncludePad(false).build()
            return min(2, l.lineCount)
        }

        private val titleH = lines(title, 25f, Font.EXTRABOLD) * th(25f, Font.EXTRABOLD)
        private val artistH = lines(artist, 20f, Font.MEDIUM) * th(20f, Font.MEDIUM)
        private val albumH = lines(album, 20f, Font.EXTRALIGHT) * th(20f, Font.EXTRALIGHT)
        private val infoH = titleH + artistH + albumH
        private val topH = max(ART, infoH)

        private val topY = ins + 20f
        private val topX = ins + (w - (ART + 20f + INFO_W)) / 2

        private val barH = 9.5f * ls
        private val long = !m.stopped && m.lengthMs >= 3_600_000
        private val pillW = if (long) 110f else 80f
        private val barW = if (long) 250f else 306f
        private val progH = max(30f, barH + 30f)
        private val progY = topY + topH + 8f
        private val progW = pillW + 10f + barW + 10f + pillW
        private val progX = ins + (w - progW) / 2

        private val ctrlY = (if (progress) progY + progH else topY + topH + 4f) + 4f
        private val ctrlX = ins + (w - 260f) / 2

        val h = when {
            controls -> ctrlY + 70f + 10.5f - ins
            progress -> progY + progH + 16f - ins
            else -> 20f + topH + 20f
        }

        val progressRect = RectF(progX, progY, progX + progW, progY + progH)

        fun base(g: G) {
            g.panel(w, h, 68)
            // Cover: 188 frame (accent lum 50), 180 inner (lum 30) with the note icon, the cover on top.
            val artY = topY + (topH - ART) / 2
            g.rrect(topX, artY, ART, ART, round(24f), KColor.lum(accent, 50))
            g.rrect(topX + 4f, artY + 4f, 180f, 180f, round(20f), KColor.lum(accent, 30))
            val art = m.art?.takeIf { !m.stopped }
            if (art != null) g.cover(art, topX + 4f, artY + 4f, 180f, round(20f))
            else g.iconCentered(R.drawable.ic_music_note, topX + ART / 2, artY + ART / 2, 115f, KColor.lum(accent, 70))

            val infoX = topX + ART + 20f
            var y = topY + (topH - infoH) / 2
            layout(title, 25f, Font.EXTRABOLD, textC)?.let { g.block(it, infoX, y) }
            y += titleH
            layout(artist, 20f, Font.MEDIUM, textC)?.let { g.block(it, infoX, y) }
            y += artistH
            layout(album, 20f, Font.EXTRALIGHT, albumC)?.let { g.block(it, infoX, y) }

            if (controls) {
                val custom = cfg.str(S.CONTROLS_MODE) == "custom"
                val small = if (custom) cfg.color(S.CONTROLS_COLOR) else KColor.lum(KColor.sat(accent, 5), 30)
                val big = if (custom) cfg.color(S.CONTROLS_COLOR) else KColor.lum(KColor.sat(accent, 5), 50)
                val cy = ctrlY + 35f
                g.rrect(ctrlX, cy - 27.5f, 55f, 55f, min(27.5f, radius), small)
                g.iconCentered(R.drawable.ic_media_previous, ctrlX + 27.5f, cy, 45f, textC)
                g.rrect(ctrlX + 95f, cy - 35f, 70f, 70f, min(35f, radius), big)
                val playing = m.state == MediaState.State.PLAYING
                g.iconCentered(if (playing) R.drawable.ic_media_pause else R.drawable.ic_media_play, ctrlX + 130f, cy, 60f, textC)
                g.rrect(ctrlX + 205f, cy - 27.5f, 55f, 55f, min(27.5f, radius), small)
                g.iconCentered(R.drawable.ic_media_next, ctrlX + 232.5f, cy, 45f, textC)
            }
        }

        /** Position, bar and length: redrawn every second while something plays. */
        fun progress(g: G) {
            val cy = progY + progH / 2
            val lineH = th(20f, Font.BOLD)
            g.rrect(progX, cy - 15f, pillW, 30f, pill(30f), sepC)
            g.textIn(Formulas.mediaTime(m.positionMs, m.lengthMs, m.stopped), progX, cy - lineH / 2, pillW, 20f, Font.BOLD, textC)
            val lenX = progX + progW - pillW
            g.rrect(lenX, cy - 15f, pillW, 30f, pill(30f), sepC)
            g.textIn(Formulas.mediaTime(m.lengthMs, m.lengthMs, m.stopped), lenX, cy - lineH / 2, pillW, 20f, Font.BOLD, textC)
            if (barH <= 0f) return
            val barX = progX + pillW + 10f
            g.rrect(barX, cy - barH / 2, barW, barH, pill(barH), sepC)
            val part = if (m.lengthMs > 0) (m.positionMs.toFloat() / m.lengthMs).coerceIn(0f, 1f) else 0f
            // The preset's line has round caps, so at 0 it still shows a dot as wide as the bar is high.
            val color = if (cfg.str(S.PROGRESS_MODE) == "custom") cfg.color(S.PROGRESS_COLOR) else sat(70)
            g.rrect(barX, cy - barH / 2, max(barH, barW * part), barH, pill(barH), color)
        }

        fun hotspots(): List<Hotspot?> {
            // Without notification access no media session is visible: point the user to the access page.
            val panelTap = if (!input.mediaAccess) Tap.Open(4, Intents.settings(context, "permissions"))
            else open(4, S.TAP_MUSIC) { Intents.musicPlayer(context, m.packageName, cfg) }
            val out = arrayListOf(hot(Panel.MUSIC, 0f, 0f, outer(w), outer(h), "Music", panelTap))
            if (controls) {
                val y = ctrlY - 5f
                out += hot(Panel.MUSIC, ctrlX - 20f, y, 95f, 80f, context.getString(R.string.cd_previous), Tap.Send(ActionReceiver.ACTION_PREVIOUS))
                out += hot(Panel.MUSIC, ctrlX + 80f, y, 100f, 80f, context.getString(R.string.cd_play_pause), Tap.Send(ActionReceiver.ACTION_PLAY_PAUSE))
                out += hot(Panel.MUSIC, ctrlX + 185f, y, 95f, 80f, context.getString(R.string.cd_next), Tap.Send(ActionReceiver.ACTION_NEXT))
            }
            return out
        }
    }

    // ---- Weather ---------------------------------------------------------------------------------

    private class Wx(val icon: Int, val text: String, val small: String = "")

    private inner class WeatherPanel {
        private val wx = input.weather
        val w = if (central && !buttonsBeside) PANEL_W else 410f

        private val items: List<Wx> = cfg.list(S.WX_ITEMS).mapNotNull { id ->
            when (id) {
                "rain" -> Wx(R.drawable.ic_weather_stat_rain, wx?.let { "${it.precipitation} ${it.rainUnit}" } ?: "--")
                "cloud" -> Wx(R.drawable.ic_weather_stat_cloud, wx?.let { "${it.cloudCover}%" } ?: "--")
                "humidity" -> Wx(R.drawable.ic_weather_stat_humidity, wx?.let { "${it.humidity}%" } ?: "--")
                "wind" -> Wx(R.drawable.ic_weather_stat_wind, wx?.let { "${it.windSpeed} ${it.windUnit}" } ?: "--")
                "gusts" -> Wx(R.drawable.ic_weather_stat_gusts, wx?.let { "${it.gusts} ${it.windUnit}" } ?: "--")
                "direction" -> Wx(R.drawable.ic_weather_stat_winddir, wx?.let { Formulas.windDirection(it.windDirection) } ?: "--", wx?.let { "${it.windDirectionText}°" }.orEmpty())
                "pressure" -> Wx(R.drawable.ic_weather_stat_pressure, wx?.pressureText ?: "--")
                "uv" -> Wx(R.drawable.ic_weather_clear_day, wx?.uvText ?: "--")
                "visibility" -> Wx(R.drawable.ic_extra_hide, wx?.visibilityText ?: "--")
                "dewpoint" -> Wx(R.drawable.ic_stat_temp, wx?.dewPointText ?: "--")
                else -> null
            }
        }
        private val rows = (items.size + 1) / 2
        private val itemsH = if (rows == 0) 0f else rows * 35f + (rows - 1) * 15f
        private val ownH = 25f + th(25f, Font.EXTRABOLD) + th(50f, Font.EXTRABOLD) + (if (rows == 0) 0f else 10f + 5f * ls + 10f + itemsH) + 16f

        /** Beside the buttons both are as high as the higher of the two. */
        val h: Float get() = if (buttonsBeside) max(ownH, extra.neededH) else ownH

        fun draw(g: G) {
            g.panel(w, h, 65)
            val x0 = ins + 25f
            var y = ins + 25f
            val loc = input.locationName.ifEmpty { if (wx == null) context.getString(R.string.no_location) else "" }
            g.text(loc, x0, y, 25f, Font.EXTRABOLD, textC, w - 50f)
            y += th(25f, Font.EXTRABOLD)

            val mainH = th(50f, Font.EXTRABOLD)
            var x = x0
            val icon = wx?.let { Formulas.weatherIcon(it.code, it.isDay) } ?: 0
            if (icon != 0) {
                g.icon(icon, x, y + (mainH - 55f) / 2, 55f, iconC(70))
                x += 55f + 15f
            }
            val temp = wx?.tempText ?: "--°C"
            g.text(temp, x, y, 50f, Font.EXTRABOLD, textC)
            x += tw(temp, 50f, Font.EXTRABOLD) + 10f
            if (wx == null) {
                g.text(context.getString(R.string.no_weather), x, y + (mainH - th(25f, Font.BOLD)) / 2 + 1f, 25f, Font.BOLD, dimC)
            } else if (cfg.bool(S.WX_FEELS)) {
                g.text(wx.apparentText, x, y + (mainH - th(40f, Font.BOLD)) / 2 + 1f, 40f, Font.BOLD, dimC)
            }
            y += mainH
            if (rows == 0) return

            g.rrect(x0, y + 10f, w - 44f, 5f * ls, pill(5f * ls), sepC)
            y += 10f + 5f * ls + 10f
            val lineH = th(25f, Font.BOLD)
            fun rowW(i: Wx) = 35f + 10f + tw(i.text, 25f, Font.BOLD) + if (i.small.isEmpty()) 0f else 10f + tw(i.small, 20f, Font.MEDIUM)
            val col1 = items.take(rows)
            val col2 = items.drop(rows)
            val col2X = x0 + (col1.maxOfOrNull(::rowW) ?: 0f) + 20f
            for ((col, cx) in listOf(col1 to x0, col2 to col2X)) {
                var ry = y
                for (i in col) {
                    g.icon(i.icon, cx, ry, 35f, iconC(50))
                    val tx = cx + 45f
                    g.text(i.text, tx, ry + (35f - lineH) / 2, 25f, Font.BOLD, textC)
                    if (i.small.isNotEmpty()) {
                        g.text(i.small, tx + tw(i.text, 25f, Font.BOLD) + 10f, ry + (35f - th(20f, Font.MEDIUM)) / 2 + 1f, 20f, Font.MEDIUM, dimC)
                    }
                    ry += 50f
                }
            }
        }

        fun hotspots(): List<Hotspot?> {
            val tap = if (wx == null) Tap.Open(5, Intents.settings(context, "weather"))
            else open(5, S.TAP_WEATHER) { Intents.weatherApp(context) ?: Intents.settings(context, "weather") }
            return listOf(hot(Panel.WEATHER, 0f, 0f, outer(w), outer(h), "Weather", tap))
        }
    }

    // ---- Buttons ---------------------------------------------------------------------------------

    private inner class ExtraPanel {
        private val n = buttons.size
        private val column = buttonsBeside
        private val run = n * 80f + (n - 1) * 15f

        /** The height the column needs: three buttons give the preset's 300. */
        val neededH = run + 30f

        val w = if (column) 110f else PANEL_W
        val h: Float get() = if (column) max(neededH, weather.h) else 110f

        /** Where button [i] is, in the panel's units. The same whether the panels are hidden or not. */
        private fun rect(i: Int): RectF {
            if (column) {
                val top = ins + (h - run) / 2 + i * 95f
                return RectF(ins + 15f, top, ins + 95f, top + 80f)
            }
            // In a row they are spread over the width, with the same space between them and at the ends.
            val space = (w - n * 80f) / (n + 1)
            val left = ins + space + i * (80f + space)
            return RectF(left, ins + 15f, left + 80f, ins + 95f)
        }

        private val eye = buttons.indexOf("hide")

        fun draw(g: G) {
            val fade = if (hidden) cfg.int(S.HIDDEN_OPACITY) / 100f else 1f
            if (hidden) {
                // Only the eye is left, in a box of its own around the place it always has.
                if (eye < 0) return
                val r = rect(eye)
                g.panel(110f, 110f, 65, fade = fade, x = r.left - 15f - ins, y = r.top - 15f - ins)
            } else {
                g.panel(w, h, 65)
            }
            val bg = KColor.fade(cfg.color(S.BUTTON_BG), fade)
            val iconColor = KColor.fade(if (cfg.str(S.BUTTON_ICON_MODE) == "custom") cfg.color(S.BUTTON_ICON_COLOR) else sat(35), fade)
            for ((i, id) in buttons.withIndex()) {
                if (hidden && i != eye) continue
                val r = rect(i)
                g.rrect(r.left, r.top, 80f, 80f, round(25f), bg)
                when (id) {
                    "edit" -> g.iconCentered(R.drawable.ic_extra_edit, r.centerX(), r.centerY(), 55f, iconColor)
                    "refresh" -> g.iconCentered(R.drawable.ic_extra_refresh, r.centerX(), r.centerY(), 62f, iconColor)
                    // Both eyes are placed by the shape of the open one, so the eye does not move when tapped.
                    else -> g.iconCentered(
                        if (hidden) R.drawable.ic_extra_hide_off else R.drawable.ic_extra_hide,
                        r.centerX(), r.centerY(), 58f, iconColor, shapeOf = R.drawable.ic_extra_hide,
                    )
                }
            }
        }

        fun hotspots(): List<Hotspot?> = buttons.mapIndexedNotNull { i, id ->
            if (hidden && i != eye) return@mapIndexedNotNull null
            val r = rect(i)
            val (label, tap) = when (id) {
                "edit" -> context.getString(R.string.cd_settings) to Tap.Open(6, Intents.settings(context))
                "refresh" -> context.getString(R.string.cd_refresh) to Tap.Send(ActionReceiver.ACTION_REFRESH)
                else -> context.getString(R.string.cd_hide) to Tap.Send(ActionReceiver.ACTION_TOGGLE_PANELS)
            }
            hot(Panel.EXTRA, r.left - 7f, r.top - 7f, 94f, 94f, label, tap)
        }
    }

    /** Everything a full redraw depends on that is not in the layers that are redrawn on their own. */
    fun structureKey(weatherJson: String?): List<Any?> {
        val m = state.media
        return listOf(
            input.kind, input.widthPx, input.heightPx, cfg, input.mediaAccess, weatherJson, input.locationName,
            state.nextAlarm, if (box(Panel.DATE) != null) date.urgencyKey() else null, timeKey(),
            m.state, m.title, m.artist, m.album, m.packageName, m.art?.generationId, m.lengthMs >= 3_600_000,
        )
    }

    companion object {
        /** Inner width of the full-width panels, in preset units. */
        const val PANEL_W = 540f

        /** Between the weather and the buttons. */
        private const val SIDE_GAP = 14f

        /** Text is measured at this size and scaled, so rounding does not change the layout. */
        private const val MEASURE = 200f
    }
}

object Fonts {
    private val typefaces = HashMap<Font, Typeface>()

    @Synchronized
    fun jetbrains(context: Context, font: Font): Typeface = typefaces.getOrPut(font) {
        runCatching { context.resources.getFont(font.res) }.getOrNull() ?: Typeface.MONOSPACE
    }
}

/** Where the drawn shape of an icon sits in its box. */
object Icons {
    private val offsets = HashMap<Long, Pair<Int, Int>>()

    /** How far (px) an icon drawn in a box of [size] px must be moved so that its shape is centred in the box. */
    @Synchronized
    fun offset(context: Context, res: Int, size: Int): Pair<Int, Int> = offsets.getOrPut(res.toLong() shl 16 or size.toLong()) {
        val d = context.getDrawable(res)?.mutate() ?: return@getOrPut 0 to 0
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, size, size)
        d.draw(Canvas(bmp))
        val px = IntArray(size * size)
        bmp.getPixels(px, 0, size, 0, 0, size, size)
        bmp.recycle()
        var l = size
        var t = size
        var r = -1
        var b = -1
        for (y in 0 until size) for (x in 0 until size) {
            if (px[y * size + x] ushr 24 > 40) {
                if (x < l) l = x
                if (x > r) r = x
                if (y < t) t = y
                if (y > b) b = y
            }
        }
        if (r < 0) 0 to 0 else ((size - 1 - l - r) / 2f).roundToInt() to ((size - 1 - t - b) / 2f).roundToInt()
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

    /** The player that plays; else the first chosen music app; else Poweramp; else the default music app. */
    fun musicPlayer(c: Context, activePackage: String?, cfg: Config): Intent {
        val chosen = if (MediaReader.onlySelected(cfg)) cfg.list(S.MEDIA_APPS) else emptyList()
        return (listOfNotNull(activePackage) + chosen).firstNotNullOfOrNull { c.packageManager.getLaunchIntentForPackage(it) }
            ?: launcher("com.maxmpz.audioplayer", "com.maxmpz.audioplayer.standard_adaptive").takeIf { c.resolves(it) }
            ?: Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)
    }

    fun weatherApp(c: Context): Intent? =
        launcher("com.accuweather.android", "com.accuweather.android.splashscreen.ui.SplashActivity")
            .takeIf { c.resolves(it) }

    /** The configuration app, optionally opened on one of its pages ([MainActivity.EXTRA_PAGE]). */
    fun settings(c: Context, page: String? = null): Intent =
        Intent(c, MainActivity::class.java).apply { page?.let { putExtra(MainActivity.EXTRA_PAGE, it) } }
}
