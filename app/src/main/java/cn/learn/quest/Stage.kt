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
private class Runner(private val app: Main, private val choices: Int, private val groundLine: Float, private val onHit: (Int) -> Unit) : View(app) {
    val halfWidths = FloatArray(choices)
    var direction = 0
    private var x = .10f
    private var lift = 0f
    private var velocity = 0f
    private var last = 0L
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val hero = (app.getDrawable(R.drawable.explorer) as android.graphics.drawable.BitmapDrawable).bitmap
    private val bounds = RectF()
    private var facing = 1
    private var resolved = false
    fun step(sign: Int) {
        facing = sign
        val centers = (0 until choices).map { (it+.5f)/choices }
        val next = if (sign > 0) centers.firstOrNull { it > x+.01f } else centers.lastOrNull { it < x-.01f }
        x = next ?: x
        invalidate()
    }
    fun jump() {
        if (lift == 0f && !resolved) { velocity = 1.48f; postInvalidateOnAnimation() }
    }
    fun move(sign: Int) { if (sign != 0) facing = sign; direction = sign; postInvalidateOnAnimation() }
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
        val ground = h*groundLine
        val heroHeight = h*.205f
        val top = ground-lift*h-heroHeight
        val xx = x*w
        val halfWidth = heroHeight*hero.width/hero.height*.5f
        paint.color = 0x502e301b
        c.drawOval(xx-halfWidth*.65f,ground-h*.009f,xx+halfWidth*.65f,ground+h*.01f,paint)
        paint.color = android.graphics.Color.WHITE
        bounds.set(xx-halfWidth,top,xx+halfWidth,top+heroHeight)
        c.save()
        c.scale(facing.toFloat(),1f,xx,ground-lift*h)
        if (direction != 0 && lift == 0f) c.rotate((kotlin.math.sin(now/53.0)*3).toFloat(),xx,ground)
        c.drawBitmap(hero,null,bounds,paint)
        c.restore()
        val underside = h*.49f
        if (!resolved && before<lift && top<=underside && ground-before*h-heroHeight>=underside) {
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
    val world = FrameLayout(this)
    val scenery = Trail(this,0,seed)
    world.addView(scenery,-1,-1)
    val runner = Runner(this,options.size.coerceAtLeast(1),scenery.ground) { i -> if (!feedback) select(options[i]) }
    world.addView(runner,-1,-1)
    if (!feedback) {
        options.forEachIndexed { i,answer ->
            val sign = TextView(this).apply {
                text = answer; gravity = Gravity.CENTER
                setTextColor(0xff423140.toInt()); setTypeface(Typeface.DEFAULT_BOLD)
                setAutoSizeTextTypeUniformWithConfiguration(10,20,1,android.util.TypedValue.COMPLEX_UNIT_SP)
                setPadding(dp(12),dp(3),dp(12),0)
                background = getDrawable(R.drawable.ingot)
            }
            world.addView(sign)
            world.addOnLayoutChangeListener { _,l,t,r,b,_,_,_,_ ->
                val cell = (r-l)/options.size
                val textWidth = android.text.TextPaint().apply { textSize = dp(19).toFloat() }.measureText(answer)
                val bw = min((cell*.86f).toInt(),(textWidth+dp(38)).toInt().coerceAtLeast(dp(110)))
                runner.halfWidths[i] = bw/(2f*(r-l))
                val bh = min(((b-t)*.27f).toInt(),dp(78))
                if (sign.layoutParams.width != bw || sign.layoutParams.height != bh)
                    sign.layoutParams = FrameLayout.LayoutParams(bw,bh)
                sign.translationX = cell*(i+.5f)-bw/2f
                sign.translationY = (b-t)*.49f-bh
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
        setMargins(dp(12),dp(8),dp(74),0)
    })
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
    control(if(feedback) "➜" else "↑",if(feedback) "前往下一站" else "跳跃",Gravity.BOTTOM or Gravity.RIGHT,16,68) {
        if (feedback) advance() else runner.jump()
    }
    control("Ⅱ","暂停",Gravity.TOP or Gravity.RIGHT,12,48) { pauseGame() }
    setContentView(world)

}
