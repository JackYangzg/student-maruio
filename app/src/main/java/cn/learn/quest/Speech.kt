package cn.learn.quest

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.speech.*
import android.speech.tts.TextToSpeech
import android.view.MotionEvent
import android.widget.Button
import java.util.Locale

class Speech(private val app: Main) {
    private var recognizer: SpeechRecognizer? = null
    private var recording: MediaPlayer? = null
    private var reader: TextToSpeech? = null
    private var doubao: DoubaoVoice? = null
    private var generation = 0
    fun stop() {
        generation++
        recording?.release()
        recording = null
        doubao?.cancel()
        doubao = null
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
        reader?.stop()
        reader?.shutdown()
        reader = null
    }
    fun listeningButton(clip: String): Button {
        val button = Button(app).apply {
            text = "重听"
            contentDescription = "重新播放本题听力"
            textSize = 14f
            setOnClickListener { playRecording(clip) }
        }
        button.post { if (button.isAttachedToWindow) playRecording(clip) }
        return button
    }

    private fun playRecording(clip: String) {
        if (!app.foreground) return
        stop()
        val player = MediaPlayer()
        recording = player
        runCatching {
            app.assets.openFd("listening/$clip").use {
                player.setDataSource(it.fileDescriptor, it.startOffset, it.length)
            }
            player.setOnPreparedListener { if (recording === it && app.foreground) it.start() }
            player.setOnCompletionListener { if (recording === it) stop() }
            player.setOnErrorListener { failed, _, _ ->
                if (recording === failed) { stop(); app.message("播放失败，请点重听") }
                true
            }
            player.prepareAsync()
        }.onFailure { stop(); app.message("播放失败，请点重听") }
    }

    fun narrateStory(text:String, language:Locale=Locale.SIMPLIFIED_CHINESE) {
        if(!app.foreground) return
        stop()
        val token = generation
        reader = TextToSpeech(app) { status ->
            if(token == generation && status == TextToSpeech.SUCCESS) {
                val voice = reader
                if(voice != null && voice.setLanguage(language) >= 0)
                    voice.speak(text,TextToSpeech.QUEUE_FLUSH,null,"story")
            }
        }
    }
    fun readControl(prompt: String) {
        app.button("朗读题目") {
            stop()
            val token = generation
            reader = TextToSpeech(app) { status ->
                if (token == generation) {
                    val tts = reader
                    val voice = tts?.voices?.firstOrNull { !it.isNetworkConnectionRequired && it.locale.language == Locale.CHINESE.language }
                    if (status == TextToSpeech.SUCCESS && voice != null && tts.setVoice(voice) == TextToSpeech.SUCCESS)
                        tts.speak(prompt,TextToSpeech.QUEUE_FLUSH,null,"question")
                    else app.message("本机缺少离线中文朗读声音，可直接阅读题目")
                }
            }
        }
    }
    /** 识别前置检查：缺权限则现场申请，缺端侧识别服务则提示。 */
    private fun canRecognize(): Boolean {
        if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            app.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),21)
            return false
        }
        if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(app)) {
            app.message("本机缺少离线识别服务")
            return false
        }
        return true
    }
    /** 启动一次端侧识别，结果或失败提示经 receive/消息返回。 */
    private fun listen(language: String, retry: String, receive: (String) -> Unit) {
        if(Build.VERSION.SDK_INT<31)return app.message("请使用键盘输入答案")
        val token = generation
        runCatching {
            val service = SpeechRecognizer.createOnDeviceSpeechRecognizer(app)
            recognizer = service
            service.setRecognitionListener(object : RecognitionListener {
                override fun onResults(result: Bundle) {
                    if (token != generation) return
                    val text = result.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                    stop()
                    if (text.isNullOrBlank()) app.message(retry) else receive(text)
                }
                override fun onError(error: Int) { if (token == generation) { stop(); app.message(retry) } }
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            service.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE,language))
        }.onFailure { stop(); app.message(retry) }
    }
    fun dictation(row: android.widget.LinearLayout, language: String, receive: (String) -> Unit) {
        val hold = Button(app).apply {
            text = "🎙"
            contentDescription = "长按说答案，松开转写"
            textSize = 30f
            setPadding(0,0,0,0)
            setTextColor(android.graphics.Color.WHITE)
            backgroundTintList=null
            val circle=android.graphics.drawable.GradientDrawable().apply {
                shape=android.graphics.drawable.GradientDrawable.OVAL
                setColor(0xff28675e.toInt())
            }
            background=android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x66ffffff),circle,null)
        }
        row.gravity=android.view.Gravity.CENTER_VERTICAL
        row.addView(hold, android.widget.LinearLayout.LayoutParams(app.dp(72),app.dp(72)).apply { marginStart=app.dp(8) })
        hold.setOnLongClickListener {
                    hold.text = "●"
                    stop()
                    val token = generation
                    if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                        app.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),21)
                    else if (DoubaoVoice.ready()) {
                        // 豆包云端实时识别;密钥内嵌,无需配置。识别不到 1 秒后开口,首字更稳。
                        val session = DoubaoVoice(
                            onText = { text -> if (token == generation) receive(text) },
                            onFail = { msg -> if (token == generation) app.message(msg) })
                        doubao = session
                        session.start()
                    }
                    else if (canRecognize()) listen(language,"请重试或键入答案", receive)
            true
        }
        hold.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_UP -> {
                    hold.text = "🎙"
                    if (doubao != null) doubao?.stop() else recognizer?.stopListening()
                }
                MotionEvent.ACTION_CANCEL -> { hold.text = "🎙"; stop() }
            }
            false
        }
    }
}
