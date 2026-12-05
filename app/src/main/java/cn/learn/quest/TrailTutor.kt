package cn.learn.quest

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import org.json.JSONObject
import kotlin.math.abs

internal fun localTrailFact(question:JSONObject?,subject:String):String {
    val explanation=question?.optString("explanation").orEmpty().trim()
    val sentences=Regex("[^。！？\\n]+[。！？]?").findAll(explanation).map { it.value.trim() }
    val usable=sentences.filter { it.length in 6..88 && it !in listOf("本题暂无解析。","本题暂无解析") }.take(2).toList()
    if(usable.isNotEmpty()) return usable.joinToString("").let { if(it.length<=100) it else usable.first() }
    return when(subject){
        "英语" -> "near 表示“在附近”。The squirrel is near the tree. 意思是“小松鼠在树旁”。"
        "语文" -> "描写动作时可以用具体的动词。“松鼠蹿上树”里的“蹿”，让人看出它跑得快。"
        else -> "1 千克等于 1000 克。两袋各重 500 克的松果，合起来正好是 1 千克。"
    }
}

/** Returns the camera callback so the resident stays anchored to the road while the HUD stays fixed. */
internal fun Main.trailTutor(world:FrameLayout,run:JSONObject,anchor:Float,ground:Float,commit:()->Unit):(Float)->Unit {
    val index=run.getInt("index")
    val key="trailFact$index"
    val qid=run.getJSONArray("items").optString(index)
    val level=levels.firstOrNull {it.optString("id")==run.optString("key")}
    val question=(run.optJSONArray("questions") ?: level?.optJSONArray("questions"))?.objects()?.find {it.optString("id")==qid}
    val fallback=localTrailFact(question,level?.optString("subject").orEmpty())
    var generated:String?=null
    val squirrel=TextView(this).apply {
        text="🐿️";textSize=33f;gravity=Gravity.CENTER;contentDescription="松鼠老师，点一下看知识点"
        visibility=View.INVISIBLE
    }
    val bubble=TextView(this).apply {
        visibility=View.INVISIBLE;textSize=15f;setTextColor(Color.rgb(53,48,36))
        setPadding(dp(10),dp(7),dp(10),dp(7))
        background=GradientDrawable().apply {setColor(0xfffff6db.toInt());cornerRadius=dp(12).toFloat()}
        setOnClickListener {visibility=View.INVISIBLE}
    }
    world.addView(squirrel,FrameLayout.LayoutParams(dp(50),dp(50)))
    world.addView(bubble,FrameLayout.LayoutParams(dp(240),-2))
    squirrel.setOnClickListener {
        if(bubble.visibility==View.VISIBLE) bubble.visibility=View.INVISIBLE else {
            val fact=run.optString(key).ifBlank {generated ?: fallback}
            if(!run.has(key)){run.put(key,fact);commit()}
            bubble.text=fact;bubble.visibility=View.VISIBLE
        }
    }
    if(question!=null && DeepSeek.ready() && !run.has(key)){
        val material=JSONObject()
        for(field in listOf("tag","prompt","answer","explanation")) material.put(field,question.optString(field).take(350))
        Thread {
            val result=DeepSeek.forestLessons("根据这份教材内容给小学生讲一个同知识点的小发现，配一个贴近森林小路的例子。只输出一两句中文陈述句，不提问、不加标题，最多85字。教材：$material")
                ?.trim()?.takeIf { it.length in 6..95 && it.none { ch->ch in "\n{}[]`" } }
            runOnUiThread { if(world.isAttachedToWindow && !run.has(key)) generated=result }
        }.apply { isDaemon=true;start() }
    }
    return { camera ->
        val fraction=anchor-camera
        val visible=abs(fraction-.36f)<.34f && !run.has("animalInteraction") && !run.has("glideTime")
        squirrel.visibility=if(visible) View.VISIBLE else View.INVISIBLE
        squirrel.translationX=fraction*world.width-squirrel.width/2f
        squirrel.translationY=ground*world.height-squirrel.height
        if(!visible)bubble.visibility=View.INVISIBLE
        if(bubble.visibility==View.VISIBLE){
            bubble.translationX=(fraction*world.width-bubble.width/2).coerceIn(0f,(world.width-bubble.width).coerceAtLeast(0).toFloat())
            bubble.translationY=(squirrel.translationY-bubble.height).coerceAtLeast(0f)
        }
    }
}
