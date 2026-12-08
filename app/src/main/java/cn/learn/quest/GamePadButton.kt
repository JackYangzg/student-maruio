package cn.learn.quest

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.widget.Button

/** Also gives feedback to held controls whose touch listeners consume the event. */
internal class GamePadButton(context:Context):Button(context){
    private val density=resources.displayMetrics.density
    private val highlight=GradientDrawable().apply{
        cornerRadius=18*density
        setColor(Color.argb(100,255,205,72))
        setStroke((2*density).toInt(),Color.WHITE)
    }
    private fun pressVisual(down:Boolean){
        foreground=if(down)highlight else null
        scaleX=if(down).92f else 1f
        scaleY=scaleX
        translationY=if(down)3*density else 0f
        isPressed=down
    }
    override fun dispatchTouchEvent(event:MotionEvent):Boolean{
        if(event.actionMasked==MotionEvent.ACTION_DOWN)pressVisual(true)
        // Button checks its pressed state on ACTION_UP before it dispatches the click.
        val handled=super.dispatchTouchEvent(event)
        if(event.actionMasked==MotionEvent.ACTION_UP || event.actionMasked==MotionEvent.ACTION_CANCEL)pressVisual(false)
        return handled
    }
    override fun onWindowFocusChanged(hasWindowFocus:Boolean){super.onWindowFocusChanged(hasWindowFocus);if(!hasWindowFocus)pressVisual(false)}
}
