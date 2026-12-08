package cn.learn.quest

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.*
import kotlin.math.abs
import kotlin.math.min

/** Coordinates use fractions of the arena to keep movement consistent across screen sizes. */
private class Runner(private val app: Main, private val centers: List<Float>,
                     private val scenery: Trail, initialX: Float, private val persist: (Float) -> Unit,
                     private val encounter: ForestEncounter, private val onBonus: () -> Unit, private val onPickup: () -> Unit, private val onGun: () -> Unit, private val onExit: () -> Unit
                     ) : View(app) {
    val nearby get() = centers.indices.firstOrNull { abs(encounter.courierX(it)-x)<.085f && lift<.20f }
    private var animalTime = 0f
    private val animalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1; textAlign = Paint.Align.CENTER }
    var onAnimal: () -> Unit = {}
    var direction = 0
    private val start = if(encounter.run.optInt("index")==0) .04f else encounter.run.optInt("index")*Terraces.LENGTH+.12f
    private var x = initialX.coerceAtLeast(start)
    val playerX get()=x
    val playerFeet get()=lift
    val camera get() = (x-.36f).coerceAtLeast(0f)
    var scrollObjects: (Float) -> Unit = {}
    private val routeProps = RoutePlay.forStation(encounter.run,encounter.terrain)
    private val section=TrailSection(encounter.run,encounter.terrain,routeProps.map {it.anchor}+centers)
    private val bricks=section.bricks+routeProps.mapNotNull { it.brick }
    private val aspect get()=height.toFloat()/width.coerceAtLeast(1)
    private val residents=routeProps.mapNotNull {it.resident}+section.speaker
    val cast=selectTrailGuides(residents,encounter.run.getInt("layoutSeed"),encounter.run.getInt("index"))
    fun speaker():TrailSpeaker? {
        if(encounter.run.has("glideTime"))return null
        val interacting=encounter.run.optString("animalInteraction")
        val candidates=if(interacting.isNotEmpty()) residents.filter {it.id==interacting}
            else routeProps.mapNotNull {it.speaker}+section.speaker
        return nearbyTrailGuide(candidates,cast,x,lift)
    }
    private val end = (encounter.run.optInt("index")+1)*Terraces.LENGTH+.13f
    private val pathColors = intArrayOf(0xff849951.toInt(),0xff909865.toInt(),0xff638567.toInt(),
        0xffd6b87f.toInt(),0xffb9d4df.toInt(),0xff52577b.toInt(),0xffbd805c.toInt(),
        0xffa099be.toInt(),0xffaf9362.toInt(),0xff76a89c.toInt(),0xffd4b380.toInt(),0xff8bb9c5.toInt())
    private var immunity = encounter.run.optDouble("hurtImmunity",0.0).toFloat()
    private var leaving = false
    private var savedAt = 0L
    fun save() {
        encounter.run.put("hurtImmunity",immunity.toDouble())
        section.save()
        encounter.savePatrol()
        encounter.run.put("heroHeight",lift.toDouble()).put("verticalSpeed",velocity.toDouble())
        persist(x)
    }
    private val stone = (app.getDrawable(R.drawable.ledge) as android.graphics.drawable.BitmapDrawable).bitmap
    private var lift = maxOf(encounter.terrain.height(initialX),encounter.run.optDouble("heroHeight",0.0).toFloat())
    private val body get() = .185f*(.5f+.25f*encounter.sizeTier)
    private val radius get() = if(width>0) body*height/width*.26f else .012f
    private val grounded get() = bricks.any { it.overlaps(x,radius,aspect) && abs(lift-it.top)<.001f } || section.standing(x,lift) || lift <= encounter.terrain.height(x)+.001f || encounter.terrain.decksAt(x).any { it.overlaps(x,radius) && abs(lift-it.top)<.001f }
    private var velocity = encounter.run.optDouble("verticalSpeed",0.0).toFloat()
    private var last = 0L
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val hero = (app.getDrawable(R.drawable.explorer) as android.graphics.drawable.BitmapDrawable).bitmap
    private val bounds = RectF()
    private val walk = (app.getDrawable(R.drawable.walk) as android.graphics.drawable.BitmapDrawable).bitmap
    private var stride = 0f
    private var horizontalSpeed = 0f
    private var facing = 1
    private var bumpMark = 0f
    private var bumpX = 0f
    private var bumpY = 0f

    val heroLayer = object : View(app) {
        override fun onDraw(c: Canvas) {
            drawHero(c,width.toFloat(),height.toFloat())
        }
    }

    private fun drawHero(c: Canvas,w: Float,h: Float) {
        if(immunity>0f && (immunity*12).toInt()%2==1) return
        val ground = h*scenery.ground
        val heroHeight = body*h
        val top = ground-lift*h-heroHeight
        val xx = (x-camera)*w
        val halfWidth = heroHeight*hero.width/hero.height*.5f
        paint.color = 0x502e301b
        c.drawOval(xx-halfWidth*.65f,ground-encounter.terrain.height(x)*h-h*.009f,xx+halfWidth*.65f,ground-encounter.terrain.height(x)*h+h*.01f,paint)
        paint.color = android.graphics.Color.WHITE
        bounds.set(xx-halfWidth,top,xx+halfWidth,top+heroHeight)
        c.save()
        c.scale(facing.toFloat(),1f,xx,ground-lift*h)
        if (abs(horizontalSpeed)>.015f && grounded) {
            val frame = stride.toInt()%4
            val cell = walk.width/4
            c.drawBitmap(walk,android.graphics.Rect(frame*cell,0,(frame+1)*cell,walk.height),bounds,paint)
        } else c.drawBitmap(hero,null,bounds,paint)
        c.restore()
    }

    private fun glide(c:Canvas,dt:Float) {
        val run=encounter.run
        val t=(run.optDouble("glideTime").toFloat()+dt).coerceAtMost(8f)
        val lane=(run.optDouble("glideLane",.5).toFloat()+direction*dt*.47f).coerceIn(.10f,.90f)
        val startX=run.optDouble("glideStart",x.toDouble()).toFloat()
        x=startX+(end-startX)*t/8
        run.put("glideTime",t.toDouble()).put("glideLane",lane.toDouble())
        scenery.drawPanorama(c,width,height,camera)
        heroLayer.visibility=INVISIBLE
        scrollObjects(camera)
        val w=width.toFloat()
        val h=height.toFloat()
        paint.color=android.graphics.Color.WHITE
        paint.textAlign=Paint.Align.CENTER
        val py=h*(.34f+.40f*(t-7f).coerceAtLeast(0f))
        paint.textSize=h*.15f
        c.drawText("🪂",lane*w,py,paint)
        val half=h*.05f
        bounds.set(lane*w-half,py-h*.024f,lane*w+half,py+h*.09f)
        c.drawBitmap(hero,null,bounds,paint)
        for(i in 1..6) {
            if(run.optBoolean("sky$i")) continue
            val px=(.5f+.28f*kotlin.math.sin(i*2f))*w
            val yy=(.34f+(t-i)*.46f)*h
            paint.textSize=h*.09f
            c.drawText(if(i==4) "🎈" else "⭕",px,yy,paint)
            if(abs(px-lane*w)<w*.07f && abs(yy-py)<h*.065f) {
                run.put("sky$i",true).put("interactionPoints",(run.optInt("interactionPoints")+if(i==4) -1 else 1).coerceAtLeast(0))
                app.gameAudio.play(if(i==4) R.raw.hazard_tone else R.raw.item_chime)
                save(); onBonus()
            }
        }
        if(t>=8f && !leaving) {
            leaving=true
            post {
                if (isAttachedToWindow) {
                    run.put("worldX",end.toDouble())
                    for (key in listOf("glideTime","glideStart","glideLane","heroHeight","verticalSpeed")) run.remove(key)
                    onExit()
                }
            }
        } else postInvalidateOnAnimation()
    }

    fun fire() { if (encounter.fire(x,lift,facing)) app.gameAudio.play(R.raw.spark_shot); invalidate() }
    fun jump() {
        if (grounded) { app.gameAudio.play(R.raw.jump_tone); velocity = if(section.spring(x,lift)) 1.82f else 1.48f; postInvalidateOnAnimation() }
    }
    fun move(sign: Int) {
        if (sign != 0) facing = sign else save()
        direction = sign
        postInvalidateOnAnimation()
    }
    override fun onWindowFocusChanged(focused: Boolean) {
        super.onWindowFocusChanged(focused)
        if (!focused) { horizontalSpeed = 0f; direction = 0; last = 0 }
        else postInvalidateOnAnimation()
    }
    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = min((now-last)/1000f,.035f)
        val elapsed = ((now-last)/1000f).coerceIn(0f,.035f)
        last = now
        immunity=(immunity-dt).coerceAtLeast(0f)
        if (encounter.run.has("glideTime")) {
            glide(c,dt)
            return
        }
        // 仅按住方向键时移动（direction），无自动寻路。
        val desired = direction*.15f
        horizontalSpeed += (desired-horizontalSpeed).coerceIn(-.85f*dt,.85f*dt)
        val oldX = x
        val boundary=if (encounter.answered) end else centers.last()+.16f
        x = (x+horizontalSpeed*dt+section.advance(dt,x,lift)).coerceIn(start,boundary)
        // 人物与浮台互斥：身体高度与浮台板身重叠时，横向不能再穿入，像墙一样挡住。
        val deckWall=encounter.terrain.decksAt(x).any { it.overlaps(x,radius) && lift<it.top && lift+body>it.bottom+.015f }
        if (encounter.terrain.height(x)>lift+.002f || deckWall || bricks.any {
                it.overlaps(x,radius,aspect) && lift<it.top && lift+body>it.bottom+.00001f
            }) {
            x = oldX
            horizontalSpeed = 0f
        }
        stride += abs(x-oldX)*23f
        if (direction != 0 && now-savedAt>850) { save(); savedAt = now }
        scenery.drawPanorama(c,width,height,camera)
        val before = lift
        if (velocity != 0f || !grounded) {
            lift = (lift + velocity*dt).coerceAtLeast(encounter.terrain.height(x))
            if (velocity<0f) {
                lift=section.landing(x,before,encounter.terrain.landing(x,radius,before,lift))
                for (brick in bricks) if (brick.overlaps(x,radius,aspect) && before>=brick.top && lift<=brick.top) lift=brick.top
            }
            else if (velocity>0f) {
                // 头顶撞到浮台底面：弹开并停止上升，必须从有空间的层间空隙或平台边缘起跳。
                val deck=encounter.terrain.decksAt(x).filter {
                    it.overlaps(x,radius) && before+body<=it.bottom && lift+body>=it.bottom
                }.minByOrNull { it.bottom }
                val brick=bricks.filter {
                    it.overlaps(x,radius,aspect) && before+body<=it.bottom+.00001f && lift+body>=it.bottom
                }.minByOrNull { it.bottom }
                val ceiling=minOf(deck?.bottom ?: Float.MAX_VALUE,brick?.bottom ?: Float.MAX_VALUE)
                if (ceiling!=Float.MAX_VALUE) {
                    lift=ceiling-body
                    velocity=-.45f
                    bumpMark=.25f; bumpX=x; bumpY=ceiling
                    if (brick!=null && brick.bottom==ceiling) {
                        brick.recoil(facing)
                        app.gameAudio.play(R.raw.brick_knock)
                        save(); onBonus()
                    } else app.gameAudio.play(R.raw.toy_flutter)
                }
            }
            velocity = if (grounded) 0f else velocity-3.7f*dt
        }
        scrollObjects(camera)
        val h = height.toFloat()
        val w = width.toFloat()
        val ground = h*scenery.ground
        paint.color = android.graphics.Color.WHITE
        // The continuous foreground path follows the camera at world speed.
        val pathTop = ground-h*.006f
        paint.color = pathColors[Math.floorMod(encounter.run.optInt("theme"),pathColors.size)]
        c.drawRect(0f,pathTop,w,h,paint)
        paint.color = 0x58fff2b6
        c.drawRect(0f,pathTop,w,pathTop+h*.012f,paint)
        val firstStone = kotlin.math.floor(camera*12).toInt()
        for (n in firstStone..firstStone+13) {
            val sx = (n/12f-camera)*w
            val sy = ground+h*(.035f+Math.floorMod(n*37,13)*.01f)
            paint.color = 0x48ffffff
            c.drawOval(sx,sy,sx+h*.045f,sy+h*.006f,paint)
        }
        paint.color = android.graphics.Color.WHITE
        encounter.terrain.draw(c,stone,camera,w,h,ground,paint)
        for (brick in bricks) brick.draw(c,paint,camera,w,h,ground,dt)
        if (bumpMark>0f) {
            // 撞击反馈：浮台底面碰到头顶时冒出短暂星光并逐帧淡出
            bumpMark-=dt
            paint.color=android.graphics.Color.WHITE
            paint.textSize=h*.05f
            paint.alpha=((bumpMark/.25f)*255).toInt().coerceIn(0,255)
            c.drawText("💫",(bumpX-camera)*w,ground-bumpY*h,paint)
            paint.alpha=255
        }
        val heroHeight = h*.185f*(.5f+.25f*encounter.sizeTier)
        if (encounter.takeGun(x,lift)) { save(); onGun() }
        if (encounter.answered) {
            paint.color=0xffffe78d.toInt(); paint.textSize=h*.08f
            c.drawText("⚑",(end-camera)*w-h*.035f,ground,paint)
            if (!leaving && x>=end-.008f) { leaving=true; post { if(isAttachedToWindow) onExit() } }
        }
        if(section.frame(c,camera,w,h,ground,x,before,lift,body)){
            app.gameAudio.play(section.tone);save();onBonus()
        }
        encounter.draw(c,camera,w,h,ground)
        for (routePlay in routeProps) {
            val priorPoints=encounter.run.optInt("interactionPoints")
            if ((encounter.run.optBoolean("correct") || encounter.answered && routePlay.isResident) && routePlay.frame(c,dt,camera,w,h,ground,x,oldX,before,lift,body,facing,encounter::hitEnemy)) {
                if(routePlay.action=="hurt") {
                    if(immunity>0f) continue
                    immunity=1.5f
                    val hearts=encounter.run.optInt("hearts",3)-1
                    encounter.run.put("hearts",if(hearts<=0) 3 else hearts)
                    if(hearts<=0) {
                        x=encounter.run.optInt("index")*Terraces.LENGTH+.12f
                        lift=encounter.terrain.height(x)
                        velocity=0f
                        horizontalSpeed=0f
                        direction=0
                        app.heldDirection=0
                    }
                    app.gameAudio.play(R.raw.hazard_tone)
                    save()
                    onBonus()
                    break
                }
                if (routePlay.bounce) velocity=1.18f
                if (routePlay.action=="flight") {
                    encounter.run.put("glideTime",0.0).put("glideStart",x.toDouble())
                    heroLayer.visibility=INVISIBLE
                }
                val change=encounter.run.optInt("interactionPoints")-priorPoints
                if (change!=0) app.message("互动分 " + if (change>0) "+$change" else change.toString())
                app.gameAudio.play(if (change<0) R.raw.hazard_tone else R.raw.toy_bell)
                if (routePlay.action=="story") encounter.run.put("readingStory",true)
                val animal = zodiac[routePlay.action]
                if (animal != null) {
                    animalTime = 0f
                    encounter.run.put("animalInteraction",animal.name)
                    post { if(isAttachedToWindow) onAnimal() }
                }
                save()
                onBonus()

                when(routePlay.action) {
                    "story" -> post { if(isAttachedToWindow) app.storyLetter(encounter.run) }
                    "portal" -> post { if(isAttachedToWindow) app.enterStarGate(encounter.run) }
                    "egg" -> post { if(isAttachedToWindow) app.bonusPractice(encounter.run) }
                }
            }
        }
        zodiac[encounter.run.optString("animalInteraction")]?.let { animal ->
            animalTime += elapsed
            c.save()
            val performerX=residents.firstOrNull { it.id==animal.name }?.x ?: x
            c.translate((performerX-camera)*w, ground-encounter.terrain.height(performerX)*h)
            c.scale(h,h)
            animal.animate(c,animalPaint,if(animal.name=="猴") animalTime%2f/2f else animalTime/2.8f)
            c.restore()
            if((animal.name!="猴" && animalTime>=2.8f) || abs(x-performerX)>.24f) {
                encounter.run.remove("animalInteraction")
                save()
                post { if(isAttachedToWindow) onAnimal() }
            }
        }
        heroLayer.invalidate()
        encounter.advance(dt)
        if (encounter.updateDrop(dt,x,lift,heroHeight/h)) onPickup()
        // 无条件续帧:整屏重建后 hasWindowFocus 可能短暂为 false,加门会让动画循环死亡。
        postInvalidateOnAnimation()

    }
}

