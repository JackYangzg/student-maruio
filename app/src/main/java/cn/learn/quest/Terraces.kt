package cn.learn.quest

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.floor
import kotlin.random.Random

internal class Terraces(private val seed: Int, stations: Int) {
    companion object { const val LENGTH = 2.99f }
    data class Deck(val left: Float,val right: Float,val top: Float) {
        val bottom get() = top-.035f
        fun overlaps(x: Float,radius: Float) = x+radius>left && x-radius<right
    }
    private data class Section(val edges: FloatArray,val tops: FloatArray,val decks: List<Deck>)
    private val sections=mutableMapOf<Int,Section>()
    private val active = run {
        val rng = Random(seed)
        val gaps = (0 until (stations-1).coerceAtLeast(0)).toList()
        val candidates = gaps.shuffled(rng)
        val chosen = mutableSetOf<Int>()
        val target = rng.nextInt(3,6).coerceAtMost(gaps.size)
        for (n in candidates) {
            if (chosen.size == target) break
            if ((n-2 in chosen && n-1 in chosen) || (n-1 in chosen && n+1 in chosen) || (n+1 in chosen && n+2 in chosen)) continue
            chosen.add(n)
        }
        chosen
    }
    private fun section(n: Int) = sections.getOrPut(n) {
        val rand=Random(seed xor (n*0x45d9f3b))
        fun between(a:Float,b:Float)=a+(b-a)*rand.nextFloat()
        val base=n*LENGTH
        val count = if (n in active) rand.nextInt(1,4) else 0
        val edges = FloatArray(count+1)
        edges[0] = between(2.40f,2.46f)
        val rise = between(.045f,.069f)
        for (i in 0 until count) edges[i+1] = edges[i]+between(.12f,.16f)
        val tops = FloatArray(count) { rise*(it+1) }
        // The low path starts before the enemy patrol. The upper spans can be
        // reached from it with a normal jump, then rejoin before the steps.
        val lowStart = base+between(1.09f,1.17f)
        val lowEnd = base+between(1.76f,1.83f)
        val low = between(.218f,.235f)
        val high = low+between(.145f,.175f)
        val decks = mutableListOf(Deck(lowStart,lowEnd,low))
        val upperStart = lowStart+between(.19f,.23f)
        if (rand.nextBoolean()) {
            val split = base+between(1.73f,1.83f)
            decks.add(Deck(upperStart,split,high))
            decks.add(Deck(split+between(.025f,.045f),base+2.15f,high+between(-.025f,.025f)))
        } else decks.add(Deck(upperStart,base+2.15f,high))
        decks.add(Deck(lowEnd+between(.02f,.04f),base+between(2.22f,2.29f),low))
        Section(edges,tops,decks)
    }
    fun decksAt(x:Float) = section(floor(x/LENGTH).toInt()).decks

    fun landing(x:Float,radius:Float,previous:Float,next:Float):Float {
        var result=next
        if (next>previous) return result
        for (deck in decksAt(x)) {
            if (deck.overlaps(x,radius) && previous>=deck.top-.0001f && next<=deck.top)
                result=maxOf(result,deck.top)
        }
        return result
    }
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
            for (deck in s.decks) {
                rect.set((deck.left-camera)*w,ground-deck.top*h,(deck.right-camera)*w,ground-deck.bottom*h)
                c.drawBitmap(bitmap,null,rect,paint)
            }
        }
    }
}
