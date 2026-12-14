package cn.learn.quest

/** The console is frozen in world time while the player experiments with its controls. */
internal data class BossLesson(
    val room:String, val emblem:String, val instruction:String, val labels:List<String>,
    val route:List<Int>, val result:String, val readout:(List<Int>)->String,
    val weights:List<Int> = emptyList(), val goal:Int = 0, val english:String = ""
){
    fun complete(path:List<Int>) = if(weights.isEmpty()) path==route else path.sumOf{weights[it]}==goal
    fun accepts(path:List<Int>) = if(weights.isEmpty()) path==route.take(path.size)
        else path.sumOf{weights[it]}<=goal

    companion object {
        fun forArena(a:BossArena):BossLesson{
            val n=a.hits.coerceIn(0,2)
            fun meter(room:String,icon:String,task:String,labels:String,units:List<Int>,target:Int,
                      result:String,display:(Int)->String):BossLesson =
                BossLesson(room,icon,task,labels.split("|"),emptyList(),result,
                    { path->display(path.sumOf{units[it]}) },units,target)
            fun sequence(room:String,icon:String,task:String,labels:String,order:List<Int>,result:String,
                         start:String,english:String=""):BossLesson{
                val keys=labels.split("|")
                return BossLesson(room,icon,task,keys,order,result,{path->
                    if(path.isEmpty()) start else path.joinToString(" → "){keys[it]}
                },english=english)
            }
            fun bridge(ball:Boolean):BossLesson {
                val target=listOf(2,4,3)[n]
                return meter(if(ball)"莱米 · 分数球塔" else "熔岩吊桥",if(ball)"◉" else "▰",
                    "用等份拼到目标 ${target}/4","一小块 ¼|半块 ½",listOf(1,2),target,
                    "同一个整体中，两份四分之一合起来就是一半。"){
                    "■".repeat(it)+"□".repeat(4-it)+"　已拼 ${it}/4"
                }
            }
            val orders=listOf(listOf(1,0,2),listOf(2,1,0),listOf(0,2,1))
            return when(a.chief){
                Chief.BOWSER->bridge(false)
                Chief.JUNIOR->{
                    val words=listOf("Press","Jump","Turn")
                    val phrase=orders[n].joinToString(", then "){words[it]}
                    sequence(a.stageName+" · 指令舱","🤖","听指令，逐步操纵机器人","按开关|跳跃|转身",
                        orders[n],"then 表示接下来要做的动作。",phrase,phrase)
                }
                Chief.BOOM->{
                    val start=if(n==2)1 else 0
                    val step=if(n==1)2 else 3
                    val end=start+step*3
                    meter("倍数冲撞廊","➜","从 $start 出发，每次前进 $step 格，到墙桩 $end","前进 $step 格|前进 ${step*2} 格",
                        listOf(step,step*2),end-start,"相同长度的跳跃，可以合成一次更长的跳跃。"){ "数轴　$start → ${start+it}　⚑ $end" }
                }
                Chief.POM->{
                    val phrases=listOf("under the bridge","on the platform","beside the tree")
                    sequence("回旋镖邮站","🪃","听位置，把接镖网移到对应地点","平台上|桥下|树旁",
                        listOf(listOf(1,0,2)[n]),"网已截住回程的镖。",phrases[n],phrases[n])
                }
                Chief.PETEY->{
                    val target=listOf(1000,750,1250)[n]
                    meter("温室水槽","💧","注水到 ${target/1000.0} L 的插销线","倒 250 mL|倒 500 mL",
                        listOf(250,500),target,"每 1000 mL 水恰好装满 1 L。"){ "水柱　"+"▮".repeat(it/250)+"　$it mL" }
                }
                Chief.BOO->sequence("影子灯房","💡",listOf("把灯移进直走廊，再点亮它","先点灯观察阴影，再移开挡板","先点灯，再转镜将光折向墙角")[n],
                    "点灯|推灯|移开挡板|转镜",listOf(listOf(1,0),listOf(0,2),listOf(0,3))[n],
                    "光照到了幽灵！挡板能挡住光，镜面可以改变光的传播方向。","灯台　···　幽灵")
                Chief.WIGGLER->{
                    if(a.state.optBoolean("bridge")){
                        val groups=listOf(4,3,5)[n]
                        val width=listOf(3,4,3)[n]
                        return meter("森林木桥","🌉","修好第${n+1}段桥，铺 $groups 组，每组 $width 块",
                            "铺一组|铺两组",listOf(width,2*width),groups*width,
                            "$groups × $width = ${groups*width}，整段桥接通了！"){
                            "桥面　"+"▰".repeat(it/width)+"﹏".repeat((groups-it/width).coerceAtLeast(0))+"　$it 块"
                        }
                    }
                    val group=n+2
                    meter("花纹甲片园","🐛","剥掉 3 组甲片，每组 $group 片","踩一组|踩两组",listOf(group,2*group),3*group,
                        "3 × $group = ${3*group}，每组的数量相同。"){ "脱落　"+"●".repeat(it)+"　$it 片" }
                }
                Chief.BOMB->{
                    val w=n+3
                    sequence("周长拆墙场","🧱","从左上角出发，沿长 $w、宽 2 的墙基顺时针接线",
                        "下 2|上 2|右 $w|左 $w",listOf(2,0,3,1),"引线围了一周，周长 = $w + 2 + $w + 2 = ${2*w+4}。","起点 ⚑　▭")
                }
                Chief.WHOMP->{
                    val rows=listOf("发芽|播种|长叶","凝成云滴|降雨|水面蒸发","结出果实|种子萌发|开花")
                    sequence("过程石板","🗿","按发生顺序踩亮浮雕",rows[n],listOf(listOf(1,0,2),listOf(2,0,1),listOf(1,2,0))[n],
                        "三幅浮雕按事件发生的先后连成了一个过程。","◇　◇　◇")
                }
                Chief.GOOM->meter("估测台阶","📏","叠箱，让台面达到 ${6+n} 格","矮箱 2 格|高箱 3 格",listOf(2,3),6+n,
                    "箱子从同一零点叠起，总高度等于各箱高度之和。"){ "零点 ┃"+"▮".repeat(it)+"　$it 格" }
                Chief.CAT->{
                    val col=listOf(2,3,1)[n];val row=listOf(1,2,3)[n]
                    val route=List(col){1}+List(row){0}
                    BossLesson("吊钟升降塔","🔔","从原点先横移再升高，到第 ${col} 列第 ${row} 层","升一层|右一列".split("|"),
                        route,"两条定位线相交处就是吊钟。",{p->"平台　第 ${p.count{it==1}} 列　第 ${p.count{it==0}} 层"})
                }
                Chief.MACHINE->if(a.springMachine) meter("弹簧检修井","🌀","调节压缩量，将试跳高度对准 ${(n+2)*2} 格",
                    "压一档|压两档",listOf(1,2),n+2,"这台装置中，压缩档位越高，试跳轨迹越高。"){ "压缩 $it 档　试跳 ↑ ${it*2} 格" }
                    else sequence("机械装配厂","⚙","依照维修牌操作：" +listOf("断电后拆炮台","拔销后卸侧甲","开盖后断开核心")[n],
                        listOf("拆炮台|断电","拔销|卸侧甲","断开核心|开盖")[n],listOf(listOf(1,0),listOf(0,1),listOf(1,0))[n],
                        "前一步解除了卡扣，后一步才能拆下部件。","维修臂待命")
                Chief.WAND->when(a.variant){
                    0->{val beats=orders[n].map{if(it==2)1 else 0}
                        sequence("拉里 · 节拍塔","♫","重演节拍　"+beats.joinToString(" "){if(it==1)"━" else "·"},
                            "短拍|长拍",beats,"按相同顺序接上节拍，法术门打开了。","节拍器待命")}
                    1->meter("莫顿 · 天平塔","⚖","给左盘加砝码，平衡右盘的 ${4+n} 单位","1 单位|2 单位",listOf(1,2),4+n,
                        "左右总量相等，横梁恢复水平。"){ "左盘 $it　⚖　右盘 ${4+n}" }
                    2->meter("温蒂 · 镜像塔","◇","从轴向右移动光点，与左点等距","移动 1 格|移动 2 格",listOf(1,2),2+n,
                        "两个对应点到对称轴的距离相等。"){ "◆"+"─".repeat(2+n)+"┃"+"─".repeat(it)+"◆" }
                    3->sequence("伊吉 · 指令塔","🤖","按路线执行："+orders[n].joinToString(" → "){listOf("转向","前进","点灯")[it]},
                        "转向|前进|点灯",orders[n],"机器人依次执行了每一条指令。","机器人待命")
                    4->sequence("罗伊 · 声音塔","♫","让弦发声、观察振动，再让声音停止","按住弦|拨弦|观察振动",listOf(1,2,0),
                        "弦振动时发声，按住弦使振动停止。","琴弦 ─────")
                    5->bridge(true)
                    else->sequence("路德维希 · 因果塔","✧","先放原因，再放结果",
                        listOf("地面变湿|下起大雨","冰块受热|冰块融化","影子出现|挡住光线")[n],
                        listOf(listOf(1,0),listOf(0,1),listOf(1,0))[n],"前一件事解释了后一件事为什么发生。","原因 → 结果")
                }
            }
        }
    }
}
