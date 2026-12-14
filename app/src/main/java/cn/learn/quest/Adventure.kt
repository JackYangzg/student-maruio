package cn.learn.quest

import org.json.JSONArray
import org.json.JSONObject

internal fun JSONObject.exploring() = optBoolean("correct") || optString("phase")=="EXPLORE"
internal fun Main.strictMode() = data.getBoolean("strict",true)

internal fun chapterKey(name:String, members:List<JSONObject>) =
    "ch:"+name+"#"+java.util.UUID.nameUUIDFromBytes(JSONArray(members.map{it.getString("id")}.sorted()).toString().toByteArray())

internal fun Main.routeStart(route:JSONObject, review:Set<String>?=null) {
    val ids=route.getJSONArray("levels").strings().toSet()
    val members=levels.filter { it.getString("id") in ids }
    val name=route.getString("name")
    val questions=members.flatMap{it.getJSONArray("questions").objects()}
    val n=if(review!=null)1 else route.optInt("number",1)
    if(members.size!=ids.size || (route.has("key") && chapterKey(name,members)!=route.getString("key")) || questions.isEmpty() || n !in 1..routeCount(questions.size)) {
        message("章节已变化，请重新选关"); return map()
    }
    val level=JSONObject(route.toString()).put("id",chapterKey(name,members))
        .put("questions",JSONArray(questions)).put("count",routeCount(questions.size))
    begin(level,review!=null,n,review)
}

internal fun routeCount(total:Int)=((total+SESSION_QUESTIONS-1)/SESSION_QUESTIONS).coerceIn(1,5)

internal fun Main.startButton(){
    val saved=data.getString("run",null)?.let(::JSONObject)
    val next=data.getString("nextRoute",null)?.let(::JSONObject)
    when {
        saved!=null -> {
            label(saved.optJSONObject("route")?.optString("name") ?: saved.optString("key").removePrefix("ch:"))
            button("继续上次闯关 · 第 ${saved.optInt("index")+1} 站"){play()}
        }
        next!=null -> button("继续冒险 · ${next.getString("name")} 第 ${next.getInt("number")} 关"){routeStart(next)}
        else -> button("选择课程"){map()}
    }
    val suggested=data.all.filterKeys{it.startsWith("practice:")}.values.filterIsInstance<String>()
        .map(::JSONObject).maxByOrNull{data.getStringSet("miss:"+it.getString("id"),emptySet()).orEmpty().size}
    suggested?.let { route ->
        val missed=data.getStringSet("miss:"+route.getString("id"),emptySet()).orEmpty()
        if(missed.isNotEmpty())button("推荐复练 · ${route.getString("name")} · ${missed.size} 题"){routeStart(route,missed)}
    }
}

internal fun Main.corrective(run:JSONObject,q:JSONObject,answer:String?,ok:Boolean=false){
    val key=run.getString("key")
    val index=run.getInt("index")
    val qid=q.getString("id")
    val phase=run.optString("phase","ASK")
    val current=data.getString("run",null)?.let(::JSONObject) ?: return
    if(current.optString("runId")!=run.optString("runId") ||
        current.optInt("index")!=index || current.optString("phase","ASK")!=phase)return
    val outcomes=run.getJSONArray("outcomes")
    if(outcomes.length()!=index || phase !in listOf("ASK","RETRY","EXPLAIN"))return
    val edit=data.edit()
    if(phase=="ASK"){
        val streak=if(ok || !strictMode())0 else data.getInt("wrongStreak",0)+1
        val misses=data.getStringSet("miss:$key",emptySet()).orEmpty()
        val known=data.getStringSet("known:$key",emptySet()).orEmpty()
        edit.putInt("attempts",data.getInt("attempts",0)+1)
            .putInt("wrongStreak",streak)
            .putStringSet("miss:$key",if(ok)misses-qid else misses+qid)
            .putStringSet("known:$key",if(ok)known+qid else known-qid)
        if(run.optBoolean("review")){
            edit.putInt("reviewAttempts",data.getInt("reviewAttempts",0)+1)
            if(ok)edit.putInt("reviewRight",data.getInt("reviewRight",0)+1)
        }
        if(ok){
            run.put("score",run.getInt("score")+1)
            edit.putInt("right",data.getInt("right",0)+1).putInt("xp",data.getInt("xp",0)+3)
        }else{
            run.optJSONObject("route")?.let{ edit.putString("practice:$key",it.toString()) }
            run.put("pendingLock",strictMode() && (streak>=3 || index==run.getJSONArray("items").length()-1 && run.optInt("score")==0))
        }
    }
    if(!ok && phase!="EXPLAIN"){
        run.put("phase",if(phase=="ASK")"HINT" else "EXPLAIN").put("previous",answer)
    }else{
        val points=when(phase){"ASK"->10;"RETRY"->7;else->4}
        if(points<10)edit.putInt("corrected",data.getInt("corrected",0)+1)
        outcomes.put(points)
        run.put("points",run.optInt("points")+points).put("correct",points==10)
            .put("released",true).put("phase","EXPLORE")
        if(run.optBoolean("pendingLock") && strictMode())edit.putBoolean("learningLocked",true)
        run.remove("pendingLock")
        run.remove("previous")
    }
    saveWorld=null
    fun persist(){
        if(edit.putString("run",run.toString()).commit())play()
        else {screen("saving","保存失败");button("重试保存"){persist()}}
    }
    persist()
}

