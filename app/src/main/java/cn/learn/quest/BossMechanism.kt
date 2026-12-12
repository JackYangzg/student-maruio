package cn.learn.quest

import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.sin

/** The transparent mechanism sits between the background and the station readout. */
internal fun drawLessonMechanism(c:Canvas,a:BossArena,l:BossLesson,path:List<Int>,now:Long){
    val p=Paint(Paint.ANTI_ALIAS_FLAG)
    val gold=0xffffcd63.toInt()
    val cyan=0xff7de9e5.toInt()
    val iron=0xff547089.toInt()
    val dark=0xe51b2b40.toInt()
    val amount=path.sumOf{l.weights.getOrNull(it)?:0}
    val progress=if(l.goal>0)amount.toFloat()/l.goal else path.size.toFloat()/l.route.size
    c.save()
    c.translate(260f,65f)
    fun box(x:Float,y:Float,w:Float,h:Float,color:Int){
        p.color=color;c.drawRoundRect(x,y,x+w,y+h,3f,3f,p)
    }
    fun line(x:Float,y:Float,x2:Float,y2:Float,color:Int){
        p.color=color;p.strokeWidth=4f;c.drawLine(x,y,x2,y2,p)
    }
    fun dot(x:Float,y:Float,r:Float,color:Int){p.color=color;c.drawCircle(x,y,r,p)}
    fun icon(value:String,x:Float,y:Float){p.color=-1;p.textSize=25f;c.drawText(value,x,y,p)}
    box(0f,0f,440f,70f,dark)
    when{
        a.chief==Chief.BOO->{
            val lit=0 in path
            val blocked=a.hits==1 && 2 !in path
            val reflected=3 in path
            icon("💡",16f,46f)
            if(lit)line(50f,40f,if(blocked || a.hits==2)220f else 390f,40f,gold)
            if(blocked)box(220f,13f,12f,50f,iron)
            if(a.hits==2){line(212f,49f,230f,30f,cyan);if(reflected)line(220f,40f,380f,12f,gold)}
            icon("👻",382f,if(a.hits==2)25f else 50f)
        }
        a.chief==Chief.PETEY->{
            box(140f,5f,130f,60f,iron);box(145f,8f,120f,54f,dark)
            box(145f,62f-progress*53f,120f,progress*53f,cyan)
            for(i in 0..l.goal/250)line(245f,62f-i*53f/(l.goal/250),265f,62f-i*53f/(l.goal/250),gold)
        }
        a.chief==Chief.BOMB->{
            val pts=listOf(110f to 9f,325f to 9f,325f to 60f,110f to 60f,110f to 9f)
            for(i in 0..3)line(pts[i].first,pts[i].second,pts[i+1].first,pts[i+1].second,if(i<path.size)gold else iron)
        }
        a.chief==Chief.CAT->{
            for(i in 0..3){line(90f+i*80,8f,90f+i*80,62f,iron);line(90f,62f-i*18,330f,62f-i*18,iron)}
            dot(90f+80*path.count{it==1},62f-18*path.count{it==0},7f,gold)
            icon("🔔",80f+80*l.route.count{it==1},65f-18*l.route.count{it==0})
        }
        a.chief==Chief.WAND && a.variant==1->{
            val tilt=(1-progress)*16
            line(100f,30f-tilt,340f,30f+tilt,cyan);dot(220f,31f,6f,gold)
            icon("⚖",205f,60f);repeat(amount){dot(104f+it*8,19f-tilt,4f,gold)}
        }
        a.chief==Chief.WAND && a.variant==4->{
            for(i in 0 until 40){
                fun wave(k:Int)=if(path.size in 1..2)sin(k*.6+now*.018).toFloat()*12 else 0f
                line(20f+i*10,35f+wave(i),30f+i*10,35f+wave(i+1),cyan)
            }
        }
        a.chief==Chief.GOOM || a.springMachine->{
            val height=progress*47f
            box(130f,60f-height,80f,height,iron);icon(l.emblem,155f,59f-height)
            line(215f,12f,315f,12f,gold)
        }
        a.chief==Chief.WAND && a.variant==2->{
            line(220f,5f,220f,65f,gold)
            dot(220f-l.goal*32,34f,11f,cyan);dot(220f+amount*32,34f,11f,gold)
        }
        a.chief==Chief.WIGGLER->{
            val group=a.hits+2
            for(i in 0 until l.goal)dot(45f+i*24+(i/group)*13,if(i<amount)50f else 23f,9f,if(i<amount)gold else cyan)
        }
        a.chief==Chief.BOOM->{
            line(35f,42f,400f,42f,cyan)
            for(i in 0..l.goal)line(35f+i*360f/l.goal,37f,35f+i*360f/l.goal,47f,cyan)
            icon("🐢",24f+amount*360f/l.goal,34f)
        }
        a.chief==Chief.WAND && a.variant==5->{
            p.color=iron;c.drawCircle(220f,35f,30f,p)
            p.color=gold;c.drawArc(190f,5f,250f,65f,-90f,amount*90f,true,p)
            line(190f,35f,250f,35f,dark);line(220f,5f,220f,65f,dark)
        }
        a.chief==Chief.POM->{
            icon("🌳",340f,55f);box(70f,28f,160f,10f,iron)
            box(77f,38f,8f,26f,iron);box(213f,38f,8f,26f,iron)
            if(path.isNotEmpty()){
                val (x,y)=listOf(144f to 27f,144f to 62f,304f to 51f)[path.last()]
                icon("🕸",x,y)
            }
        }
        a.chief==Chief.JUNIOR || a.chief==Chief.WAND && a.variant==3->{
            val x=48f+path.size*86
            line(25f,55f,400f,55f,iron)
            icon("🤖",x,if(a.chief==Chief.JUNIOR && path.lastOrNull()==1)29f else 51f)
            icon("⚙",365f,50f)
        }
        a.chief==Chief.WAND && a.variant==0->{
            l.route.forEachIndexed{i,key->box(70f+i*100,25f,if(key==1)76f else 22f,16f,if(i<path.size)gold else iron)}
        }
        a.chief==Chief.WHOMP || a.chief==Chief.MACHINE || a.chief==Chief.WAND && a.variant==6->{
            val w=405f/l.route.size
            l.route.forEachIndexed{i,key->
                box(14f+i*w,13f,w-9f,45f,if(i<path.size)iron else 0xff344358.toInt())
                if(i<path.size){p.color=cyan;p.textSize=18f;c.drawText(l.labels[key],23f+i*w,41f,p)}
                else dot(10f+(i+.5f)*w,36f,5f,gold)
            }
        }
        l.weights.isNotEmpty()->{
            val total=if(a.chief==Chief.BOWSER || a.chief==Chief.WAND && a.variant==5)4 else l.goal
            val w=360f/total
            for(i in 0 until total)box(40f+i*w,25f,w-3f,20f,if(i<amount)gold else iron)
            line(40f+w*l.goal,14f,40f+w*l.goal,55f,cyan)
        }
        else->{
            val w=330f/l.route.size
            for(i in l.route.indices){
                dot(50f+i*w,38f,17f,if(i<path.size)cyan else iron)
                if(i<path.size)icon("✓",41f+i*w,47f)
            }
            icon(l.emblem,370f,48f)
        }
    }
    c.restore()
}
