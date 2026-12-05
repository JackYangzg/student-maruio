package cn.learn.quest

import org.json.JSONArray
import org.json.JSONObject

internal data class ForestLesson(val prompt:String,val answer:String,val alternative:String,val why:String){
    fun json()=JSONObject().put("prompt",prompt).put("answer",answer).put("alternative",alternative).put("why",why)
    companion object {
        fun read(o:JSONObject?):ForestLesson? {
            if(o==null)return null
            val fields=listOf("prompt","answer","alternative","why").map { (o.opt(it) as? String)?.trim().orEmpty() }
            if(fields.any { it.isBlank() || it.contains('\n') } || fields[0].length>64 ||
                fields[1].length>20 || fields[2].length>20 || fields[3].length>72 || fields[1]==fields[2])return null
            return ForestLesson(fields[0],fields[1],fields[2],fields[3])
        }
    }
}

internal class ForestLessons(app:Main,run:JSONObject,private val scene:Int){
    private val embedded=run.optJSONArray("questions")?.objects().orEmpty()
    private val id=run.getJSONArray("items").optString(run.getInt("index"))
    private val current=embedded.firstOrNull {it.optString("id")==id}
        ?: app.levels.firstOrNull {it.optString("id")==run.optString("key")}?.optJSONArray("questions")?.objects()?.find {it.optString("id")==id}
    private val topic=current?.optString("tag").orEmpty()
    private val upcoming=run.getJSONArray("items").strings().drop(run.getInt("index")+1).toSet()
    private val pool=app.levels.firstOrNull { it.optString("id")==run.optString("key") }
        ?: app.levels.firstOrNull { it.optString("point")==topic && topic.isNotBlank() }
    private val peers=(pool?.optJSONArray("questions")?.objects().orEmpty()+embedded).filter {
        topic.isNotBlank() && it.optString("tag")==topic && it.optString("id") !in upcoming && it.optString("id")!=id
    }.plus(listOfNotNull(current)).distinctBy {it.optString("id")}.mapNotNull { q ->
        val answer=q.optString("answer")
        val other=q.optJSONArray("options")?.strings()?.firstOrNull {it!=answer} ?: return@mapNotNull null
        if(q.optString("type")=="多选" || answer !in q.getJSONArray("options").strings())return@mapNotNull null
        ForestLesson.read(JSONObject().put("prompt",q.optString("prompt")).put("answer",answer)
            .put("alternative",other).put("why",q.optString("explanation")))
    }.distinctBy {it.prompt}

    fun local(n:Int):ForestLesson {
        if(topic.contains("质量") || topic.contains("千克") || topic.contains("重量")){
            return listOf(ForestLesson("哪张标签和半千克一样重？","500 克","50 克","1 千克是 1000 克，一半就是 500 克。"),
                ForestLesson("两个 500 克的包裹合起来多重？","1 千克","2 千克","500 克加 500 克等于 1000 克，也就是 1 千克。"),
                ForestLesson("2 千克的大包拆成每份 500 克，能分几份？","4 份","2 份","先把 2 千克换成 2000 克，再除以 500。"))[n]
        }
        if(n<peers.size)return peers[n]
        val act=forestScripts[scene].acts[n]
        return when(act.play){
            Play.CATCH,Play.FERRY -> ForestLesson("伙伴收了 3 组物件，每组 4 件，共几件？","12 件","7 件","相同数量重复出现可以用乘法：3 × 4 = 12。")
            Play.TRACE,Play.AIM -> ForestLesson("地图上每格表示 2 米，走 5 格有多远？","10 米","7 米","每格 2 米，5 个 2 米就是 10 米。")
            Play.TURN -> ForestLesson("把转盘转半圈，相当于多少度？","180 度","90 度","一整圈是 360 度，半圈是它的一半。")
            Play.BEAT,Play.SIGNAL -> ForestLesson("一次信号有两短一长，重复三次有几个长音？","3 个","6 个","每组只有 1 个长音，三组一共 3 个。")
            Play.BALANCE -> ForestLesson("指针从左端移到正中，走过全程的多少？","二分之一","四分之一","中点把全程分成相等的两段，每段是全程的一半。")
            Play.SEEK,Play.ARRANGE -> ForestLesson("6 个标记每两个分一组，可以分几组？","3 组","4 组","把 6 个按每组 2 个分，6 ÷ 2 = 3。")
        }
    }
    fun generate():List<ForestLesson>? {
        val q=current ?: return null
        val source=JSONObject().put("知识点",topic).put("教材题目",q.optString("prompt").take(400))
            .put("标准答案",q.optString("answer").take(120)).put("教材解析",q.optString("explanation").take(400))
        val script=forestScripts[scene]
        val prompt="给小学生设计三个同知识点的新例子，用中文。教材数据：$source。游戏：${script.title}；三幕：${script.acts.joinToString {it.story}}。"+
            "依次为辨认、同类练习、迁移。每个例子用对应幕的物件提问，有唯一正确答案和明确错误的干扰项，理由可核查。"+
            "只输出三个对象的JSON数组，键为prompt、answer、alternative、why。问题最多40字，选项最多10字，理由最多45字，不要Markdown。"
        return DeepSeek.forestLessons(prompt)?.let { raw -> runCatching {
            val rows=JSONArray(raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim())
            require(rows.length()==3)
            (0..2).map { requireNotNull(ForestLesson.read(rows.optJSONObject(it))) }.also { require(it.distinctBy { l->l.prompt }.size==3) }
        }.getOrNull() }
    }
}
