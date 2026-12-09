package com.example.drivemate.ai

import android.os.Bundle
import android.text.InputType
import androidx.appcompat.app.AlertDialog
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.lifecycle.lifecycleScope
import com.example.drivemate.R
import com.example.drivemate.data.CarDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class ChatActivity : AppCompatActivity() {
    private lateinit var transcript: TextView
    private lateinit var question: EditText
    private lateinit var send: Button
    private lateinit var progress: ProgressBar
    private lateinit var provider: Spinner
    private lateinit var useRag: CheckBox
    private val conversationId = "main"
    private var chatHistory = JSONArray()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_chat)
        transcript = findViewById(R.id.chatTranscript)
        question = findViewById(R.id.chatQuestion)
        send = findViewById(R.id.chatSend)
        findViewById<Button>(R.id.chatClear).setOnClickListener { confirmClearConversation() }
        findViewById<Button>(R.id.chatServer).setOnClickListener { showBackendSettings() }
        progress = findViewById(R.id.chatProgress)
        provider = findViewById(R.id.aiProvider)
        useRag = findViewById(R.id.chatUseRag)

        val historyPrefs = getSharedPreferences("ai_chat_history", MODE_PRIVATE)
        runCatching {
            val saved = JSONArray(historyPrefs.getString("messages", "[]"))
            for (i in 0 until saved.length()) {
                val item = saved.optJSONObject(i) ?: continue
                val role = item.optString("role")
                val content = item.optString("content")
                if ((role == "user" || role == "assistant") && content.isNotBlank()) {
                    chatHistory.put(JSONObject().put("role", role).put("content", content))
                }
            }
        }
        renderConversation()

        provider.adapter = ArrayAdapter(
            this,
            R.layout.spinner_item,
            resources.getStringArray(R.array.chat_provider_options).toList()
        ).apply {
            setDropDownViewResource(R.layout.spinner_dropdown_item)
        }
        val prefs = getSharedPreferences("ai_settings", MODE_PRIVATE)
        useRag.isChecked = prefs.getBoolean("use_rag", false)
        useRag.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("use_rag", checked).apply()
        }
        val selectedProvider = prefs.getString("provider", "auto")
        provider.setSelection(when (selectedProvider) {
            "ollama" -> 1
            "gemini" -> 2
            else -> 0
        })
        provider.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                prefs.edit().putString("provider", listOf("auto", "ollama", "gemini")[position]).apply()
            }
        }
        send.setOnClickListener { sendMessage() }
    }

    private fun showBackendSettings() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
            setText(AiConfig.getBaseUrl(this@ChatActivity))
            hint = "http://192.168.1.73:8000"
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.ai_backend_url_title)
            .setMessage(R.string.ai_backend_url_hint)
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                if (AiConfig.saveBaseUrl(this, input.text.toString())) {
                    Toast.makeText(this, R.string.ai_backend_url_saved, Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, R.string.ai_backend_url_invalid, Toast.LENGTH_LONG).show()
                }
            }
            .show()
    }

    private fun confirmClearConversation() {
        AlertDialog.Builder(this)
            .setTitle(R.string.chat_clear_title)
            .setMessage(R.string.chat_clear_confirm)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.chat_clear) { _, _ ->
                chatHistory = JSONArray()
                val prefs = getSharedPreferences("ai_chat_history", MODE_PRIVATE)
                prefs.edit().putString("messages", "[]").remove("last_provider").apply()
                renderConversation()
            }
            .show()
    }

    private fun renderConversation() {
        if (chatHistory.length() == 0) {
            transcript.text = getString(R.string.chat_welcome)
            return
        }
        transcript.text = buildString {
            for (i in 0 until chatHistory.length()) {
                val item = chatHistory.optJSONObject(i) ?: continue
                val role = item.optString("role")
                val content = item.optString("content")
                if (content.isBlank()) continue
                if (isNotEmpty()) append("\n\n")
                append(if (role == "user") getString(R.string.chat_you) else getString(R.string.chat_assistant_name))
                append(": ")
                append(content)
            }
        }
    }

    private fun sendMessage() {
        val text = question.text.toString().trim()
        if (text.isEmpty()) return
        val selected = listOf("auto", "ollama", "gemini").getOrElse(provider.selectedItemPosition) { "auto" }
        val previousHistory = recentHistory(chatHistory, 12)
        val selectedRag = useRag.isChecked
        chatHistory.put(JSONObject().put("role", "user").put("content", text))
        renderConversation()
        saveConversation()
        question.text.clear()
        send.isEnabled = false
        progress.visibility = View.VISIBLE

        lifecycleScope.launch {
            val answer = runCatching {
                withContext(Dispatchers.IO) {
                    val db = CarDatabase.getDatabase(this@ChatActivity)
                    val cars = db.carDao().getAllCars()
                    val trips = db.tripDao().getAllTrips()
                    val carsJson = JSONArray().apply {
                        cars.forEach { c ->
                            put(JSONObject().put("id", c.id).put("name", c.name).put("mileage", c.mileage)
                                .put("oilChangeMileage", c.oilChangeMileage).put("oilIntervalKm", c.oilIntervalKm)
                                .put("inspectionIntervalMonths", c.inspectionIntervalMonths)
                                .put("lastInspectionDate", c.lastInspectionDate)
                                .put("lastOilNotificationDate", c.lastOilNotificationDate)
                                .put("lastInspectionNotificationDate", c.lastInspectionNotificationDate)
                                .put("engineLevel", c.engineLevel)
                                .put("suspensionLevel", c.suspensionLevel)
                                .put("hasNitro", c.hasNitro))
                        }
                    }
                    val tripsJson = JSONArray().apply {
                        trips.forEach { t ->
                            put(JSONObject().put("id", t.id).put("carId", t.carId).put("carName", t.carName)
                                .put("startTime", t.startTime).put("endTime", t.endTime)
                                .put("distanceKm", t.distanceKm).put("durationMs", t.durationMs)
                                .put("maxSpeedKmh", t.maxSpeedKmh).put("status", t.status))
                        }
                    }
                    AiChatApi.ask(text, currentLanguage(), selected, carsJson, tripsJson,
                        conversationId, previousHistory, AiConfig.getBaseUrl(this@ChatActivity), useRag = selectedRag)
                }
            }
            answer.onSuccess { result ->
                chatHistory.put(JSONObject().put("role", "assistant").put("content", result.answer))
                renderConversation()
                val actualProvider = providerDisplayName(result.provider)
                transcript.append("\n\n${getString(R.string.chat_provider_used, actualProvider)}")
                result.model?.takeIf { it.isNotBlank() }?.let {
                    transcript.append("\n${getString(R.string.chat_model_used, it)}")
                }
                if (result.fallbackUsed) {
                    val requestedProvider = providerDisplayName(result.requestedProvider ?: selected)
                    transcript.append("\n${getString(R.string.chat_provider_fallback, requestedProvider, actualProvider)}")
                }
                if (result.ragUsed) {
                    transcript.append("\n${getString(R.string.chat_rag_sources, result.ragSources.joinToString())}")
                } else if (result.contextWarnings.any { it.contains("RAG", ignoreCase = true) }) {
                    transcript.append("\n${getString(R.string.chat_rag_unavailable)}")
                }
                if (result.toolsUsed.isNotEmpty()) {
                    transcript.append("\n\n${getString(R.string.chat_tools_label)}: ${result.toolsUsed.joinToString()}")
                }
                getSharedPreferences("ai_chat_history", MODE_PRIVATE).edit()
                    .putString("last_provider", result.provider).apply()
            }.onFailure { error ->
                transcript.append("\n\n${getString(R.string.chat_assistant_name)}: ")
                transcript.append(getString(R.string.chat_backend_error))
                error.message?.takeIf { it.isNotBlank() }?.let { transcript.append("\n$it") }
            }
            saveConversation()
            send.isEnabled = true
            progress.visibility = View.GONE
        }
    }

    private fun providerDisplayName(value: String): String = when (value.lowercase()) {
        "ollama" -> "Ollama"
        "gemini" -> "Gemini"
        "auto" -> getString(R.string.chat_provider_auto)
        else -> value
    }

    private fun recentHistory(source: JSONArray, limit: Int): JSONArray {
        val result = JSONArray()
        val start = maxOf(0, source.length() - limit)
        for (index in start until source.length()) {
            source.optJSONObject(index)?.let { result.put(JSONObject(it.toString())) }
        }
        return result
    }

    private fun saveConversation() {
        getSharedPreferences("ai_chat_history", MODE_PRIVATE).edit()
            .putString("messages", chatHistory.toString())
            .apply()
    }

    override fun onPause() {
        saveConversation()
        super.onPause()
    }

    private fun currentLanguage(): String {
        val app = AppCompatDelegate.getApplicationLocales().get(0)?.language
        val lang = app ?: resources.configuration.locales[0]?.language
        return if (lang?.startsWith("en", true) == true) "en" else "pl"
    }
}
