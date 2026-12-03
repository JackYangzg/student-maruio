package cn.learn.quest

import android.graphics.Canvas
import android.graphics.Paint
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
private class Runner(private val app: Main, private val choices: Int, private val onHit: (Int) -> Unit) : View(app) {
    val halfWidths = FloatArray(choices)
    var direction = 0
    private var x = .10f
    private var lift = 0f
    private var velocity = 0f
    private var last = 0L
    private val paint = Paint()
    private var resolved = false
    fun step(sign: Int) {
        val centers = (0 until choices).map { (it+.5f)/choices }
        val next = if (sign > 0) centers.firstOrNull { it > x+.01f } else centers.lastOrNull { it < x-.01f }
        x = next ?: x
        invalidate()
    }
    fun jump() {
        if (lift == 0f && !resolved) { velocity = 1.48f; postInvalidateOnAnimation() }
    }
    fun move(sign: Int) { direction = sign; postInvalidateOnAnimation() }
    override fun onWindowFocusChanged(focused: Boolean) {
        super.onWindowFocusChanged(focused)
        if (!focused) { direction = 0; last = 0 }
    }
    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = min((now-last)/1000f,.035f)
        last = now
        x = (x + direction*.49f*dt).coerceIn(.025f,.975f)
        val before = lift
        if (velocity != 0f || lift > 0f) {
            lift = (lift + velocity*dt).coerceAtLeast(0f)
            velocity = if (lift == 0f) 0f else velocity-3.7f*dt
        }
        val h = height.toFloat()
        val w = width.toFloat()
        val pixel = (h*.016f).coerceAtLeast(1f)
        val ground = h*.86f
        val top = ground-lift*h-10*pixel
        fun tile(x: Float,y: Float,width: Float,height: Float,color: Int) {
            paint.color = color or 0xff000000.toInt()
            c.drawRect(x,y,x+width,y+height,paint)
        }
        tile(0f,ground,w,h-ground,0xab6647)
        tile(0f,ground,w,2*pixel,0xb8e365)
        tile(0f,ground+2*pixel,w,pixel,0x478853)
        for (i in 0..(w/(10*pixel)).toInt()) tile(i*10*pixel,ground+4*pixel,pixel,3*pixel,0x814a42)
        val xx = x*w
        val sprite = listOf("  cccc  "," cttttc ","cttttttc"," cffefc ","  ffffc "," brrrbb "," brrrff ","  nnnn  ","  nn nn "," dd  dd ")
        for ((j,row) in sprite.withIndex()) for ((i,ch) in row.withIndex()) {
            val color = when(ch) { 'c','d','e' -> 0x343449; 't' -> 0x21b6ae; 'f' -> 0xffce91
                'r' -> 0xe76e42; 'b' -> 0xf5af43; 'n' -> 0x42528a; else -> continue }
            tile(xx+(i-4)*pixel,top+j*pixel,pixel+.5f,pixel+.5f,color)
        }
        val underside = h*.49f
        if (!resolved && before<lift && top<=underside && ground-before*h-10*pixel>=underside) {
            val index = (x*choices).toInt().coerceIn(0,choices-1)
            if (abs(x-(index+.5f)/choices) <= halfWidths[index]) {
                resolved = true
                post { if (isAttachedToWindow) onHit(index) }
            }
        }
        if (hasWindowFocus() && (direction != 0 || velocity != 0f || lift > 0f)) postInvalidateOnAnimation()
    }
}

private fun face(color: Int, border: Int, app: Main) = GradientDrawable().apply {
    setColor(color); setStroke(app.dp(2),border); cornerRadius = app.dp(4).toFloat()
}

