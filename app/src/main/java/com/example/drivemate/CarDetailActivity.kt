package com.example.drivemate

import android.app.DatePickerDialog
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.drivemate.data.CarDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.*

class CarDetailActivity : AppCompatActivity() {
    private lateinit var db: CarDatabase
    private var carId: Int = 0
    private lateinit var car: Car
    private lateinit var nameEdit: EditText
    private lateinit var mileageEdit: EditText
    private lateinit var powerEdit: EditText
    private lateinit var drivetrainSpinner: Spinner
    private lateinit var oilChangeMileageEdit: EditText
    private lateinit var oilIntervalEdit: EditText
    private lateinit var inspectionIntervalEdit: EditText
    private lateinit var lastInspectionBtn: Button
    private lateinit var photoPreview: ImageView
    private var selectedInspectionDate: Long? = null
    private var selectedPhotoPath: String? = null
    private var newlyCreatedPhotoPath: String? = null
    private var photoSaved = false
    private val driveTypes = listOf("FWD", "RWD", "AWD")

    private val photoPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null && ::car.isInitialized) {
            lifecycleScope.launch(Dispatchers.IO) {
                val directory = File(filesDir, "car_photos").apply { mkdirs() }
                val destination = File(directory, "car_${carId}_${System.currentTimeMillis()}.jpg")
                val copied = runCatching {
                    val input = contentResolver.openInputStream(uri) ?: return@runCatching false
                    input.use { source -> destination.outputStream().use { output -> source.copyTo(output) } }
                    destination.exists() && destination.length() > 0L
                }.getOrDefault(false)
                withContext(Dispatchers.Main) {
                    if (copied) {
                        newlyCreatedPhotoPath?.let { File(it).delete() }
                        newlyCreatedPhotoPath = destination.absolutePath
                        selectedPhotoPath = destination.absolutePath
                        photoPreview.setImageBitmap(decodeSampledBitmap(destination, 1200, 600))
                    } else {
                        destination.delete()
                        Toast.makeText(this@CarDetailActivity, getString(R.string.photo_load_failed), Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_car_detail)
        db = CarDatabase.getDatabase(this)
        carId = intent.getIntExtra("car_id", 0)

        nameEdit = findViewById(R.id.carNameEdit)
        mileageEdit = findViewById(R.id.carMileageEdit)
        powerEdit = findViewById(R.id.powerHpEdit)
        drivetrainSpinner = findViewById(R.id.drivetrainEditSpinner)
        oilChangeMileageEdit = findViewById(R.id.oilChangeMileageEdit)
        oilIntervalEdit = findViewById(R.id.oilIntervalEdit)
        inspectionIntervalEdit = findViewById(R.id.inspectionIntervalEdit)
        lastInspectionBtn = findViewById(R.id.lastInspectionBtn)
        photoPreview = findViewById(R.id.carPhotoPreview)

        drivetrainSpinner.adapter = ArrayAdapter(this, R.layout.spinner_item, driveTypes).apply {
            setDropDownViewResource(R.layout.spinner_dropdown_item)
        }
        findViewById<Button>(R.id.chooseCarPhotoBtn).setOnClickListener { photoPicker.launch("image/*") }
        findViewById<Button>(R.id.removeCarPhotoBtn).setOnClickListener {
            selectedPhotoPath = null
            photoPreview.setImageResource(android.R.drawable.ic_menu_camera)
        }
        loadCar()

        lastInspectionBtn.setOnClickListener {
            val cal = Calendar.getInstance()
            DatePickerDialog(this, { _, year, month, day ->
                cal.set(year, month, day, 0, 0, 0); cal.set(Calendar.MILLISECOND, 0)
                selectedInspectionDate = cal.timeInMillis
                lastInspectionBtn.text = String.format(Locale.getDefault(), "%02d-%02d-%04d", day, month + 1, year)
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        }

        findViewById<Button>(R.id.updateOilBtn).setOnClickListener {
            val current = mileageEdit.text.toString().toDoubleOrNull()
            if (current != null) {
                oilChangeMileageEdit.setText(current.toString())
                Toast.makeText(this, getString(R.string.oil_mileage_updated), Toast.LENGTH_SHORT).show()
            } else Toast.makeText(this, getString(R.string.enter_current_mileage), Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.updateInspectionBtn).setOnClickListener {
            val now = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            selectedInspectionDate = now.timeInMillis
            lastInspectionBtn.text = String.format(Locale.getDefault(), "%02d-%02d-%04d",
                now.get(Calendar.DAY_OF_MONTH), now.get(Calendar.MONTH) + 1, now.get(Calendar.YEAR))
        }
        findViewById<Button>(R.id.saveCarBtn).setOnClickListener { saveCar() }
    }

    private fun loadCar() {
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) { db.carDao().getCarById(carId) }
            if (loaded == null) { finish(); return@launch }
            car = if (loaded.drivetrain == "4WD") loaded.copy(drivetrain = "AWD") else loaded
            if (car.drivetrain != loaded.drivetrain) {
                withContext(Dispatchers.IO) { db.carDao().update(car) }
            }
            nameEdit.setText(car.name)
            mileageEdit.setText(car.mileage.toString())
            powerEdit.setText(if (car.powerHp == 0) "" else car.powerHp.toString())
            drivetrainSpinner.setSelection(driveTypes.indexOf(car.drivetrain).coerceAtLeast(0))
            oilChangeMileageEdit.setText(car.oilChangeMileage.toString())
            oilIntervalEdit.setText(car.oilIntervalKm.toString())
            inspectionIntervalEdit.setText(car.inspectionIntervalMonths.toString())
            selectedInspectionDate = car.lastInspectionDate
            selectedPhotoPath = car.photoPath
            car.photoPath?.let { path ->
                val file = File(path)
                if (file.exists()) photoPreview.setImageBitmap(decodeSampledBitmap(file, 1200, 600)
                    ?: android.graphics.BitmapFactory.decodeResource(resources, android.R.drawable.ic_menu_camera))
            }
            val cal = Calendar.getInstance().apply { timeInMillis = car.lastInspectionDate }
            lastInspectionBtn.text = String.format(Locale.getDefault(), "%02d-%02d-%04d",
                cal.get(Calendar.DAY_OF_MONTH), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.YEAR))
        }
    }

    private fun decodeSampledBitmap(file: File, reqWidth: Int, reqHeight: Int): android.graphics.Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / sample > reqWidth * 2 || bounds.outHeight / sample > reqHeight * 2) sample *= 2
        return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    override fun onDestroy() {
        if (!photoSaved) newlyCreatedPhotoPath?.let { File(it).delete() }
        super.onDestroy()
    }

    private fun saveCar() {
        if (!::car.isInitialized) return
        val name = nameEdit.text.toString().trim()
        val mileage = mileageEdit.text.toString().toDoubleOrNull()
        val power = powerEdit.text.toString().toIntOrNull() ?: 0
        val oil = oilChangeMileageEdit.text.toString().toDoubleOrNull()
        val oilEvery = oilIntervalEdit.text.toString().toIntOrNull()
        val inspectionEvery = inspectionIntervalEdit.text.toString().toIntOrNull()
        val inspectedAt = selectedInspectionDate
        if (name.isBlank() || mileage == null || power < 0 || oil == null || oilEvery == null ||
            inspectionEvery == null || inspectedAt == null) {
            Toast.makeText(this, getString(R.string.fill_all_fields), Toast.LENGTH_SHORT).show()
            return
        }
        val updated = car.copy(name = name, mileage = mileage, powerHp = power,
            drivetrain = driveTypes[drivetrainSpinner.selectedItemPosition],
            oilChangeMileage = oil, oilIntervalKm = oilEvery,
            inspectionIntervalMonths = inspectionEvery, lastInspectionDate = inspectedAt,
            photoPath = selectedPhotoPath, lastOilNotificationDate = null, lastInspectionNotificationDate = null)
        lifecycleScope.launch(Dispatchers.IO) {
            db.carDao().update(updated)
            withContext(Dispatchers.Main) {
                photoSaved = true
                if (car.photoPath != selectedPhotoPath) car.photoPath?.let { File(it).delete() }
                newlyCreatedPhotoPath?.takeIf { it != selectedPhotoPath }?.let { File(it).delete() }
                newlyCreatedPhotoPath = null
                Toast.makeText(this@CarDetailActivity, getString(R.string.saved), Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }
}