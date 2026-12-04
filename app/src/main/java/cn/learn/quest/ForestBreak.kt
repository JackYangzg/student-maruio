package cn.learn.quest

import android.graphics.*
import android.view.*
import android.widget.*
import org.json.JSONObject
import kotlin.math.*
import kotlin.random.Random

private data class Clearing(val title:String,val resident:String,val action:String,val clue:String,val props:String,val souvenirs:String)
private val clearings = """
熊的跷跷板|🐻|借力|从不同高度滑下，把熊弹向树枝|🍃 💌|🍃 💌
狐狸点灯送信|🦊|选择|点一盏铃灯，看狐狸给哪扇窗送信|🔔 🏮|🏡 🏠
兔子的回声邮筒|🐰|演奏|敲一段节奏，听邮筒回敲|📮 📬|💌 🎵
鼠的地下快递|🐭|寻迹|跟着移动的土包点地面，看看谁探头|🌱 🍂|✉️ 🪱
猴子的枝头接力|🐵|选择|点一个接信篮，猴子会把信抛过去|🧺 🪹|🐿️ 🦉
刺猬的叶片印刷坊|🦔|创作|挑两片叶子，把纹样叠在明信片上|🍁 🌿|🍁 🌿
水牛分水渠|🐃|引导|左右拖竹槽，看看水会流到哪里|⚙️ 🦆|💧 🌊
水獭的纸船渡口|🦦|乘坐|点船出发，再点一下靠岸|🐸 ⚓|⛵ 🐸
青蛙合唱排练|🐸|演奏|轮流点荷叶，编一段蛙声|🪷 🌱|🎵 🎶
螃蟹的影子剧场|🦀|引导|在灯前左右移动，让影子追着螃蟹长大|🕯️ 🎭|🦀 🐟
河狸的漏水乐器|🦫|引导|按住一个喷口，水柱会敲响另一边|🔔 🍳|💦 🎵
白鹭的倒影画室|🪿|创作|划过水面起涟漪，松手给白鹭留影|🪷 🪻|🪶 🌸
羊的风向裁缝铺|🐑|揭晓|向左或右拨风车，吹开围巾|🧣 🎐|🐹 🐱
龙的云梯|🐲|乘坐|按住云升高，松手探访途中风景|☁️ 🔔|🪺 🏔️
野猪的保龄果园|🐗|瞄准|点选草道，让野猪滚进果筐|🧺 🍎|🐥 🍏
马的飘带快跑|🐴|创作|拖动彩带和马并跑，停下看它折返|🎏 🚩|🎀 🌈
狗的寻物侦探社|🐶|寻迹|看看草堆露出的线索，点一下让狗去找|🥄 🪵|🥄 🪵
啄木鸟的树洞门铃|🐦|选择|点两扇树洞门，看看谁出来串门|🪹 🍄|🐿️ 🦉
猪老板的接苹果摊|🐷|接物|沿地面拖动碗，接住树上落下的苹果|🍎 🥣|🍎 🐖
虎的山谷喊话台|🐯|蓄力|按住喇叭吸气，松手听山谷回应|📣 ⛰️|🐦 🐅
蛇的灯影迷宫|🐍|创作|轻拨灯罩，转动剪纸和蛇影拼画|🌙 🌿|🌙 🌿
公鸡的烟花指挥|🐓|演奏|依次点花灯，让夜空按你的顺序开花|🌼 🪷|🌼 🪷
熊和獾的热汤摊|🐻|烹饪|选玉米或蘑菇，再点锅下的风箱|🌽 🍄|🌽 🍄
猫头鹰的闭市放映|🦉|放映|轻点银幕，翻看这一程留下的作品|🎞️ 🎥|🌙 ⭐
""".trim().lines().map { val p=it.split('|'); Clearing(p[0],p[1],p[2],p[3],p[4],p[5]) }

