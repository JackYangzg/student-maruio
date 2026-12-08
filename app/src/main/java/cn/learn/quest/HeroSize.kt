package cn.learn.quest

/** Heights are fractions of the playfield. Keep the ordinary hero and legacy growth sizes as anchors. */
internal object HeroSize {
    private val heights=floatArrayOf(.0185f,.037f,.060f,.0925f,.13875f,.17f,.185f,.2775f,.37f,.555f)
    val minimum get()=heights.first()
    val normal get()=heights[3]

    fun target(power:Int,legacyTier:Int):Float {
        val tier=legacyTier.coerceIn(0,2)
        return when(power){
            11->minimum
            10->heights.last()
            0,1,15->heights[intArrayOf(5,7,8)[tier]]
            else->heights[intArrayOf(3,4,6)[tier]]
        }
    }

    fun fit(target:Float,clearance:Float):Float {
        val limit=minOf(target,clearance)
        for(i in heights.indices.reversed())if(heights[i]<=limit)return heights[i]
        return minimum
    }
}