fun Main.stage(title: String, prompt: String, options: List<String>, seed: Int,
               feedback: Boolean, select: (String) -> Unit, advance: () -> Unit) {
    val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xff183c48.toInt()) }
    layout.addView(TextView(this).apply {
        text = "$title　$prompt"; textSize = 18f; setTextColor(0xfffff2ce.toInt())
        setPadding(dp(12),dp(4),dp(12),dp(4))
    })
    val world = FrameLayout(this)
    layout.addView(world,LinearLayout.LayoutParams(-1,0,1f))
    world.addView(Trail(this,-1,0,seed),-1,-1)
    val runner = Runner(this,options.size.coerceAtLeast(1)) { i -> if (!feedback) select(options[i]) }
    world.addView(runner,-1,-1)
    if (!feedback) {
        options.forEachIndexed { i,answer ->
            val sign = TextView(this).apply {
                text = answer; gravity = Gravity.CENTER
                setTextColor(0xff423140.toInt()); setTypeface(Typeface.DEFAULT_BOLD)
                setAutoSizeTextTypeUniformWithConfiguration(10,20,1,android.util.TypedValue.COMPLEX_UNIT_SP)
                setPadding(dp(4),0,dp(4),0)
                background = PrizeBlock()
            }
            world.addView(sign)
            world.addOnLayoutChangeListener { _,l,t,r,b,_,_,_,_ ->
                val cell = (r-l)/options.size
                val textWidth = android.text.TextPaint().apply { textSize = dp(19).toFloat() }.measureText(answer)
                val bw = min((cell*.86f).toInt(),(textWidth+dp(24)).toInt().coerceAtLeast(dp(75)))
                runner.halfWidths[i] = bw/(2f*(r-l))
                val bh = min(((b-t)*.34f).toInt(),dp(70))
                if (sign.layoutParams.width != bw || sign.layoutParams.height != bh)
                    sign.layoutParams = FrameLayout.LayoutParams(bw,bh)
                sign.translationX = cell*(i+.5f)-bw/2f
                sign.translationY = (b-t)*.49f-bh
            }
        }
    }
    val pad = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8),0,dp(8),0) }
    layout.addView(pad,-1,dp(54))
    fun control(caption: String, description: String, click: () -> Unit): Button {
        return Button(this).apply {
            text = caption; contentDescription = description
            setTextColor(0xfffff3cf.toInt()); setTypeface(Typeface.DEFAULT_BOLD)
            val accent = if (description in listOf("跳跃","前往下一站")) 0xffa5492d.toInt() else 0xff306774.toInt()
            background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x6689ddd2),face(accent,0xff102f39.toInt(),this@stage),null)
            setOnClickListener { click() }
            pad.addView(this,LinearLayout.LayoutParams(0,-1,1f).apply { setMargins(dp(3),dp(3),dp(3),dp(3)) })
        }
    }
    for (sign in listOf(-1,1)) {
        val btn = control(if (sign<0) "◀" else "▶",if(sign<0) "向左移动" else "向右移动") { runner.step(sign) }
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
    pad.addView(View(this),LinearLayout.LayoutParams(0,1,.8f))
    control(if(feedback) "前进 ▶" else "跳跃 ↑",if(feedback) "前往下一站" else "跳跃") {
        if (feedback) advance() else runner.jump()
    }
    control("Ⅱ","暂停") { pauseGame() }
    setContentView(layout)
}

private class PrizeBlock : android.graphics.drawable.Drawable() {
    private val ink = Paint()
    override fun draw(c: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        val u = (h/18f).coerceAtLeast(1f)
        fun fill(x: Float,y: Float,r: Float,b: Float,color: Int) {
            ink.color = color or 0xff000000.toInt()
            c.drawRect(x,y,r,b,ink)
        }
        fill(0f,0f,w,h,0x804726)
        fill(u,u,w-u,h-u,0xffd263)
        fill(u,u,w-u,2*u,0xffefad)
        fill(u,h-3*u,w-u,h-u,0xdb8938)
        for (x in listOf(2*u,w-3*u)) for (y in listOf(3*u,h-5*u))
            fill(x,y,x+u,y+u,0xb66c31)
    }
    override fun setAlpha(alpha: Int) { ink.alpha = alpha }
    override fun setColorFilter(filter: android.graphics.ColorFilter?) { ink.colorFilter = filter }
    @Deprecated("Android platform API")
    override fun getOpacity() = android.graphics.PixelFormat.OPAQUE
}
