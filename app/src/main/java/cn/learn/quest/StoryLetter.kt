package cn.learn.quest

import android.graphics.*
import android.view.Gravity
import android.view.View
import android.widget.*
import android.text.Layout
import android.text.StaticLayout
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlin.random.Random

internal fun Main.storySettings() {
    screen("storySettings","故事大模型设置")
    label("使用火山方舟生成中文短故事。仅发送随机的动物、地点和小物件。未配置时可读本机故事。",15)
    val model=input("模型或推理接入点 ID")
    model.setText(global.getString("storyModel",""))
    val key=input("方舟 API Key（留空保留现有密钥）")
    key.inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
    button("保存") {
        val edit=global.edit().putString("storyModel",model.text.toString().trim())
        if(key.text.isNotBlank()) edit.putString("storyKey",key.text.toString().trim())
        edit.commit(); parent()
    }
    button("关闭联网故事并清除密钥") {
        global.edit().remove("storyKey").remove("storyModel").commit(); parent()
    }
}

private data class StoryIdea(val hero:String,val place:String,val objectName:String,val local:String)
private fun idea(seed:Int):StoryIdea {
    val r=Random(seed)
    val hero=listOf("小水獭","灰耳兔","小狐狸","花栗鼠").random(r)
    val place=listOf("溪边","竹林","山脚","果园").random(r)
    val stories=listOf(
        "风铃" to "${hero}在${place}捡到一只不响的风铃。它往铃里放了一颗圆石子。晚风一吹，叮！迷路的小鸭听见铃声，摇摇摆摆找到了回家的桥。",
        "叶子船" to "${hero}在${place}折了一只叶子船。刚下过雨，蚂蚁们正对着水洼发愁。它把船轻轻推过去。最后一只蚂蚁上岸时，回头留下了一粒花籽当船票。",
        "蓝纽扣" to "${hero}在${place}发现一颗蓝纽扣。谁丢的呢？雪人摇头，木偶摆手。它把纽扣缝上布袋，第二天袋口开出一朵小蓝花。原来那是一颗种子！")
    val story=stories.random(r)
    return StoryIdea(hero,place,story.first,story.second)
}

private fun generateStory(key:String,model:String,idea:StoryIdea,limit:Int):String {
    val connection=URL("https://ark.cn-beijing.volces.com/api/v3/chat/completions").openConnection() as HttpsURLConnection
    try {
        connection.requestMethod="POST"
        connection.instanceFollowRedirects=false
        connection.connectTimeout=5000
        connection.readTimeout=12000
        connection.doOutput=true
        connection.setRequestProperty("Authorization","Bearer $key")
        connection.setRequestProperty("Content-Type","application/json")
        val prompt="给小学生写一则温暖、有小转折的完整中文童话。${idea.hero}在${idea.place}遇到${idea.objectName}。只写一段正文，不加标题、链接或标记。含标点最多${limit}个字。"
        val payload=JSONObject().put("model",model).put("max_tokens",384)
            .put("messages",JSONArray().put(JSONObject().put("role","user").put("content",prompt)))
        connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val json=connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
        return json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim()
    } finally { connection.disconnect() }
}

internal fun Main.closeStory() {
    val run=JSONObject(data.getString("run",null) ?: return home())
    run.remove("readingStory")
    data.edit().putString("run",run.toString()).commit()
    play()
}

