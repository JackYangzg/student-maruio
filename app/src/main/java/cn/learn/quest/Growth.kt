package cn.learn.quest

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.time.LocalDate

class StudyClock(private val app: Main) {
    private val handler = Handler(Looper.getMainLooper())
    private var start: Long? = null
    private var owner = ""
    private var date = ""
    private val tick = object : Runnable {
        override fun run() {
            leave()
            if (exhausted()) app.rest() else enter()
        }
    }
    private fun today() = LocalDate.now().toString()
    fun exhausted() = app.data.getLong("usage:" + today(),0) >= app.data.getInt("limit",20) * 60000L
    fun enter() {
        if (start != null) return
        start = SystemClock.elapsedRealtime()
        owner = app.id
        date = today()
        handler.postDelayed(tick,1000)
    }
    fun leave() {
        handler.removeCallbacks(tick)
        val since = start ?: return
        start = null
        if (owner != app.id) return
        val key = "usage:$date"
        app.data.edit().putLong(key,app.data.getLong(key,0) + SystemClock.elapsedRealtime() - since).commit()
    }
}
fun Main.growth() {
    screen("growth","我的成长册")
    val days = data.getStringSet("days",emptySet()).orEmpty().size
    label("学习 $days 天 · 金币 " + data.getInt("coins",0) + " · 经验 " + data.getInt("xp",0))
    for (book in library.books) {
        val entries = book.getJSONArray("levels").objects().filter { it in levels }
        if (entries.isEmpty()) continue
        val title = listOf("subject","grade","term","edition").joinToString(" · ") { book.getString(it) }
        // 按章统计已通关数(章节路线存档),替代从未写入过的旧关卡星级。
        val groups = entries.groupBy { it.optString("chapter", it.optString("unit","跨年级体验")) }
        val doneChapters = groups.count { (name,members) -> data.getInt("finishes:"+chapterKey(name,members),0) > 0 }
        button("$title　$doneChapters/${groups.size} 章已通关") { chapterGrowth(title,entries) }
    }
    if (library.demo.isNotEmpty()) button("跨年级原创体验") { chapterGrowth("跨年级原创体验",library.demo) }
    button("返回探险岛") { home() }
}

private fun Main.chapterGrowth(title: String, entries: List<org.json.JSONObject>) {
    screen("chapterGrowth",title)
    entries.groupBy { it.optString("unit",it.getString("subject")) }.forEach { (chapter,group) ->
        label(chapter,24)
        // 章节闯关战绩:来自章节路线存档(stars/finishes:ch:章名)。
        group.map { it.optString("chapter", it.optString("unit", chapter)) }.distinct().forEach { ch ->
            val routeId=chapterKey(ch,entries.filter{it.optString("chapter",it.optString("unit",chapter))==ch})
            val s = data.getInt("stars:$routeId",0)
            val f = data.getInt("finishes:$routeId",0)
            if (f>0 || s>0) label("「$ch」闯关 · " + "★".repeat(s) + "☆".repeat(3-s) + " · 已闯 $f 次",18)
        }
        group.forEach { level ->
            val key = level.getString("id")
            val count = level.getJSONArray("questions").length()
            val stars = data.getInt("stars:$key",0)
            val reviews = data.getInt("reviews:$key",0)
            val known = data.getStringSet("known:$key",emptySet()).orEmpty().size
            label(level.getString("subject") + " · " + level.getString("point"),22)
            label("★".repeat(stars) + "☆".repeat(3-stars) + "   最佳 " + data.getInt("best:$key",0) +
                "/$count · 最近 " + data.getInt("latest:$key",0) + "/$count\n当前掌握 $known/$count 道 · 已复练 $reviews 次")
            if (data.contains("interactions:$key")) label("最近答题分 " + data.getInt("arcade:$key",0) + " · 互动分 " + data.getInt("interactions:$key",0))
            else if (data.contains("arcade:$key")) label("最近闯关积分 " + data.getInt("arcade:$key",0))
            if (stars > 0) label("徽章 · 探险先锋")
            if (data.getBoolean("improved:$key",false)) label("徽章 · 刷新个人纪录")
            if (reviews > 0) label("徽章 · 温故知新")
            if (stars == 3) label("里程碑 · 完整掌握本关")
        }
    }
    button("返回成长册") { growth() }
}
