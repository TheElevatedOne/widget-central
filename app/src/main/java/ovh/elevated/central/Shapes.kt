package ovh.elevated.central

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.max
import kotlin.math.roundToInt

/** Bitmap equivalents of the preset's ShapeModules (radius/stroke depend on the widget scale). */
object Shapes {

    private fun bitmap(w: Float, h: Float) =
        Bitmap.createBitmap(max(1, w.roundToInt()), max(1, h.roundToInt()), Bitmap.Config.ARGB_8888)

    /**
     * A panel: a stroked rounded rect of ([innerW] + stroke / 2) x ([innerH] + stroke / 2) with a
     * filled rounded rect of [innerW] x [innerH] drawn on top of it, like the preset's Stroke and
     * Background shapes (Background is the later layer, so its translucent fill covers the inner
     * 1.5 units of the stroke). All values are in pixels; the bitmap is (inner + 1.5 * stroke) per axis.
     */
    fun panel(
        innerW: Float, innerH: Float, stroke: Float,
        fillRadius: Float, strokeRadius: Float,
        fill: Int, strokeColor: Int,
    ): Bitmap {
        val bmp = bitmap(innerW + 1.5f * stroke, innerH + 1.5f * stroke)
        val c = Canvas(bmp)
        val cx = bmp.width / 2f
        val cy = bmp.height / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        if (stroke > 0f) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = stroke
            p.color = strokeColor
            val sw = (innerW + stroke / 2) / 2
            val sh = (innerH + stroke / 2) / 2
            c.drawRoundRect(RectF(cx - sw, cy - sh, cx + sw, cy + sh), strokeRadius, strokeRadius, p)
        }

        p.style = Paint.Style.FILL
        p.color = fill
        val fr = RectF(cx - innerW / 2, cy - innerH / 2, cx + innerW / 2, cy + innerH / 2)
        c.drawRoundRect(fr, fillRadius.coerceAtLeast(0f), fillRadius.coerceAtLeast(0f), p)
        return bmp
    }

    fun roundRect(w: Float, h: Float, radius: Float, color: Int): Bitmap {
        val bmp = bitmap(w, h)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        Canvas(bmp).drawRoundRect(RectF(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat()), radius, radius, p)
        return bmp
    }

    /** Centre-crops [src] into a [size] x [size] square with rounded corners (album cover). */
    fun roundedCover(src: Bitmap, size: Float, radius: Float): Bitmap {
        val out = bitmap(size, size)
        val scale = max(out.width.toFloat() / src.width, out.height.toFloat() / src.height)
        val m = Matrix().apply {
            setScale(scale, scale)
            postTranslate((out.width - src.width * scale) / 2, (out.height - src.height * scale) / 2)
        }
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(m) }
        }
        Canvas(out).drawRoundRect(RectF(0f, 0f, out.width.toFloat(), out.height.toFloat()), radius, radius, p)
        return out
    }
}
