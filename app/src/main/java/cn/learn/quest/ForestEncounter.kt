package cn.learn.quest

import android.content.Context
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import org.json.JSONObject
import kotlin.math.*

internal class ForestEncounter(context: Context, val centers: List<Float>, val run: JSONObject, val terrain: Terraces) {
    private val atlas = (context.getDrawable(R.drawable.forest_items) as BitmapDrawable).bitmap
    private val gold = (context.getDrawable(R.drawable.ingot) as BitmapDrawable).bitmap
    private val src = Rect()
    private val dest = RectF()
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var time = run.optDouble("patrolTime",0.0).toFloat()
    fun savePatrol() { run.put("patrolTime",time.toDouble()) }
    private var cooldown = 0f
    private data class Shot(var x: Float,val y: Float,val dir: Int,var life: Float = 1.15f)
    private val shots = mutableListOf<Shot>()
    val answered get() = run.has("correct")
    val fill get() = run.optBoolean("fillStation")
    val sizeTier get() = run.optInt("sizeTier",if(run.optBoolean("grown")) 2 else 0)
    fun animal(i: Int) = !fill && (run.optInt("index")+i)%2==0
    fun surface(x:Float):Float {
        val deck=terrain.deckAt(x)
        return if(deck.overlaps(x,0f)) deck.top else terrain.height(x)
    }
    val gunX get() = run.optInt("index")*Terraces.LENGTH+.27f
    fun takeGun(x: Float,y: Float): Boolean {
        if(run.optBoolean("gun") || abs(x-gunX)>.045f || y>.13f) return false
        run.put("gun",true)
        return true
    }
    val selected get() = run.optInt("chosen",0).coerceIn(centers.indices)
    fun animalX(i: Int) = centers[i]+sin(time*1.8f+i)*.034f
    fun blockBottom(i: Int) = surface(centers[i])+.24f
    fun fire(x: Float,y: Float,dir: Int): Boolean {
        if (!run.optBoolean("gun") || answered || fill || cooldown>0f) return false
        shots.add(Shot(x,y+.075f,dir))
        cooldown = if (run.optBoolean("flower")) .15f else .38f
        return true
    }
    fun hitShot(dt: Float): Int? {
        time += dt
        cooldown = (cooldown-dt).coerceAtLeast(0f)
        val iter = shots.iterator()
        while (iter.hasNext()) {
            val shot = iter.next()
            val old = shot.x
            shot.x += shot.dir*dt*.9f
            shot.life -= dt
            if (shot.life<=0 || shot.y<terrain.height(shot.x)) { iter.remove();continue }
            // 一颗子弹只命中飞行方向上最先接触的一只动物，命中即销毁，绝不穿透。
            var first: Int? = null
            var lead = Float.MAX_VALUE
            for (i in centers.indices) {
                if (!animal(i)) continue
                val ax = animalX(i)
                if (ax in min(old,shot.x)-.042f..max(old,shot.x)+.042f &&
                    shot.y in surface(ax)..surface(ax)+.15f) {
                    val ahead = (ax-old)*shot.dir
                    if (ahead < lead) { lead = ahead; first = i }
                }
            }
            if (first != null) { iter.remove(); return first }
        }
        return null
    }

    private val age get() = run.optDouble("dropAge",0.0).toFloat()
    private fun dropX() = centers[selected]+.065f*sin(age*1.9f)
    private fun dropY(): Float {
        val t = age
        val floor = surface(dropX())
        return max(floor,blockBottom(selected)+.095f+.5f*t-1.05f*t*t)
    }
    val kind get() = if(run.optBoolean("correct")) {
        if(run.optInt("index")%2==0) 3 else 2
    } else if(run.optInt("index")%2==0) 4 else 5

    fun updateDrop(dt: Float,x: Float,y: Float,body: Float): Boolean {
        if (!answered || run.optBoolean("collected")) return false
        run.put("dropAge",(age+dt).toDouble())
        return age>.25f && abs(dropX()-x)<.046f && y<dropY()+.083f && y+body>dropY()
    }

    private fun sprite(c: Canvas,i: Int,x: Float,feet: Float,size: Float,flip: Boolean=false) {
        val cell = atlas.width/3
        src.set(i%3*cell,i/3*cell,(i%3+1)*cell,(i/3+1)*cell)
        dest.set(x-size/2,feet-size,x+size/2,feet)
        c.save()
        if(flip) c.scale(-1f,1f,x,feet)
        ink.color=Color.WHITE
        c.drawBitmap(atlas,src,dest,ink)
        c.restore()
    }
    fun draw(c: Canvas,camera: Float,w: Float,h: Float,ground: Float) {
        fun sx(x:Float)=(x-camera)*w
        for (i in centers.indices) {
            // 子弹/顶撞只移除被击中的那一格（selected），其余目标保留原样。
            val struck = answered && i==selected
            val ax = animalX(i)
            val foot = ground-surface(ax)*h
            if (animal(i) && !struck) sprite(c,i%2,sx(ax),foot-abs(sin(time*5+i))*h*.009f,h*.17f,cos(time*1.8f+i)<0)
            if (!animal(i) && !struck) {
                val bottom = ground-blockBottom(i)*h
                dest.set(sx(centers[i])-h*.088f,bottom-h*.09f,sx(centers[i])+h*.088f,bottom)
                ink.color = Color.WHITE
                if (fill && !answered) {
                    ink.color=0xfff9df9b.toInt()
                    c.drawRoundRect(dest,h*.012f,h*.012f,ink)
                    ink.color=0xffa56a37.toInt()
                    c.drawRoundRect(dest.left-h*.006f,dest.top,dest.right+h*.006f,dest.top+h*.012f,h*.006f,h*.006f,ink)
                    c.drawRoundRect(dest.left-h*.006f,dest.bottom-h*.012f,dest.right+h*.006f,dest.bottom,h*.006f,h*.006f,ink)
                    for (j in 1..3) c.drawRect(dest.left+h*.025f,dest.top+j*h*.019f,dest.right-h*.025f,dest.top+j*h*.019f+h*.004f,ink)
                } else c.drawBitmap(gold,null,dest,ink)
            }
        }
        if (!run.optBoolean("gun")) {
            val gx=sx(gunX); val gy=ground-h*.04f
            ink.color=0xff25475f.toInt()
            c.drawRoundRect(gx-h*.035f,gy-h*.012f,gx+h*.038f,gy+h*.012f,h*.008f,h*.008f,ink)
            c.drawRoundRect(gx-h*.024f,gy,gx-h*.009f,gy+h*.033f,h*.006f,h*.006f,ink)
            ink.color=0xff61e6ff.toInt()
            c.drawCircle(gx+h*.03f,gy,h*.011f,ink)
        }
        for (shot in shots) {
            val px = sx(shot.x);val py = ground-shot.y*h
            ink.color=0x9070e7ff.toInt();c.drawCircle(px,py,h*.023f,ink)
            ink.color=0xffffed9a.toInt();c.drawCircle(px,py,h*.013f,ink)
        }
        if (answered && !run.optBoolean("collected"))
            sprite(c,kind,sx(dropX()),ground-dropY()*h,h*.115f)
    }
}
