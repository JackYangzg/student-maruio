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
            checkContacts(canvas)
            checkRewardRules()
            checkStage()
            bitmap.recycle()
            report.putString("stream","All 20 rewards and 23 enemies exercised on Android.")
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
        }
        } finally {
        runOnMainSync {activity.saveWorld=null;activity.finish()}
        activity.global.edit().putStringSet("ids",profiles).commit()
        activity.deleteSharedPreferences("learner-"+profile)
        }
    }
}
