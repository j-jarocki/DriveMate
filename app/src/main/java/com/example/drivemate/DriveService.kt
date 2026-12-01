package com.example.drivemate

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.room.withTransaction
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.example.drivemate.data.CarDatabase
import com.example.drivemate.scoring.DistanceRank
import com.example.drivemate.scoring.DrivingScore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

/** Dane bieżącego przejazdu współdzielone przez Activity i Service w jednym procesie. */
object DriveSession {
    @Volatile var isDriving: Boolean = false
    @Volatile var isStopping: Boolean = false
    @Volatile var totalDistance: Double = 0.0
    @Volatile var selectedCarId: Int = -1
    @Volatile var maxSpeed: Float = 0f
    @Volatile var activeTripId: Long = -1L
}

class DriveService : Service(), SensorEventListener {

    companion object {
        const val ACTION_STOP_DRIVE = "com.example.drivemate.action.STOP_DRIVE"
        const val ACTION_UPDATE_DISTANCE = "com.example.drivemate.action.UPDATE_DISTANCE"
        const val ACTION_TRIP_FINISHED = "com.example.drivemate.action.TRIP_FINISHED"

        const val EXTRA_FINAL_DISTANCE = "extra_final_distance"
        const val EXTRA_CAR_UPDATED = "extra_car_updated"
        const val EXTRA_CAR_ID = "extra_car_id"
    }

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var sensorManager: SensorManager
    private var accelSensor: Sensor? = null
    private var locationCallback: LocationCallback? = null
    private var lastLocation: Location? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var penalties = 0
    private var lastPenaltyTime = 0L
    private var stopRequested = false
    private var finalizationStarted = false

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        accelSensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_DRIVE) {
            requestStop(startId)
            return START_NOT_STICKY
        }

        // A null intent can be delivered after process recreation. Do not start a phantom trip.
        if (!DriveSession.isDriving || DriveSession.isStopping) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, DriveActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, "drive_channel")
            .setContentTitle("DriveMate")
            .setContentText(getString(R.string.driving_in_progress))
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .build()

        startForeground(3, notification)

        // The user can start a new trip immediately after the previous completion broadcast.
        if (finalizationStarted) {
            stopRequested = false
            finalizationStarted = false
            penalties = 0
            lastPenaltyTime = 0L
        }

        // A service restart must not register a second GPS callback.
        if (locationCallback == null) {
            lastLocation = null
            startLocationUpdates()
        }
        return START_NOT_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "drive_channel",
                "Drive",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        if (!DriveSession.isDriving || DriveSession.isStopping) return

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 3000L).build()
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                if (!DriveSession.isDriving || DriveSession.isStopping) return

                for (location in result.locations) {
                    // Poor GPS fixes are ignored completely; they must not affect distance or speed.
                    if (location.hasAccuracy() && location.accuracy > 30f) continue

                    if (location.hasSpeed() && location.speed >= 0f && location.speed > DriveSession.maxSpeed) {
                        DriveSession.maxSpeed = location.speed
                        persistCurrentTripDistance()
                    }

                    val previous = lastLocation
                    if (previous != null) {
                        val distanceMeters = previous.distanceTo(location)
                        // Ignore stationary GPS drift. Keep the previous point so slow movement accumulates.
                        if (distanceMeters < 5f) continue

                        val elapsedSeconds =
                            (location.elapsedRealtimeNanos - previous.elapsedRealtimeNanos) / 1_000_000_000.0
                        if (elapsedSeconds <= 0.0 || distanceMeters / elapsedSeconds > 70.0) {
                            // Re-anchor after an impossible GPS jump instead of adding it to the trip.
                            lastLocation = location
                            continue
                        }

                        DriveSession.totalDistance += distanceMeters / 1000.0
                        persistCurrentTripDistance()
                        LocalBroadcastManager.getInstance(this@DriveService)
                            .sendBroadcast(Intent(ACTION_UPDATE_DISTANCE))
                    }
                    lastLocation = location
                }
            }
        }

        locationCallback = callback
        fusedLocationClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
            .addOnFailureListener {
                if (locationCallback === callback) locationCallback = null
            }
    }

    /** Keep SharedPreferences in step with the single authoritative in-memory distance value. */
    private fun persistCurrentTripDistance() {
        getSharedPreferences("app_stats", Context.MODE_PRIVATE)
            .edit()
            .putFloat("current_trip_km", DriveSession.totalDistance.toFloat())
            .putFloat("current_trip_max_speed", DriveSession.maxSpeed)
            .apply()
    }

    /** Stop GPS first. Its completion callback is the barrier before the final distance is read. */
    private fun requestStop(startId: Int) {
        if (stopRequested || finalizationStarted) return
        stopRequested = true

        DriveSession.isStopping = true
        val callback = locationCallback
        locationCallback = null

        if (callback == null) {
            finalizeTrip(startId)
            return
        }

        try {
            fusedLocationClient.removeLocationUpdates(callback)
                .addOnCompleteListener { finalizeTrip(startId) }
        } catch (_: SecurityException) {
            // We still have to close and persist the session if Android revoked location access.
            finalizeTrip(startId)
        }
    }

    private fun finalizeTrip(startId: Int) {
        if (finalizationStarted) return
        finalizationStarted = true

        // No more GPS callbacks are accepted after isStopping was set and updates were removed.
        val finalDistanceKm = DriveSession.totalDistance.coerceAtLeast(0.0)
        val finalCarId = DriveSession.selectedCarId
        val finalPenalties = penalties
        val finalMaxSpeed = DriveSession.maxSpeed

        serviceScope.launch {
            val carUpdated = withContext(Dispatchers.IO) {
                runCatching {
                    val database = CarDatabase.getDatabase(applicationContext)
                    database.withTransaction {
                        val tripId = DriveSession.activeTripId
                        val trip = if (tripId != -1L) database.tripDao().getTripById(tripId) else null
                        if (trip == null || trip.status != Trip.STATUS_IN_PROGRESS) {
                            false
                        } else {
                            val car = database.carDao().getCarById(finalCarId)
                            val updated = if (car != null) {
                                car.mileage += finalDistanceKm
                                database.carDao().update(car)
                                true
                            } else false
                            val endedAt = System.currentTimeMillis()
                            database.tripDao().update(trip.copy(
                                endTime = endedAt,
                                distanceKm = finalDistanceKm,
                                durationMs = (endedAt - trip.startTime).coerceAtLeast(0L),
                                maxSpeedKmh = finalMaxSpeed * 3.6f,
                                status = Trip.STATUS_COMPLETED
                            ))
                            updated
                        }
                    }
                }.getOrDefault(false)
            }

            withContext(Dispatchers.IO) {
                saveFinalStats(finalDistanceKm, finalPenalties, finalMaxSpeed, finalCarId, carUpdated)
            }

            DriveSession.isDriving = false
            DriveSession.isStopping = false
            DriveSession.activeTripId = -1L

            LocalBroadcastManager.getInstance(this@DriveService).sendBroadcast(
                Intent(ACTION_TRIP_FINISHED)
                    .putExtra(EXTRA_FINAL_DISTANCE, finalDistanceKm)
                    .putExtra(EXTRA_CAR_ID, finalCarId)
                    .putExtra(EXTRA_CAR_UPDATED, carUpdated)
            )

            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelfResult(startId)
        }
    }

    /** Final statistics use exactly the same distance that was added to the selected car. */
    private fun saveFinalStats(
        finalDistanceKm: Double,
        tripPenalties: Int,
        sessionMaxSpeed: Float,
        carId: Int,
        carUpdated: Boolean
    ) {
        val prefs = getSharedPreferences("app_stats", Context.MODE_PRIVATE)
        val tripKm = finalDistanceKm.toFloat().coerceAtLeast(0f)
        val totalKm = prefs.getFloat("total_km", 0f) + tripKm

        val styleGrade = DrivingScore.baselineGrade(totalKm, tripKm, tripPenalties)
        val editor = prefs.edit()
            .putFloat("total_km", totalKm)
            .putFloat("current_trip_km", 0f)
            .putString("rank_key", DistanceRank.key(totalKm))
            .putFloat("top_speed", maxOf(prefs.getFloat("top_speed", 0f), sessionMaxSpeed * 3.6f))

        if (styleGrade != null) {
            editor.putString("style_rank_key", styleGrade.stringKey)
        }
        editor.commit()

        if (carId != -1 && carUpdated) {
            val carPrefs = getSharedPreferences("car_stats", Context.MODE_PRIVATE)
            val key = "car_$carId"
            carPrefs.edit()
                .putFloat(key, carPrefs.getFloat(key, 0f) + tripKm)
                .commit()
        }

        penalties = 0
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || !DriveSession.isDriving || DriveSession.isStopping) return

        val now = System.currentTimeMillis()
        if (now - lastPenaltyTime > 2500L) {
            val x = kotlin.math.abs(event.values[0])
            val z = kotlin.math.abs(event.values[2])
            if (x > 4.8f || z > 4.8f) {
                penalties++
                lastPenaltyTime = now
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onDestroy() {
        locationCallback?.let { callback ->
            runCatching { fusedLocationClient.removeLocationUpdates(callback) }
        }
        locationCallback = null
        if (::sensorManager.isInitialized) sensorManager.unregisterListener(this)
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
