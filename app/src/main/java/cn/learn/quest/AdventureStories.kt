package cn.learn.quest

import android.widget.TextView
import org.json.JSONObject
import kotlin.random.Random

private val stories = listOf(
    "校园推理" to "运动会前一天，接力棒不见了。器材室只剩下一张白纸，上面有三道蓝色的弯线。阿禾认得那颜色，昨天她刚给接力棒刷过蓝漆。她拿来一支铅笔，放在纸上轻轻一推，铅笔滚过桌面，掉进了墙边的纸箱。可箱里只有一堆旧报纸。阿禾没有伸手乱翻，她蹲下来，看见箱底有一个圆洞，洞口粘着一点蓝漆。她沿着地板的斜坡找过去，在柜子底下摸到了接力棒。比赛那天，大家跑完最后一棒，把棒放回器材室。桌上多了两块小木条，正好托住它，再也滚不走了。",
    "科学探究" to "午休时，阿禾发现操场边的水泥地已经干了，树影里却还有一块湿印。是树会偷偷洒水吗？她找来两块一样的旧毛巾，各倒上一杯水，一块放在阳光下，一块放在阴凉处。过了一会儿，向阳的那块摸起来更干。伙伴指着迎风飘起的毛巾角问，会不会是风在帮忙？第二天，她们找了一个背风的地方又试一次，还给毛巾称了重量。晒着太阳的那块果然轻得更快。阿禾把两次记录都贴在窗台上。傍晚收衣服时，她摸到口袋里还有点湿，笑着给记录本添了一个新问题。",
    "奇幻冒险" to "阿禾借了一本会下雨的书。翻到第三页，一滴雨落在她的鼻尖，小小的摆渡人正蹲在页角，望着断掉的桥发愁。她伸手去扶，手指却穿不过纸面。她想起书签也是纸做的，便把长书签夹进那一页，轻轻合上书，再慢慢打开。一座红桥横在两岸之间。摆渡人走过桥，忽然又折回来，原来岸上还有一群蜗牛。阿禾一直举着书，等最后一只蜗牛爬到对岸才敢松手。第二天还书的时候，她发现红书签背面多了一排银亮的小圈，像一串认真写下的签名。",
    "体育成长" to "接力决赛前，阿禾最怕的不是跑得慢，而是听见身后的脚步声。她总忍不住扭头，手里的棒就跟着晃。练习时，搭档没有催她加速，只在跑道旁画了一条白线，说等我喊你的名字，再伸手。她们试了三回，第一回伸得太早，第二回手掌朝错了方向，第三回棒稳稳地落进掌心。比赛当天，隔壁跑道先冲了出去。阿禾咬住嘴唇，盯着自己的白线，直到听见那声熟悉的呼喊。她们只拿了第二名，可搭档举起接力棒说，你看，今天它一次也没掉。阿禾伸出手，两只手掌响亮地拍在一起。",
    "生活幽默" to "班里办跳蚤市场，阿禾的摊位卖笑话，每个笑话换一颗纽扣。第一个客人听完纹丝不动，却把自己的凳子搬了过来。第二个客人也没笑，只问能不能再讲慢一点。阿禾急得满脸通红，低头才发现招牌倒了，背面的旧字写着修理小板凳。她干脆把凳子翻过来，从书包里找出一片硬纸，垫平了那条最短的腿。客人刚坐稳，她就说，这是今天第一个站不住脚的笑话。围观的人一下笑出了声。收摊时她没有赚到纽扣，却收到一张新招牌，正面写着修凳子，背面写着顺便修一修坏心情。",
    "未来科幻" to "月球菜园的第一朵南瓜花开了，管理机器人却一直亮着黄灯。阿禾翻开航行日志，发现机器人每天都认真浇水，也按时开灯，可花谢了好几回，一只南瓜也没长出来。她忽然想起外婆的院子，那里每天都有蜜蜂钻进黄花。月球温室里连一只飞虫都没有。她用一支干净的小画笔，从雄花上轻轻扫下花粉，送到雌花中央。几天后，花瓣底下鼓起一个绿油油的小肚子。机器人把画笔登记成了一名新船员。阿禾看着它打印的名单笑了，那支笔的职务一栏端端正正地写着代理蜜蜂。"
)

private val interests = mapOf(
    "三年级" to "用短句写一次校园或家庭中的发现。遇到新词，用角色的动作解释它。",
    "四年级" to "喜欢动物、游戏和校园里的意外发现。用具体动作、活泼对话和容易追踪的线索。",
    "五年级" to "喜欢动手试验、团队挑战和破解谜题。让同伴尝试不同办法，安排一个合理的转折。",
    "六年级" to "喜欢独立判断、友情抉择和未来科技。给角色一个值得权衡的难题，让结局回应前面的伏笔。"
)

private fun validStory(text:String) = text.count { it.isLetterOrDigit() } >= 150 &&
    text.count { !it.isWhitespace() } <= 500

internal fun Main.loadAdventureStory(run:JSONObject, source:String, body:TextView) {
    val grade = data.getString("grade","四年级") ?: "四年级"
    val key = "reading-$grade-$source-"+run.optInt("index")
    val cached = run.optString(key)
    if (validStory(cached)) { body.text=cached; speech.narrateStory(cached); return }
    val cursorKey = "storyGenre-$grade"
    val cursor = data.getInt(cursorKey,Random.nextInt(stories.size))
    data.edit().putInt(cursorKey,(cursor+1)%stories.size).apply()
    val (genre,local) = stories[cursor]
    val intro = when(grade) {
        "六年级" -> "毕业前，阿禾整理旧日记，挑出了最想留给下一届同学的一页。"
        "五年级" -> "轮到阿禾给班里的广播站投稿了。她对着话筒，讲起这件亲身经历的事。"
        else -> "课间，伙伴们围着阿禾坐好。她打开画本，指着第一页讲了起来。"
    }
    val fallback = intro+local
    fun display(text:String) {
        body.text=text
        speech.narrateStory(text)
        run.put(key,text)
        data.edit().putString("run",run.toString()).apply()
    }
    if (!DeepSeek.ready()) { display(fallback); return }
    body.text="故事正在准备中……"
    val prompt="为${grade}学生创作一篇${genre}中文故事。${interests[grade].orEmpty()}只写完整正文，约220至350字，至少150字，含标点最多500字。"
    Thread {
        val generated=DeepSeek.storyStream(prompt) {}?.trim()
        runOnUiThread {
            if(body.isAttachedToWindow) display(generated?.takeIf(::validStory) ?: fallback)
        }
    }.start()
}
