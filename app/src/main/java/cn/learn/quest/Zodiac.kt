package cn.learn.quest

import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.sin

internal data class Animal(val name:String,val icon:String)
internal val zodiac = "鼠牛虎兔龙蛇马羊猴鸡狗猪".mapIndexed { i,name ->
    Animal(name.toString(),listOf("🐭","🐮","🐯","🐰","🐲","🐍","🐴","🐑","🐵","🐔","🐶","🐷")[i])
}.associateBy { it.name }

/** Coordinates are relative to the hero's feet, in units of screen height. */
internal fun Animal.animate(c:Canvas, paint:Paint, progress:Float) {
    val t=progress.coerceIn(0f,1f)
    val wave=sin(t*6.2832f)
    val hop=abs(sin(t*9.425f))
    fun stamp(symbol:String,x:Float,y:Float,size:Float,angle:Float=0f) {
        c.save()
        c.translate(x,-y)
        c.rotate(angle)
        paint.textSize=size
        c.drawText(symbol,0f,0f,paint)
        c.restore()
    }
    fun pet(x:Float,y:Float=0f,angle:Float=0f)=stamp(icon,x,y,.14f,angle)
    when(name) {
        "鼠" -> { stamp("🌾",.44f,0f,.10f); pet(.08f+.34f*t,.015f*hop,8f*wave) }
        "牛" -> { for(i in 0..3) if(t>i*.24f) stamp("🌱",.08f+i*.08f,0f,.06f); pet(.1f+.36f*t,.01f*hop) }
        "虎" -> { pet(.12f,.018f*hop); stamp("📣",.24f+.18f*(t*3%1),.08f,.035f+.07f*(t*3%1)) }
        "兔" -> { for(i in 1..3) stamp("🪨",.08f+i*.11f,0f,.06f); pet(.08f+.33f*t,.035f+.14f*hop) }
        "龙" -> { pet(.12f+.15f*t,.13f+.035f*wave); stamp("☁️",.35f,.22f,.13f)
            for(i in 0..4) stamp("💧",.30f+i*.032f,.21f-.20f*((t*3+i*.23f)%1),.037f) }
        "蛇" -> { stamp("🌿",.29f,0f,.17f); pet(.1f+.34f*t,.035f*hop,18f*wave) }
        "马" -> { stamp("🏁",.45f,0f,.12f); pet(.08f+.38f*t*t,.04f*hop,-8f*hop) }
        "羊" -> { pet(.16f); stamp("✂️",.23f,.07f+.04f*wave,.08f,20f*wave)
            stamp("🧶",.25f+.12f*t,0f,.035f+.05f*t,270f*t) }
        "猴" -> { pet(.15f,.015f*hop); stamp("✉️",.26f,.10f+.025f*wave,.095f,8f*wave) }
        "鸡" -> { stamp("☀️",.39f,.04f+.16f*t,.09f); pet(.15f,.025f*hop); stamp("🎵",.22f+.12f*t,.10f+.10f*t,.06f) }
        "狗" -> { val distance=1f-abs(2*t-1); pet(.10f+.32f*distance,.035f*hop)
            stamp("🥏",.14f+.32f*distance,.08f+if(t<.5f) .14f*abs(wave) else .03f*hop,.06f,360*t) }
        "猪" -> { pet(.16f,.012f*hop); stamp("🥣",.30f,0f,.10f)
            if(t<.65f) stamp("🍎",.29f,.22f-.25f*t,.07f) else stamp("💕",.20f,.12f+.14f*(t-.65f),.06f) }
    }
}
