package cn.learn.quest

import android.content.Context
import android.graphics.*
import org.json.JSONObject
import kotlin.math.*

internal class ForestEncounter(context: Context, val centers: List<Float>, val run: JSONObject, val terrain: Terraces) {
    private val station = run.optInt("index")
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var time = run.optDouble("patrolTime",0.0).toFloat()
    fun savePatrol() { run.put("patrolTime",time.toDouble()) }
    private var cooldown = 0f
    private data class Shot(var x: Float,var y: Float,var dir: Int,var vy: Float,var kind:String,var life: Float = 3f,var returning:Boolean=false)
    private val shots = mutableListOf<Shot>()
    private val freeShots=ArrayDeque<Shot>()
    var blocksShot:(Float,Float)->Boolean={_,_->false}
    val answered get() = run.has("correct")
    val fill get() = run.optBoolean("fillStation")
    val sizeTier get() = run.optInt("sizeTier",if(run.optBoolean("grown")) 2 else 0)
    fun surface(x:Float):Float {
        val top=terrain.height(x)
        if(answered && chasm && !run.optBoolean("helper") && !run.optBoolean("bridge") && abs(x-waterX) in .022f.. .12f)return -.95f
        if(!answered || !inWater(x) || reward !in listOf(6,9,15,18))return top
        return top-.105f*((.12f-abs(x-waterX))/.065f).coerceIn(0f,1f)
    }
    val gunX get() = run.optInt("index")*Terraces.LENGTH+.27f
    fun takeGun(x: Float,y: Float): Boolean {
        if(run.optBoolean("gun") || abs(x-gunX)>.045f || y>.13f) return false
        run.put("gun",true)
        return true
    }
    val selected get() = run.optInt("chosen",0).coerceIn(centers.indices)
    fun blockBottom(i: Int) = surface(centers[i])+.24f
    fun fire(x: Float,y: Float,dir: Int): Boolean {
        if (!answered || cooldown>0f) return false
        val kind=when(power){
            1->"fire";6,9->"ice";7->"boomerang";16->"bubble";5->"tail";13,14->"claw"
            15->if(run.optInt("waterCharges")>0)"water" else "trunk"
            else->if(run.optBoolean("gun"))"spark" else return false
        }
        if(shots.count{it.kind==kind}>=if(kind=="boomerang")1 else 2)return false
        if(kind=="water")run.put("waterCharges",run.optInt("waterCharges")-1)
        val shot=freeShots.removeFirstOrNull() ?: Shot(x,y,dir,0f,kind)
        shot.x=x;shot.y=y+.055f;shot.dir=dir;shot.vy=.55f;shot.kind=kind;shot.returning=false
        shot.life=if(kind in listOf("tail","claw","trunk")) .15f else 3f
        shots.add(shot)
        cooldown=if(kind=="fire").15f else .3f
        return true
    }
    fun impact(x:Float,feet:Float,reflectFire:Boolean=false):String? {
        val index=shots.indexOfFirst { abs(it.x-x)<(if(it.kind=="trunk").095f else if(it.kind=="tail").065f else .045f) && it.y in feet-.015f..feet+.14f }
        if(index<0)return null
        val shot=shots[index]
        if(reflectFire && shot.kind=="fire"){shot.dir=-shot.dir;shot.x=x+shot.dir*.055f;shot.vy=.50f;return null}
        if(shot.kind!="boomerang")freeShots.add(shots.removeAt(index))
        return shot.kind
    }
    fun hitEnemy(x:Float,feet:Float)=impact(x,feet)!=null
    var targetX=0f
    var targetY=0f
    var iceTime=0f
    val waterX get()=station*Terraces.LENGTH+2.04f
    val chasm get()=reward in listOf(4,5,8,14,16,17)
    fun inWater(x:Float)=abs(x-waterX)<.12f
    var wet=run.optBoolean("wet$station")
    var lit=run.optBoolean("lit$station")
    private var wheel=0f
    fun changeMechanism(water:Boolean){
        if(water){wet=true;lit=false;run.put("wet$station",true).put("lit$station",false)}
        else {lit=true;run.put("lit$station",true)}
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
        if(remaining>0){run.put("powerSeconds",remaining-dt);if(remaining<=dt && power in 17..19){hatAt=waterX+.35f;hatKind=power;run.put("hatAt",hatAt.toDouble()).put("hatKind",hatKind)}
            if(remaining<=dt)run.put("trailPower",run.optInt("previousTrailPower",-1).takeUnless {it in listOf(2,10,17,18,19)} ?: -1)}
        if(wet)wheel=(wheel+dt*130)%360
        time+=dt
        cooldown=(cooldown-dt).coerceAtLeast(0f)
        iceTime=(iceTime-dt).coerceAtLeast(0f)
        val iterator=shots.iterator()
        while(iterator.hasNext()){
            val shot=iterator.next()
            shot.life-=dt
            val px=shot.x
            when(shot.kind){
                "boomerang"->{
                    if(shot.life<2.52f)shot.returning=true
                    if(shot.returning){
                        shot.x+=(targetX-shot.x).coerceIn(-dt,dt)
                        shot.y+=(targetY+.05f-shot.y)*minOf(1f,7*dt)
                        if(abs(targetX-shot.x)<.025f && abs(targetY+.05f-shot.y)<.05f)shot.life=0f
                    }else shot.x+=shot.dir*dt*(.4f+3f-shot.life)
                }
                "bubble"->{shot.x+=shot.dir*dt*(.24f+.09f*sin(shot.life*8));shot.y+=dt*.065f}
                "tail","claw","trunk"->{shot.x=targetX+shot.dir*.045f;shot.y=targetY+.055f}
                else->{
                    shot.x+=shot.dir*dt*.76f;shot.vy-=3.7f*dt;shot.y+=shot.vy*dt
                    val floor=if(shot.kind=="ice" && inWater(shot.x))0f else surface(shot.x)
                    if(floor>terrain.height(px)+.01f && shot.y<floor)shot.life=0f
                    if(shot.y<=floor){
                        if(shot.kind in listOf("ice","fire")){shot.y=floor+.002f;shot.vy=-.6f*shot.vy}
                        else shot.life=0f
                        if(shot.kind=="ice" && inWater(shot.x))iceTime=3f
                    }
                    if(abs(shot.x-waterX-.18f)<.05f){
                        if(shot.kind=="water")changeMechanism(true)
                        if(shot.kind=="fire")changeMechanism(false)
                    }
                }
            }
            if(shot.kind in listOf("ice","fire","spark") && blocksShot(shot.x,shot.y))shot.life=0f
            if(shot.life<=0f){iterator.remove();freeShots.add(shot)}
        }
    }