private fun Main.drawClearing(run:JSONObject):Int {
    val key="clearing"+run.getInt("index")
    if(run.has(key)) return run.getInt(key)
    val history=data.getString("clearingHistory","").orEmpty().split(',').mapNotNull(String::toIntOrNull).filter { it in 0..22 }
    val recent=history.takeLast(3).map { clearings[it].action }
    val pool=(0..22).filter { id ->
        val scene=clearings[id]
        id !in history.takeLast(12) && (history.lastOrNull()?.let { clearings[it].resident } != scene.resident) &&
            scene.action!=recent.lastOrNull() && (recent.size<3 || (recent+scene.action).distinct().size>=3)
    }
    val id=pool.shuffled().minBy { data.getInt("clearingVisits$it",0) }
    run.put(key,id).put("variation$key",Random.nextInt(3))
    data.edit().putString("clearingHistory",(history.takeLast(11)+id).joinToString(","))
        .putInt("clearingVisits$id",data.getInt("clearingVisits$id",0)+1).putString("run",run.toString()).apply()
    return id
}

internal fun Main.addForestBreak(world:FrameLayout,run:JSONObject,advance:()->Unit):()->Unit {
    val id=drawClearing(run)
    val last=run.getInt("index")==run.getJSONArray("items").length()-1
    fun open(scene:Int) {
        heldDirection=0
        steer?.invoke(0)
        saveWorld?.invoke()
        val board=FrameLayout(this)
        val stage=ClearingView(this,run,scene)
        board.addView(stage)
        fun button(label:String,gravity:Int,click:()->Unit) {
            board.addView(Button(this).apply { text=label; setOnClickListener { click() } },
                FrameLayout.LayoutParams(-2,-2,gravity).apply { setMargins(dp(12),dp(6),dp(12),dp(6)) })
        }
        button("返回小路",Gravity.BOTTOM or Gravity.LEFT) { run.remove("openClearing"); data.edit().putString("run",run.toString()).apply(); play() }
        button(if(last && scene!=23) "章末放映 →" else if(last) "完成章节 →" else "下一题 →",Gravity.BOTTOM or Gravity.RIGHT) {
            run.remove("openClearing")
            if(last && scene!=23) { run.put("openClearing",23); data.edit().putString("run",run.toString()).apply(); play() }
            else advance()
        }
        run.put("openClearing",scene)
        data.edit().putString("run",run.toString()).apply()
        saveWorld=null
        steer=null
        setContentView(board)
    }
    world.addView(Button(this).apply {
        text="森林课间 · "+clearings[id].title
        setOnClickListener { open(id) }
    },FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
    val leave = { if(last) open(23) else advance() }
    if(run.has("openClearing")) world.post { if(world.isAttachedToWindow) open(run.getInt("openClearing")) }
    return leave
}

private class ClearingView(val app:Main,val run:JSONObject,val sceneId:Int):View(app) {
    private val scene=clearings[sceneId]
    private val key="art"+run.getInt("index")+"_"+sceneId
    private val variant=run.optInt("variationclearing"+run.getInt("index"))
    private val props=scene.props.split(' ')
    private val prizes=scene.souvenirs.split(' ')
    private val album=(0 until run.getJSONArray("items").length()).mapNotNull { n ->
        run.optString("art${n}_"+run.optInt("clearing$n")).takeIf { it.isNotEmpty() }
    }.ifEmpty { listOf("🏮","🌙") }
    private val ink=Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign=Paint.Align.CENTER }
    private val start=android.os.SystemClock.uptimeMillis()
    private var touchX=.5f
    private var touchY=.5f
    private var initialY=.5f
    private var down=0L
    private var fired=-10000L
    private var active=false
    private var turn=run.optInt(key+"turn")
    private var prize=run.optString(key)
    private var side=run.optInt(key+"side")
    private var strength=.5f
    private var previous=run.optString(key+"previous")
    private var sounded=false
    private var voyage=run.optBoolean(key+"voyage")
    private val trail=mutableListOf<PointF>()
    private val taps=mutableListOf<Long>()
    private val echo=mutableListOf<Long>()
    private fun now()=android.os.SystemClock.uptimeMillis()
    private fun sound(high:Boolean) { app.gameAudio.play(if(high) R.raw.toy_bell else R.raw.toy_flutter) }
    private fun mark(c:Canvas,s:String,x:Float,y:Float,size:Float) {
        ink.shader=null; ink.color=Color.WHITE; ink.textSize=size; c.drawText(s,x,y,ink)
    }
    private fun oval(c:Canvas,x:Float,y:Float,rx:Float,ry:Float,color:Int) {
        ink.color=color; c.drawOval(x-rx,y-ry,x+rx,y+ry,ink)
    }
    private fun pathX(t:Float)=.5f+.29f*sin(t*1.6f+variant)
    override fun onTouchEvent(e:MotionEvent):Boolean {
        touchX=(e.x/width).coerceIn(0f,1f); touchY=(e.y/height).coerceIn(0f,1f)
        when(e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { initialY=touchY; down=now(); active=true; if(sceneId==15) trail.clear() }
            MotionEvent.ACTION_CANCEL -> { active=false; invalidate(); return true }
            MotionEvent.ACTION_UP -> {
                performClick(); active=false
                val time=now()
                val oldSide=side
                side=if(touchX<.5f) 0 else 1
                strength=when(sceneId) { 0 -> maxOf(1-initialY,abs(touchY-initialY)); else -> ((time-down)/1100f).coerceIn(0f,1f) }
                val result=when(sceneId) {
                    0,13,19 -> if(strength>.48f) 1 else 0
                    3,18 -> if(abs(touchX-pathX((time-start)/1000f))<.16f) 0 else 1
                    7 -> { voyage=!voyage; if(voyage) 0 else 1 }
                    20 -> (turn+variant)%2
                    22 -> if(turn%2==1) oldSide else side
                    else -> side
                }
                previous=prize
                prize=if(sceneId==23) album[turn%album.size] else prizes[result]
                if(sceneId==2 || sceneId==8) {
                    if(taps.isNotEmpty() && time-taps.last()>800) taps.clear()
                    taps.add(time); if(taps.size>8) taps.removeAt(0)
                    echo.clear(); echo.addAll(taps.map { time+850+it-taps.first() })
                }
                turn++; fired=time; sounded=false; sound(side==1)
                run.put(key,prize).put(key+"turn",turn).put(key+"side",side).put(key+"previous",previous).put(key+"voyage",voyage)
                app.data.edit().putString("run",run.toString()).apply()
            }
        }
        if(sceneId==15 && trail.size<160) trail.add(PointF(touchX,touchY))
        invalidate(); return true
    }
    override fun performClick():Boolean { super.performClick(); return true }
    override fun onDraw(c:Canvas) {
        val w=width.toFloat(); val h=height.toFloat(); val time=now()
        val t=(time-start)/1000f; val p=((time-fired)/1250f).coerceIn(0f,1f)
        val arc=sin(p*Math.PI.toFloat()); val bob=sin(t*2.5f)*h*.008f
        val theme=if(sceneId==23 || sceneId>=18) 3 else sceneId/6
        val skies=intArrayOf(0xff85cbbb.toInt(),0xff8fcde2.toInt(),0xfff8c48d.toInt(),0xff37446f.toInt())
        val hills=intArrayOf(0xff508b76.toInt(),0xff5797a1.toInt(),0xffa78161.toInt(),0xff4c5178.toInt())
        ink.shader=LinearGradient(0f,0f,0f,h,skies[theme],if(theme==3) 0xffa28092.toInt() else 0xffffecc3.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(0f,0f,w,h,ink); ink.shader=null
        oval(c,w*.82f,h*.24f,h*.09f,h*.09f,0xffffe4a1.toInt())
        for(i in 0..5) oval(c,w*(i*.23f-.05f),h*(.83f+.05f*sin(i+variant.toFloat())),w*.26f,h*.35f,hills[theme])
        ink.color=if(theme==1) 0xff7cbdb5.toInt() else 0xffcfac7d.toInt(); c.drawRect(0f,h*.77f,w,h,ink)
        ink.color=0xff233e43.toInt(); ink.typeface=Typeface.DEFAULT_BOLD; ink.textSize=h*.068f
        if(theme==3) ink.color=Color.WHITE
        c.drawText(scene.title,w*.5f,h*.12f,ink); ink.textSize=h*.043f
        c.drawText(scene.clue,w*.5f,h*.21f,ink)
        val lane=if(active) touchX else if(side==0) .26f else .74f
        val target=if(side==0) .26f else .74f
        val nx=when(sceneId) {
            1,4,14,16 -> .5f+(target-.5f)*p
            3 -> pathX(t)
            7 -> if(voyage) pathX(t*.6f) else lane
            9,15,18 -> touchX.coerceIn(.12f,.88f)
            else -> .5f
        }
        val ny=when(sceneId) {0,4,14 -> .62f-arc*(.16f+strength*.19f);13 -> .64f-if(active) ((time-down)/3200f).coerceAtMost(.32f) else strength*.32f;else -> .62f}
        fun icon(s:String,x:Float,y:Float,size:Float=.14f)=mark(c,s,x*w,y*h,size*h)
        // Each invitation has a landmark framing its two interactive targets.
        val backdrop=when(theme) { 0 -> "🌳"; 1 -> "🌾"; 2 -> "🌲"; else -> "🏮" }
        icon(backdrop,.105f,.74f,.31f); icon(backdrop,.91f,.73f,.22f)
        for(i in 0..1) icon(props[i],if(i==0) .26f else .74f,.76f,.17f)
        when(sceneId) {
            0 -> { c.save(); c.rotate((if(side==0) -1 else 1)*arc*18,w*.5f,h*.69f); ink.color=0xff895331.toInt(); c.drawRoundRect(w*.29f,h*.68f,w*.71f,h*.705f,h*.01f,h*.01f,ink); c.restore() }
            1,6,10,12 -> for(i in 1..9) { val f=i/10f; val dest=if(sceneId==10) 1-lane else lane
                icon(listOf("✨","💧","💦","🍃")[listOf(1,6,10,12).indexOf(sceneId)],.5f+(dest-.5f)*f,.65f-.18f*sin(f*3.14f+t),.042f) }
            2,8 -> { if(turn>0 && p<1) icon(if(side==0) "♪" else "♫",target,.58f-p*.23f,.09f); if(sceneId==8) icon("🐸",target,.69f-arc*.10f,.12f) }
            3 -> icon("🌱",nx,.76f)
            4 -> if(turn>0) { icon("✉️",.5f+(target-.5f)*p,.48f-arc*.22f,.09f); icon(prize,target,.72f,.12f) }
            14 -> if(turn>0) for(i in 0..2) icon("🧺",target+.035f*i+arc*(i-1)*.07f,.73f-arc*.14f,.09f)
            16 -> { icon("🌾",.25f,.76f,.16f); icon("🌾",.74f,.76f,.16f); if(turn>0) icon(prize,nx+.045f,.61f,.075f) }
            17 -> { icon("🌳",.28f,.72f,.29f); icon("🌳",.74f,.64f,.31f); if(turn>0) icon(prize,target,.53f-arc*.04f,.11f); if(previous.isNotEmpty()) icon(previous,1-target+(2*target-1)*p*.67f,.57f,.08f) }
            5,11,20,23 -> { ink.color=0xffffebcb.toInt(); c.drawRoundRect(w*.58f,h*.32f,w*.85f,h*.61f,h*.025f,h*.025f,ink); icon(previous,.67f,.51f,.10f); icon(prize,.75f,.55f,.14f) }
            7,13 -> icon(if(sceneId==7) "⛵" else "☁️",nx,ny+.11f,.18f)
            9 -> {
                val scale=h*(.045f+touchX*.13f); val dark=0xff384755.toInt()
                oval(c,w*.69f,h*.45f,scale,scale*.56f,dark)
                for(sign in listOf(-1,1)) {
                    oval(c,w*.69f+sign*scale,h*.45f-scale*.5f,scale*.36f,scale*.30f,dark)
                    for(j in 0..2) oval(c,w*.69f+sign*scale*.84f,h*.45f+scale*(j*.23f),scale*.35f,scale*.08f,dark)
                }
            }
            15 -> { ink.color=0xffffdb80.toInt(); ink.strokeWidth=h*.015f; for(i in 1 until trail.size) c.drawLine(trail[i-1].x*w,trail[i-1].y*h,trail[i].x*w,trail[i].y*h,ink) }
            18 -> { icon("🍎",pathX(t),.31f+.37f*(t%1f),.095f); icon("🥣",nx,.74f) }
            19 -> icon("📣",.60f,.58f,if(active) .13f+((time-down)/6000f).coerceAtMost(.15f) else .13f)
            21 -> if(turn>0) for(i in 0..7) { val a=i*.785f; icon(if(i%2==0) prize else previous,target+cos(a)*p*.13f,.43f+sin(a)*p*.18f,.065f) }
            22 -> { icon("🍲",.5f,.76f,.19f); if(turn%2==1) icon(prize,.49f,.66f,.07f) else if(turn>0) icon("🦡",.64f,.62f) }
        }
        if(sceneId==20) { c.save(); c.rotate((turn%4)*90f,w*.72f,h*.46f); icon("🐍",.72f,.52f,.17f); c.restore() }
        if(sceneId==11 && (active || p<1)) {
            ink.style=Paint.Style.STROKE; ink.strokeWidth=h*.006f
            oval(c,touchX*w,h*.76f,h*(.06f+p*.25f),h*(.015f+p*.035f),0xffdbf5e6.toInt())
            ink.style=Paint.Style.FILL
        }
        if(sceneId==23) icon(if(turn==0) album.first() else prize,.72f,.54f,.15f)
        oval(c,nx*w,h*.745f,h*.085f,h*.013f,0x40363838)
        c.save(); c.rotate(if(sceneId==14) arc*270 else sin(t*2)*3,nx*w,ny*h)
        val coat=intArrayOf(0xff336c68.toInt(),0xffa04c45.toInt(),0xff405879.toInt())[(sceneId+variant)%3]
        oval(c,nx*w,(ny+.036f)*h+bob,h*.073f,h*.081f,coat)
        oval(c,nx*w-h*.047f,(ny+.108f)*h+bob,h*.034f,h*.018f,0xff463d43.toInt())
        oval(c,nx*w+h*.047f,(ny+.108f)*h+bob,h*.034f,h*.018f,0xff463d43.toInt())
        icon(scene.resident,nx,ny+bob/h,.21f)
        oval(c,nx*w,(ny+.005f)*h+bob,h*.059f,h*.012f,0xffedbc65.toInt())
        oval(c,nx*w+h*.037f,(ny+.027f)*h+bob,h*.012f,h*.027f,0xffedbc65.toInt())
         c.restore()
        if(turn>0 && sceneId!=23) icon(prize,.5f+(target-.5f)*p,.44f-arc*.15f,.11f)
        if(echo.isNotEmpty() && time>=echo.first()) { echo.removeAt(0); sound(side==0); fired=time }
        if(sceneId==19 && !sounded && turn>0 && p>.7f) { sounded=true; sound(strength>.48f) }
        postInvalidateDelayed(32)
    }
}
