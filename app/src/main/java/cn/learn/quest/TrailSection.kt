package cn.learn.quest

import android.graphics.Canvas
import android.graphics.Paint
import org.json.JSONObject
import kotlin.math.*
import kotlin.random.Random

internal data class TrailSpeaker(val id:String,val x:Float,val feet:Float)
internal fun selectTrailGuides(residents:List<TrailSpeaker>,seed:Int,station:Int):List<String> =
    residents.map {it.id}.distinct().shuffled(Random(seed xor (station*1181))).take(2)

internal fun nearbyTrailGuide(residents:List<TrailSpeaker>,guides:List<String>,x:Float,feet:Float):TrailSpeaker? =
    residents.filter {it.id in guides && abs(it.x-x)<.11f && abs(it.feet-feet)<.05f}
        .minByOrNull {abs(it.x-x)}

internal class TrailSection(private val run:JSONObject,private val terrain:Terraces,occupied:List<Float>){
    private val station=run.getInt("index")
    private val base=station*Terraces.LENGTH
    private val state=run.optJSONObject("section$station") ?: JSONObject().also { run.put("section$station",it) }
    val kind=(0..5).shuffled(Random(run.getInt("layoutSeed")))[station%6]
    val center=state.optDouble("center",Double.NaN).takeIf {it.isFinite()}?.toFloat() ?:
        (0..55).map {base+1.58f+it*.02f}.maxBy { pos ->
            (occupied.minOfOrNull {abs(pos-it)} ?: 1f) - if(terrain.decksAt(pos).any {it.overlaps(pos,.10f)}) .3f else 0f
        }.also {state.put("center",it.toDouble())}
    val speaker get()=TrailSpeaker(names[kind],center-.12f,terrain.height(center-.12f))
    private val bonusKind=Math.floorMod(kind,3)
    private val bonusX=if(center<base+2.16f) center+.23f else center-.23f
    private val bonusFloor=terrain.height(bonusX)
    private var blueUntil=state.optDouble("blueUntil",-1.0).toFloat()
    private var bonusMask=state.optInt("bonusMask")
    private val floor=terrain.height(center)
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{textAlign=Paint.Align.CENTER}
    private var time=state.optDouble("time",0.0).toFloat()
    private var mask=state.optInt("coins")
    /** 站点小道具（红蘑菇/齿轮/木头/音符）被人物碰过即收走，状态随 run 持久化。 */
    private var propTaken=state.optBoolean("propTaken")
    private var celebration=0f
    var tone=R.raw.toy_bell
        private set
    private var unlocked=state.optBoolean("open")
    private val running get()=run.exploring()
    private val top get()=floor+if(kind==4).09f else .16f
    private fun platform(t:Float)=center+when(kind){2->if(unlocked) sin(t*1.8f)*.085f else 0f;4->sin(t*1.4f)*.085f;else->.06f}
    private val hasPlatform get()=running && (kind in listOf(1,2,4) || unlocked && kind in listOf(0,3))
    enum class Prize(val icon:String){ STAR("⭐"), MUSHROOM("🍄"), BOMB("💣"), MONSTER("👾") }
    private data class Drop(val kind:Prize,var x:Float,var y:Float,var vy:Float,var direction:Int)
    private val drops=mutableListOf<Drop>()
    init {
        state.optJSONArray("drops")?.let { saved ->
            for(i in 0 until saved.length()){
                val item=saved.getJSONObject(i)
                drops.add(Drop(Prize.valueOf(item.getString("kind")),item.getDouble("x").toFloat(),
                    item.getDouble("y").toFloat(),item.getDouble("vy").toFloat(),item.getInt("dir")))
            }
        }
    }
    val bricks = buildList {
        if (running && kind in listOf(0,2,3)) add(TrailBrick(center-.025f, floor+.22f, .078f,
            { if (unlocked) "▪" else if (kind==2) "⚙" else "🧱" }) {
            unlocked=true
            state.put("open",true)
        })
        if (run.exploring()) {
            val rng=Random(run.getInt("layoutSeed") xor (station*1181) xor 0x49ab)
            val count=rng.nextInt(3,7)
            val empty=(0 until count).shuffled(rng).take(rng.nextInt(1,count)).toSet()
            for (slot in 0 until count) {
                val nominal=base+1.40f+slot*(1.39f/(count-1))
                val x=(0..12).map { nominal+(it-6)*.012f }.minBy { candidate ->
                    val blocked=occupied.any { abs(candidate-it)<.075f } || abs(candidate-center)<.11f
                    (if (blocked) 1f else 0f)+abs(candidate-nominal)
                }
                val support=terrain.decksAt(x).filter { it.overlaps(x,.045f) }.maxOfOrNull { it.top } ?: terrain.height(x)
                val key="goldHits$slot"
                val limit=if (slot in empty || run.has("outcomes") && slot%2==0) 1 else 4
                lateinit var brick:TrailBrick
                val starKey="runningStar$slot"
                brick=TrailBrick(x,support+.235f,.077f,{ if(state.optInt(key)>=limit) "▪" else if(limit==4 && run.has("outcomes")) "×4" else "?" },true) { facing ->
                    val hits=state.optInt(key)
                    if (hits<limit) {
                        state.put(key,hits+1)
                        if (slot !in empty) {
                            if(hits==3){
                                val direction=if(facing<0)-1 else 1
                                val prize=Prize.entries[Math.floorMod(run.getInt("layoutSeed")+station+slot,Prize.entries.size)]
                                drops.add(Drop(prize,x,brick.top,.65f,direction))
                            }else{
                                run.put("interactionPoints",run.optInt("interactionPoints")+1)
                                brick.popPrize("🪙")
                            }
                        }
                    }
                }
                if(state.has(starKey)){
                    val age=(time-state.getDouble(starKey).toFloat()).coerceAtLeast(0f)
                    val dir=state.optInt("starDirection$slot",1)
                    val span=Terraces.LENGTH-.24f
                    val left=base+.16f
                    val phase=(((x-left+dir*age*.105f)%(2*span))+2*span)%(2*span)
                    val pos=left+span-abs(span-phase)
                    drops.add(Drop(Prize.STAR,pos,maxOf(terrain.height(pos),brick.top+.65f*age-1.7f*age*age),
                        (.65f-3.4f*age).coerceAtLeast(-2f),if(phase<span)dir else -dir))
                    state.remove(starKey);state.remove("starDirection$slot")
                }
                add(brick)
            }
        }
    }
    fun drawDrops(c:Canvas,dt:Float,camera:Float,w:Float,h:Float,ground:Float,
                  hero:Float,feet:Float,body:Float,surface:(Float)->Float,onContact:(Prize,Float)->Unit){
        val iter=drops.iterator()
        while(iter.hasNext()){
            val drop=iter.next()
            val next=drop.x+drop.direction*dt*.105f
            if(next !in base+.16f..base+Terraces.LENGTH-.08f || surface(next)>drop.y+.005f)
                drop.direction=-drop.direction
            else drop.x=next
            val old=drop.y
            drop.vy-=3.4f*dt
            val falling=old+drop.vy*dt
            val deck=terrain.landing(drop.x,.012f,old,falling)
            drop.y=maxOf(surface(drop.x),landing(drop.x,old,deck))
            val landed=drop.vy<=0 &&
                (drop.y>falling || standing(drop.x,drop.y) || drop.y==surface(drop.x))
            if(landed)drop.vy=0f
            paint.color=-1;paint.textSize=h*.07f
            c.drawText(drop.kind.icon,(drop.x-camera)*w,ground-drop.y*h,paint)
            if(drop.y<-.42f){iter.remove();continue}
            if(landed && abs(hero-drop.x)<.04f && feet<=drop.y+.06f && feet+body>=drop.y){
                iter.remove()
                onContact(drop.kind,drop.y+.06f)
            }
        }
    }
    fun standing(x:Float,feet:Float)=hasPlatform && abs(x-platform(time))<.063f && abs(feet-top)<.002f
    fun advance(dt:Float,x:Float,feet:Float):Float{
        if(!running)return 0f
        val riding=standing(x,feet);val old=platform(time)
        time+=dt;celebration=max(0f,celebration-dt)
        val belt=if(bonusKind==1 && abs(x-bonusX)<.09f && abs(feet-bonusFloor)<.005f) dt*.085f else 0f
        return belt+if(riding)platform(time)-old else 0f
    }
    fun save(){
        state.put("time",time.toDouble())
        state.put("drops",org.json.JSONArray().apply { for(d in drops)put(JSONObject()
            .put("kind",d.kind.name).put("x",d.x.toDouble()).put("y",d.y.toDouble())
            .put("vy",d.vy.toDouble()).put("dir",d.direction)) })
    }
    fun landing(x:Float,from:Float,to:Float)=if(hasPlatform && abs(x-platform(time))<.063f && from>=top && to<=top) top else to
    fun spring(x:Float,feet:Float)=running && kind==1 && !propTaken && abs(x-center)<.08f && abs(feet-floor)<.025f
    fun frame(c:Canvas,camera:Float,w:Float,h:Float,g:Float,x:Float,before:Float,feet:Float,body:Float):Boolean{
        if(!running || abs(center-camera-.5f)>.8f)return false
        fun icon(s:String,pos:Float,alt:Float,size:Float){paint.color=-1;paint.textSize=h*size;c.drawText(s,(pos-camera)*w,g-alt*h,paint)}
        val npc=speaker
        icon(icons[kind],npc.x,npc.feet+.004f*sin(time*3),.105f)
        var changed=false
        when(kind){
            0->{
                val roll=(time%2.8f)/2.8f
                val px=if(unlocked) center+.06f-.18f*roll else center+.12f-.22f*roll
                icon("🌰",px,if(unlocked) floor+.16f*(1-roll) else terrain.height(px)+.01f,.06f)
                if(unlocked) icon("🛒",npc.x,npc.feet,.085f)
            }
            1->{if(!propTaken)icon("🍄",center,floor,.10f);icon(if(mask!=0)"🚩" else "🔔",center+.12f,floor+.15f,.06f)}
            2->{if(!propTaken){val px=(center+.14f-camera)*w;val py=g-(floor+.18f)*h
                c.save();c.rotate(if(unlocked) time*100 else 0f,px,py)
                paint.color=0xffe8b96f.toInt()
                for(i in 0..3){c.drawRoundRect(px,py-h*.01f,px+h*.09f,py+h*.014f,4f,4f,paint);c.rotate(90f,px,py)};c.restore()}}
            3->{if(!propTaken)icon("🪵",center+.15f,floor,.14f);if(unlocked)for(i in 0..3)icon("✨",center+i*.04f,floor+.19f+.015f*sin(time+i),.04f)}
            4->{icon("🌊",center,floor,.10f);for(i in 0..2){val dive=celebration-i*.16f;if(dive !in .22f.. .68f)icon("💧",center+.08f+i*.042f,floor+.012f*sin(time*2+i),.044f) else icon("🫧",center+.08f+i*.042f,floor,.035f)}}
            5->{if(!propTaken)icon("🎵",center+.16f,floor+.16f+.02f*sin(time*3),.07f)}
        }
        if(hasPlatform){val px=(platform(time)-camera)*w;paint.color=0xff87572f.toInt()
            c.drawRoundRect(px-w*.063f,g-top*h,px+w*.063f,g-top*h+h*.025f,6f,6f,paint)}
        for(i in 0..2){
            val bit=1 shl i
            if(mask and bit!=0)continue
            val px=center+(i-1)*.075f;val yy=floor+.13f+if(i==1).09f else .03f
            icon(if(kind==5)"🔔" else "🪙",px,yy,.047f)
            if(abs(x-px)<.034f && feet<yy && feet+body>yy-.046f){
                celebration=1.4f;tone=if(kind==5) listOf(R.raw.toy_flutter,R.raw.toy_bell,R.raw.item_chime)[i] else R.raw.toy_bell
                mask=mask or bit;state.put("coins",mask)
                run.put("interactionPoints",run.optInt("interactionPoints")+1);changed=true
            }
        }
        // 站点小道具：人物一碰即收走——红蘑菇补一颗心（满 4 心时改计互动分），
        // 齿轮/木头/音符计 1 点互动分；音效与存档沿用金币同一条返回通道。
        if(!propTaken){
            val propX=when(kind){1->center;2->center+.14f;3->center+.15f;5->center+.16f;else->Float.NaN}
            val propY=when(kind){1->floor;2->floor+.18f;3->floor;5->floor+.16f;else->Float.NaN}
            if(!propX.isNaN() && abs(x-propX)<.052f && feet<propY+.05f && feet+body>propY-.1f){
                propTaken=true;state.put("propTaken",true)
                if(kind==1 && run.optInt("hearts",3)<4){
                    run.put("hearts",run.optInt("hearts",3)+1);tone=R.raw.item_chime
                } else {
                    run.put("interactionPoints",run.optInt("interactionPoints")+1);tone=R.raw.toy_bell
                }
                changed=true
            }
        }
        fun collect(bit:Int,points:Int){
            bonusMask=bonusMask or bit;state.put("bonusMask",bonusMask)
            run.put("interactionPoints",run.optInt("interactionPoints")+points)
            tone=R.raw.item_chime;changed=true
        }
        when(bonusKind){
            0 -> {
                val plate=bonusFloor+.045f
                icon(if(time<blueUntil)"🔵" else "🔘",bonusX,bonusFloor,.074f)
                if(bonusMask!=7 && abs(x-bonusX)<.05f && before>plate && feet<=plate && time>=blueUntil){
                    blueUntil=time+6f;state.put("blueUntil",blueUntil.toDouble());changed=true
                }
                if(time<blueUntil) for(i in 0..2){
                    val bit=1 shl i
                    if(bonusMask and bit!=0)continue
                    val px=bonusX+(i-1)*.07f;val alt=terrain.height(px)+.12f+i*.035f
                    icon("🔷",px,alt,.045f)
                    if(abs(x-px)<.035f && feet<alt && feet+body>=alt-.04f)collect(bit,1)
                }
            }
            1 -> {
                val px=(bonusX-camera)*w;val py=g-bonusFloor*h
                paint.color=0xff426b67.toInt()
                c.drawRoundRect(px-.09f*w,py,px+.09f*w,py+.025f*h,5f,5f,paint)
                for(i in 0..3)icon("›",bonusX-.083f+(i+(time*2)%1)*.043f,bonusFloor,.052f)
                val prizeX=bonusX+.11f;val alt=terrain.height(prizeX)+.19f
                if(bonusMask==0){
                    icon("⭐",prizeX,alt,.06f)
                    if(abs(x-prizeX)<.04f && feet<alt && feet+body>=alt-.05f)collect(1,2)
                }
            }

        }
        return changed
    }
    companion object{
        val names=listOf("松鼠","蜗牛","鼹鼠","萤火虫","鸭妈妈","小鸟")
        val icons=listOf("🐿️","🐌","🦫","✨","🦆","🐦")
    }
}
