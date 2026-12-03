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
                     private val encounter: ForestEncounter, private val onPickup: () -> Unit, private val onGun: () -> Unit, private val onExit: () -> Unit,
                     private val onHit: (Int,Boolean) -> Unit) : View(app) {
    val halfWidths = FloatArray(centers.size)
    var direction = 0
    private val start = if(encounter.run.optInt("index")==0) .04f else encounter.run.optInt("index")*Terraces.LENGTH+.12f
    private var x = initialX.coerceAtLeast(start)
    val camera get() = (x-.36f).coerceAtLeast(0f)
    var scrollObjects: (Float) -> Unit = {}
    private val toys = Playthings(encounter.run.optInt("index"))
    private val end = (encounter.run.optInt("index")+1)*Terraces.LENGTH+.13f
    private var leaving = false
    private var target: Float? = null
    private var savedAt = 0L
    fun save() {
        encounter.savePatrol()
        encounter.run.put("heroHeight",lift.toDouble()).put("verticalSpeed",velocity.toDouble())
        persist(x)
    }
    private val stone = (app.getDrawable(R.drawable.ledge) as android.graphics.drawable.BitmapDrawable).bitmap
    private var lift = maxOf(encounter.terrain.height(initialX),encounter.run.optDouble("heroHeight",0.0).toFloat())
    private val deck get() = encounter.terrain.deckAt(x)
    private val body get() = .185f*(.5f+.25f*encounter.sizeTier)
    private val radius get() = if(width>0) body*height/width*.26f else .012f
    private val grounded get() = lift <= encounter.terrain.height(x)+.001f || (deck.overlaps(x,radius) && abs(lift-deck.top)<.001f)
    private var velocity = encounter.run.optDouble("verticalSpeed",0.0).toFloat()
    private var last = 0L
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val hero = (app.getDrawable(R.drawable.explorer) as android.graphics.drawable.BitmapDrawable).bitmap
    private val bounds = RectF()
    private val walk = (app.getDrawable(R.drawable.walk) as android.graphics.drawable.BitmapDrawable).bitmap
    private var stride = 0f
    private var horizontalSpeed = 0f
    private var facing = 1
    private var resolved = false
    fun step(sign: Int) {
        facing = sign
        val next = if (encounter.answered && sign > 0) end else if (sign > 0) centers.firstOrNull { it > x+.01f } ?: end else centers.lastOrNull { it < x-.01f }
        target = next
        invalidate()
    }
    fun fire() { if (encounter.fire(x,lift,facing)) app.gameAudio.play(R.raw.spark_shot); invalidate() }
    fun jump() {
        if (grounded && !resolved) { app.gameAudio.play(R.raw.jump_tone); velocity = 1.48f; postInvalidateOnAnimation() }
    }
    fun move(sign: Int) {
        if (sign != 0) { facing = sign; target = null } else save()
        direction = sign
        postInvalidateOnAnimation()
    }
    override fun onWindowFocusChanged(focused: Boolean) {
        super.onWindowFocusChanged(focused)
        if (!focused) { horizontalSpeed = 0f; direction = 0; target = null; last = 0 }
        else postInvalidateOnAnimation()
    }
    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = min((now-last)/1000f,.035f)
        last = now
        val auto = target
        val intent = if (auto == null) direction.toFloat() else kotlin.math.sign(auto-x)
        val desired = intent*.15f
        horizontalSpeed += (desired-horizontalSpeed).coerceIn(-.85f*dt,.85f*dt)
        val oldX = x
        x = (x+horizontalSpeed*dt).coerceIn(start,end)
        if (auto != null && (auto-x)*(auto-oldX)<=0f) {
            x = auto; target = null; horizontalSpeed = 0f; save()
        }
        if (encounter.terrain.height(x)>lift+.002f || deck.blocksSide(x,radius,lift,body)) {
            x = oldX
            horizontalSpeed = 0f
        }
        stride += abs(x-oldX)*23f
        if ((direction != 0 || target != null) && now-savedAt>850) { save(); savedAt = now }
        scenery.drawPanorama(c,width,height,camera)
        scrollObjects(camera)
        val before = lift
        if (velocity != 0f || !grounded) {
            lift = (lift + velocity*dt).coerceAtLeast(encounter.terrain.height(x))
            if (deck.overlaps(x,radius)) {
                if (deck.hitsCeiling(before,lift,body)) {
                    lift=deck.bottom-body
                    velocity=0f
                } else if (velocity<0 && before>=deck.top-.0001f && lift<=deck.top) lift=deck.top
            }
            velocity = if (grounded) 0f else velocity-3.7f*dt
        }
        val h = height.toFloat()
        val w = width.toFloat()
        val ground = h*scenery.ground
        paint.color = android.graphics.Color.WHITE
        encounter.terrain.draw(c,stone,camera,w,h,ground,paint)
        val heroHeight = h*.185f*(.5f+.25f*encounter.sizeTier)
        if (encounter.takeGun(x,lift)) { save(); onGun() }
        if (encounter.answered) {
            paint.color=0xffffe78d.toInt(); paint.textSize=h*.08f
            c.drawText("⚑",(end-camera)*w-h*.035f,ground,paint)
            if (!leaving && x>=end-.008f) { leaving=true; post { if(isAttachedToWindow) onExit() } }
        }
        toys.draw(c,dt,x,lift,camera,w,h,ground,app.gameAudio::play)
        encounter.draw(c,camera,w,h,ground)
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
        val shot = encounter.hitShot(dt)
        val block = centers.indices.firstOrNull { i ->
            val underside = ground-encounter.blockBottom(i)*h
            !encounter.animal(i) && before<lift && top<=underside && ground-before*h-heroHeight>=underside &&
                abs(x-centers[i])*w < h*.10f
        }
        val hit = shot ?: block
        if (!resolved && hit != null && (!encounter.answered || (hit==encounter.selected && !encounter.run.optBoolean("released")))) {
            resolved = true
            if (block!=null) velocity = min(velocity,0f)
            save()
            post { if (isAttachedToWindow) onHit(hit,block!=null) }
        }
        if (encounter.updateDrop(dt,x,lift,heroHeight/h)) onPickup()
        if (hasWindowFocus()) postInvalidateOnAnimation()

    }
}

