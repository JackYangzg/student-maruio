package cn.learn.quest

import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.sin

/** Position uses screen widths horizontally and screen heights vertically, like Runner. */
internal class TrailBrick(
    val x: Float, val bottom: Float, val size: Float,
    private val symbol: () -> String, private val gold: Boolean = false, val hit: (Int) -> Unit
) {
    private var prize = ""
    private var prizeTime = 0f
    fun popPrize(icon: String) { prize = icon; prizeTime = .46f }
    val top = bottom + size
    private var pulse = 0f

    fun overlaps(at: Float, radius: Float, aspect: Float) =
        abs(at - x) < size * aspect / 2 + radius

    fun recoil(facing: Int) {
        pulse = 1f
        hit(facing)
    }

    fun draw(canvas: Canvas, paint: Paint, camera: Float, w: Float, h: Float, ground: Float, dt: Float) {
        val left = (x - camera) * w - size * h / 2
        val side = size * h
        val y = ground - top * h
        // Compress and release the lower face while keeping the supporting top fixed.
        val base = y + side * (1f - .20f * sin(Math.PI * pulse).toFloat())
        pulse = (pulse - dt / .19f).coerceAtLeast(0f)
        paint.color = 0xff673c28.toInt()
        canvas.drawRoundRect(left, y, left + side, base, 4f, 4f, paint)
        val icon = symbol()
        paint.color = when { gold && icon=="×4" -> 0xffff983d.toInt(); gold && icon=="?" -> 0xffffc44c.toInt(); gold -> 0xff999da1.toInt(); else -> 0xffbe7950.toInt() }
        canvas.drawRoundRect(left + 2, y + 2, left + side - 2, base - 3, 3f, 3f, paint)
        paint.color = 0xff503420.toInt()
        paint.textSize = (base - y) * (if(icon=="×4") .47f else .72f)
        canvas.drawText(icon, left + (side - paint.measureText(icon)) / 2, (y + base - paint.ascent() - paint.descent()) / 2, paint)
        if (prizeTime>0f) {
            val rise=sin(Math.PI*(1-prizeTime/.46f)).toFloat()
            paint.color=android.graphics.Color.WHITE
            paint.textSize=side*.85f
            canvas.drawText(prize,left+(side-paint.measureText(prize))/2,y-side*(.10f+.85f*rise),paint)
            prizeTime=(prizeTime-dt).coerceAtLeast(0f)
        }
    }
}
