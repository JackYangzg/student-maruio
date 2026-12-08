package cn.learn.quest

import android.graphics.*
import android.view.*
import android.widget.*
import org.json.JSONObject
import kotlin.math.*
import kotlin.random.Random

internal data class Clearing(val title:String,val resident:String,val action:String,val clue:String,val props:String,val souvenirs:String)
internal val clearings = """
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
    val lively=setOf(3,4,7,13,14,15,18)
    val calm=pool.filter { it !in lively }
    val candidates=if(history.size>=2 && history.takeLast(2).all { it in lively } && calm.isNotEmpty()) calm else pool
    val id=candidates.shuffled().minBy { data.getInt("clearingVisits$it",0) }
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
            board.addView(GamePadButton(this).apply { text=label; setOnClickListener { click() } },
                FrameLayout.LayoutParams(-2,-2,gravity).apply { setMargins(dp(12),dp(6),dp(12),dp(6)) })
        }
        button("返回小路",Gravity.BOTTOM or Gravity.LEFT) { stage.save(); run.remove("openClearing"); data.edit().putString("run",run.toString()).apply(); play() }
        button(if(last && scene!=23) "章末放映 →" else if(last) "进入首领战 →" else "下一题 →",Gravity.BOTTOM or Gravity.RIGHT) {
            stage.save()
            run.remove("openClearing")
            if(last && scene!=23) { run.put("openClearing",23); data.edit().putString("run",run.toString()).apply(); play() }
            else advance()
        }
        run.put("openClearing",scene)
        data.edit().putString("run",run.toString()).apply()
        saveWorld=stage::save
        steer=null
        setContentView(board)
    }
    val balloon=ImageButton(this).apply {
        setImageResource(R.drawable.forest_balloon)
        scaleType=ImageView.ScaleType.FIT_CENTER
        background=null
        setPadding(dp(3),dp(2),dp(3),dp(2))
        contentDescription="进入森林课间，"+forestScripts[id].title
        setOnClickListener { if(!run.has("animalInteraction")) open(id) }
    }
    world.addView(balloon,FrameLayout.LayoutParams(dp(56),dp(60),Gravity.TOP or Gravity.RIGHT).apply {
        rightMargin=dp(24)
        topMargin=(dp(48)*controlPercent/100)+dp(18)
    })
    val drift=android.animation.ObjectAnimator.ofFloat(balloon,View.TRANSLATION_Y,0f,dp(5).toFloat()).apply {
        duration=1500
        repeatCount=android.animation.ValueAnimator.INFINITE
        repeatMode=android.animation.ValueAnimator.REVERSE
    }
    val sync=ViewTreeObserver.OnPreDrawListener {
        balloon.visibility=if(run.has("animalInteraction") || run.has("glideTime")) View.INVISIBLE else View.VISIBLE
        true
    }
    balloon.addOnAttachStateChangeListener(object:View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v:View) {
            world.viewTreeObserver.addOnPreDrawListener(sync)
            if(android.animation.ValueAnimator.areAnimatorsEnabled()) drift.start()
        }
        override fun onViewDetachedFromWindow(v:View) {
            drift.cancel()
            if(world.viewTreeObserver.isAlive) world.viewTreeObserver.removeOnPreDrawListener(sync)
        }
    })
    val leave = { if(last) open(23) else advance() }
    if(run.has("openClearing")) world.post { if(world.isAttachedToWindow) open(run.getInt("openClearing")) }
    return leave
}
