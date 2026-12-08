package cn.learn.quest

import android.graphics.*
import kotlin.math.min

internal class ExplorerArt(app:Main) {
    private val hero = (app.getDrawable(R.drawable.explorer) as android.graphics.drawable.BitmapDrawable).bitmap
    private val walk = (app.getDrawable(R.drawable.walk) as android.graphics.drawable.BitmapDrawable).bitmap
    // Match the dyed fabric to each power while retaining the painted folds and stitching.
    private val clothColors = intArrayOf(
        0xbc5045, 0xe36431, 0xe6ad39, 0x70ab46, 0xad5830, 0x996341,
        0x69bdd5, 0x467bad, 0xdd9138, 0x425774, 0xb44143, 0x638cca,
        0xab435a, 0xcf9943, 0x9b6948, 0x9292a5, 0x9982bd, 0x78bada,
        0xa8b7c3, 0x8789aa
    )
    private var dressedPower = -2
    var dressedHero = hero
        private set
    private var dressedWalk = walk

    private fun dyeCloth(source: Bitmap, tint: Int): Bitmap {
        val pixels = IntArray(source.width * source.height)
        source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
        for (i in pixels.indices) {
            val pixel = pixels[i]
            val green = Color.green(pixel)
            val blue = Color.blue(pixel)
            val teal = min(green, blue) - Color.red(pixel)
            if (teal <= 0 || Color.alpha(pixel) == 0) continue
            val blend = (teal / 16f).coerceAtMost(1f)
            val light = green / 104f
            fun dye(channel: Int, target: Int) =
                (channel + blend * (target * light - channel)).toInt().coerceIn(0, 255)
            pixels[i] = Color.argb(Color.alpha(pixel), dye(Color.red(pixel), Color.red(tint)),
                dye(green, Color.green(tint)), dye(blue, Color.blue(tint)))
        }
        return Bitmap.createBitmap(pixels, source.width, source.height, Bitmap.Config.ARGB_8888)
    }

    fun equip(power:Int) {
        if (dressedPower != power) {
            val tint = clothColors.getOrNull(power)
            dressedHero = tint?.let { dyeCloth(hero, it) } ?: hero
            dressedWalk = tint?.let { dyeCloth(walk, it) } ?: walk
            dressedPower = power
        }
    }
    fun aspect(walking:Boolean) = if (walking) walk.width / (4f * walk.height) else hero.width.toFloat() / hero.height

    fun draw(c:Canvas, bounds:RectF, paint:Paint, walking:Boolean, frame:Int) {
        val heroHeight=bounds.height()
        val top=bounds.top
        if (walking) {
            val cell = walk.width/4
            c.drawBitmap(dressedWalk,android.graphics.Rect(frame*cell,0,(frame+1)*cell,walk.height),bounds,paint)
        } else c.drawBitmap(dressedHero,null,bounds,paint)
        if (dressedPower == 17) {
            // Three swept feathers meet at one pin on the side of the hood.
            c.save()
            c.translate(bounds.left + bounds.width() * .40f, top + heroHeight * .24f)
            c.scale(heroHeight, heroHeight)
            c.rotate(32f)
            for (feather in 0..2) {
                paint.color = if (feather == 0) 0xff96b6c4.toInt() else 0xfff3edda.toInt()
                c.drawOval(-.15f + feather * .018f, -.023f, .006f, .012f, paint)
                c.rotate(16f)
            }
            paint.color = 0xffc69143.toInt()
            c.drawCircle(0f, 0f, .018f, paint)
            paint.color = Color.WHITE
            c.restore()
        }
    }
}
