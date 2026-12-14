package cn.learn.quest

import android.graphics.*
import android.os.SystemClock
import android.view.*
import android.widget.*
import org.json.JSONObject
import kotlin.math.*

/** Persist the encounter before revealing it. Reopening the run never rolls another boss. */
internal fun Main.bossBattle(run:JSONObject){
    val state=run.optJSONObject("bossBattle") ?: BossArena.forTopic(run).also{run.put("bossBattle",it)}
    val arena=BossArena(state)
    fun persist(){arena.save();data.edit().putString("run",run.toString()).commit()}
    if(arena.won){settle(run);return}
    persist()
    screen("game",arena.title)
    heldDirection=0;steer=null;pauseVoice=null
    val world=FrameLayout(this)
    val hud=TextView(this).apply{
        setTextColor(Color.WHITE);setBackgroundColor(0xe3213042.toInt());textSize=15f;setPadding(dp(12),dp(5),dp(12),dp(5))
    }
    val health=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply {
        max=arena.needed
        progress=max-arena.hits
        progressTintList=android.content.res.ColorStateList.valueOf(0xffff635c.toInt())
        progressBackgroundTintList=android.content.res.ColorStateList.valueOf(0xff44282e.toInt())
    }
    val controls=sceneControls()
    val explorer=ExplorerArt(this).apply { equip(run.optInt("trailPower",-1)) }
    val heroHeight=400f*HeroSize.effective(run.optInt("trailPower",-1),
        run.optInt("sizeTier",if(run.optBoolean("grown")) 2 else 0),run.optInt("shrinkSteps",0))
    var lesson=BossLesson.forArena(arena)
    var lessonStage=-1
    val path=mutableListOf<Int>()
    val station=LinearLayout(this).apply{
        orientation=LinearLayout.VERTICAL
        gravity=Gravity.CENTER
        setPadding(dp(8),dp(3),dp(8),dp(3))
        setBackgroundColor(0xf0203547.toInt())
    }
    val readout=TextView(this).apply{setTextColor(Color.WHITE);gravity=Gravity.CENTER;textSize=15f}
    val keys=LinearLayout(this).apply{gravity=Gravity.CENTER}
    station.addView(readout);station.addView(keys)
    fun studying()=arena.hp>0 && !arena.won && state.optInt("openedStage",-1)!=arena.hits
    var operate:((Int)->Unit)?=null
    fun refreshStation(){
        val active=studying()
        station.visibility=if(active)View.VISIBLE else View.GONE
        controls.visibility=if(active || arena.hp==0)View.GONE else View.VISIBLE
        if(!active || lessonStage==arena.hits)return
        lessonStage=arena.hits
        lesson=BossLesson.forArena(arena)
        arena.direction=0
        path.clear()
        if(state.optInt("lessonStage",-1)==arena.hits){
            val savedPath=state.optJSONArray("lessonPath")
            for(i in 0 until (savedPath?.length()?:0)){
                val k=savedPath!!.optInt(i,-1)
                if(k !in lesson.labels.indices || !lesson.accepts(path+k))break
                path.add(k)
            }
        }
        fun render(feedback:String=""){
            keys.removeAllViews()
            val done=lesson.complete(path)
            readout.text=listOf(lesson.room+"　"+lesson.instruction,
                feedback.ifEmpty{if(done)lesson.result else lesson.readout(path)}).joinToString("\n")
            fun key(label:String,action:()->Unit){
                keys.addView(Button(this).apply{text=label;textSize=13f;minWidth=0;minimumWidth=0
                    setOnClickListener{action()} })
            }
            fun savePath(){
                state.put("lessonStage",arena.hits).put("lessonPath",org.json.JSONArray(path))
                persist()
            }
            operate=null
            if(done)key("启动机关"){
                arena.activateStation();persist()
                speech.stop();refreshStation()
            } else {
                operate={index->
                    if(lesson.accepts(path+index)){path.add(index);savePath();render()}
                    else render(if(lesson.weights.isEmpty())"机关停在这里：${lesson.readout(path)}。再看看操作顺序。" else "超过目标了。可以撤回一步，换个组合。")
                }
                lesson.labels.forEachIndexed{index,label->key(label){operate?.invoke(index)}}
                if(path.isNotEmpty())key("撤回"){path.removeAt(path.lastIndex);savePath();render()}
                if(lesson.english.isNotEmpty())key("重听"){speech.narrateStory(lesson.english,java.util.Locale.US)}
            }
        }
        render()
        if(lesson.english.isNotEmpty())speech.narrateStory(lesson.english,java.util.Locale.US)
    }
    val painter=object:View(this){
        private val pen=Paint(Paint.ANTI_ALIAS_FLAG)
        private val ground=0xff6b4f40.toInt()
        private val scenes=BitmapFactory.decodeResource(resources,R.drawable.boss_scenes)
        private val cast=BitmapFactory.decodeResource(resources,R.drawable.boss_cast)
        private val artPaint=Paint(Paint.FILTER_BITMAP_FLAG)
        private val source=Rect()
        private val destination=RectF()
        private val chiefTile=when(arena.chief){
            Chief.BOWSER->0; Chief.JUNIOR->1; Chief.WAND->2; Chief.BOOM->3
            Chief.POM->4; Chief.PETEY->5; Chief.BOO->6; Chief.WIGGLER->7
            Chief.BOMB->8; Chief.WHOMP->9; Chief.GOOM->10; Chief.CAT->11
            Chief.MACHINE->if(arena.springMachine)13 else 12
        }
        private fun tile(c:Canvas,image:Bitmap,index:Int,l:Float,t:Float,r:Float,b:Float){
            val col=index%4;val row=index/4
            source.set(col*image.width/4,row*image.height/4,(col+1)*image.width/4,(row+1)*image.height/4)
            if(image===scenes){
                val height=(source.width()*(b-t)/(r-l)).toInt()
                source.inset(0,(source.height()-height)/2)
            }
            destination.set(l,t,r,b)
            c.drawBitmap(image,source,destination,artPaint)
        }
        private var observedHits=arena.hits
        private var impactUntil=0L
        private var last=0L
        private var saved=0L
        private var delivered=false
        private fun rect(c:Canvas,l:Float,t:Float,r:Float,b:Float,color:Int){
            pen.color=color;c.drawRoundRect(l,t,r,b,5f,5f,pen)
        }
        private fun text(c:Canvas,s:String,x:Float,y:Float,size:Float,color:Int=Color.WHITE){
            pen.color=color;pen.textSize=size;pen.textAlign=Paint.Align.CENTER;c.drawText(s,x,y,pen)
        }
        private fun target(c:Canvas,x:Float,y:Float){
            pen.color=0xffffd65a.toInt();pen.style=Paint.Style.STROKE;pen.strokeWidth=3f
            c.drawCircle(x,y,19+2*sin(arena.time*5),pen);pen.style=Paint.Style.FILL
            text(c,"◆",x,y+5,13f)
        }
        private var touchX=0f
        private var touchY=0f
        override fun onTouchEvent(event:MotionEvent):Boolean{
            if(!studying() || width==0 || height==0)return false
            val px=event.x*1000f/width-260f
            val py=event.y*400f/height-65f
            when(event.actionMasked){
                MotionEvent.ACTION_DOWN->{
                    if(px !in 0f..440f || py !in 0f..70f)return false
                    touchX=px;touchY=py
                }
                MotionEvent.ACTION_UP->{
                    val dx=px-touchX;val dy=py-touchY
                    val key=when(arena.chief){
                        Chief.BOMB->if(abs(dx)+abs(dy)<12f)null else if(abs(dx)>abs(dy)){
                            if(dx>0)2 else 3
                        }else if(dy>0)0 else 1
                        Chief.CAT->if(dx>12 && dx>abs(dy))1 else if(dy< -8)0 else null
                        Chief.POM->if(px>255)2 else if(py<30)0 else 1
                        Chief.BOO->if(abs(dx)+abs(dy)<12)0 else when(arena.hits){0->1;1->2;else->3}
                        else->null
                    }
                    key?.let{operate?.invoke(it)}
                }
            }
            return true
        }
        override fun onWindowFocusChanged(focus:Boolean){super.onWindowFocusChanged(focus);last=0;if(!focus)arena.direction=0 else postInvalidateOnAnimation()}
        override fun onDraw(c:Canvas){
            val now=SystemClock.uptimeMillis()
            val hp=arena.hp
            if(!studying() && last!=0L && hasWindowFocus() && this@bossBattle.foreground){
                val elapsed=((now-last)/1000f).coerceIn(0f,.06f)
                repeat(3){if(!studying())arena.step(elapsed/3)}
            }
            last=now
            val hits=observedHits
            observedHits=arena.hits
            if(arena.hits>hits)impactUntil=now+450L else if(arena.hits<hits)impactUntil=0L
            if(arena.hp!=hp || arena.hits!=hits || now-saved>1500){
                persist();saved=now
                if(arena.hits>hits)gameAudio.play(R.raw.item_chime) else if(arena.hp!=hp)gameAudio.play(R.raw.hazard_tone)
            }
            refreshStation()
            val banner=(if(state.optBoolean("freeChallenge"))"自由挑战 · " else "")+"♥ ${arena.hp}　${arena.title}　首领生命 ${arena.needed-arena.hits}/${arena.needed}　${arena.chief.hint}"
            if(hud.text!=banner){
                hud.text=banner
                health.progress=arena.needed-arena.hits
                health.contentDescription="首领剩余生命 ${health.progress}/${health.max}"
            }
            c.save();c.scale(width/1000f,height/400f)
            if(arena.shake>0)c.translate(sin(now*.09).toFloat()*arena.shake*11,0f)
            val juniorTile=when(arena.hits){0->15;1->14;else->12}
            val scene=if(arena.chief==Chief.JUNIOR && arena.hits<2)juniorTile else chiefTile
            tile(c,scenes,scene,0f,0f,1000f,400f)
            for(p in arena.ledges()){
                rect(c,p.left,p.y,p.right,p.y+if(p.y==350f)60 else 13,ground)
                rect(c,p.left,p.y,p.right,p.y+5,0xffe5c98b.toInt())
            }
            when(arena.chief){
                Chief.BOWSER->text(c,"⚙",865f,349f,38f)
                Chief.PETEY->{for(i in 0..1)if(arena.cages and (1 shl i)==0){
                    val cx=if(i==0)308f else 830f;val cy=if(i==0)250f else 177f
                    rect(c,cx-9,cy-45,cx+9,cy+21,0xffc7b37d.toInt());target(c,cx,cy)
                }}
                Chief.BOO->text(c,if(arena.light>0)"💡" else "🔘",180f,348f,39f)
                Chief.CAT->text(c,"🔔",720f,arena.bellY-4,48f)
                Chief.WAND->if(arena.variant%3==2){text(c,"🌀",210f,348f,40f);text(c,"🌀",805f,264f,40f)}
                else->Unit
            }
            val bx=arena.bx;val by=arena.by
            if(arena.chief==Chief.WIGGLER){
                for(i in 1..arena.needed-arena.hits){
                    pen.color=if(arena.angry)0xffd95239.toInt() else 0xffa9bc48.toInt()
                    c.drawCircle(bx-arena.bd*i*20,by-15,19f,pen)
                }
            }
            if(arena.chief==Chief.MACHINE){
                tile(c,cast,chiefTile,612f,95f,812f,358f)
                for(i in arena.hits..2){
                    val px=listOf(685f,742f,676f)[i];val py=listOf(129f,256f,189f)[i]
                    text(c,listOf("🚀","🛡","⚙")[i],px,py+13,38f)
                }
            }else{
                val sprite=if(arena.chief==Chief.JUNIOR && arena.phase!="weak")juniorTile else chiefTile
                val size=if(arena.chief in listOf(Chief.PETEY,Chief.CAT))105f else 78f
                val height=if(arena.chief==Chief.WHOMP && arena.phase=="weak")size*.35f else size
                c.save()
                if(arena.bd>0)c.scale(-1f,1f,bx,by)
                tile(c,cast,sprite,bx-size/2,by-height,bx+size/2,by+3f)
                c.restore()
            }
            if(arena.chief==Chief.WAND){
                val colors=intArrayOf(0xff58c8f5.toInt(),0xffebae44.toInt(),0xffed82c1.toInt(),0xff8cef81.toInt(),0xffec6553.toInt(),0xffede7ca.toInt(),0xff838aff.toInt())
                pen.color=colors[arena.variant];pen.strokeWidth=5f
                c.drawLine(bx+arena.bd*18,by-25,bx+arena.bd*42,by-62,pen);c.drawCircle(bx+arena.bd*42,by-62,7f,pen)
            }
            if(arena.chief==Chief.PETEY){
                val drop=if(arena.phase=="recover")44f else 0f
                pen.color=0xffbba89c.toInt();pen.strokeWidth=4f
                for(i in -2..2)c.drawLine(bx+i*18,by-124+drop,bx+i*18,by-82+drop,pen)
                c.drawLine(bx-39,by-124+drop,bx+39,by-124+drop,pen)
            }
            if(arena.phase=="weak" || arena.chief==Chief.MACHINE || arena.chief==Chief.JUNIOR || arena.chief==Chief.BOO && arena.light>0)
                target(c,arena.partX,arena.partY)
            if(arena.phase in listOf("pounce","crush","slam","float"))text(c,"⌄",arena.target,346f,39f,0xffffd364.toInt())
            for(b in arena.bolts){
                val icon=when(b.kind){"shot"->"✦";"spring"->"🌀";"ghost"->"👻";"hammer"->"🔨";"ring"->"🪃";"minion"->"🍄";"spike"->"▲";"torpedo"->"🚀";"mud"->"🟤";"magic"->"✧";else->"🔥"}
                val color=if(b.kind=="magic")intArrayOf(Color.CYAN,Color.YELLOW,Color.MAGENTA,Color.GREEN,Color.RED,Color.WHITE,Color.BLUE)[arena.variant] else Color.WHITE
                text(c,icon,b.x,b.y+9,27f,color)
            }
            if(arena.chief==Chief.BOO && arena.light<=0)c.drawColor(0x60312750)
            if(arena.shield<=0 || (now/95)%2==0L){
                val walking=arena.direction!=0 && arena.grounded
                val halfWidth=heroHeight*explorer.aspect(walking)*.5f*(height/400f)/(width/1000f)
                destination.set(arena.x-halfWidth,arena.y-heroHeight,arena.x+halfWidth,arena.y)
                c.save()
                c.scale(arena.facing.toFloat(),1f,arena.x,arena.y)
                explorer.draw(c,destination,artPaint,walking,((now/100)%4).toInt())
                c.restore()
            }
            if(studying()){
                drawLessonMechanism(c,arena,lesson,path,now)
                // A mounted sign and shield share the station symbol with the scene.
                rect(c,32f,147f,490f,238f,0xec18364b.toInt())
                text(c,lesson.emblem+"　"+lesson.room,260f,180f,24f,0xffffdc83.toInt())
                text(c,lesson.readout(path),260f,218f,20f)
                pen.color=0x906fd9ff.toInt();pen.style=Paint.Style.STROKE;pen.strokeWidth=4f
                c.drawCircle(bx,by-40,62f,pen);pen.style=Paint.Style.FILL
                text(c,lesson.emblem,bx,by-103,28f)
            }
            if(now<impactUntil){
                val t=1f-(impactUntil-now)/450f
                pen.color=Color.argb(((1f-t)*255).toInt(),255,214,90)
                pen.strokeWidth=3f
                for(i in 0 until 8){
                    val angle=i*Math.PI/4
                    val dx=cos(angle).toFloat();val dy=sin(angle).toFloat()
                    val radius=10f+t*32f
                    c.drawLine(arena.impactX+dx*radius,arena.impactY+dy*radius,
                        arena.impactX+dx*(radius+10),arena.impactY+dy*(radius+10),pen)
                }
                text(c,"−1",arena.impactX,arena.impactY-18f-t*22f,24f)
            }
            val cue=arena.actionText.ifEmpty{arena.cue}
            if(!studying() && cue.isNotEmpty())text(c,cue,500f,59f,21f)
            c.restore()
            if(arena.won && now>=impactUntil && !delivered){
                delivered=true;post{if(isAttachedToWindow){persist();saveWorld=null;settle(run)}};return
            }
            if(arena.hp==0){controls.visibility=View.GONE;return}
            postInvalidateOnAnimation()
        }
    }
    world.addView(painter,FrameLayout.LayoutParams(-1,-1).apply{topMargin=dp(34);bottomMargin=dp(55)})
    for(d in listOf(-1,1)){
        val b=sceneButton(world,controls,if(d<0)"◀" else "▶",if(d<0)"向左移动" else "向右移动",Gravity.BOTTOM or Gravity.LEFT,72){}
        b.setOnTouchListener{_,e->when(e.actionMasked){
            MotionEvent.ACTION_DOWN->arena.direction=d
            MotionEvent.ACTION_CANCEL,MotionEvent.ACTION_UP->if(arena.direction==d)arena.direction=0
        };true}
    }
    val jump=sceneButton(world,controls,"↑","跳跃或向上",Gravity.BOTTOM or Gravity.RIGHT,78){arena.jump(heroHeight/400f)}
    jump.setOnTouchListener { v,e ->
        if(e.actionMasked==MotionEvent.ACTION_DOWN)v.performClick()
        true
    }
    sceneButton(world,controls,"✦","攻击、操作机关或抓取投掷",Gravity.BOTTOM or Gravity.RIGHT,64){arena.interact(heroHeight)}
    world.addView(controls,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM))
    world.addView(station,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM))
    val header=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;addView(hud);addView(health,-1,dp(8)) }
    world.addView(header,FrameLayout.LayoutParams(-1,-2,Gravity.TOP).apply{rightMargin=dp(24)+(dp(48)*controlPercent/100)})
    sceneButton(world,controls,"Ⅱ","暂停",Gravity.TOP or Gravity.RIGHT,48){pauseGame()}
    val retry=GamePadButton(this).apply{
        text="再次挑战　${arena.title}";visibility=View.GONE
        setOnClickListener{arena.retry();persist();visibility=View.GONE;controls.visibility=View.VISIBLE;painter.invalidate()}
    }
    world.addView(retry,FrameLayout.LayoutParams(-2,-2,Gravity.CENTER))
    world.viewTreeObserver.addOnPreDrawListener{retry.visibility=if(arena.hp==0)View.VISIBLE else View.GONE;true}
    saveWorld={arena.direction=0;persist()}
    refreshStation()
    setContentView(world)
}
