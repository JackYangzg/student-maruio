package cn.learn.quest

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/** The bitmap is composed on a virtual pixel grid once per visit. */
class Trail(context: Context, private val position: Int, private val stops: Int,
            seed: Int = Random.nextInt()) : View(context) {
    private val random = Random(seed)
    private val bitmap = Bitmap.createBitmap(256,112,Bitmap.Config.ARGB_8888)
    private val art = Canvas(bitmap)
    private val paint = Paint()
    private val pixels = Paint().apply { isFilterBitmap = false }
    private val ground = 89
    private val heights = List(stops) { random.nextInt(57,73) }
    private fun x(i: Int) = ((i + .5f)*256/stops).roundToInt()
    fun markerHeight(i: Int) = heights[i]/112f

    private fun block(x: Int, y: Int, w: Int, h: Int, color: Int) {
        paint.color = color or 0xff000000.toInt()
        art.drawRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),paint)
    }

    private fun cloud(x: Int,y: Int) {
        block(x,y,29,5,0x9bd3fa)
        block(x+2,y-3,24,6,0xf5fcff)
        block(x+5,y-6,8,6,0xf5fcff)
        block(x+12,y-9,8,10,0xffffff)
        block(x+20,y-5,5,6,0xffffff)
    }
    private fun ridge(y: Int, amplitude: Int, fill: Int, edge: Int) {
        var top = y
        var direction = -1
        for (x in 0..256 step 3) {
            if (top <= y-amplitude || top >= y+amplitude || random.nextInt(18)==0) direction *= -1
            top = (top + direction*random.nextInt(1,4)).coerceIn(y-amplitude,y+amplitude)
            block(x,top,3,100-top,fill)
            block(x,top,3,2,edge)
        }
    }
    private fun tree(x: Int, y: Int, size: Int) {
        block(x-2,y-size,4,size,0x814748)
        block(x,y-size,2,size,0xc87748)
        for (i in 0..3) {
            val half = size/3 + i*2
            block(x-half,y-size*2+i*3,half*2,5,0x286957)
            block(x-half+1,y-size*2+i*3,half,3,0x63b557)
        }
    }
    private fun platform(x: Int,y: Int,w: Int,h: Int) {
        block(x,y,w,h,0x693e44)
        block(x+1,y+3,w-2,h-4,0xb96a45)
        for (row in 0 until (h-4)/5) {
            val yy = y+5+row*5
            block(x+1,yy+4,w-2,1,0x935044)
            for (offset in 1 until w-4 step 9) {
                val xx = x+offset+(row%2)*3
                block(xx,yy,1,4,0x935044)
                block(xx+1,yy,3,1,0xda9660)
            }
        }
        block(x,y,w,2,0x355a43)
        block(x+1,y+1,w-2,2,0xbce359)
        block(x+1,y+3,w-2,2,0x63ac44)
        for (i in 2 until w-4 step 7) block(x+i,y+5,3,2,0x529342)
    }
    private fun traveler(x: Int,y: Int) {
        val rows = listOf("   ddd  ","  dtttd "," dtttttd"," dffedf ","  ffffd "," brrrbb "," brrrff ","  nnnn  ","  nn nn "," dd  dd ")
        val palette = mapOf('d' to 0x343449,'t' to 0x21b6ae,'f' to 0xffce91,'e' to 0x433246,
            'r' to 0xe76e42,'b' to 0xf5af43,'n' to 0x42528a)
        rows.forEachIndexed { j,row -> row.forEachIndexed { i,c ->
            palette[c]?.let { block(x-8+i*2,y-20+j*2,2,2,it) }
        } }
    }
    init {
        val sunset = random.nextBoolean()
        val sky = if (sunset) listOf(0xfc9985,0xffb48b,0xffcd99,0xffdfae) else listOf(0x539bed,0x75baf6,0x9ed5f7,0xbce9ef)
        sky.forEachIndexed { i,color -> block(0,i*28,256,28,color) }
        val sun = random.nextInt(15,240)
        block(sun-6,9,12,16,0xffe181);block(sun-8,12,16,10,0xffeea6)
        repeat(5) { cloud(it*53+random.nextInt(-10,12),random.nextInt(13,40)) }
        ridge(52,18,if(sunset) 0xb28db1 else 0x82b5cf,if(sunset) 0xdab4ba else 0xb7d5dd)
        ridge(68,12,0x68ad99,0x8bccac)
        repeat(12) { tree(it*23+random.nextInt(-5,6),ground,random.nextInt(8,17)) }
        block(0,ground,256,23,0x438fac)
        repeat(65) { block(random.nextInt(256),random.nextInt(ground,112),random.nextInt(2,9),1,0x85d8d3) }
        var start = -8
        while (start < 256) {
            val length = random.nextInt(26,64)
            platform(start,ground+random.nextInt(1,6),length,25)
            start += length+random.nextInt(6,18)
        }
        for (i in heights.indices) {
            val xx=x(i); val y=heights[i]
            val w = minOf(34,220/stops).coerceAtLeast(5)
            platform(xx-w/2,y,w,12)
            if (i==position) traveler(xx,y)
            else {
                block(xx-3,y-12,6,8,0xad631d);block(xx-2,y-13,4,9,0xffca36);block(xx-1,y-11,1,5,0xfff0a0)
            }
        }
        block(248,55,2,35,0x3b5552); block(237,56,11,6,0xe94d51);block(241,62,7,3,0xb83c4b)
    }
    override fun onDraw(canvas: Canvas) {
        canvas.drawBitmap(bitmap,null,Rect(0,0,width,height),pixels)
    }
}
