package cn.learn.quest

import android.content.Context
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import org.json.JSONObject
import kotlin.math.*

internal class ForestEncounter(context: Context, val centers: List<Float>, val run: JSONObject, val terrain: Terraces) {
    private val station = run.optInt("index")
    private val atlas = (context.getDrawable(R.drawable.forest_items) as BitmapDrawable).bitmap
    private val gold = (context.getDrawable(R.drawable.ingot) as BitmapDrawable).bitmap
    private val src = Rect()
    private val dest = RectF()
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var time = run.optDouble("patrolTime",0.0).toFloat()
    fun savePatrol() { run.put("patrolTime",time.toDouble()) }
    private var cooldown = 0f
    private data class Shot(var x: Float,var y: Float,val dir: Int,var vy: Float,var life: Float = 1.15f)
    private val shots = mutableListOf<Shot>()
    val answered get() = run.has("correct")
    val fill get() = run.optBoolean("fillStation")
    val sizeTier get() = run.optInt("sizeTier",if(run.optBoolean("grown")) 2 else 0)
    fun surface(x:Float) = terrain.height(x)
    val gunX get() = run.optInt("index")*Terraces.LENGTH+.27f
    fun takeGun(x: Float,y: Float): Boolean {
        if(run.optBoolean("gun") || abs(x-gunX)>.045f || y>.13f) return false
        run.put("gun",true)
        return true
    }
    val selected get() = run.optInt("chosen",0).coerceIn(centers.indices)
    fun blockBottom(i: Int) = surface(centers[i])+.24f
    fun fire(x: Float,y: Float,dir: Int): Boolean {
        if (!run.optBoolean("gun") || !run.optBoolean("correct") || cooldown>0f) return false
        // 出膛带初速上抛，随后受重力下坠成抛物线：站得越高，落点越远。
        shots.add(Shot(x,y+.075f,dir,.7f))
        cooldown = if (run.optBoolean("flower")) .15f else .38f
        return true
    }
    fun hitEnemy(x:Float,feet:Float):Boolean {
        val index=shots.indexOfFirst { abs(it.x-x)<.045f && it.y in feet..feet+.14f }
        if(index<0) return false
        shots.removeAt(index)
        return true
    }
    private val deliveryStart = FloatArray(centers.size) { Float.NaN }
    private val couriers = listOf(R.drawable.courier_bunny,R.drawable.courier_fox,R.drawable.courier_bear)
        .map { context.getDrawable(it)!! }
    private val theme = Math.floorMod(run.optInt("theme"),12)
    private fun phase(i:Int) = time*1.35f+i*2.1f+theme
    fun courierX(i:Int) = centers[i]+.041f*sin(phase(i))
    fun deliver(i:Int) {
        val open = run.optJSONObject("mailOpen") ?: JSONObject()
        if (open.optBoolean(i.toString())) return
        deliveryStart[i]=time
        open.put(i.toString(),true)
        run.put("mailOpen",open)
    }
    fun delivery(i:Int):Float {
        if (!deliveryStart[i].isNaN()) return ((time-deliveryStart[i])/.48f).coerceIn(0f,1f)
        return if (run.optJSONObject("mailOpen")?.optBoolean(i.toString())==true) 1f else 0f
    }
    fun advance(dt:Float) {
        val remaining=run.optDouble("powerSeconds",-1.0)
        if(remaining>0){run.put("powerSeconds",remaining-dt);if(remaining<=dt)run.remove("trailPower")}
        time+=dt
        cooldown=(cooldown-dt).coerceAtLeast(0f)
        for (shot in shots) { shot.x+=shot.dir*dt*.9f; shot.vy-=3.7f*dt; shot.y+=shot.vy*dt; shot.life-=dt }
        shots.removeAll { it.life<=0 || it.y<terrain.height(it.x) }
    }

    private val age get() = run.optDouble("dropAge",0.0).toFloat()
    private fun dropX() = centers[selected]+.065f*sin(age*1.9f)
    private fun dropY(): Float {
        val t = age
        val floor = surface(dropX())
        return max(floor,blockBottom(selected)+.095f+.5f*t-1.05f*t*t)
    }
    val kind get() = if(run.optBoolean("correct")) {
        2+kotlin.random.Random(run.getInt("layoutSeed") xor (station*4789)).nextInt(2)
    } else if(run.optInt("index")%2==0) 4 else 5

    val powerNames = "超级蘑菇 火焰花 无敌星 绿蘑菇 披风 狸猫装 冰之花 回旋镖花 螺旋桨蘑菇 企鹅装 巨型蘑菇 迷你蘑菇 双樱桃 超级铃铛 超级橡果 大象果 泡泡花 飞行帽 金属帽 隐身帽".split(" ")
    val powerIcons = "🍄 🌻 ⭐ 🍄 🪶 🍃 ❄️ 🪃 🚁 🐧 🍄 🍄 🍒 🔔 🌰 🐘 🫧 🪽 🪖 🎩".split(" ")
    val reward = kotlin.random.Random(run.getInt("layoutSeed") xor (station*4789)).nextInt(powerNames.size)
    val power get()=run.optInt("trailPower",-1)
    val protected get()=power in listOf(2,10,18)
    fun claimPower(){
        if(reward==3)run.put("hearts",run.optInt("hearts",3)+1)
        else {
            run.put("trailPower",reward)
            run.put("powerSeconds",if(reward in listOf(2,10,17,18,19))9.0 else -1.0)
            run.put("flower",reward==1)
            if(reward in listOf(1,6,7,9,15,16))run.put("gun",true)
        }
    }

    fun updateDrop(dt: Float,x: Float,y: Float,body: Float): Boolean {
        if (!run.optBoolean("correct") || run.optBoolean("collected")) return false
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
        if(!answered) for (i in centers.indices) {
            val px=sx(courierX(i))
            val step=abs(sin(phase(i)*4))
            val foot=ground-step*h*.012f
            val size=h*.16f
            val pet=couriers[(theme+i)%couriers.size]
            c.save()
            c.translate(px,foot)
            if (cos(phase(i))<0) c.scale(-1f,1f)
            c.rotate(sin(phase(i)*4)*3f)
            pet.setBounds((-size*.39f).toInt(),-size.toInt(),(size*.39f).toInt(),0)
            pet.draw(c)
            c.restore()
            if (answered && i==selected) {
                ink.color=Color.WHITE
                ink.textSize=h*.065f
                c.drawText(if (run.optBoolean("correct")) "🌟" else "💬",px,foot-size,ink)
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
        if (run.optBoolean("correct") && !run.optBoolean("collected"))
            { ink.textSize=h*.09f; c.drawText(powerIcons[reward],sx(dropX())-h*.045f,ground-dropY()*h,ink) }
    }
}
