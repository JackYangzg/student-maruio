package cn.learn.quest

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.*
import android.speech.tts.TextToSpeech
import android.view.MotionEvent
import android.widget.Button
import java.util.Locale

class Speech(private val app: Main) {
    private var recognizer: SpeechRecognizer? = null
    private var reader: TextToSpeech? = null
    private var doubao: DoubaoVoice? = null
    private var generation = 0
    fun stop() {
        generation++
        doubao?.cancel()
        doubao = null
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
        reader?.stop()
        reader?.shutdown()
        reader = null
    }
    fun narrateStory(text:String) {
        if(!app.foreground) return
        stop()
        val token = generation
        reader = TextToSpeech(app) { status ->
            if(token == generation && status == TextToSpeech.SUCCESS) {
                val voice = reader
                if(voice != null && voice.setLanguage(Locale.SIMPLIFIED_CHINESE) >= 0)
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
        val hold = Button(app).apply { text = "🎙"; contentDescription = "长按说答案，松开转写" }
        row.addView(hold, app.dp(48), app.dp(48))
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
