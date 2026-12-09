package com.example.drivemate

import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.drivemate.data.CarDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.*

class GarageActivity : AppCompatActivity() {
    private lateinit var db: CarDatabase
    private lateinit var carListView: ListView
    private val cars = mutableListOf<Car>()
    private lateinit var adapter: CarAdapter
    private var selectedInspectionDate: Long? = null
    private val blue = Color.rgb(54, 181, 242)
    private val light = Color.rgb(232, 237, 242)
    private val muted = Color.rgb(154, 167, 179)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_garage)
        db = CarDatabase.getDatabase(this)
        NotificationHelper.createNotificationChannel(this)

        val name = findViewById<EditText>(R.id.carName)
        val mileage = findViewById<EditText>(R.id.carMileage)
        val power = findViewById<EditText>(R.id.powerHp)
        val drivetrain = findViewById<Spinner>(R.id.drivetrainSpinner)
        val oilMileage = findViewById<EditText>(R.id.oilChangeMileage)
        val oilInterval = findViewById<EditText>(R.id.oilIntervalKm)
        val inspectionInterval = findViewById<EditText>(R.id.inspectionIntervalMonths)
        val inspectionButton = findViewById<Button>(R.id.lastInspectionBtn)
        carListView = findViewById(R.id.carListView)

        val driveTypes = listOf("FWD", "RWD", "AWD")
        drivetrain.adapter = ArrayAdapter(this, R.layout.spinner_item, driveTypes).apply {
            setDropDownViewResource(R.layout.spinner_dropdown_item)
        }
        adapter = CarAdapter()
        carListView.adapter = adapter
        carListView.setOnItemClickListener { _, _, position, _ ->
            startActivity(Intent(this, CarDetailActivity::class.java).putExtra("car_id", cars[position].id))
        }
        carListView.setOnItemLongClickListener { _, _, position, _ ->
            val car = cars[position]
            android.app.AlertDialog.Builder(this)
                .setTitle(R.string.confirm_delete_car_title)
                .setMessage(R.string.confirm_delete_car_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    lifecycleScope.launch {
                        val deleted = runCatching {
                            withContext(Dispatchers.IO) {
                                db.carDao().delete(car)
                                car.photoPath?.let { File(it).delete() }
                            }
                        }.isSuccess
                        if (deleted) {
                            Toast.makeText(this@GarageActivity, getString(R.string.car_removed), Toast.LENGTH_SHORT).show()
                            loadCars()
                        } else {
                            Toast.makeText(this@GarageActivity, getString(R.string.car_delete_failed), Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                .show()
            true
        }

        inspectionButton.setOnClickListener {
            val cal = Calendar.getInstance()
            DatePickerDialog(this, { _, year, month, day ->
                cal.set(year, month, day, 0, 0, 0)
                cal.set(Calendar.MILLISECOND, 0)
                selectedInspectionDate = cal.timeInMillis
                inspectionButton.text = String.format(Locale.getDefault(), "%02d-%02d-%04d", day, month + 1, year)
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        }

        findViewById<Button>(R.id.addCarButton).setOnClickListener {
            val carName = name.text.toString().trim()
            val km = mileage.text.toString().toDoubleOrNull()
            val hp = power.text.toString().toIntOrNull() ?: 0
            val oilKm = oilMileage.text.toString().toDoubleOrNull()
            val oilEvery = oilInterval.text.toString().toIntOrNull()
            val inspectionEvery = inspectionInterval.text.toString().toIntOrNull()
            val inspectedAt = selectedInspectionDate
            if (carName.isBlank() || km == null || oilKm == null || oilEvery == null ||
                inspectionEvery == null || inspectedAt == null || hp < 0) {
                Toast.makeText(this, getString(R.string.fill_all_fields), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val car = Car(name = carName, mileage = km, lastInspectionDate = inspectedAt,
                inspectionIntervalMonths = inspectionEvery, oilChangeMileage = oilKm,
                oilIntervalKm = oilEvery, powerHp = hp, drivetrain = driveTypes[drivetrain.selectedItemPosition])
            lifecycleScope.launch(Dispatchers.IO) {
                db.carDao().insert(car)
                loadCars()
            }
            name.text.clear(); mileage.text.clear(); power.text.clear(); oilMileage.text.clear()
            oilInterval.text.clear(); inspectionInterval.text.clear()
            inspectionButton.text = getString(R.string.choose_inspection_date)
            selectedInspectionDate = null
        }
        loadCars()
    }

    override fun onResume() { super.onResume(); if (::db.isInitialized) loadCars() }

    private fun loadCars() {
        lifecycleScope.launch {
            val list = withContext(Dispatchers.IO) {
                db.carDao().getAllCars().map { car ->
                    if (car.drivetrain == "4WD") {
                        car.copy(drivetrain = "AWD").also { db.carDao().update(it) }
                    } else car
                }
            }
            cars.clear(); cars.addAll(list); adapter.notifyDataSetChanged()
        }
    }

    private fun decodeSampledBitmap(file: File, reqWidth: Int, reqHeight: Int): android.graphics.Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / sample > reqWidth * 2 || bounds.outHeight / sample > reqHeight * 2) sample *= 2
        return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private inner class CarAdapter : BaseAdapter() {
        override fun getCount() = cars.size
        override fun getItem(position: Int) = cars[position]
        override fun getItemId(position: Int) = cars[position].id.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val car = getItem(position)
            val root = LinearLayout(this@GarageActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(12.dp(), 12.dp(), 12.dp(), 12.dp())
                background = GradientDrawable().apply {
                    setColor(Color.rgb(26, 32, 40)); cornerRadius = 8.dp().toFloat()
                    setStroke(1.dp(), Color.rgb(52, 65, 77))
                }
            }
            val photo = ImageView(this@GarageActivity).apply {
                layoutParams = LinearLayout.LayoutParams(112.dp(), 82.dp())
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(Color.rgb(32, 40, 50))
                val file = car.photoPath?.let(::File)
                if (file != null && file.exists()) setImageBitmap(decodeSampledBitmap(file, 500, 400))
                else setImageResource(android.R.drawable.ic_menu_camera)
            }
            root.addView(photo)
            val info = LinearLayout(this@GarageActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(12.dp(), 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            info.addView(TextView(this@GarageActivity).apply {
                text = car.name.uppercase(Locale.getDefault()); setTextColor(light)
                textSize = 16f; typeface = Typeface.DEFAULT_BOLD; letterSpacing = 0.04f
            })
            info.addView(TextView(this@GarageActivity).apply {
                text = if (car.powerHp > 0) getString(R.string.car_power_drivetrain, car.powerHp, car.drivetrain) else car.drivetrain
                setTextColor(blue); textSize = 12f; setPadding(0, 5.dp(), 0, 2.dp())
            })
            info.addView(TextView(this@GarageActivity).apply {
                text = String.format(Locale.getDefault(), "%.0f km", car.mileage)
                setTextColor(muted); textSize = 12f
            })
            root.addView(info)
            return root
        }
    }
    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()
}