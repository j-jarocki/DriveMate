package com.example.drivemate.ai

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Konfiguracja backendu. Telefon łączy się z backendem ASUS przez Tailscale. */
object AiConfig {
    const val BASE_URL = "http://100.99.64.40:8000"
    const val API_KEY = "" // optional; APK value is not a secret
    private const val PREFS = "ai_settings"
    private const val BACKEND_URL_KEY = "backend_url"
    private const val LEGACY_LAN_BASE_URL = "http://192.168.1.73:8000"

    fun getBaseUrl(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.getString(BACKEND_URL_KEY, null)?.trim()?.trimEnd('/')

        // Migrate the previously used LAN address without overwriting custom server URLs.
        if (saved == LEGACY_LAN_BASE_URL) {
            prefs.edit().putString(BACKEND_URL_KEY, BASE_URL).apply()
            return BASE_URL
        }

        return saved?.takeIf { validateBaseUrl(it) } ?: BASE_URL
    }

    fun validateBaseUrl(value: String): Boolean {
        return try {
            val uri = Uri.parse(value.trim())
            (uri.scheme == "http" || uri.scheme == "https") &&
                !uri.host.isNullOrBlank() && uri.userInfo == null &&
                uri.query == null && uri.fragment == null &&
                (uri.path.isNullOrEmpty() || uri.path == "/")
        } catch (_: Exception) { false }
    }

    fun saveBaseUrl(context: Context, value: String): Boolean {
        val normalized = value.trim().trimEnd('/')
        if (!validateBaseUrl(normalized)) return false
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(BACKEND_URL_KEY, normalized).apply()
        return true
    }
}

data class RoadWarning(val code: String, val severity: String, val hourOffset: Int, val message: String, val advice: String)

data class AiAnswer(val answer: String, val warnings: List<RoadWarning>, val source: String, val weatherOk: Boolean)

/** Prosty klient REST bez dodatkowych zależności (HttpURLConnection + org.json). Wołać z Dispatchers.IO. */
object AiApi {
    fun ask(latitude: Double, longitude: Double, question: String, hours: Int = 3, language: String = "pl", provider: String = "auto", baseUrl: String = AiConfig.BASE_URL): AiAnswer {
        val body = JSONObject()
            .put("latitude", latitude).put("longitude", longitude)
            .put("question", question)
            .put("hours", hours)
            .put("language", if (language.lowercase().startsWith("en")) "en" else "pl")
            .toString()
        val conn = (URL(baseUrl.trimEnd('/') + "/ask").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10000
            readTimeout = 180000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (AiConfig.API_KEY.isNotEmpty()) setRequestProperty("X-API-Key", AiConfig.API_KEY)
            setRequestProperty("X-AI-Provider", provider.lowercase())
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw java.io.IOException("HTTP $code")
            return parse(text)
        } finally {
            conn.disconnect()
        }
    }

    fun parse(json: String): AiAnswer {
        val o = JSONObject(json)
        val arr = o.optJSONArray("warnings")
        val warnings = buildList {
            if (arr != null) for (i in 0 until arr.length()) {
                val w = arr.getJSONObject(i)
                add(RoadWarning(w.getString("code"), w.getString("severity"), w.optInt("hour_offset"),
                    w.getString("message"), w.optString("advice")))
            }
        }
        return AiAnswer(o.getString("answer"), warnings, o.optString("source", "rules"), o.optBoolean("weather_ok", false))
    }
}


data class ChatAnswer(val answer: String, val provider: String, val toolsUsed: List<String>, val conversationId: String, val model: String? = null, val requestedProvider: String? = null, val fallbackUsed: Boolean = false, val ragUsed: Boolean = false, val ragSources: List<String> = emptyList(), val contextWarnings: List<String> = emptyList())

object AiChatApi {
    fun ask(question: String, language: String, provider: String, cars: org.json.JSONArray,
            trips: org.json.JSONArray, conversationId: String = "main",
            history: org.json.JSONArray = org.json.JSONArray(),
            baseUrl: String = AiConfig.BASE_URL, useRag: Boolean = false): ChatAnswer {
        val appData = JSONObject().put("cars", cars).put("trips", trips)
        val body = JSONObject()
            .put("question", question)
            .put("language", language)
            .put("provider", provider.lowercase())
            .put("conversation_id", conversationId)
            .put("app_data", appData)
            .put("history", history)
            .put("use_rag", useRag)
        val conn = (URL(baseUrl.trimEnd('/') + "/chat").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10000
            readTimeout = 240000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (AiConfig.API_KEY.isNotEmpty()) setRequestProperty("X-API-Key", AiConfig.API_KEY)
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw java.io.IOException("HTTP $code: $response")
            val json = JSONObject(response)
            val tools = json.optJSONArray("tools_used")
            val used = buildList { if (tools != null) for (i in 0 until tools.length()) add(tools.getString(i)) }
            val ragSources = json.optJSONArray("rag_sources")
            val sources = buildList { if (ragSources != null) for (i in 0 until ragSources.length()) add(ragSources.getString(i)) }
            val warnings = json.optJSONArray("context_warnings")
            val contextWarnings = buildList { if (warnings != null) for (i in 0 until warnings.length()) add(warnings.getString(i)) }
            return ChatAnswer(json.getString("answer"), json.optString("provider"), used, json.optString("conversation_id"),
                json.optString("model").takeIf { it.isNotBlank() },
                json.optString("requested_provider").takeIf { it.isNotBlank() },
                json.optBoolean("fallback_used", false), json.optBoolean("rag_used", false), sources, contextWarnings)
        } finally {
            conn.disconnect()
        }
    }
}
