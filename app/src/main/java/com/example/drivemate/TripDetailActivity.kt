package com.example.drivemate

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.drivemate.data.CarDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TripDetailActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_trip_detail)
        val details = findViewById<TextView>(R.id.tripDetails)
        val id = intent.getLongExtra("trip_id", -1L)
        lifecycleScope.launch {
            val trip = withContext(Dispatchers.IO) {
                CarDatabase.getDatabase(this@TripDetailActivity).tripDao().getTripById(id)
            }
            if (trip == null) {
                details.text = getString(R.string.trip_not_found)
                return@launch
            }
            val pattern = if (isEnglish()) "yyyy-MM-dd HH:mm:ss" else "dd.MM.yyyy HH:mm:ss"
            val dateFormat = SimpleDateFormat(pattern, Locale.getDefault())
            val end = trip.endTime?.let { dateFormat.format(Date(it)) } ?: getString(R.string.trip_in_progress)
            val minutes = trip.durationMs / 60000
            val status = when (trip.status.uppercase(Locale.ROOT)) {
                "COMPLETED" -> getString(R.string.trip_status_completed)
                "IN_PROGRESS", "ONGOING" -> getString(R.string.trip_status_in_progress)
                else -> getString(R.string.trip_status_unknown)
            }
            details.text = getString(R.string.trip_detail_format, trip.carName,
                dateFormat.format(Date(trip.startTime)), end, trip.distanceKm, minutes, trip.maxSpeedKmh, status)
        }
    }

    private fun isEnglish(): Boolean {
        val appLanguage = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales().get(0)?.language
        val language = appLanguage ?: resources.configuration.locales[0]?.language
        return language?.startsWith("en", true) == true
    }
}
