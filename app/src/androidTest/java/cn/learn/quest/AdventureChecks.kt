package cn.learn.quest

import android.view.View
import android.widget.Button
import org.json.JSONObject
import org.json.JSONArray

internal fun Main.checkAdventure(){
    for((ms,expected) in listOf(100 to true,140 to false)){
        val jump=JumpWindow()
        jump.walkOff();jump.tick(ms/1000f)
        check(jump.request(false)==expected)
        check(!jump.request(false))
    }
    for((ms,expected) in listOf(130 to true,170 to false)){
        val jump=JumpWindow()
        check(!jump.request(false))
        jump.tick(ms/1000f)
        check(jump.land()==expected && !jump.land())
    }
    fun saved()=JSONObject(data.getString("run",null)!!)
    fun tap(caption:String){
        val views=ArrayList<View>()
        window.decorView.findViewsWithText(views,caption,View.FIND_VIEWS_WITH_TEXT)
        views.filterIsInstance<Button>().single{it.text.startsWith(caption)}.performClick()
    }
    data.edit().putBoolean("strict",false).commit()
    startBridge()
    repeat(3){tap("＋ 放一组")}
    play()
    check(saved().getInt("planks")==3)
    tap("提交搭桥")
    check(saved().getString("phase")=="HINT")
    tap("再试一次")
    repeat(1){tap("＋ 放一组")}
    tap("提交搭桥")
    check(saved().exploring() && saved().getInt("points")==7)
    check(data.getInt("attempts",0)==1 && data.getInt("right",0)==0)
    val first=saved()
    settle(first);settle(first)
    check(data.getInt("finishes:"+first.getString("key"),0)==1)
    tap("复练本关错题")
    repeat(4){tap("＋ 放一组")}
    tap("提交搭桥")
    check(saved().getInt("score")==1)
    check(data.getInt("reviewRight",0)==1 && data.getInt("reviewAttempts",0)==1)
    val bridge=BossArena(BossArena.forTopic(saved()))
    for(i in 0..2){
        bridge.hits=i
        val lesson=BossLesson.forArena(bridge)
        check(lesson.complete(List(listOf(4,3,5)[i]){0}))
    }
    settle(saved())
    check(data.getInt("coins",0)==1)
    data.edit().putBoolean("strict",true).commit()
    startBridge()
    tap("＋ 放一组");tap("提交搭桥");tap("看解析");tap("继续冒险")
    check(page=="learningLock" && saved().getInt("points")==4)
    data.edit().remove("learningLocked").remove("wrongStreak").commit()
    play()
    check(saved().exploring() && page=="game")
    val sample=JSONObject().put("key","sample").put("score",5).put("index",7)
        .put("runId","score-test").put("review",false).put("points",68)
        .put("items",JSONArray((1..8).toList())).put("outcomes",JSONArray(listOf(10,10,10,10,10,7,7,4)))
    settle(sample)
    check(!data.contains("stars:sample") && saved().getString("runId")!="score-test")
    camp()
    data.edit().clear().putBoolean("strict",false).commit()
    val members=levels.filter{it.has("chapter")}.groupBy{it.getString("chapter")+"|"+it.optString("grade")+"|"+it.optString("subject")+"|"+it.optString("term")}.values.first{group->
        group.sumOf{it.getJSONArray("questions").length()}>=24
    }
    val name=members.first().getString("chapter")
    val route=JSONObject().put("name",name).put("number",2)
        .put("levels",JSONArray(members.map{it.getString("id")}))
    routeStart(route)
    repeat(8){i->
        val current=saved()
        check(current.getJSONObject("route").getInt("number")==2)
        current.put("index",i).remove("correct")
        current.remove("phase")
        data.edit().putString("run",current.toString()).commit()
        val q=current.getJSONArray("questions").getJSONObject(i)
        corrective(current,q,"example",i<5)
        if(i>=5){
            check(saved().getString("phase")=="HINT")
            tap("再试一次")
            corrective(saved(),q,"example",i<7)
            if(i==7)tap("继续冒险")
        }
    }
    val result=saved()
    check(result.getInt("points")==68 && result.getInt("score")==5)
    check(data.getInt("corrected",0)==3)
    check(data.getInt("attempts",0)==8 && data.getInt("xp",0)==15)
    settle(result)
    check(data.getInt("coins",0)==5)
    check(data.getInt("stars:"+result.getString("key"),0)==2)
    tap("下一关")
    check(saved().getJSONObject("route").getInt("number")==3)
    home()
    tap("继续上次闯关")
    check(page=="game")
    data.edit().clear().commit()
}
