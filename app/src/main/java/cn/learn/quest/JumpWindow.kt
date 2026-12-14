package cn.learn.quest

internal class JumpWindow {
    private var grace=-1f
    private var queued=-1f
    fun tick(dt:Float){grace-=dt;queued-=dt}
    fun walkOff(){grace=.120f}
    fun request(ground:Boolean):Boolean {
        if(ground || grace>=0f){clear();return true}
        queued=.150f
        return false
    }
    fun land():Boolean {
        val jump=queued>=0f
        clear()
        return jump
    }
    fun clear(){grace=-1f;queued=-1f}
}
