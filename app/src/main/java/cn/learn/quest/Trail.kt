package cn.learn.quest

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.random.Random

/** Scene art is bundled offline. Only map scenery varies between visits. */
class Trail(context: Context, private val stops: Int, seed: Int = Random.nextInt()) : View(context) {
    private val random = Random(seed)
    private val meadow = random.nextBoolean()
    private val scene = context.getDrawable(if (meadow) R.drawable.meadow else R.drawable.watermill)!!
    val ground = if (meadow) .81f else .765f
    private val reflected = random.nextBoolean()
    private val heights = List(stops) { random.nextDouble(.50,.77).toFloat() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    fun markerHeight(i: Int) = heights[i]

    fun drawPanorama(canvas: Canvas, width: Int, height: Int, camera: Float) {
        // Adjacent panels share the exact same edge texels at the mirrored join.
        val tile = kotlin.math.floor(camera).toInt()
        val offset = ((camera-tile)*width).toInt()
        scene.setBounds(0,0,width,height)
        for (i in 0..1) {
            canvas.save()
            canvas.translate((i*width-offset).toFloat(),0f)
            if (reflected xor ((tile+i)%2 == 1)) canvas.scale(-1f,1f,width*.5f,height*.5f)
            scene.draw(canvas)
            canvas.restore()
        }
    }

    override fun onDraw(canvas: Canvas) {
        drawPanorama(canvas,width,height,0f)
        if (stops < 2) return
        val path = Path()
        val spacing = width.toFloat()/stops
        val h = height.toFloat()
        path.moveTo(spacing/2,heights[0]*h)
        for (i in 1 until stops) {
            path.quadTo(i*spacing,(heights[i-1]+heights[i])*.5f*h+h*.1f,(i+.5f)*spacing,heights[i]*h)
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = resources.displayMetrics.density*3
        paint.color = 0xfffce59f.toInt()
        paint.pathEffect = android.graphics.DashPathEffect(floatArrayOf(paint.strokeWidth*2,paint.strokeWidth*1.6f),0f)
        canvas.drawPath(path,paint)
    }
}