private fun face(color: Int, border: Int, app: Main) = GradientDrawable().apply {
    setColor(color); setStroke(app.dp(2),border); cornerRadius = app.dp(4).toFloat()
}

fun Main.stage(title: String, prompt: String, options: List<String>, seed: Int, station: Int,
               initialX: Float, persist: (Float) -> Unit, run: org.json.JSONObject, commit: () -> Unit,
               feedback: Boolean, select: (String) -> Unit, advance: () -> Unit) {
    val world = FrameLayout(this)
    val scenery = Trail(this,0,seed)
    val terrain = Terraces(seed)
    val platform = terrain.deck(station)
    val centers = if (run.optBoolean("fillStation")) listOf(station*1.15f+.57f)
    else if (options.size >= 3) options.indices.map { station*1.15f + .30f + (it+.5f)*(.65f/options.size) }
    else options.indices.map { if (it==options.lastIndex && it>0) (platform.left+platform.right)*.5f else station*1.15f+.32f+(it+.5f)/options.size }
    val encounter = ForestEncounter(this,centers,run,terrain)
    val stats = TextView(this)
    fun updateStats() { stats.text = "♥ ${run.optInt("hearts",3)}　积分 ${run.optInt("points")}   ✦ XP ${data.getInt("xp",0)}" }
    val runner = Runner(this,centers,scenery,initialX,persist,encounter,{
        val kind = encounter.kind
        gameAudio.play(if(kind<=3) R.raw.item_chime else R.raw.hazard_tone)
        val delta = listOf(0,0,5,5,-8,-4)[kind]
        run.put("collected",true).put("points",run.optInt("points")+delta)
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
    },{ gameAudio.play(R.raw.item_chime); message("拾得能量枪，可以射击动物") },advance) { i,block ->
        if (feedback) {
            run.put("released",true)
            commit()
            play()
        } else {
            run.put("chosen",i).put("released",(block || encounter.animal(i)) && !encounter.fill)
            select(options[i])
        }
    }
    world.addView(runner,-1,-1)
    saveWorld = runner::save
    val signs = mutableListOf<TextView>()
    runner.scrollObjects = { camera ->
        signs.forEachIndexed { index,sign ->
            val signX = if (!encounter.animal(index)) centers[index] else encounter.animalX(index)
            sign.translationX = (signX-camera)*world.width-sign.layoutParams.width/2f
        }
    }
    if (!feedback) {
        options.forEachIndexed { i,answer ->
            val sign = TextView(this).apply {
                text = answer; gravity = Gravity.CENTER
                setTextColor(0xff423140.toInt()); setTypeface(Typeface.DEFAULT_BOLD)
                setAutoSizeTextTypeUniformWithConfiguration(10,20,1,android.util.TypedValue.COMPLEX_UNIT_SP)
                setPadding(dp(12),dp(3),dp(12),0)
                background = face(0xe8fff3c8.toInt(),0xff916735.toInt(),this@stage)
            }
            signs.add(sign)
            world.addView(sign)
            world.addOnLayoutChangeListener { _,l,t,r,b,_,_,_,_ ->
                val cell = (r-l)/options.size
                val textWidth = android.text.TextPaint().apply { textSize = dp(19).toFloat() }.measureText(answer)
                // 多选项时相邻中心间距 = .65/选项数；动物巡逻振幅 ±.034，故最小间距再减 .034。
                // 标牌宽度取该最小间距的 86%，保证任意时刻相邻标牌不重叠；2 选项保持原布局。
                val bw = if (!encounter.fill && centers.size >= 3) {
                    val gapPx = (centers[1]-centers[0]-.034f)*(r-l)
                    min((gapPx*.86f).toInt().coerceAtLeast(1), (textWidth+dp(22)).toInt().coerceAtLeast(dp(56)))
                } else min((cell*.86f).toInt(),(textWidth+dp(38)).toInt().coerceAtLeast(dp(110)))
                runner.halfWidths[i] = bw/(2f*(r-l))
                val bh = min(((b-t)*.27f).toInt(),dp(40))
                if (sign.layoutParams.width != bw || sign.layoutParams.height != bh)
                    sign.layoutParams = FrameLayout.LayoutParams(bw,bh)
                sign.translationX = (centers[i]-runner.camera)*(r-l)-bw/2f
                sign.translationY = if(encounter.animal(i)) (b-t)*(scenery.ground-encounter.surface(centers[i])-.135f)-bh else (b-t)*(scenery.ground-encounter.blockBottom(i)) - bh
                if (!encounter.animal(i) && !encounter.fill) sign.background = getDrawable(R.drawable.ingot)
            }
        }
    }
    val hud = TextView(this).apply {
        text = "$title　$prompt"; textSize = 17f
        setTextColor(0xfffff8e6.toInt())
        background = face(0xb51b353d.toInt(),0x75fff1cf,this@stage)
        setPadding(dp(12),dp(6),dp(12),dp(6))
    }
    world.addView(hud,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.START).apply {
        setMargins(dp(12),dp(8),dp(246),0)
    })
    stats.apply {
        setTextColor(0xffffeb96.toInt()); textSize=15f; setTypeface(Typeface.DEFAULT_BOLD)
        background=face(0xc9223943.toInt(),0x80ffdb90.toInt(),this@stage)
        setPadding(dp(7),dp(5),dp(7),dp(5))
    }
    updateStats()
    world.addView(stats,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.RIGHT).apply { setMargins(0,dp(8),dp(68),0) })
    fun control(caption: String, description: String, gravity: Int, inset: Int, size: Int, click: () -> Unit): Button {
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
            world.addView(this,FrameLayout.LayoutParams(dp(size),dp(size),gravity).apply {
                setMargins(dp(inset),dp(8),dp(inset),dp(9))
            })
        }
    }
    for (sign in listOf(-1,1)) {
        val btn = control(if (sign<0) "◀" else "▶",if(sign<0) "向左移动" else "向右移动",Gravity.BOTTOM or Gravity.LEFT,if(sign<0) 12 else 82,60) { runner.step(sign) }
        var pressed = 0L
        btn.setOnTouchListener { view,event ->
            when(event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { pressed = SystemClock.uptimeMillis(); runner.move(sign) }
                MotionEvent.ACTION_UP -> { runner.move(0); if(SystemClock.uptimeMillis()-pressed<160) view.performClick() }
                MotionEvent.ACTION_CANCEL -> runner.move(0)
            }
            true
        }
    }
    control("↑","跳跃",Gravity.BOTTOM or Gravity.RIGHT,16,64) { runner.jump() }
    if (!feedback && !encounter.fill) control("✦","发射能量弹",Gravity.BOTTOM or Gravity.RIGHT,90,54) { if(run.optBoolean("gun")) runner.fire() else message("先在地面拾取能量枪") }
    control("Ⅱ","暂停",Gravity.TOP or Gravity.RIGHT,12,48) { pauseGame() }
    setContentView(world)

}
