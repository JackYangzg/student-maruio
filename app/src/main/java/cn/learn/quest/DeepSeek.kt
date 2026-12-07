package cn.learn.quest

import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** DeepSeek 调用封装：密钥在构建时从 .env.local 注入 BuildConfig，应用内没有任何配置入口。 */
internal object DeepSeek {
    fun forestLessons(prompt:String):String? = chat(JSONArray().put(JSONObject().put("role","user").put("content",prompt)),1000,0.3)

    fun ready() = BuildConfig.DEEPSEEK_KEY.isNotBlank()

    /** 发送一次对话，返回首条回复文本；网络或解析失败返回 null。必须在后台线程调用。 */
    private fun chat(messages: JSONArray, maxTokens: Int, temperature: Double): String? = runCatching {
        if (!ready()) return null
        val connection = URL("https://api.deepseek.com/chat/completions").openConnection() as HttpsURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 8000
            connection.readTimeout = 30000
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer ${BuildConfig.DEEPSEEK_KEY}")
            connection.setRequestProperty("Content-Type", "application/json")
            val payload = JSONObject().put("model", BuildConfig.DEEPSEEK_MODEL)
                .put("max_tokens", maxTokens).put("temperature", temperature).put("messages", messages)
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode !in 200..299) return@runCatching null
            val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            json.getJSONArray("choices").getJSONObject(0).getJSONObject("message")
                .getString("content").trim().ifEmpty { null }
        } finally { connection.disconnect() }
    }.getOrNull()

    /** 流式生成给小学生的中文短故事:每段文本经 onDelta 回调(IO 线程),返回全文;失败返回 null。 */
    fun storyStream(prompt: String, onDelta: (String) -> Unit): String? = runCatching {
        if (!ready()) return null
        val connection = URL("https://api.deepseek.com/chat/completions").openConnection() as HttpsURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 8000
            connection.readTimeout = 30000
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer ${BuildConfig.DEEPSEEK_KEY}")
            connection.setRequestProperty("Content-Type", "application/json")
            val payload = JSONObject().put("model", BuildConfig.DEEPSEEK_MODEL).put("max_tokens", 1200)
                .put("stream", true)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode !in 200..299) return@runCatching null
            val full = StringBuilder()
            java.io.BufferedReader(java.io.InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    val delta = runCatching {
                        JSONObject(data).getJSONArray("choices").getJSONObject(0)
                            .getJSONObject("delta").optString("content")
                    }.getOrNull() ?: continue
                    if (delta.isNotEmpty()) { full.append(delta); onDelta(delta) }
                }
            }
            full.toString().ifEmpty { null }
        } finally { connection.disconnect() }
    }.getOrNull()

    /**
     * 判断填空作答与标准答案是否语义等价（如“三十二点四”对“32.4”）。
     * 返回 true/false；网络失败或回复不含“对/错”时返回 null，调用方回退本地匹配。
     */
    fun judge(question: String, answer: String, student: String): Boolean? {
        val system = "你是小学作业判题老师。只依据题意判断学生的作答与标准答案是否语义等价，" +
            "等价写法也算对（例如数字的汉字写法、等价单位或同义表述）。只回复一个字：对 或 错。"
        val user = "题目：$question\n标准答案：$answer\n学生作答：$student"
        val reply = chat(
            JSONArray()
                .put(JSONObject().put("role", "system").put("content", system))
                .put(JSONObject().put("role", "user").put("content", user)),
            8, 0.0) ?: return null
        return when {
            reply.startsWith("对") -> true
            reply.startsWith("错") -> false
            else -> null
        }
    }
}
