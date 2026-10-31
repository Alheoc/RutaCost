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
    private var savedRouteMaxSpeedVal = 0.0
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
    private var recentFilterCarId = -1L
    private var selectedGarageCarId = -1L
    private var selectedAchievementCarId = -1L
    private var highlightedTripId = -1L
    private var suppressConsumptionWatcher = false

    private val idleLocationListener = object : LocationListener {
        override fun onLocationChanged(loc: Location) {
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

        val headerBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            setPadding(24, 16, 24, 16)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 20 }
        }
        headerBar.addView(label("RutaCost", 18f, "#00E676", true).apply { setPadding(0, 0, 24, 0) })
        navSpinner = Spinner(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            adapter = createDarkSpinnerAdapter(listOf("📍 Mapa y Ruta en Vivo", "🚗 Mis Coches e Historial", "🏆 Logros y Top 5", "👤 Mi Perfil y Gastos"))
        }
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
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                viewMapContainer.visibility = if (pos == 0) View.VISIBLE else View.GONE
                viewGarageContainer.visibility = if (pos == 1) View.VISIBLE else View.GONE
                viewAchievementsContainer.visibility = if (pos == 2) View.VISIBLE else View.GONE
                viewProfileContainer.visibility = if (pos == 3) View.VISIBLE else View.GONE
                when (pos) {
                    0 -> { refreshActiveCarSpinner(); refreshRecentFilterSpinner(); renderRecentHistory() }
                    1 -> renderGarageSection()
                    2 -> renderAchievementsSection()
                    3 -> renderProfileSection()
                }
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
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
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> v.parent?.requestDisallowInterceptTouchEvent(true)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.parent?.requestDisallowInterceptTouchEvent(false)
            }
            false
        }
    }

    private fun buildMapSection() {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)

        val carBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            setPadding(20, 12, 20, 12)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
        }
        activeCarSpinner = Spinner(this).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        val btnAddCarQuick = Button(this).apply {
            text = "+ Coche"
            textSize = 12f
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.parseColor("#29B6F6"))
            setOnClickListener { showAddCarDialog() }
        }
        carBar.addView(label("Coche:", 13f, "#BBBBBB").apply { setPadding(0, 0, 14, 0) })
        carBar.addView(activeCarSpinner)
        carBar.addView(btnAddCarQuick)
        viewMapContainer.addView(carBar)

        mapView = MapView(this).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(15.5)
            controller.setCenter(GeoPoint(40.4168, -3.7038))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 640).apply { bottomMargin = 8 }
        }
        lockMapTouchScroll(mapView)

        polyline = Polyline().apply {
            outlinePaint.color = Color.parseColor("#29B6F6")
            outlinePaint.strokeWidth = 12f
        }
        mapView.overlays.add(polyline)
        mapView.overlays.add(createMapMarkersOverlay(true))
        viewMapContainer.addView(mapView)

        viewMapContainer.addView(Button(this).apply {
            text = "🎯 Centrar en mi ubicación actual"
            textSize = 12f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#263238"))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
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
        })

        tvPauseBanner = label("", 13f, "#000000", true).apply {
            setBackgroundColor(Color.parseColor("#FFD54F"))
            gravity = Gravity.CENTER
            setPadding(16, 12, 16, 12)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
        }
        viewMapContainer.addView(tvPauseBanner)

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tvSpeed = createMetricCard(row1, "VEL. ACTUAL", "0 km/h", "#29B6F6")
        tvMaxSpeed = createMetricCard(row1, "VEL. PUNTA", "0 km/h", "#FF5252")
        viewMapContainer.addView(row1)

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tvAvgSpeed = createMetricCard(row2, "VEL. MEDIA", "0 km/h", "#FFFFFF")
        tvDistance = createMetricCard(row2, "DISTANCIA / TIEMPO ACTIVO", "0.00 km (00:00)", "#FFFFFF")
        viewMapContainer.addView(row2)

        val inputsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            setPadding(24, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 12; bottomMargin = 16 }
        }
        val inputRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        etConsumption = createInputField(inputRow, "Consumo (L/100km)", prefs.getString("last_cons", "6.8") ?: "6.8")
        etFuelPrice = createInputField(inputRow, "Gasolina (€/L)", prefs.getString("last_price", "1.55") ?: "1.55")
        inputsCard.addView(inputRow)

        tvCost = label("Gasto actual: 0.00 € (0.00 L)", 20f, "#00E676", true).apply {
            gravity = Gravity.CENTER
            setPadding(0, 16, 0, 4)
        }
        inputsCard.addView(tvCost)
        viewMapContainer.addView(inputsCard)

        val watcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                if (suppressConsumptionWatcher) return
                prefs.edit().putString("last_cons", etConsumption.text.toString()).putString("last_price", etFuelPrice.text.toString()).apply()
                updateLiveUI()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }
        etConsumption.addTextChangedListener(watcher)
        etFuelPrice.addTextChangedListener(watcher)

        btnPauseResume = Button(this).apply {
            text = "⏸ PAUSAR TRAYECTO"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.parseColor("#FFD54F"))
            setPadding(0, 22, 0, 22)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
            setOnClickListener { TrackService.toggleManualPause(); updateLiveUI() }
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

        val filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 36, 0, 12)
        }
        filterRow.addView(label("TRAYECTOS RECIENTES:", 13f, "#AAAAAA", true).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        recentFilterSpinner = Spinner(this)
        filterRow.addView(recentFilterSpinner)
        viewMapContainer.addView(filterRow)

        recentHistoryContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        viewMapContainer.addView(recentHistoryContainer)
    }

    private fun createMapMarkersOverlay(isMainMap: Boolean, customMaxPt: GeoPoint? = null, customMaxSpd: Double = 0.0): Overlay {
        return object : Overlay() {
            private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(65, 41, 182, 246); style = Paint.Style.FILL }
            private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
            private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#007AFF"); style = Paint.Style.FILL }
            private val maxPinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF1744"); style = Paint.Style.FILL }
            private val textBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(225, 20, 20, 20); style = Paint.Style.FILL }
            private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFD54F"); textSize = 28f; typeface = Typeface.DEFAULT_BOLD }

            override fun draw(canvas: Canvas?, map: MapView?, shadow: Boolean) {
                if (shadow || canvas == null || map == null) return
                if (isMainMap) {
                    val loc = currentUserGeoPoint ?: TrackService.currentGeoPoint
                    if (loc != null) {
                        val pt = Point()
                        map.projection.toPixels(loc, pt)
                        canvas.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 38f, haloPaint)
                        canvas.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 17f, borderPaint)
                        canvas.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 12f, dotPaint)
                    }
                }
                val maxPt = if (!isMainMap) customMaxPt else if (TrackService.isTracking) TrackService.maxSpeedPoint else savedRouteMaxPoint
                val maxSpd = if (!isMainMap) customMaxSpd else if (TrackService.isTracking) TrackService.maxSpeedKmh else savedRouteMaxSpeedVal
                if (maxPt != null && maxSpd > 0.0) {
                    val p = Point()
                    map.projection.toPixels(maxPt, p)
                    canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 18f, borderPaint)
                    canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 13f, maxPinPaint)
                    val txt = "📍 Punta: ${String.format("%.0f", maxSpd)} km/h"
                    val tw = textPaint.measureText(txt)
                    val rect = RectF(p.x - tw / 2 - 14f, p.y - 66f, p.x + tw / 2 + 14f, p.y - 24f)
                    canvas.drawRoundRect(rect, 10f, 10f, textBgPaint)
                    canvas.drawText(txt, p.x - tw / 2, p.y - 34f, textPaint)
                }
            }
        }
    }

    private fun getCarsArray(): JSONArray = JSONArray(getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).getString("cars_json", "[]"))
    private fun saveCarsArray(arr: JSONArray) = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putString("cars_json", arr.toString()).apply()
    private fun getActiveCarId(): Long = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).getLong("active_car_id", -1L)
    private fun setActiveCarId(id: Long) = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putLong("active_car_id", id).apply()
    private fun getTripsArray(): JSONArray = JSONArray(getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).getString("history_json", "[]"))

    private fun refreshActiveCarSpinner() {
        val cars = getCarsArray()
        val names = mutableListOf<String>()
        val ids = mutableListOf<Long>()
        val consumptions = mutableListOf<Double>()

        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            ids.add(c.getLong("id"))
            val est = c.optDouble("estConsumption", 6.8)
            consumptions.add(est)
            names.add("${c.optString("brand")} ${c.optString("model")} (${String.format("%.1f", est)} L/100)")
        }
        if (names.isEmpty()) {
            names.add("Sin coche (Pulsa '+ Coche')")
            ids.add(-1L)
            consumptions.add(6.8)
        }
        activeCarSpinner.adapter = createDarkSpinnerAdapter(names)
        activeCarSpinner.setSelection(ids.indexOf(getActiveCarId()).coerceAtLeast(0))
        activeCarSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (ids[pos] != -1L) {
                    setActiveCarId(ids[pos])
                    suppressConsumptionWatcher = true
                    etConsumption.setText(String.format(Locale.US, "%.1f", consumptions[pos]))
                    suppressConsumptionWatcher = false
                    getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putString("last_cons", etConsumption.text.toString()).apply()
                    updateLiveUI()
                }
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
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
        recentFilterSpinner.setSelection(ids.indexOf(recentFilterCarId).coerceAtLeast(0))
        recentFilterSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                recentFilterCarId = ids[pos]
                renderRecentHistory()
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }

    private fun showAddCarDialog(onCreated: (() -> Unit)? = null) {
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 32, 48, 16) }
        val inputBrand = EditText(this).apply { hint = "Ej. Ford, Audi, Renault..." }
        val inputModel = EditText(this).apply { hint = "Ej. Fiesta ST, A3, Mégane..." }
        val inputCons = EditText(this).apply { setText("6.8"); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }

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
                val arr = getCarsArray()
                arr.put(JSONObject().apply { put("id", newId); put("brand", brand); put("model", model); put("estConsumption", estCons) })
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
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 32, 48, 16) }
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
                carObj.put("brand", newBrand).put("model", newModel).put("estConsumption", newCons)
                val cars = getCarsArray()
                cars.put(carIndex, carObj)
                saveCarsArray(cars)

                val trips = getTripsArray()
                for (i in 0 until trips.length()) {
                    val tr = trips.getJSONObject(i)
                    if (tr.optLong("carId", -1L) == carId) tr.put("carName", "$newBrand $newModel")
                }
                getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putString("history_json", trips.toString()).apply()
                refreshActiveCarSpinner(); refreshRecentFilterSpinner(); renderGarageSection()
            }
            .setNeutralButton("Borrar coche") { _, _ ->
                val cars = getCarsArray()
                val updated = JSONArray()
                for (i in 0 until cars.length()) if (i != carIndex) updated.put(cars.getJSONObject(i))
                saveCarsArray(updated)
                if (selectedGarageCarId == carId) selectedGarageCarId = -1L
                if (getActiveCarId() == carId) setActiveCarId(if (updated.length() > 0) updated.getJSONObject(0).getLong("id") else -1L)
                refreshActiveCarSpinner(); refreshRecentFilterSpinner(); renderGarageSection()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun renderGarageSection() {
        viewGarageContainer.removeAllViews()
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 16 }
        }
        topRow.addView(label("MIS COCHES EN PROPIEDAD", 16f, "#FFFFFF", true).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        topRow.addView(Button(this).apply {
            text = "+ Añadir Coche"
            setBackgroundColor(Color.parseColor("#00E676"))
            setTextColor(Color.BLACK)
            setOnClickListener { showAddCarDialog { renderGarageSection() } }
        })
        viewGarageContainer.addView(topRow)

        val cars = getCarsArray()
        if (cars.length() == 0) {
            viewGarageContainer.addView(label("Aún no has registrado ningún coche. Pulsa '+ Añadir Coche'.", 14f, "#888888"))
            return
        }
        if (selectedGarageCarId == -1L) selectedGarageCarId = getActiveCarId().takeIf { it != -1L } ?: cars.getJSONObject(0).getLong("id")
        val allTrips = getTripsArray()

        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            val cId = c.getLong("id")
            val brand = c.optString("brand")
            val model = c.optString("model")
            val estCons = c.optDouble("estConsumption", 6.8)
            var carKm = 0.0; var carCost = 0.0; var carTripsCount = 0

            for (t in 0 until allTrips.length()) {
                val tr = allTrips.getJSONObject(t)
                if (tr.optLong("carId", -1L) == cId) {
                    val d = tr.optDouble("distanceKm", 0.0)
                    carKm += d
                    carCost += (d / 100.0) * tr.optDouble("consumption", estCons) * tr.optDouble("fuelPrice", 1.55)
                    carTripsCount++
                }
            }

            val isSel = (cId == selectedGarageCarId)
            val folderCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor(if (isSel) "#263238" else "#1E1E1E"))
                setPadding(24, 20, 24, 20)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
                setOnClickListener { selectedGarageCarId = cId; setActiveCarId(cId); renderGarageSection() }
            }
            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            head.addView(label("📁 $brand $model ${if (isSel) "(Abierto)" else ""}", 16f, if (isSel) "#00E676" else "#FFFFFF", true).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            head.addView(Button(this).apply {
                text = "✏️ Editar / Borrar"
                textSize = 11f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#37474F"))
                setOnClickListener { showEditCarDialog(i, c) }
            })
            folderCard.addView(head)
            folderCard.addView(label("Consumo base: ${String.format("%.1f", estCons)} L/100km | $carTripsCount rutas | Total: ${String.format("%.1f", carKm)} km (${String.format("%.2f", carCost)} €)", 13f, "#BBBBBB").apply { setPadding(0, 8, 0, 0) })
            viewGarageContainer.addView(folderCard)
        }

        val selCar = (0 until cars.length()).map { cars.getJSONObject(it) }.firstOrNull { it.getLong("id") == selectedGarageCarId } ?: cars.getJSONObject(0)
        val selName = "${selCar.optString("brand")} ${selCar.optString("model")}"
        viewGarageContainer.addView(label("HISTORIAL DE: ${selName.uppercase()}", 14f, "#29B6F6", true).apply { setPadding(0, 28, 0, 12) })

        var count = 0
        for (i in 0 until allTrips.length()) {
            val item = allTrips.getJSONObject(i)
            if (item.optLong("carId", -1L) == selectedGarageCarId) {
                count++
                viewGarageContainer.addView(createTripHistoryCard(i, item, item.optLong("id", -2L) == highlightedTripId) { renderGarageSection() })
            }
        }
        highlightedTripId = -1L
        if (count == 0) viewGarageContainer.addView(label("No hay trayectos registrados en la carpeta de $selName.", 13f, "#777777"))
    }

    private val kmTrophiesList = listOf(
        Triple(10.0, "¡A por el pan!", false),
        Triple(50.0, "¡Buen viaje!", false),
        Triple(100.0, "¿Viajecito de negocios?", false),
        Triple(500.0, "¡Disfruta las vacaciones!", false),
        Triple(1000.0, "De ruta por el colorado", false),
        Triple(10000.0, "¡Revisa mantenimientos!", true),
        Triple(100000.0, "¡¡¡Vehículo amortizado!!!", true)
    )

    private val speedTrophiesList = listOf(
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

    private fun getUnlockedTrophyTitlesForCar(carId: Long, tripsArray: JSONArray): Set<String> {
        var maxSingleKm = 0.0; var totalCumKm = 0.0; var maxSpd = 0.0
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
        for ((target, title, isCum) in kmTrophiesList) {
            if ((if (isCum) totalCumKm else maxSingleKm) >= target) unlocked.add("${String.format("%.0f", target)} km — $title")
        }
        for ((target, title) in speedTrophiesList) {
            if (maxSpd >= target) unlocked.add("${String.format("%.0f", target)} km/h — $title")
        }
        return unlocked
    }

    private fun renderAchievementsSection() {
        viewAchievementsContainer.removeAllViews()
        val cars = getCarsArray()
        val allTrips = getTripsArray()

        viewAchievementsContainer.addView(label("🔥 TOP 5 RÉCORDS DE VELOCIDAD POR COCHE", 16f, "#FF5252", true))
        viewAchievementsContainer.addView(label("Toca un récord para ir al historial del coche y ver el mapa del tramo:", 12f, "#AAAAAA").apply { setPadding(0, 4, 0, 14) })

        val bestTripPerCar = mutableMapOf<Long, Pair<Int, JSONObject>>()
        for (i in 0 until allTrips.length()) {
            val tr = allTrips.getJSONObject(i)
            val cId = tr.optLong("carId", -1L)
            val spd = tr.optDouble("maxSpeedKmh", 0.0)
            val cur = bestTripPerCar[cId]
            if (cur == null || spd > cur.second.optDouble("maxSpeedKmh", 0.0)) bestTripPerCar[cId] = Pair(i, tr)
        }

        val topRecords = bestTripPerCar.values.sortedByDescending { it.second.optDouble("maxSpeedKmh", 0.0) }.take(5)
        if (topRecords.isEmpty()) {
            viewAchievementsContainer.addView(label("Aún no hay récords registrados.", 13f, "#777777").apply { setPadding(0, 0, 0, 20) })
        } else {
            topRecords.forEachIndexed { idx, pair ->
                val tripIdx = pair.first
                val trip = pair.second
                val recCard = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setBackgroundColor(Color.parseColor("#1E1E1E"))
                    setPadding(24, 18, 24, 18)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
                    setOnClickListener {
                        selectedGarageCarId = trip.optLong("carId", -1L)
                        highlightedTripId = trip.optLong("id", -1L)
                        navSpinner.setSelection(1)
                        showTripMapAndEditDialog(tripIdx, trip) { renderGarageSection() }
                    }
                }
                recCard.addView(label("#${idx + 1}", 18f, "#FFD54F", true).apply { setPadding(0, 0, 24, 0) })
                val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
                col.addView(label("${trip.optString("carName", "Coche")} — ${String.format("%.0f", trip.optDouble("maxSpeedKmh", 0.0))} km/h", 15f, "#FFFFFF", true))
                col.addView(label("${trip.optString("date")} | ${String.format("%.2f", trip.optDouble("distanceKm", 0.0))} km  [Ver mapa y tramo ->]", 12f, "#29B6F6"))
                recCard.addView(col)
                viewAchievementsContainer.addView(recCard)
            }
        }

        if (cars.length() == 0) return
        viewAchievementsContainer.addView(label("SELECCIONA COCHE PARA VER SUS TROFEOS:", 12f, "#AAAAAA", true).apply { setPadding(0, 24, 0, 8) })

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

        val achSpinner = Spinner(this).apply {
            adapter = createDarkSpinnerAdapter(carNames)
            setSelection(carIds.indexOf(selectedAchievementCarId).coerceAtLeast(0))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 20 }
        }
        val trophiesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        achSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                selectedAchievementCarId = carIds[pos]
                populateTrophiesForCar(trophiesBox, selectedAchievementCarId)
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        viewAchievementsContainer.addView(achSpinner)
        viewAchievementsContainer.addView(trophiesBox)
    }

    private fun populateTrophiesForCar(container: LinearLayout, carId: Long) {
        container.removeAllViews()
        val allTrips = getTripsArray()
        var maxSingleKm = 0.0; var totalCumKm = 0.0; var maxCarSpd = 0.0

        for (i in 0 until allTrips.length()) {
            val tr = allTrips.getJSONObject(i)
            if (tr.optLong("carId", -1L) == carId) {
                val d = tr.optDouble("distanceKm", 0.0)
                val s = tr.optDouble("maxSpeedKmh", 0.0)
                if (d > maxSingleKm) maxSingleKm = d
                totalCumKm += d
                if (s > maxCarSpd) maxCarSpd = s
            }
        }

        container.addView(label("🛣️ TROFEOS DE DISTANCIA (10-1000 km por trayecto | 10k-100k acumulados)", 14f, "#00E676", true).apply { setPadding(0, 8, 0, 12) })
        for ((target, title, isCum) in kmTrophiesList) {
            val cur = if (isCum) totalCumKm else maxSingleKm
            val mode = if (isCum) "Acumulado" else "En un trayecto"
            container.addView(createTrophyCard("${String.format("%.0f", target)} km — $title", "${String.format("%.1f", cur)} / ${String.format("%.0f", target)} km ($mode)", cur >= target))
        }

        container.addView(label("⚡ TROFEOS DE VELOCIDAD PUNTA (Por coche)", 14f, "#29B6F6", true).apply { setPadding(0, 24, 0, 12) })
        for ((target, title) in speedTrophiesList) {
            container.addView(createTrophyCard("${String.format("%.0f", target)} km/h — $title", "Punta: ${String.format("%.0f", maxCarSpd)} / ${String.format("%.0f", target)} km/h", maxCarSpd >= target))
        }
    }

    private fun createTrophyCard(titleText: String, subText: String, unlocked: Boolean): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor(if (unlocked) "#1B2E22" else "#1A1A1A"))
            setPadding(22, 16, 22, 16)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
        }
        card.addView(label(if (unlocked) "🏆" else "🔒", 22f, "#FFFFFF").apply { setPadding(0, 0, 20, 0) })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        col.addView(label(titleText, 14f, if (unlocked) "#FFD54F" else "#888888", true))
        col.addView(label(if (unlocked) "¡DESBLOQUEADO! ($subText)" else subText, 12f, if (unlocked) "#00E676" else "#666666"))
        card.addView(col)
        return card
    }

    private fun renderProfileSection() {
        viewProfileContainer.removeAllViews()
        val cars = getCarsArray()
        val allTrips = getTripsArray()

        var totalKm = 0.0; var maxSpdUser = 0.0; var maxSpdCar = "-"; var totalCost = 0.0; var totalLiters = 0.0
        for (i in 0 until allTrips.length()) {
            val tr = allTrips.getJSONObject(i)
            val d = tr.optDouble("distanceKm", 0.0)
            val s = tr.optDouble("maxSpeedKmh", 0.0)
            val l = (d / 100.0) * tr.optDouble("consumption", 0.0)
            totalKm += d; totalLiters += l; totalCost += l * tr.optDouble("fuelPrice", 0.0)
            if (s > maxSpdUser) { maxSpdUser = s; maxSpdCar = tr.optString("carName", "Coche") }
        }

        viewProfileContainer.addView(label("👤 RESUMEN DE CONDUCTOR", 16f, "#FFFFFF", true).apply { setPadding(0, 4, 0, 14) })
        val rowA = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        createMetricCard(rowA, "KM TOTALES APP", "${String.format("%.2f", totalKm)} km", "#29B6F6")
        createMetricCard(rowA, "RÉCORD PERSONAL", "${String.format("%.0f", maxSpdUser)} km/h ($maxSpdCar)", "#FF5252")
        viewProfileContainer.addView(rowA)

        val rowB = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        createMetricCard(rowB, "COCHES EN GARAJE", "${cars.length()} vehículos", "#FFFFFF")
        createMetricCard(rowB, "GASTO HISTÓRICO TOTAL", "${String.format("%.2f", totalCost)} € (${String.format("%.1f", totalLiters)} L)", "#00E676")
        viewProfileContainer.addView(rowB)

        val monthCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            setPadding(24, 24, 24, 24)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 24; bottomMargin = 20 }
        }
        monthCard.addView(label("📅 CONTROL DE GASTO MENSUAL (Año -> Mes)", 14f, "#FFD54F", true).apply { setPadding(0, 0, 0, 12) })

        val filterRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val yearSpinner = Spinner(this).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 12 } }
        val monthSpinner = Spinner(this).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        filterRow.addView(yearSpinner); filterRow.addView(monthSpinner)

        val tvMonthSummary = label("", 15f, "#FFFFFF").apply { setPadding(0, 18, 0, 4) }
        val yearsList = listOf("2026", "2027", "2028", "2029", "2030")
        val allMonthsEs = listOf(
            "01" to "Enero", "02" to "Febrero", "03" to "Marzo", "04" to "Abril", "05" to "Mayo", "06" to "Junio",
            "07" to "Julio", "08" to "Agosto", "09" to "Septiembre", "10" to "Octubre", "11" to "Noviembre", "12" to "Diciembre"
        )
        var activeMonthPairs = listOf<Pair<String, String>>()

        fun updateMonthStats(y: String, m: String) {
            val key = "$m/$y"
            var mKm = 0.0; var mLit = 0.0; var mCost = 0.0; var mCnt = 0
            for (i in 0 until allTrips.length()) {
                val tr = allTrips.getJSONObject(i)
                val dt = tr.optString("date", "")
                val tKey = tr.optString("monthYear", "").ifEmpty { if (dt.length >= 10) dt.substring(3, 10) else "" }
                if (tKey == key) {
                    val d = tr.optDouble("distanceKm", 0.0)
                    val l = (d / 100.0) * tr.optDouble("consumption", 0.0)
                    mKm += d; mLit += l; mCost += l * tr.optDouble("fuelPrice", 0.0); mCnt++
                }
            }
            tvMonthSummary.text = "• Trayectos ($key): $mCnt\n• Distancia: ${String.format("%.2f", mKm)} km\n• Combustible: ${String.format("%.2f", mLit)} L\n• Gasto del mes: ${String.format("%.2f", mCost)} €"
        }

        val nowY = SimpleDateFormat("yyyy", Locale.getDefault()).format(Date())
        val nowM = SimpleDateFormat("MM", Locale.getDefault()).format(Date())
        yearSpinner.adapter = createDarkSpinnerAdapter(yearsList)
        yearSpinner.setSelection(yearsList.indexOf(nowY).coerceAtLeast(0))

        yearSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                val y = yearsList[pos]
                activeMonthPairs = if (y == "2026") allMonthsEs.subList(9, 12) else allMonthsEs
                monthSpinner.adapter = createDarkSpinnerAdapter(activeMonthPairs.map { it.second })
                val idx = activeMonthPairs.indexOfFirst { it.first == nowM }.coerceAtLeast(0)
                monthSpinner.setSelection(idx)
                updateMonthStats(y, activeMonthPairs[idx].first)
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        monthSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                val y = yearsList[yearSpinner.selectedItemPosition]
                if (pos in activeMonthPairs.indices) updateMonthStats(y, activeMonthPairs[pos].first)
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        monthCard.addView(filterRow); monthCard.addView(tvMonthSummary)
        viewProfileContainer.addView(monthCard)

        viewProfileContainer.addView(label("🚗 RESUMEN POR VEHÍCULO", 13f, "#AAAAAA", true).apply { setPadding(0, 8, 0, 12) })
        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            val cId = c.getLong("id")
            var cKm = 0.0; var cCost = 0.0; var cMax = 0.0
            for (t in 0 until allTrips.length()) {
                val tr = allTrips.getJSONObject(t)
                if (tr.optLong("carId", -1L) == cId) {
                    val d = tr.optDouble("distanceKm", 0.0)
                    val s = tr.optDouble("maxSpeedKmh", 0.0)
                    cKm += d; cCost += (d / 100.0) * tr.optDouble("consumption", 0.0) * tr.optDouble("fuelPrice", 0.0)
                    if (s > cMax) cMax = s
                }
            }
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#1E1E1E"))
                setPadding(22, 16, 22, 16)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
            }
            card.addView(label("${c.optString("brand")} ${c.optString("model")}", 15f, "#FFFFFF", true))
            card.addView(label("Recorrido: ${String.format("%.1f", cKm)} km | Punta: ${String.format("%.0f", cMax)} km/h | Gastado: ${String.format("%.2f", cCost)} €", 13f, "#00E676"))
            viewProfileContainer.addView(card)
        }
    }

    private fun toggleTracking() {
        if (!TrackService.isTracking) {
            if (!hasLocationPermission()) { checkPermissions(); return }
            if (getCarsArray().length() == 0) {
                Toast.makeText(this, "Primero añade tu coche", Toast.LENGTH_LONG).show()
                showAddCarDialog()
                return
            }
            savedRouteMaxPoint = null; savedRouteMaxSpeedVal = 0.0
            val intent = Intent(this, TrackService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
            updateButtonState(true)
        } else {
            val unlocked = saveCurrentTripAndCheckAchievements()
            stopService(Intent(this, TrackService::class.java))
            updateButtonState(false)
            renderRecentHistory()
            if (unlocked.isNotEmpty()) {
                AlertDialog.Builder(this)
                    .setTitle("🏆 ¡NUEVO LOGRO DESBLOQUEADO!")
                    .setMessage("¡Enhorabuena! Has desbloqueado:\n\n" + unlocked.joinToString("\n") { "• 🏆 $it" })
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
        val sec = TrackService.activeDurationSec
        val avg = if (sec > 5) (dist / (sec / 3600.0)) else 0.0
        val cons = parseDoubleSafe(etConsumption.text.toString())
        val price = parseDoubleSafe(etFuelPrice.text.toString())
        val lit = (dist / 100.0) * cons

        tvSpeed.text = "${String.format("%.0f", TrackService.currentSpeedKmh)} km/h"
        tvMaxSpeed.text = "${String.format("%.0f", TrackService.maxSpeedKmh)} km/h"
        tvAvgSpeed.text = "${String.format("%.1f", avg)} km/h"
        tvDistance.text = "${String.format("%.2f", dist)} km (${String.format("%02d:%02d", sec / 60, sec % 60)})"
        tvCost.text = "Gasto: ${String.format("%.2f", lit * price)} € (${String.format("%.2f", lit)} L)"

        if (TrackService.isTracking) {
            btnPauseResume.visibility = View.VISIBLE
            if (TrackService.isPaused) {
                btnPauseResume.text = "▶ REANUDAR TRAYECTO"
                btnPauseResume.setBackgroundColor(Color.parseColor("#00E676"))
                tvPauseBanner.visibility = View.VISIBLE
                tvPauseBanner.text = if (TrackService.isAutoPaused) {
                    "⏸ AUTO-PAUSA (+3 min parado). Se reanuda al moverte 10 s (${TrackService.movingResumeSec}/10 s)"
                } else {
                    "⏸ PAUSA MANUAL (O muévete 10 s para reanudar: ${TrackService.movingResumeSec}/10 s)"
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

    private fun saveCurrentTripAndCheckAchievements(): List<String> {
        val dist = TrackService.distanceKm
        val sec = TrackService.activeDurationSec
        val avg = if (sec > 5) (dist / (sec / 3600.0)) else 0.0
        val cons = parseDoubleSafe(etConsumption.text.toString())
        val price = parseDoubleSafe(etFuelPrice.text.toString())
        val activeId = getActiveCarId()
        val cars = getCarsArray()
        var carName = "Coche"
        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            if (c.getLong("id") == activeId) { carName = "${c.optString("brand")} ${c.optString("model")}"; break }
        }

        val oldHistory = getTripsArray()
        val before = getUnlockedTrophyTitlesForCar(activeId, oldHistory)
        val maxPt = TrackService.maxSpeedPoint ?: TrackService.routePoints.lastOrNull()
        val now = Date()

        val tripJson = JSONObject().apply {
            put("id", System.currentTimeMillis())
            put("carId", activeId)
            put("carName", carName)
            put("date", SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(now))
            put("monthYear", SimpleDateFormat("MM/yyyy", Locale.getDefault()).format(now))
            put("distanceKm", dist)
            put("durationSec", sec)
            put("avgSpeedKmh", avg)
            put("maxSpeedKmh", TrackService.maxSpeedKmh)
            put("consumption", cons)
            put("fuelPrice", price)
            if (maxPt != null) { put("maxSpeedLat", maxPt.latitude); put("maxSpeedLon", maxPt.longitude) }
            val pts = JSONArray()
            for (pt in TrackService.routePoints) pts.put(JSONArray().put(pt.latitude).put(pt.longitude))
            put("points", pts)
        }

        val newHistory = JSONArray().apply { put(tripJson) }
        for (i in 0 until oldHistory.length()) newHistory.put(oldHistory.getJSONObject(i))
        getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putString("history_json", newHistory.toString()).apply()

        val after = getUnlockedTrophyTitlesForCar(activeId, newHistory)
        return (after - before).toList()
    }

    private fun renderRecentHistory() {
        recentHistoryContainer.removeAllViews()
        val arr = getTripsArray()
        var count = 0
        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            if (recentFilterCarId == -1L || item.optLong("carId", -1L) == recentFilterCarId) {
                count++
                recentHistoryContainer.addView(createTripHistoryCard(i, item, false) { renderRecentHistory() })
            }
        }
        if (count == 0) recentHistoryContainer.addView(label("No hay trayectos para este filtro.", 13f, "#666666"))
    }

    private fun createTripHistoryCard(index: Int, item: JSONObject, isHighlighted: Boolean, onChanged: () -> Unit): View {
        val dist = item.optDouble("distanceKm", 0.0)
        val maxSpd = item.optDouble("maxSpeedKmh", 0.0)
        val avgSpd = item.optDouble("avgSpeedKmh", 0.0)
        val cons = item.optDouble("consumption", 0.0)
        val price = item.optDouble("fuelPrice", 0.0)
        val lit = (dist / 100.0) * cons

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(if (isHighlighted) "#2E3B2F" else "#1E1E1E"))
            setPadding(24, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
            setOnClickListener {
                drawSavedRouteOnMainMap(item)
                showTripMapAndEditDialog(index, item, onChanged)
            }
        }
        card.addView(label("🚗 ${item.optString("carName", "Coche")}  |  ${item.optString("date")}  —  ${String.format("%.2f", dist)} km", 14f, "#FFFFFF", true))
        card.addView(label("Media: ${String.format("%.1f", avgSpd)} km/h | 📍 Punta: ${String.format("%.0f", maxSpd)} km/h", 13f, "#29B6F6").apply { setPadding(0, 4, 0, 4) })
        card.addView(label("Total: ${String.format("%.2f", lit * price)} € (${String.format("%.2f", lit)} L a ${String.format("%.1f", cons)} L/100km)  [Ver Mapa]", 13f, "#00E676"))
        return card
    }

    private fun extractGeoPointsAndMaxPoint(tripJson: JSONObject): Pair<List<GeoPoint>, GeoPoint?> {
        val ptsArray = tripJson.optJSONArray("points")
        val list = mutableListOf<GeoPoint>()
        if (ptsArray != null) {
            for (i in 0 until ptsArray.length()) {
                val p = ptsArray.getJSONArray(i)
                list.add(GeoPoint(p.getDouble(0), p.getDouble(1)))
            }
        }
        val maxPt = if (tripJson.has("maxSpeedLat") && tripJson.has("maxSpeedLon")) {
            GeoPoint(tripJson.getDouble("maxSpeedLat"), tripJson.getDouble("maxSpeedLon"))
        } else list.lastOrNull()
        return list to maxPt
    }

    private fun drawSavedRouteOnMainMap(tripJson: JSONObject) {
        val (pts, maxPt) = extractGeoPointsAndMaxPoint(tripJson)
        savedRouteMaxPoint = maxPt
        savedRouteMaxSpeedVal = tripJson.optDouble("maxSpeedKmh", 0.0)
        if (pts.isNotEmpty()) {
            polyline.setPoints(pts)
            mapView.controller.setZoom(15.5)
            mapView.controller.setCenter(maxPt ?: pts.first())
            mapView.invalidate()
        }
    }

    private fun showTripMapAndEditDialog(index: Int, tripJson: JSONObject, onChanged: () -> Unit) {
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#181818")) }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 24, 32, 16) }

        val (geoPoints, maxPt) = extractGeoPointsAndMaxPoint(tripJson)
        val maxSpd = tripJson.optDouble("maxSpeedKmh", 0.0)
        val avgSpd = tripJson.optDouble("avgSpeedKmh", 0.0)
        val dist = tripJson.optDouble("distanceKm", 0.0)

        val detailMap = MapView(this).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(15.5)
            controller.setCenter(maxPt ?: geoPoints.firstOrNull() ?: GeoPoint(40.4168, -3.7038))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 580).apply { bottomMargin = 14 }
        }
        lockMapTouchScroll(detailMap)

        val detailPoly = Polyline().apply {
            outlinePaint.color = Color.parseColor("#29B6F6")
            outlinePaint.strokeWidth = 12f
            if (geoPoints.isNotEmpty()) setPoints(geoPoints)
        }
        detailMap.overlays.add(detailPoly)
        detailMap.overlays.add(createMapMarkersOverlay(false, maxPt, maxSpd))
        box.addView(detailMap)

        box.addView(label("Distancia: ${String.format("%.2f", dist)} km  |  Media: ${String.format("%.1f", avgSpd)} km/h  |  🔴 Punta: ${String.format("%.0f", maxSpd)} km/h", 13f, "#FFFFFF", true).apply { setPadding(0, 4, 0, 18) })
        box.addView(label("⚙️ Ajustar consumo o precio de gasolina (Secundario):", 12f, "#AAAAAA", true).apply { setPadding(0, 4, 0, 8) })

        val editRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val inputCons = createInputField(editRow, "Consumo (L/100km)", tripJson.optDouble("consumption", 6.8).toString())
        val inputPrice = createInputField(editRow, "Gasolina (€/L)", tripJson.optDouble("fuelPrice", 1.55).toString())
        box.addView(editRow)
        scroll.addView(box)

        AlertDialog.Builder(this)
            .setTitle("${tripJson.optString("carName")} — ${tripJson.optString("date")}")
            .setView(scroll)
            .setPositiveButton("Guardar cambios") { _, _ ->
                tripJson.put("consumption", parseDoubleSafe(inputCons.text.toString()))
                tripJson.put("fuelPrice", parseDoubleSafe(inputPrice.text.toString()))
                val arr = getTripsArray()
                arr.put(index, tripJson)
                getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putString("history_json", arr.toString()).apply()
                onChanged()
            }
            .setNeutralButton("Borrar ruta") { _, _ ->
                val arr = getTripsArray()
                val updated = JSONArray()
                for (i in 0 until arr.length()) if (i != index) updated.put(arr.getJSONObject(i))
                getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putString("history_json", updated.toString()).apply()
                onChanged()
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun label(txt: String, size: Float, hex: String, bold: Boolean = false): TextView {
        return TextView(this).apply {
            text = txt
            textSize = size
            setTextColor(Color.parseColor(hex))
            if (bold) setTypeface(null, Typeface.BOLD)
        }
    }

    private fun createDarkSpinnerAdapter(items: List<String>): ArrayAdapter<String> {
        return object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items) {
            override fun getView(pos: Int, v: View?, parent: ViewGroup): View {
                return (super.getView(pos, v, parent) as TextView).apply { setTextColor(Color.WHITE); textSize = 13f; setTypeface(null, Typeface.BOLD) }
            }
            override fun getDropDownView(pos: Int, v: View?, parent: ViewGroup): View {
                return (super.getDropDownView(pos, v, parent) as TextView).apply { setTextColor(Color.WHITE); setBackgroundColor(Color.parseColor("#262626")); setPadding(32, 24, 32, 24) }
            }
        }
    }

    private fun createMetricCard(parent: LinearLayout, title: String, initVal: String, colorHex: String): TextView {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            setPadding(20, 16, 20, 16)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(6, 6, 6, 6) }
        }
        val tvVal = label(initVal, 16f, colorHex, true)
        card.addView(label(title, 11f, "#888888"))
        card.addView(tvVal)
        parent.addView(card)
        return tvVal
    }

    private fun createInputField(parent: LinearLayout, hintText: String, defaultVal: String): EditText {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(8, 0, 8, 0) }
        }
        val edit = EditText(this).apply {
            setText(defaultVal)
            setTextColor(Color.WHITE)
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        wrap.addView(label(hintText, 12f, "#BBBBBB"))
        wrap.addView(edit)
        parent.addView(wrap)
        return edit
    }

    private fun parseDoubleSafe(str: String): Double = str.replace(',', '.').toDoubleOrNull() ?: 0.0

    @SuppressLint("MissingPermission")
    private fun startIdleLocationUpdates() {
        if (!hasLocationPermission()) return
        try {
            val g = idleLocationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            val n = idleLocationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            val best = if (g != null && n != null) (if (g.time >= n.time) g else n) else (g ?: n)
            best?.let {
                val pt = GeoPoint(it.latitude, it.longitude)
                currentUserGeoPoint = pt
                if (!hasCenteredInitially) { hasCenteredInitially = true; mapView.controller.setZoom(16.0); mapView.controller.setCenter(pt) }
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

    private fun hasLocationPermission(): Boolean = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun checkPermissions() {
        val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        ActivityCompat.requestPermissions(this, perms.toTypedArray(), 101)
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, gr: IntArray) {
        super.onRequestPermissionsResult(rc, p, gr)
        if (hasLocationPermission()) startIdleLocationUpdates()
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