private fun face(color: Int, border: Int, app: Main) = GradientDrawable().apply {
    setColor(color); setStroke(app.dp(2),border); cornerRadius = app.dp(4).toFloat()
}

fun Main.stage(title: String, prompt: String, options: List<String>, seed: Int, station: Int,
               initialX: Float, persist: (Float) -> Unit, run: org.json.JSONObject, commit: () -> Unit,
               feedback: Boolean, audio: String, select: (String) -> Unit, advance: () -> Unit) {
    var leaveStation = advance
    val world = FrameLayout(this)
    val scenery = Trail(this,0,seed,run.optInt("theme",seed))
    val terrain = Terraces(run.getInt("layoutSeed"),run.getJSONArray("items").length(),run.optInt("platformLayout")==2)
    val centers = options.indices.map { station*Terraces.LENGTH+.48f+it*.29f }
    val encounter = ForestEncounter(this,centers,run,terrain)
    val stats = TextView(this)
    fun updateStats() { stats.text = "♥ ${run.optInt("hearts",3)}　答题 ${run.optInt("points")}　互动 ${run.optInt("interactionPoints")}" }
    val runner = Runner(this,centers,scenery,initialX,persist,encounter,::updateStats,{
        val kind = encounter.kind
        gameAudio.play(if(kind<=3) R.raw.item_chime else R.raw.hazard_tone)
        val delta = listOf(0,0,5,5,-8,-4)[kind]
        run.put("collected",true).put("interactionPoints",(run.optInt("interactionPoints")+delta).coerceAtLeast(0))
        when(kind) {
            2 -> run.put("flower",true)
            3 -> run.put("sizeTier",(encounter.sizeTier+1).coerceAtMost(2))
            4,5 -> if (encounter.sizeTier>0) run.put("sizeTier",encounter.sizeTier-1) else {
                val hearts = run.optInt("hearts",3)-1
                run.put("hearts",if (hearts==0) 3 else hearts)
                if (hearts==0) {
                    run.put("worldX",(station*Terraces.LENGTH+.12f).toDouble())
                    run.remove("heroHeight"); run.remove("verticalSpeed")
                    commit(); world.post { if (world.isAttachedToWindow) play() }
                }
            }
        }
        commit()
        updateStats()
        message(listOf("","","能量花 +5，射速提升","成长蘑菇 +5，角色变大","炸弹 −8","刺果 −4")[kind])
    },{ gameAudio.play(R.raw.item_chime); message("拾得能量枪") },{ leaveStation() })
    world.addView(runner,-1,-1)
    saveWorld = runner::save
    val multi = run.optBoolean("multiStation")
    fun checked(i:Int) = run.optJSONObject("mailChoices")?.optBoolean(i.toString()) == true
    val renderedOptions = options.map(QuestionMarkdown::render)
    val checkedOptions = renderedOptions.map { android.text.TextUtils.concat("✓ ",it) }
    val signs = renderedOptions.mapIndexed { i,answer ->
        TextView(this).apply {
            text = answer
            gravity = Gravity.CENTER
            setTextColor(0xff483327.toInt())
            setTypeface(Typeface.DEFAULT_BOLD)
            setAutoSizeTextTypeUniformWithConfiguration((10*fontScale).toInt(),(14*fontScale).toInt(),1,android.util.TypedValue.COMPLEX_UNIT_SP)
            setPadding(dp(8),dp(5),dp(11),dp(6))
            setBackgroundResource(R.drawable.letter_paper)
            world.addView(this)
            world.addOnLayoutChangeListener { _,l,t,r,b,_,_,_,_ ->
                val bw = ((r-l)*.24f).toInt()
                val bh = ((b-t)*.16f).toInt()
                if (layoutParams.width!=bw || layoutParams.height!=bh)
                    layoutParams=FrameLayout.LayoutParams(bw,bh)
                translationY=(b-t)*(scenery.ground-.20f)-bh
            }
        }
    }
    world.addView(runner.heroLayer,-1,-1)
    val hud = TextView(this).apply {
        text = android.text.TextUtils.concat(title,"　",QuestionMarkdown.render(prompt)); textSize = 14f
        setTextColor(0xfffff8e6.toInt())
        background = face(0xb51b353d.toInt(),0x75fff1cf,this@stage)
        setPadding(dp(12),dp(6),dp(12),dp(6))
    }
    val questionPanel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(hud)
        if (!feedback && audio.isNotEmpty()) addView(speech.listeningButton(audio),dp(88),dp(48))
    }
    val requestedScale=controlPercent/100f
    val pauseSize=(dp(48)*requestedScale).toInt()
    world.addView(questionPanel,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.START).apply {
        setMargins(dp(12),dp(8),dp(198)+pauseSize,0)
    })
    stats.apply {
        setTextColor(0xffffeb96.toInt()); textSize=12f; setTypeface(Typeface.DEFAULT_BOLD)
        background=face(0xc9223943.toInt(),0x80ffdb90.toInt(),this@stage)
        setPadding(dp(7),dp(5),dp(7),dp(5))
    }
    updateStats()
    world.addView(stats,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.RIGHT).apply { setMargins(0,dp(8),pauseSize+dp(20),0) })
    val footer=LinearLayout(this).apply {
        orientation=LinearLayout.VERTICAL
        gravity=Gravity.CENTER_HORIZONTAL
    }
    val choices=LinearLayout(this).apply { gravity=Gravity.CENTER }
    footer.addView(choices)
    val controls=object:FrameLayout(this) {
        override fun onMeasure(widthSpec:Int,heightSpec:Int) {
            val available=View.MeasureSpec.getSize(widthSpec)
            val gap=dp(8)
            val edge=dp(12)
            val baseWidth=(0 until childCount).sumOf { getChildAt(it).tag as Int }
            val scale=minOf(requestedScale,(available-2*edge-gap*(childCount-1)).coerceAtLeast(1).toFloat()/baseWidth.coerceAtLeast(1))
            var left=edge
            var right=edge
            for (i in 0 until childCount) {
                val child=getChildAt(i)
                val lp=child.layoutParams as FrameLayout.LayoutParams
                val size=((child.tag as Int)*scale).toInt().coerceAtLeast(1)
                lp.width=size
                lp.height=size
                if ((lp.gravity and Gravity.HORIZONTAL_GRAVITY_MASK)==Gravity.LEFT) {
                    lp.leftMargin=left
                    left+=size+gap
                } else {
                    lp.rightMargin=right
                    right+=size+gap
                }
            }
            super.onMeasure(widthSpec,heightSpec)
        }
    }
    footer.addView(controls,LinearLayout.LayoutParams(-1,-2))
    world.addView(footer,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM))
    fun control(caption: String, description: String, gravity: Int, size: Int, click: () -> Unit): Button {
        return Button(this).apply {
            text = caption; contentDescription = description
            setTextColor(android.graphics.Color.WHITE); setTypeface(Typeface.DEFAULT_BOLD)
            textSize = if (size >= 60) 23f else 17f
            minWidth = 0; minimumWidth = 0; setPadding(0,0,0,0)
            setShadowLayer(dp(2).toFloat(),0f,1f,0xbb152d35.toInt())
            val glass = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x78182939); setStroke(dp(2),0xafffffff.toInt())
            }
            background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x6689ddd2),glass,null)
            stateListAnimator = null
            setOnClickListener { click() }
            setSingleLine()
            setAutoSizeTextTypeUniformWithConfiguration(10,(size*.33f*requestedScale).toInt(),1,android.util.TypedValue.COMPLEX_UNIT_SP)
            tag=dp(size)
            if ((gravity and Gravity.VERTICAL_GRAVITY_MASK)==Gravity.BOTTOM) {
                controls.addView(this,FrameLayout.LayoutParams(dp(size),dp(size),gravity).apply { bottomMargin=dp(9) })
            } else {
                world.addView(this,FrameLayout.LayoutParams(pauseSize,pauseSize,gravity).apply {
                    rightMargin=dp(12); topMargin=dp(8)
                })
            }
        }
    }
    // 按住方向键才移动：按下开始跑，抬起或取消立即停下；轻点不触发自动前进。
    // 按住状态记录在 Activity 上，进入新关卡时恢复，保证过关瞬间的连贯。
    for (sign in listOf(-1,1)) {
        val btn = control(if (sign<0) "◀" else "▶",if(sign<0) "向左移动" else "向右移动",Gravity.BOTTOM or Gravity.LEFT,72) { }
        btn.setOnTouchListener { _,event ->
            when(event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { heldDirection = sign; heldStamp = SystemClock.uptimeMillis(); runner.move(sign) }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { heldDirection = 0; runner.move(0) }
            }
            true
        }
    }
    // 关卡切换的连贯延续：若过关时仍按着方向键，新关卡开始即继续前进。
    // 停止时机由 Activity 级 dispatchTouchEvent 的真实抬指事件决定,不再用计时器,
    // 避免进关 1 秒后误判松手造成停顿。
    steer = runner::move
    if (heldDirection != 0) runner.move(heldDirection)
    control("↑","跳跃",Gravity.BOTTOM or Gravity.RIGHT,78) { runner.jump() }
    fun submitLetter(i:Int,value:String) {
        runner.save()
        run.put("chosen",i).put("released",true)
        select(value)
    }
    val action = control("✦","发射",Gravity.BOTTOM or Gravity.RIGHT,64) {
        val i = runner.nearby
        if (i == null || feedback) runner.fire()
        else if (encounter.delivery(i)>=1f) {
            if (multi) {
                val choices = run.optJSONObject("mailChoices") ?: org.json.JSONObject()
                choices.put(i.toString(),!checked(i))
                run.put("mailChoices",choices)
                commit()
            } else submitLetter(i,options[i])
        }
    }
    val confirm = if (multi && !feedback) control("提交","提交多选答案",Gravity.BOTTOM or Gravity.RIGHT,60) {
        val picks = options.indices.filter(::checked)
        if (picks.isNotEmpty()) submitLetter(picks.first(),picks.joinToString("、") { ('A'+it).toString() })
    } else null
    runner.scrollObjects = { camera ->
        val near = runner.nearby
        near?.let { if (!feedback) encounter.deliver(it) }
        signs.forEachIndexed { i,sign ->
            val progress = encounter.delivery(i)
            sign.visibility = if (!feedback && near==i && progress>.56f) View.VISIBLE else View.INVISIBLE
            sign.scaleY = ((progress-.56f)/.44f).coerceIn(.01f,1f)
            sign.translationX = (centers[i]-camera)*world.width-sign.width*.5f
            val marked = multi && checked(i)
            if (sign.tag != marked) {
                sign.tag=marked
                sign.text=if (marked) checkedOptions[i] else renderedOptions[i]
            }
        }
        val caption = when {
            near==null || feedback -> "✦"
            encounter.delivery(near)<1f -> "读信中"
            multi -> if (checked(near)) "取消" else "勾选"
            encounter.fill -> "回信"
            else -> "选这个"
        }
        if (action.text!=caption) { action.text=caption; action.contentDescription=caption }
        confirm?.isEnabled=options.indices.any(::checked)
    }
    control("Ⅱ","暂停",Gravity.TOP or Gravity.RIGHT,48) { pauseGame() }
    fun finishMonkey(read:Boolean) {
        run.remove("animalInteraction")
        if(read) run.put("readingStory",true).put("storySource","monkey")
        runner.save()
        if(read) storyLetter(run) else runner.onAnimal()
    }
    for ((label,read) in listOf("听故事" to true,"跳过" to false)) {
        choices.addView(Button(this).apply { text=label; setOnClickListener { finishMonkey(read) } })
    }
    fun showInteraction() {
        val animal = zodiac[run.optString("animalInteraction")]
        choices.visibility = if(animal?.name=="猴") View.VISIBLE else View.GONE
    }
    runner.onAnimal = ::showInteraction
    showInteraction()
    if (feedback) leaveStation = addForestBreak(world,run,advance)
    if(feedback){
        val workshop = Button(this).apply {
            text = "道具挑战"
            setOnClickListener {
                runner.move(0)
                heldDirection = 0
                val course = android.webkit.WebView(this@stage)
                course.settings.javaScriptEnabled = true
                course.loadUrl("file:///android_asset/power-course.html")
                val dialog = android.app.Dialog(this@stage, android.R.style.Theme_Material_Light_NoActionBar_Fullscreen)
                dialog.setContentView(course)
                dialog.setOnDismissListener { course.destroy() }
                dialog.show()
            }
        }
        world.addView(workshop, FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        val follow=trailTutor(world,run,scenery.ground,runner::speaker,commit,runner.cast)
        val scroll=runner.scrollObjects
        runner.scrollObjects={ camera -> scroll(camera);follow(camera,runner.playerX,runner.playerFeet) }
    }
    setContentView(world)

}
