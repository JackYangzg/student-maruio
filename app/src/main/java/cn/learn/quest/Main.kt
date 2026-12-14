package cn.learn.quest

import android.app.Activity
import android.app.AlertDialog
import android.content.SharedPreferences
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.*
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class Main : Activity() {
    val global by lazy { getSharedPreferences("guardian", MODE_PRIVATE) }
    val profiles get() = global.getStringSet("ids", emptySet()).orEmpty().sorted()
    var id = ""
    val data: SharedPreferences get() {
        require(id in profiles)
        return getSharedPreferences("learner-" + id, MODE_PRIVATE)
    }
    lateinit var panel: LinearLayout
    private var rightPanel: LinearLayout? = null
    fun useRightPanel() { rightPanel?.let { panel = it } }
    var saveWorld: (() -> Unit)? = null
    var pauseVoice: (() -> Unit)? = null
    var page = ""
    // 跨关卡延续的方向键按住状态:整屏重建后新按钮收不到旧触摸流,用它在进关时恢复前进。
    var heldDirection = 0
    var heldStamp = 0L
    // 当前关卡的移动控制入口,供 Activity 级抬指检测停车使用。
    var steer: ((Int) -> Unit)? = null
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        val up = ev.actionMasked == android.view.MotionEvent.ACTION_UP ||
            ev.actionMasked == android.view.MotionEvent.ACTION_CANCEL
        // 最后一个手指离开窗口时结束前进;即使重建后没有视图接收该事件,Activity 也能看到。
        if (up && ev.pointerCount <= 1) { heldDirection = 0; steer?.invoke(0) }
        return super.dispatchTouchEvent(ev)
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (global.contains("pin")) chooser() else consent()
    }
    fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    internal val gameAudio by lazy { GameAudio(this) }
    internal var foreground = false
        private set
    private fun updateAudio(playing: Boolean) {
        val active = playing && foreground
        gameAudio.configure(active && data.getBoolean("music",true),active && data.getBoolean("sounds",true))
    }
    var screenEpoch=0L
    fun screen(key: String, title: String) {
        screenEpoch++
        speech.stop()
        saveWorld = null
        pauseVoice = null
        budget.leave()
        if(key!="game"){steer=null;heldDirection=0}
        page = key
        updateAudio(key=="game")
        if (key in listOf("game","writing","answerLetter")) budget.enter()
        val wide = key in setOf("map","chapter","game","writing","pause","result","rest","story","answerLetter")
        requestedOrientation = if (wide) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        val immersive = if (wide) View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY else 0
        window.decorView.systemUiVisibility = immersive or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        rightPanel = null
        if (key == "game") return
        val row = LinearLayout(this).apply { setBackgroundColor(0xfffff6df.toInt()) }
        fun column(): LinearLayout {
            val content = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(18),dp(if (wide) 8 else 24),dp(18),dp(12))
            }
            row.addView(ScrollView(this).apply { isFillViewport = true; addView(content) },
                LinearLayout.LayoutParams(0,-1,1f))
            return content
        }
        panel = column()
        if (key == "map" || key == "chapter") rightPanel = column()
        setContentView(row)
        row.setOnApplyWindowInsetsListener { v,i ->
            v.setPadding(i.systemWindowInsetLeft,i.systemWindowInsetTop,i.systemWindowInsetRight,i.systemWindowInsetBottom)
            i
        }
        row.requestApplyInsets()
        label(title,28)
    }
    fun label(value: CharSequence, size: Int = 18) {
        panel.addView(TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(0xff163b38.toInt())
            setPadding(0,dp(8),0,dp(8))
        })
    }
    fun button(value: CharSequence, action: () -> Unit) {
        val control = Button(this).apply {
            text = value
            isAllCaps = false
            setTextColor(0xfffff5d4.toInt())
            setTypeface(android.graphics.Typeface.DEFAULT_BOLD)
            val face = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xff245664.toInt())
                setStroke(dp(2),0xff173743.toInt())
                cornerRadius = dp(4).toFloat()
            }
            background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x5587dfce),face,null)
            setOnClickListener { action() }
        }
        panel.addView(control,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin = dp(6) })
    }
    fun input(hintText: String, secret: Boolean = false) = EditText(this).also {
        it.hint = hintText
        if (secret) it.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        it.isSingleLine = true
        panel.addView(it)
    }
    fun message(s: String) = Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
    fun hash(pin: String, salt: String): String {
        val spec = PBEKeySpec(pin.toCharArray(),salt.toByteArray(),100000,256)
        return android.util.Base64.encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded,2)
    }
    fun consent() {
        screen("consent","监护人告知与同意")
        label("学习昵称、设置、成绩与错题保存在本机。无需实名。可在家长中心删除档案或撤回同意。家长配置故事接口后，故事信件会联网生成，发送虚构故事主题。森林课间可联网生成同类知识任务，仅发送题库题干、知识点、标准答案、教材解析和场景主题。可选语音仅使用设备离线服务。")
        val field = input("设置至少六位数字家长密码",true)
        button("同意并启用本机学习") {
            val pin = field.text.toString()
            if (!pin.matches(Regex("[0-9]{6,16}"))) message("请输入 6 至 16 位数字")
            else {
                val salt = UUID.randomUUID().toString()
                global.edit().putString("salt",salt).putString("pin",hash(pin,salt)).commit()
                chooser()
            }
        }
        button("退出") { finish() }
    }
    fun chooser() {
        id = ""
        screen("chooser","选择学习档案")
        profiles.forEach { key ->
            val p = getSharedPreferences("learner-" + key,MODE_PRIVATE)
            button(p.getString("name","学习者")!!) { id = key; home() }
        }
        val field = input("新档案昵称")
        button("创建档案") {
            val name = field.text.toString().trim()
            if (name.length !in 1..20) message("昵称需要 1 至 20 个字符")
            else {
                id = UUID.randomUUID().toString()
                getSharedPreferences("learner-" + id,MODE_PRIVATE).edit().putString("name",name).putBoolean("strict",false).commit()
                global.edit().putStringSet("ids",(profiles + id).toSet()).commit()
                home()
            }
        }
        button("家长中心") { gate() }
    }
    fun gate(onVerified: () -> Unit = { parent() }) {
        screen("gate","家长验证")
        val field = input("家长密码",true)
        button("验证") {
            if (hash(field.text.toString(),global.getString("salt","")!!) == global.getString("pin","")) onVerified()
            else message("密码不正确")
        }
    }
    fun learningLock() {
        screen("learningLock","闯关已暂停")
        label("连续三道题答错，或本关结束时全部答错，闯关会暂停。请家长一起看看题目，输入家长密码后继续。")
        button("家长解锁") { gate {
            data.edit().remove("learningLocked").remove("wrongStreak").commit()
            if (data.contains("run")) play() else home()
        } }
        button("返回探险岛") { home() }
    }
    fun parent() {
        screen("parent","家长中心")
        if (id.isNotEmpty()) {
            val finishes = data.all.filterKeys{it.startsWith("finishes:") && !it.matches(Regex("finishes:ch:.*#[a-f0-9-]{36}"))}.values.filterIsInstance<Int>().sum()+data.getInt("scopedFinishes",0)
            data.getString("lastResult",null)?.let{raw->
                val last=org.json.JSONObject(raw)
                val scores=last.getJSONArray("outcomes")
                val values=(0 until scores.length()).map(scores::getInt)
                label("上次学习 · 独立答对 ${values.count{it==10}} · 提示后答对 ${values.count{it==7}} · 读解析 ${values.count{it==4}}")
            }
            button("连续答错暂停 · "+if(strictMode())"严格" else "引导"){
                val enable=!strictMode()
                confirm(if(enable)"开启连续答错暂停？" else "切换为引导模式并解除学习锁？"){
                    val change=data.edit().putBoolean("strict",enable).remove("wrongStreak")
                    if(!enable)change.remove("learningLocked")
                    change.commit();parent()
                }
            }
            button("学习难度 · "+data.getString("difficulty","标准")){
                val modes=arrayOf("巩固","标准","挑战")
                AlertDialog.Builder(this).setTitle("巩固优先已掌握题，挑战优先未掌握题")
                    .setItems(modes){_,i->data.edit().putString("difficulty",modes[i]).apply();parent()}.show()
            }
            button("每关题量 · "+data.getInt("length",8)){
                AlertDialog.Builder(this).setItems(arrayOf("4 题","6 题","8 题")){_,i->
                    data.edit().putInt("length",4+2*i).apply();parent()
                }.show()
            }
            label("已完成 " + finishes + " / " + data.getInt("starts",0) + " 次闯关")
            val retry=data.getInt("reviewAttempts",0)
            if(retry>0)label("错题复练独立答对 ${data.getInt("reviewRight",0)} / $retry")
            label("累计完成订正 ${data.getInt("corrected",0)} 题次")
            label("累计答对 " + data.getInt("right",0) + " / " + data.getInt("attempts",0) + " 题")
            for ((key,title) in listOf("music" to "背景音乐","sounds" to "游戏音效","assist" to "操作辅助","haptic" to "触感反馈","motion" to "动态效果","leftHand" to "左手跳跃","shortJump" to "轻按小跳")) {
                val enabled = data.getBoolean(key,key !in listOf("leftHand","shortJump"))
                button("$title：" + if(enabled) "开" else "关") {
                    data.edit().putBoolean(key,!enabled).apply()
                    parent()
                }
            }
            val scaleNames = mapOf(1.0f to "标准 100%",1.5f to "大 150%（推荐）",1.9f to "特大 190%")
            button("字号大小：" + (scaleNames[fontScale] ?: "大 150%（推荐）")) {
                val choices = listOf(1.0f,1.5f,1.9f)
                AlertDialog.Builder(this).setItems(choices.map { scaleNames[it]!! }.toTypedArray()) { _,i ->
                    data.edit().putFloat("fontScale",choices[i]).commit(); parent()
                }.show()
            }
            button("操作按钮大小：${controlPercent}%") {
                val sizes = listOf(80,100,120,140,160)
                val names = sizes.map { if (it==100) "100%（默认）" else "$it%" }.toTypedArray()
                AlertDialog.Builder(this).setTitle("操作按钮大小")
                    .setSingleChoiceItems(names,sizes.indexOf(controlPercent)) { dialog,index ->
                        data.edit().putInt("controlPercent",sizes[index]).apply()
                        dialog.dismiss()
                        parent()
                    }.show()
            }
            val voice = data.getBoolean("voice",false)
            button("离线语音：" + if (voice) "开" else "关") { data.edit().putBoolean("voice",!voice).commit(); parent() }
            label("每日闯关上限：" + data.getInt("limit",20) + " 分钟")
            button("调整每日时长") {
                val limits = listOf(10,20,30,45,60)
                AlertDialog.Builder(this).setItems(limits.map { "$it 分钟" }.toTypedArray()) { _, i -> data.edit().putInt("limit",limits[i]).commit(); parent() }.show()
            }
            label(data.getString("name","")!!)
            button("删除此档案及学习记录") { confirm("删除此档案？") {
                global.edit().putStringSet("ids",(profiles - id).toSet()).commit()
                deleteSharedPreferences("learner-" + id)
                chooser()
            } }
        }
        button("撤回同意并删除全部本地档案") { confirm("清除本机全部学习数据？") {
            profiles.forEach { deleteSharedPreferences("learner-" + it) }
            global.edit().clear().commit()
            id = ""
            consent()
        } }
        button("返回") { chooser() }
    }
    fun confirm(prompt: String, yes: () -> Unit) {
        AlertDialog.Builder(this).setMessage(prompt).setNegativeButton("取消",null)
            .setPositiveButton("确认") { _,_ -> yes() }.show()
    }
    val library by lazy { KnowledgeLibrary(assets) }
    val levels get() = library.levels
    fun home() {
        migrateChapters()
        screen("home",data.getString("name","")!! + "的探险岛")
        startButton()
        button("支线任务 · 修好森林木桥"){startBridge()}
        button("我的营地 · 伙伴与图鉴"){camp()}
        button("我的成长册") { growth() }
        button("课程地图") { map() }

        if(!data.contains("run"))data.getString("lastResult",null)?.let{raw->
            button("查看上次成果"){showResult(org.json.JSONObject(raw))}
        }
        val paused=data.all.filterKeys{it.startsWith("paused:")}.values.filterIsInstance<String>()
        if(paused.isNotEmpty())button("其他未完成的冒险 · ${paused.size}"){
            screen("pausedList","其他未完成的冒险")
            for(raw in paused){
                val run=org.json.JSONObject(raw)
                val name=run.getString("key").removePrefix("ch:").substringBeforeLast("#")
                button("$name · 第 ${run.getInt("index")+1} 站"){resumeLevel(run)}
            }
            button("返回探险岛"){home()}
        }
        button("家长中心") { gate() }
        button("切换档案") { chooser() }
    }
    val speech by lazy { Speech(this) }
    val budget by lazy { StudyClock(this) }
    /** 全局字号系数:家长中心可调,默认放大 50%。选项纸面、填空输入页与故事正文共用。 */
    override fun onWindowFocusChanged(hasFocus:Boolean){
        super.onWindowFocusChanged(hasFocus)
        if(!hasFocus){heldDirection=0;steer?.invoke(0)}
    }
    val controlPercent get() = data.getInt("controlPercent",100).coerceIn(80,160)
    val fontScale get() = data.getFloat("fontScale",1.5f)
    fun rest() {
        saveWorld?.invoke()
        screen("rest","休息一下吧")
        label("今天已达到家长设定的闯关时长。进度已保存，明天可以继续。")
        button("返回探险岛") { home() }
    }
    override fun onDestroy() { gameAudio.release(); super.onDestroy() }
    override fun onPause() { foreground=false; updateAudio(false); saveWorld?.invoke(); speech.stop(); budget.leave(); super.onPause() }
    override fun onResume() { super.onResume(); foreground=true; updateAudio(page=="game"); if (page in listOf("game","writing","answerLetter")) budget.enter() }
    @Deprecated("Platform back navigation")
    override fun onBackPressed() {
        when (page) {
            "consent","chooser" -> finish()
            "home" -> chooser()
            "story" -> closeStory()
            "game" -> pauseGame()
            "pause","writing" -> play()
            "chapter" -> map()
            "chapterGrowth" -> growth()
            else -> if (id.isEmpty()) chooser() else home()
        }
    }
}