    private val age get() = run.optDouble("dropAge",0.0).toFloat()
    private fun dropX() = (if(reward==3) greenX else centers[selected])+.065f*sin(age*1.9f)
    val greenX get()=station*Terraces.LENGTH+1.46f
    private fun dropY(): Float {
        val t = age
        val floor = surface(dropX())
        return max(floor,blockBottom(selected)+.095f+.5f*t-1.05f*t*t)
    }

    val powerNames = "超级蘑菇 火焰花 无敌星 绿蘑菇 披风 狸猫装 冰之花 回旋镖花 螺旋桨蘑菇 企鹅装 巨型蘑菇 迷你蘑菇 双樱桃 超级铃铛 超级橡果 大象果 泡泡花 飞行帽 金属帽 隐身帽".split(" ")
    val powerHints=listOf("跳起顶碎砖块","按火球键发射","冲刺碰敌，闪烁加快时即将结束","增加一颗心","助跑起跳，按住上键飞行、下键俯冲","甩尾攻击，空中按住跳缓降，下键化为石像",
        "投冰球冻住敌人，推冰块或踩上去","投出后绕到敌人另一侧，让回旋镖飞回来","空中再按跳跃上升","冰面可急停，水中按上键游泳","走过砖块和管道即可撞碎","从绿色管道底部穿过",
        "左右和跳跃同时控制分身，一起踩下两个踏板","贴墙按上键攀爬，空中扑抓","按住跳滑翔，贴墙再跳可蹬开","水中按下键吸水，再喷水浇灌","发射泡泡困敌，空中再跳自浮",
        "上下左右和远近控制飞行，拖动调整朝向，⟳ 翻滚","沿水底前进，可抵挡伤害","直接穿过紫色屏障")
    val powerIcons = "🍄 🌻 ⭐ 🍄 🪶 🍃 ❄️ 🪃 🚁 🐧 🍄 🍄 🍒 🔔 🌰 🐘 🫧 🪽 🪖 🎩".split(" ")
    val reward = if(run.optBoolean("bridge")) 4 else kotlin.random.Random(run.getInt("layoutSeed") xor (station*4789)).nextInt(powerNames.size)
    val gateX get()=station*Terraces.LENGTH+2.54f
    val gatePresent get()=answered && reward in listOf(10,11,19) && !run.optBoolean("gateOpen$station")
    fun passGate(at:Float,feet:Float,radius:Float):Boolean {
        if(!gatePresent || abs(at-gateX)>.037f+radius || feet>=surface(gateX)+.16f)return true
        if(power==19 || power==11 && feet<surface(gateX)+.04f)return true
        if(power==10){
            run.put("gateOpen$station",true);return true
        }
        return false
    }
    private var hatAt=run.optDouble("hatAt",Double.NaN).toFloat()
    private var hatKind=run.optInt("hatKind",-1)
    fun recoverHat(at:Float,feet:Float):Boolean{
        if(!hatAt.isFinite() || abs(at-hatAt)>.04f || feet>surface(at)+.10f)return false
        grant(hatKind);hatAt=Float.NaN;run.remove("hatAt");return true
    }
    val power get()=run.optInt("trailPower",-1)
    val protected get()=power in listOf(2,10,18)
    fun claimPower()=grant(reward)
    private fun grant(reward:Int){
        if(reward==3)run.put("hearts",run.optInt("hearts",3)+1)
        else {
            if(reward==0 && power>=0 && power!=11)return
            run.put("previousTrailPower",power)
            run.put("trailPower",reward)
            run.put("powerSeconds",if(reward in listOf(2,10,17,18,19))9.0 else -1.0)
            run.put("flower",reward==1)
            if(reward in listOf(1,6,7,9,15,16))run.put("gun",true)
        }
    }

