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
    val demo = library.demo.filter { it.getString("subject") == subject }
    val editions = books.map { it.getString("edition") }.distinct() +
        if (demo.isEmpty()) emptyList() else listOf("原创体验")
    val edition = data.getString("edition","知识点自学").takeIf { it in editions } ?: editions.firstOrNull().orEmpty()
    val selected = books.filter { it.getString("edition") == edition }
    val terms = selected.map { it.getString("term") }.distinct()
    val term = data.getString("term","上册").takeIf { it in terms } ?: terms.firstOrNull()
    val sceneryColumn = panel
    useRightPanel()
    filters(listOf(Triple("grade",grade,listOf("三年级","四年级","五年级","六年级")),
        Triple("subject",subject,listOf("语文","数学","英语","科学")),Triple("edition",edition,editions)))
    if (term != null) filters(listOf(Triple("term",term,terms)))
    val entries = if (edition == "原创体验") demo
        else selected.filter { it.getString("term") == term }.flatMap { it.getJSONArray("levels").objects() }
    val chapters = entries.groupBy { it.optString("chapter", it.optString("unit","跨年级体验")) }
    // 每章最多 5 关,题池不足时按每关抽题量自动缩减,保证章节间均匀。
    val itinerary = org.json.JSONArray()
    chapters.forEach { (name, members) ->
        itinerary.put(org.json.JSONObject().put("name",name).put("subject",subject).put("key",chapterKey(name,members))
            .put("levels",org.json.JSONArray(members.map { it.getString("id") })))
    }
    fun openChapter(name: String) {
        val items = chapters.getValue(name)
        val all = org.json.JSONArray()
        items.forEach { it.getJSONArray("questions").objects().forEach { all.put(it) } }
        val key = chapterKey(name,items)
        val theme = chapters.keys.indexOf(name) % 12
        val chapterLevel = org.json.JSONObject(itinerary.getJSONObject(chapters.keys.indexOf(name)).toString()).put("count",routeCount(all.length()))
            .put("itinerary",itinerary).put("theme",theme).put("id",key).put("point",name).put("questions",all)
            .put("status","章节题池 · 随机抽题")
        screen("chapter","$subject · $name")
        label("$grade · $edition · " + (term ?: "体验关"))
        val routeLevels = routeCount(all.length())
        // 每一节(知识点)的掌握进度:答对即计入 known 题集,实时可见。
        val knownIds = data.getStringSet("known:$key",emptySet()).orEmpty()
        items.forEach { level ->
            val qids = level.getJSONArray("questions").objects().map { it.getString("id") }
            val mastered = qids.count { it in knownIds }
            label("· ${level.optString("point")}　掌握 $mastered/${qids.size} 题",15)
        }
        panel.addView(Trail(this,routeLevels.coerceAtMost(4),key.hashCode(),theme),-1,dp(155))
        useRightPanel()
        if (all.length() == 0) { label("本章暂无题目。"); button("返回课程地图") { map() }; return }
        label("本章题库共 ${all.length()} 题,每关随机抽取最多 ${data.getInt("length",8)} 题,可反复挑战。",15)
        val saved = checkpoint(key)
        if (saved != null) button("继续上次闯关 · 第 ${saved.getInt("index")+1} 题") { resumeLevel(saved) }
        val best = data.getInt("best:$key",0)
        if (best > 0) label("单局最多答对 $best 题   " + "★".repeat(data.getInt("stars:$key",0)))
        for (n in 1..routeLevels) button("第 $n 关 · 开始闯关(随机抽题)") { begin(chapterLevel,false,n) }
        if (data.getStringSet("miss:$key",emptySet()).orEmpty().isNotEmpty())
            button("本章错题闯关") { begin(chapterLevel,true) }
        button("返回课程地图") { map() }
    }
    if (entries.isEmpty()) label("本册暂无可学习的章节，可切换版本或学科。")
    panel = sceneryColumn
    chapters.keys.toList().chunked(4).forEachIndexed { page,names -> chapterScene(names,page*4,{chapterKey(it,chapters.getValue(it))},::openChapter) }
    useRightPanel()
    chapters.entries.forEach { (name, items) ->
        // 章节进度标识:掌握题数随答对实时增长,通关后另加星级与次数。
        val key=chapterKey(name,items)
        val pool = items.flatMap { it.getJSONArray("questions").objects() }
        val knownIds = data.getStringSet("known:$key",emptySet()).orEmpty()
        val mastered = pool.count { it.getString("id") in knownIds }
        val stars = data.getInt("stars:$key",0)
        val finishes = data.getInt("finishes:$key",0)
        val badge = "　掌握 $mastered/${pool.size} 题" + if (finishes>0)
            "　" + "★".repeat(stars) + "☆".repeat(3-stars) + " · 已闯 $finishes 次" else ""
        button("$name$badge") { openChapter(name) }
    }
    button("返回探险岛") { home() }
}

private fun Main.chapterScene(names: List<String>, first: Int, resolve:(String)->String, open: (String) -> Unit) {
    val frame = android.widget.FrameLayout(this)
    val trail = Trail(this,names.size)
    frame.addView(trail,-1,-1)
    val height = dp(205)
    names.forEachIndexed { i,name ->
        val marker = Button(this).apply {
            text = (first+i+1).toString() + if (data.getInt("finishes:"+resolve(name),0)>0) "✓" else ""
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
