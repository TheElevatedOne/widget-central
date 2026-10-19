package ovh.elevated.central

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import kotlin.math.ceil
import kotlin.math.max

/** The four JetBrains Mono weights the preset uses. */
enum class Font(val res: Int) {
    EXTRALIGHT(R.font.jetbrains_mono_extralight),
    MEDIUM(R.font.jetbrains_mono_medium),
    BOLD(R.font.jetbrains_mono_bold),
    EXTRABOLD(R.font.jetbrains_mono_extrabold),
}

/**
 * Draws text into bitmaps. Launchers inflate RemoteViews with a restricted context, and TextView
 * ignores `android:fontFamily="@font/…"` there, so the widget would fall back to the system font.
 * Rendering the text ourselves is the only way to show JetBrains Mono (KWGT does the same).
 *
 * The metrics match a TextView with `includeFontPadding=false`: the height is ascent..descent and
 * the width is the advance of the text, so the layouts keep the sizes they had with TextViews.
 */
object TextBitmaps {

    private val typefaces = HashMap<Font, Typeface>()

    @Synchronized
    fun typeface(context: Context, font: Font): Typeface = typefaces.getOrPut(font) {
        runCatching { context.resources.getFont(font.res) }.getOrNull() ?: Typeface.MONOSPACE
    }

    private fun paint(context: Context, font: Font, sizePx: Float, color: Int) =
        TextPaint(TextPaint.ANTI_ALIAS_FLAG or TextPaint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = typeface(context, font)
            textSize = max(1f, sizePx)
            this.color = color
        }

    /**
     * Single line. With [maxWidthPx] the text is ellipsized at the end like `ellipsize="end"`
     * with `maxWidth`. Empty text gives a 1 px wide bitmap of the line height.
     */
    fun line(context: Context, text: CharSequence, font: Font, sizePx: Float, color: Int, maxWidthPx: Float? = null): Bitmap {
        val p = paint(context, font, sizePx, color)
        val shown = if (maxWidthPx != null) TextUtils.ellipsize(text, p, maxWidthPx, TextUtils.TruncateAt.END) else text
        val fm = p.fontMetricsInt
        val w = max(1, ceil(p.measureText(shown, 0, shown.length)).toInt())
        val h = max(1, fm.descent - fm.ascent)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawText(shown, 0, shown.length, 0f, -fm.ascent.toFloat(), p)
        return bmp
    }

    /** Fixed width, wrapped to at most [maxLines] lines with an ellipsis (music title/artist/album). */
    fun block(context: Context, text: CharSequence, font: Font, sizePx: Float, color: Int, widthPx: Float, maxLines: Int): Bitmap {
        val p = paint(context, font, sizePx, color)
        val w = max(1, widthPx.toInt())
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, p, w)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        val bmp = Bitmap.createBitmap(w, max(1, layout.height), Bitmap.Config.ARGB_8888)
        layout.draw(Canvas(bmp))
        return bmp
    }
}
