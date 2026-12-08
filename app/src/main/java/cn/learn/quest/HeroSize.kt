package cn.learn.quest

import kotlin.math.pow

/** 四档身高占游戏区域高度的比例，相邻档位按相同比例增长。 */
internal object HeroSize {
    private val heights=FloatArray(4) { index -> .10f * 2.5.pow(index / 3.0).toFloat() }
    val minimum get()=heights.first()
    val normal get()=heights[1]

    /** 地面通道必须预留的净高：容纳最高的步行体态（初始火焰花等）再留余量。
     *  巨型蘑菇靠撞碎砖块与翻越浮台通行，不占用地面通道。 */
    val corridor get()=heights[2]+.005f

    fun target(power:Int,legacyTier:Int):Float {
        val tier=legacyTier.coerceIn(0,2)
        return when(power){
            11->minimum
            10->heights.last()
            0,1,15->heights[(2+tier).coerceAtMost(3)]
            else->heights[1+tier]
        }
    }

    // 起跳高度以脚底为基准，最小档也能从侧面跃上第二层浮台。
    private val jumpRises=floatArrayOf(.30f,11f/30f,13f/30f,.50f)
    fun jumpRise(height:Float)=jumpRises[heights.indexOfLast { it <= height+.00001f }.coerceAtLeast(0)]

    fun effective(power:Int, tier:Int, shrinkSteps:Int):Float {
        var height=target(power,tier)
        repeat(shrinkSteps.coerceIn(0,heights.lastIndex)){height=stepDown(height)}
        return height
    }

    /** 在四档身高中下降一档，已在最小档则保持不变。 */
    fun stepDown(h:Float):Float {
        val i=heights.indexOfFirst{it>=h-.00001f}
        return if(i<=0)heights.first() else heights[i-1]
    }
}
