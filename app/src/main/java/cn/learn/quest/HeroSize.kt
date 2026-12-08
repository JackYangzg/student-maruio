package cn.learn.quest

/** Heights are fractions of the playfield. Keep the ordinary hero and legacy growth sizes as anchors. */
internal object HeroSize {
    private val heights=floatArrayOf(.0185f,.037f,.060f,.0925f,.13875f,.17f,.185f,.2775f,.37f,.555f)
    val minimum get()=heights.first()
    val normal get()=heights[3]

    /** 地面通道必须预留的净高：容纳最高的步行体态（火焰花等 .17）再留余量。
     *  巨型蘑菇(.555)靠撞碎砖块与翻越浮台通行，不占用地面通道。 */
    val corridor get()=heights[5]+.005f

    fun target(power:Int,legacyTier:Int):Float {
        val tier=legacyTier.coerceIn(0,2)
        return when(power){
            11->minimum
            10->heights.last()
            0,1,15->heights[intArrayOf(5,7,8)[tier]]
            else->heights[intArrayOf(3,4,6)[tier]]
        }
    }

    /** 在十档身高中下降一档，已在最小档则保持不变。 */
    fun stepDown(h:Float):Float {
        val i=heights.indexOfFirst{it>=h-.00001f}
        return if(i<=0)heights.first() else heights[i-1]
    }
}
