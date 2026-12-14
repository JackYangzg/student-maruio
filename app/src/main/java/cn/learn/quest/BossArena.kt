package cn.learn.quest

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*
import kotlin.random.Random

internal enum class Chief(val title:String,val icon:String,val hint:String){
    BOWSER("库巴","🐲","避开火焰和地刺，跳砸落地后攻击，或绕后启动机关"),
    JUNIOR("库巴 Jr.","🐢","登上前方阶梯击破机械，再绕到侧后方攻击头部"),
    WAND("库巴七子","🪄","利用塔中机关绕后踩击，或等待施法后的硬直"),
    BOOM("咚咚","🐢","引它旋转撞墙，再跳到背上"),
    POM("嘭嘭","🎀","避开返回的回旋镖，看准落点踩击"),
    PETEY("食人花大王","🌺","从两侧平台分别击破笼柱，让铁笼落下"),
    BOO("幽灵王","👻","在灯台旁按机关，灯亮后攻击幽灵王"),
    WIGGLER("毛毛虫","🐛","从平台跳到背上，逐节踩掉身体"),
    BOMB("炸弹王","💣","绕到身后按抓取，再朝墙按投掷"),
    WHOMP("石王","🗿","引它向前压砸，从石板背上踩击印记"),
    GOOM("栗子王","🍄","借台阶取得高度，从上方踩中头顶"),
    CAT("猫库巴","🐈","沿升降台向上，在吊钟下引它扑撞"),
    MACHINE("机械库巴","⚙️","从不同高度依次打掉炮台、装甲，再击破核心")
}
internal data class Ledge(val left:Float,val right:Float,val y:Float)
internal data class Bolt(var x:Float,var y:Float,var dx:Float,var dy:Float,var life:Float,val kind:String)
internal class BossArena(val state:JSONObject){
    companion object{
        fun forTopic(run:JSONObject):JSONObject{
            val question=run.optJSONArray("questions")?.optJSONObject(run.optInt("index"))
            val topic=run.optString("key")+" "+question?.optString("tag").orEmpty()
            val state=fresh().put("bridge",run.optBoolean("bridge"))
            val chief=when{
                "分数" in topic->if(Random.nextBoolean())Chief.BOWSER else Chief.WAND
                "周长" in topic->Chief.BOMB
                "毫升" in topic || "容量" in topic->Chief.PETEY
                "光的传播" in topic || "光的反射" in topic || "影子" in topic->Chief.BOO
                "倍数" in topic->Chief.BOOM
                "乘法" in topic->Chief.WIGGLER
                "数对" in topic->Chief.CAT
                "对称" in topic || "声音" in topic || "因果" in topic->Chief.WAND
                else->return state.put("freeChallenge",true)
            }
            if(chief==Chief.WAND)state.put("variant",when{
                "对称" in topic->2;"声音" in topic->4;"因果" in topic->6;else->5
            })
            return state.put("chief",chief.name)
        }
        fun fresh(random:Random=Random.Default)=JSONObject().put("chief",Chief.values().random(random).name).put("variant",random.nextInt(7))
    }
    val chief=Chief.valueOf(state.getString("chief"))
    val variant=state.optInt("variant")
    val siblings=listOf("拉里","莫顿","温蒂","伊吉","罗伊","莱米","路德维希")
    val springMachine=chief==Chief.MACHINE && variant%2==1
    val title=when{chief==Chief.WAND->siblings[variant]+" · 据点塔";springMachine->"弹簧守卫";else->chief.title}
    val bellY get()=listOf(206f,152f,90f)[hits.coerceAtMost(2)]
    var hits=state.optInt("hits")
    val needed=if(chief==Chief.GOOM)2 else 3
    val won get()=hits>=needed
    var hp=state.optInt("hp",3)
    var x=number("x",135f);var y=number("y",320f);var vy=number("vy",0f)
    var bx=number("bx",700f);var by=number("by",330f)
    var facing=state.optInt("facing",1);var bd=state.optInt("bd",-1)
    var phase=state.optString("phase","warn");var left=number("left",1.4f)
    var time=number("time",0f);var cycle=state.optInt("cycle")
    var shield=number("shield",1f);var cooldown=number("cool",0f)
    var armor=state.optInt("armor",1);var cages=state.optInt("cages")
    var light=number("light",0f);var angry=state.optBoolean("angry")
    var target=number("target",680f);var shake=0f;var direction=0
    var jumpFrom=number("jumpFrom",350f)
    var grounded=false;var actionText="";private var actionTime=0f
    val bolts=mutableListOf<Bolt>()
    init{state.optJSONArray("bolts")?.let{a->for(i in 0 until a.length()){
        val b=a.getJSONArray(i);bolts.add(Bolt(b.getDouble(0).toFloat(),b.getDouble(1).toFloat(),b.getDouble(2).toFloat(),b.getDouble(3).toFloat(),b.getDouble(4).toFloat(),b.getString(5)))
    }}}
    private fun number(k:String,d:Float)=state.optDouble(k,d.toDouble()).toFloat()
    fun save(){
        state.put("hp",hp).put("hits",hits).put("phase",phase).put("cycle",cycle).put("bd",bd).put("facing",facing)
            .put("angry",angry).put("armor",armor).put("cages",cages)
        for((key,v) in listOf("x" to x,"y" to y,"vy" to vy,"bx" to bx,"by" to by,"left" to left,"time" to time,
            "shield" to shield,"cool" to cooldown,"light" to light,"target" to target,"jumpFrom" to jumpFrom))state.put(key,v.toDouble())
        state.put("bolts",JSONArray().apply{for(b in bolts)put(JSONArray().put(b.x.toDouble()).put(b.y.toDouble())
            .put(b.dx.toDouble()).put(b.dy.toDouble()).put(b.life.toDouble()).put(b.kind))})
    }
    private fun enter(name:String,seconds:Float){phase=name;left=seconds}
    private fun say(s:String){actionText=s;actionTime=1.3f}
    fun retry(){hp=3;x=135f;y=310f;vy=0f;shield=2f;bolts.clear();bx=700f;by=330f;enter("warn",1.4f);save()}
    val stageName get()=when(chief){
        Chief.JUNIOR->listOf("小丑飞行器","潜水艇","重装机甲")[hits.coerceAtMost(2)]
        Chief.MACHINE->listOf("高位炮台","侧面装甲","胸口核心")[hits.coerceAtMost(2)]
        Chief.CAT->"第 ${hits+1} 层吊钟"
        else->""
    }
    val cue get()=when{
        hp==0->"再次挑战会保留已突破的阶段"
        phase=="weak"->"弱点出现！"
        phase=="held"->"朝墙投掷"
        phase=="recover"->"准备下一轮"
        chief==Chief.BOO->if(light>0)"灯亮了，攻击！" else "点亮左侧灯台"
        chief==Chief.WIGGLER && angry->"红色冲撞"
        phase=="warn"->when(chief){
            Chief.BOOM->"让开冲刺路线";Chief.WHOMP->"离开压砸区";Chief.CAT->"登上吊钟平台";Chief.BOWSER->"留意库巴的起手动作";else->stageName
        }
        else->stageName
    }
    fun jump(height:Float=HeroSize.normal){if(grounded && hp>0 && !won){jumpFrom=y;vy=-sqrt(2f*1050f*400f*HeroSize.jumpRise(height));grounded=false}}
    val narrow get()=chief in listOf(Chief.BOMB,Chief.BOWSER)
    val floorL get()=if(narrow)72f else 0f
    val floorR get()=if(narrow)928f else 1000f
    fun ledges():List<Ledge>{
        val p=mutableListOf(Ledge(floorL,floorR,350f))
        fun shelf(l:Int,r:Int,h:Int){p.add(Ledge(l.toFloat(),r.toFloat(),h.toFloat()))}
        when(chief){
            Chief.JUNIOR,Chief.MACHINE,Chief.CAT->{
                shelf(215,350,280);shelf(365,503,213)
                p.add(Ledge(515f,620f,147f+if(chief==Chief.CAT)25f*sin(time*1.8f) else 0f))
                if(chief!=Chief.MACHINE || hits<2)shelf(765,875,235)
                if(chief==Chief.MACHINE && hits>0)shelf(625,715,167)
                if(chief==Chief.MACHINE && hits==2)shelf(788,882,194)
                if(chief==Chief.CAT)p.add(Ledge(660f,810f,bellY+8))
            }
            Chief.PETEY->{shelf(150,335,270);shelf(670,835,268);shelf(795,925,197)}
            Chief.GOOM->{shelf(200,315,282);shelf(325,455,213);shelf(475,575,150);shelf(755,885,280)}
            Chief.WAND->{p.add(Ledge(340f,500f,245f+if(variant%3==0)42f*sin(time*1.7f) else 0f));shelf(710,835,265)}
            Chief.WIGGLER->p.add(Ledge(300f,475f,271f+19f*sin(time*(if(angry)4 else 2))))
            else->{shelf(260,405,274);shelf(755,885,274)}
        }
        if(chief==Chief.WHOMP && phase=="weak")p.add(Ledge(bx-76,bx+76,324f))
        return p
    }
    var impactX=0f; private set
    var impactY=0f; private set
    private fun damageBoss(){
        if(won || phase=="recover")return
        impactX=partX;impactY=partY
        hits++;shake=.23f;say("命中弱点！")
        if(chief==Chief.GOOM && !won){launch("minion",-95f,0f,4f,16f);launch("minion",95f,0f,4f,16f)}
        if(!won){armor=1;cages=0;enter("recover",1.15f)}
    }
    private fun hurt(){
        if(shield>0 || won || hp<=0)return
        hp--;shield=1.25f;shake=.14f;say(if(hp==0)"再试一次" else "小心！")
    }
    private fun launch(kind:String,dx:Float,dy:Float=0f,life:Float=4f,height:Float=46f){
        bolts.add(Bolt(bx,by-height,dx,dy,life,kind))
    }
    // Body, wand and rear crest use separate local hit regions. Only a spent spell opens them.
    fun wandPoints():List<Pair<Float,Float>> {
        val points=mutableListOf(bx to by-48,bx+bd*38 to by-62,bx-bd*24 to by-52)
        if(variant in listOf(1,3,5,6))points.add(bx-bd*18 to by-27)
        if(variant==6)points.add(bx to by-72)
        return points
    }
    val partX get()=when(chief){Chief.MACHINE->listOf(685f,742f,676f)[hits.coerceAtMost(2)];else->bx}
    val partY get()=when(chief){
        Chief.MACHINE->listOf(129f,256f,189f)[hits.coerceAtMost(2)]
        Chief.JUNIOR->by-if(phase=="weak")54f else 35f
        Chief.WHOMP->324f
        else->by-52f
    }
    fun activateStation(){
        if(won || hp<=0 || state.optInt("openedStage",-1)==hits)return
        state.put("openedStage",hits)
        shield=2f
        when(chief){
            Chief.BOO->light=9f
            Chief.PETEY->{cages=1;enter("warn",3f)}
            Chief.BOWSER,Chief.JUNIOR,Chief.WAND,Chief.BOOM,Chief.POM,Chief.WHOMP->enter("weak",6f)
            Chief.GOOM->{x=ledges().minBy{it.y}.left+16f;y=ledges().minBy{it.y}.y;vy=0f}
            Chief.CAT->{x=720f;y=bellY;vy=0f}
            else->enter("warn",3f)
        }
    }
    fun interact(heroHeight:Float=400f*HeroSize.normal){
        if(hp<=0 || won)return
        when(chief){
            Chief.BOO->if(abs(x-180)<70 && y>255){light=4.5f;say("灯亮了！");return}
            Chief.BOWSER->if(abs(x-865)<55 && (x-bx)*bd<0 && phase!="recover"){damageBoss();return}
            Chief.BOMB->{
                if(phase=="held"){bd=facing;enter("thrown",2.5f);return}
                if(abs(x-bx)<72 && abs(y-by)<70 && (x-bx)*bd<0){enter("held",6f);say("朝墙投掷");return}
            }
            Chief.WAND->if(variant%3==2 && abs(x-210)<45){x=805f;y=242f;shield=.6f;return}
            else->Unit
        }
        if(cooldown<=0){bolts.add(Bolt(x,y-heroHeight*.52f,facing*530f,-185f,1.65f,"shot"));cooldown=.27f}
    }
    private fun shot(b:Bolt):Boolean{
        if(chief==Chief.PETEY && phase!="recover"){
            for(i in 0..1){val cx=if(i==0)308f else 830f;val cy=if(i==0)250f else 177f
                if(cages and (1 shl i)==0 && abs(b.x-cx)<28 && abs(b.y-cy)<35){
                    cages=cages or (1 shl i);if(cages==3)damageBoss() else say("笼柱已断");return true
                }}
        }
        if(chief==Chief.WAND){
            if(wandPoints().none{(px,py)->abs(b.x-px)<17 && abs(b.y-py)<17})return false
            if(phase=="weak")damageBoss()
            return true
        }
        if(abs(b.x-partX)>42 || abs(b.y-partY)>34)return false
        when(chief){
            Chief.MACHINE->damageBoss()
            Chief.JUNIOR->if(phase=="weak"){if(b.dx*bd>0)damageBoss()}else if(phase!="recover" && --armor<=0){enter("weak",3f);say("驾驶舱打开！")}
            Chief.BOWSER->if(phase=="weak")damageBoss()
            Chief.BOO->if(light>0)damageBoss()
            else->Unit
        }
        return true
    }
    private fun stomp(old:Float,next:Float):Boolean{
        if(phase=="recover" || vy<=0)return false
        val top=if(chief==Chief.WHOMP && phase=="weak")324f else by-58f
        if(old>top+3 || next<top)return false
        val near=abs(x-bx)<when(chief){Chief.POM->29;Chief.WIGGLER->34+22*(needed-hits);else->46}
        if(!near)return false
        val valid=when(chief){
            Chief.WIGGLER->{angry=true;true}
            Chief.GOOM->jumpFrom<305f
            Chief.WAND->phase=="weak" || (x-bx)*bd<0
            Chief.BOOM->phase=="weak" && (x-bx)*bd<=12
            Chief.POM,Chief.WHOMP,Chief.BOWSER,Chief.JUNIOR->phase=="weak"
            Chief.BOO->light>0
            else->false
        }
        if(valid){damageBoss();vy=-350f;y=top-2;grounded=false;return true}
        return false
    }
    private fun nextAttack(){
        cycle++;bd=if(x<bx)-1 else 1;target=x.coerceIn(108f,892f)
        when(chief){
            Chief.BOWSER->when(cycle%(2+hits)){
                0->{enter("slam",1.35f)}
                1->{repeat(1+hits){launch("fire",bd*(190f+it*44),-65f-it*55)};enter("breath",1.35f)}
                2->{launch("minion",bd*95f,0f,6f,12f);enter("summon",1.2f)}
                else->{bolts.add(Bolt(target,341f,0f,0f,2.2f,"spike"));enter("spikes",1.2f)}
            }
            Chief.JUNIOR->{enter("machine",2.3f);when(hits){
                0->launch("ring",bd*185f);1->launch("torpedo",bd*310f,0f,4f,28f)
                else->{launch("hammer",bd*180f,-210f);launch("hammer",bd*245f,-175f)}
            }}
            Chief.WAND->{repeat(1+variant%3){i->launch("magic",bd*(140f+variant*12+i*35),-85f+i*48)}
                if(variant%3==1)bolts.add(Bolt(target,335f,0f,0f,1.8f,"lava"))
                enter("hop",1.65f-variant*.08f)}
            Chief.BOOM->enter(if(cycle>=3)"circle" else "dash",2.8f)
            Chief.POM->{enter("float",1.9f);launch("ring",bd*270f,-28f,2.7f)}
            Chief.PETEY->{launch("mud",bd*195f,-175f);enter(if(cycle%2==0)"bite" else "spit",1.6f)}
            Chief.BOO->{repeat(2){i->launch("ghost",bd*(65f+i*24),0f,4f,40f+i*38f)};enter("haunt",2f)}
            Chief.WIGGLER->enter("crawl",2.5f)
            Chief.BOMB->enter("march",2.1f)
            Chief.WHOMP->enter("crush",1.05f)
            Chief.GOOM->enter("chase",2.8f)
            Chief.CAT->enter("pounce",1.4f)
            Chief.MACHINE->{
                if(springMachine){launch("spring",bd*185f,-270f);if(hits==2)launch("spring",-bd*145f,-290f)}
                else {launch("hammer",bd*160f,-200f);if(hits==0)launch("fire",bd*220f)}
                enter("volley",1.65f)
            }
        }
    }
    private fun updateChief(dt:Float){
        left-=dt
        when(phase){
            "held"->{bx=x;by=y-48;if(left<=0){by=350f;enter("warn",1f)};return}
            "thrown"->{bx+=bd*dt*630;by=310f;if(bx<100 || bx>900){bx=bx.coerceIn(100f,900f);damageBoss()};return}
            "slam","pounce","crush"->{
                val duration=when(phase){"slam"->1.35f;"crush"->1.05f;else->1.4f}
                val t=(1-left/duration).coerceIn(0f,1f)
                bx+=(target-bx)*min(1f,dt*4)
                by=if(phase=="pounce")330-(350-bellY)*sin(PI.toFloat()*t) else 350-200*sin(PI.toFloat()*t)
                if(phase=="pounce" && abs(x-bx)<84 && abs(y-by)<38)hurt()
                if(phase=="pounce" && y<bellY+43 && abs(x-720)<95 && abs(bx-720)<72 && by<bellY+24){damageBoss();return}
                if(left<=0){by=350f;shake=.34f;if(abs(x-bx)<100 && y>294)hurt();enter("weak",if(chief==Chief.WHOMP)2.2f else 1.5f)}
                return
            }
            "dash","circle"->{if(phase=="circle")by=350-104*abs(sin(left*3))
                bx+=bd*dt*(315+hits*50)
                if(bx<66 || bx>935){bx=bx.coerceIn(66f,935f);by=350f;enter("weak",2f);return}}
            "crawl","march","chase","haunt","bite"->{
                bx+=bd*dt*when(phase){"crawl"->if(angry)190f else 60f;"chase"->145f;"bite"->130f;else->76f}
                if(bx !in 100f..900f){bx=bx.coerceIn(100f,900f);bd=-bd}
                by=if(phase=="haunt")260+26*sin(time*2) else 350f
            }
            "hop","float","machine"->{by=when(phase){"machine"->when(hits){0->205+30*sin(time*2);1->325f;else->265f}
                else->350-118*abs(sin(left*2))}
                bx+=(target-bx)*min(1f,dt*(if(phase=="float")3f else .7f))}
        }
        if(left>0)return
        when(phase){
            "warn"->nextAttack()
            "hop","float"->{by=350f;enter("weak",1.65f)}
            "weak","recover"->{by=330f;if(chief==Chief.BOMB)bx=650f;enter("warn",1.25f)}
            else->enter("warn",1.05f)
        }
    }
    fun step(dt:Float){
        if(hp<=0 || won)return
        time+=dt;cooldown-=dt;shield-=dt;light-=dt;shake-=dt;actionTime-=dt
        if(actionTime<=0)actionText=""
        val old=y
        x=(x+direction*dt*244).coerceIn(12f,988f);if(direction!=0)facing=direction
        val next=y+vy*dt+.5f*1050f*dt*dt;vy+=1050*dt
        updateChief(dt)
        if(!stomp(old,next)){
            val land=ledges().filter{x in it.left-8..it.right+8 && vy>=0 && old<=it.y+3 && next>=it.y-1}.minByOrNull{it.y}
            grounded=land!=null;y=land?.y ?: next;if(grounded)vy=0f
        }
        if(y>430){shield=0f;hurt();x=150f;y=305f;vy=0f}
        if(abs(x-bx)<(if(chief==Chief.PETEY && phase=="bite")98 else if(chief==Chief.PETEY)65 else 33) && abs(y-28-(by-31))<42 &&
            phase !in listOf("weak","held","thrown","recover") && !(chief==Chief.WIGGLER && !angry))hurt()
        val burns=mutableListOf<Bolt>()
        val iterator=bolts.iterator()
        while(iterator.hasNext()){
            val b=iterator.next();b.life-=dt
            when(b.kind){
                "fire","mud","hammer"->b.dy+=dt*320
                "spring"->{b.dy+=dt*650;if(b.y>=336 && b.dy>0){b.y=336f;b.dy=-b.dy*.9f}}
                "ring"->if(b.life<1.3f){b.dx+=((bx-b.x)*2-b.dx)*dt*6;b.dy=(by-48-b.y)*3}
                "minion"->{if(b.x<floorL+15 || b.x>floorR-15)b.dx=-b.dx;b.y=338f}
                "ghost"->{b.dx+=(sign(x-b.x)*98-b.dx)*dt;b.dy=(y-34-b.y)*.9f}
                "magic"->b.dy+=dt*(variant-2)*18
            }
            val oldY=b.y
            b.x+=b.dx*dt
            b.y+=b.dy*dt
            if(b.kind=="shot"){
                val gravity=480f
                b.y+=.5f*gravity*dt*dt
                b.dy+=gravity*dt
                if(b.y>oldY && ledges().any { p ->
                    oldY<=p.y && b.y>=p.y &&
                        b.x-b.dx*dt*(b.y-p.y)/(b.y-oldY) in p.left..p.right
                }){iterator.remove();continue}
            }
            if(b.kind=="shot" && shot(b)){iterator.remove();continue}
            if(b.kind=="minion" && vy>0 && abs(x-b.x)<24 && old<=b.y-8 && y>=b.y-10){vy=-285f;b.life=0f}
            else if(b.kind!="shot" && abs(b.x-x)<24 && abs(b.y-(y-24))<32){hurt();if(b.kind !in listOf("burn","lava","spike"))b.life=0f}
            if(b.y>=343 && b.kind in listOf("fire","mud","hammer")){
                if(b.kind=="fire")burns.add(Bolt(b.x,340f,0f,0f,1.6f,"burn"))
                b.life=0f
            }
            if(b.life<=0 || b.x !in -55f..1055f)iterator.remove()
        }
        bolts.addAll(burns)
    }
}
