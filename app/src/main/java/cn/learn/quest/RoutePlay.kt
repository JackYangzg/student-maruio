package cn.learn.quest

import android.graphics.Canvas
import android.graphics.Paint
import org.json.JSONObject
import kotlin.math.*
import kotlin.random.Random

/** World-space encounters. Each station owns its saved phase and claimed reward. */
internal class RoutePlay private constructor(private val run:JSONObject, private val terrain:Terraces,
    private val kind:String, private val anchor:Float, key:String) {
    companion object {
        private val landingKinds=setOf("drum","beast","seesaw","portal","flight")
        private val bumpKinds=setOf("brick","bells","story","egg","apple")
        // 踩踏与顶碰都依赖完整的跳跃空间：低浮台会接住下落、底面也会挡住上跳，必须刷在开阔地面。
        private val clearKinds=landingKinds+bumpKinds
        private val attackerKinds=listOf("wolf","boar","bat")
        private val rewardKinds=setOf("brick","beast","bells","firefly","apple","seesaw","drum","wheel","bubbles")

        /** 低浮台会在下落时接住角色、其底面也会挡住上跳：需要跳跃互动的道具必须避开浮台正下方。 */
        private fun openForLanding(x:Float,terrain:Terraces):Boolean =
            terrain.decksAt(x).none { it.top<.30f && x+.07f>it.left && x-.07f<it.right }

        /** 在站点可走范围内为道具找一个空位；需要跳跃互动的还必须避开浮台正下方。 */
        private fun spot(x:Float,base:Float,occupied:List<Float>,needsOpenGround:Boolean,terrain:Terraces):Float {
            // 间距三级递降：先与其它道具保持 .26，退而求其次 .13（不重叠触发窗口），最后只求合法落位。
            fun free(pos:Float,gap:Float)= pos>=base+1.42f && pos<=base+2.9f &&
                occupied.all { abs(it-pos)>=gap } &&
                (!needsOpenGround || openForLanding(pos,terrain))
            for (gap in listOf(.26f,.13f,.001f)) {
                if(free(x,gap)) return x
                for(n in 1..80) {
                    val right=x+n*.02f
                    if(free(right,gap)) return right
                    val left=x-n*.02f
                    if(free(left,gap)) return left
                }
            }
            return x
        }

        fun forStation(run:JSONObject,terrain:Terraces):List<RoutePlay> {
            val station=run.getInt("index")
            val base=station*Terraces.LENGTH
            val count=run.getJSONArray("items").length()
            val rng=Random(run.getInt("layoutSeed"))
            val special=run.optString("special","flight").let { if (it=="flight" && count==1) "story" else it }
            val slots=buildMap<Int,String> {
                val specialAt=when(special) { "flight" -> minOf(5,count-2); "portal" -> 3; else -> 2 }.coerceAtMost(count-1)
                put(specialAt,special)
                val free=(0 until count).filter { it!=specialAt }
                val rewards=listOf("brick","beast","bells","firefly","apple","seesaw").shuffled(rng)
                // Earlier saves retain their original encounters and collision positions.
                if (run.has("encounterCount")) {
                    val target=run.getInt("encounterCount").coerceIn(1,count)
                    val pool=mutableListOf("story",rewards[1],listOf("wolf","boar","bat").random(rng))
                    pool.add(if (special=="flight") rewards[2] else listOf("chestnut","ink","crab").random(rng))
                    val choices=listOf(rewards.first())+pool.shuffled(rng)
                    for (kind in choices.take(target-1)) {
                        val slot=free.shuffled(rng).filter { it !in keys }.maxBy { candidate ->
                            keys.minOf { occupied -> abs(occupied-candidate) }
                        }
                        put(slot,kind)
                    }
                    return@buildMap
                }
                free.firstOrNull()?.let { put(it,rewards[0]) }
                free.lastOrNull()?.let { if(it !in keys) put(it,rewards[1]) }
                if(special!="flight") free.filter { it !in keys }.minByOrNull { abs(it-count/2) }?.let {
                    put(it,listOf("chestnut","ink","crab").random(rng))
                }
                free.filter { it !in keys }.randomOrNull(rng)?.let {
                    put(it,listOf("wolf","boar","bat").random(rng))
                }
                free.filter { it !in keys }.randomOrNull(rng)?.let { put(it,"story") }
            }
            val primary=slots[station]
            val originalAnchor=base+1.7f+rng.nextFloat()*.08f
            val local=Random(run.getInt("layoutSeed") xor (station*7919+8123))
            val hazards=setOf("wolf","boar","bat","chestnut","ink","crab")
            val total=local.nextInt(if(primary in hazards) 4 else 3,7)
            val additions=listOf("brick","beast","bells","firefly","apple","seesaw","drum","wheel","bubbles")
                .filter { it!=primary }.shuffled(local)
            val kinds=additions.take(total-if(primary==null) 0 else 1).toMutableList()
            if(primary!=null) {
                // A shortcut comes last so taking it never hides the other encounters.
                if(primary=="portal" || primary=="flight") kinds.add(primary) else kinds.add(0,primary)
            }
            val oldKey="encounter$station"
            if(!run.has("legacyAnchor$station")) run.put("legacyAnchor$station",run.has(oldKey))
            val anchors=mutableListOf<Float>()
            for(i in kinds.indices) {
                val legacy= kinds[i]==primary && run.optBoolean("legacyAnchor$station")
                val nominal= if(legacy) originalAnchor else base+1.55f+i*(1.29f/(total-1))
                anchors.add(spot(nominal,base,anchors,kinds[i] in clearKinds,terrain))
            }
            // 得分道具与主动攻击的野兽同场出现：拿互动分要冒被撞一下的风险。
            val rewardSlots=kinds.indices.filter { kinds[it] in rewardKinds }
            val wantAttackers=if(rewardSlots.isEmpty()) 0 else ((rewardSlots.size+2)/3).coerceIn(1,2)
            val missing=wantAttackers-kinds.count { it in attackerKinds }
            for(n in 1..missing) {
                val pool=attackerKinds.filter { it !in kinds }
                if(pool.isEmpty()) break
                kinds.add(pool[local.nextInt(pool.size)])
                val target=anchors[rewardSlots[minOf(rewardSlots.lastIndex,n*rewardSlots.size/(missing+1))]]
                val side=if(n%2==1) 1 else -1
                anchors.add(spot(target+side*(.34f+local.nextFloat()*.16f),base,anchors,false,terrain))
            }
            return kinds.mapIndexed { i,item ->
                RoutePlay(run,terrain,item,anchors[i],
                    if(item==primary) oldKey else "prop-$station-$item")
            }
        }
    }
    private val state=run.optJSONObject(key) ?: JSONObject().also { run.put(key,it) }
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign=Paint.Align.CENTER }
    private var peak=0f
    private var elapsed=state.optDouble("elapsed",0.0).toFloat()
    var bounce=false
        private set
    var action=""
        private set

    fun frame(c:Canvas,dt:Float,camera:Float,w:Float,h:Float,ground:Float,x:Float,oldX:Float,
              before:Float,feet:Float,body:Float,facing:Int,hitEnemy:(Float,Float)->Boolean):Boolean {
        bounce=false
        action=""
        if(!run.has("correct") || state.optBoolean("done")) return false
        if(anchor-camera !in -.6f..1.3f) return false
        elapsed+=dt
        state.put("elapsed",elapsed.toDouble())
        val step=state.optInt("step")
        val y=terrain.height(anchor)
        fun mark(symbol:String,pos:Float=anchor,alt:Float=y,size:Float=.10f) {
            paint.color=android.graphics.Color.WHITE
            paint.textSize=h*size
            paint.setShadowLayer(h*.003f,0f,1f,0xcc263336.toInt())
            c.drawText(symbol,(pos-camera)*w,ground-alt*h,paint)
        }
        fun close(pos:Float)=abs(x-pos)<.06f
        fun head(pos:Float,alt:Float)=close(pos) && feet>before && before+body<=alt && feet+body>=alt
        fun land(pos:Float,alt:Float)=close(pos) && before>feet && before>=alt && feet<=alt
        fun phase(n:Int):Boolean { state.put("step",n); return true }
        fun finish(delta:Int):Boolean {
            state.put("done",true)
            run.put("interactionPoints",(run.optInt("interactionPoints")+delta).coerceAtLeast(0))
            return true
        }
        when(kind) {
            "drum" -> {
                mark("🥁")
                if(land(anchor,y+.07f)) { bounce=true; return finish(3) }
            }
            "wheel" -> {
                mark(if(step==0) "🌬️" else "🌀")
                if(close(anchor) && abs(x-oldX)>.0001f && feet<y+.08f) {
                    // optDouble 缺省时返回 NaN，再 put 进 org.json 会直接抛异常闪退。
                    val travel=state.optDouble("travel",0.0)+abs(x-oldX)
                    state.put("travel",travel)
                    if(travel>.052) return finish(2)
                    if(step==0) return phase(1)
                }
            }
            "bubbles" -> {
                val alt=y+.10f+.045f*sin(elapsed*2.2f)
                mark("🫧",alt=alt)
                if(close(anchor) && feet>before && feet+body>=alt && feet<alt+.10f) return finish(3)
            }
            "brick" -> {
                if(step==0) { mark("🧱",alt=y+.26f); if(head(anchor,y+.26f)) {
                    state.put("dir",facing).put("hitTime",elapsed.toDouble()); return phase(1)
                } } else {
                    val t=(elapsed-state.optDouble("hitTime",elapsed.toDouble()).toFloat()).coerceAtLeast(0f).coerceAtMost(1f)
                    val coin=anchor+state.optInt("dir",facing)*.14f*t
                    val cy=y+.20f*(1-t)+.20f*sin(t*Math.PI).toFloat()
                    mark("🪙",coin,cy,.075f)
                    if(close(coin) && feet<cy+.08f && feet+body>cy) return finish(3)
                }
            }
            "beast" -> {
                val pos=anchor+.07f*sin(elapsed*1.7f)
                mark("🐹",pos,y,.12f); mark("🟨",pos,y+.09f,.05f)
                if(land(pos,y+.11f)) { bounce=true; return finish(5) }
            }
            "bells" -> {
                val pos=anchor+step*.21f
                val alt=y+.19f+step*.08f
                mark("🔔",pos,alt)
                if(head(pos,alt)) return if(step==0) phase(1) else finish(4)
            }
            "firefly" -> {
                val pos=anchor+step*.14f
                val alt=terrain.height(pos)+.08f+.025f*sin(elapsed*4)
                mark(if(step==2) "🌼" else "✨",pos,alt)
                if(close(pos) && abs(feet-alt)<.18f) return if(step<2) phase(step+1) else finish(4)
            }
            "apple" -> {
                mark("🧺",anchor-.18f)
                if(step==0) { mark("🍎",alt=y+.25f); if(head(anchor,y+.25f)) return phase(1) }
                else {
                    val fruit=state.optDouble("fruit",(anchor+.10f).toDouble()).toFloat()
                    val next=if(close(fruit) && feet<y+.09f && (fruit-oldX)*(x-oldX)>0) (fruit+x-oldX).coerceIn(anchor-.20f,anchor+.24f) else fruit
                    state.put("fruit",next.toDouble()); mark("🍎",next,terrain.height(next),.07f)
                    if(next<=anchor-.16f) return finish(5)
                }
            }
            "seesaw" -> {
                mark("⚖️",size=.14f); mark("🔔",anchor+.20f,y+.22f)
                peak=max(peak,feet)
                if(step==0 && land(anchor,y+.03f)) {
                    state.put("power",peak.toDouble()).put("launch",elapsed.toDouble()); peak=0f; return phase(1)
                }
                if(step==1) {
                    // launch 缺失(旧存档)时以 0 为基准，让 elapsed 推进到 t>1.6 自动复位，可重新踩。
                    val t=(elapsed-state.optDouble("launch",0.0).toFloat()).coerceAtLeast(0f)
                    val arc=state.optDouble("power",0.0).toFloat()*.9f
                    mark("🌰",anchor+.20f*t,y+arc*sin(t*1.6f),.06f)
                    if(t in .94f..1.08f && arc>.18f) return finish(5)
                    if(t>1.6f) return phase(0)
                }
            }
            "wolf","boar","bat" -> {
                val cycle=elapsed%3.2f
                val attack=cycle>=1.15f
                val dash=when(kind) { "boar" -> .21f; "wolf" -> .15f; else -> .10f }
                val pos=anchor+if (attack) dash*cos((cycle-1.15f)*3.06f) else dash
                val alt=terrain.height(pos)+if(kind=="bat") .045f+.04f*cos(elapsed*3) else 0f
                mark(when(kind) { "wolf" -> "🐺"; "boar" -> "🐗"; else -> "🦇" },pos,alt,.13f)
                mark(if(attack) "⚡" else "⚠",pos,alt+.13f,.052f)
                if(hitEnemy(pos,alt)) return finish(2)
                if(attack && close(pos) && feet<alt+.12f && feet+body>alt) return finish(-3)
                if(x>anchor+dash+.075f) return finish(0)
            }
            "chestnut","ink","crab" -> {
                val t=elapsed%3.4f
                val pos=if(kind=="chestnut") anchor+.18f-t*.10f else anchor
                val live=t>1.25f && t<2.75f
                val symbol=when(kind) { "chestnut" -> "🌰"; "ink" -> if(live) "💨" else "🍄"; else -> if(live) "🦀" else "💤" }
                mark(symbol,pos,terrain.height(pos))
                if(!live) mark("⚠",pos,terrain.height(pos)+.12f,.055f)
                if(elapsed>3.4f && live && close(pos) && feet<terrain.height(pos)+.11f)
                    return finish(if(kind=="ink") -3 else -2)
            }
            "story" -> {
                mark("💌",alt=y+.20f)
                mark("顶信封 · 读故事",alt=y+.32f,size=.042f)
                if(head(anchor,y+.20f)) { action="story"; return finish(0) }
            }
            "egg" -> {
                if(step==0) { mark("🎰",alt=y+.24f); if(head(anchor,y+.24f)) return phase(1) }
                else {
                    mark("🐰✉",anchor+.18f)
                    if(close(anchor+.18f) && step==1) { action="egg"; return phase(2) }
                    if(step==2 && !close(anchor+.18f) && !run.has("bonusCorrect") && !run.has("bonusMissing")) return phase(1)
                }
            }
            "portal","flight" -> {
                mark(if(kind=="portal") "🌟 下一章" else "🪂 飞到下一题",alt=y+.15f,size=.065f)
                mark("▰",alt=y+.11f)
                if(land(anchor,y+.14f)) { action=kind; return finish(0) }
            }
        }
        return false
    }
}
