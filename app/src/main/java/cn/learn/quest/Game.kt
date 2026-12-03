package cn.learn.quest

import android.app.AlertDialog
import org.json.JSONArray
import org.json.JSONObject

fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
fun JSONArray.strings() = (0 until length()).map { getString(it) }
private fun Main.activate(run: JSONObject, fresh: Boolean) {
    val key = run.getString("key")
    val edit = data.edit().remove("paused:$key")
    data.getString("run",null)?.let { previous ->
        val oldKey = JSONObject(previous).getString("key")
        if (oldKey != key) edit.putString("paused:$oldKey",previous)
    }
    if (fresh) edit.putInt("starts",data.getInt("starts",0)+1)
    edit.putString("run",run.toString()).commit()
    play()
}

fun Main.checkpoint(key: String): JSONObject? {
    val current = data.getString("run",null)?.let { JSONObject(it) }
    if (current?.getString("key") == key) return current
    return data.getString("paused:$key",null)?.let { JSONObject(it) }
}

fun Main.begin(level: JSONObject, review: Boolean) {
    val key = level.getString("id")
    val missed = data.getStringSet("miss:$key",emptySet()).orEmpty()
    val items = level.getJSONArray("questions").objects().map { it.getString("id") }.filter { !review || it in missed }
    val start = {
        val run = JSONObject().put("key",key).put("items",JSONArray(items)).put("index",0)
            .put("score",0).put("review",review)
        activate(run,true)
    }
    if (checkpoint(key) != null) confirm("重新开始本关？本关上一次未完成的练习将被替换。",start) else start()
}
fun Main.play() {
    if (budget.exhausted()) return rest()
    val run = JSONObject(data.getString("run",null) ?: return home())
    val key = run.getString("key")
    val level = levels.firstOrNull { it.getString("id") == key } ?: run { message("原关卡暂不可用，进度已保留"); return map() }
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
    panel.addView(Trail(this,index,items.length(),key.hashCode()).apply {
        contentDescription = "岛屿路线：第 ${index+1} 站，共 ${items.length()} 站"
    }, -1, dp(144))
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

fun Main.resumeLevel(run: JSONObject) = activate(run,false)
