package cn.learn.quest

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.floor
import kotlin.random.Random

internal class Terraces(private val seed: Int, stations: Int, private val varied:Boolean=true) {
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
        // 可行通道保证：每块浮台对其跨度（含碰撞半径外扩量）内的地形至少留 corridor 净高，
        // 步行情态的人物不缩身也能从下方走通；抬高仍不够时从右侧收回跨度避开台阶。
        // 整组浮台同步抬升，保留各层间的高度差。
        val footprint=.1f
        fun terrainMax(l:Float,r:Float):Float {
            var m=0f
            for(i in tops.indices){
                val a=maxOf(l,base+edges[i]);val b=minOf(r,base+edges[i+1])
                if(a<b)m=maxOf(m,tops[i])
            }
            return m
        }
        fun guaranteeClearance(decks:MutableList<Deck>){
            val offset=(HeroSize.corridor-decks.minOf { it.bottom }).coerceAtLeast(0f)
            val low=decks.minOf { it.top }
            val span=decks.maxOf { it.top }-low
            val ceiling=HeroSize.jumpRise(HeroSize.minimum)-.025f
            val scale=if(span>0f) minOf(1f,(ceiling-low-offset)/span) else 1f
            for(i in decks.indices) decks[i]=decks[i].copy(top=low+offset+(decks[i].top-low)*scale)
            val reach=maxOf(.28f,HeroSize.corridor+.045f)
            for(i in decks.indices){
                val deck=decks[i]
                val need=terrainMax(deck.left-footprint,deck.right+footprint)+HeroSize.corridor
                if(deck.bottom+.0005f>=need)continue
                val lifted=minOf(reach,need+.035f)
                if(lifted-.035f+.0005f>=need){decks[i]=Deck(deck.left,deck.right,lifted);continue}
                var right=deck.right
                while(right-deck.left>.06f && terrainMax(deck.left-footprint,right+footprint)+HeroSize.corridor>reach-.035f)right-=.01f
                decks[i]=Deck(deck.left,right,reach)
            }
        }
        // The low path starts before the enemy patrol. The upper spans can be
        // reached from it with a normal jump, then rejoin before the steps.
        if(varied){
            // Stagger the tiers so a jump can reach the upper ledge around its edge.
            val start=base+between(.98f,1.30f)
            val low=between(.202f,.239f)
            val mid=low+between(.121f,.167f)
            val firstEnd=start+between(.21f,.33f)
            val end=base+between(2.19f,2.36f)
            val decks=mutableListOf(Deck(start,firstEnd,low))
            val upperStart=firstEnd-between(.055f,.11f)
            val split=upperStart+between(.20f,.29f)
            when(rand.nextInt(4)){
                0 -> decks.add(Deck(upperStart,end-.13f,mid))
                1 -> {
                    decks.add(Deck(upperStart,split,mid))
                    decks.add(Deck(split+between(.035f,.065f),end,mid-between(.035f,.065f)))
                }
                2 -> {
                    decks.add(Deck(upperStart,split,mid))
                    decks.add(Deck(split-.055f,end-.05f,mid+between(.095f,.125f)))
                }
                else -> {
                    decks.add(Deck(firstEnd+between(.03f,.06f),split,low+between(-.022f,.022f)))
                    decks.add(Deck(split-.065f,end,mid))
                }
            }
            decks.add(Deck(end-between(.12f,.18f),end+.045f,low))
            guaranteeClearance(decks)
            return@getOrPut Section(edges,tops,decks)
        }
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
        guaranteeClearance(decks)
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
