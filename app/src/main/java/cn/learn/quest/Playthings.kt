package cn.learn.quest

import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.*

/** Purely local scenery; this component has no access to the learner or run data. */
internal class Playthings(station: Int) {
    private val base = station * Terraces.LENGTH
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    private var insideWheel = false
    private var insideLantern = false
    private var spin = 0f
    private var glow = 0f
    private var angle = 0f

    fun draw(c: Canvas,dt: Float,x: Float,lift: Float,camera: Float,w: Float,h: Float,ground: Float,sound: (Int)->Unit) {
        val wheel = base+.39f
        val lantern = base+.63f
        val touchWheel = abs(x-wheel)<.045f && lift<.11f
        val touchLantern = abs(x-lantern)<.06f && lift in .13f.. .33f
        if (touchWheel && !insideWheel) { spin=2.8f; sound(R.raw.toy_flutter) }
        if (touchLantern && !insideLantern) { glow=2f; sound(R.raw.toy_bell) }
        insideWheel=touchWheel; insideLantern=touchLantern
        spin=max(0f,spin-dt); glow=max(0f,glow-dt)
        angle=(angle+dt*(12+spin*200))%360
        val wx=(wheel-camera)*w
        val wy=ground-h*.10f
        ink.color=0xff825631.toInt(); c.drawRect(wx-h*.003f,wy,wx+h*.003f,ground,ink)
        c.save(); c.rotate(angle,wx,wy)
        for(color in colors) {
            ink.color=color
            c.drawOval(wx,wy-h*.036f,wx+h*.018f,wy,ink)
            c.rotate(90f,wx,wy)
        }
        c.restore()
        val lx=(lantern-camera)*w;val ly=ground-h*.23f
        ink.color=0xffebbb61.toInt();c.drawRoundRect(lx-h*.02f,ly-h*.026f,lx+h*.02f,ly+h*.026f,h*.01f,h*.01f,ink)
        ink.color=0xff71563c.toInt();c.drawRect(lx-h*.018f,ly-h*.03f,lx+h*.018f,ly-h*.022f,ink)
        if(glow>0) for(i in 0 until 9) {
            val t=(2-glow); val phase=i*2.4f+t*2
            ink.color=0xffffe990.toInt();ink.alpha=(glow*112).toInt()
            c.drawCircle(lx+cos(phase)*t*h*.065f,ly-t*h*.10f+sin(phase)*t*h*.04f,h*.004f,ink)
        }
    }
    companion object { private val colors=intArrayOf(0xffff8477.toInt(),0xffffcc52.toInt(),0xff46bcae.toInt(),0xff75bbee.toInt()) }
}
