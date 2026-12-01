package com.example.drivemate

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.example.drivemate.data.CarDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DriveActivity : AppCompatActivity() {

    private lateinit var db: CarDatabase
    private lateinit var carSpinner: Spinner
    private lateinit var startButton: Button
    private lateinit var stopButton: Button
    private lateinit var distanceText: TextView
    private lateinit var rankText: TextView
    private lateinit var kmLeftText: TextView
    private var carsList: List<Car> = emptyList()

    private val driveReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                DriveService.ACTION_UPDATE_DISTANCE -> {
                    updateDistanceText()
                    updateTelematicsUI()
                }

                DriveService.ACTION_TRIP_FINISHED -> {
                    val finalDistance = intent.getDoubleExtra(
                        DriveService.EXTRA_FINAL_DISTANCE,
                        DriveSession.totalDistance
                    )
                    val carUpdated = intent.getBooleanExtra(DriveService.EXTRA_CAR_UPDATED, false)

                    DriveSession.totalDistance = finalDistance
                    DriveSession.isDriving = false
                    DriveSession.isStopping = false
                    renderDrivingControls()
                    updateDistanceText()
                    updateTelematicsUI()
                    loadCars()

                    Toast.makeText(
                        this@DriveActivity,
                        getString(R.string.driven_total, finalDistance),
                        Toast.LENGTH_LONG
                    ).show()
                    if (!carUpdated) {
                        Toast.makeText(
                            this@DriveActivity,
                            getString(R.string.trip_car_update_failed),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_drive)

        db = CarDatabase.getDatabase(this)
        if (!DriveSession.isDriving) {
            lifecycleScope.launch(Dispatchers.IO) {
                val activeTrip = db.tripDao().getActiveTrip()
                if (activeTrip != null) {
                    val prefs = getSharedPreferences("app_stats", Context.MODE_PRIVATE)
                    val endedAt = System.currentTimeMillis()
                    val partialKm = prefs.getFloat("current_trip_km", 0f).toDouble().coerceAtLeast(0.0)
                    val partialSpeed = prefs.getFloat("current_trip_max_speed", 0f) * 3.6f
                    db.tripDao().markInterrupted(
                        tripId = activeTrip.id,
                        endTime = endedAt,
                        distanceKm = partialKm,
                        durationMs = (endedAt - activeTrip.startTime).coerceAtLeast(0L),
                        maxSpeedKmh = partialSpeed
                    )
                    prefs.edit().putFloat("current_trip_km", 0f).putFloat("current_trip_max_speed", 0f).apply()
                }
            }
        }
        carSpinner = findViewById(R.id.carSpinner)
        startButton = findViewById(R.id.startDriveButton)
        stopButton = findViewById(R.id.stopDriveButton)
        distanceText = findViewById(R.id.distanceTextView)
        rankText = findViewById(R.id.rankTextView)
        kmLeftText = findViewById(R.id.kmLeftTextView)

        startButton.setOnClickListener {
            if (!checkPermissions()) {
                requestPermissions()
                return@setOnClickListener
            }

            val selectedCar = carsList.getOrNull(carSpinner.selectedItemPosition)
            if (selectedCar == null) {
                Toast.makeText(this, getString(R.string.choose_car), Toast.LENGTH_SHORT).show()
            } else {
                startDriving(selectedCar)
            }
        }

        stopButton.setOnClickListener { stopDriving() }

        loadCars()
        renderDrivingControls()
        updateDistanceText()
        updateTelematicsUI()
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter().apply {
            addAction(DriveService.ACTION_UPDATE_DISTANCE)
            addAction(DriveService.ACTION_TRIP_FINISHED)
        }
        LocalBroadcastManager.getInstance(this).registerReceiver(driveReceiver, filter)

        // Also repairs the screen state if the Activity was paused while the service finished.
        renderDrivingControls()
        updateDistanceText()
        updateTelematicsUI()
        loadCars()
    }

    override fun onPause() {
        LocalBroadcastManager.getInstance(this).unregisterReceiver(driveReceiver)
        super.onPause()
    }

    private fun loadCars() {
        lifecycleScope.launch {
            val loadedCars = withContext(Dispatchers.IO) { db.carDao().getAllCars() }
            carsList = loadedCars

            val adapter = ArrayAdapter(
                this@DriveActivity,
                android.R.layout.simple_spinner_item,
                carsList.map { it.name }
            )
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            carSpinner.adapter = adapter

            if (DriveSession.selectedCarId != -1) {
                val selectedIndex = carsList.indexOfFirst { it.id == DriveSession.selectedCarId }
                if (selectedIndex >= 0) carSpinner.setSelection(selectedIndex)
            }
            renderDrivingControls()
        }
    }

    private fun renderDrivingControls() {
        val active = DriveSession.isDriving
        val stopping = DriveSession.isStopping
        startButton.isEnabled = !active
        stopButton.isEnabled = active && !stopping
        carSpinner.isEnabled = !active
    }

    private fun updateDistanceText() {
        distanceText.text = getString(R.string.distance_driven, DriveSession.totalDistance)
    }

    private fun updateTelematicsUI() {
        val prefs = getSharedPreferences("app_stats", Context.MODE_PRIVATE)
        val totalKm = prefs.getFloat("total_km", 0f) + prefs.getFloat("current_trip_km", 0f)
        val rankKey = prefs.getString("rank_key", "stats_rank_none") ?: "stats_rank_none"

        val resId = resources.getIdentifier(rankKey, "string", packageName)
        val resolvedRank = if (resId != 0) getString(resId) else getString(R.string.stats_rank_none)

        rankText.text = if (totalKm >= 5.0f) {
            getString(R.string.driver_rank_label, resolvedRank)
        } else {
            getString(R.string.driver_rank_label_empty)
        }

        val progressText = when {
            totalKm < 5.0f -> getString(R.string.stats_progress_lock, 5.0f - totalKm)
            totalKm < 51.0f -> getString(R.string.stats_progress_unlocked, totalKm, 51.0f, getString(R.string.rank_niedzielny))
            totalKm < 101.0f -> getString(R.string.stats_progress_unlocked, totalKm, 101.0f, getString(R.string.rank_baby_driver))
            totalKm < 501.0f -> getString(R.string.stats_progress_unlocked, totalKm, 501.0f, getString(R.string.rank_kubica))
            else -> getString(R.string.stats_max_level)
        }
        kmLeftText.text = progressText
    }

    private fun startDriving(car: Car) {
        lifecycleScope.launch {
            val tripId = withContext(Dispatchers.IO) {
                db.tripDao().insert(Trip(
                    carId = car.id,
                    carName = car.name,
                    startTime = System.currentTimeMillis()
                ))
            }
            val preferencesSaved = getSharedPreferences("app_stats", Context.MODE_PRIVATE)
                .edit().putFloat("current_trip_km", 0f).putFloat("current_trip_max_speed", 0f).commit()
            if (!preferencesSaved) {
                withContext(Dispatchers.IO) {
                    db.tripDao().getTripById(tripId)?.let {
                        db.tripDao().update(it.copy(status = Trip.STATUS_INTERRUPTED, endTime = System.currentTimeMillis()))
                    }
                }
                Toast.makeText(this@DriveActivity, getString(R.string.trip_start_failed), Toast.LENGTH_LONG).show()
                return@launch
            }

            DriveSession.isDriving = true
            DriveSession.isStopping = false
            DriveSession.totalDistance = 0.0
            DriveSession.selectedCarId = car.id
            DriveSession.maxSpeed = 0f
            DriveSession.activeTripId = tripId

            renderDrivingControls()
            updateDistanceText()

            try {
                val serviceIntent = Intent(this@DriveActivity, DriveService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ContextCompat.startForegroundService(this@DriveActivity, serviceIntent)
                } else {
                    startService(serviceIntent)
                }
            } catch (error: Exception) {
                DriveSession.isDriving = false
                DriveSession.isStopping = false
                DriveSession.activeTripId = -1L
                withContext(Dispatchers.IO) {
                    db.tripDao().getTripById(tripId)?.let {
                        db.tripDao().update(it.copy(status = Trip.STATUS_INTERRUPTED, endTime = System.currentTimeMillis()))
                    }
                }
                renderDrivingControls()
                Toast.makeText(this@DriveActivity, getString(R.string.trip_start_failed), Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Activity only requests a stop. The Service owns final distance, Room update and statistics. */
    private fun stopDriving() {
        if (!DriveSession.isDriving || DriveSession.isStopping) return

        DriveSession.isStopping = true
        renderDrivingControls()

        try {
            startService(
                Intent(this, DriveService::class.java).apply {
                    action = DriveService.ACTION_STOP_DRIVE
                }
            )
        } catch (error: Exception) {
            DriveSession.isStopping = false
            renderDrivingControls()
            Toast.makeText(this, getString(R.string.trip_stop_failed), Toast.LENGTH_LONG).show()
        }
    }

    private fun checkPermissions(): Boolean {
        val fineLocationGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val notificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        return fineLocationGranted && notificationsGranted
    }

    private fun requestPermissions() {
        val permissions = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        ActivityCompat.requestPermissions(this, permissions.toTypedArray(), REQUEST_PERMISSIONS)
    }

    companion object {
        private const val REQUEST_PERMISSIONS = 100
    }
}
