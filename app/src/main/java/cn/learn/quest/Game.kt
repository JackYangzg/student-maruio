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

/** 每次进入关卡从章节题池中抽取的题量;题库是整体,同一关每次刷出的题可以不同。 */
const val SESSION_QUESTIONS = 8

fun Main.begin(level: JSONObject, review: Boolean) {
    val key = level.getString("id")
    val missed = data.getStringSet("miss:$key",emptySet()).orEmpty()
    val pool = level.getJSONArray("questions").objects().map { it.getString("id") }
    val items = if (review) pool.filter { it in missed }
        else pool.shuffled().take(SESSION_QUESTIONS)
    val start = {
        // 把抽中的完整题目内嵌进存档:章节路线的合成 id 不在题库中,且题库更新后旧存档仍可续玩。
        val byId = level.getJSONArray("questions").objects().associateBy { it.getString("id") }
        val chosen = JSONArray(items.mapNotNull { byId[it] })
        val run = JSONObject().put("key",key).put("items",JSONArray(items)).put("index",0)
            .put("score",0).put("review",review).put("questions",chosen)
        activate(run,true)
    }
    if (checkpoint(key) != null) confirm("重新开始本关？本关上一次未完成的练习将被替换。",start) else start()
}
fun Main.play() {
    if (budget.exhausted()) return rest()
    val run = JSONObject(data.getString("run",null) ?: return home())
    val key = run.getString("key")
    val embedded = run.optJSONArray("questions")?.objects()
    val level = levels.firstOrNull { it.getString("id") == key }
    if (level == null && embedded.isNullOrEmpty()) {
        data.edit().remove("run").commit()
        message("题库已更新，上次闯关进度已重置")
        return map()
    }
    val point = level?.optString("chapter",level.optString("point")) ?: key.removePrefix("ch:")
    val items = run.getJSONArray("items")
    val index = run.getInt("index")
    val qid = items.getString(index)
    val q = (embedded ?: level!!.getJSONArray("questions").objects())
        .firstOrNull { it.getString("id") == qid }
    if (q == null) {
        data.edit().remove("run").commit()
        message("题包已更新，请重新选择关卡")
        return map()
    }
    screen("game",point)
    val fill = q.optString("type") == "填空"
    val multi = q.optString("type") == "多选"
    run.put("fillStation",fill).put("multiStation",multi)
    val options = if (fill) listOf("顶卷轴 · 填空") else q.getJSONArray("options").strings()
        val select: (String) -> Unit = select@{ option ->
                if ((page != "game" && page != "writing") || run.has("correct") || budget.exhausted()) return@select
                val ok = if (fill) {
                    val accepted = q.optJSONArray("aliases")?.strings().orEmpty()+q.getString("answer")
                    accepted.any { normalizeAnswer(it) == normalizeAnswer(option) }
                } else option == q.getString("answer")
                val missed = data.getStringSet("miss:$key",emptySet()).orEmpty()
                if (fill || multi) run.put("released",true)
                run.put("correct",ok).put("score",run.getInt("score") + if (ok) 1 else 0)
                run.put("points",run.optInt("points")+if(ok) 10 else -5)
                val known = data.getStringSet("known:$key",emptySet()).orEmpty()
                data.edit().putString("run",run.toString()).putStringSet("known:$key",if (ok) known + qid else known - qid)
                    .putInt("xp",data.getInt("xp",0)+if(ok) 3 else 0)
                    .putInt("attempts",data.getInt("attempts",0)+1)
                    .putInt("right",data.getInt("right",0)+if (ok) 1 else 0)
                    .putStringSet("miss:$key",if (ok) missed - qid else missed + qid).commit()
                play()
        }
    val feedback = run.has("correct")
    val heading = "第 ${index+1}/${items.length()} 站"
    val prompt = if (feedback) {
        if (run.getBoolean("correct")) "答对了！向右前进 →" else "答错了，看解析后向右前进 →"
    } else q.getString("prompt") + if (multi) "\n多选题：碰到选项后打开勾选面板，须全部选对。" else ""
    val initialX = run.optDouble("worldX",index*1.15+.16).toFloat()
    val persist: (Float) -> Unit = { x ->
        if (page == "game") {
            run.put("worldX",x.toDouble())
            data.edit().putString("run",run.toString()).commit()
        }
    }
    val respond: (String) -> Unit = { answer ->
        when {
            fill -> writeAnswer(q,level?.optString("subject") ?: "",select)
            multi -> writeMultiAnswer(q,select)
            else -> select(answer)
        }
    }
    stage(heading,prompt,options,key.hashCode(),index,initialX,persist,run,{ data.edit().putString("run",run.toString()).commit() },feedback,respond) {
            if (index+1 < items.length()) {
                for (field in listOf("correct","chosen","released","collected","dropAge","explained")) run.remove(field)
                run.put("index",index+1)
                data.edit().putString("run",run.toString()).commit()
                play()
            } else settle(run)
    }
    pauseVoice = if (!feedback && data.getBoolean("voice",false)) {
        { speech.readControl(q.getString("prompt")) }
    } else null
    // 做错才弹解析：答对不弹；explained 标记保证暂停/返回后不重复弹出。
    if (feedback && !run.getBoolean("correct") && !run.optBoolean("explained")) {
        run.put("explained",true)
        data.edit().putString("run",run.toString()).commit()
        AlertDialog.Builder(this)
            .setTitle("答错了，再学一招")
            .setMessage("正确答案：" + q.getString("answer") + "\n\n" +
                q.optString("explanation","本题暂无解析"))
            .setPositiveButton("知道了",null)
            .show()
    }
}

