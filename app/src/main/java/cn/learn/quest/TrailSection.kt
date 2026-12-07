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
    private var celebration=0f
    var tone=R.raw.toy_bell
        private set
    private var unlocked=state.optBoolean("open")
    private val running get()=run.has("correct")
    private val top get()=floor+if(kind==4).09f else .16f
    private fun platform(t:Float)=center+when(kind){2->if(unlocked) sin(t*1.8f)*.085f else 0f;4->sin(t*1.4f)*.085f;else->.06f}
    private val hasPlatform get()=running && (kind in listOf(1,2,4) || unlocked && kind in listOf(0,3))
    fun standing(x:Float,feet:Float)=hasPlatform && abs(x-platform(time))<.063f && abs(feet-top)<.002f
    fun advance(dt:Float,x:Float,feet:Float):Float{
        if(!running)return 0f
        val riding=standing(x,feet);val old=platform(time)
        time+=dt;celebration=max(0f,celebration-dt)
        val belt=if(bonusKind==1 && abs(x-bonusX)<.09f && abs(feet-bonusFloor)<.005f) dt*.085f else 0f
        return belt+if(riding)platform(time)-old else 0f
    }
    fun save(){state.put("time",time.toDouble())}
    fun landing(x:Float,from:Float,to:Float)=if(hasPlatform && abs(x-platform(time))<.063f && from>=top && to<=top) top else to
    fun spring(x:Float,feet:Float)=running && kind==1 && abs(x-center)<.08f && abs(feet-floor)<.025f
    fun frame(c:Canvas,camera:Float,w:Float,h:Float,g:Float,x:Float,before:Float,feet:Float,body:Float):Boolean{
        if(!running || abs(center-camera-.5f)>.8f)return false
        fun icon(s:String,pos:Float,alt:Float,size:Float){paint.color=-1;paint.textSize=h*size;c.drawText(s,(pos-camera)*w,g-alt*h,paint)}
        val npc=speaker
        icon(icons[kind],npc.x,npc.feet+.004f*sin(time*3),.105f)
        var changed=false
        val block=center-.025f
        if(kind in listOf(0,2,3)){
            val bottom=floor+.22f
            icon(if(unlocked)"🟫" else listOf("🧱","","⚙️","🧱")[kind],block,bottom,.078f)
            if(!unlocked && abs(x-block)<.048f && feet>before && before+body<=bottom && feet+body>=bottom){
                unlocked=true;state.put("open",true);changed=true
            }
        }
        when(kind){
            0->{
                val roll=(time%2.8f)/2.8f
                val px=if(unlocked) center+.06f-.18f*roll else center+.12f-.22f*roll
                icon("🌰",px,if(unlocked) floor+.16f*(1-roll) else terrain.height(px)+.01f,.06f)
                if(unlocked) icon("🛒",npc.x,npc.feet,.085f)
            }
            1->{icon("🍄",center,floor,.10f);icon(if(mask!=0)"🚩" else "🔔",center+.12f,floor+.15f,.06f)}
            2->{val px=(center+.14f-camera)*w;val py=g-(floor+.18f)*h
                c.save();c.rotate(if(unlocked) time*100 else 0f,px,py)
                paint.color=0xffe8b96f.toInt()
                for(i in 0..3){c.drawRoundRect(px,py-h*.01f,px+h*.09f,py+h*.014f,4f,4f,paint);c.rotate(90f,px,py)};c.restore()}
            3->{icon("🪵",center+.15f,floor,.14f);if(unlocked)for(i in 0..3)icon("✨",center+i*.04f,floor+.19f+.015f*sin(time+i),.04f)}
            4->{icon("🌊",center,floor,.10f);for(i in 0..2){val dive=celebration-i*.16f;if(dive !in .22f.. .68f)icon("🐥",center+.08f+i*.042f,floor+.012f*sin(time*2+i),.044f) else icon("🫧",center+.08f+i*.042f,floor,.035f)}}
            5->icon("🎵",center+.16f,floor+.16f+.02f*sin(time*3),.07f)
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
            2 -> {
                val bottom=bonusFloor+.25f
                val hits=Integer.bitCount(bonusMask)
                icon(if(hits==3)"🟫" else "🟨",bonusX,bottom,.085f)
                if(hits<3){
                    icon("?",bonusX,bottom+.018f,.04f)
                    if(abs(x-bonusX)<.045f && feet>before && before+body<=bottom && feet+body>=bottom){
                        collect(1 shl hits,if(hits==2)3 else 1);celebration=1f
                    }
                }
                if(celebration>0f && hits>0)icon(if(hits==3)"⭐" else "🪙",bonusX,bottom+.08f+(1-celebration)*.08f,.055f)
            }
        }
        return changed
    }
    companion object{
        val names=listOf("松鼠","蜗牛","鼹鼠","萤火虫","鸭妈妈","小鸟")
        val icons=listOf("🐿️","🐌","🦫","✨","🦆","🐦")
    }
}
