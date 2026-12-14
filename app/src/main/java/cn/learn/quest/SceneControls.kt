package cn.learn.quest

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*

internal fun Main.sceneControls(): FrameLayout {
    val requestedScale=controlPercent/100f
    return object:FrameLayout(this) {
        override fun onMeasure(widthSpec:Int,heightSpec:Int) {
            val available=View.MeasureSpec.getSize(widthSpec)
            val visible=(0 until childCount).map(::getChildAt).filter{it.visibility!=View.GONE}
            val edge=dp(8)
            val minimum=dp(48)
            val gap=dp(4)
            val capacity=((available-2*edge+gap)/(minimum+gap)).coerceAtLeast(1)
            var bottom=dp(9)
            for(row in visible.chunked(capacity)){
                val room=available-2*edge-gap*(row.size-1)
                fun size(child:View,scale:Float)=((child.tag as Int)*scale).toInt().coerceAtLeast(minimum)
                var scale=requestedScale
                while(scale>0f && row.sumOf{size(it,scale)}>room)scale-=.02f
                var left=edge
                var right=edge
                var center:FrameLayout.LayoutParams?=null
                for(child in row){
                    val lp=child.layoutParams as FrameLayout.LayoutParams
                    lp.width=size(child,scale)
                    lp.height=lp.width
                    lp.bottomMargin=bottom
                    lp.leftMargin=0
                    lp.rightMargin=0
                    when(lp.gravity and Gravity.HORIZONTAL_GRAVITY_MASK){
                        Gravity.LEFT->{lp.leftMargin=left;left+=lp.width+gap}
                        Gravity.CENTER_HORIZONTAL->center=lp
                        else->{lp.rightMargin=right;right+=lp.width+gap}
                    }
                }
                center?.let{
                    val origin=(available-it.width)/2
                    val offset=origin.coerceIn(left,maxOf(left,available-right-it.width))-origin
                    it.leftMargin=maxOf(0,offset)
                    it.rightMargin=maxOf(0,-offset)
                }
                bottom+=row.maxOf{size(it,scale)}+gap
            }
            super.onMeasure(widthSpec,heightSpec)
        }
    }
}

internal fun Main.sceneButton(world:FrameLayout, controls:FrameLayout, caption: String, description: String, gravity: Int, size: Int, click: () -> Unit): Button {
        val requestedScale=controlPercent/100f
        val pauseSize=(dp(48)*requestedScale).toInt().coerceAtLeast(dp(48))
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
            val vibration=data.getBoolean("haptic",true)
            setOnClickListener { if(vibration)performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);click() }
            setSingleLine()
            setAutoSizeTextTypeUniformWithConfiguration(10,(size*.33f*requestedScale).toInt(),1,android.util.TypedValue.COMPLEX_UNIT_SP)
            tag=dp(size)
            if ((gravity and Gravity.VERTICAL_GRAVITY_MASK)==Gravity.BOTTOM) {
                val mirrored=if(data.getBoolean("leftHand",false))when(gravity and Gravity.HORIZONTAL_GRAVITY_MASK){
                    Gravity.LEFT->Gravity.BOTTOM or Gravity.RIGHT
                    Gravity.RIGHT->Gravity.BOTTOM or Gravity.LEFT
                    else->gravity
                }else gravity
                controls.addView(this,FrameLayout.LayoutParams(dp(size),dp(size),mirrored).apply { bottomMargin=dp(9) })
            } else {
                world.addView(this,FrameLayout.LayoutParams(pauseSize,pauseSize,gravity).apply {
                    rightMargin=dp(12); topMargin=dp(8)
                })
            }
        }
    }
