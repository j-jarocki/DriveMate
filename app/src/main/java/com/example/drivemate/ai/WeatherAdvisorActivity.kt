package com.example.drivemate.ai

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.drivemate.R
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Ekran "Asystent pogodowy": pobiera jednorazową lokalizację i pyta backend (/ask). */
class WeatherAdvisorActivity : AppCompatActivity() {

    private lateinit var questionEdit: EditText
    private lateinit var askButton: Button
    private lateinit var progress: ProgressBar
    private lateinit var resultText: TextView
    private lateinit var provider: Spinner

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) requestAdvice() else resultText.setText(R.string.ai_need_location)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_weather_advisor)
        questionEdit = findViewById(R.id.aiQuestion)
        askButton = findViewById(R.id.aiAskButton)
        progress = findViewById(R.id.aiProgress)
        resultText = findViewById(R.id.aiResult)
        provider = findViewById(R.id.weatherAiProvider)
        provider.adapter = ArrayAdapter(
            this,
            R.layout.spinner_item,
            resources.getStringArray(R.array.chat_provider_options).toList()
        ).apply {
            setDropDownViewResource(R.layout.spinner_dropdown_item)
        }
        val prefs = getSharedPreferences("ai_settings", MODE_PRIVATE)
        provider.setSelection(when (prefs.getString("provider", "auto")) {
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

        askButton.setOnClickListener {
            val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            if (granted) requestAdvice() else permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    private fun setLoading(loading: Boolean) {
        progress.visibility = if (loading) View.VISIBLE else View.GONE
        askButton.isEnabled = !loading
    }

    @Suppress("MissingPermission") // sprawdzone w askButton / permissionLauncher
    private fun requestAdvice() {
        setLoading(true)
        val request = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_BALANCED_POWER_ACCURACY)
            .setMaxUpdateAgeMillis(60_000)
            .setDurationMillis(10_000)
            .build()
        LocationServices.getFusedLocationProviderClient(this).getCurrentLocation(request, null)
            .addOnSuccessListener { loc ->
                if (loc == null) { setLoading(false); resultText.setText(R.string.ai_no_location); return@addOnSuccessListener }
                query(loc.latitude, loc.longitude)
            }
            .addOnFailureListener { setLoading(false); resultText.setText(R.string.ai_no_location) }
    }

    private fun currentAppLanguage(): String {
        val selectedLanguage = AppCompatDelegate.getApplicationLocales()
            .get(0)?.language

        if (!selectedLanguage.isNullOrBlank()) {
            return if (selectedLanguage.startsWith("en", ignoreCase = true)) "en" else "pl"
        }

        val systemLanguage = resources.configuration.locales[0]?.language
        return if (systemLanguage.equals("en", ignoreCase = true)) "en" else "pl"
    }

    private fun query(lat: Double, lon: Double) {
        lifecycleScope.launch {
            val text = try {
                val selectedProvider = listOf("auto", "ollama", "gemini").getOrElse(provider.selectedItemPosition) { "auto" }
                val a = withContext(Dispatchers.IO) { AiApi.ask(lat, lon, questionEdit.text.toString().trim(), language = currentAppLanguage(), provider = selectedProvider, baseUrl = AiConfig.getBaseUrl(this@WeatherAdvisorActivity)) }
                format(a)
            } catch (e: Exception) {
                getString(R.string.ai_network_error)
            }
            resultText.text = text
            setLoading(false)
        }
    }

    private fun format(a: AiAnswer): String = buildString {
        val providerName = when (a.source.lowercase()) {
            "ollama" -> "Ollama"
            "gemini" -> "Gemini"
            else -> a.source
        }
        append(getString(R.string.ai_provider_used, providerName))
        append("\n\n")
        append(a.answer)
        if (a.warnings.isNotEmpty()) {
            append("\n\n")
            a.warnings.forEach { w ->
                val icon = if (w.severity == "high") "⚠️" else "•"
                append("$icon ${w.message}\n")
                if (w.advice.isNotBlank()) append("   ${w.advice}\n")
            }
        }
        if (!a.weatherOk) append("\n").append(getString(R.string.ai_no_forecast))
    }.trim()
}
