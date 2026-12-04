package cn.learn.quest

import android.graphics.*
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

/** Consecutive invitations share the same stage. Positions are expressed in a 1000 × 500 play area. */
private enum class Gesture { POSITION, POINT, TRACE, HOLD, CATCH, RHYTHM, TURN }
private data class Beat(val hint:String,val tool:String,val target:String,val gesture:Gesture)
private fun beat(h:String,a:String,b:String,g:Gesture=Gesture.POSITION)=Beat(h,a,b,g)
private val episodes=listOf(
    listOf(beat("挪动板下的树墩，给熊选一个起跳点","🪵","🍃"),beat("按一下板端，让熊去够树枝","🐾","💌",Gesture.POINT)),
    listOf(beat("提着灯走，狐狸会跟着你","🏮","🦊"),beat("把灯送到萤火虫旁，照亮回家的路","🏮","✨")),
    listOf(beat("敲邮筒编一句节奏，停一下听兔子回敲","📮","🐰",Gesture.RHYTHM)),
    listOf(beat("按住泥地探听，看哪簇草在抖","👂","🌱",Gesture.HOLD),beat("推开颤动的落叶，给小鼠开门","🍂","🐭")),
    listOf(beat("拉低树枝，松手让猴子抛信","🌿","💌"),beat("拖篮子接信，松鼠也来帮忙","🧺","✉️",Gesture.CATCH)),
    listOf(beat("选一片叶子，拖到想印的位置","🍁","📜"),beat("沿纸面擦一擦，叶纹会留在指尖经过的地方","🌿","📜",Gesture.TRACE),beat("揭起纸角，挂到晾绳上","📜","🧵")),
    listOf(beat("把竹槽倾向水轮，按稳让轮子转起来","🎋","⚙️",Gesture.HOLD),beat("闸门开了，把水引到鸭池","🎋","🦆")),
    listOf(beat("推纸船下水，水獭在等你","⛵","🌊"),beat("顺着河面划桨，经过芦苇接青蛙","🛶","🐸",Gesture.TRACE)),
    listOf(beat("点一片荷叶，请第一位领唱","🪷","🐸",Gesture.POINT),beat("把另一片荷叶拖近领唱，听两只蛙合唱","🪷","🎶")),
    listOf(beat("拖灯靠近幕布，让影钳够到月亮","🕯️","🌙"),beat("把灯拉远，帮小螃蟹藏进贝壳","🕯️","🐚")),
    listOf(beat("按住漏口，让另一股水敲锅盖","💦","🍳",Gesture.HOLD),beat("换个喷口，河狸拿勺子来伴奏","💧","🥄",Gesture.RHYTHM)),
    listOf(beat("移动浮叶给白鹭取景","🪷","🪶"),beat("划出水纹，松手留下这一刻","🌊","🪿",Gesture.TRACE)),
    listOf(beat("拨动风车，吹开围巾看看是谁","🌬️","🧣",Gesture.TURN),beat("替模特把围巾搭上肩","🧣","🐱")),
    listOf(beat("把云托到鸟巢，接小鸟上来","☁️","🪺"),beat("带小鸟升到风铃旁","🐦","🔔")),
    listOf(beat("拖绳瞄准，松手让野猪起跑","🪢","🧺"),beat("给小鸡让条路，再选一组筐","🐥","🍎")),
    listOf(beat("牵着飘带画条路，松手让小马追上带尾","🎀","🐴",Gesture.TRACE)),
    listOf(beat("把围巾递给小狗闻一闻","🧣","🐶"),beat("带它找草堆，留意耳边的线索","🐾","🌾")),
    listOf(beat("敲树洞，等邻居开窗","🪵","🐿️",Gesture.POINT),beat("沿树枝送坚果到另一户","🌰","🦉")),
    listOf(beat("摇树枝让苹果落下，再拖碗去接","🌳","🍎",Gesture.TRACE),beat("接苹果！小猪崽会把漏果抛回来","🥣","🍎",Gesture.CATCH)),
    listOf(beat("按住吸气，朝树林或山洞松手","📣","⛰️",Gesture.HOLD)),
    listOf(beat("拨转灯罩，把蛇影拼进月牙或伞面","🏮","🌙",Gesture.TURN)),
    listOf(beat("在夜空摆第一朵光花","🌼","✨"),beat("把第二朵放到另一个位置","🪷","✨"),beat("点指挥棒，最后一拍由你补上","🪄","🎆",Gesture.POINT)),
    listOf(beat("选玉米或蘑菇递给獾","🌽","🦡"),beat("沿锅边划圈搅汤","🥄","🍲",Gesture.TURN),beat("把热汤推到食客面前","🥣","🐻")),
    listOf(beat("左右摇手柄，亲手翻看这一路的作品","🎞️","🎥",Gesture.TURN))
)

