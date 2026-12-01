package com.example.drivemate

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.ListView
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

class TripHistoryActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_trip_history)
        val list = findViewById<ListView>(R.id.tripList)
        val empty = findViewById<TextView>(R.id.tripEmpty)
        lifecycleScope.launch {
            val trips = withContext(Dispatchers.IO) {
                CarDatabase.getDatabase(this@TripHistoryActivity).tripDao().getAllTrips()
            }
            empty.visibility = if (trips.isEmpty()) View.VISIBLE else View.GONE
            val datePattern = if (isEnglish()) "yyyy-MM-dd HH:mm" else "dd.MM.yyyy HH:mm"
            list.adapter = ArrayAdapter(this@TripHistoryActivity, android.R.layout.simple_list_item_1,
                trips.map { trip ->
                    val date = SimpleDateFormat(datePattern, Locale.getDefault()).format(Date(trip.startTime))
                    val status = when (trip.status.uppercase(Locale.ROOT)) {
                        "COMPLETED" -> getString(R.string.trip_status_completed)
                        "IN_PROGRESS", "ONGOING" -> getString(R.string.trip_status_in_progress)
                        else -> getString(R.string.trip_status_unknown)
                    }
                    "$date • ${trip.carName} • ${"%.2f".format(Locale.getDefault(), trip.distanceKm)} km • $status"
                })
            list.setOnItemClickListener { _, _, position, _ ->
                startActivity(Intent(this@TripHistoryActivity, TripDetailActivity::class.java)
                    .putExtra("trip_id", trips[position].id))
            }
        }
    }

    private fun isEnglish(): Boolean {
        val appLanguage = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales().get(0)?.language
        val language = appLanguage ?: resources.configuration.locales[0]?.language
        return language?.startsWith("en", true) == true
    }
}
