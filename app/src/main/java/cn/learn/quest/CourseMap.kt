package cn.learn.quest

import android.app.AlertDialog
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout


private fun Main.filters(values: List<Triple<String,String,List<String>>>) {
    val row = LinearLayout(this)
    values.forEach { (key,current,options) ->
        row.addView(Button(this).apply {
            text = "$current ▾"
            setTextColor(0xff254855.toInt())
            setPadding(dp(12),0,dp(12),0)
            val border = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xffffe9ab.toInt()); setStroke(dp(2),0xff9a743f.toInt())
                cornerRadius = dp(4).toFloat()
            }
            background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x409a743f),border,null)
            layoutParams = LinearLayout.LayoutParams(-2,dp(48)).apply {
                rightMargin = dp(5); bottomMargin = dp(5)
            }
            setOnClickListener {
                AlertDialog.Builder(this@filters).setItems(options.toTypedArray()) { _, i ->
                    data.edit().putString(key,options[i]).commit()
                    map()
                }.show()
            }
        })
    }
    panel.addView(HorizontalScrollView(this).apply { addView(row) })
}

fun Main.map() {
    screen("map","课程地图")
    val grade = data.getString("grade","四年级")!!
    val subject = data.getString("subject","数学")!!
    val books = library.books.filter { it.getString("subject") == subject && it.getString("grade") == grade }
    val editions = books.map { it.getString("edition") }.distinct() + "原创体验"
    val edition = data.getString("edition","知识点自学").takeIf { it in editions } ?: editions.first()
    val selected = books.filter { it.getString("edition") == edition }
    val terms = selected.map { it.getString("term") }.distinct()
    val term = data.getString("term","上册").takeIf { it in terms } ?: terms.firstOrNull()
    val sceneryColumn = panel
    useRightPanel()
    filters(listOf(Triple("grade",grade,listOf("四年级","五年级","六年级")),
        Triple("subject",subject,listOf("语文","数学","英语")),Triple("edition",edition,editions)))
    if (term != null) filters(listOf(Triple("term",term,terms)))
    val entries = if (edition == "原创体验") library.demo.filter { it.getString("subject") == subject }
        else selected.filter { it.getString("term") == term }.flatMap { it.getJSONArray("levels").objects() }
    val chapters = entries.groupBy { it.optString("unit","跨年级体验") }
    fun openChapter(name: String) {
        val items = chapters.getValue(name)
        screen("chapter","$subject · $name")
        label("$grade · $edition · " + (term ?: "体验关"))
        panel.addView(Trail(this,-1,items.size.coerceAtMost(4)),-1,dp(155))
        useRightPanel()
        for (level in items) {
            val key = level.getString("id")
            label(level.getString("point"),22)
            if (level !in levels) { label(level.getString("status")); continue }
            val count = level.getJSONArray("questions").length()
            label("最佳 " + data.getInt("best:$key",0) + "/$count   " + "★".repeat(data.getInt("stars:$key",0)))
            label(level.optString("status","原创体验 · 待双审"),15)
            if (level.has("example")) label(level.getString("objective") + "\n" + level.getString("example"))
            val saved = checkpoint(key)
            if (saved != null) button("继续本关 · 第 ${saved.getInt("index")+1} 题") { resumeLevel(saved) }
            button("开始闯关 · " + level.getString("point")) { begin(level,false) }
            if (data.getStringSet("miss:$key",emptySet()).orEmpty().isNotEmpty())
                button("复练本关错题") { begin(level,true) }
        }
        button("返回课程地图") { map() }
    }
    if (entries.isEmpty()) label("本册暂无可学习的章节，可切换版本或学科。")
    panel = sceneryColumn
    chapters.keys.toList().chunked(4).forEachIndexed { page,names -> chapterScene(names,page*4,::openChapter) }
    useRightPanel()
    chapters.entries.forEachIndexed { index, (name, items) ->
        val done = items.count { data.contains("stars:" + it.getString("id")) }
        button("第 ${index+1} 章 · $name　$done/${items.size} 关") { openChapter(name) }
    }
    button("返回探险岛") { home() }
}

private fun Main.chapterScene(names: List<String>, first: Int, open: (String) -> Unit) {
    val frame = android.widget.FrameLayout(this)
    val trail = Trail(this,-1,names.size)
    frame.addView(trail,-1,-1)
    val height = dp(205)
    names.forEachIndexed { i,name ->
        val marker = Button(this).apply {
            text = (first+i+1).toString()
            contentDescription = "进入第 ${first+i+1} 章 · $name"
            minimumWidth = 0
            minWidth = 0
            setPadding(0,0,0,0)
            setTextColor(android.graphics.Color.WHITE)
            setTypeface(android.graphics.Typeface.MONOSPACE,android.graphics.Typeface.BOLD)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xff214f59.toInt()); setStroke(dp(2),0xffffdc80.toInt()); cornerRadius = dp(3).toFloat()
            }
            setOnClickListener { open(name) }
        }
        val size = dp(48)
        frame.addView(marker,android.widget.FrameLayout.LayoutParams(size,size))
        frame.addOnLayoutChangeListener { _, l, _, r, _, _, _, _, _ ->
            marker.translationX = (r-l)*(i+.5f)/names.size-size/2f
            marker.translationY = height*trail.markerHeight(i)-size
        }
    }
    panel.addView(frame,-1,height)
}
