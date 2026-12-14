package cn.learn.quest

import android.app.Activity
import android.app.Instrumentation
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import org.json.JSONObject

/** Exercises the actual Android renderer, seeded encounter factory and projectile physics. */
class TrailInteractionChecks : Instrumentation() {
    override fun onCreate(arguments:Bundle?) { super.onCreate(arguments);start() }
    override fun onStart(){
        val report=Bundle()
        try {
            val powers=mutableSetOf<Int>()
            val monsters=mutableSetOf<Int>()
            val bitmap=Bitmap.createBitmap(480,270,Bitmap.Config.ARGB_8888)
            val canvas=Canvas(bitmap)
            for(seed in 0 until 256){
                val run=JSONObject().put("index",0).put("layoutSeed",seed).put("correct",true)
                val route=ForestEncounter(targetContext,listOf(.48f),run,Terraces(seed,2))
                val cast=TrailMonsters(route,2.2f)
                cast.save()
                val members=(0..1).mapNotNull{run.optJSONObject("roadMob0-"+it+"State")}
                check(members.size in 1..2)
                val positions=members.map{it.getDouble("x")}+2.2
                for(i in positions.indices)for(j in 0 until i)check(kotlin.math.abs(positions[i]-positions[j])>.33)
                members.forEach{monsters.add(it.getInt("type"))}
                powers.add(route.reward)
                route.claimPower()
                if(route.reward==3)check(run.getInt("hearts")==4 && route.power == -1)
                else check(route.power==route.reward)
                route.targetX=.8f
                repeat(360){frame->
                    val x=.5f+frame*.006f
                    if(frame%35==0)route.fire(x,.05f,1)
                    route.advance(1f/60)
                    cast.frame(canvas,1f/60,x-.4f,480f,270f,220f,x,.06f,.072f,.095f,1,route.protected)
                    if(frame%20==0)route.draw(canvas,x-.4f,480f,270f,220f)
                }
                if(route.reward==1 || route.reward==6){
                    repeat(250){route.advance(.02f)}
                    check(route.fire(.5f,.1f,1))
                    check(!route.fire(.5f,.1f,1))
                    check(route.impact(.5f,.1f)==if(route.reward==1)"fire" else "ice")
                }
                if(route.reward in 17..19){
                    repeat(250){route.advance(.02f)}
                    check(route.power == -1)
                    check(route.recoverHat(route.waterX+.35f,0f))
                    check(route.power==route.reward)
                }
                if(powers.size==20 && monsters.size==23)break
            }
            check(powers.size==20 && monsters.size==23)
            val starRun=JSONObject().put("index",0).put("layoutSeed",0).put("correct",true)
            val terrain=Terraces(0,2)
            val starSection=TrailSection(starRun,terrain,emptyList())
            val rewardBrick=starSection.bricks.first { brick ->
                val points=starRun.optInt("interactionPoints")
                brick.recoil(1)
                starRun.optInt("interactionPoints")>points
            }
            repeat(3){rewardBrick.recoil(1)}
            check(starRun.getInt("interactionPoints")==3)
            starSection.save()
            val restoredRun=JSONObject(starRun.toString())
            val restored=TrailSection(restoredRun,terrain,emptyList())
            var contacts=0
            fun step(hero:Float,feet:Float){
                restored.advance(.01f,hero,feet)
                restored.drawDrops(canvas,.01f,0f,480f,270f,220f,hero,feet,.25f,terrain::height){_,_-> contacts++}
            }
            repeat(100){step(0f,0f)}
            restored.save()
            val drop=restoredRun.getJSONObject("section0").getJSONArray("drops").getJSONObject(0)
            val px=drop.getDouble("x").toFloat()
            val py=drop.getDouble("y").toFloat()
            check(px>rewardBrick.x && py<rewardBrick.top && contacts==0)
            val decks=terrain.decksAt(px).filter { it.overlaps(px,.012f) && it.top<rewardBrick.top }
            if(decks.isNotEmpty())check(py>=decks.maxOf { it.top }-.001f)
            step(px,py);step(px,py)
            check(contacts==1)
            checkContacts(canvas)
            checkRewardRules()
            val maximum=HeroSize.target(10,2)
            check(HeroSize.target(11,0)==.10f)
            check(maximum==.25f)
            val ladder=generateSequence(maximum){ if(it>HeroSize.minimum) HeroSize.stepDown(it) else null }.toList()
            check(ladder.reversed().map(HeroSize::jumpRise)==listOf(.30f,11f/30f,13f/30f,.50f))
            val ratio=ladder[0]/ladder[1]
            check(ladder.zipWithNext().all { (a,b) -> kotlin.math.abs(a/b-ratio)<.00001f })
            check(ladder.size==4 && ladder[2]==HeroSize.normal)
            check(HeroSize.target(-1,0)==HeroSize.normal)
            check(HeroSize.corridor>=HeroSize.target(1,0))
            // 生成的分层平台必须给地面通道留足净高：人物全程不缩身也能走通。
            for(gened in 0 until 96)for(varied in listOf(true,false)){
                val field=Terraces(gened,3,varied)
                for(n in 0..2){
                    check(field.decksAt(n*Terraces.LENGTH+.9f).all { it.top < HeroSize.jumpRise(HeroSize.minimum) })
                    var x=n*Terraces.LENGTH+.9f
                    while(x<n*Terraces.LENGTH+2.45f){
                        val ground=field.height(x)
                        for(deck in field.decksAt(x))if(deck.overlaps(x,.024f))
                            check(deck.bottom-ground>=HeroSize.corridor-.001f){"净高不足 seed=$gened x=$x"}
                        x+=.01f
                    }
                }
            }
            // 站点小道具（🍄红蘑菇/⚙齿轮/🪵木头/🎵音符）：接触即互动并持久化消失。
            val propKinds=mutableSetOf<Int>()
            for(s in 0 until 64){
                if(propKinds.size==4)break
                val sectionRun=JSONObject().put("index",0).put("layoutSeed",s).put("correct",true)
                val field=Terraces(s,2)
                val prop=TrailSection(sectionRun,field,listOf(.48f))
                if(prop.kind !in listOf(1,2,3,5) || prop.kind in propKinds)continue
                val center=prop.speaker.x+.12f
                val px=center+when(prop.kind){1->0f;2->.14f;3->.15f;else->.16f}
                val base=field.height(center)
                val hearts=sectionRun.optInt("hearts",3)
                check(prop.frame(canvas,px-.5f,480f,270f,220f,px,base,base,.17f)){"kind=${prop.kind} 道具未触发互动"}
                check(sectionRun.getJSONObject("section0").optBoolean("propTaken")){"kind=${prop.kind} 未持久化收走"}
                if(prop.kind==1)check(sectionRun.optInt("hearts",3)==minOf(4,hearts+1)){"红蘑菇未补心"}
                else check(sectionRun.optInt("interactionPoints",0)>=1){"kind=${prop.kind} 未计互动分"}
                check(!prop.frame(canvas,px-.5f,480f,270f,220f,px,base,base,.17f)){"kind=${prop.kind} 收走后仍触发"}
                propKinds.add(prop.kind)
            }
            check(propKinds.size==4){"小道具种类覆盖不足: $propKinds"}
            checkBosses()
            checkStage()
            bitmap.recycle()
            report.putString("stream","All 20 rewards, 23 enemies, 13 boss encounters and tiered platforms exercised on Android.")
            finish(Activity.RESULT_OK,report)
        }catch(t:Throwable){report.putString("stream",t.stackTraceToString());finish(Activity.RESULT_CANCELED,report)}
    }
    private fun checkContacts(canvas:Canvas){
        fun hit(type:Int,stomp:Boolean,fire:Boolean=false):JSONObject{
            val run=JSONObject().put("index",0).put("layoutSeed",0).put("correct",true).put("trailPower",1)
            val route=ForestEncounter(targetContext,listOf(.48f),run,Terraces(0,2))
            TrailMonsters(route,2.2f).save()
            val key="roadMob0-0State"
            val state=run.getJSONObject(key).put("type",type)
            val x=state.getDouble("x").toFloat()
            val ground=route.surface(x)
            val cast=TrailMonsters(route,2.2f)
            if(fire)check(route.fire(x,ground,1))
            val action=cast.frame(canvas,0f,x-.3f,480f,270f,220f,x,ground+.085f,ground+.11f,.09f,1,false)
            if(stomp)check(action=="bounce"){"stomp $type: $action"}
            cast.save()
            return run
        }
        check(hit(0,true).getJSONObject("roadMob0-0State").getString("phase")=="flat")
        for(type in listOf(1,8))check(hit(type,true).getJSONObject("roadMob0-0State").getString("phase")=="shell")
        check(hit(10,true).getJSONObject("roadMob0-0State").getString("phase")=="bones")
        // Reopen a saved post-stomp phase and let its timer expire away from the player.
        for ((type,phase) in listOf(1 to "shell",8 to "slide",10 to "bones",21 to "blink")){
            val run=hit(0,true)
            val key="roadMob0-0"
            run.getJSONObject(key+"State").put("type",type).put("phase",phase).put("delay",0)
            val route=ForestEncounter(targetContext,listOf(.48f),run,Terraces(0,2))
            val cast=TrailMonsters(route,2.2f)
            cast.frame(canvas,.02f,0f,480f,270f,220f,0f,0f,0f,.09f,1,false)
            cast.save()
            check(run.optBoolean(key)){"Stomped monster revived after $phase"}
        }
        check(hit(18,false,true).optBoolean("roadMob0-0"))
        check(!hit(8,false,true).optBoolean("roadMob0-0"))
        check(!hit(22,false,true).optBoolean("roadMob0-0"))
    }

