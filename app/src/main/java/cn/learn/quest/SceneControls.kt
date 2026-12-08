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
}

internal fun Main.sceneButton(world:FrameLayout, controls:FrameLayout, caption: String, description: String, gravity: Int, size: Int, click: () -> Unit): Button {
        val requestedScale=controlPercent/100f
        val pauseSize=(dp(48)*requestedScale).toInt()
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
