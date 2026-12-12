package cn.learn.quest

import org.json.JSONObject
import kotlin.math.abs

internal fun checkBosses(){
    val rooms=mutableSetOf<String>()
    for(chief in Chief.values())for(variant in 0..6){
        val a=BossArena(JSONObject().put("chief",chief.name).put("variant",variant))
        for(stage in 0 until a.needed){
            a.hits=stage
            val lesson=BossLesson.forArena(a)
            rooms.add(lesson.room)
            fun solve(path:List<Int>):Boolean{
                if(!lesson.accepts(path))return false
                lesson.readout(path)
                if(lesson.complete(path))return true
                return lesson.labels.indices.any{solve(path+it)}
            }
            check(!lesson.complete(emptyList()) && solve(emptyList())){lesson.room}
            a.activateStation();a.save()
            check(BossArena(JSONObject(a.state.toString())).state.getInt("openedStage")==stage)
        }
    }
    check(rooms.size==22)
    for(direction in listOf(-1,1)){
        val arena=BossArena(JSONObject().put("chief",Chief.BOWSER.name))
        arena.x=500f;arena.y=350f;arena.facing=direction;arena.bx=500f-direction*350f
        arena.interact()
        val shot=arena.bolts.single()
        val startX=shot.x;val startY=shot.y
        repeat(20){arena.step(.01f)}
        check(shot.y<startY && (shot.x-startX)*direction>0f && shot.dy<0f)
        repeat(40){arena.step(.01f)}
        check(shot.dy>0f && shot in arena.bolts)
        repeat(70){arena.step(.01f)}
        check(shot !in arena.bolts)
    }
    for(chief in Chief.values()){
        val a=BossArena(JSONObject().put("chief",chief.name).put("variant",2))
        repeat(720){a.step(1f/60);if(a.hp==0)a.retry()}
        a.save()
        val restored=BossArena(JSONObject(a.state.toString()))
        check(restored.chief==chief && restored.phase==a.phase && abs(restored.x-a.x)<.01f)
        while(!a.won){
            val before=a.hits
            a.phase="warn";a.left=2f;a.by=350f;a.bx=680f;a.x=140f;a.y=350f;a.shield=5f;a.hp=3;a.bolts.clear()
            fun shoot(x:Float,y:Float){a.bolts.add(Bolt(x,y,1f,0f,1f,"shot"));a.step(.001f)}
            fun stomp(){a.jumpFrom=274f;a.x=a.bx;a.y=if(chief==Chief.WHOMP)323f else a.by-59;a.vy=200f;a.step(.012f)}
            when(chief){
                Chief.PETEY->{shoot(308f,250f);check(a.hits==before);shoot(830f,177f)}
                Chief.BOO->{a.light=0f;shoot(a.bx,a.partY);check(a.hits==before);a.x=180f;a.interact();shoot(a.bx,a.partY)}
                Chief.JUNIOR->{a.bd=1;shoot(a.bx,a.partY);check(a.phase=="weak");shoot(a.bx,a.partY)}
                Chief.BOMB->{a.bd=1;a.x=a.bx-35;a.interact();check(a.phase=="held");a.facing=1;a.interact();repeat(60){a.step(.01f)}}
                Chief.CAT->{a.phase="pounce";a.left=.75f;a.bx=718f;a.target=720f;a.x=720f;a.y=93f;a.step(.015f)}
                Chief.MACHINE->shoot(a.partX,a.partY)
                Chief.BOWSER,Chief.WAND->{a.phase="weak";shoot(a.partX,a.partY)}
                Chief.BOOM,Chief.POM,Chief.WHOMP->{a.phase="weak";stomp()}
                Chief.WIGGLER,Chief.GOOM->stomp()
            }
            check(a.hits==before+1){"${chief.name} stage $before"}
        }
        a.save();check(BossArena(a.state).won)
    }
    for(chief in listOf(Chief.MACHINE,Chief.JUNIOR,Chief.CAT,Chief.PETEY)){
        val a=BossArena(JSONObject().put("chief",chief.name))
        for(stage in 0..2){
            a.hits=stage
            val platforms=a.ledges().sortedByDescending{it.y}
            val reached=mutableSetOf(platforms.first())
            repeat(platforms.size){
                for(p in platforms)if(reached.any{q->
                    val rise=q.y-p.y
                    val gap=maxOf(0f,p.left-q.right,q.left-p.right)
                    rise<=120f && gap < 244*(515+kotlin.math.sqrt(515f*515-2100*rise))/1050
                })reached.add(p)
            }
            if(chief==Chief.MACHINE){
                // Normal shots leave the hero 27 units above their feet.
                check(reached.any{p->kotlin.math.abs(p.y-27-a.partY)<=34 && p.left<a.partX-40}){
                    "No firing tier for mechanical part $stage"
                }
            }
            check(reached.containsAll(platforms)){"Unreachable platform $chief / $stage"}
        }
    }
}
