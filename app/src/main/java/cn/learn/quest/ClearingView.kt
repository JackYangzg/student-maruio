package cn.learn.quest

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

/** Logical playfield is 960 x 450. The bottom edge is reserved for the existing exit controls. */
internal class ClearingView(private val app:Main, private val run:JSONObject, private val sceneId:Int):View(app) {
    private val script=forestScripts[sceneId]
    private val key="art${run.getInt("index")}_$sceneId"
    private val game=run.optJSONObject(key+"game") ?: JSONObject().also { run.put(key+"game",it) }
    private var chapter=game.optInt("chapter").coerceIn(0,3)
    private val ended get()=chapter==3
    private val act get()=script.acts[chapter.coerceAtMost(2)]
    private var played=game.optDouble("played",0.0).toFloat()
    private var wins=game.optInt("wins")
    private var attempts=game.optInt("attempts")
    private var total=game.optInt("total")
    private var engaged=game.optBoolean("engaged")
    private var x=game.optDouble("x",480.0).toFloat()
    private var y=game.optDouble("y",270.0).toFloat()
    private var progress=game.optDouble("progress",0.0).toFloat()
    private var carrying=game.optBoolean("carrying")
    private var moving=game.optDouble("moving",-1.0).toFloat()
    private var power=game.optDouble("power",0.0).toFloat()
    private var ticks=0L
    private var saved=0L
    private var pressed=false
    private var holdAt=0f
    private var angle=0f
    private var message=""
    private var messageEnd=0f
    private val variant=run.optInt("variationclearing${run.getInt("index")}")
    private val cards=game.optJSONArray("cards") ?: JSONArray().also { game.put("cards",it) }
    private val archive=(0 until run.getJSONArray("items").length()).mapNotNull { i ->
        val old="art${i}_"+run.optInt("clearing$i",-1)
        if(run.has(old)) run.optJSONArray(old+"cards") ?: JSONArray().put(JSONObject().put("icon",run.optString(old)).put("x",480).put("y",230)) else null
    }
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign=Paint.Align.CENTER; strokeCap=Paint.Cap.ROUND }
    private val dark=0xff23434c.toInt()
    private val cream=0xfffff1cc.toInt()
    private val teal=0xff458b82.toInt()
    private val gold=0xffecae51.toInt()
    private val seed get()=sceneId*7+chapter*5+variant*3+attempts*7
    private fun slot(i:Int)=220f+Math.floorMod(i,5)*130
    private val gx get()=slot(seed)
    private val gy get()=173f+Math.floorMod(seed/3,3)*53
    private val sx get()=if(gx<480) 708f else 250f
    private val sy get()=318f
    private val wave get()=.5f+.5f*sin(played*2.4f+attempts)
    private val charge get()=((played-holdAt)/1.5f).coerceIn(0f,1f)
    private fun notify(s:String){message=s;messageEnd=played+1.2f}
    private fun sound(high:Boolean)=app.gameAudio.play(if(high) R.raw.toy_bell else R.raw.toy_flutter)
    private fun near(a:Float,b:Float,r:Float=74f)=hypot(x-a,y-b)<r
    fun save(){
        game.put("chapter",chapter).put("played",played.toDouble()).put("wins",wins).put("attempts",attempts)
            .put("total",total).put("engaged",engaged).put("x",x.toDouble()).put("y",y.toDouble())
            .put("progress",progress.toDouble()).put("carrying",carrying).put("moving",moving.toDouble()).put("power",power.toDouble())
        app.data.edit().putString("run",run.toString()).apply()
    }
    private fun remember(){
        if(cards.length()>=18) cards.remove(0)
        cards.put(JSONObject().put("icon",act.piece).put("x",x.toInt()).put("y",y.toInt()))
    }
    private fun resolve(success:Boolean){
        if(success){wins++;total++;if(wins==1 || act.play==Play.ARRANGE) remember()}
        attempts++;progress=0f; moving=-1f;carrying=false
        sound(success);notify(if(success) listOf("接到了！","好搭档！","就是这里！")[(wins+chapter)%3] else "伙伴来帮忙，再试一次")
        save()
    }
    private fun next(){
        if(cards.length()==0) remember()
        chapter++;played=0f;wins=0;attempts=0;engaged=false;progress=0f;moving=-1f;carrying=false;pressed=false;message=""
        if(ended && sceneId!=23){run.put(key,script.acts.last().piece);run.put(key+"cards",JSONArray(cards.toString()))}
        sound(true);save()
    }
    private fun replay(){
        chapter=0;total=0;while(cards.length()>0) cards.remove(cards.length()-1)
        save()
    }
    private fun tracePoint(i:Int):Pair<Float,Float>{
        val xx=if(seed%2==0) 255f+i*110 else 695f-i*110
        return xx to (244f+62*sin(i*1.5f+seed))
    }
    private fun ringAngle()=atan2(y-242f,x-480f)
    override fun performClick():Boolean{super.performClick();return true}
    override fun onTouchEvent(e:MotionEvent):Boolean{
        x=(e.x/width*960).coerceIn(0f,960f);y=(e.y/height*450).coerceIn(0f,450f)
        if(ended){
            if(e.actionMasked==MotionEvent.ACTION_UP && near(480f,330f,70f)){performClick();replay()}
            invalidate();return true
        }
        when(e.actionMasked){
            MotionEvent.ACTION_CANCEL->{pressed=false;save();return true}
            MotionEvent.ACTION_DOWN->{
                engaged=true;pressed=true;holdAt=played;angle=ringAngle()
                if(act.play==Play.FERRY && near(sx,sy)) carrying=true
                if(act.play==Play.ARRANGE && near(sx,sy)) carrying=true
            }
        }
        if(pressed){
            when(act.play){
                Play.TRACE->{val (tx,ty)=tracePoint(progress.toInt().coerceIn(0,4))
                    if(near(tx,ty,53f)){progress++;if(progress>=5) resolve(true) }}
                Play.TURN->{val a=ringAngle(); val d=a-angle;angle=a
                    if(hypot(x-480f,y-242f) in 34f..150f) progress+=abs(atan2(sin(d),cos(d)))
                    if(progress>=PI.toFloat()*1.6f) resolve(true)}
                else->Unit
            }
        }
        if(e.actionMasked==MotionEvent.ACTION_UP){
            performClick();pressed=false
            when(act.play){
                Play.AIM->if(moving<0){power=charge;moving=0f}
                Play.SIGNAL->if(charge in .42f.. .83f) resolve(true) else notify(if(charge<.42f) "再多蓄一点" else "刚才太响啦，轻一点")
                Play.SEEK->if(near(gx,gy)) resolve(true) else notify("看看谁在草丛里晃动")
                Play.BEAT->if(wave>.65f) resolve(true) else notify("等圆环亮起来再敲")
                Play.FERRY->if(carrying && near(gx,gy)) resolve(true) else notify(if(carrying) "送到亮圈里" else "先接起左边或右边的乘客")
                Play.ARRANGE->if(carrying && x in 320f..650f && y in 150f..310f) resolve(true) else notify("把贴纸拖进画框")
                else->Unit
            }
            save()
        }
        invalidate();return true
    }
    private fun update(dt:Float){
        if(!engaged || ended)return
        played+=dt
        when(act.play){
            Play.CATCH->{
                moving=if(moving<0) 0f else moving+dt/2.7f
                if(moving>=1) resolve(abs(x-(gx+42*sin(3f+seed)))<83)
            }
            Play.AIM->if(moving>=0){moving+=dt/1.15f;if(moving>=1) resolve(abs((210+power*570)-gx)<85)}
            Play.BALANCE->{
                val target=480+200*sin(played*.85f+variant)
                if(abs(x-target)<73 && pressed) progress+=dt else progress=max(0f,progress-dt*.32f)
                if(progress>=1.35f)resolve(true)
            }
            else->Unit
        }
        if(played>=25f && (attempts>0 || played>=32f)) next()
    }
    override fun onWindowFocusChanged(focus:Boolean){super.onWindowFocusChanged(focus);ticks=0;if(!focus) pressed=false}
    private fun word(c:Canvas,s:String,a:Float,b:Float,size:Float,color:Int=dark){
        paint.color=color;paint.textSize=size;c.drawText(s,a,b,paint)
    }
    private fun disk(c:Canvas,a:Float,b:Float,r:Float,color:Int){paint.color=color;c.drawCircle(a,b,r,paint)}
    private fun box(c:Canvas,a:Float,b:Float,u:Float,v:Float,color:Int,r:Float=14f){paint.color=color;c.drawRoundRect(a,b,u,v,r,r,paint)}
    private fun line(c:Canvas,a:Float,b:Float,u:Float,v:Float,color:Int,weight:Float){paint.color=color;paint.strokeWidth=weight;c.drawLine(a,b,u,v,paint)}
    private fun card(c:Canvas,items:JSONArray,placing:Boolean=false){
        for(i in 0 until items.length()){
            val item=items.optJSONObject(i)?:continue
            val px=item.optInt("x",480).toFloat();val py=item.optInt("y",230).toFloat()
            word(c,item.optString("icon"),if(placing) px.coerceIn(320f,650f) else 330+(px-200)*.44f,if(placing) py.coerceIn(150f,310f) else 174+(py-130)*.50f,30f)
        }
    }
    override fun onDraw(c:Canvas){
        val now=SystemClock.uptimeMillis();val dt=if(ticks==0L) 0f else ((now-ticks)/1000f).coerceIn(0f,.12f);ticks=now
        if(hasWindowFocus())update(dt)
        if(engaged && now-saved>2000 && hasWindowFocus()){save();saved=now}
        c.save();c.scale(width/960f,height/450f)
        val night=sceneId>=18 || sceneId==1
        paint.shader=LinearGradient(0f,0f,0f,450f,if(night) 0xff405778.toInt() else 0xff9fd9df.toInt(),cream,Shader.TileMode.CLAMP)
        c.drawRect(0f,0f,960f,450f,paint);paint.shader=null
        disk(c,851f,139f,31f,cream)
        for(i in 0..5){paint.color=if(sceneId in 6..11) 0xff78aead.toInt() else 0xff91ae87.toInt();c.drawOval(i*224f-120,284f-i%2*35,270+i*224f,500f,paint)}
        box(c,0f,351f,960f,450f,if(sceneId in 6..11) 0xff82c3c3.toInt() else 0xffdbc29b.toInt(),0f)
        box(c,94f,10f,866f,105f,0xfffcf4df.toInt())
        word(c,script.title,480f,40f,28f)
        word(c,if(ended) script.ending else act.story,480f,70f,21f)
        if(ended){
            box(c,278f,130f,682f,282f,cream);card(c,cards)
            word(c,"合作完成 $total 次",480f,271f,20f)
            box(c,401f,299f,559f,360f,teal);word(c,"再玩一次",480f,337f,21f,Color.WHITE)
            c.restore();return
        }
        val labels=listOf("出发","转折","收尾")
        word(c,"第 ${chapter+1} 幕 · ${labels[chapter]}     本幕合作 $wins 次",480f,94f,15f)
        box(c,140f,109f,820f,116f,0x50607470)
        box(c,140f,109f,140+680*(chapter+min(1f,played/25))/3,116f,gold)
        val npc=clearings[sceneId].resident
        val cheer=if(messageEnd>played && message.isNotEmpty()) abs(sin((messageEnd-played)*5))*18 else 0f
        word(c,npc,94f,330f+3*sin(played*2)-cheer,75f)
        if(chapter>0) word(c,script.acts[chapter-1].piece,122f,342f,28f)
        fun icon(s:String,a:Float,b:Float){word(c,s,a,b+16,48f)}
        fun target(a:Float,b:Float){disk(c,a,b,39f,0xfff5d79a.toInt());icon(act.goal,a,b)}
        val hint=when(act.play){
            Play.CATCH->{icon(act.goal,gx+42*sin(max(0f,moving)*3+seed),145+max(0f,moving)*179);icon(act.piece,x,338f);"左右拖动，接住落下的物件"}
            Play.FERRY->{target(gx,gy);icon(act.piece,if(carrying)x else sx,if(carrying)y else sy);"从伙伴身边接起，拖到亮圈再松手"}
            Play.SEEK->{for(i in 0..4){val a=slot(i);icon(act.piece,a,gy+if(a==gx)6*sin(now/160.0).toFloat() else 0f)}
                word(c,act.goal,gx,gy-21f,26f);"寻找正在探头的伙伴或物件"}
            Play.BEAT->{disk(c,480f,244f,45+wave*38,if(wave>.65) gold else teal);disk(c,480f,244f,40f,cream);icon(act.piece,480f,244f);"圆环变大变金时，点一下合拍"}
            Play.TRACE->{for(i in 0..4){val (a,b)=tracePoint(i);if(i>0){val (u,v)=tracePoint(i-1);line(c,u,v,a,b,cream,9f)}
                disk(c,a,b,if(i==progress.toInt()) 20f else 12f,if(i<progress) teal else gold)}
                icon(act.piece,x,y);"沿着亮点依次划过，完成整条路线"}
            Play.AIM->{target(gx,301f);val f=max(0f,moving);val end=210+(if(moving>=0)power else charge)*570
                line(c,210f,326f,if(pressed)end else 216f,326f,gold,7f)
                icon(act.piece,210+(end-210)*f,301-134*sin(f*PI.toFloat()));"按住看射程，瞄到目标再松手"}
            Play.TURN->{disk(c,480f,242f,85f,teal);disk(c,480f,242f,61f,cream);icon(act.goal,480f,242f)
                icon(act.piece,480+76*cos(progress),242+76*sin(progress))
                if(sceneId==23 && archive.isNotEmpty()) card(c,archive[(progress.toInt()+wins)%archive.size])
                "沿圆盘边缘转手指，转动装置"}
            Play.ARRANGE->{box(c,294f,137f,666f,316f,cream);card(c,cards,true);icon(act.piece,if(carrying)x else sx,if(carrying)y else sy);"把新贴纸拖进画框，自由选择位置"}
            Play.BALANCE->{val loc=480+200*sin(played*.85f+variant);line(c,208f,281f,752f,281f,cream,12f)
                box(c,loc-66,258f,loc+66,286f,teal);icon(act.piece,x,243f);word(c,"稳住 "+(progress/1.35f*100).toInt()+"%",480f,332f,20f)
                "按住滑动，跟随移动的绿色区域"}
            Play.SIGNAL->{box(c,280f,219f,680f,254f,cream);box(c,448f,219f,612f,254f,teal)
                disk(c,280+400*(if(pressed) charge else 0f),236f,17f,gold);icon(act.piece,480f,315f);"按住蓄力，指针进绿色区域时松手"}
        }
        val caption=when{!engaged && chapter==0->script.intro;played<messageEnd && message.isNotEmpty()->message;else->hint}
        box(c,114f,361f,846f,398f,0xdafcf4df.toInt());word(c,caption,480f,386f,18f)
        c.restore();postInvalidateDelayed(32)
    }
}
