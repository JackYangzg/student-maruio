package cn.learn.quest

import android.graphics.Bitmap
import android.graphics.Color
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
    private val routeProps = if(encounter.answered) emptyList() else RoutePlay.forStation(encounter.run,encounter.terrain)
    private val section=TrailSection(encounter.run,encounter.terrain,routeProps.map {it.anchor}+centers)
    private val monsters=TrailMonsters(encounter,section.speaker.x)
    private var slow=0f
    private val hiddenBrickKey="greenBrick"+encounter.run.optInt("index")
    private val greenBrick=if(encounter.answered && encounter.reward==3) TrailBrick(encounter.greenX,encounter.surface(encounter.greenX)+.22f,.08f,
        {if(encounter.run.optBoolean("greenBrick"+encounter.run.optInt("index"))) "▪" else "✧"}){
        encounter.run.put("greenBrick"+encounter.run.optInt("index"),true)
    } else null
    private val allBricks=section.bricks+routeProps.mapNotNull { it.brick }+listOfNotNull(greenBrick)
    private val brickKey="brokenBrick"+encounter.run.optInt("index")+"-"
    private val bricks=allBricks.filterIndexed {i,_-> !encounter.run.optBoolean(brickKey+i)}.toMutableList()
    private fun breakBrick(b:TrailBrick){encounter.run.put(brickKey+allBricks.indexOf(b),true);bricks.remove(b)}
    init {
        encounter.blocksShot={ at,y -> bricks.any{b->b.overlaps(at,.006f,aspect) && y in b.bottom..b.top} ||
            encounter.terrain.decksAt(at).any{it.overlaps(at,.005f) && y in it.bottom..it.top} ||
            encounter.gatePresent && abs(at-encounter.gateX)<.038f && y<encounter.surface(at)+.16f }
        monsters.obstruction=encounter.blocksShot
        monsters.sound=app.gameAudio::play
        monsters.blast={ at,y -> bricks.filter{abs(it.x-at)<.16f && abs(it.bottom-y)<.30f}.forEach(::breakBrick) }
    }
    var upHeld=false
    var downHeld=false
    private var wall=0
    private var airBudget=1f
    private var flying=false
    private var hovering=false
    private var statue=0f
    private var transform=0f
    private var lastPower=encounter.power
    private var wallJump=1f
    private var growthPending=encounter.run.optBoolean("growthPending")
    private data class Copy(var x:Float,var feet:Float,var vy:Float=0f)
    private val copies=mutableListOf<Copy>().apply {
        val saved=encounter.run.optJSONArray("trailCopies")
        if(encounter.power==12 && saved!=null)for(i in 0 until minOf(saved.length(),4)){
            val row=saved.getJSONArray(i);add(Copy(row.getDouble(0).toFloat(),row.getDouble(1).toFloat(),row.getDouble(2).toFloat()))
        }
    }
    private var depth=0f
    private var depthInput=0
    private var yaw=0f
    private var pitch=0f
    private var roll=0f
    fun rotateHat(dx:Float,dy:Float){
        if(encounter.power!=17)return
        yaw+=dx*180f;pitch=(pitch+dy*180f).coerceIn(-88f,88f)
    }
    fun depthControl(sign:Int){depthInput=sign}
    fun bankHat(){if(encounter.power==17)roll=(roll+30f)%360f}
    fun flightHat()=encounter.power==17
    fun abilityCaption()=when(encounter.power){
        1->"火球";5->"甩尾";6,9->"冰球";7->"回旋镖";13,14->"扑抓";15->if(encounter.run.optInt("waterCharges")>0)"喷水" else "横扫";16->"泡泡";else->"✦"
    }
    private val plateX get()=encounter.run.optInt("index")*Terraces.LENGTH+2.32f
    private val plateKey="cherryPlates"+encounter.run.optInt("index")
    private fun saveCopies(){
        val arr=org.json.JSONArray()
        for(copy in copies)arr.put(org.json.JSONArray().put(copy.x.toDouble()).put(copy.feet.toDouble()).put(copy.vy.toDouble()))
        encounter.run.put("trailCopies",arr)
    }
    fun down(){
        if(encounter.power==5)statue=if(statue>0f)0f else 5f
        if(encounter.power==15 && encounter.inWater(x) && lift<.09f)encounter.run.put("waterCharges",3)
    }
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
        encounter.run.put("growthPending",growthPending)
        saveCopies()
        monsters.save()
        section.save()
        encounter.savePatrol()
        encounter.run.put("heroHeight",lift.toDouble()).put("verticalSpeed",velocity.toDouble())
        persist(x)
    }
    private val stone = (app.getDrawable(R.drawable.ledge) as android.graphics.drawable.BitmapDrawable).bitmap
    private var lift = maxOf(encounter.surface(initialX),encounter.run.optDouble("heroHeight",0.0).toFloat())
    private val fullBody get()=HeroSize.target(encounter.power,encounter.sizeTier)
    private var shrinkSteps=encounter.run.optInt("shrinkSteps",0)
    private val effectiveBody get():Float{
        var height=fullBody
        repeat(shrinkSteps){height=HeroSize.stepDown(height)}
        return height
    }
    /** 家长/玩家可逐步缩小人物：每调用一次在十档身高中降一档，最小档封底。 */
    fun shrink(){
        if(effectiveBody<=HeroSize.minimum)return
        shrinkSteps++;encounter.run.put("shrinkSteps",shrinkSteps)
    }
    // 体型只由能力与成长档位决定：过通道不缩身，可行通道由地形生成保证（见 Terraces）。
    private val body get()=if(growthPending)minOf(HeroSize.normal,effectiveBody) else effectiveBody
    private fun radiusFor(h:Float)=h*aspect*.26f*(if(encounter.power in 0..1)1.15f*.6f/1.1f else 1f)
    private val radius get()=radiusFor(body)

    private val grounded get() = copies.any{abs(x-it.x)<radius*1.8f && abs(lift-it.feet-body)<.002f} || abs(lift-(monsters.support(x) ?: -2f))<.001f || encounter.iceTime>0 && encounter.inWater(x) && abs(lift-.024f)<.001f || bricks.any { it.overlaps(x,radius,aspect) && abs(lift-it.top)<.001f } || section.standing(x,lift) || lift <= encounter.surface(x)+.001f || encounter.terrain.decksAt(x).any { it.overlaps(x,radius) && abs(lift-it.top)<.001f }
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

    // Match the dyed fabric to each power while retaining the painted folds and stitching.
    private val clothColors = intArrayOf(
        0xbc5045, 0xe36431, 0xe6ad39, 0x70ab46, 0xad5830, 0x996341,
        0x69bdd5, 0x467bad, 0xdd9138, 0x425774, 0xb44143, 0x638cca,
        0xab435a, 0xcf9943, 0x9b6948, 0x9292a5, 0x9982bd, 0x78bada,
        0xa8b7c3, 0x8789aa
    )
    private var dressedPower = -2
    private var dressedHero = hero
    private var dressedWalk = walk

    private fun dyeCloth(source: Bitmap, tint: Int): Bitmap {
        val pixels = IntArray(source.width * source.height)
        source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
        for (i in pixels.indices) {
            val pixel = pixels[i]
            val green = Color.green(pixel)
            val blue = Color.blue(pixel)
            val teal = min(green, blue) - Color.red(pixel)
            if (teal <= 0 || Color.alpha(pixel) == 0) continue
            val blend = (teal / 16f).coerceAtMost(1f)
            val light = green / 104f
            fun dye(channel: Int, target: Int) =
                (channel + blend * (target * light - channel)).toInt().coerceIn(0, 255)
            pixels[i] = Color.argb(Color.alpha(pixel), dye(Color.red(pixel), Color.red(tint)),
                dye(green, Color.green(tint)), dye(blue, Color.blue(tint)))
        }
        return Bitmap.createBitmap(pixels, source.width, source.height, Bitmap.Config.ARGB_8888)
    }

    private fun drawHero(c: Canvas,w: Float,h: Float) {
        if(encounter.power==19 && !growthPending)return
        if(immunity>0f && (immunity*12).toInt()%2==1) return
        if (dressedPower != encounter.power) {
            val tint = clothColors.getOrNull(encounter.power)
            dressedHero = tint?.let { dyeCloth(hero, it) } ?: hero
            dressedWalk = tint?.let { dyeCloth(walk, it) } ?: walk
            dressedPower = encounter.power
        }
        val ground = h*scenery.ground
        val heroHeight = body*h*(if(encounter.power==17)1f+depth*.5f else 1f)
        val top = ground-(lift+if(encounter.power==17)depth*.2f else 0f)*h-heroHeight*(if(transform>0) .8f+.2f*kotlin.math.cos(transform*24f) else 1f)
        val xx = (x-camera)*w
        val walking = abs(horizontalSpeed)>.015f && grounded
        val aspect = if (walking) walk.width / (4f * walk.height) else hero.width.toFloat() / hero.height
        val halfWidth = heroHeight * aspect * .5f
        paint.color = 0x502e301b
        c.drawOval(xx-halfWidth*.65f,ground-encounter.surface(x)*h-h*.009f,xx+halfWidth*.65f,ground-encounter.surface(x)*h+h*.01f,paint)
        paint.color = android.graphics.Color.WHITE
        bounds.set(xx-halfWidth,top,xx+halfWidth,top+heroHeight)
        c.save()
        if(encounter.power==17){
            c.rotate(roll,xx,top+heroHeight*.5f)
            c.scale(kotlin.math.cos(yaw*Math.PI/180).toFloat().coerceIn(-1f,1f),kotlin.math.cos(pitch*Math.PI/180).toFloat(),xx,top+heroHeight*.5f)
        }
        c.scale(facing.toFloat(),1f,xx,ground-lift*h)
        if (walking) {
            val frame = stride.toInt()%4
            val cell = walk.width/4
            c.drawBitmap(dressedWalk,android.graphics.Rect(frame*cell,0,(frame+1)*cell,walk.height),bounds,paint)
        } else c.drawBitmap(dressedHero,null,bounds,paint)
        if (encounter.power == 17) {
            // Three swept feathers meet at one pin on the side of the hood.
            c.save()
            c.translate(bounds.left + bounds.width() * .40f, top + heroHeight * .24f)
            c.scale(heroHeight, heroHeight)
            c.rotate(32f)
            for (feather in 0..2) {
                paint.color = if (feather == 0) 0xff96b6c4.toInt() else 0xfff3edda.toInt()
                c.drawOval(-.15f + feather * .018f, -.023f, .006f, .012f, paint)
                c.rotate(16f)
            }
            paint.color = 0xffc69143.toInt()
            c.drawCircle(0f, 0f, .018f, paint)
            paint.color = Color.WHITE
            c.restore()
        }
        c.restore()
        for(copy in copies){
            val cx=(copy.x-camera)*w;val cy=ground-copy.feet*h
            c.drawBitmap(dressedHero,null,RectF(cx-halfWidth,cy-heroHeight,cx+halfWidth,cy),paint)
        }
        if(statue>0f){paint.textSize=heroHeight;c.drawText("🗿",xx-halfWidth,ground-lift*h,paint)}
        if(encounter.power==2){
            val frequency=if(encounter.run.optDouble("powerSeconds")<2)210L else 650L
            paint.color=android.graphics.Color.HSVToColor(110,floatArrayOf((last%frequency)*360f/frequency,1f,1f))
            c.drawOval(bounds,paint);paint.color=android.graphics.Color.WHITE
        }
        if(hovering && encounter.power==16){paint.color=0x6684dfff;c.drawOval(bounds,paint);paint.color=android.graphics.Color.WHITE}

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
        c.drawBitmap(dressedHero,null,bounds,paint)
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

    fun fire() { if(statue>0f)return; if(encounter.power==15 && encounter.run.optInt("waterCharges")==0)bricks.filter{(it.x-x)*facing in 0f.. .13f && abs(it.bottom-lift)<.17f}.forEach(::breakBrick); if (encounter.fire(x,lift,facing)){
            if(encounter.power==13 && !grounded){horizontalSpeed=facing*.45f;velocity=-.82f}
            app.gameAudio.play(R.raw.spark_shot)
        }; invalidate() }
    fun jump() {
        if(statue>0f)return
        for(copy in copies)if(abs(copy.feet-encounter.surface(copy.x))<.003f || bricks.any{it.overlaps(copy.x,radius,aspect)&&abs(it.top-copy.feet)<.002f})copy.vy=1.48f
        if(grounded)flying=encounter.power==4 && abs(horizontalSpeed)>.12f
        if(!grounded && encounter.power==14 && wall!=0){horizontalSpeed=-wall*.42f*wallJump;velocity=1.4f*wallJump;wallJump=(wallJump*.85f).coerceAtLeast(.45f);return}
        if(!grounded && encounter.power in listOf(8,16) && airBudget>0f)hovering=true
        if (grounded) { app.gameAudio.play(R.raw.jump_tone); velocity = if(section.spring(x,lift)) 1.82f else if(encounter.power==11)1.92f else 1.48f; postInvalidateOnAnimation() }
        else if(encounter.power==17)velocity=.65f
        else if(encounter.power==5 && velocity<0f)velocity=.21f
    }
    fun move(sign: Int) {
        if (sign != 0) facing = sign else save()
        direction = sign
        postInvalidateOnAnimation()
    }
    override fun onDetachedFromWindow(){app.gameAudio.star(false);super.onDetachedFromWindow()}
    override fun onWindowFocusChanged(focused: Boolean) {
        super.onWindowFocusChanged(focused)
        if (!focused) { horizontalSpeed = 0f; direction = 0; last = 0 }
        else postInvalidateOnAnimation()
    }
    override fun onDraw(c: Canvas) {
        if(monsters.shake>0f){c.translate(kotlin.math.sin(monsters.shake*120f)*height*.008f,0f);monsters.shake=(monsters.shake-.016f).coerceAtLeast(0f)}
        val now = SystemClock.uptimeMillis()
        val dt = min((now-last)/1000f,.035f)
        val elapsed = ((now-last)/1000f).coerceIn(0f,.035f)
        last = now
        if(lastPower!=encounter.power){
            if(lastPower in listOf(10,11) && encounter.power!=10)growthPending=true
            lastPower=encounter.power
        }
        immunity=(immunity-dt).coerceAtLeast(0f)
        if (encounter.run.has("glideTime")) {
            glide(c,dt)
            return
        }
        // 仅按住方向键时移动（direction），无自动寻路。
        if(!encounter.answered){upHeld=false;downHeld=false}
        slow=(slow-dt).coerceAtLeast(0f)
        statue=(statue-dt).coerceAtLeast(0f);transform=(transform-dt).coerceAtLeast(0f)
        if(grounded && velocity<=0){airBudget=1f;wallJump=1f;hovering=false;flying=false}
        if(statue>0f)horizontalSpeed=0f
        if(encounter.power==17)depth=(depth+depthInput*.28f*dt).coerceIn(-.35f,.35f) else depth=0f
        val desired = (if(statue>0)0 else if(slow>0)-direction else direction)*(if(slow>0f).075f else .15f)*(if(encounter.power==2)1.2f else if(encounter.power==11)1.1f else if(encounter.power==9 && encounter.inWater(x))1.8f else 1f)
        val slideIce=encounter.iceTime>0 && encounter.inWater(x) && encounter.power!=9
        val accel=when{encounter.power in listOf(10,15)->.36f;encounter.power==13->1.35f;slideIce && direction==0->0f;slideIce->.13f;else->.85f}
        horizontalSpeed += (desired-horizontalSpeed).coerceIn(-accel*dt,accel*dt)
        val oldX = x
        val boundary=if (encounter.answered) end else centers.last()+.16f
        val wind=if(encounter.reward==18 && encounter.inWater(x) && encounter.power!=18)-.052f else 0f
        x = (x+(horizontalSpeed+wind)*dt+section.advance(dt,x,lift)).coerceIn(start,boundary)
        // 人物与浮台互斥：身体高度与浮台板身重叠时，横向不能再穿入，像墙一样挡住。
        if(encounter.power==10)bricks.filter{it.overlaps(x,radius,aspect) && it.bottom<lift+body && it.top>lift}.forEach(::breakBrick)
        val deckWall=encounter.terrain.decksAt(x).any { it.overlaps(x,radius) && lift<it.top && lift+body>it.bottom+.015f }
        val bank=encounter.inWater(x) && encounter.inWater(oldX) && encounter.surface(x)-lift in 0f.. .012f
        if(bank && velocity<=0f)lift=maxOf(lift,encounter.surface(x))
        if (!encounter.passGate(x,lift,radius) || encounter.surface(x)>lift+.002f || deckWall || bricks.any {
                it.overlaps(x,radius,aspect) && lift<it.top && lift+body>it.bottom+.00001f
            }) {
            wall=direction
            x = oldX
            horizontalSpeed = 0f
        }
        else wall=0
        stride += abs(x-oldX)*23f
        if (direction != 0 && now-savedAt>850) { save(); savedAt = now }
        scenery.drawPanorama(c,width,height,camera)
        val before = lift
        if (velocity != 0f || !grounded || encounter.power==17 && upHeld) {
            if(encounter.power!=4)flying=false
            if(encounter.power !in listOf(8,16))hovering=false
            if(flying && upHeld && airBudget>0){velocity=.52f;airBudget-=dt*.55f}
            if(flying && downHeld || statue>0f)velocity=-2.4f
            if(hovering && airBudget>0){velocity=.48f;airBudget-=dt}
            if(encounter.power==13 && wall!=0 && (upHeld || abs(desired)>.12f) && airBudget>0){velocity=.42f;airBudget-=dt*.65f}
            if(encounter.power==9 && encounter.inWater(x) && upHeld && lift<.04f)velocity=.4f
            if(encounter.power==17)velocity=when{upHeld->.68f;downHeld->-.68f;else->0f}
            if(encounter.power in listOf(5,14) && upHeld && velocity<0)velocity=maxOf(velocity,-.16f)
            lift = (lift + velocity*dt).coerceAtLeast(encounter.surface(x))
            if (velocity<0f) {
                if((flying && downHeld || statue>0f) && velocity< -1.2f){monsters.crush(x,lift,.13f);bricks.filter{it.overlaps(x,radius,aspect)&&before>=it.top && lift<=it.top}.forEach(::breakBrick)}
                val support=monsters.support(x) ?: if(encounter.iceTime>0 && encounter.inWater(x)).024f else -2f
                if(before>=support && lift<=support)lift=support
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
                    hovering=false;airBudget=0f
                    lift=ceiling-body
                    velocity=-.45f
                    bumpMark=.25f; bumpX=x; bumpY=ceiling
                    if (brick!=null && brick.bottom==ceiling) {
                        brick.recoil(facing)
                        if(encounter.power in listOf(0,1,10,15))breakBrick(brick)
                        app.gameAudio.play(R.raw.brick_knock)
                        save(); onBonus()
                    } else app.gameAudio.play(R.raw.toy_flutter)
                }
            }
            val gravity=when(encounter.power){17->0f;18->1.65f;10->2.4f;11->.7f;5->if(upHeld).15f else 1f;else->1f}
            velocity = if (grounded) 0f else velocity-3.7f*dt*gravity
        }
        // 变大前先确认头顶有净空：避免在低矮通道里长成大体型后被卡住。
        if(growthPending && grounded && bricks.none{it.overlaps(x,radius,aspect) && it.bottom in lift..lift+fullBody} &&
            encounter.terrain.decksAt(x).none{it.overlaps(x,radius) && it.bottom in lift..lift+fullBody}){growthPending=false;transform=.4f;immunity=.4f}
        if(lift< -.42f && encounter.chasm){
            if(statue<=0){
                val hearts=encounter.run.optInt("hearts",3)-1
                encounter.run.put("hearts",if(hearts>0)hearts else 3)
                encounter.run.put("trailPower",-1).put("powerSeconds",-1)
                app.gameAudio.play(R.raw.hazard_tone)
            }
            x=encounter.waterX-.15f;lift=encounter.surface(x);velocity=0f;immunity=.75f
            save();onBonus()
        }
        encounter.targetX=x;encounter.targetY=lift
        if(encounter.power==12){
            if(copies.isEmpty() && !encounter.run.optBoolean("lostCopy"))copies.add(Copy(x-.06f,lift))
            for(copy in copies){
                val next=(copy.x+direction*.15f*dt).coerceIn(start,end)
                if(encounter.surface(next)<=copy.feet+.002f && bricks.none{it.overlaps(next,radius,aspect) && it.bottom<copy.feet+body && it.top>copy.feet})copy.x=next
                val old=copy.feet
                copy.vy-=3.7f*dt
                copy.feet=maxOf(encounter.surface(copy.x),encounter.terrain.landing(copy.x,radius,old,old+copy.vy*dt))
                for(b in bricks)if(b.overlaps(copy.x,radius,aspect)){
                    if(copy.vy>0 && old+body<=b.bottom && copy.feet+body>=b.bottom){b.recoil(facing);copy.vy=0f;copy.feet=b.bottom-body}
                    if(old>=b.top && copy.feet<=b.top){copy.feet=b.top;copy.vy=0f}
                }
                if(copy.feet<=encounter.surface(copy.x))copy.vy=0f
                val gatePlate=abs(copy.x-plateX)<.027f
                if(gatePlate && direction==0)copy.x=plateX
            }
            for(i in copies.indices){
                val top=copies[i].feet+body
                if(abs(x-copies[i].x)<radius*1.8f && before>=top && lift<=top){lift=top;velocity=0f}
                for(j in i+1 until copies.size){
                    val upper=copies[j]
                    if(abs(upper.x-copies[i].x)<radius*1.8f && upper.vy<=0 && upper.feet in top-.035f..top){upper.feet=top;upper.vy=0f}
                }
            }
            if(!encounter.run.optBoolean(plateKey)){
                val nearLeft=abs(x-plateX)<.027f || copies.any{abs(it.x-plateX)<.027f}
                val nearRight=abs(x-plateX-.06f)<.027f || copies.any{abs(it.x-plateX-.06f)<.027f}
                if(nearLeft && nearRight){encounter.run.put(plateKey,true).put("interactionPoints",encounter.run.optInt("interactionPoints")+5);app.gameAudio.play(R.raw.toy_bell);save();onBonus()}
            }
            if(copies.removeAll{it.feet< -.42f || monsters.touchesCopy(it.x,it.feet)} && copies.isEmpty())encounter.run.put("lostCopy",true)
        }else copies.clear()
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
        for (brick in bricks) if(brick!==greenBrick || encounter.run.optBoolean(hiddenBrickKey))brick.draw(c,paint,camera,w,h,ground,dt)
        if(greenBrick!=null && !encounter.run.optBoolean(hiddenBrickKey)){
            paint.color=0xffffefb2.toInt();paint.textSize=h*.037f
            c.drawText("✧",(greenBrick.x-camera)*w,ground-greenBrick.bottom*h,paint)
        }
        if (bumpMark>0f) {
            // 撞击反馈：浮台底面碰到头顶时冒出短暂星光并逐帧淡出
            bumpMark-=dt
            paint.color=android.graphics.Color.WHITE
            paint.textSize=h*.05f
            paint.alpha=((bumpMark/.25f)*255).toInt().coerceIn(0,255)
            c.drawText("💫",(bumpX-camera)*w,ground-bumpY*h,paint)
            paint.alpha=255
        }
        val heroHeight=h*body
        if(encounter.recoverHat(x,lift)){app.gameAudio.play(R.raw.item_chime);save()}
        app.gameAudio.star(encounter.power==2)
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
        if(encounter.power==12){
            paint.color=if(encounter.run.optBoolean(plateKey))0xff5fb262.toInt() else 0xffce8042.toInt()
            for(at in listOf(plateX,plateX+.06f)){
                val y=ground-encounter.surface(at)*h
                c.drawRect((at-camera-.024f)*w,y-.012f*h,(at-camera+.024f)*w,y,paint)
            }
        }
        if(encounter.answered){
            when(monsters.frame(c,dt,camera,w,h,ground,x,lift,before,body,facing,encounter.power in listOf(2,10))){
                "bounce" -> velocity=1.1f
                "slow" -> slow=.8f
                "hurt" -> if(immunity<=0f && statue<=0f && !encounter.protected){
                    immunity=.75f
                    // 受伤结算：体型大于最小档先缩小一档（能力按原规则降级）；
                    // 已是最小档则直接损失一颗心，心数耗尽回到本站起点。
                    if(damageShrinks(effectiveBody)){
                        shrinkSteps++;encounter.run.put("shrinkSteps",shrinkSteps)
                        if(encounter.power>=0){
                            encounter.run.put("trailPower",if(encounter.power==1)0 else -1).put("powerSeconds",-1)
                        }
                    } else {
                        val mini=encounter.power==11
                        if(mini)encounter.run.remove("trailPower")
                        else if(encounter.power>=0){
                            encounter.run.put("trailPower",if(encounter.power==1)0 else -1).put("powerSeconds",-1)
                        }
                        val hearts=encounter.run.optInt("hearts",3)-1
                        encounter.run.put("hearts",if(hearts>0) hearts else 3)
                        if(hearts<=0 || mini){x=start;lift=encounter.surface(x);velocity=0f}
                    }
                    app.gameAudio.play(R.raw.hazard_tone);save();onBonus()
                }
            }
        }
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
                        lift=encounter.surface(x)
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
            c.translate((performerX-camera)*w, ground-encounter.surface(performerX)*h)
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
        if (encounter.updateDrop(dt,x,lift,heroHeight/h) || copies.any{encounter.updateDrop(0f,it.x,it.feet,body)}){
            val previousBody=body
            onPickup()
            // 领取站点奖励即恢复完整体型，给受伤掉档留一条回升路径。
            if(shrinkSteps>0){shrinkSteps=0;encounter.run.put("shrinkSteps",0)}
            if(encounter.reward==12){encounter.run.remove("lostCopy");if(copies.size<4)copies.add(Copy(x-.06f*(copies.size+1),lift))}
            if(fullBody>previousBody && encounter.power==10)bricks.filter{it.overlaps(x,radius,aspect) && it.bottom in lift..lift+fullBody}.forEach(::breakBrick)
            if(fullBody>previousBody){growthPending=true;transform=.4f;immunity=.4f}
        }
        // 无条件续帧:整屏重建后 hasWindowFocus 可能短暂为 false,加门会让动画循环死亡。
        postInvalidateOnAnimation()

    }
}

