package cn.learn.quest

import android.view.DragEvent
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject

internal fun Main.startBridge(){
    val question=JSONObject().put("id","forest-4x3").put("prompt","松鼠要过河。4 组木板，每组 3 块，一共需要多少块？")
        .put("hint","每一组都有三块，数一数还有几组没有铺。")
        .put("answer","12").put("options",JSONArray(listOf("9","12","15")))
        .put("explanation","把每组相加：3 + 3 + 3 + 3 = 12。也可以用 4 × 3 = 12。")
    begin(JSONObject().put("id","乘法 · 森林木桥").put("bridge",true).put("questions",JSONArray().put(question)),false)
}

internal fun Main.bridgePuzzle(run:JSONObject,q:JSONObject,select:(String)->Unit){
    screen("writing","森林木桥 · 帮松鼠渡河")
    budget.enter()
    label(q.getString("prompt"))
    val deck=TextView(this).apply{
        textSize=19f;gravity=android.view.Gravity.CENTER
        setBackgroundColor(0xff286878.toInt());setTextColor(-1)
        contentDescription="木桥，点击放置一组"
    }
    panel.addView(deck,-1,dp(74))
    fun place(delta:Int){
        val n=(run.optInt("planks")+delta).coerceIn(0,5)
        run.put("planks",n)
        deck.text="🐿  "+(1..maxOf(4,n)).joinToString(" "){if(it<=n)"▰▰▰" else "﹏﹏﹏"}+"  ⚑\n已铺 $n 组 · ${3*n} 块"
        data.edit().putString("run",run.toString()).apply()
    }
    place(0)
    deck.setOnClickListener{place(1)}
    val source=Button(this).apply{
        text="＋ 放一组木板 · 也可长按拖到河上"
        setOnClickListener{place(1)}
        setOnLongClickListener{startDragAndDrop(android.content.ClipData.newPlainText("wood","3"),android.view.View.DragShadowBuilder(this),this,0)}
    }
    panel.addView(source)
    deck.setOnDragListener{_,event->
        if(event.localState!==source)false else {if(event.action==DragEvent.ACTION_DROP)place(1);true}
    }
    button("撤回一组"){place(-1)}
    button("提交搭桥"){
        if(run.optInt("planks")==0)message("请先铺木板") else select((run.getInt("planks")*3).toString())
    }
    button("保存并退出"){home()}
}

internal fun Main.camp(){
    screen("camp","我的森林营地")
    val album=data.getStringSet("album",emptySet()).orEmpty()
    val coins=data.getInt("coins",0)
    label("🪙 $coins　已探索 ${album.size} 个主题")
    label("🌲 "+data.getString("decor","⛺")+"　"+data.getString("wear","🎒")+"　"+data.getString("buddy","🐾")+" 🌲",28)
    if(data.getBoolean("pineBadge",false))label("🏅 松果寻宝家 · 已解锁森林隐藏结局")
    label("动物图鉴 · 伙伴会陪你上路，在订正时提醒你")
    listOf("🦉 猫头鹰","🐿 松鼠","🐇 兔子","🦜 鹦鹉").forEachIndexed{i,buddy->
        if(album.size>i)button(if(data.getString("buddy","")==buddy)"同行中 · $buddy" else "带上 $buddy"){
            data.edit().putString("buddy",buddy).apply();camp()
        }else label("探索 ${i+1} 个主题后结识 $buddy")
    }
    label("营地小铺 · 只改变外观")
    for((slot,item) in listOf("decor" to "🏡","decor" to "🌻","wear" to "🎩","wear" to "👑","wear" to "🎒")){
        val owned=item=="🎒" || data.getBoolean("owned$item",false)
        button(item+if(owned)" 使用" else " 兑换 · 5 金币"){
            if(!owned && coins<5)message("金币还不够") else{
                val edit=data.edit().putString(slot,item)
                if(!owned)edit.putInt("coins",coins-5).putBoolean("owned$item",true)
                edit.commit();camp()
            }
        }
    }
    label("知识图鉴")
    album.sorted().forEach{key->
        val title=key.removePrefix("ch:").substringBeforeLast("#")
        button("✓ $title"){
            screen("card",title)
            data.getString("card:$key",null)?.let{raw->
                val card=JSONObject(raw)
                label(QuestionMarkdown.render(card.getString("prompt")))
                label(QuestionMarkdown.render("答案 · "+card.getString("answer")))
                label(QuestionMarkdown.render(card.optString("explanation")))
            }
            button("返回图鉴"){camp()}
        }
    }
    button("返回探险岛"){home()}
}
