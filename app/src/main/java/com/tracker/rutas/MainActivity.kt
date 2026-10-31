package com.tracker.rutas

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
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
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polyline
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {

    private lateinit var navSpinner: Spinner
    private lateinit var viewMapContainer: LinearLayout
    private lateinit var viewGarageContainer: LinearLayout
    private lateinit var viewAchievementsContainer: LinearLayout
    private lateinit var viewProfileContainer: LinearLayout

    private lateinit var mapView: MapView
    private lateinit var polyline: Polyline
    private var savedRouteMaxPoint: GeoPoint? = null
    private var savedRouteMaxSpeedVal: Double = 0.0
    private var currentUserGeoPoint: GeoPoint? = null
    private var hasCenteredInitially = false
    private lateinit var idleLocationManager: LocationManager

    private lateinit var activeCarSpinner: Spinner
    private lateinit var tvSpeed: TextView
    private lateinit var tvMaxSpeed: TextView
    private lateinit var tvAvgSpeed: TextView
    private lateinit var tvDistance: TextView
    private lateinit var tvCost: TextView
    private lateinit var tvPauseBanner: TextView
    private lateinit var etConsumption: EditText
    private lateinit var etFuelPrice: EditText
    private lateinit var btnPauseResume: Button
    private lateinit var btnStartStop: Button

    private lateinit var recentFilterSpinner: Spinner
    private lateinit var recentHistoryContainer: LinearLayout
    private var recentFilterCarId: Long = -1L // -1 = Todos los coches

    private var selectedGarageCarId: Long = -1L
    private var selectedAchievementCarId: Long = -1L
    private var highlightedTripId: Long = -1L
    private var suppressConsumptionWatcher = false

    private val idleLocationListener = LocationListener { loc: Location ->
        val pt = GeoPoint(loc.latitude, loc.longitude)
        currentUserGeoPoint = pt
        TrackService.currentGeoPoint = pt
        if (!hasCenteredInitially) {
            hasCenteredInitially = true
            mapView.controller.setZoom(16.5)
            mapView.controller.animateTo(pt)
        }
        mapView.invalidate()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().userAgentValue = packageName
        idleLocationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager

        val rootScroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#121212"))
            isFillViewport = true
        }
        val masterLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 20, 24, 48)
        }

        // CABECERA CON DESPLEGABLE DE SECCIONES
        val headerBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            setPadding(24, 16, 24, 16)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = 20
            }
        }
        val appTitle = TextView(this).apply {
            text = "RutaCost"
            setTextColor(Color.parseColor("#00E676"))
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                rightMargin = 24
            }
        }
        navSpinner = Spinner(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val sections = listOf(
            "📍 Mapa y Ruta en Vivo",
            "🚗 Mis Coches e Historial",
            "🏆 Logros y Top 5",
            "👤 Mi Perfil y Gastos"
        )
        navSpinner.adapter = createDarkSpinnerAdapter(sections)
        headerBar.addView(appTitle)
        headerBar.addView(navSpinner)
        masterLayout.addView(headerBar)

        viewMapContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        viewGarageContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        viewAchievementsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        viewProfileContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }

        buildMapSection()
        masterLayout.addView(viewMapContainer)
        masterLayout.addView(viewGarageContainer)
        masterLayout.addView(viewAchievementsContainer)
        masterLayout.addView(viewProfileContainer)

        navSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                viewMapContainer.visibility = if (position == 0) View.VISIBLE else View.GONE
                viewGarageContainer.visibility = if (position == 1) View.VISIBLE else View.GONE
                viewAchievementsContainer.visibility = if (position == 2) View.VISIBLE else View.GONE
                viewProfileContainer.visibility = if (position == 3) View.VISIBLE else View.GONE

                when (position) {
                    0 -> {
                        refreshActiveCarSpinner()
                        refreshRecentFilterSpinner()
                        renderRecentHistory()
                    }
                    1 -> renderGarageSection()
                    2 -> renderAchievementsSection()
                    3 -> renderProfileSection()
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        rootScroll.addView(masterLayout)
        setContentView(rootScroll)

        checkPermissions()
        refreshActiveCarSpinner()
        refreshRecentFilterSpinner()
        renderRecentHistory()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun lockMapTouchScroll(map: MapView) {
        map.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            false
        }
    }

    private fun buildMapSection() {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)

        // SELECTOR DE COCHE ACTIVO
        val carBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            setPadding(20, 12, 20, 12)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = 14
            }
        }
        val carLabel = TextView(this).apply {
            text = "Coche:"
            setTextColor(Color.parseColor("#BBBBBB"))
            textSize = 13f
            setPadding(0, 0, 14, 0)
        }
        activeCarSpinner = Spinner(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnAddCarQuick = Button(this).apply {
            text = "+ Coche"
            textSize = 12f
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.parseColor("#29B6F6"))
            setOnClickListener { showAddCarDialog() }
        }
        carBar.addView(carLabel)
        carBar.addView(activeCarSpinner)
        carBar.addView(btnAddCarQuick)
        viewMapContainer.addView(carBar)

        // MAPA PRINCIPAL CON BLOQUEO DE SCROLL VERTICAL
        mapView = MapView(this).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(15.5)
            controller.setCenter(GeoPoint(40.4168, -3.7038))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 640).apply {
                bottomMargin = 8
            }
        }
        lockMapTouchScroll(mapView)

        polyline = Polyline().apply {
            outlinePaint.color = Color.parseColor("#29B6F6")
            outlinePaint.strokeWidth = 12f
        }

        val mapIndicatorsOverlay = object : Overlay() {
            private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(65, 41, 182, 246)
                style = Paint.Style.FILL
            }
            private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }
            private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#007AFF")
                style = Paint.Style.FILL
            }
            private val maxPinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FF1744")
                style = Paint.Style.FILL
            }
            private val textBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(220, 20, 20, 20)
                style = Paint.Style.FILL
            }
            private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FFD54F")
                textSize = 30f
                typeface = Typeface.DEFAULT_BOLD
            }

            override fun draw(canvas: Canvas?, map: MapView?, shadow: Boolean) {
                if (shadow || canvas == null || map == null) return

                // 1. Punto azul de ubicación actual
                val loc = currentUserGeoPoint ?: TrackService.currentGeoPoint
                if (loc != null) {
                    val pt = Point()
                    map.projection.toPixels(loc, pt)
                    canvas.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 38f, haloPaint)
                    canvas.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 17f, borderPaint)
                    canvas.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 12f, dotPaint)
                }

                // 2. Punto rojo de velocidad punta (en vivo o ruta cargada)
                val maxPt = if (TrackService.isTracking) TrackService.maxSpeedPoint else savedRouteMaxPoint
                val maxSpd = if (TrackService.isTracking) TrackService.maxSpeedKmh else savedRouteMaxSpeedVal
                if (maxPt != null && maxSpd > 0.0) {
                    val p = Point()
                    map.projection.toPixels(maxPt, p)
                    canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 18f, borderPaint)
                    canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 13f, maxPinPaint)
                    val label = "Punta: ${String.format("%.0f", maxSpd)} km/h"
                    val tw = textPaint.measureText(label)
                    val rect = RectF(p.x - tw / 2 - 14f, p.y - 68f, p.x + tw / 2 + 14f, p.y - 24f)
                    canvas.drawRoundRect(rect, 10f, 10f, textBgPaint)
                    canvas.drawText(label, p.x - tw / 2, p.y - 35f, textPaint)
                }
            }
        }
        mapView.overlays.add(polyline)
        mapView.overlays.add(mapIndicatorsOverlay)
        viewMapContainer.addView(mapView)

        val btnCenterLocation = Button(this).apply {
            text = "🎯 Centrar en mi ubicación actual"
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#263238"))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = 14
            }
            setOnClickListener {
                val loc = currentUserGeoPoint ?: TrackService.currentGeoPoint
                if (loc != null) {
                    mapView.controller.setZoom(16.5)
                    mapView.controller.animateTo(loc)
                } else {
                    startIdleLocationUpdates()
                    Toast.makeText(this@MainActivity, "Obteniendo señal GPS...", Toast.LENGTH_SHORT).show()
                }
            }
        }
        viewMapContainer.addView(btnCenterLocation)

        // BANNER DE ESTADO DE PAUSA / AUTO-PAUSA
        tvPauseBanner = TextView(this).apply {
            text = ""
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.parseColor("#FFD54F"))
            gravity = Gravity.CENTER
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(16, 12, 16, 12)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = 10
            }
        }
        viewMapContainer.addView(tvPauseBanner)

        // PANEL DE TELEMETRÍA
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tvSpeed = createMetricCard(row1, "VEL. ACTUAL", "0 km/h", "#29B6F6")
        tvMaxSpeed = createMetricCard(row1, "VEL. PUNTA", "0 km/h", "#FF5252")
        viewMapContainer.addView(row1)

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tvAvgSpeed = createMetricCard(row2, "VEL. MEDIA", "0 km/h", "#FFFFFF")
        tvDistance = createMetricCard(row2, "DISTANCIA / TIEMPO ACTIVO", "0.00 km (00:00)", "#FFFFFF")
        viewMapContainer.addView(row2)

        // CONSUMO Y PRECIO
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
        viewMapContainer.addView(inputsCard)

        val watcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                if (suppressConsumptionWatcher) return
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

        // BOTONES DE PAUSA Y DE INICIAR / PARAR
        btnPauseResume = Button(this).apply {
            text = "⏸ PAUSAR TRAYECTO"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.parseColor("#FFD54F"))
            setPadding(0, 22, 0, 22)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = 12
            }
            setOnClickListener {
                TrackService.toggleManualPause()
                updateLiveUI()
            }
        }
        viewMapContainer.addView(btnPauseResume)

        btnStartStop = Button(this).apply {
            text = "INICIAR RUTA"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.parseColor("#00E676"))
            setPadding(0, 28, 0, 28)
            setOnClickListener { toggleTracking() }
        }
        viewMapContainer.addView(btnStartStop)

        // CABECERA Y FILTRO POR COCHE DEL HISTORIAL RECIENTE
        val filterHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 36, 0, 12)
        }
        val historyTitle = TextView(this).apply {
            text = "TRAYECTOS RECIENTES:"
            setTextColor(Color.parseColor("#AAAAAA"))
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        recentFilterSpinner = Spinner(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        filterHeaderRow.addView(historyTitle)
        filterHeaderRow.addView(recentFilterSpinner)
        viewMapContainer.addView(filterHeaderRow)

        recentHistoryContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        viewMapContainer.addView(recentHistoryContainer)
    }

    // ==================== GESTIÓN DE COCHES (CREAR, EDITAR Y BORRAR) ====================

    private fun getCarsArray(): JSONArray {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        return JSONArray(prefs.getString("cars_json", "[]"))
    }

    private fun saveCarsArray(arr: JSONArray) {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        prefs.edit().putString("cars_json", arr.toString()).apply()
    }

    private fun getActiveCarId(): Long {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        return prefs.getLong("active_car_id", -1L)
    }

    private fun setActiveCarId(id: Long) {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        prefs.edit().putLong("active_car_id", id).apply()
    }

    private fun refreshActiveCarSpinner() {
        val cars = getCarsArray()
        val names = mutableListOf<String>()
        val ids = mutableListOf<Long>()
        val consumptions = mutableListOf<Double>()

        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            val id = c.getLong("id")
            val brand = c.optString("brand", "")
            val model = c.optString("model", "")
            val estCons = c.optDouble("estConsumption", 6.8)
            names.add("$brand $model (${String.format("%.1f", estCons)} L/100)")
            ids.add(id)
            consumptions.add(estCons)
        }

        if (names.isEmpty()) {
            names.add("Sin coche (Pulsa '+ Coche')")
            ids.add(-1L)
            consumptions.add(6.8)
        }

        activeCarSpinner.adapter = createDarkSpinnerAdapter(names)
        val currentId = getActiveCarId()
        val idx = ids.indexOf(currentId).coerceAtLeast(0)
        activeCarSpinner.setSelection(idx)

        activeCarSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val chosenId = ids[position]
                if (chosenId != -1L) {
                    setActiveCarId(chosenId)
                    suppressConsumptionWatcher = true
                    etConsumption.setText(String.format(Locale.US, "%.1f", consumptions[position]))
                    suppressConsumptionWatcher = false
                    getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
                        .edit().putString("last_cons", etConsumption.text.toString()).apply()
                    updateLiveUI()
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun refreshRecentFilterSpinner() {
        val cars = getCarsArray()
        val labels = mutableListOf("Todos los coches")
        val ids = mutableListOf(-1L)

        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            ids.add(c.getLong("id"))
            labels.add("${c.optString("brand")} ${c.optString("model")}")
        }

        recentFilterSpinner.adapter = createDarkSpinnerAdapter(labels)
        val currentIdx = ids.indexOf(recentFilterCarId).coerceAtLeast(0)
        recentFilterSpinner.setSelection(currentIdx)

        recentFilterSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                recentFilterCarId = ids[position]
                renderRecentHistory()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun showAddCarDialog(onCreated: (() -> Unit)? = null) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 16)
        }
        val inputBrand = EditText(this).apply { hint = "Ej. Ford, Audi, Renault..." }
        val inputModel = EditText(this).apply { hint = "Ej. Fiesta ST, A3, Mégane..." }
        val inputCons = EditText(this).apply {
            hint = "Ej. 6.8"
            setText("6.8")
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }

        layout.addView(TextView(this).apply { text = "Marca del coche:" })
        layout.addView(inputBrand)
        layout.addView(TextView(this).apply { text = "Modelo:"; setPadding(0, 16, 0, 0) })
        layout.addView(inputModel)
        layout.addView(TextView(this).apply { text = "Consumo estimado (L/100km):"; setPadding(0, 16, 0, 0) })
        layout.addView(inputCons)

        AlertDialog.Builder(this)
            .setTitle("Añadir vehículo en propiedad")
            .setView(layout)
            .setPositiveButton("Guardar coche") { _, _ ->
                val brand = inputBrand.text.toString().trim().ifEmpty { "Mi" }
                val model = inputModel.text.toString().trim().ifEmpty { "Coche" }
                val estCons = parseDoubleSafe(inputCons.text.toString()).takeIf { it > 0.0 } ?: 6.8

                val newId = System.currentTimeMillis()
                val carObj = JSONObject().apply {
                    put("id", newId)
                    put("brand", brand)
                    put("model", model)
                    put("estConsumption", estCons)
                }
                val arr = getCarsArray()
                arr.put(carObj)
                saveCarsArray(arr)
                setActiveCarId(newId)
                selectedGarageCarId = newId
                selectedAchievementCarId = newId

                refreshActiveCarSpinner()
                refreshRecentFilterSpinner()
                onCreated?.invoke()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showEditCarDialog(carIndex: Int, carObj: JSONObject) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 16)
        }
        val inputBrand = EditText(this).apply { setText(carObj.optString("brand", "")) }
        val inputModel = EditText(this).apply { setText(carObj.optString("model", "")) }
        val inputCons = EditText(this).apply {
            setText(carObj.optDouble("estConsumption", 6.8).toString())
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }

        layout.addView(TextView(this).apply { text = "Marca del coche:" })
        layout.addView(inputBrand)
        layout.addView(TextView(this).apply { text = "Modelo:"; setPadding(0, 16, 0, 0) })
        layout.addView(inputModel)
        layout.addView(TextView(this).apply { text = "Consumo estimado (L/100km):"; setPadding(0, 16, 0, 0) })
        layout.addView(inputCons)

        val carId = carObj.getLong("id")

        AlertDialog.Builder(this)
            .setTitle("Editar o borrar vehículo")
            .setView(layout)
            .setPositiveButton("Guardar cambios") { _, _ ->
                val newBrand = inputBrand.text.toString().trim().ifEmpty { "Mi" }
                val newModel = inputModel.text.toString().trim().ifEmpty { "Coche" }
                val newCons = parseDoubleSafe(inputCons.text.toString()).takeIf { it > 0.0 } ?: 6.8

                carObj.put("brand", newBrand)
                carObj.put("model", newModel)
                carObj.put("estConsumption", newCons)

                val cars = getCarsArray()
                cars.put(carIndex, carObj)
                saveCarsArray(cars)

                // Actualizar nombre del coche en sus rutas guardadas
                val trips = getTripsArray()
                for (i in 0 until trips.length()) {
                    val tr = trips.getJSONObject(i)
                    if (tr.optLong("carId", -1L) == carId) {
                        tr.put("carName", "$newBrand $newModel")
                    }
                }
                getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
                    .edit().putString("history_json", trips.toString()).apply()

                refreshActiveCarSpinner()
                refreshRecentFilterSpinner()
                renderGarageSection()
            }
            .setNeutralButton("Borrar coche") { _, _ ->
                val cars = getCarsArray()
                val updatedCars = JSONArray()
                for (i in 0 until cars.length()) {
                    if (i != carIndex) updatedCars.put(cars.getJSONObject(i))
                }
                saveCarsArray(updatedCars)
                if (selectedGarageCarId == carId) selectedGarageCarId = -1L
                if (getActiveCarId() == carId) {
                    val nextId = if (updatedCars.length() > 0) updatedCars.getJSONObject(0).getLong("id") else -1L
                    setActiveCarId(nextId)
                }
                refreshActiveCarSpinner()
                refreshRecentFilterSpinner()
                renderGarageSection()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun renderGarageSection() {
        viewGarageContainer.removeAllViews()

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = 16
            }
        }
        val title = TextView(this).apply {
            text = "MIS COCHES EN PROPIEDAD"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnAdd = Button(this).apply {
            text = "+ Añadir Coche"
            setBackgroundColor(Color.parseColor("#00E676"))
            setTextColor(Color.BLACK)
            setOnClickListener { showAddCarDialog { renderGarageSection() } }
        }
        topRow.addView(title)
        topRow.addView(btnAdd)
        viewGarageContainer.addView(topRow)

        val cars = getCarsArray()
        if (cars.length() == 0) {
            viewGarageContainer.addView(TextView(this).apply {
                text = "Aún no has registrado ningún coche. Pulsa '+ Añadir Coche' para crear su carpeta."
                setTextColor(Color.parseColor("#888888"))
                setPadding(8, 16, 8, 16)
            })
            return
        }

        if (selectedGarageCarId == -1L) {
            selectedGarageCarId = getActiveCarId().takeIf { it != -1L } ?: cars.getJSONObject(0).getLong("id")
        }

        val allTrips = getTripsArray()

        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            val cId = c.getLong("id")
            val brand = c.optString("brand")
            val model = c.optString("model")
            val estCons = c.optDouble("estConsumption", 6.8)

            var carKm = 0.0
            var carCost = 0.0
            var carTripsCount = 0
            for (t in 0 until allTrips.length()) {
                val tr = allTrips.getJSONObject(t)
                if (tr.optLong("carId", -1L) == cId) {
                    val d = tr.optDouble("distanceKm", 0.0)
                    val cons = tr.optDouble("consumption", estCons)
                    val pr = tr.optDouble("fuelPrice", 1.55)
                    carKm += d
                    carCost += (d / 100.0) * cons * pr
                    carTripsCount++
                }
            }

            val isSelected = (cId == selectedGarageCarId)
            val folderCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor(if (isSelected) "#263238" else "#1E1E1E"))
                setPadding(24, 20, 24, 20)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = 12
                }
                setOnClickListener {
                    selectedGarageCarId = cId
                    setActiveCarId(cId)
                    renderGarageSection()
                }
            }

            val headerLine = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val folderTitle = TextView(this).apply {
                text = "📁 $brand $model ${if (isSelected) "(Abierto)" else ""}"
                setTextColor(Color.parseColor(if (isSelected) "#00E676" else "#FFFFFF"))
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val btnEditCar = Button(this).apply {
                text = "✏️ Editar / Borrar"
                textSize = 11f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#37474F"))
                setOnClickListener { showEditCarDialog(i, c) }
            }
            headerLine.addView(folderTitle)
            headerLine.addView(btnEditCar)

            val folderSub = TextView(this).apply {
                text = "Consumo estimado: ${String.format("%.1f", estCons)} L/100km | $carTripsCount rutas | Total: ${String.format("%.1f", carKm)} km (${String.format("%.2f", carCost)} €)"
                setTextColor(Color.parseColor("#BBBBBB"))
                textSize = 13f
                setPadding(0, 8, 0, 0)
            }
            folderCard.addView(headerLine)
            folderCard.addView(folderSub)
            viewGarageContainer.addView(folderCard)
        }

        val selectedCarObj = (0 until cars.length()).map { cars.getJSONObject(it) }
            .firstOrNull { it.getLong("id") == selectedGarageCarId } ?: cars.getJSONObject(0)
        val selName = "${selectedCarObj.optString("brand")} ${selectedCarObj.optString("model")}"

        val subHeader = TextView(this).apply {
            text = "HISTORIAL DE: ${selName.uppercase()}"
            setTextColor(Color.parseColor("#29B6F6"))
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 28, 0, 12)
        }
        viewGarageContainer.addView(subHeader)

        var countForCar = 0
        for (i in 0 until allTrips.length()) {
            val item = allTrips.getJSONObject(i)
            if (item.optLong("carId", -1L) == selectedGarageCarId) {
                countForCar++
                val highlight = (item.optLong("id", -2L) == highlightedTripId)
                viewGarageContainer.addView(createTripHistoryCard(i, item, highlight) {
                    renderGarageSection()
                })
            }
        }
        highlightedTripId = -1L

        if (countForCar == 0) {
            viewGarageContainer.addView(TextView(this).apply {
                text = "No hay trayectos registrados todavía en la carpeta de $selName."
                setTextColor(Color.parseColor("#777777"))
                setPadding(8, 8, 8, 8)
            })
        }
    }

    // ==================== LOGROS, TOP 5 Y AVISO EMERGENTE DE TROFEOS ====================

    private fun getUnlockedTrophyTitlesForCar(carId: Long, tripsArray: JSONArray): Set<String> {
        var maxSingleKm = 0.0
        var totalCumKm = 0.0
        var maxSpd = 0.0

        for (i in 0 until tripsArray.length()) {
            val tr = tripsArray.getJSONObject(i)
            if (tr.optLong("carId", -1L) == carId) {
                val d = tr.optDouble("distanceKm", 0.0)
                val s = tr.optDouble("maxSpeedKmh", 0.0)
                if (d > maxSingleKm) maxSingleKm = d
                totalCumKm += d
                if (s > maxSpd) maxSpd = s
            }
        }

        val unlocked = mutableSetOf<String>()
        val singleTrophies = listOf(
            10.0 to "10 km — ¡A por el pan!",
            50.0 to "50 km — ¡Buen viaje!",
            100.0 to "100 km — ¿Viajecito de negocios?",
            500.0 to "500 km — ¡Disfruta las vacaciones!",
            1000.0 to "1000 km — De ruta por el colorado"
        )
        for ((target, title) in singleTrophies) {
            if (maxSingleKm >= target) unlocked.add(title)
        }
        if (totalCumKm >= 10000.0) unlocked.add("10.000 km — ¡Revisa mantenimientos!")
        if (totalCumKm >= 100000.0) unlocked.add("100.000 km — ¡¡¡Vehículo amortizado!!!")

        val speedTrophies = listOf(
            60.0 to "60 km/h — ¡Si vas en bici eres un crack!",
            90.0 to "90 km/h — ¡Al carril derecho!",
            120.0 to "120 km/h — Recuerda que en España no se puede más...",
            150.0 to "150 km/h — ¿Tienes prisa?",
            180.0 to "180 km/h — Disfruta la Autobahn jj",
            200.0 to "200 km/h — Buena nave",
            220.0 to "220 km/h — Diría que le pisas...",
            240.0 to "240 km/h — Trofeo solo apto para Deportivos ;)",
            250.0 to "250 km/h — Si te limita tu coche alemán... ¡Lo siento!",
            300.0 to "300 km/h — ¿Quién te hizo tanto daño?",
            400.0 to "400 km/h — ¿Quieres viajar al futuro o al pasado?"
        )
        for ((target, title) in speedTrophies) {
            if (maxSpd >= target) unlocked.add(title)
        }

        return unlocked
    }

    private fun renderAchievementsSection() {
        viewAchievementsContainer.removeAllViews()
        val cars = getCarsArray()
        val allTrips = getTripsArray()

        val topTitle = TextView(this).apply {
            text = "🔥 TOP 5 RÉCORDS DE VELOCIDAD POR COCHE"
            setTextColor(Color.parseColor("#FF5252"))
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 4, 0, 6)
        }
        val topSub = TextView(this).apply {
            text = "Toca un récord para ir al historial de ese coche y abrir el mapa con el punto exacto de velocidad punta:"
            setTextColor(Color.parseColor("#AAAAAA"))
            textSize = 12f
            setPadding(0, 0, 0, 14)
        }
        viewAchievementsContainer.addView(topTitle)
        viewAchievementsContainer.addView(topSub)

        val bestTripPerCar = mutableMapOf<Long, JSONObject Pair<Int,>>()
        for (i in 0 until allTrips.length()) {
            val tr = allTrips.getJSONObject(i)
            val cId = tr.optLong("carId", -1L)
            val spd = tr.optDouble("maxSpeedKmh", 0.0)
            val currentBest = bestTripPerCar[cId]
            if (currentBest == null || spd > currentBest.second.optDouble("maxSpeedKmh", 0.0)) {
                bestTripPerCar[cId] = i to tr
            }
        }

        val topRecords = bestTripPerCar.values.sortedByDescending { it.second.optDouble("maxSpeedKmh", 0.0) }.take(5)

        if (topRecords.isEmpty()) {
            viewAchievementsContainer.addView(TextView(this).apply {
                text = "Aún no hay récords registrados. ¡Sal a rodar para estrenar el Top 5!"
                setTextColor(Color.parseColor("#777777"))
                setPadding(8, 8, 8, 20)
            })
        } else {
            topRecords.forEachIndexed { idx, pair ->
                val tripIndex = pair.first
                val trip = pair.second
                val maxSpd = trip.optDouble("maxSpeedKmh", 0.0)
                val carName = trip.optString("carName", "Coche")
                val dateStr = trip.optString("date", "")
                val distKm = trip.optDouble("distanceKm", 0.0)
                val cId = trip.optLong("carId", -1L)
                val tId = trip.optLong("id", -1L)

                val recCard = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setBackgroundColor(Color.parseColor("#1E1E1E"))
                    setPadding(24, 18, 24, 18)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = 10
                    }
                    setOnClickListener {
                        selectedGarageCarId = cId
                        highlightedTripId = tId
                        navSpinner.setSelection(1)
                        showTripMapAndEditDialog(tripIndex, trip) {
                            renderGarageSection()
                        }
                    }
                }

                val rankBadge = TextView(this).apply {
                    text = "#${idx + 1}"
                    setTextColor(Color.parseColor("#FFD54F"))
                    textSize = 18f
                    setTypeface(null, Typeface.BOLD)
                    setPadding(0, 0, 24, 0)
                }
                val infoCol = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                infoCol.addView(TextView(this).apply {
                    text = "$carName — ${String.format("%.0f", maxSpd)} km/h"
                    setTextColor(Color.WHITE)
                    textSize = 15f
                    setTypeface(null, Typeface.BOLD)
                })
                infoCol.addView(TextView(this).apply {
                    text = "$dateStr | Tramo de ${String.format("%.2f", distKm)} km  [Ver mapa y tramo ->]"
                    setTextColor(Color.parseColor("#29B6F6"))
                    textSize = 12f
                })

                recCard.addView(rankBadge)
                recCard.addView(infoCol)
                viewAchievementsContainer.addView(recCard)
            }
        }

        if (cars.length() == 0) {
            viewAchievementsContainer.addView(TextView(this).apply {
                text = "Añade primero un coche en 'Mis Coches' para desbloquear sus trofeos."
                setTextColor(Color.parseColor("#888888"))
                setPadding(0, 24, 0, 0)
            })
            return
        }

        val selectorLabel = TextView(this).apply {
            text = "SELECCIONA COCHE PARA VER SUS TROFEOS:"
            setTextColor(Color.parseColor("#AAAAAA"))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 28, 0, 8)
        }
        viewAchievementsContainer.addView(selectorLabel)

        val carNames = mutableListOf<String>()
        val carIds = mutableListOf<Long>()
        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            carIds.add(c.getLong("id"))
            carNames.add("${c.optString("brand")} ${c.optString("model")}")
        }
        if (selectedAchievementCarId == -1L || !carIds.contains(selectedAchievementCarId)) {
            selectedAchievementCarId = getActiveCarId().takeIf { carIds.contains(it) } ?: carIds[0]
        }

        val achCarSpinner = Spinner(this).apply {
            adapter = createDarkSpinnerAdapter(carNames)
            setSelection(carIds.indexOf(selectedAchievementCarId).coerceAtLeast(0))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = 20
            }
        }
        val trophiesContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        achCarSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                selectedAchievementCarId = carIds[position]
                populateTrophiesForCar(trophiesContainer, selectedAchievementCarId)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        viewAchievementsContainer.addView(achCarSpinner)
        viewAchievementsContainer.addView(trophiesContainer)
        populateTrophiesForCar(trophiesContainer, selectedAchievementCarId)
    }

    private fun populateTrophiesForCar(container: LinearLayout, carId: Long) {
        container.removeAllViews()
        val allTrips = getTripsArray()

        var maxSingleTripKm = 0.0
        var totalCumulativeKm = 0.0
        var maxCarSpeedKmh = 0.0

        for (i in 0 until allTrips.length()) {
            val tr = allTrips.getJSONObject(i)
            if (tr.optLong("carId", -1L) == carId) {
                val d = tr.optDouble("distanceKm", 0.0)
                val s = tr.optDouble("maxSpeedKmh", 0.0)
                if (d > maxSingleTripKm) maxSingleTripKm = d
                totalCumulativeKm += d
                if (s > maxCarSpeedKmh) maxCarSpeedKmh = s
            }
        }

        container.addView(TextView(this).apply {
            text = "🛣️ TROFEOS DE DISTANCIA (10 a 1.000 km por trayecto | 10k y 100k acumulados)"
            setTextColor(Color.parseColor("#00E676"))
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 8, 0, 12)
        })

        data class KmTrophy(val targetKm: Double, val title: String, val cumulative: Boolean)
        val kmTrophies = listOf(
            KmTrophy(10.0, "¡A por el pan!", false),
            KmTrophy(50.0, "¡Buen viaje!", false),
            KmTrophy(100.0, "¿Viajecito de negocios?", false),
            KmTrophy(500.0, "¡Disfruta las vacaciones!", false),
            KmTrophy(1000.0, "De ruta por el colorado", false),
            KmTrophy(10000.0, "¡Revisa mantenimientos!", true),
            KmTrophy(100000.0, "¡¡¡Vehículo amortizado!!!", true)
        )

        for (t in kmTrophies) {
            val currentVal = if (t.cumulative) totalCumulativeKm else maxSingleTripKm
            val unlocked = currentVal >= t.targetKm
            val modeLabel = if (t.cumulative) "Acumulado en este coche" else "En un solo trayecto"
            val progressText = "${String.format("%.1f", currentVal)} / ${String.format("%.0f", t.targetKm)} km ($modeLabel)"
            container.addView(createTrophyCard("${String.format("%.0f", t.targetKm)} km — ${t.title}", progressText, unlocked))
        }

        container.addView(TextView(this).apply {
            text = "⚡ TROFEOS DE VELOCIDAD PUNTA (En este coche)"
            setTextColor(Color.parseColor("#29B6F6"))
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 28, 0, 12)
        })

        val speedTrophies = listOf(
            60.0 to "¡Si vas en bici eres un crack!",
            90.0 to "¡Al carril derecho!",
            120.0 to "Recuerda que en España no se puede más...",
            150.0 to "¿Tienes prisa?",
            180.0 to "Disfruta la Autobahn jj",
            200.0 to "Buena nave",
            220.0 to "Diría que le pisas...",
            240.0 to "Trofeo solo apto para Deportivos ;)",
            250.0 to "Si te limita tu coche alemán... ¡Lo siento!",
            300.0 to "¿Quién te hizo tanto daño?",
            400.0 to "¿Quieres viajar al futuro o al pasado?"
        )

        for ((targetSpd, label) in speedTrophies) {
            val unlocked = maxCarSpeedKmh >= targetSpd
            val progressText = "Punta registrada: ${String.format("%.0f", maxCarSpeedKmh)} / ${String.format("%.0f", targetSpd)} km/h"
            container.addView(createTrophyCard("${String.format("%.0f", targetSpd)} km/h — $label", progressText, unlocked))
        }
    }

    private fun createTrophyCard(titleText: String, subText: String, unlocked: Boolean): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor(if (unlocked) "#1B2E22" else "#1A1A1A"))
            setPadding(22, 16, 22, 16)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = 10
            }
        }
        val iconTv = TextView(this).apply {
            text = if (unlocked) "🏆" else "🔒"
            textSize = 22f
            setPadding(0, 0, 20, 0)
        }
        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        textCol.addView(TextView(this).apply {
            text = titleText
            setTextColor(Color.parseColor(if (unlocked) "#FFD54F" else "#888888"))
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
        })
        textCol.addView(TextView(this).apply {
            text = if (unlocked) "¡DESBLOQUEADO! ($subText)" else subText
            setTextColor(Color.parseColor(if (unlocked) "#00E676" else "#666666"))
            textSize = 12f
        })
        card.addView(iconTv)
        card.addView(textCol)
        return card
    }

    // ==================== PERFIL CON FILTRO AÑO -> MES (DESDE OCTUBRE 2026) ====================

    private fun renderProfileSection() {
        viewProfileContainer.removeAllViews()
        val cars = getCarsArray()
        val allTrips = getTripsArray()

        var totalKmAllTime = 0.0
        var maxSpeedUser = 0.0
        var maxSpeedCarName = "-"
        var totalCostAllTime = 0.0
        var totalLitersAllTime = 0.0

        for (i in 0 until allTrips.length()) {
            val tr = allTrips.getJSONObject(i)
            val d = tr.optDouble("distanceKm", 0.0)
            val s = tr.optDouble("maxSpeedKmh", 0.0)
            val cons = tr.optDouble("consumption", 0.0)
            val pr = tr.optDouble("fuelPrice", 0.0)
            val liters = (d / 100.0) * cons
            val cost = liters * pr

            totalKmAllTime += d
            totalLitersAllTime += liters
            totalCostAllTime += cost
            if (s > maxSpeedUser) {
                maxSpeedUser = s
                maxSpeedCarName = tr.optString("carName", "Coche")
            }
        }

        val title = TextView(this).apply {
            text = "👤 RESUMEN DE CONDUCTOR"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 4, 0, 14)
        }
        viewProfileContainer.addView(title)

        val rowA = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        createMetricCard(rowA, "KM TOTALES APP", "${String.format("%.2f", totalKmAllTime)} km", "#29B6F6")
        createMetricCard(rowA, "RÉCORD PERSONAL", "${String.format("%.0f", maxSpeedUser)} km/h ($maxSpeedCarName)", "#FF5252")
        viewProfileContainer.addView(rowA)

        val rowB = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        createMetricCard(rowB, "COCHES EN GARAJE", "${cars.length()} vehículos", "#FFFFFF")
        createMetricCard(rowB, "GASTO HISTÓRICO TOTAL", "${String.format("%.2f", totalCostAllTime)} € (${String.format("%.1f", totalLitersAllTime)} L)", "#00E676")
        viewProfileContainer.addView(rowB)

        // CONTROL MENSUAL CON DOBLE FILTRO CORTO: PRIMERO AÑO, DESPUÉS MES
        val monthCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            setPadding(24, 24, 24, 24)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = 24
                bottomMargin = 20
            }
        }
        monthCard.addView(TextView(this).apply {
            text = "📅 CONTROL DE GASTO MENSUAL (Año y Mes)"
            setTextColor(Color.parseColor("#FFD54F"))
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, 12)
        })

        val filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val yearSpinner = Spinner(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 12 }
        }
        val monthSpinner = Spinner(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        filterRow.addView(yearSpinner)
        filterRow.addView(monthSpinner)

        val tvMonthSummary = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(0, 18, 0, 4)
        }

        val yearsList = listOf("2026", "2027", "2028", "2029", "2030")
        val allMonthsEs = listOf(
            "01" to "Enero", "02" to "Febrero", "03" to "Marzo", "04" to "Abril",
            "05" to "Mayo", "06" to "Junio", "07" to "Julio", "08" to "Agosto",
            "09" to "Septiembre", "10" to "Octubre", "11" to "Noviembre", "12" to "Diciembre"
        )

        var activeMonthPairs = listOf<Pair<String, String>>()

        fun recalculateMonthlyStats(selectedYear: String, selectedMonthNum: String) {
            val targetKey = "$selectedMonthNum/$selectedYear"
            var mKm = 0.0
            var mLiters = 0.0
            var mCost = 0.0
            var mCount = 0

            for (i in 0 until allTrips.length()) {
                val tr = allTrips.getJSONObject(i)
                val dateStr = tr.optString("date", "")
                val tripMonthKey = tr.optString("monthYear", "").ifEmpty {
                    if (dateStr.length >= 10) dateStr.substring(3, 10) else ""
                }
                if (tripMonthKey == targetKey) {
                    val d = tr.optDouble("distanceKm", 0.0)
                    val cons = tr.optDouble("consumption", 0.0)
                    val pr = tr.optDouble("fuelPrice", 0.0)
                    val l = (d / 100.0) * cons
                    mKm += d
                    mLiters += l
                    mCost += l * pr
                    mCount++
                }
            }

            tvMonthSummary.text =
                "• Trayectos en $targetKey: $mCount\n" +
                "• Distancia del mes: ${String.format("%.2f", mKm)} km\n" +
                "• Combustible consumido: ${String.format("%.2f", mLiters)} L\n" +
                "• Gasto total del mes: ${String.format("%.2f", mCost)} €"
        }

        yearSpinner.adapter = createDarkSpinnerAdapter(yearsList)
        val nowYear = SimpleDateFormat("yyyy", Locale.getDefault()).format(Date())
        val nowMonth = SimpleDateFormat("MM", Locale.getDefault()).format(Date())
        yearSpinner.setSelection(yearsList.indexOf(nowYear).coerceAtLeast(0))

        yearSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val chosenYear = yearsList[position]
                activeMonthPairs = if (chosenYear == "2026") {
                    allMonthsEs.subList(9, 12) // Octubre, Noviembre, Diciembre para 2026
                } else {
                    allMonthsEs
                }
                monthSpinner.adapter = createDarkSpinnerAdapter(activeMonthPairs.map { it.second })
                val mIdx = activeMonthPairs.indexOfFirst { it.first == nowMonth }.coerceAtLeast(0)
                monthSpinner.setSelection(mIdx)
                recalculateMonthlyStats(chosenYear, activeMonthPairs[mIdx].first)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        monthSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val chosenYear = yearsList[yearSpinner.selectedItemPosition]
                if (position in activeMonthPairs.indices) {
                    recalculateMonthlyStats(chosenYear, activeMonthPairs[position].first)
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        monthCard.addView(filterRow)
        monthCard.addView(tvMonthSummary)
        viewProfileContainer.addView(monthCard)

        // DESGLOSE POR COCHE EN EL PERFIL
        viewProfileContainer.addView(TextView(this).apply {
            text = "🚗 RESUMEN POR VEHÍCULO EN PROPIEDAD"
            setTextColor(Color.parseColor("#AAAAAA"))
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 12, 0, 12)
        })

        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            val cId = c.getLong("id")
            val name = "${c.optString("brand")} ${c.optString("model")}"
            var cKm = 0.0
            var cCost = 0.0
            var cMaxSpd = 0.0

            for (t in 0 until allTrips.length()) {
                val tr = allTrips.getJSONObject(t)
                if (tr.optLong("carId", -1L) == cId) {
                    val d = tr.optDouble("distanceKm", 0.0)
                    val s = tr.optDouble("maxSpeedKmh", 0.0)
                    val cons = tr.optDouble("consumption", 0.0)
                    val pr = tr.optDouble("fuelPrice", 0.0)
                    cKm += d
                    cCost += (d / 100.0) * cons * pr
                    if (s > cMaxSpd) cMaxSpd = s
                }
            }

            val carSummaryCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#1E1E1E"))
                setPadding(22, 16, 22, 16)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = 10
                }
            }
            carSummaryCard.addView(TextView(this).apply {
                text = name
                setTextColor(Color.WHITE)
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
            })
            carSummaryCard.addView(TextView(this).apply {
                text = "Recorrido: ${String.format("%.1f", cKm)} km | Punta: ${String.format("%.0f", cMaxSpd)} km/h | Gastado: ${String.format("%.2f", cCost)} €"
                setTextColor(Color.parseColor("#00E676"))
                textSize = 13f
            })
            viewProfileContainer.addView(carSummaryCard)
        }
    }

    // ==================== GRABACIÓN, DETALLE CON MAPA Y TARJETAS DE HISTORIAL ====================

    private fun toggleTracking() {
        if (!TrackService.isTracking) {
            if (!hasLocationPermission()) {
                checkPermissions()
                return
            }
            if (getCarsArray().length() == 0) {
                Toast.makeText(this, "Primero añade tu coche (Marca, Modelo y Consumo)", Toast.LENGTH_LONG).show()
                showAddCarDialog()
                return
            }
            savedRouteMaxPoint = null
            savedRouteMaxSpeedVal = 0.0
            val intent = Intent(this, TrackService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            updateButtonState(true)
        } else {
            val newTrophies = saveCurrentTripAndCheckAchievements()
            stopService(Intent(this, TrackService::class.java))
            updateButtonState(false)
            renderRecentHistory()

            if (newTrophies.isNotEmpty()) {
                AlertDialog.Builder(this)
                    .setTitle("🏆 ¡NUEVO LOGRO DESBLOQUEADO!")
                    .setMessage("¡Enhorabuena! En este trayecto has desbloqueado:\n\n" + newTrophies.joinToString("\n") { "• 🏆 $it" })
                    .setPositiveButton("¡Genial!", null)
                    .show()
            }
        }
    }

    private fun updateButtonState(tracking: Boolean) {
        if (tracking) {
            btnStartStop.text = "FINALIZAR Y GUARDAR TRAYECTO"
            btnStartStop.setBackgroundColor(Color.parseColor("#FF5252"))
            btnStartStop.setTextColor(Color.WHITE)
            btnPauseResume.visibility = View.VISIBLE
        } else {
            btnStartStop.text = "INICIAR RUTA"
            btnStartStop.setBackgroundColor(Color.parseColor("#00E676"))
            btnStartStop.setTextColor(Color.BLACK)
            btnPauseResume.visibility = View.GONE
            tvPauseBanner.visibility = View.GONE
        }
    }

    private fun updateLiveUI() {
        val dist = TrackService.distanceKm
        val elapsedSec = TrackService.activeDurationSec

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

        if (TrackService.isTracking) {
            btnPauseResume.visibility = View.VISIBLE
            if (TrackService.isPaused) {
                btnPauseResume.text = "▶ REANUDAR TRAYECTO"
                btnPauseResume.setBackgroundColor(Color.parseColor("#00E676"))
                tvPauseBanner.visibility = View.VISIBLE
                tvPauseBanner.text = if (TrackService.isAutoPaused) {
                    "⏸ AUTO-PAUSA (+3 min parado). Se reanudará al moverte 10 s (${TrackService.movingResumeSec}/10 s)"
                } else {
                    "⏸ TRAYECTO EN PAUSA MANUAL (O muévete 10 s para reanudar: ${TrackService.movingResumeSec}/10 s)"
                }
            } else {
                btnPauseResume.text = "⏸ PAUSAR TRAYECTO"
                btnPauseResume.setBackgroundColor(Color.parseColor("#FFD54F"))
                tvPauseBanner.visibility = View.GONE
            }
        }

        TrackService.currentGeoPoint?.let { currentUserGeoPoint = it }

        if (TrackService.isTracking && TrackService.routePoints.isNotEmpty()) {
            polyline.setPoints(ArrayList(TrackService.routePoints))
            mapView.controller.setCenter(TrackService.routePoints.last())
        }
        mapView.invalidate()
    }

    private fun getTripsArray(): JSONArray {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        return JSONArray(prefs.getString("history_json", "[]"))
    }

    private fun saveCurrentTripAndCheckAchievements(): List<String> {
        val dist = TrackService.distanceKm
        val elapsedSec = TrackService.activeDurationSec
        val avgSpeed = if (elapsedSec > 5) (dist / (elapsedSec / 3600.0)) else 0.0
        val cons = parseDoubleSafe(etConsumption.text.toString())
        val price = parseDoubleSafe(etFuelPrice.text.toString())

        val cars = getCarsArray()
        val activeId = getActiveCarId()
        var activeCarName = "Coche"
        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            if (c.getLong("id") == activeId) {
                activeCarName = "${c.optString("brand")} ${c.optString("model")}"
                break
            }
        }

        val oldHistory = getTripsArray()
        val beforeUnlocked = getUnlockedTrophyTitlesForCar(activeId, oldHistory)

        val maxPt = TrackService.maxSpeedPoint ?: TrackService.routePoints.lastOrNull()
        val now = Date()
        val tripJson = JSONObject().apply {
            put("id", System.currentTimeMillis())
            put("carId", activeId)
            put("carName", activeCarName)
            put("date", SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(now))
            put("monthYear", SimpleDateFormat("MM/yyyy", Locale.getDefault()).format(now))
            put("distanceKm", dist)
            put("durationSec", elapsedSec)
            put("avgSpeedKmh", avgSpeed)
            put("maxSpeedKmh", TrackService.maxSpeedKmh)
            put("consumption", cons)
            put("fuelPrice", price)
            if (maxPt != null) {
                put("maxSpeedLat", maxPt.latitude)
                put("maxSpeedLon", maxPt.longitude)
            }

            val ptsArray = JSONArray()
            for (pt in TrackService.routePoints) {
                ptsArray.put(JSONArray().put(pt.latitude).put(pt.longitude))
            }
            put("points", ptsArray)
        }

        val newArray = JSONArray()
        newArray.put(tripJson)
        for (i in 0 until oldHistory.length()) {
            newArray.put(oldHistory.getJSONObject(i))
        }
        getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
            .edit().putString("history_json", newArray.toString()).apply()

        val afterUnlocked = getUnlockedTrophyTitlesForCar(activeId, newArray)
        return (afterUnlocked - beforeUnlocked).toList()
    }

    private fun renderRecentHistory() {
        recentHistoryContainer.removeAllViews()
        val historyArray = getTripsArray()

        var shownCount = 0
        for (i in 0 until historyArray.length()) {
            val item = historyArray.getJSONObject(i)
            if (recentFilterCarId == -1L || item.optLong("carId", -1L) == recentFilterCarId) {
                shownCount++
                recentHistoryContainer.addView(createTripHistoryCard(i, item, false) {
                    renderRecentHistory()
                })
            }
        }

        if (shownCount == 0) {
            recentHistoryContainer.addView(TextView(this).apply {
                text = "No hay trayectos guardados para este filtro."
                setTextColor(Color.parseColor("#666666"))
                setPadding(8, 8, 8, 8)
            })
        }
    }

    private fun createTripHistoryCard(index: Int, item: JSONObject, isHighlighted: Boolean, onChanged: () -> Unit): View {
        val dist = item.optDouble("distanceKm", 0.0)
        val maxSpd = item.optDouble("maxSpeedKmh", 0.0)
        val avgSpd = item.optDouble("avgSpeedKmh", 0.0)
        val cons = item.optDouble("consumption", 0.0)
        val price = item.optDouble("fuelPrice", 0.0)
        val carName = item.optString("carName", "Sin coche asignado")
        val liters = (dist / 100.0) * cons
        val cost = liters * price

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(if (isHighlighted) "#2E3B2F" else "#1E1E1E"))
            setPadding(24, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = 14
            }
            setOnClickListener {
                drawSavedRouteOnMainMap(item)
                showTripMapAndEditDialog(index, item, onChanged)
            }
        }

        val topLine = TextView(this).apply {
            text = "🚗 $carName  |  ${item.optString("date")}  —  ${String.format("%.2f", dist)} km"
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
        }
        val midLine = TextView(this).apply {
            text = "Media: ${String.format("%.1f", avgSpd)} km/h | 📍 Punta: ${String.format("%.0f", maxSpd)} km/h"
            setTextColor(Color.parseColor("#29B6F6"))
            textSize = 13f
            setPadding(0, 4, 0, 4)
        }
        val bottomLine = TextView(this).apply {
            text = "Total: ${String.format("%.2f", cost)} € (${String.format("%.2f", liters)} L a ${String.format("%.1f", cons)} L/100km)  [Toca para ver Mapa]"
            setTextColor(Color.parseColor("#00E676"))
            textSize = 13f
        }

        card.addView(topLine)
        card.addView(midLine)
        card.addView(bottomLine)
        return card
    }

    private fun extractGeoPointsAndMaxPoint(tripJson: JSONObject): Pair<List<GeoPoint>, GeoPoint?> {
        val ptsArray = tripJson.optJSONArray("points")
        val geoPoints = mutableListOf<GeoPoint>()
        if (ptsArray != null) {
            for (i in 0 until ptsArray.length()) {
                val pair = ptsArray.getJSONArray(i)
                geoPoints.add(GeoPoint(pair.getDouble(0), pair.getDouble(1)))
            }
        }
        val maxPt = if (tripJson.has("maxSpeedLat") && tripJson.has("maxSpeedLon")) {
            GeoPoint(tripJson.getDouble("maxSpeedLat"), tripJson.getDouble("maxSpeedLon"))
        } else {
            geoPoints.lastOrNull()
        }
        return geoPoints to maxPt
    }

    private fun drawSavedRouteOnMainMap(tripJson: JSONObject) {
        val (geoPoints, maxPt) = extractGeoPointsAndMaxPoint(tripJson)
        savedRouteMaxPoint = maxPt
        savedRouteMaxSpeedVal = tripJson.optDouble("maxSpeedKmh", 0.0)
        if (geoPoints.isNotEmpty()) {
            polyline.setPoints(geoPoints)
            mapView.controller.setZoom(15.5)
            mapView.controller.setCenter(maxPt ?: geoPoints.first())
            mapView.invalidate()
        }
    }

    // VISTA DE TRAYECTO: MAPA PRINCIPAL CON PUNTO DE VELOCIDAD PUNTA + EDICIÓN SECUNDARIA DEBAJO
    private fun showTripMapAndEditDialog(index: Int, tripJson: JSONObject, onChanged: () -> Unit) {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#181818"))
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 16)
        }

        val (geoPoints, maxPt) = extractGeoPointsAndMaxPoint(tripJson)
        val maxSpd = tripJson.optDouble("maxSpeedKmh", 0.0)
        val avgSpd = tripJson.optDouble("avgSpeedKmh", 0.0)
        val dist = tripJson.optDouble("distanceKm", 0.0)

        // 1. MAPA PROTAGONISTA DEL TRAYECTO CON MARCADOR DE VELOCIDAD PUNTA
        val detailMap = MapView(this).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(15.5)
            controller.setCenter(maxPt ?: geoPoints.firstOrNull() ?: GeoPoint(40.4168, -3.7038))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 580).apply {
                bottomMargin = 14
            }
        }
        lockMapTouchScroll(detailMap)

        val detailPoly = Polyline().apply {
            outlinePaint.color = Color.parseColor("#29B6F6")
            outlinePaint.strokeWidth = 12f
            if (geoPoints.isNotEmpty()) setPoints(geoPoints)
        }
        val maxPointOverlay = object : Overlay() {
            private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
            private val pinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF1744"); style = Paint.Style.FILL }
            private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(225, 20, 20, 20); style = Paint.Style.FILL }
            private val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FFD54F")
                textSize = 28f
                typeface = Typeface.DEFAULT_BOLD
            }

            override fun draw(canvas: Canvas?, map: MapView?, shadow: Boolean) {
                if (shadow || canvas == null || map == null || maxPt == null) return
                val p = Point()
                map.projection.toPixels(maxPt, p)
                canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 19f, borderPaint)
                canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 14f, pinPaint)
                val label = "📍 Punta: ${String.format("%.0f", maxSpd)} km/h"
                val tw = txtPaint.measureText(label)
                val rect = RectF(p.x - tw / 2 - 14f, p.y - 66f, p.x + tw / 2 + 14f, p.y - 24f)
                canvas.drawRoundRect(rect, 10f, 10f, bgPaint)
                canvas.drawText(label, p.x - tw / 2, p.y - 34f, txtPaint)
            }
        }
        detailMap.overlays.add(detailPoly)
        detailMap.overlays.add(maxPointOverlay)
        container.addView(detailMap)

        // Resumen del tramo debajo del mapa
        val statsTv = TextView(this).apply {
            text = "Distancia: ${String.format("%.2f", dist)} km  |  Media: ${String.format("%.1f", avgSpd)} km/h  |  🔴 Punta: ${String.format("%.0f", maxSpd)} km/h"
            setTextColor(Color.WHITE)
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 4, 0, 18)
        }
        container.addView(statsTv)

        // 2. SECCIÓN SECUNDARIA: AJUSTAR CONSUMO Y PRECIO DE GASOLINA
        val editHeader = TextView(this).apply {
            text = "⚙️ Ajustar consumo o precio de gasolina (Opcional):"
            setTextColor(Color.parseColor("#AAAAAA"))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 8, 0, 8)
        }
        container.addView(editHeader)

        val editRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val inputCons = createInputField(editRow, "Consumo (L/100km)", tripJson.optDouble("consumption", 6.8).toString())
        val inputPrice = createInputField(editRow, "Gasolina (€/L)", tripJson.optDouble("fuelPrice", 1.55).toString())
        container.addView(editRow)

        scroll.addView(container)

        AlertDialog.Builder(this)
            .setTitle("${tripJson.optString("carName")} — ${tripJson.optString("date")}")
            .setView(scroll)
            .setPositiveButton("Guardar cambios") { _, _ ->
                tripJson.put("consumption", parseDoubleSafe(inputCons.text.toString()))
                tripJson.put("fuelPrice", parseDoubleSafe(inputPrice.text.toString()))

                val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
                val historyArray = getTripsArray()
                historyArray.put(index, tripJson)
                prefs.edit().putString("history_json", historyArray.toString()).apply()
                onChanged()
            }
            .setNeutralButton("Borrar ruta") { _, _ ->
                val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
                val historyArray = getTripsArray()
                val updated = JSONArray()
                for (i in 0 until historyArray.length()) {
                    if (i != index) updated.put(historyArray.getJSONObject(i))
                }
                prefs.edit().putString("history_json", updated.toString()).apply()
                onChanged()
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    // ==================== COMPONENTES AUXILIARES Y GPS EN VIVO ====================

    private fun createDarkSpinnerAdapter(items: List<String>): ArrayAdapter<String> {
        return object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val tv = super.getView(position, convertView, parent) as TextView
                tv.setTextColor(Color.WHITE)
                tv.textSize = 13f
                tv.setTypeface(null, Typeface.BOLD)
                return tv
            }
            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                val tv = super.getDropDownView(position, convertView, parent) as TextView
                tv.setTextColor(Color.WHITE)
                tv.setBackgroundColor(Color.parseColor("#262626"))
                tv.setPadding(32, 24, 32, 24)
                return tv
            }
        }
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
            textSize = 16f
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

    private fun parseDoubleSafe(str: String): Double {
        return str.replace(',', '.').toDoubleOrNull() ?: 0.0
    }

    @SuppressLint("MissingPermission")
    private fun startIdleLocationUpdates() {
        if (!hasLocationPermission()) return
        try {
            val lastGps = idleLocationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            val lastNet = idleLocationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            val bestLast = when {
                lastGps != null && lastNet != null -> if (lastGps.time >= lastNet.time) lastGps else lastNet
                lastGps != null -> lastGps
                else -> lastNet
            }
            bestLast?.let {
                val pt = GeoPoint(it.latitude, it.longitude)
                currentUserGeoPoint = pt
                if (!hasCenteredInitially) {
                    hasCenteredInitially = true
                    mapView.controller.setZoom(16.0)
                    mapView.controller.setCenter(pt)
                }
                mapView.invalidate()
            }

            if (idleLocationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                idleLocationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 2f, idleLocationListener, Looper.getMainLooper())
            }
            if (idleLocationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                idleLocationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2000L, 5f, idleLocationListener, Looper.getMainLooper())
            }
        } catch (_: Exception) {}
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

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (hasLocationPermission()) {
            startIdleLocationUpdates()
        }
    }

    override fun onResume() {
        super.onResume()
        mapView.onResume()
        startIdleLocationUpdates()
        updateButtonState(TrackService.isTracking)
        updateLiveUI()
        TrackService.onUpdate = { runOnUiThread { updateLiveUI() } }
    }

    override fun onPause() {
        super.onPause()
        mapView.onPause()
        idleLocationManager.removeUpdates(idleLocationListener)
        TrackService.onUpdate = null
    }
}