internal fun Main.storyLetter(run:JSONObject) {
    screen("story","故事来信")
    val root=FrameLayout(this).apply { setBackgroundColor(0xff465752.toInt()); setPadding(dp(18),dp(10),dp(18),dp(10)) }
    val sheet=LinearLayout(this).apply {
        orientation=LinearLayout.VERTICAL
        setPadding(dp(24),dp(10),dp(24),dp(7))
    }
    root.addView(sheet,-1,-1)
    sheet.background=object:android.graphics.drawable.Drawable() {
        val ink=Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(c:Canvas) {
            val w=bounds.width().toFloat(); val h=bounds.height().toFloat()
            ink.color=0xfffff1cf.toInt(); c.drawRoundRect(0f,0f,w,h,dp(5).toFloat(),dp(5).toFloat(),ink)
            ink.color=0xffe6c6a3.toInt(); val fold=dp(21).toFloat()
            c.drawPath(Path().apply { moveTo(w-fold,0f); lineTo(w,fold); lineTo(w-fold,fold); close() },ink)
            c.save()
            val cx=w-dp(55); val cy=dp(19).toFloat()
            c.rotate(-9f,cx,cy)
            ink.color=0xffad6755.toInt(); ink.style=Paint.Style.STROKE; ink.strokeWidth=dp(1).toFloat()
            c.drawOval(cx-dp(25),cy-dp(10),cx+dp(25),cy+dp(10),ink)
            ink.style=Paint.Style.FILL; ink.textAlign=Paint.Align.CENTER; ink.textSize=dp(10).toFloat()
            c.drawText("探险岛",cx,cy+dp(3),ink)
            c.restore()
            ink.color=0xffe6b9a6.toInt(); c.drawLine(dp(16).toFloat(),0f,dp(16).toFloat(),h,ink)
        }
        override fun setAlpha(a:Int) {}
        override fun setColorFilter(f:ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity()=android.graphics.PixelFormat.TRANSLUCENT
    }
    sheet.addView(TextView(this).apply {
        text="故事来信"; textSize=19f; setTextColor(0xff754938.toInt()); typeface=Typeface.SERIF
    })
    val body=object:TextView(this) {
        val line=Paint().apply { color=0xffddcfb1.toInt() }
        override fun onDraw(c:Canvas) {
            val spacing=lineHeight.coerceAtLeast(1)
            var y=baseline+dp(3)
            while(y<height) { c.drawLine(0f,y.toFloat(),width.toFloat(),y.toFloat(),line); y+=spacing }
            super.onDraw(c)
        }
    }.apply {
        textSize=16f; typeface=Typeface.SERIF; setTextColor(0xff483a36.toInt())
        setLineSpacing(dp(3).toFloat(),1f); text="信纸正在展开……"
    }
    sheet.addView(body,LinearLayout.LayoutParams(-1,0,1f))
    val footer=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
    sheet.addView(footer)
    footer.addView(TextView(this).apply { text="探险岛邮局  ✉"; textSize=13f; setTextColor(0xffa35443.toInt()) },LinearLayout.LayoutParams(0,-2,1f))
    footer.addView(Button(this).apply { text="收起信纸"; setOnClickListener { closeStory() } })
    setContentView(root)
    body.post {
        if(!root.isAttachedToWindow) return@post
        fun fits(s:String)=StaticLayout.Builder.obtain(s,0,s.length,body.paint,body.width.coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(body.lineSpacingExtra,1f).build().height<=body.height
        val limit=((body.height/body.lineHeight.coerceAtLeast(1))*(body.width/body.paint.measureText("林"))).toInt().coerceIn(24,110)
        val scene=idea(run.optInt("layoutSeed"))
        fun show(candidate:String) {
            val story=listOf(candidate,scene.local,"小兔拾起落叶，折成小船，送蚂蚁过了雨后的水洼。","小兔撑起叶伞，送小虫回家。").firstOrNull {
                it.isNotBlank() && it.length<=limit && fits(it)
            } ?: "雨停了，小兔到家了。"
            body.text=story
            run.put("storyText",story)
            data.edit().putString("run",run.toString()).commit()
        }
        val key=global.getString("storyKey","").orEmpty()
        val model=global.getString("storyModel","").orEmpty()
        if(run.has("storyText") || key.isBlank() || model.isBlank()) show(run.optString("storyText",scene.local))
        else Thread {
            val story=runCatching { generateStory(key,model,scene,limit) }.getOrDefault(scene.local)
            runOnUiThread { if(root.isAttachedToWindow && page=="story") show(story) }
        }.start()
    }
}
