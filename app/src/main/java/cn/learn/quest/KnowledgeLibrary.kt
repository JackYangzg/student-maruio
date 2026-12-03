package cn.learn.quest

import android.content.res.AssetManager
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

class KnowledgeLibrary(private val assets: AssetManager) {
    private fun readPack(name: String): List<JSONObject> {
        return try {
            val bytes = assets.open("$name.json").use { it.readBytes() }
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            val expected = assets.open("$name.sha256").bufferedReader().use { it.readText().trim() }
            if (digest == expected) JSONArray(String(bytes, Charsets.UTF_8)).objects() else emptyList()
        } catch (_: java.io.IOException) {
            emptyList()
        } catch (_: org.json.JSONException) {
            emptyList()
        }
    }
    val demo by lazy { readPack("practice") }
    private val study by lazy { readPack("knowledge") }
    private val school by lazy { readPack("catalog") }
    val books by lazy { study + school }
    val levels by lazy {
        demo + study.flatMap { it.getJSONArray("levels").objects() } +
            school.flatMap { it.getJSONArray("levels").objects() }.filter { it.getString("status") == "已开放" }
    }
}