/** 受伤先掉档：体型仍大于最小档时返回 true（缩一档），已是最小档返回 false（直接损失一颗心）。 */
internal fun damageShrinks(size:Float)=size>HeroSize.minimum+.00001f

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
        encounter.claimPower()
        run.put("collected",true).put("interactionPoints",run.optInt("interactionPoints")+5)
        gameAudio.play(R.raw.item_chime)
        commit();updateStats()
        message("${encounter.powerNames[encounter.reward]} · ${encounter.powerHints[encounter.reward]}")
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
            val visibleCount=(0 until childCount).count{getChildAt(it).visibility!=View.GONE}
            val edge=dp(12)
            val baseWidth=(0 until childCount).filter{getChildAt(it).visibility!=View.GONE}.sumOf { getChildAt(it).tag as Int }
            val scale=minOf(requestedScale,(available-2*edge-gap*(visibleCount-1)).coerceAtLeast(1).toFloat()/baseWidth.coerceAtLeast(1))
            var left=edge
            var right=edge
            for (i in 0 until childCount) {
                val child=getChildAt(i)
                if(child.visibility==View.GONE)continue
                val lp=child.layoutParams as FrameLayout.LayoutParams
                val size=((child.tag as Int)*scale).toInt().coerceAtLeast(1)
                lp.width=size
                lp.height=size
                val horizontal=lp.gravity and Gravity.HORIZONTAL_GRAVITY_MASK
                if (horizontal==Gravity.LEFT) {
                    lp.leftMargin=left
                    left+=size+gap
                } else if (horizontal==Gravity.CENTER_HORIZONTAL){
                    // 居中键（缩小）交给 FrameLayout 自身的 gravity 摆放，不参与两侧堆叠。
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
        return GamePadButton(this).apply {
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
    fun heldButton(button:Button,held:(Boolean)->Unit){
        button.setOnTouchListener { view,event ->
            when(event.actionMasked){
                MotionEvent.ACTION_DOWN->{held(true);view.performClick()}
                MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->held(false)
            }
            true
        }
    }
    heldButton(control("↑","跳跃或向上",Gravity.BOTTOM or Gravity.RIGHT,78) { runner.jump() }){runner.upHeld=it}
    // ↓ 仅对四种能力有意义：披风俯冲、狸猫石像、大象吸水、飞行帽下降；未持有或丢失能力时隐藏按钮。
    fun downUseful(power:Int)=power in listOf(4,5,15,17)
    val downButton=if(feedback) control("↓","俯冲、吸水或石像",Gravity.BOTTOM or Gravity.RIGHT,58){runner.down()} else null
    downButton?.let{heldButton(it){held->runner.downHeld=held}}
    downButton?.visibility=if(downUseful(encounter.power))View.VISIBLE else View.GONE
    val nearHat=if(feedback)control("近","向近处飞行",Gravity.BOTTOM or Gravity.RIGHT,44){} else null
    val farHat=if(feedback)control("远","向远处飞行",Gravity.BOTTOM or Gravity.RIGHT,44){} else null
    val rollHat=if(feedback)control("⟳","飞行翻滚",Gravity.BOTTOM or Gravity.RIGHT,44){runner.bankHat()} else null
    nearHat?.let{heldButton(it){held->runner.depthControl(if(held)1 else 0)}}
    farHat?.let{heldButton(it){held->runner.depthControl(if(held)-1 else 0)}}
    // 底部按钮栏正中的缩小键：轻点一次人物降一档体型，已在最小档则保持。
    control("缩小","人物缩小一档",Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,56){runner.shrink()}
    var touchX=0f;var touchY=0f
    runner.heroLayer.setOnTouchListener{v,event->
        if(!runner.flightHat())false else {
            if(event.actionMasked==MotionEvent.ACTION_MOVE)runner.rotateHat((event.x-touchX)/v.width,(event.y-touchY)/v.height)
            touchX=event.x;touchY=event.y;true
        }
    }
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
        val hatVisibility=if(runner.flightHat())View.VISIBLE else View.GONE
        nearHat?.visibility=hatVisibility;farHat?.visibility=hatVisibility;rollHat?.visibility=hatVisibility
        // 能力会中途拾取、到期或受伤丢失，↓ 的显示与否随每帧能力状态同步。
        downButton?.visibility=if(downUseful(encounter.power))View.VISIBLE else View.GONE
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
            feedback -> runner.abilityCaption()
            near==null -> "✦"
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
        val follow=trailTutor(world,run,scenery.ground,runner::speaker,commit,runner.cast)
        val scroll=runner.scrollObjects
        runner.scrollObjects={ camera -> scroll(camera);follow(camera,runner.playerX,runner.playerFeet) }
    }
    setContentView(world)

}
