package cn.learn.quest

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.security.SecureRandom
import java.util.Base64
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.concurrent.thread

/**
 * 豆包实时语音识别(一句话):按官方 Realtime 纯 JSON 事件协议手写 WebSocket 客户端。
 * start() 建连并发起会话,AudioRecord 以 16kHz 单声道 PCM 分包上传;
 * stop() 停麦并发送 session.close,各段定稿拼接后经主线程回调 onText。
 */
internal class DoubaoVoice(private val onText: (String) -> Unit, private val onFail: (String) -> Unit) {
    companion object {
        private const val HOST = "openspeech.bytedance.com"
        private const val PATH = "/api/v3/speech-to-text/realtime"
        private const val RATE = 16000
        private const val CHUNK = 3200 // 100ms @16kHz 16bit
        fun ready() = BuildConfig.DOUBAO_KEY.isNotBlank()
    }

    private val main = Handler(Looper.getMainLooper())
    private val finals = StringBuilder()
    @Volatile private var active = false
    @Volatile private var closer = false
    private var socket: SSLSocket? = null
    private var stream: BufferedOutputStream? = null
    private var record: AudioRecord? = null
    private var counter = 0

    fun start() {
        active = true
        thread(name = "doubao-voice") { runSession() }
    }

    /** 松开按钮:停麦,会话收尾后定稿经 onText 回调。 */
    fun stop() {
        if (!active) return
        active = false
        record?.let { runCatching { it.stop() } }
    }

    /** 离开页面等场景:静默中止,不再回调。 */
    fun cancel() {
        active = false
        closer = true
        record?.let { runCatching { it.stop() } }
        runCatching { socket?.close() }
    }

    private fun eventId(): String = "e${++counter}"

    private fun runSession() {
        try {
            val ssl = SSLSocketFactory.getDefault().createSocket() as SSLSocket
            ssl.connect(InetSocketAddress(HOST, 443), 8000)
            ssl.startHandshake()
            socket = ssl
            stream = BufferedOutputStream(ssl.getOutputStream())
            val nonce = ByteArray(16).also { SecureRandom().nextBytes(it) }
            stream!!.write(("GET $PATH HTTP/1.1\r\nHost: $HOST\r\nUpgrade: websocket\r\n" +
                "Connection: Upgrade\r\nSec-WebSocket-Key: ${Base64.getEncoder().encodeToString(nonce)}\r\n" +
                "Sec-WebSocket-Version: 13\r\nX-Api-Key: ${BuildConfig.DOUBAO_KEY}\r\n\r\n").toByteArray())
            stream!!.flush()
            val input = BufferedInputStream(ssl.getInputStream())
            val head = StringBuilder()
            while (!head.endsWith("\r\n\r\n")) {
                val byte = input.read()
                if (byte < 0) throw IOException("连接中断")
                head.append(byte.toChar())
            }
            if (!head.startsWith("HTTP/1.1 101")) throw IOException("语音服务握手失败")
            send(JSONObject().put("type", "session.create").put("event_id", eventId())
                .put("session", JSONObject().put("type", "transcription")
                    .put("audio", JSONObject().put("input", JSONObject()
                        .put("format", JSONObject().put("type", "pcm").put("rate", RATE))
                        .put("transcription", JSONObject().put("model", "seed-asr-realtime-2.0").put("delay", "medium"))
                        .put("turn_detection", JSONObject().put("type", "server_vad").put("silence_duration_ms", 600))))))
            thread(name = "doubao-read") { readLoop(input) }
            pumpAudio()
            send(JSONObject().put("type", "session.close").put("event_id", eventId()))
        } catch (e: Exception) {
            if (!closer) fail(e.message ?: "语音服务连接失败")
            runCatching { socket?.close() }
        }
    }

    /** 按住期间持续采音上传;松开或取消时返回。 */
    private fun pumpAudio() {
        val minBuffer = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val record = try {
            AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuffer, CHUNK * 4))
        } catch (error: SecurityException) {
            throw IOException("无法访问麦克风，请使用键盘输入", error)
        }
        try {
            if (record.state != AudioRecord.STATE_INITIALIZED) throw IOException("麦克风不可用")
            this.record = record
            record.startRecording()
            val buffer = ByteArray(CHUNK)
            while (active) {
                val read = record.read(buffer, 0, CHUNK)
                if (read <= 0) break
                val frame = if (read == CHUNK) buffer else buffer.copyOf(read)
                send(JSONObject().put("type", "input_audio_buffer.append").put("event_id", eventId())
                    .put("audio", Base64.getEncoder().encodeToString(frame)))
            }
        } finally {
            runCatching { record.stop() }
            record.release()
            this.record = null
        }
    }

    /** 解析服务端事件:收集每段定稿文本,会话关闭后统一回调。 */
    private fun readLoop(input: BufferedInputStream) {
        try {
            while (true) {
                val frame = readFrame(input) ?: break
                when (frame.first) {
                    1 -> {
                        val event = JSONObject(String(frame.second, Charsets.UTF_8))
                        when (event.optString("type")) {
                            "conversation.item.input_audio_transcription.completed" ->
                                finals.append(event.optString("transcript"))
                            "session.failed" -> fail(event.optJSONObject("error")?.optString("message") ?: "语音服务拒绝会话")
                            "session.closed" -> { done(); return }
                        }
                    }
                    8 -> { done(); return }
                }
            }
        } catch (_: Exception) {
            // 断连按已收到的定稿处理
        }
        done()
    }

    private fun readFrame(input: BufferedInputStream): Pair<Int, ByteArray>? {
        var first = input.read()
        val second = input.read()
        if (first < 0 || second < 0) return null
        first = first and 0x0F
        var length = second and 0x7F
        if (length == 126) {
            val hi = input.read()
            val lo = input.read()
            if (hi < 0 || lo < 0) return null
            length = hi shl 8 or lo
        } else if (length == 127) {
            var big = 0L
            repeat(8) { big = big shl 8 or input.read().toLong() }
            if (big > Int.MAX_VALUE) return null
            length = big.toInt()
        }
        val data = ByteArray(length)
        var filled = 0
        while (filled < length) {
            val n = input.read(data, filled, length - filled)
            if (n < 0) return null
            filled += n
        }
        return first to data
    }

    /** 客户端上行帧必须掩码;与读线程共用输出流需同步。 */
    @Synchronized
    private fun send(event: JSONObject) {
        try {
            val payload = event.toString().toByteArray(Charsets.UTF_8)
            val mask = ByteArray(4).also { SecureRandom().nextBytes(it) }
            var header = byteArrayOf(0x81.toByte())
            header += when {
                payload.size < 126 -> byteArrayOf((0x80 or payload.size).toByte())
                else -> byteArrayOf((0x80 or 126).toByte(), (payload.size shr 8).toByte(), payload.size.toByte())
            }
            val masked = ByteArray(payload.size)
            for (i in payload.indices) masked[i] = (payload[i].toInt() xor mask[i and 3].toInt()).toByte()
            val output = stream ?: return
            output.write(header)
            output.write(mask)
            output.write(masked)
            output.flush()
        } catch (_: Exception) {
            // 发送失败由读线程的断连兜底
        }
    }

    private fun done() {
        runCatching { socket?.close() }
        if (closer) return
        val text = finals.toString().trim()
        main.post { if (text.isNotEmpty()) onText(text) else onFail("没听清，请重试或键入答案") }
    }

    private fun fail(message: String) {
        if (closer) return
        main.post { onFail(message) }
    }
}
