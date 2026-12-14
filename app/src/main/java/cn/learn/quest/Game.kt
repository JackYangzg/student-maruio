package cn.learn.quest

import org.json.JSONArray
import org.json.JSONObject

fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
fun JSONArray.strings() = (0 until length()).map { getString(it) }
private fun Main.activate(run: JSONObject, fresh: Boolean) {
    if(budget.exhausted())return rest()
    if (data.getBoolean("learningLocked",false)) return learningLock()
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

fun Main.begin(level: JSONObject, review: Boolean, number:Int=1, subset:Set<String>?=null) {
    if(budget.exhausted())return rest()
    if (data.getBoolean("learningLocked",false)) return learningLock()
    val key = level.getString("id")
    val missed = data.getStringSet("miss:$key",emptySet()).orEmpty()
    val pool = level.getJSONArray("questions").objects().map { it.getString("id") }
    val known=data.getStringSet("known:$key",emptySet()).orEmpty()
    val order=when(data.getString("difficulty","标准")){
        "巩固"->pool.shuffled().sortedBy{it !in known}
        "挑战"->pool.shuffled().sortedBy{it in known}
        else->pool.shuffled()
    }
    val items = if (review) pool.filter { it in missed && (subset==null || it in subset) }
        else order.take(data.getInt("length",SESSION_QUESTIONS).coerceIn(1,8))
    if(items.isEmpty())return message("暂无可练习题目")
    val start = {
        // 把抽中的完整题目内嵌进存档:章节路线的合成 id 不在题库中,且题库更新后旧存档仍可续玩。
        val byId = level.getJSONArray("questions").objects().associateBy { it.getString("id") }
        val slots = mutableMapOf<Int,MutableList<Int>>()
        val chosen = JSONArray()
        for (id in items) {
            val question = JSONObject(byId.getValue(id).toString())
            val choices = question.optJSONArray("options")?.strings()?.toMutableList()
            val correct = question.optString("answer")
            if (choices != null && choices.size > 1 && correct in choices && question.optString("type") != "多选") {
                val remaining = slots.getOrPut(choices.size) { mutableListOf() }
                if (remaining.isEmpty()) remaining.addAll(choices.indices.shuffled())
                choices.remove(correct)
                choices.shuffle()
                choices.add(remaining.removeAt(remaining.lastIndex),correct)
                question.put("options",JSONArray(choices))
            }
            chosen.put(question)
        }
        val run = JSONObject().put("key",key).put("items",JSONArray(items)).put("index",0)
            .put("platformLayout",2).put("lifeHazards",true).put("uniformProps",true).put("theme",level.optInt("theme",key.hashCode())).put("layoutSeed",kotlin.random.Random.nextInt())
            .put("score",0).put("review",review).put("questions",chosen)
        run.put("schemaVersion",2).put("runId",java.util.UUID.randomUUID().toString())
            .put("outcomes",JSONArray()).put("interactionPoints",0).put("bridge",level.optBoolean("bridge"))
        if(level.has("levels")){
            val route=JSONObject()
            for(field in listOf("name","id","theme","count","levels","key","itinerary","subject"))
                if(level.has(field))route.put(field,level.get(field))
            run.put("route",route.put("number",number))
        }
        level.optJSONArray("itinerary")?.let { run.put("itinerary",it) }
        val spare = byId.keys.filter { it !in items }.randomOrNull()
        if (spare!=null) run.put("bonusQuestion",byId.getValue(spare))
        val itinerary = run.optJSONArray("itinerary")?.objects().orEmpty()
        val chapter = itinerary.indexOfFirst { it.optString("key","ch:"+it.getString("name"))==key }
        val specials = mutableListOf("flight")
        if (spare!=null) specials.add("egg")
        if (!review && chapter>=0 && chapter<itinerary.lastIndex) specials.add("portal")
        val previous = data.getString("lastSpecial",null)
        val special = specials.filter { it!=previous }.ifEmpty { specials }.random()
        run.put("special",special).put("encounterCount",kotlin.random.Random.nextInt(3,7).coerceAtMost(items.size))
        data.edit().putString("lastSpecial",special).apply()
        activate(run,true)
    }
    if (checkpoint(key) != null) confirm("重新开始本关？本关上一次未完成的练习将被替换。",start) else start()
}
fun Main.play() {
    if (data.getBoolean("learningLocked",false)) return learningLock()
    if (budget.exhausted()) return rest()
    val run = JSONObject(data.getString("run",null) ?: return home())
    if(run.optInt("schemaVersion")>2){message("请升级应用后继续");return home()}
    if(run.has("bossBattle"))return bossBattle(run)
    if (run.exploring() && run.optBoolean("readingStory")) return storyLetter(run)
    val key = run.getString("key")
    if (!run.has("interactionPoints")) {
        val correct = run.optInt("score")
        val answered = run.optInt("index") + if (run.has("correct")) 1 else 0
        val quizPoints = 10*correct - 5*(answered-correct)
        run.put("interactionPoints",run.optInt("points")-quizPoints).put("points",quizPoints)
    }
    val embedded = run.optJSONArray("questions")?.objects()
    val level = levels.firstOrNull { it.getString("id") == key }
    if (level == null && embedded.isNullOrEmpty()) {
        data.edit().remove("run").commit()
        message("题库已更新，上次闯关进度已重置")
        return map()
    }
    val point = run.optJSONObject("route")?.optString("name") ?: level?.optString("chapter",level.optString("point")) ?: key.removePrefix("ch:")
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
    if(run.optString("phase") in listOf("HINT","EXPLAIN"))return letter(run,q)
    screen("game",point)
    val epoch=screenEpoch
    val fill = q.optString("type") == "填空"
    val multi = q.optString("type") == "多选"
    run.put("fillStation",fill).put("multiStation",multi)
    val options = if (fill) listOf("打开回信 · 填空") else q.getJSONArray("options").strings()
        val select: (String) -> Unit = select@{ option ->
                if ((screenEpoch!=epoch && !(page=="writing" && screenEpoch==epoch+1)) || (page != "game" && page != "writing") || run.has("correct") || budget.exhausted()) return@select
                val ok = if (fill) {
                    val accepted = q.optJSONArray("aliases")?.strings().orEmpty()+q.getString("answer")
                    accepted.any { normalizeAnswer(QuestionMarkdown.render(it).toString()) == normalizeAnswer(option) || normalizeAnswer(it) == normalizeAnswer(option) }
                } else option == q.getString("answer")
                if(run.has("outcomes")){
                    corrective(run,q,option,ok)
                    return@select
                }
                val alreadyCounted=multi && run.optBoolean("multiMissCounted")
                val streak=if(ok) 0 else data.getInt("wrongStreak",0)+(if(alreadyCounted) 0 else 1)
                val lock=!ok && (streak>=3 || index==items.length()-1 && run.optInt("score")==0)
                if (lock) run.put("lockAfterLetter",true)
                val progress=data.edit().putInt("wrongStreak",streak)
                val missed = data.getStringSet("miss:$key",emptySet()).orEmpty()
                if (fill || multi) run.put("released",true)
                run.put("correct",ok).put("score",run.getInt("score") + if (ok) 1 else 0)
                run.put("points",run.optInt("points")+if(ok) 10 else -5)
                val known = data.getStringSet("known:$key",emptySet()).orEmpty()
                progress.putString("run",run.toString()).putStringSet("known:$key",if (ok) known + qid else known - qid)
                    .putInt("xp",data.getInt("xp",0)+if(ok) 3 else 0)
                    .putInt("attempts",data.getInt("attempts",0)+1)
                    .putInt("right",data.getInt("right",0)+if (ok) 1 else 0)
                    .putStringSet("miss:$key",if (ok) missed - qid else missed + qid).commit()
                play()
        }
    fun advanceStation() {
        if (index+1==items.length()) { bossBattle(run); return }
        for (field in listOf("falls","helper","phase","planks","correct","chosen","released","collected","dropAge","explained","mailChoices","mailOpen","multiMissCounted"))
            run.remove(field)
        run.put("index",index+1)
        data.edit().putString("run",run.toString()).commit()
        play()
    }
    if (run.has("correct") && !run.exploring()) {
        screen("answerLetter","✉　信使来信 · 第 ${index+1} 题")
        label(QuestionMarkdown.render(q.getString("prompt")))
        label(QuestionMarkdown.render("正确答案："+q.getString("answer")))
        label(QuestionMarkdown.render(q.optString("explanation","本题暂无解析")))
        button(if (index+1<items.length()) "下一道题" else if(run.optBoolean("lockAfterLetter")) "完成订正" else "进入首领战") {
            if (page!="answerLetter") return@button
            if (run.optBoolean("lockAfterLetter")) {
                run.remove("lockAfterLetter")
                data.edit().putBoolean("learningLocked",true).putString("run",run.toString()).commit()
                learningLock()
            } else {
                for (field in listOf("heroHeight","verticalSpeed","openClearing","animalInteraction","glideTime","readingStory")) run.remove(field)
                run.put("worldX",(index+1)*Terraces.LENGTH+.16)
                advanceStation()
            }
        }
        return
    }
    val feedback = run.has("correct")
    val heading = "第 ${index+1}/${items.length()} 站"
    val prompt = if (feedback) when(run.optJSONArray("outcomes")?.optInt(index)){
        4 -> "已看解析，继续探索 →"
        7 -> "提示后答对了，继续探索 →"
        else -> "答对了！向右前进 →"
    } else q.getString("prompt")
    if(run.optBoolean("bridge") && !feedback){
        if(qid=="forest-4x3" && q.optString("answer")=="12")return bridgePuzzle(run,q,select)
        run.remove("bridge")
    }
    if (!run.has("layoutSeed")) {
        val oldX = run.optDouble("worldX",index*1.15+.16)
        run.put("worldX",index*Terraces.LENGTH+(oldX-index*1.15).coerceIn(.04,1.15))
        run.remove("heroHeight")
        run.remove("verticalSpeed")
        run.put("layoutSeed",key.hashCode())
        data.edit().putString("run",run.toString()).commit()
    }
    // Older builds allowed a flight to start after the final question.
    if (index==items.length()-1 && run.has("glideTime")) {
        val takeoff=run.optDouble("glideStart",index*Terraces.LENGTH+1.7)
        run.put("worldX",takeoff)
        for (key in listOf("glideTime","glideStart","glideLane","heroHeight","verticalSpeed")) run.remove(key)
        data.edit().putString("run",run.toString()).commit()
    }
    val initialX = run.optDouble("worldX",(index*Terraces.LENGTH+.16).toDouble()).toFloat()
    val persist: (Float) -> Unit = { x ->
        if (page == "game" && epoch==screenEpoch) {
            run.put("worldX",x.toDouble())
            data.edit().putString("run",run.toString()).commit()
        }
    }
    val respond: (String) -> Unit = { answer ->
        when {
            fill -> writeAnswer(q,run.optJSONObject("route")?.optString("subject") ?: level?.optString("subject") ?: "",select)
            else -> select(answer)
        }
    }
    stage(heading,prompt,options,key.hashCode(),index,initialX,persist,run,{ if(epoch==screenEpoch)data.edit().putString("run",run.toString()).commit() },feedback,q.optString("audio"),respond,::advanceStation)
    pauseVoice = if (!feedback && data.getBoolean("voice",false)) {
        { speech.readControl(QuestionMarkdown.render(q.getString("prompt")).toString()) }
    } else null

}

fun Main.pauseGame() {
    saveWorld?.invoke()
    val voice = pauseVoice
    screen("pause","游戏暂停")
    val boss=data.getString("run",null)?.let{JSONObject(it).optJSONObject("bossBattle")}
    if(boss!=null)label(BossArena(boss).let{it.title+" · "+it.chief.hint})
    else label("方向键移动，↑ 跳跃上台阶，✦ 发射能量弹。跳顶卷轴填写答案；多选题碰到选项后打开勾选面板。")
    button("继续游戏") { play() }
    button("重看操作引导"){ data.edit().remove("tutorial").apply();play() }
    voice?.invoke()
    button("保存并返回地图") { map() }
}
fun Main.settle(run: JSONObject) {
    val key = run.getString("key")
    val score = run.getInt("score")
    val review = run.getBoolean("review")
    val runId=run.optString("runId")
    if(runId.isNotEmpty() && data.getString("settled",null)==runId)return
    if(runId.isNotEmpty() && data.getString("run",null)?.let{JSONObject(it).optString("runId")}!=runId)return
    val edit = data.edit().remove("run").putInt("arcade:$key",run.optInt("points")).putInt("interactions:$key",run.optInt("interactionPoints"))
    if (!review) {
        val best = maxOf(score,data.getInt("best:$key",0))
        val count = run.getJSONArray("items").length()
        val stars = if (score == count) 3 else if (score * 2 >= count) 2 else 1
        edit.putInt("best:$key",best).putInt("latest:$key",score)
            .putInt("stars:$key",maxOf(stars,data.getInt("stars:$key",0)))
        if (data.contains("best:$key") && score > data.getInt("best:$key",0)) edit.putBoolean("improved:$key",true)
        if(data.contains("latest:$key") && data.getInt("lastTotal:$key",-1)==count)
            run.put("change",score-data.getInt("latest:$key",0))
        edit.putInt("lastTotal:$key",count)
    } else edit.putInt("reviews:$key",data.getInt("reviews:$key",0)+1)
    if(key.startsWith("ch:") && key.contains("#"))edit.putInt("scopedFinishes",data.getInt("scopedFinishes",0)+1)
    if(runId.isNotEmpty()){
        val summary=JSONObject()
        for(field in listOf("change","key","index","score","points","review","interactionPoints","outcomes","items","route","bonusCorrect","pine","bridge"))
            if(run.has(field))summary.put(field,run.get(field))
        if(!run.has("route"))summary.put("questions",run.getJSONArray("questions"))
        edit.putString("settled",runId).putString("lastResult",summary.toString())
        if(!review){
            val route=run.optJSONObject("route")
            if(route!=null && route.optInt("number")<route.optInt("count"))
                edit.putString("nextRoute",JSONObject(route.toString()).put("number",route.getInt("number")+1).toString())
            else if(route!=null)edit.remove("nextRoute")
            edit.putStringSet("album",data.getStringSet("album",emptySet()).orEmpty()+key)
            val card=run.optJSONArray("questions")?.optJSONObject(0)
            if(card!=null)edit.putString("card:$key",card.toString())
            if(run.optBoolean("pine"))edit.putBoolean("pineBadge",true)
        }
    }
    val today = java.time.LocalDate.now().toString()
    val days = data.getStringSet("days",emptySet()).orEmpty()
    edit.putStringSet("days",days + today)
    edit.putInt("coins",data.getInt("coins",0)+score)
        .putInt("finishes:$key",data.getInt("finishes:$key",0)+1).commit()
    showResult(run)
}

internal fun Main.showResult(run:JSONObject){
    val review=run.optBoolean("review")
    val score=run.optInt("score")
    screen("result",if(review)"复练完成" else "抵达终点！")
    resultActions(run)
    if(run.optInt("change")>0)label("比上一次独立答对多 ${run.getInt("change")} 题！")
    label("答题分 ${run.optInt("points")} · 互动分 ${run.optInt("interactionPoints")} · 档案经验 ${data.getInt("xp",0)} XP")
    label("实际作答 ${run.getInt("index")+1} 题，答对 $score 题，获得 $score 枚金币。")
    if (run.has("bonusCorrect")) label("扭蛋加题：" + if (run.getBoolean("bonusCorrect")) "答对" else "已练习")
    button("返回章节地图") { map() }
    button("返回探险岛") { home() }
}

fun Main.resumeLevel(run: JSONObject) = activate(run,false)

private fun normalizeAnswer(text: String) = java.text.Normalizer.normalize(text,java.text.Normalizer.Form.NFKC)
    .trim().trimEnd('。','.', '！','!','？','?').trim().lowercase(java.util.Locale.ROOT)

private fun Main.writeAnswer(q: JSONObject, subject: String, submit: (String) -> Unit) {
    saveWorld?.invoke()
    screen("writing","填空 · 游戏已暂停")
    label(QuestionMarkdown.render(q.getString("prompt")),(18*fontScale).toInt())
    val writingEpoch=screenEpoch
    val row = android.widget.LinearLayout(this)
    panel.addView(row)
    val field = android.widget.EditText(this).apply { hint = "填写答案"; isSingleLine = true }
    row.addView(field, android.widget.LinearLayout.LayoutParams(0,-2,1f))
    field.textSize = 16f*fontScale
    field.imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI or android.view.inputmethod.EditorInfo.IME_ACTION_DONE
    field.isSaveEnabled = false
    var judging = false
    val finish = {
        val value = field.text.toString().trim()
        if (value.isEmpty()) message("请先输入或说出答案") else {
            (getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                .hideSoftInputFromWindow(field.windowToken,0)
            val accepted = q.optJSONArray("aliases")?.strings().orEmpty() + q.getString("answer")
            val localOk = accepted.any {
                normalizeAnswer(QuestionMarkdown.render(it).toString())==normalizeAnswer(value) || normalizeAnswer(it)==normalizeAnswer(value) }
            when {
                localOk -> submit(value)
                !DeepSeek.ready() -> submit(value)
                judging -> message("老师正在判题，稍候")
                else -> {
                    // 本地匹配不上的写法再请大模型判等价；离线或判失败按本地结果计。
                    judging = true
                    message("AI 老师正在判题…")
                    Thread {
                        val verdict = DeepSeek.judge(q.getString("prompt"), q.getString("answer"), value)
                        runOnUiThread {
                            judging = false
                            if (page != "writing" || screenEpoch!=writingEpoch) return@runOnUiThread
                            submit(if (verdict == true) q.getString("answer") else value)
                        }
                    }.start()
                }
            }
        }
    }
    field.setOnEditorActionListener { _,action,_ ->
        if (action == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) { finish(); true } else false
    }
    button("提交答案") { finish() }
    // 语音回答常驻可用（识别失败仍可键入）
    speech.dictation(row, if (subject=="英语") "en-US" else "zh-CN") { field.setText(it); field.setSelection(it.length) }
    button("返回关卡") { play() }
}

internal fun Main.enterStarGate(run:JSONObject) {
    // 旧存档可能带 special=portal 但没有 itinerary，直接 getJSONArray 会闪退。
    val itinerary=run.optJSONArray("itinerary")?.objects() ?: return message("下一章暂不可用")
    val next=itinerary.indexOfFirst { it.optString("key","ch:"+it.getString("name"))==run.getString("key") }+1
    val chapter=itinerary.getOrNull(next) ?: return
    val name=chapter.getString("name")
    val key=chapter.optString("key","ch:$name")
    checkpoint(key)?.let { resumeLevel(it); return }
    val ids=chapter.getJSONArray("levels").strings().toSet()
    val questions=levels.filter { it.getString("id") in ids }.flatMap { it.getJSONArray("questions").objects() }
    if (questions.isEmpty()) { message("下一章暂无题目"); return }
    begin(JSONObject(chapter.toString()).put("count",routeCount(questions.size)).put("id",key).put("theme",next%12).put("itinerary",run.getJSONArray("itinerary"))
        .put("questions",JSONArray(questions)),false)
}

internal fun Main.bonusPractice(run:JSONObject) {
    saveWorld?.invoke()
    screen("writing","扭蛋加题 · 可选挑战")
    // 旧存档可能缺 bonusQuestion，getJSONObject 会闪退；缺题时给个继续入口。
    val q=run.optJSONObject("bonusQuestion")
    if(q==null) {
        // 标记后扭蛋不再重复弹出空提示。
        run.put("bonusMissing",true)
        data.edit().putString("run",run.toString()).commit()
        label("这一站没有备用加题，继续赶路吧。")
        button("继续赶路") { play() }
        return
    }
    fun finish(answer:String) {
        val ok=normalizeAnswer(answer)==normalizeAnswer(QuestionMarkdown.render(q.getString("answer")).toString()) || normalizeAnswer(answer)==normalizeAnswer(q.getString("answer")) ||
            q.optJSONArray("aliases")?.strings()?.any { normalizeAnswer(it)==normalizeAnswer(answer) }==true
        run.put("bonusCorrect",ok)
        data.edit().putString("run",run.toString()).commit()
        message(if (ok) "加题答对了！" else "加题答案："+QuestionMarkdown.render(q.getString("answer")))
        play()
    }
    label(QuestionMarkdown.render(q.getString("prompt")))
    q.optString("audio").takeIf { it.isNotEmpty() }?.let { panel.addView(speech.listeningButton(it),dp(88),dp(48)) }
    if (q.optString("type")=="填空") {
        val field=input("填写答案")
        button("提交加题") { if (field.text.isNotBlank()) finish(field.text.toString()) }
    } else {
        val options=q.getJSONArray("options").strings()
        if (q.optString("type")=="多选") {
            val checks=options.map { text -> android.widget.CheckBox(this).apply { this.text=QuestionMarkdown.render(text); panel.addView(this) } }
            button("提交加题") { finish(checks.indices.filter { checks[it].isChecked }.joinToString("、") { ('A'+it).toString() }) }
        } else options.forEach { option -> button(QuestionMarkdown.render(option)) { finish(option) } }
    }
    button("继续赶路") { play() }
}
