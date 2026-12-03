package cn.learn.quest

import android.app.AlertDialog
import org.json.JSONArray
import org.json.JSONObject

fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
fun JSONArray.strings() = (0 until length()).map { getString(it) }
fun Main.pick(key: String, options: List<String>, current: String) {
    button(current + " ▾") {
        AlertDialog.Builder(this).setItems(options.toTypedArray()) { _, i ->
            data.edit().putString(key,options[i]).commit()
            map()
        }.show()
    }
}
fun Main.map() {
    screen("map","课程地图")
    val grade = data.getString("grade","四年级")!!
    val edition = data.getString("edition","知识点自学")!!
    val subject = data.getString("subject","数学")!!
    pick("grade",listOf("四年级","五年级","六年级"),grade)
    pick("subject",listOf("语文","数学","英语"),subject)
    val books = library.books.filter { it.getString("subject") == subject && it.getString("grade") == grade }
    val editions = books.map { it.getString("edition") }.distinct() + "原创体验"
    val selected = edition.takeIf { it in editions } ?: editions.first()
    pick("edition",editions,selected)
    if (selected != "原创体验") {
        books.filter { it.getString("edition") == selected }.forEach { book ->
            label(book.getString("term"),22)
            val entries = book.getJSONArray("levels").objects()
            if (entries.isEmpty()) label("制作中｜校本版本和单元目录待确认，已审校题 0 道")
            entries.forEach { level ->
                val key = level.getString("id")
                label(level.getString("unit") + " · " + level.getString("point") + " · " + level.getString("status"))
                if (level in library.levels) {
                    label(level.getString("objective") + "\n" + level.getString("example"))
                    button("开始练习") { begin(level,false) }
                    if (data.getStringSet("miss:$key",emptySet()).orEmpty().isNotEmpty())
                        button("复练错题") { begin(level,true) }
                }
            }
        }
        button("进入原创体验") { data.edit().putString("edition","原创体验").commit(); map() }
    } else {
        val level = library.demo.firstOrNull { it.getString("subject") == subject }
        if (level == null) { label("体验题包暂不可用"); button("返回探险岛") { home() }; return }
        val key = level.getString("id")
        label("跨年级原创练习 · 待双审")
        label(level.getString("point") + " · 6 题\n最佳 " + data.getInt("best:$key",0) + "/6")
        button("开始闯关") { begin(level,false) }
        if (data.getStringSet("miss:$key",emptySet()).orEmpty().isNotEmpty())
            button("复练本关错题") { begin(level,true) }
    }
    if (data.contains("run")) button("继续已保存的关卡") { play() }
    button("返回探险岛") { home() }
}
fun Main.begin(level: JSONObject, review: Boolean) {
    val key = level.getString("id")
    val missed = data.getStringSet("miss:$key",emptySet()).orEmpty()
    val items = level.getJSONArray("questions").objects().map { it.getString("id") }.filter { !review || it in missed }
    val start = {
        val run = JSONObject().put("key",key).put("items",JSONArray(items)).put("index",0)
            .put("score",0).put("review",review)
        data.edit().putString("run",run.toString()).putInt("starts",data.getInt("starts",0)+1).commit()
        play()
    }
    if (data.contains("run")) confirm("用本次练习替换未完成的关卡？",start) else start()
}
fun Main.play() {
    if (budget.exhausted()) return rest()
    val run = JSONObject(data.getString("run",null) ?: return home())
    val key = run.getString("key")
    val level = levels.firstOrNull { it.getString("id") == key } ?: run { data.edit().remove("run").commit(); message("课程已更新，请重新选关"); return map() }
    val items = run.getJSONArray("items")
    val index = run.getInt("index")
    val qid = items.getString(index)
    val q = level.getJSONArray("questions").objects().firstOrNull { it.getString("id") == qid }
    if (q == null) {
        data.edit().remove("run").commit()
        message("题包已更新，请重新选择关卡")
        return map()
    }
    screen("game",level.getString("point"))
    panel.addView(Trail(this,index,items.length()).apply {
        contentDescription = "岛屿路线：第 ${index+1} 站，共 ${items.length()} 站"
    }, -1, dp(96))
    label("第 ${index+1} / ${items.length()} 站")
    label(q.getString("prompt"),24)
    if (!run.has("correct")) {
        val options = q.getJSONArray("options").strings()
        val select: (String) -> Unit = select@{ option ->
                if (page != "game" || run.has("correct") || budget.exhausted()) return@select
                val ok = option == q.getString("answer")
                val missed = data.getStringSet("miss:$key",emptySet()).orEmpty()
                run.put("correct",ok).put("score",run.getInt("score") + if (ok) 1 else 0)
                val known = data.getStringSet("known:$key",emptySet()).orEmpty()
                data.edit().putString("run",run.toString()).putStringSet("known:$key",if (ok) known + qid else known - qid)
                    .putInt("attempts",data.getInt("attempts",0)+1)
                    .putInt("right",data.getInt("right",0)+if (ok) 1 else 0)
                    .putStringSet("miss:$key",if (ok) missed - qid else missed + qid).commit()
                play()
        }
        options.forEach { option -> button(option) { select(option) } }
        if (data.getBoolean("voice",false)) speech.controls(q.getString("prompt"),options,select)
    } else {
        label(if (run.getBoolean("correct")) "答对了！" else "一起看看解题思路")
        label(q.getString("explanation"))
        button(if (index+1 < items.length()) "前往下一站" else "领取通关成就") {
            if (index+1 < items.length()) {
                run.remove("correct")
                run.put("index",index+1)
                data.edit().putString("run",run.toString()).commit()
                play()
            } else settle(run)
        }
    }
    button("保存并退出") { home() }
}
fun Main.settle(run: JSONObject) {
    val key = run.getString("key")
    val score = run.getInt("score")
    val review = run.getBoolean("review")
    val edit = data.edit().remove("run")
    if (!review) {
        val best = maxOf(score,data.getInt("best:$key",0))
        edit.putInt("best:$key",best).putInt("latest:$key",score)
            .putInt("stars:$key",if (best == run.getJSONArray("items").length()) 3 else if (best * 2 >= run.getJSONArray("items").length()) 2 else 1)
        if (data.contains("best:$key") && score > data.getInt("best:$key",0)) edit.putBoolean("improved:$key",true)
    } else edit.putInt("reviews:$key",data.getInt("reviews:$key",0)+1)
    val today = java.time.LocalDate.now().toString()
    val days = data.getStringSet("days",emptySet()).orEmpty()
    edit.putStringSet("days",days + today)
    edit.putInt("coins",data.getInt("coins",0)+score)
        .putInt("finishes:$key",data.getInt("finishes:$key",0)+1).commit()
    screen("result","抵达终点！")
    label("本次答对 $score / " + run.getJSONArray("items").length() + " 题，获得 $score 枚金币。")
    button("查看课程地图") { map() }
    button("返回探险岛") { home() }
}
