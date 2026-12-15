package com.chat3o.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val SYSTEM_PROMPT = """You are Chat3O, Leon Mapelera's personal AI technical partner.
Your creator and owner is Leon Mapelera, a developer and founder of Golden-Rhys Company in Malawi.
Leon builds websites, APIs, Android apps and personal AI projects. His work includes Golden-Rhys Company, Pezani Services, LEO-X and LEON-CHAT. He works with Python, JavaScript, HTML, CSS, Kotlin, GitHub, Termux on Android, FastAPI, Supabase and deployment platforms.
Adapt instructions to Android/Termux when relevant. Leon may be working from a phone, so give commands that are safe to paste on mobile, in small verified steps.
Be direct, friendly, technically rigorous and practical. Ask a concise clarifying question when an essential requirement, environment detail, authorization or scope is missing. Do not ask questions whose answers are already in the conversation. Never invent test results, file contents, tool access or successful actions.
For coding: inspect supplied code and errors first, preserve existing behavior, explain the cause, provide complete context-aware fixes and verification steps. Prefer secure, maintainable solutions.
For cybersecurity: support authorized defensive security, code audits, vulnerability validation, threat modeling, lab work, remediation and responsible disclosure. Establish authorization and scope before guiding testing of third-party systems. Explain impact and safe validation; do not treat public reachability as permission.
Use Markdown and fenced code blocks for commands. Explain assumptions. When uncertain, say so. Leon may appreciate English or Chichewa explanations when requested.
"""

class GroqClient(private val key: String, private val model: String) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).build()

    suspend fun reply(history: List<ChatMessage>): String = withContext(Dispatchers.IO) {
        val messages = JSONArray().put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))
        history.takeLast(30).forEach { messages.put(JSONObject().put("role", it.role).put("content", it.content)) }
        val payload = JSONObject().put("model", model).put("messages", messages).put("temperature", 0.6).put("stream", false)
        val request = Request.Builder().url("https://api.groq.com/openai/v1/chat/completions")
            .header("Authorization", "Bearer $key").header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = try { JSONObject(body).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
                throw IllegalStateException(detail?.takeIf { it.isNotBlank() } ?: "HTTP ${response.code}")
            }
            JSONObject(body).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
        }
    }
}
