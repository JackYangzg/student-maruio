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
        var duration=1f;var visible=false;var speed=0f;var shotAt=0f;var gear=0;var trapped=0f; var ice=false; var push=0f; var segments=3; var alive=true
    }
    private val roster=types.indices.shuffled(random).take(count).toMutableList().apply {
        if(size==2 && first() in listOf(7,11,20) && random.nextBoolean())this[1]=first()
    }
    private val guideX=reserved
    private val mobs = roster.mapIndexed { i,type ->
        val x=(0..62).map {base+1.52f+it*.021f}.shuffled(random).maxBy { pos ->
            (anchors+reserved).minOf {abs(pos-it)}
        }
        anchors.add(x)
        Mob(type,x,"roadMob$station-$i").apply { alive=!run.optBoolean(key);gear=random.nextInt(3);clock=random.nextFloat()*1.5f
            run.optJSONObject(key+"State")?.let {
                typeFromSave(this,it)
            }
        }
    }
    private fun typeFromSave(m:Mob,j:org.json.JSONObject){
        m.type=j.getInt("type");m.phase=j.getString("phase");m.x=j.getDouble("x").toFloat()
        m.clock=j.getDouble("clock").toFloat();m.delay=j.getDouble("delay").toFloat();m.dir=j.getInt("dir")
        m.segments=j.getInt("segments");m.trapped=j.optDouble("trapped",0.0).toFloat();m.ice=j.optBoolean("ice")
    }
    fun save(){for(m in mobs)if(m.alive)run.put(m.key+"State",org.json.JSONObject()
        .put("type",m.type).put("phase",m.phase).put("x",m.x.toDouble()).put("clock",m.clock.toDouble())
        .put("delay",m.delay.toDouble()).put("dir",m.dir).put("segments",m.segments).put("trapped",m.trapped.toDouble()).put("ice",m.ice))}
    fun touchesCopy(x:Float,y:Float)=mobs.any{it.visible && it.alive && it.trapped<=0f && it.phase !in listOf("flat","bones","shell") && abs(x-it.x)<.038f && y<it.y+.085f && y+.095f>it.y}
    var obstruction:(Float,Float)->Boolean={_,_->false}
    private data class Effect(val icon:String,val x:Float,val y:Float,var left:Float)
    private val effects=mutableListOf<Effect>()
    var shake=0f
    var blast:(Float,Float)->Unit={_,_->}
    var sound:(Int)->Unit={}
    fun support(at:Float):Float?=mobs.filter {it.alive && it.trapped>0 && it.ice && abs(it.x-at)<.043f}.maxOfOrNull {it.y+.09f}
    fun crush(at:Float,height:Float,radius:Float){
        mobs.filter{it.alive && it.type !in listOf(6,7,9,10,14,15,19,22) && abs(it.x-at)<radius && abs(it.y-height)<.18f}.forEach(::remove)
    }
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {textAlign=Paint.Align.CENTER}
    private data class Missile(var x:Float,var y:Float,val dx:Float,var dy:Float,val magic:Boolean,val icon:String=if(magic)"✨" else "🔨")
    private val missiles=mutableListOf<Missile>()
    private fun remove(m:Mob){m.alive=false;run.put(m.key,true)}
    private fun patrol(m:Mob,dt:Float,speed:Float) {
        val next=m.x+m.dir*speed*dt
        if(obstruction(next+m.dir*.02f,forest.surface(m.x)+.04f) || abs(next-m.home)>.15f || abs(forest.surface(next+m.dir*.02f)-forest.surface(m.x))>.025f)m.dir=-m.dir
        else m.x=next
    }
    fun frame(c:Canvas,dt:Float,camera:Float,w:Float,h:Float,ground:Float,
              hero:Float,feet:Float,previous:Float,body:Float,facing:Int,star:Boolean):String {
        var action=""
        fun glyph(s:String,x:Float,y:Float,size:Float){
            paint.color=android.graphics.Color.WHITE;paint.textSize=h*size
            c.drawText(s,(x-camera)*w,ground-y*h,paint)
        }
        for(fx in effects){glyph(fx.icon,fx.x,fx.y+fx.left*.10f,.10f);fx.left-=dt}
        effects.removeAll{it.left<=0f}
        for(m in mobs){
            m.visible=false
            if(!m.alive)continue
            m.clock+=dt;m.delay-=dt
            val floor=forest.surface(m.x)
            val t=m.clock
            m.y=floor
            if(m.trapped>0){
                m.trapped-=dt
                if(abs(hero-m.x)<.055f && abs(feet-m.y)<.08f)m.push=facing*.23f
                val next=m.x+dt*m.push
                val wall=obstruction(next,floor+.04f) || abs(forest.surface(next)-floor)>.02f
                val other=mobs.firstOrNull{it!=m && it.alive && abs(it.x-next)<.045f && abs(it.y-m.y)<.1f}
                if(wall || other!=null && abs(m.push)>.16f){
                    if(m.ice){remove(m);if(other!=null && other.type !in listOf(14,22))remove(other)}
                    m.trapped=0f
                }else m.x=next
                glyph(if(m.ice)"🧊" else "🫧",m.x,m.y,.105f)
                continue
            }
            when(m.phase){
                "flat","bones","shell","fuse" -> if(m.delay<=0){
                    when(m.phase){
                        "flat" -> remove(m)
                        "fuse" -> {blast(m.x,m.y);sound(R.raw.hazard_tone);remove(m);effects.add(Effect("💥",m.x,m.y,.22f));if(abs(hero-m.x)<.11f && abs(feet-m.y)<.18f)action="hurt"
                            mobs.filter {it.alive && it!=m && abs(it.x-m.x)<.16f && it.type!=22}.forEach(::remove)}
                        else -> m.phase="walk"
                    }
                }
                "slide" -> {m.x+=m.dir*dt*.72f
                    if(obstruction(m.x+m.dir*.02f,floor+.03f) || abs(forest.surface(m.x)-floor)>.02f){m.x-=m.dir*dt*.72f;m.dir=-m.dir}
                    mobs.filter {it!=m && it.alive && abs(it.x-m.x)<.045f && abs(it.y-m.y)<.12f && it.type !in listOf(9,14,19,22)}.forEach(::remove)
                    if(m.delay<=0 || m.x<camera-.12f || m.x>camera+1.12f){m.phase="walk";m.x=m.home}}
                else -> when(m.type){
                    2 -> {patrol(m,dt,.05f);m.y+=abs(sin(t*2))*.20f}
                    3 -> {
                        glyph("🟩",m.home,floor,.09f)
                        if(m.phase=="walk"){m.phase="hidden";m.delay=.7f}
                        if(m.delay<=0){
                            m.phase=when(m.phase){
                                "hidden"->if(abs(hero-m.home)<.11f)"hidden" else "rising"
                                "rising"->"open";"open"->"lowering";else->"hidden"
                            }
                            m.duration=.5f+random.nextFloat();m.delay=m.duration
                        }
                        if(m.phase=="hidden")continue
                        m.y+=.045f+.09f*when(m.phase){"rising"->1-m.delay/m.duration;"lowering"->m.delay/m.duration;else->1f}
                    }
                    4 -> {
                        if(m.phase=="walk"){
                            if(abs(hero-m.home)>.43f || m.delay>0)continue
                            m.phase="warn";m.delay=.5f;sound(R.raw.hazard_tone)
                        }
                        if(m.phase=="warn"){
                            glyph("⚠",minOf(camera+.91f,m.home+.28f),floor+.13f,.08f)
                            if(m.delay>0)continue
                            m.x=camera+1.04f;m.phase="flight"
                        }
                        m.x-=dt*.42f;m.y=forest.surface(m.home)+.10f
                        if(m.x<camera-.09f){m.phase="walk";m.x=m.home;m.delay=2.4f;continue}
                    }
                    5 -> if(m.gear==0){
                        if(abs(hero-m.x)<.12f){m.phase="fuse";m.delay=.4f}
                    }else patrol(m,dt,.047f)
                    7,21 -> {
                        m.x=m.home+.07f*sin(t);m.y+=if(m.type==21).15f else .10f*max(0f,sin(t*3))
                        if(m.phase=="blink" && m.delay>0)continue
                        if(m.delay<=0 && abs(hero-m.x)<.6f){m.delay=2.2f;m.phase="walk"
                            if(m.type==21)for(i in 0..7){
                                val theta=i*PI.toFloat()/4
                                missiles.add(Missile(m.x,m.y+.06f,.23f*cos(theta),.23f*sin(theta),true))
                            }else missiles.add(Missile(m.x,m.y+.08f,sign(hero-m.x)*.24f,.52f,false))}
                    }
                    9,12 -> {
                        val follows=m.type==12 || (m.x-hero)*facing<0
                        val speed=if(!follows)0f else if(m.type==12 && t%3<.6f).29f else .12f
                        m.speed=if(follows)m.speed+(sign(hero-m.x)*speed-m.speed)*minOf(1f,3*dt) else 0f
                        m.x=(m.x+m.speed*dt).coerceIn(m.home-.18f,m.home+.18f)
                        m.y+=.09f+.045f*sin(t*2)
                    }
                    11 -> {
                        val wave=t%2f-1f
                        m.y+=if(m.gear==0).055f+.04f*sin(t*2) else .25f*(1-wave*wave)
                        if(abs(wave)>.88f)glyph("💦",m.x,floor,.075f)
                        patrol(m,dt,.075f)
                    }
                    13 -> {
                        glyph("🕳",m.home,floor,.06f)
                        if(m.phase=="walk"){
                            if(abs(hero-m.home) !in .09f.. .35f || m.delay>0)continue
                            m.phase="emerge";m.delay=.6f
                        }
                        if(m.phase=="emerge"){
                            glyph("🐹",m.x,floor,.085f*(1-m.delay/.6f).coerceIn(0f,1f))
                            if(m.delay<=0){m.phase="chase";m.delay=3f};continue
                        }
                        if(m.delay<=0){m.phase="walk";m.delay=1f;m.x=m.home;continue}
                        m.x=(m.x+sign(hero-m.x)*dt*.075f).coerceIn(m.home-.16f,m.home+.16f)
                        if(m.gear==1 && t>m.shotAt){m.shotAt=t+1.3f;missiles.add(Missile(m.x,floor+.05f,sign(hero-m.x)*.22f,.45f,false,"🪨"))}
                    }
                    14,17 -> {if(m.phase=="walk" && abs(hero-m.home)<.18f){m.phase="dive";m.dir=if(hero<m.home)-1 else 1;m.delay=2f}
                        val progress=if(m.phase=="dive")2f-m.delay else 0f
                        if(m.type==14 && progress>=.5f && progress-dt<.5f){shake=.20f;if(abs(hero-m.x)<.10f && feet-floor<.06f)action="hurt"}
                        m.y+=.33f*(if(progress<.5f)1-4*progress*progress else ((progress-.7f)/1.3f).coerceIn(0f,1f))
                        if(m.type==17)m.x=m.home+m.dir*.15f*(if(progress<.5f)progress*2 else ((2-progress)/1.5f).coerceIn(0f,1f))
                        if(progress>=2)m.phase="walk"}
                    15 -> {val u=(t%2.4f)/2.4f;m.y+=1.12f*u*(1-u)}
                    16,22 -> {m.x=m.home+.10f*cos(t*2);m.y+=.15f+.09f*sin(t*2)}
                    19 -> {glyph("⛓",m.home,floor,.06f);m.x=m.home+sign(hero-m.home)*.14f*max(0f,sin(t*2)).pow(4)}
                    20 -> {patrol(m,dt,.052f);if(m.gear==1)m.y+=.07f*abs(sin(t*2));if(roster.all{it==20} && m!==mobs.first()){val lead=mobs.first();m.x=m.home+(lead.x-lead.home)*.8f;m.dir=lead.dir}
                        if(m.gear==2 && t>m.shotAt && abs(hero-m.x)<.4f){m.shotAt=t+2f;missiles.add(Missile(m.x,m.y+.08f,sign(hero-m.x)*.24f,.25f,false,"🔥"))}}
                    else -> patrol(m,dt,.047f)
                }
            }
            if(!m.alive)continue
            // Sliding shells resolve their impact before applying ordinary actor spacing.
            if(m.phase!="slide"){
                val separation=.061f
                for(other in mobs)if(other!==m && other.alive && other.visible && abs(other.y-m.y)<.095f && abs(m.x-other.x)<separation){
                    m.x=other.x+(if(m.home<other.home)-separation else separation)
                    m.dir=if(m.x<other.x)-1 else 1
                }
                if(abs(m.x-guideX)<separation && abs(m.y-forest.surface(guideX))<.10f)m.x=guideX+if(m.home<guideX)-separation else separation
            }
            m.visible=true
            val top=m.y+if(m.phase=="shell" || m.phase=="slide").045f else if(m.type==18)m.segments*.052f else .09f
            if(m.type in listOf(11,12,15)){
                paint.color=if(m.type==15)0xffd95527.toInt() else 0xff57adca.toInt()
                c.drawOval((m.home-camera-.12f)*w,ground-floor*h-.009f*h,(m.home-camera+.12f)*w,ground-floor*h+.014f*h,paint)
            }
            val icon=when(m.phase){"flat"->"🟤";"bones"->"🦴";"shell","slide"->"🐚";"fuse"->if((t*16).toInt()%2==0)"🔴" else "💣";else->icons[m.type]}
            if(m.type==20 && m.gear!=0)glyph(if(m.gear==1)"☂" else "🔥",m.x,top,.045f)
            if(m.type==19){for(link in 1..4)glyph("•",m.home+(m.x-m.home)*link/5,floor+.025f,.035f)}
            if(m.type==9 && (m.x-hero)*facing>=0){glyph("🙈",m.x,m.y+.036f,.044f)}
            if(m.type==2)glyph("🐢",m.x,m.y,.095f)
            if(m.type==18)repeat(m.segments){glyph(icon,m.x,m.y+it*.052f,.06f)} else glyph(icon,m.x,m.y,if(m.phase=="flat").035f else .095f)
            if(abs(hero-m.x)<.25f){
                paint.color=0xff273b35.toInt();paint.textSize=h*.026f
                c.drawText(types[m.type],(m.x-camera)*w,ground-(top+.012f)*h,paint)
            }
            if(m.phase=="bones"){
                if(star && abs(hero-m.x)<.055f && abs(feet-m.y)<.13f)remove(m)
                continue
            }
            if(m.phase=="flat")continue
            val hit=forest.impact(m.x,m.y,m.type==8)
            if(hit!=null && m.type !in listOf(14,15,22)){
                if(hit in listOf("ice","bubble") && m.type !in listOf(6,7,9,10,19)){
                    m.trapped=if(hit=="ice")3f else 5f;m.ice=hit=="ice";m.push=0f;continue
                }
                if(m.type==5){if(m.phase!="fuse"){m.phase="fuse";m.delay=.4f}}
                else if((m.type==9 && hit=="water" || m.type !in listOf(3,6,7,8,9,10,19) || m.type==3 && hit!="fire" || m.type in listOf(6,7) && hit=="fire" || m.type==8 && hit!="fire")){remove(m);continue}
            }
            if(abs(hero-m.x)>.041f || feet>top || feet+body<m.y)continue
            if(star && m.type!=22 && (m.type!=14 || forest.power==10)){remove(m);continue}
            if(m.phase=="shell"){m.phase="slide";m.dir=if(hero<m.x)1 else -1;m.delay=5f;action="bounce";continue}
            if(m.phase=="fuse" || m.type in listOf(14,17) && (m.phase!="dive" || m.delay<1.45f) || m.type==15 && t%2.4f>=1.2f)continue
            if(previous>feet && previous>=top-.012f && m.type in listOf(0,1,2,5,8,10,18,20,21)){
                action="bounce"
                when(m.type){
                    0->{m.phase="flat";m.delay=.5f}
                    1,8->{m.phase="shell";m.delay=6f}
                    2->{m.type=1;effects.add(Effect("🪶",m.x,top,.55f))}
                    5->{m.phase="fuse";m.delay=.4f}
                    10->{m.phase="bones";m.delay=5f+random.nextFloat()*3f}
                    18->if(--m.segments<=0)remove(m)
                    21->{m.phase="blink";m.delay=.65f;m.clock+=2f;m.x=m.home+if(hero<m.home).15f else -.15f}
                    else->remove(m)
                }
            } else {
                if(m.type==6 && t>m.shotAt){sound(R.raw.brick_knock);m.shotAt=t+.75f}
                action=if(m.type==16)"slow" else "hurt"
            }
        }
        val iter=missiles.iterator()
        while(iter.hasNext()){
            val p=iter.next();p.x+=p.dx*dt;p.y+=p.dy*dt;if(!p.magic)p.dy-=.85f*dt
            glyph(p.icon,p.x,p.y,.055f)
            if(abs(p.x-hero)<.03f && p.y in feet..feet+body){action="hurt";iter.remove()}
            else if((!p.magic && p.y<forest.surface(p.x)) || abs(p.x-hero)>1.2f || p.y !in -.5f..1.5f)iter.remove()
        }
        return action
    }
}