internal class ClearingView(private val app:Main,private val run:JSONObject,private val sceneId:Int):View(app) {
    private val scene=clearings[sceneId]
    private val steps=episodes[sceneId]
    private val key="art"+run.getInt("index")+"_"+sceneId
    private val state=run.optJSONObject(key+"studio") ?: JSONObject().also { run.put(key+"studio",it) }
    private var phase=state.optInt("phase").coerceIn(steps.indices)
    private val step get()=steps[phase]
    private val variant=run.optInt("variationclearing"+run.getInt("index"))
    private var x=state.optInt("x",380).toFloat()
    private var y=state.optInt("y",305).toFloat()
    private var held=false
    private var down=0L
    private var distance=0f
    private var lastX=x
    private var lastY=y
    private var started=SystemClock.uptimeMillis()
    private var elapsed=state.optDouble("flight",0.0).toFloat()
    private var frame=0L
    private var reaction=""
    private var until=0L
    private var lastTap=0L
    private var echoUntil=0L
    private val notes=ArrayDeque<Pair<Long,Boolean>>()
    private val rhythm=mutableListOf<Pair<Long,Boolean>>()
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign=Paint.Align.CENTER }
    private val lines get()=state.optJSONArray("lines") ?: JSONArray().also { state.put("lines",it) }
    private val gallery=(0 until run.getJSONArray("items").length()).mapNotNull { i ->
        val n=run.optInt("clearing$i",-1); val k="art${i}_$n"
        if(n in 0..22 && run.has(k)) Triple(n,run.optString(k),run.optJSONObject(k+"print") ?: run.optJSONObject(k+"studio")) else null
    }
    private var film=state.optInt("film").toFloat()
    private val targetX get()= if((phase+variant)%2==0) 710f else 290f
    private val targetY get()=if(sceneId==13 && phase==1) 190f else 305f
    private fun sound(high:Boolean)=app.gameAudio.play(if(high) R.raw.toy_bell else R.raw.toy_flutter)
    fun save() {
        state.put("phase",phase).put("x",x.toInt()).put("y",y.toInt()).put("film",film.toInt()).put("flight",elapsed.toDouble())
        app.data.edit().putString("run",run.toString()).apply()
    }
    private fun respond(s:String) { reaction=s; until=SystemClock.uptimeMillis()+1150 }
    private fun finish(result:String) {
        val selected=scene.souvenirs.split(' ')[if(x<500) 0 else 1]
        state.put("px$phase",x.toInt()).put("py$phase",y.toInt())
        phase=(phase+1)%steps.size
        if(phase==0 && sceneId!=23) {
            run.put(key,selected); state.put("finished",state.optInt("finished")+1)
            run.put(key+"print",JSONObject(state.toString()))
        }
        elapsed=0f; sound(phase==0); respond(result); save()
    }
    override fun performClick():Boolean { super.performClick(); return true }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        val time=SystemClock.uptimeMillis()
        x=(e.x/width*1000).coerceIn(45f,955f); y=(e.y/height*500).coerceIn(108f,405f)
        when(e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                held=true; down=time; distance=0f; lastX=x; lastY=y
                if(step.gesture==Gesture.TRACE && sceneId in listOf(5,11,15)) state.put("lines",JSONArray())
            }
            MotionEvent.ACTION_CANCEL -> { held=false; save(); return true }
        }
        if(held) {
            val dx=x-lastX; val dy=y-lastY
            distance+=hypot(dx,dy)
            if(sceneId==23 && gallery.isNotEmpty()) film=(film+dx/110).coerceIn(0f,gallery.lastIndex.toFloat())
            if(step.gesture==Gesture.TRACE && lines.length()<240 && (lines.length()==0 || abs(dx)+abs(dy)>2))
                lines.put(x.toInt()*1000+y.toInt())
            lastX=x; lastY=y
        }
        if(e.actionMasked==MotionEvent.ACTION_UP) {
            held=false; performClick()
            val near=abs(x-targetX)<150 && abs(y-targetY)<115
            when(step.gesture) {
                Gesture.CATCH -> save() // Fruit and mail collide with the basket during flight.
                Gesture.RHYTHM -> {
                    if(time-lastTap>1500) rhythm.clear()
                    rhythm.add(time to (x>500)); if(rhythm.size>8) rhythm.removeAt(0)
                    notes.clear(); rhythm.forEach { notes.add(time+680+it.first-rhythm.first().first to it.second) }
                    lastTap=time; finish("♪")
                }
                Gesture.TRACE,Gesture.TURN -> if(distance>45 || sceneId==23) finish("✨") else respond("试着划动手指")
                Gesture.HOLD -> if(time-down>=180 && (sceneId!=6 || near)) finish(if(sceneId==19 && time-down>700) "山谷传来长长的回声" else "🎶") else respond("按稳一下")
                Gesture.POINT -> finish(if(sceneId==0) (if(state.optInt("px0")>500) "熊够到了信！" else "帽子挂上树梢啦") else step.target)
                Gesture.POSITION -> {
                    val free=sceneId in listOf(0,4,5,9,11,14,21) || (phase==0 && sceneId in listOf(1,22))
                    if((near || free) && distance>25) finish(step.target) else respond(if(sceneId==16) "小狗嗅了嗅，转向另一簇草" else "伙伴正望向 "+step.target)
                }
            }
        }
        invalidate(); return true
    }
    private fun text(c:Canvas,s:String,x:Float,y:Float,size:Float,color:Int=Color.WHITE) {
        paint.color=color; paint.textSize=size; c.drawText(s,x,y,paint)
    }
    private fun shape(c:Canvas,x:Float,y:Float,rx:Float,ry:Float,color:Int) {
        paint.color=color; c.drawOval(x-rx,y-ry,x+rx,y+ry,paint)
    }
    private fun line(c:Canvas,x:Float,y:Float,u:Float,v:Float,color:Int,width:Float) {
        paint.color=color; paint.strokeWidth=width; paint.strokeCap=Paint.Cap.ROUND; c.drawLine(x,y,u,v,paint)
    }
    private fun strokes(c:Canvas,points:JSONArray?,color:Int) {
        if(points==null) return
        for(i in 1 until points.length()) {
            val a=points.optInt(i-1); val b=points.optInt(i)
            line(c,(a/1000).toFloat(),(a%1000).toFloat(),(b/1000).toFloat(),(b%1000).toFloat(),color,6f)
        }
    }
    private fun artwork(c:Canvas,id:Int,symbol:String,art:JSONObject?) {
        if(art==null) {text(c,symbol,500f,275f,90f);return}
        val points=art.optJSONArray("lines")
        if(points!=null && points.length()>1) strokes(c,points,0xff537b57.toInt())
        for(i in episodes[id].indices) if(art.has("px$i"))
            text(c,episodes[id][i].tool,art.optInt("px$i").toFloat(),art.optInt("py$i").toFloat(),55f)
    }
    private fun soundDuet(c:Canvas,t:Float) {
        for(i in 0..1) text(c,"♫",330+i*300f,212f+sin(t*6+i)*12,34f,0xff426c68.toInt())
    }
    override fun onDraw(c:Canvas) {
        val now=SystemClock.uptimeMillis()
        val dt=((now-frame)/1000f).coerceIn(0f,.08f); frame=now
        val t=(now-started)/1000f
        val night=sceneId>=18
        c.save(); c.scale(width/1000f,height/500f)
        c.drawColor(if(night) 0xff374566.toInt() else 0xffbfe3d4.toInt())
        shape(c,844f,103f,35f,35f,0xffffdf99.toInt())
        for(i in 0..5) shape(c,i*226f,414f,182f,140f+i%2*32,if(night) 0xff59657a.toInt() else 0xff72a38c.toInt())
        for(i in 0..2) text(c,if(night) "🏮" else if(sceneId in 6..11) "🌾" else "🌲",55f+i*451f,344f,if(i==1) 58f else 85f)
        paint.color=if(sceneId in 6..11) 0xff84c9c6.toInt() else 0xffd9ba89.toInt()
        c.drawRect(0f,350f,1000f,500f,paint)
        val fg=if(night) Color.WHITE else 0xff284746.toInt()
        text(c,scene.title,500f,52f,34f,fg)
        text(c,step.hint,500f,88f,22f,fg)
        val sway=sin(t*3)*4
        val near=(1-abs(x-targetX)/600).coerceIn(0f,1f)
        if(sceneId==8 && phase==1) text(c,"🐸",state.optInt("px0",300).toFloat(),292f,58f)
        if(sceneId==8 && phase==0 && now<until) {soundDuet(c,t)}
        if(sceneId==10) {
            val stream=if(x<500) 705f else 295f
            for(i in 0..8) { val f=(t*1.4f+i/9f)%1; shape(c,stream+60*f,330f-sin(f*3.14f)*(if(held) 150f else 60f),6f,8f,0xff8be8ff.toInt()) }
            text(c,"🍳",765f,225f,47f);text(c,"🔔",355f,225f,47f)
        }
        if(sceneId==7 && phase==1) {
            text(c,"🐸",710f,318f+sway,48f)
            if(abs(x-710)<120) text(c,"🐸",x+40,y-15,38f)
        }
        if(sceneId==4 && phase==0) line(c,480f,125f,x,y,0xff885536.toInt(),9f)
        if(sceneId==16 && phase==1) {
            text(c,"🌾",290f,315f,80f);text(c,"🌾",710f,315f,80f)
            text(c,if(near>.75f) "!" else "?",x+50,215f,17f+near*18,fg)
        }
        if(sceneId==12 && phase==1) line(c,targetX,targetY-20,x,y,0xffb44e55.toInt(),14f)
        if(sceneId==14 && phase==1 && now<until) text(c,"🐗",480f+(state.optInt("px0")-480)*(1-(until-now)/1150f),305f,68f)
        if(sceneId==22 && phase==0) {text(c,"🌽",320f,290f,60f);text(c,"🍄",680f,290f,60f)}
        if(sceneId==23) text(c,"⚙",865f,290f+sway,60f)
        if(sceneId==13 && phase==1) text(c,"🐦",x+35,y+15,40f)
        if(sceneId==17 && phase==1) {line(c,250f,315f,760f,270f,0xff714d33.toInt(),12f);text(c,"🌰",x,310-(x-250)*.09f,36f)}
        if(sceneId==2 && now<echoUntil) text(c,"📬",720f,255f+sway*3,78f)
        var actorX=480f; var actorY=315f
        if(sceneId in listOf(1,7,13,15,16,18)) actorX=x*.8f+95
        if(sceneId==13) actorY=y
        if(!held && now>=until && sceneId!=23) text(c,step.tool,330f+sway*2,294f,48f)
        if(step.gesture!=Gesture.CATCH && sceneId!=23) {
            shape(c,targetX,targetY+8,50f,9f,0x55405b51)
            text(c,step.target,targetX,targetY+sway,60f)
        }
        when(sceneId) {
            0 -> {
                val pivot=if(phase==0) x.coerceIn(330f,650f) else state.optInt("px0",480).toFloat().coerceIn(330f,650f)
                val angle=(pivot-500)/12
                line(c,220f,335f-angle,770f,335f+angle,0xff875835.toInt(),17f)
                text(c,"🪵",pivot,368f,48f); actorX=290f; actorY=310f-angle
                if(phase==0 && now<until) actorY-=abs(sin((until-now)/1150f*3.14f))*115
            }
            1,3,16 -> for(i in 1..6) text(c,if(sceneId==1) "✧" else "🌱",x+(targetX-x)*i/7,343f+sin(t*5+i)*near*7,16+near*9)
            2,8,10,19 -> {
                text(c,if(sceneId==8) "🐸" else "♫",260f,255f+sway,50f)
                if(held || now<until) for(i in 1..3) text(c,"♪",x+i*32,y-20-i*12+sway,24f,fg)
                if(sceneId==19 && held) text(c,"📣",x,y,40f+((now-down)/24f).coerceAtMost(45f))
            }
            4,18 -> if(step.gesture==Gesture.CATCH) {
                elapsed+=dt
                val bounce=state.optBoolean("rescue")
                val sx=state.optInt("px0",480).coerceIn(180,820).toFloat()
                val fx=if(bounce) sx+(500-sx)*(elapsed/1.9f).coerceAtMost(1f) else sx
                val fy=128f+210*(elapsed/1.9f).pow(2)
                text(c,if(bounce) (if(sceneId==18) "🐖" else "🐿️") else "🌿",sx,180f,52f)
                text(c,step.target,fx,fy,42f); text(c,"🧺",x,355f,60f)
                if(fy>=322) {
                    if(abs(x-fx)<105 || bounce) { state.put("rescue",false); finish(if(abs(x-fx)<105) "接住啦！" else "伙伴帮你接住了") }
                    else { state.put("rescue",true); elapsed=0f; respond("伙伴把它抛回来了"); save() }
                }
            }
            5,11,15 -> {strokes(c,lines,if(sceneId==11) 0xfff2fcf5.toInt() else 0xffd98e43.toInt()); if(sceneId==15 && !held && lines.length()>1) {
                val pt=lines.optInt(((t*10).toInt()%lines.length())); actorX=(pt/1000).toFloat();actorY=(pt%1000).toFloat()
            }}
            6 -> {
                line(c,470f,224f,x,y,0xff96724d.toInt(),18f)
                for(i in 1..12) {val f=((t+i/12f)%1);shape(c,470+(x-470)*f,216+(y-216)*f,6f,4f,0xff71daf4.toInt())}
                c.save();c.rotate(if(held) t*near*210 else 0f,targetX,300f)
                text(c,"⚙️",targetX,320f,56f);c.restore()
                text(c,"🦆",1000-targetX+(if(phase==1) sway*3 else 0f),338f,52f)
                line(c,490f,if(phase==0) 315f else 262f,490f,224f,0xff6a5641.toInt(),12f)
            }
            7 -> text(c,"⛵",actorX,actorY+42,85f)
            9 -> { val scale=.5f+x/800;shape(c,688f,220f,50*scale,26*scale,0xff394955.toInt())
                for(sign in listOf(-1,1)) {shape(c,688+sign*48*scale,218-22*scale,18*scale,13*scale,0xff394955.toInt());line(c,688+sign*38*scale,228f,688+sign*72*scale,243f,0xff394955.toInt(),6f)} }
            12,20 -> { c.save();c.rotate(x*.5f,510f,260f);text(c,if(sceneId==12) "🎐" else "🐍",510f,283f,85f);c.restore() }
            14 -> line(c,485f,310f,x,y,0xffead298.toInt(),6f)
            17 -> text(c,"🌳",targetX,385f,135f)
            21 -> for(i in 0..1) if(state.has("px$i")) {
                val px=state.optInt("px$i").toFloat();val py=state.optInt("py$i").toFloat()
                text(c,if(i==0) "🌼" else "🪷",px,py,41f)
                if(now<until && phase==0) for(j in 0..7) {val a=j*.785f;val r=(1150-until+now)*.07f;text(c,"✧",px+cos(a)*r,py+sin(a)*r,18f)}
            }
            22 -> { text(c,"🍲",510f,340f,80f); if(phase>0) text(c,if(state.optInt("px0")<500) "🌽" else "🍄",510f,288f+sway,33f) }
            23 -> {
                paint.color=0xffffebc7.toInt(); c.drawRoundRect(182f,115f,818f,341f,12f,12f,paint)
                c.save();c.translate(182f,112f);c.scale(.63f,.54f)
                gallery.getOrNull(film.toInt())?.let { artwork(c,it.first,it.second,it.third) } ?: text(c,"🏮  🌙  🦉",500f,285f,75f)
                c.restore(); actorX=144f
            }
        }
        shape(c,actorX,360f,42f,8f,0x4434433b)
        text(c,scene.resident,actorX,actorY+sway,91f)
        if(held && step.gesture!=Gesture.CATCH) text(c,step.tool,x,y-20,43f)
        if(now<until) text(c,reaction,500f,143f,24f,fg)
        while(notes.isNotEmpty() && notes.first().first<=now) { val note=notes.removeFirst();sound(note.second);echoUntil=now+260;respond("♫") }
        c.restore(); postInvalidateDelayed(32)
    }
}
