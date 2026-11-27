package com.example.dlsbot

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Hỏi Gemini nên chọn bài tấn công nào. Lỗi mạng/hết hạn mức thì trả null, bot tự chọn offline. */
class Gemini(private val cfg: Config) {

    suspend fun suggest(s: State, options: List<Play>): String? = withContext(Dispatchers.IO) {
        val key = cfg.apiKey
        if (key.isBlank() || options.isEmpty()) return@withContext null

        val prompt = buildString {
            append("Bạn là huấn luyện viên bóng đá (game Dream League Soccer). Chọn ĐÚNG MỘT bài tấn công hợp nhất.\n")
            append("Toạ độ đã quy theo hướng tấn công: x từ 0 (khung thành nhà) đến 1 (khung thành đối thủ); y từ 0 (mép trên) đến 1 (mép dưới).\n")
            append("Bóng: x=%.2f, y=%.2f. Đối thủ sát bóng: %d. Đối thủ chắn phía trước: %d.\n".format(s.bx, s.by, s.crowd, s.aheadOpp))
            append("Các bài có thể dùng:\n")
            options.forEach { append("- ${it.id}: ${it.desc}\n") }
            append("Chỉ trả về JSON dạng {\"play\":\"ID\"} với ID lấy từ danh sách trên.")
        }
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", JSONObject().put("temperature", 0.8).put("responseMimeType", "application/json"))

        try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/${cfg.model}:generateContent")
            val c = url.openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 4000
            c.readTimeout = 6000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("x-goog-api-key", key)
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            if (c.responseCode !in 200..299) return@withContext null
            val resp = c.inputStream.bufferedReader().use { it.readText() }
            val txt = JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
            val clean = txt.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val id = JSONObject(clean).optString("play")
            options.firstOrNull { it.id == id }?.id
        } catch (e: Exception) {
            null
        }
    }
}