    private fun checkRewardRules(){
        val run=JSONObject().put("index",0).put("layoutSeed",42).put("correct",true)
        val route=ForestEncounter(targetContext,listOf(.48f),run,Terraces(42,2))
        run.put("trailPower",7)
        check(route.fire(.5f,.1f,1))
        route.targetX=.5f;route.targetY=.1f
        route.advance(.32f);check(!route.fire(.5f,.1f,1))
        repeat(100){route.advance(.02f)}
        check(route.fire(.5f,.1f,1))
        run.put("trailPower",15).put("waterCharges",2)
        route.advance(.35f);check(route.fire(.5f,.1f,1));check(run.getInt("waterCharges")==1)
        check(route.impact(.5f,.1f)=="water")
    }

    private fun checkStage(){
        val intent=android.content.Intent(targetContext,Main::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity=startActivitySync(intent) as Main
        val profile=java.util.UUID.randomUUID().toString()
        val profiles=activity.profiles.toSet()
        activity.global.edit().putStringSet("ids",profiles+profile).commit()
        activity.id=profile
        val run=JSONObject().put("index",0).put("items",org.json.JSONArray().put("sample"))
            .put("layoutSeed",123).put("correct",true).put("clearing0",0).put("trailPower",17)
        val drawn=java.util.concurrent.CountDownLatch(1)
        try {
        runOnMainSync {
            activity.checkAdventure()
            for(chief in Chief.values()){
                val variants=when(chief){Chief.WAND->0..6;Chief.MACHINE->0..1;else->0..0}
                for(variant in variants){
                    val state=JSONObject().put("chief",chief.name).put("variant",variant)
                    val encounter=JSONObject().put("key","boss-test").put("bossBattle",state)
                    activity.bossBattle(encounter)
                    fun tap(label:String){
                        val found=ArrayList<android.view.View>()
                        activity.window.decorView.findViewsWithText(found,label,android.view.View.FIND_VIEWS_WITH_TEXT)
                        found.filterIsInstance<android.widget.Button>().single{it.text==label}.performClick()
                    }
                    val lesson=BossLesson.forArena(BossArena(state))
                    val route=if(lesson.weights.isEmpty())lesson.route else List(lesson.goal/lesson.weights.first()){0}
                    for((i,key) in route.withIndex()){
                        tap(lesson.labels[key])
                        if(i==0)activity.bossBattle(encounter)
                    }
                    tap("启动机关")
                    check(state.getInt("openedStage")==0)
                }
            }
        }
        check(activity.controlPercent==100)
        val fill=JSONObject(run.toString()).put("key","letter-test").put("score",0).put("review",false)
            .put("worldX",.48).put("mailOpen",JSONObject().put("0",true))
            .put("questions",org.json.JSONArray().put(JSONObject().put("id","sample").put("type","填空")
                .put("prompt","一加一等于几？").put("answer","2")))
        fill.remove("correct")
        val ready=java.util.concurrent.CountDownLatch(1)
        runOnMainSync {
            activity.data.edit().putString("run",fill.toString()).commit()
            activity.play()
            activity.window.decorView.viewTreeObserver.addOnDrawListener{ready.countDown()}
        }
        check(ready.await(5,java.util.concurrent.TimeUnit.SECONDS))
        val tapped=java.util.concurrent.CountDownLatch(1)
        runOnMainSync{
            val root=activity.window.decorView
            val buttons=ArrayList<android.view.View>()
            root.findViewsWithText(buttons,"回信",android.view.View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
            val reply=buttons.filterIsInstance<GamePadButton>().single()
            for(action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)){
                val event=android.view.MotionEvent.obtain(0,0,action,reply.width*.5f,reply.height*.5f,0)
                reply.dispatchTouchEvent(event);event.recycle()
            }
            root.post{if(activity.page=="writing")tapped.countDown()}
        }
        check(tapped.await(5,java.util.concurrent.TimeUnit.SECONDS)){"轻点回信没有打开填空页"}
        runOnMainSync {
            activity.stage("第 1 站","向右前进",listOf("A"),123,0,.45f,{},run,{},true,"",{},{})
            activity.window.decorView.viewTreeObserver.addOnDrawListener {drawn.countDown()}
        }
        check(drawn.await(5,java.util.concurrent.TimeUnit.SECONDS))
        runOnMainSync {
            val root=activity.findViewById<android.view.ViewGroup>(android.R.id.content)
            fun buttons(v:android.view.View):List<android.widget.Button> = when(v){
                is android.widget.Button->listOf(v)
                is android.view.ViewGroup->(0 until v.childCount).flatMap{buttons(v.getChildAt(it))}
                else->emptyList()
            }
            val controls=buttons(root)
            check(controls.none{it.text=="道具挑战"})
            check(controls.any{it.text=="近" && it.visibility==android.view.View.VISIBLE})
            controls.first{it.text=="↑"}.performClick()
            controls.first{it.text=="⟳"}.performClick()
            activity.saveWorld?.invoke()
            check(run.has("heroHeight"))
            controls.first{it.text=="缩小"}.performClick()
            controls.first{it.text=="缩小"}.performClick()
            check(run.optInt("shrinkSteps")==1){"缩小键未生效"}
            check(HeroSize.stepDown(HeroSize.target(17,0))==HeroSize.stepDown(HeroSize.normal))
            check(HeroSize.stepDown(HeroSize.minimum)==HeroSize.minimum)
            // 受伤结算规则：非最小档先缩一档，最小档直接扣心。
            check(damageShrinks(HeroSize.target(1,0)))
            check(damageShrinks(HeroSize.normal))
            check(!damageShrinks(HeroSize.minimum))
            fun pressFeedback(b:android.widget.Button){
                for(action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_CANCEL)){
                    val e=android.view.MotionEvent.obtain(0,0,action,8f,8f,0)
                    b.dispatchTouchEvent(e);e.recycle()
                    check(if(action==android.view.MotionEvent.ACTION_DOWN)b.scaleX<1f && b.foreground!=null else b.scaleX==1f)
                }
            }
            pressFeedback(controls.first{it.text=="◀"})
            run.put("key","boss-test").put("score",0).put("review",false).put("correct",false)
                .put("questions",org.json.JSONArray().put(JSONObject().put("id","sample").put("prompt","测试题").put("answer","A")
                    .put("options",org.json.JSONArray().put("A").put("B"))))
            fun store(){activity.data.edit().putString("run",run.toString()).commit()}
            fun current()=JSONObject(activity.data.getString("run",null)!!)
            store();activity.play()
            check(activity.page=="answerLetter")
            buttons(root).first{it.text=="进入首领战"}.performClick()
            val first=current().getJSONObject("bossBattle").getString("chief")
            pressFeedback(buttons(root).first{it.text=="▶"})
            activity.pauseGame();buttons(root).first{it.text=="继续游戏"}.performClick()
            check(current().getJSONObject("bossBattle").getString("chief")==first)
            run.put("correct",true).put("openClearing",23)
            run.remove("bossBattle")
            store();activity.play()
            // Returning from the existing chapter film uses the same final-station callback.
            activity.saveWorld?.invoke()

        }
        val completed=java.util.concurrent.CountDownLatch(1)
        runOnMainSync {
            activity.window.decorView.post {
                val root=activity.findViewById<android.view.ViewGroup>(android.R.id.content)
                fun find(v:android.view.View):android.widget.Button?{
                    if(v is android.widget.Button && v.text=="进入首领战 →")return v
                    if(v is android.view.ViewGroup)for(i in 0 until v.childCount)find(v.getChildAt(i))?.let{return it}
                    return null
                }
                if(find(root)?.performClick()==true)completed.countDown()
            }
        }
        check(completed.await(5,java.util.concurrent.TimeUnit.SECONDS))
        runOnMainSync {
            val saved=JSONObject(activity.data.getString("run",null)!!)
            val boss=saved.getJSONObject("bossBattle")
            boss.put("hits",BossArena(boss).needed)
            activity.data.edit().putString("run",saved.toString()).commit()
            activity.play()
            check(activity.page=="result" && !activity.data.contains("run"))
            check(activity.data.getInt("finishes:boss-test",0)==1)
        }
        val pitSeed=(0..100).first { kotlin.random.Random(it).nextInt(20)==4 }
        for(hearts in listOf(1,2)){
            val pit=JSONObject().put("index",0).put("items",org.json.JSONArray().put("sample")).put("correct",true).put("layoutSeed",pitSeed).put("hearts",hearts)
                .put("trailPower",-1).put("heroHeight",-.6).put("verticalSpeed",-1)
            val saved=java.util.concurrent.CountDownLatch(1)
            var position=Float.NaN
            runOnMainSync {
                activity.stage("深沟","",listOf("A"),pitSeed,0,1.96f,{ x ->
                    if(pit.optInt("hearts")!=hearts && saved.count>0){position=x;saved.countDown()}
                },pit,{},true,"",{},{})
                val root=activity.findViewById<android.view.ViewGroup>(android.R.id.content)
                val world=root.getChildAt(0) as android.view.ViewGroup
                val runner=world.getChildAt(0)
                runner.layout(0,0,480,270)
                val frame=android.graphics.Bitmap.createBitmap(480,270,android.graphics.Bitmap.Config.ARGB_8888)
                runner.draw(Canvas(frame))
                frame.recycle()
            }
            check(saved.await(5,java.util.concurrent.TimeUnit.SECONDS))
            val expected=if(hearts==1).04f else 2.04f-.15f
            check(kotlin.math.abs(position-expected)<.0001f){"深沟扣心后位置 $position，应为 $expected"}
            check(pit.getInt("hearts")==if(hearts==1)3 else 1)
        }
        } finally {
        runOnMainSync {activity.saveWorld=null;activity.finish()}
        activity.global.edit().putStringSet("ids",profiles).commit()
        activity.deleteSharedPreferences("learner-"+profile)
        }
    }
}
