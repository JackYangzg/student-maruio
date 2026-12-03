package cn.learn.quest

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** An original island trail. Its checkpoints track the persisted question index. */
class Trail(context: Context, private val position: Int, private val stops: Int) : View(context) {
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawColor(0xffe2f5f2.toInt())
        ink.color = 0xffffd476.toInt()
        canvas.drawCircle(w*.83f,h*.28f,h*.13f,ink)
        ink.color = 0xff95c9b2.toInt()
        val hills = Path().apply {
            moveTo(0f,h*.8f)
            quadTo(w*.18f,-h*.2f,w*.4f,h*.67f)
            quadTo(w*.66f,-h*.16f,w,h*.74f)
            lineTo(w,h);lineTo(0f,h);close()
        }
        canvas.drawPath(hills,ink)
        val y = h*.78f
        ink.color = 0xff346c5d.toInt()
        ink.strokeWidth = h*.045f
        canvas.drawLine(w*.09f,y,w*.91f,y,ink)
        for (i in 0 until stops) {
            val x = w*(.09f+.82f*i/(stops-1).coerceAtLeast(1))
            ink.color = if (i <= position) 0xffffcb52.toInt() else 0xffe6efdc.toInt()
            canvas.drawCircle(x,y,h*.065f,ink)
            if (i == position) {
                ink.color = 0xff1b5965.toInt()
                canvas.drawRoundRect(x-h*.065f,y-h*.32f,x+h*.065f,y-h*.08f,h*.04f,h*.04f,ink)
                ink.color = 0xfff4a86a.toInt()
                canvas.drawCircle(x,y-h*.34f,h*.075f,ink)
            }
        }
    }
}
