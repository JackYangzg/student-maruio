package cn.learn.quest

import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.*
import kotlin.random.Random

internal class TrailMonsters(private val forest: ForestEncounter, reserved: Float) {
    private val run = forest.run
    private val station = run.getInt("index")
    private val random = Random(run.getInt("layoutSeed") xor (station * 13007 + 933))
    private val base = station * Terraces.LENGTH
    private val types = "栗宝宝 慢慢龟 飞天慢慢龟 食人花 子弹比尔 炸弹兵 刺刺龟 铁锤兄弟 甲壳虫 害羞鬼 枯骨龟 奇特鱼 章鱼布鲁 地鼠 落石咚咚 熔岩泡 毛球 蝙蝠 仙人掌 铁链汪汪 害羞小子 魔法龟 电球".split(" ")
    private val icons = "🍄 🐢 🪽 🌺 🚀 💣 🦔 🔨 🪲 👻 🦴 🐟 🐙 🐹 🗿 🔥 ⚫ 🦇 🌵 🐕 🎭 🧙 ⚡".split(" ")
    private val count = random.nextInt(1,3) // One answer reward plus one or two enemies.
    private val anchors = mutableListOf<Float>()
    private class Mob(var type:Int,val home:Float,val key:String) {
        var x=home; var y=0f; var dir=1; var phase="walk"; var delay=0f; var clock=0f
        var segments=3; var alive=true
    }
    private val mobs = types.indices.shuffled(random).take(count).mapIndexed { i,type ->
        val x=(0..62).map {base+1.52f+it*.021f}.shuffled(random).maxBy { pos ->
            (anchors+reserved).minOf {abs(pos-it)}
        }
        anchors.add(x)
        Mob(type,x,"roadMob$station-$i").apply { alive=!run.optBoolean(key) }
    }
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {textAlign=Paint.Align.CENTER}
    private data class Missile(var x:Float,var y:Float,val dx:Float,var dy:Float,val magic:Boolean)
    private val missiles=mutableListOf<Missile>()
    private fun remove(m:Mob){m.alive=false;run.put(m.key,true)}
    private fun patrol(m:Mob,dt:Float,speed:Float) {
        val next=m.x+m.dir*speed*dt
        if(abs(next-m.home)>.15f || abs(forest.surface(next+m.dir*.02f)-forest.surface(m.x))>.025f)m.dir=-m.dir
        else m.x=next
    }
    fun frame(c:Canvas,dt:Float,camera:Float,w:Float,h:Float,ground:Float,
              hero:Float,feet:Float,previous:Float,body:Float,facing:Int,star:Boolean):String {
        var action=""
        fun glyph(s:String,x:Float,y:Float,size:Float){
            paint.color=android.graphics.Color.WHITE;paint.textSize=h*size
            c.drawText(s,(x-camera)*w,ground-y*h,paint)
        }
        for(m in mobs){
            if(!m.alive)continue
            m.clock+=dt;m.delay-=dt
            val floor=forest.surface(m.x)
            val t=m.clock
            m.y=floor
            when(m.phase){
                "flat","bones","shell","fuse" -> if(m.delay<=0){
                    when(m.phase){
                        "flat" -> remove(m)
                        "fuse" -> {remove(m);glyph("💥",m.x,m.y,.18f);if(abs(hero-m.x)<.11f && abs(feet-m.y)<.18f)action="hurt"
                            mobs.filter {it.alive && it!=m && abs(it.x-m.x)<.16f && it.type!=22}.forEach(::remove)}
                        else -> m.phase="walk"
                    }
                }
                "slide" -> {m.x+=m.dir*dt*.72f
                    if(abs(forest.surface(m.x)-floor)>.02f){m.x-=m.dir*dt*.72f;m.dir=-m.dir}
                    mobs.filter {it!=m && it.alive && abs(it.x-m.x)<.045f && abs(it.y-m.y)<.12f && it.type !in listOf(9,14,19,22)}.forEach(::remove)
                    if(m.delay<=0 || abs(m.x-m.home)>.85f){m.phase="walk";m.x=m.home}}
                else -> when(m.type){
                    2,11 -> {patrol(m,dt,.05f);m.y+=abs(sin(t*2))*.20f}
                    3 -> {if(t%4<1 || (t%4<2 && abs(hero-m.x)<.085f))continue
                        m.y+=.10f*(1-abs(t%4-2.5f)/1.5f)}
                    4 -> {val phase=t%4;if(phase<.5f){glyph("⚠",m.home,floor+.12f,.07f);continue}
                        if(phase>2.4f)continue
                        m.x=m.home+.15f-(phase-.5f)*.17f;m.y+=.11f}
                    7,21 -> {m.x=m.home+.07f*sin(t);m.y+=if(m.type==21).15f else .10f*max(0f,sin(t*3))
                        if(m.delay<=0 && abs(hero-m.x)<.6f){m.delay=2.2f
                            val d=if(hero<m.x)-1 else 1
                            missiles.add(Missile(m.x,m.y+.08f,d*.24f,if(m.type==7).52f else 0f,m.type==21))}}
                    9,12 -> {if(m.type==12 || (m.x-hero)*facing<0)m.x+=(hero-m.x).coerceIn(-dt*.12f,dt*.12f)
                        m.x=m.x.coerceIn(m.home-.15f,m.home+.15f);m.y+=.09f+.045f*sin(t*2)}
                    13 -> {if(abs(hero-m.home)>.35f || t%5>4){glyph("🕳",m.home,floor,.06f);continue}
                        m.x+=(hero-m.x).coerceIn(-dt*.07f,dt*.07f);m.x=m.x.coerceIn(m.home-.15f,m.home+.15f)}
                    14,17 -> {if(m.phase=="walk" && abs(hero-m.home)<.18f){m.phase="dive";m.delay=2f}
                        val progress=if(m.phase=="dive")2f-m.delay else 0f
                        m.y+=.33f*(if(progress<.5f)1-progress*2 else ((progress-.7f)/1.3f).coerceIn(0f,1f))
                        if(m.type==17)m.x=m.home+.10f*sin(progress*3)
                        if(progress>=2)m.phase="walk"}
                    15 -> m.y+=.28f*abs(sin(t*1.4f))
                    16,22 -> {m.x=m.home+.10f*cos(t*2);m.y+=.15f+.09f*sin(t*2)}
                    19 -> {glyph("⛓",m.home,floor,.06f);m.x=m.home+sign(hero-m.home)*.14f*max(0f,sin(t*2)).pow(4)}
                    else -> patrol(m,dt,.047f)
                }
            }
            if(!m.alive)continue
            val top=m.y+if(m.phase=="shell" || m.phase=="slide").045f else if(m.type==18)m.segments*.052f else .09f
            val icon=when(m.phase){"flat"->"🟤";"bones"->"🦴";"shell","slide"->"🐚";"fuse"->if((t*16).toInt()%2==0)"🔴" else "💣";else->icons[m.type]}
            if(m.type==18)repeat(m.segments){glyph(icon,m.x,m.y+it*.052f,.06f)} else glyph(icon,m.x,m.y,if(m.phase=="flat").035f else .095f)
            if(m.phase=="flat" || m.phase=="bones")continue
            if(forest.hitEnemy(m.x,m.y)){
                if(m.type==5){if(m.phase!="fuse"){m.phase="fuse";m.delay=.4f}}
                else if(m.type !in listOf(3,8,9,10,14,15,19,22)){remove(m);continue}
            }
            if(abs(hero-m.x)>.041f || feet>top || feet+body<m.y)continue
            if(star && m.type!=22){remove(m);continue}
            if(m.phase=="shell"){m.phase="slide";m.dir=if(hero<m.x)1 else -1;m.delay=3f;action="bounce";continue}
            if(m.phase=="fuse" || m.type in listOf(14,17) && (m.phase!="dive" || m.delay<1.45f) || m.type==15 && sin(2.8f*t)<0f)continue
            if(previous>feet && previous>=top-.02f && m.type in listOf(0,1,2,5,8,10,18,20,21)){
                action="bounce"
                when(m.type){
                    0->{m.phase="flat";m.delay=.5f}
                    1,8->{m.phase="shell";m.delay=6f}
                    2->{m.type=1;glyph("🪶",m.x,top,.07f)}
                    5->{m.phase="fuse";m.delay=.4f}
                    10->{m.phase="bones";m.delay=6f}
                    18->if(--m.segments<=0)remove(m)
                    21->m.x=m.home+if(hero<m.home).15f else -.15f
                    else->remove(m)
                }
            } else action=if(m.type==16)"slow" else "hurt"
        }
        val iter=missiles.iterator()
        while(iter.hasNext()){
            val p=iter.next();p.x+=p.dx*dt;p.y+=p.dy*dt;if(!p.magic)p.dy-=.85f*dt
            glyph(if(p.magic)"✨" else "🔨",p.x,p.y,.055f)
            if(abs(p.x-hero)<.03f && p.y in feet..feet+body){action="hurt";iter.remove()}
            else if(p.y<forest.surface(p.x) || abs(p.x-hero)>1.2f)iter.remove()
        }
        return action
    }
}
