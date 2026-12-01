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
            val trips = withContext(Dispatchers.IO) { CarDatabase.getDatabase(this@TripHistoryActivity).tripDao().getAllTrips() }
            empty.visibility = if (trips.isEmpty()) View.VISIBLE else View.GONE
            list.adapter = ArrayAdapter(this@TripHistoryActivity, android.R.layout.simple_list_item_1,
                trips.map { trip ->
                    val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(trip.startTime))
                    "$date • ${trip.carName} • %.2f km • ${trip.status}".format(Locale.getDefault(), trip.distanceKm)
                })
            list.setOnItemClickListener { _, _, position, _ ->
                startActivity(Intent(this@TripHistoryActivity, TripDetailActivity::class.java).putExtra("trip_id", trips[position].id))
            }
        }
    }
}
