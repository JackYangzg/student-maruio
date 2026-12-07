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
internal fun Main.trailTutor(world:FrameLayout,run:JSONObject,ground:Float,speaker:()->TrailSpeaker?,commit:()->Unit,cast:List<String> = emptyList()):(Float,Float,Float)->Unit {
    val index=run.getInt("index")
    val key="animalTale$index"
    val qid=run.getJSONArray("items").optString(index)
    val level=levels.firstOrNull {it.optString("id")==run.optString("key")}
    val question=(run.optJSONArray("questions") ?: level?.optJSONArray("questions"))?.objects()?.find {it.optString("id")==qid}
    val fallback=localTrailFact(question,level?.optString("subject").orEmpty())
    var generated=emptyMap<String,String>()
    var active:String?=null
    var lastSpeaker:TrailSpeaker?=null
    var lastX=Float.NaN
    var lastFeet=Float.NaN
    var dismissed=false
    val bubble=TextView(this).apply {
        visibility=View.INVISIBLE;textSize=15f;setTextColor(Color.rgb(53,48,36))
        setPadding(dp(10),dp(7),dp(10),dp(7))
        background=GradientDrawable().apply {setColor(0xfffff6db.toInt());cornerRadius=dp(12).toFloat()}
        setOnClickListener {dismissed=true;visibility=View.INVISIBLE}
    }
    world.addView(bubble,FrameLayout.LayoutParams(dp(240),-2))
    if(question!=null && DeepSeek.ready()){
        val material=JSONObject()
        for(field in listOf("tag","prompt","answer","explanation")) material.put(field,question.optString(field).take(350))
        val briefs=JSONObject()
        cast.distinct().filterNot {run.has("$key-$it")}.forEach {briefs.put(it,AnimalAnecdotes.scene(it,index))}
        if(briefs.length()>0) Thread {
            val raw=DeepSeek.forestLessons("教材：$material。角色与各自的情节素材：$briefs。给每个角色写一个不同的森林小故事，在事件和结果中自然讲清教材知识。不要共用开头或结尾，不要只换动物名。每篇两三句、最多85字。仅输出 JSON 对象，沿用角色键，值是故事正文。")
            val bundle=runCatching {JSONObject(raw.orEmpty().trim().removePrefix("```json").removeSuffix("```").trim())}.getOrNull()
            val tales=cast.distinct().mapNotNull { id->
                val text=(bundle?.opt(id) as? String)?.trim() ?: return@mapNotNull null
                if(text.length in 12..90 && '\n' !in text) id to text else null
            }.toMap()
            runOnUiThread { if(world.isAttachedToWindow) generated=tales.filterValues { story->tales.values.count {it==story}==1 } }
        }.apply { isDaemon=true;start() }
    }
    return { camera,playerX,playerFeet ->
        val nearby=speaker()
        val stationary=playerX==lastX && playerFeet==lastFeet
        val npc=when {
            run.has("glideTime") -> null
            stationary && lastSpeaker!=null && nearby?.id!=active && !run.has("animalInteraction") -> lastSpeaker
            else -> nearby
        }
        lastX=playerX
        lastFeet=playerFeet
        lastSpeaker=npc
        if(active!=npc?.id){
            active=npc?.id;dismissed=false
            if(npc!=null){
                val entry="$key-${npc.id}"
                val fact=run.optString(entry).ifBlank {generated[npc.id] ?: (AnimalAnecdotes.scene(npc.id,index)+"\n"+fallback)}
                if(!run.has(entry)){run.put(entry,fact);commit()}
                bubble.text=fact
            }
        }
        bubble.visibility=if(npc!=null && !dismissed) View.VISIBLE else View.INVISIBLE
        if(npc!=null && !dismissed){
            val px=(npc.x-camera)*world.width
            bubble.translationX=(px-bubble.width/2).coerceIn(0f,(world.width-bubble.width).coerceAtLeast(0).toFloat())
            bubble.translationY=((ground-npc.feet-.17f)*world.height-bubble.height).coerceAtLeast(0f)
        }
    }
}
