package cn.learn.quest

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Bitmap
import android.graphics.RectF
import kotlin.math.floor

internal object Terraces {
    const val LENGTH = 1.15f
    private val edges = floatArrayOf(.68f,.82f,.97f,1.11f,1.15f)
    private val tops = floatArrayOf(.065f,.13f,.19f,.095f)

    fun height(x: Float): Float {
        val local = x-floor(x/LENGTH)*LENGTH
        for (i in tops.indices) if (local >= edges[i] && local < edges[i+1]) return tops[i]
        return 0f
    }

    fun draw(c: Canvas, bitmap: Bitmap, camera: Float, w: Float, h: Float, ground: Float, paint: Paint) {
        val first = floor(camera/LENGTH).toInt()
        val last = floor((camera+1)/LENGTH).toInt()
        val rect = RectF()
        for (station in first..last) for (i in tops.indices) {
            val base = station*LENGTH-camera
            rect.set((base+edges[i])*w,ground-tops[i]*h,(base+edges[i+1])*w+1f,ground+1f)
            c.drawBitmap(bitmap,null,rect,paint)
        }
    }
}