fun Main.pauseGame() {
    saveWorld?.invoke()
    val voice = pauseVoice
    screen("pause","游戏暂停")
    label("方向键移动，↑ 跳跃上台阶，✦ 发射能量弹。跳顶卷轴填写答案；多选题碰到选项后打开勾选面板。")
    button("继续游戏") { play() }
    voice?.invoke()
    button("保存并返回地图") { map() }
}
fun Main.settle(run: JSONObject) {
    val key = run.getString("key")
    val score = run.getInt("score")
    val review = run.getBoolean("review")
    val edit = data.edit().remove("run").putInt("arcade:$key",run.optInt("points"))
    if (!review) {
        val best = maxOf(score,data.getInt("best:$key",0))
        val count = run.getJSONArray("items").length()
        val stars = if (score == count) 3 else if (score * 2 >= count) 2 else 1
        edit.putInt("best:$key",best).putInt("latest:$key",score)
            .putInt("stars:$key",maxOf(stars,data.getInt("stars:$key",0)))
        if (data.contains("best:$key") && score > data.getInt("best:$key",0)) edit.putBoolean("improved:$key",true)
    } else edit.putInt("reviews:$key",data.getInt("reviews:$key",0)+1)
    val today = java.time.LocalDate.now().toString()
    val days = data.getStringSet("days",emptySet()).orEmpty()
    edit.putStringSet("days",days + today)
    edit.putInt("coins",data.getInt("coins",0)+score)
        .putInt("finishes:$key",data.getInt("finishes:$key",0)+1).commit()
    screen("result","抵达终点！")
    label("本关积分 ${run.optInt("points")} · 档案经验 ${data.getInt("xp",0)} XP")
    label("本次答对 $score / " + run.getJSONArray("items").length() + " 题，获得 $score 枚金币。")
    button("查看课程地图") { map() }
    button("返回探险岛") { home() }
}

fun Main.resumeLevel(run: JSONObject) = activate(run,false)

private fun normalizeAnswer(text: String) = java.text.Normalizer.normalize(text,java.text.Normalizer.Form.NFKC)
    .trim().trimEnd('。','.', '！','!','？','?').trim().lowercase(java.util.Locale.ROOT)

private fun Main.writeMultiAnswer(q: JSONObject, submit: (String) -> Unit) {
    saveWorld?.invoke()
    val options = q.getJSONArray("options").strings()
    val checked = BooleanArray(options.size)
    screen("writing","多选题 · 游戏已暂停")
    label(q.getString("prompt") + "\n请选择所有正确选项，漏选或多选都不得分。")
    AlertDialog.Builder(this)
        .setTitle("多选题")
        .setMultiChoiceItems(options.toTypedArray(),checked) { _,which,isChecked -> checked[which] = isChecked }
        .setPositiveButton("提交") { _, _ ->
            val answer = checked.indices.filter { checked[it] }.joinToString("、") { ('A'+it).toString() }
            if (answer.isEmpty()) {
                play()
                message("请至少选择一个选项")
            } else submit(answer)
        }
        .setNegativeButton("返回") { _, _ -> play() }
        .setOnCancelListener { play() }
        .show()
}

private fun Main.writeAnswer(q: JSONObject, subject: String, submit: (String) -> Unit) {
    saveWorld?.invoke()
    screen("writing","填空 · 游戏已暂停")
    label(q.getString("prompt"))
    val field = input("填写答案")
    field.imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI or android.view.inputmethod.EditorInfo.IME_ACTION_DONE
    field.isSaveEnabled = false
    val finish = {
        val value = field.text.toString().trim()
        if (value.isEmpty()) message("请先输入或说出答案") else {
            (getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                .hideSoftInputFromWindow(field.windowToken,0)
            submit(value)
        }
    }
    field.setOnEditorActionListener { _,action,_ ->
        if (action == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) { finish(); true } else false
    }
    button("提交答案") { finish() }
    if (data.getBoolean("voice",false)) {
        val english = subject == "英语"
        speech.dictation(if (english) "en-US" else "zh-CN") { field.setText(it); field.setSelection(it.length) }
    }
    button("返回关卡") { play() }
}
