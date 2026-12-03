package cn.learn.quest

import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random
import org.json.JSONObject

internal class Playthings(private val run: JSONObject) {
    private val station = run.optInt("index")
    private val random = Random(run.getInt("layoutSeed") xor station)
    private val location = station*Terraces.LENGTH+1.69f+random.nextFloat()*.16f
    private val raised = random.nextBoolean()
    private val active = station in listOf(2,4,6) && station < run.getJSONArray("items").length()-1
    private val theme = Math.floorMod(run.optInt("theme"),12)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private var remaining = 0f

    fun draw(c: Canvas,dt: Float,x: Float,lift: Float,camera: Float,w: Float,h: Float,ground: Float,sound: (Int)->Unit) {
        if (!active || location-camera !in -.1f..1.1f) return
        val key = "toy$station"
        val reachable = !raised || lift>.09f
        if (!run.optBoolean(key) && abs(x-location)<.065f && reachable) {
            run.put(key,true)
            remaining = 1.6f
            sound(if (raised) R.raw.toy_bell else R.raw.toy_flutter)
        }
        remaining = (remaining-dt).coerceAtLeast(0f)
        val px = (location-camera)*w
        val py = ground-if (raised) h*.18f else 0f
        ink.textSize = h*.093f
        ink.alpha = if (run.optBoolean(key)) 165 else 255
        c.drawText(objects[theme],px,py,ink)
        if (remaining<=0f) return
        val elapsed = 1.6f-remaining
        ink.alpha = (remaining/1.6f*255).toInt()
        ink.textSize = h*.05f
        for (i in -1..1) {
            c.drawText(effects[theme],px+i*elapsed*h*.075f,py-h*(.09f+elapsed*.1f+.015f*sin(i+elapsed*5)),ink)
        }
    }

    companion object {
        private val objects = listOf("🌀","🔔","🍃","🐚","🌲","🌷","🪨","☁️","🌳","🦪","🔔","💎")
        private val effects = listOf("🍃","🐟","🐦","💧","🐿️","✨","🎵","☁️","🍎","🫧","🎶","✨")
    }
}
