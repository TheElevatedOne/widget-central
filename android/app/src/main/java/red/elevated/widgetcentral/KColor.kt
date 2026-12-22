package red.elevated.widgetcentral

import kotlin.math.max
import android.graphics.Color

/**
 * Kustom `ce()` colour editor equivalents. Kustom's sat/lum work in HSV
 * (verified against the colours rendered in the original preset thumbnail).
 */
object KColor {

    /** `ce(color, sat, value)`: set HSV saturation to value% keeping hue, value and alpha. */
    fun sat(color: Int, value: Int): Int = editHsv(color) { it[1] = value / 100f }

    /** `ce(color, lum, value)`: set HSV value (brightness) to value%. */
    fun lum(color: Int, value: Int): Int = editHsv(color) { it[2] = value / 100f }

    /** Raises the HSV value (brightness) to at least [percent]; brighter colours stay as they are. */
    fun atLeastLum(color: Int, percent: Int): Int = editHsv(color) { it[2] = max(it[2], percent / 100f) }

    /** `ce(c1, c2, amount)`: mix c1 towards c2 by amount%. */
    fun mix(c1: Int, c2: Int, amount: Int): Int {
        val t = amount / 100f
        fun ch(a: Int, b: Int) = (a + (b - a) * t).toInt().coerceIn(0, 255)
        return Color.argb(
            ch(Color.alpha(c1), Color.alpha(c2)),
            ch(Color.red(c1), Color.red(c2)),
            ch(Color.green(c1), Color.green(c2)),
            ch(Color.blue(c1), Color.blue(c2)),
        )
    }

    /** Multiplies the alpha channel (used for the 50 % "hidden" state of the Extra panel). */
    fun fade(color: Int, factor: Float): Int =
        (color and 0x00FFFFFF) or ((Color.alpha(color) * factor).toInt().coerceIn(0, 255) shl 24)

    private inline fun editHsv(color: Int, edit: (FloatArray) -> Unit): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        edit(hsv)
        return Color.HSVToColor(Color.alpha(color), hsv)
    }

    /** Parses #RGB, #RRGGBB or #AARRGGBB; returns null when invalid. */
    fun parse(text: String?): Int? {
        val t = text?.trim() ?: return null
        if (!Regex("#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})").matches(t)) return null
        return runCatching { Color.parseColor(t) }.getOrNull()
    }

    fun toHex(color: Int): String = String.format("#%08X", color)
}
