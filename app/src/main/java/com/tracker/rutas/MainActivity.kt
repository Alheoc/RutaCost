package com.tracker.rutas

import android.Manifest
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polyline
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {

    private lateinit var mapView: MapView
    private lateinit var polyline: Polyline

    private lateinit var tvSpeed: TextView
    private lateinit var tvMaxSpeed: TextView
    private lateinit var tvAvgSpeed: TextView
    private lateinit var tvDistance: TextView
    private lateinit var tvCost: TextView
    private lateinit var etConsumption: EditText
    private lateinit var etFuelPrice: EditText
    private lateinit var btnStartStop: Button
    private lateinit var historyContainer: LinearLayout

    private val timerHandler = Handler(Looper.getMainLooper())
    private val timerRunnable = object : Runnable {
        override fun run() {
            if (TrackService.isTracking) updateLiveUI()
            timerHandler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().userAgentValue = packageName

        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)

        val rootScroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#121212"))
            isFillViewport = true
        }
        val mainLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 40)
        }

        mapView = MapView(this).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(15.0)
            controller.setCenter(GeoPoint(40.4168, -3.7038))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 650).apply {
                bottomMargin = 20
            }
        }
        polyline = Polyline().apply {
            outlinePaint.color = Color.parseColor("#29B6F6")
            outlinePaint.strokeWidth = 12f
        }
        mapView.overlays.add(polyline)
        mainLayout.addView(mapView)

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tvSpeed = createMetricCard(row1, "VEL. ACTUAL", "0 km/h", "#29B6F6")
        tvMaxSpeed = createMetricCard(row1, "VEL. PUNTA", "0 km/h", "#FF5252")
        mainLayout.addView(row1)

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tvAvgSpeed = createMetricCard(row2, "VEL. MEDIA", "0 km/h", "#FFFFFF")
        tvDistance = createMetricCard(row2, "DISTANCIA / TIEMPO", "0.00 km (00:00)", "#FFFFFF")
        mainLayout.addView(row2)

        val inputsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            setPadding(24, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = 12
                bottomMargin = 16
            }
        }

        val inputRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        etConsumption = createInputField(inputRow, "Consumo (L/100km)", prefs.getString("last_cons", "6.8") ?: "6.8")
        etFuelPrice = createInputField(inputRow, "Gasolina (€/L)", prefs.getString("last_price", "1.55") ?: "1.55")
        inputsCard.addView(inputRow)

        tvCost = TextView(this).apply {
            text = "Gasto actual: 0.00 € (0.00 L)"
            setTextColor(Color.parseColor("#00E676"))
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 16, 0, 4)
        }
        inputsCard.addView(tvCost)
        mainLayout.addView(inputsCard)

        val watcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                prefs.edit()
                    .putString("last_cons", etConsumption.text.toString())
                    .putString("last_price", etFuelPrice.text.toString())
                    .apply()
                updateLiveUI()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }
        etConsumption.addTextChangedListener(watcher)
        etFuelPrice.addTextChangedListener(watcher)

        btnStartStop = Button(this).apply {
            text = "INICIAR RUTA"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.parseColor("#00E676"))
            setPadding(0, 28, 0, 28)
            setOnClickListener { toggleTracking() }
        }
        mainLayout.addView(btnStartStop)

        val historyTitle = TextView(this).apply {
            text = "HISTORIAL DE TRAYECTOS (Toca uno para ver en mapa o editar €)"
            setTextColor(Color.parseColor("#AAAAAA"))
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 36, 0, 12)
        }
        mainLayout.addView(historyTitle)

        historyContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        mainLayout.addView(historyContainer)

        rootScroll.addView(mainLayout)
        setContentView(rootScroll)

        checkPermissions()
        renderHistory()
    }

    private fun createMetricCard(parent: LinearLayout, label: String, initialValue: String, colorHex: String): TextView {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            setPadding(20, 16, 20, 16)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(6, 6, 6, 6)
            }
        }
        val tvLabel = TextView(this).apply {
            text = label
            setTextColor(Color.parseColor("#888888"))
            textSize = 11f
        }
        val tvValue = TextView(this).apply {
            text = initialValue
            setTextColor(Color.parseColor(colorHex))
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
        }
        card.addView(tvLabel)
        card.addView(tvValue)
        parent.addView(card)
        return tvValue
    }

    private fun createInputField(parent: LinearLayout, hintText: String, defaultVal: String): EditText {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(8, 0, 8, 0)
            }
        }
        val label = TextView(this).apply {
            text = hintText
            setTextColor(Color.parseColor("#BBBBBB"))
            textSize = 12f
        }
        val edit = EditText(this).apply {
            setText(defaultVal)
            setTextColor(Color.WHITE)
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        wrapper.addView(label)
        wrapper.addView(edit)
        parent.addView(wrapper)
        return edit
    }

    private fun toggleTracking() {
        if (!TrackService.isTracking) {
            if (!hasLocationPermission()) {
                checkPermissions()
                return
            }
            val intent = Intent(this, TrackService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            updateButtonState(true)
        } else {
            saveCurrentTrip()
            stopService(Intent(this, TrackService::class.java))
            updateButtonState(false)
            renderHistory()
        }
    }

    private fun updateButtonState(tracking: Boolean) {
        if (tracking) {
            btnStartStop.text = "FINALIZAR Y GUARDAR TRAYECTO"
            btnStartStop.setBackgroundColor(Color.parseColor("#FF5252"))
            btnStartStop.setTextColor(Color.WHITE)
        } else {
            btnStartStop.text = "INICIAR RUTA"
            btnStartStop.setBackgroundColor(Color.parseColor("#00E676"))
            btnStartStop.setTextColor(Color.BLACK)
        }
    }

    private fun parseDoubleSafe(str: String): Double {
        return str.replace(',', '.').toDoubleOrNull() ?: 0.0
    }

    private fun updateLiveUI() {
        val dist = TrackService.distanceKm
        val elapsedSec = if (TrackService.isTracking && TrackService.startTimeMs > 0) {
            (System.currentTimeMillis() - TrackService.startTimeMs) / 1000
        } else 0L

        val avgSpeed = if (elapsedSec > 5) (dist / (elapsedSec / 3600.0)) else 0.0
        val cons = parseDoubleSafe(etConsumption.text.toString())
        val price = parseDoubleSafe(etFuelPrice.text.toString())
        val liters = (dist / 100.0) * cons
        val cost = liters * price

        tvSpeed.text = "${String.format("%.0f", TrackService.currentSpeedKmh)} km/h"
        tvMaxSpeed.text = "${String.format("%.0f", TrackService.maxSpeedKmh)} km/h"
        tvAvgSpeed.text = "${String.format("%.1f", avgSpeed)} km/h"

        val mins = elapsedSec / 60
        val secs = elapsedSec % 60
        tvDistance.text = "${String.format("%.2f", dist)} km (${String.format("%02d:%02d", mins, secs)})"
        tvCost.text = "Gasto: ${String.format("%.2f", cost)} € (${String.format("%.2f", liters)} L)"

        if (TrackService.routePoints.isNotEmpty()) {
            polyline.setPoints(ArrayList(TrackService.routePoints))
            mapView.controller.setCenter(TrackService.routePoints.last())
            mapView.invalidate()
        }
    }

    private fun saveCurrentTrip() {
        val dist = TrackService.distanceKm
        val elapsedSec = if (TrackService.startTimeMs > 0) (System.currentTimeMillis() - TrackService.startTimeMs) / 1000 else 0L
        val avgSpeed = if (elapsedSec > 5) (dist / (elapsedSec / 3600.0)) else 0.0
        val cons = parseDoubleSafe(etConsumption.text.toString())
        val price = parseDoubleSafe(etFuelPrice.text.toString())

        val tripJson = JSONObject().apply {
            put("id", System.currentTimeMillis())
            put("date", SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date()))
            put("distanceKm", dist)
            put("durationSec", elapsedSec)
            put("avgSpeedKmh", avgSpeed)
            put("maxSpeedKmh", TrackService.maxSpeedKmh)
            put("consumption", cons)
            put("fuelPrice", price)

            val ptsArray = JSONArray()
            for (pt in TrackService.routePoints) {
                ptsArray.put(JSONArray().put(pt.latitude).put(pt.longitude))
            }
            put("points", ptsArray)
        }

        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        val historyArray = JSONArray(prefs.getString("history_json", "[]"))
        val newArray = JSONArray()
        newArray.put(tripJson)
        for (i in 0 until historyArray.length()) {
            newArray.put(historyArray.getJSONObject(i))
        }
        prefs.edit().putString("history_json", newArray.toString()).apply()
    }

    private fun renderHistory() {
        historyContainer.removeAllViews()
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        val historyArray = JSONArray(prefs.getString("history_json", "[]"))

        if (historyArray.length() == 0) {
            val emptyTv = TextView(this).apply {
                text = "Aún no hay trayectos guardados."
                setTextColor(Color.parseColor("#666666"))
                setPadding(8, 8, 8, 8)
            }
            historyContainer.addView(emptyTv)
            return
        }

        for (i in 0 until historyArray.length()) {
            val item = historyArray.getJSONObject(i)
            val dist = item.optDouble("distanceKm", 0.0)
            val maxSpd = item.optDouble("maxSpeedKmh", 0.0)
            val avgSpd = item.optDouble("avgSpeedKmh", 0.0)
            val cons = item.optDouble("consumption", 0.0)
            val price = item.optDouble("fuelPrice", 0.0)
            val liters = (dist / 100.0) * cons
            val cost = liters * price

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#1E1E1E"))
                setPadding(24, 20, 24, 20)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = 14
                }
                setOnClickListener {
                    drawSavedRouteOnMap(item)
                    showEditTripDialog(i, item)
                }
            }

            val topLine = TextView(this).apply {
                text = "${item.optString("date")}  —  ${String.format("%.2f", dist)} km"
                setTextColor(Color.WHITE)
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
            }
            val midLine = TextView(this).apply {
                text = "Media: ${String.format("%.1f", avgSpd)} km/h | Punta: ${String.format("%.0f", maxSpd)} km/h"
                setTextColor(Color.parseColor("#29B6F6"))
                textSize = 13f
                setPadding(0, 4, 0, 4)
            }
            val bottomLine = TextView(this).apply {
                text = "Consumo: ${String.format("%.1f", cons)} L/100km | Gasolina: ${String.format("%.3f", price)} €/L\n" +
                       "Total: ${String.format("%.2f", cost)} € (${String.format("%.2f", liters)} L)  [Toca para editar]"
                setTextColor(Color.parseColor("#00E676"))
                textSize = 14f
            }

            card.addView(topLine)
            card.addView(midLine)
            card.addView(bottomLine)
            historyContainer.addView(card)
        }
    }

    private fun drawSavedRouteOnMap(tripJson: JSONObject) {
        val ptsArray = tripJson.optJSONArray("points") ?: return
        val geoPoints = mutableListOf<GeoPoint>()
        for (i in 0 until ptsArray.length()) {
            val pair = ptsArray.getJSONArray(i)
            geoPoints.add(GeoPoint(pair.getDouble(0), pair.getDouble(1)))
        }
        if (geoPoints.isNotEmpty()) {
            polyline.setPoints(geoPoints)
            mapView.controller.setCenter(geoPoints.first())
            mapView.invalidate()
        }
    }

    private fun showEditTripDialog(index: Int, tripJson: JSONObject) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 16)
        }

        val inputCons = EditText(this).apply {
            hint = "Consumo medio (L/100km)"
            setText(tripJson.optDouble("consumption", 6.5).toString())
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        val inputPrice = EditText(this).apply {
            hint = "Precio gasolina (€/L)"
            setText(tripJson.optDouble("fuelPrice", 1.55).toString())
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }

        layout.addView(TextView(this).apply { text = "Consumo medio del trayecto (L/100km):" })
        layout.addView(inputCons)
        layout.addView(TextView(this).apply { text = "Precio de la gasolina (€/L):"; setPadding(0, 20, 0, 0) })
        layout.addView(inputPrice)

        AlertDialog.Builder(this)
            .setTitle("Editar trayecto (${tripJson.optString("date")})")
            .setView(layout)
            .setPositiveButton("Guardar cambios") { _, _ ->
                val newCons = parseDoubleSafe(inputCons.text.toString())
                val newPrice = parseDoubleSafe(inputPrice.text.toString())
                tripJson.put("consumption", newCons)
                tripJson.put("fuelPrice", newPrice)

                val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
                val historyArray = JSONArray(prefs.getString("history_json", "[]"))
                historyArray.put(index, tripJson)
                prefs.edit().putString("history_json", historyArray.toString()).apply()
                renderHistory()
            }
            .setNeutralButton("Borrar ruta") { _, _ ->
                val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
                val historyArray = JSONArray(prefs.getString("history_json", "[]"))
                val updated = JSONArray()
                for (i in 0 until historyArray.length()) {
                    if (i != index) updated.put(historyArray.getJSONObject(i))
                }
                prefs.edit().putString("history_json", updated.toString()).apply()
                renderHistory()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    private fun checkPermissions() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        ActivityCompat.requestPermissions(this, perms.toTypedArray(), 101)
    }

    override fun onResume() {
        super.onResume()
        mapView.onResume()
        updateButtonState(TrackService.isTracking)
        updateLiveUI()
        TrackService.onUpdate = { runOnUiThread { updateLiveUI() } }
        timerHandler.post(timerRunnable)
    }

    override fun onPause() {
        super.onPause()
        mapView.onPause()
        TrackService.onUpdate = null
        timerHandler.removeCallbacks(timerRunnable)
    }
}