    fun updateDrop(dt: Float,x: Float,y: Float,body: Float): Boolean {
        if (!run.exploring() || run.optBoolean("collected") || reward==3 && !run.optBoolean("greenBrick$station")) return false
        run.put("dropAge",(age+dt).toDouble())
        return age>.25f && abs(dropX()-x)<.046f && y<dropY()+.083f && y+body>dropY()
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

        }
        if (!run.optBoolean("gun")) {
            val gx=sx(gunX); val gy=ground-h*.04f
            ink.color=0xff25475f.toInt()
            c.drawRoundRect(gx-h*.035f,gy-h*.012f,gx+h*.038f,gy+h*.012f,h*.008f,h*.008f,ink)
            c.drawRoundRect(gx-h*.024f,gy,gx-h*.009f,gy+h*.033f,h*.006f,h*.006f,ink)
            ink.color=0xff61e6ff.toInt()
            c.drawCircle(gx+h*.03f,gy,h*.011f,ink)
        }
        if(answered && chasm && !run.optBoolean("helper") && !run.optBoolean("bridge")){
            ink.color=0xff344954.toInt();c.drawRect(sx(waterX-.12f),ground,sx(waterX-.022f),h,ink)
            c.drawRect(sx(waterX+.022f),ground,sx(waterX+.12f),h,ink)
        }
        if(answered && chasm && (run.optBoolean("helper") || run.optBoolean("bridge"))){
            val y=ground-terrain.height(waterX)*h
            ink.color=0xff24596e.toInt()
            c.drawRect(sx(waterX-.12f),y,sx(waterX+.12f),h,ink)
            repeat(12){i->
                ink.color=if(i/3%2==0)0xffcb8743.toInt() else 0xfff0b467.toInt()
                val left=waterX-.12f+i*.02f
                c.drawRect(sx(left),y,sx(left+.019f),y+h*.045f,ink)
            }
        }
        if(answered && reward==18){
            ink.color=0xffe1f4ff.toInt();ink.textSize=h*.065f
            for(i in 0..3)c.drawText("≋",sx(waterX-.15f+i*.08f-(time*.08f)%.08f),ground-h*.11f,ink)
        }
        if(gatePresent){
            val foot=ground-surface(gateX)*h
            ink.color=if(reward==19)0x889381cd.toInt() else 0xff419850.toInt()
            c.drawRect(sx(gateX-.037f),foot-.16f*h,sx(gateX+.037f),foot-(if(reward==11).043f else 0f)*h,ink)
        }
        if(hatAt.isFinite()){ink.color=Color.WHITE;ink.textSize=h*.085f;c.drawText(powerIcons[hatKind],sx(hatAt),ground-surface(hatAt)*h,ink)}
        if(answered && reward in listOf(1,6,9,15,18)){
            ink.color=if(iceTime>0)0xffbaf3ff.toInt() else 0xff58aaca.toInt()
            c.drawRoundRect(sx(waterX-.12f),ground-h*.018f,sx(waterX+.12f),ground+h*.11f,h*.012f,h*.012f,ink)
            ink.color=Color.WHITE;ink.textSize=h*.07f
            c.drawText(if(wet)"🌻" else if(lit || reward==15)"🔥" else "🌱",sx(waterX+.18f),ground,ink)
            if(reward==15){val center=sx(waterX+.23f);c.save();c.rotate(wheel,center,ground-.025f*h);c.drawText("☸",center-.025f*h,ground,ink);c.restore()}
        }
        for (shot in shots) {
            val px = sx(shot.x);val py = ground-shot.y*h
            val icon=when(shot.kind){"fire"->"🔥";"ice"->"❄";"boomerang"->"🪃";"water"->"💧";"bubble"->"🫧";"spark"->"";else->"💥"}
            if(icon.isNotEmpty()){ink.color=Color.WHITE;ink.textSize=h*.055f;c.drawText(icon,px,py,ink);continue}
            ink.color=0x9070e7ff.toInt();c.drawCircle(px,py,h*.023f,ink)
            ink.color=0xffffed9a.toInt();c.drawCircle(px,py,h*.013f,ink)
        }
        if (run.exploring() && !run.optBoolean("collected") && (reward!=3 || run.optBoolean("greenBrick$station")))
            { ink.textSize=h*.09f; c.drawText(powerIcons[reward],sx(dropX())-h*.045f,ground-dropY()*h,ink) }
    }
}