internal fun Main.letter(run:JSONObject,q:JSONObject){
    val hint=run.getString("phase")=="HINT"
    screen("answerLetter",if(hint)"再想一想" else "信使来信 · 一起订正")
    label(QuestionMarkdown.render(q.getString("prompt")))
    label("你的答案 · "+run.optString("previous"))
    if(run.optBoolean("bridge")){
        val groups=if(hint)run.optInt("planks") else 4
        label((1..maxOf(4,groups)).joinToString("  "){if(it<=groups)"▰▰▰" else "﹏﹏﹏"})
        if(hint)label(if(groups<4)"桥面还缺 ${4-groups} 组。" else "检查一下，多放了几组？")
    }
    fun change(phase:String){
        if(page!="answerLetter")return
        run.put("phase",phase)
        listOf("chosen","released","mailChoices","mailOpen").forEach{run.remove(it)}
        data.edit().putString("run",run.toString()).commit()
        play()
    }
    if(hint){
        val tip=when(q.optString("type")){
            "多选"->"逐项检查，有没有漏选或多选？"
            "填空"->"再读一次题目，检查数字、单位和拼写。"
            else->if(q.has("audio"))"再听一遍，留意关键词。" else "找出题目中最重要的词，再逐个排除选项。"
        }
        label(data.getString("buddy","信使")+"提醒你 · "+q.optString("hint",tip))
        button("再试一次"){change("RETRY")}
        button("看解析"){change("EXPLAIN")}
    }else{
        label(QuestionMarkdown.render("正确答案："+q.getString("answer")))
        label(QuestionMarkdown.render(q.optString("explanation").ifBlank{"稍后可在错题挑战中再练一次。"}))
        button("继续冒险"){if(page=="answerLetter")corrective(run,q,null)}
    }
    button("保存并退出"){home()}
}

internal fun Main.resultActions(run:JSONObject){
    val outcomes=run.optJSONArray("outcomes") ?: return
    val route=run.optJSONObject("route")
    val review=run.optBoolean("review")
    val score=run.optInt("score")
    val results=(0 until outcomes.length()).map(outcomes::getInt)
    val stars=if(score==results.size)3 else if(score*2>=results.size)2 else 1
    if(!review) {
        val row=android.widget.LinearLayout(this)
        panel.addView(row)
        repeat(3){i->
            row.addView(android.widget.TextView(this).apply{
                text=if(i<stars)"★" else "☆"
                textSize=32f
                setTextColor(0xff995516.toInt())
                if(i<stars && data.getBoolean("motion",true)){
                    alpha=0f
                    animate().alpha(1f).setStartDelay(i*180L).setDuration(260).start()
                }
            })
        }
        label("本关独立答对 $score / ${results.size} · 最佳星级 "+data.getInt("stars:"+run.getString("key"),stars))
        run.optJSONObject("route")?.let{label("已收录知识图鉴 · "+it.optString("name"))}
    }
    label("独立答对 $score　提示后答对 ${results.count{it==7}}　看解析 ${results.count{it==4}}")
    if(run.optBoolean("bridge"))label(if(run.optBoolean("pine"))"隐藏结局 · 松鼠带着松果回家了！" else "木桥已修好！高台上还藏着松果。")
    if(review)data.getString("nextRoute",null)?.let{raw->button("继续主线"){routeStart(JSONObject(raw))}}
    if(!review && route!=null && route.optInt("number")<route.optInt("count")){
        button("下一关 · 随机抽题，可能遇到旧题"){routeStart(JSONObject(route.toString()).put("number",route.getInt("number")+1))}
    }
    val pending=data.getStringSet("miss:"+run.getString("key"),emptySet()).orEmpty()
    val misses=run.getJSONArray("items").strings().filterIndexed{i,id->id in pending && results.getOrNull(i) in listOf(4,7)}.toSet()
    if(misses.isNotEmpty())button("复练本关错题 · ${misses.size} 题"){
        if(route!=null)routeStart(route,misses)
        else begin(JSONObject().put("id",run.getString("key")).put("questions",run.getJSONArray("questions")).put("bridge",run.optBoolean("bridge")),true,1,misses)
    }
}

// Old chapter names were not scoped to a book. Only associate unambiguous records.
internal fun Main.migrateChapters(){
    if(data.getBoolean("scopedChapters",false))return
    val records=data.all
    val edit=data.edit()
    if(records.keys.any{":ch:" in it}){
        val chapters=levels.groupBy{it.optString("chapter",it.optString("unit","跨年级体验"))}
        val owners=mutableMapOf<String,MutableSet<String>>()
        for(book in library.books){
            val identity=listOf("grade","subject","edition","term").joinToString("/"){book.optString(it)}
            for(level in book.getJSONArray("levels").objects()){
                val name=level.optString("chapter",level.optString("unit","跨年级体验"))
                owners.getOrPut(name){mutableSetOf()}.add(identity)
            }
        }
        for(level in library.demo){
            val name=level.optString("chapter",level.optString("unit","跨年级体验"))
            owners.getOrPut(name){mutableSetOf()}.add("demo:"+level.optString("subject"))
        }
        for((name,members) in chapters){
            if(owners[name]?.size!=1)continue
            val key=chapterKey(name,members)
            for(prefix in listOf("stars","best","latest","finishes","known","miss","reviews","improved")){
                val target="$prefix:$key"
                if(data.contains(target))continue
                when(val value=records["$prefix:ch:$name"]){
                    is Int->edit.putInt(target,value)
                    is Boolean->edit.putBoolean(target,value)
                    is Set<*>->edit.putStringSet(target,value.filterIsInstance<String>().toSet())
                }
            }
        }
    }
    edit.putBoolean("scopedChapters",true).apply()
}
