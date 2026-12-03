package cn.learn.quest

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.floor
import kotlin.random.Random

internal class Terraces(private val seed: Int) {
    companion object { const val LENGTH = 1.15f }
    data class Deck(val left: Float,val right: Float,val top: Float) {
        val bottom get() = top-.035f
        fun overlaps(x: Float,radius: Float) = x+radius>left && x-radius<right
        fun blocksSide(x: Float,radius: Float,feet: Float,body: Float) =
            overlaps(x,radius) && feet<top-.0001f && feet+body>bottom+.0001f
        fun hitsCeiling(old: Float,next: Float,body: Float) =
            next>old && old+body<=bottom+.0001f && next+body>=bottom
    }
    private data class Section(val edges: FloatArray,val tops: FloatArray,val deck: Deck)
    private val sections=mutableMapOf<Int,Section>()
    private fun section(n: Int) = sections.getOrPut(n) {
        val rand=Random(seed xor (n*0x45d9f3b))
        fun between(a:Float,b:Float)=a+(b-a)*rand.nextFloat()
        val base=n*LENGTH
        Section(floatArrayOf(between(.49f,.63f),between(.66f,.735f),between(.84f,.91f),between(1.0f,1.05f),1.15f),
            floatArrayOf(between(.045f,.075f),between(.12f,.14f),between(.09f,.125f),between(.12f,.14f)),
            Deck(base+between(.77f,.835f),base+between(.98f,1.055f),between(.375f,.396f)))
    }
    fun deck(n:Int)=section(n).deck
    fun deckAt(x:Float)=deck(floor(x/LENGTH).toInt())
    fun height(x: Float): Float {
        val n=floor(x/LENGTH).toInt()
        val local=x-n*LENGTH
        val s=section(n)
        for(i in s.tops.indices) if(local>=s.edges[i] && local<s.edges[i+1]) return s.tops[i]
        return 0f
    }
    fun draw(c:Canvas,bitmap:Bitmap,camera:Float,w:Float,h:Float,ground:Float,paint:Paint) {
        val rect=RectF()
        for(n in floor(camera/LENGTH).toInt()..floor((camera+1)/LENGTH).toInt()) {
            val s=section(n)
            for(i in s.tops.indices) {
                rect.set((n*LENGTH-camera+s.edges[i])*w,ground-s.tops[i]*h,(n*LENGTH-camera+s.edges[i+1])*w+1,ground+1)
                c.drawBitmap(bitmap,null,rect,paint)
            }
            val d=s.deck
            rect.set((d.left-camera)*w,ground-d.top*h,(d.right-camera)*w,ground-d.bottom*h)
            c.drawBitmap(bitmap,null,rect,paint)
        }
    }
}
