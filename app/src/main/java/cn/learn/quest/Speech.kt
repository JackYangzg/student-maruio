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
    private var generation = 0
    fun stop() {
        generation++
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
        reader?.stop()
        reader?.shutdown()
        reader = null
    }
    fun controls(prompt: String, options: List<String>, select: (String) -> Unit) {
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
        val hold = Button(app).apply { text = "按住说答案，松开结束" }
        app.panel.addView(hold)
        hold.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    stop()
                    if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                        app.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),21)
                    else if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(app)) {
                        val token = generation
                        runCatching {
                            val service = SpeechRecognizer.createOnDeviceSpeechRecognizer(app)
                            recognizer = service
                            service.setRecognitionListener(object : RecognitionListener {
                                override fun onResults(result: Bundle) {
                                    if (token != generation) return
                                    val text = result.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                                    stop()
                                    val choice = options.firstOrNull { it.equals(text,true) }
                                    if (choice == null) app.message("未匹配选项，请重试或点选")
                                    else android.app.AlertDialog.Builder(app).setMessage("提交「$choice」？")
                                        .setNegativeButton("取消",null).setPositiveButton("提交") { _,_ -> select(choice) }.show()
                                }
                                override fun onError(error: Int) { if (token == generation) { stop(); app.message("识别未完成，可点选答案") } }
                                override fun onReadyForSpeech(params: Bundle?) {}
                                override fun onBeginningOfSpeech() {}
                                override fun onRmsChanged(rmsdB: Float) {}
                                override fun onBufferReceived(buffer: ByteArray?) {}
                                override fun onEndOfSpeech() {}
                                override fun onPartialResults(results: Bundle?) {}
                                override fun onEvent(eventType: Int, params: Bundle?) {}
                            })
                            service.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE,"zh-CN"))
                        }.onFailure { stop(); app.message("本机识别不可用，请点选答案") }
                    } else app.message("本机缺少离线识别服务，请点选答案")
                }
                MotionEvent.ACTION_UP -> recognizer?.stopListening()
                MotionEvent.ACTION_CANCEL -> stop()
            }
            true
        }
    }
}
