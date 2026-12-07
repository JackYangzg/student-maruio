package cn.learn.quest

import android.graphics.*
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONObject

internal fun Main.closeStory() {
    val run=JSONObject(data.getString("run",null) ?: return home())
    run.remove("readingStory")
    run.remove("storySource")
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
        textSize=16f*fontScale; typeface=Typeface.SERIF; setTextColor(0xff483a36.toInt())
        setLineSpacing(dp(3).toFloat(),1f); text="信纸正在展开……"
    }
    sheet.addView(ScrollView(this).apply { addView(body) },LinearLayout.LayoutParams(-1,0,1f))
    val footer=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
    sheet.addView(footer)
    footer.addView(TextView(this).apply { text="探险岛邮局  ✉"; textSize=13f; setTextColor(0xffa35443.toInt()) },LinearLayout.LayoutParams(0,-2,1f))
    footer.addView(Button(this).apply { text="收起信纸"; setOnClickListener { closeStory() } })
    setContentView(root)
    loadAdventureStory(run,run.optString("storySource","letter"),body)
}
