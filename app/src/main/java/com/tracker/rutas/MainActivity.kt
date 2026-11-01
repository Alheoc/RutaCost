package com.tracker.rutas

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.Base64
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
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {

    private lateinit var navSpinner: Spinner
    private lateinit var viewMapContainer: LinearLayout
    private lateinit var viewGarageContainer: LinearLayout
    private lateinit var viewAchievementsContainer: LinearLayout
    private lateinit var viewProfileContainer: LinearLayout
    private lateinit var viewSettingsContainer: LinearLayout

    private lateinit var mapView: MapView
    private var mainMapHeatmapMode = false
    private var savedRoutePoints = listOf<GeoPoint>()
    private var savedRouteSpeeds = listOf<Double>()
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

    private var pendingPhotoCallback: ((String) -> Unit)? = null
    private val REQ_PICK_PHOTO = 201
    private val REQ_EXPORT_JSON = 202
    private val REQ_IMPORT_JSON = 203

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
            setBackgroundColor(Color.parseColor("#0B0F19"))
            isFillViewport = true
        }
        val masterLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 24, 28, 56)
        }

        val headerBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBox("#161F30", 32f, "#26334D")
            setPadding(28, 18, 24, 18)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 24 }
        }
        headerBar.addView(label("🚘 RutaCost", 19f, "#38BDF8", true).apply { setPadding(0, 0, 24, 0) })
        navSpinner = Spinner(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            adapter = createModernSpinnerAdapter(listOf(
                "📍 Mapa y Ruta en Vivo",
                "🚗 Mis Coches e Historial",
                "🏆 Logros y Top 5",
                "👤 Mi Perfil y Gastos",
                "⚙️ Ajustes"
            ))
        }
        headerBar.addView(navSpinner)
        masterLayout.addView(headerBar)

        viewMapContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        viewGarageContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        viewAchievementsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        viewProfileContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        viewSettingsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }

        buildMapSection()
        masterLayout.addView(viewMapContainer)
        masterLayout.addView(viewGarageContainer)
        masterLayout.addView(viewAchievementsContainer)
        masterLayout.addView(viewProfileContainer)
        masterLayout.addView(viewSettingsContainer)

        navSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                viewMapContainer.visibility = if (pos == 0) View.VISIBLE else View.GONE
                viewGarageContainer.visibility = if (pos == 1) View.VISIBLE else View.GONE
                viewAchievementsContainer.visibility = if (pos == 2) View.VISIBLE else View.GONE
                viewProfileContainer.visibility = if (pos == 3) View.VISIBLE else View.GONE
                viewSettingsContainer.visibility = if (pos == 4) View.VISIBLE else View.GONE
                when (pos) {
                    0 -> { refreshActiveCarSpinner(); refreshRecentFilterSpinner(); renderRecentHistory() }
                    1 -> renderGarageSection()
                    2 -> renderAchievementsSection()
                    3 -> renderProfileSection()
                    4 -> renderSettingsSection()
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

    private fun roundedBox(fillHex: String, radiusDp: Float = 28f, strokeHex: String? = null, strokeWidthPx: Int = 2): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp
            setColor(Color.parseColor(fillHex))
            if (strokeHex != null) setStroke(strokeWidthPx, Color.parseColor(strokeHex))
        }
    }

    private fun modernButton(txt: String, bgHex: String, txtHex: String = "#FFFFFF", onClick: () -> Unit): Button {
        return Button(this).apply {
            text = txt
            textSize = 13f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(txtHex))
            background = roundedBox(bgHex, 24f)
            setPadding(28, 18, 28, 18)
            setOnClickListener { onClick() }
        }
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
            background = roundedBox("#161F30", 26f, "#26334D")
            setPadding(24, 14, 20, 14)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 16 }
        }
        activeCarSpinner = Spinner(this).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        carBar.addView(label("Vehículo:", 13f, "#94A3B8", true).apply { setPadding(0, 0, 12, 0) })
        carBar.addView(activeCarSpinner)
        carBar.addView(modernButton("+ Nuevo", "#38BDF8", "#0B0F19") { showAddCarDialog() })
        viewMapContainer.addView(carBar)

        val mapWrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(12, 12, 12, 16)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 16 }
        }

        mapView = MapView(this).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(15.5)
            controller.setCenter(GeoPoint(40.4168, -3.7038))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 620).apply { bottomMargin = 12 }
        }
        lockMapTouchScroll(mapView)

        mapView.overlays.add(createRouteAndMarkersOverlay(
            isMainMap = true,
            getPoints = { if (TrackService.isTracking) TrackService.routePoints else savedRoutePoints },
            getSpeeds = { if (TrackService.isTracking) TrackService.routeSpeeds else savedRouteSpeeds },
            isHeatmap = { mainMapHeatmapMode },
            getMaxPt = { if (TrackService.isTracking) TrackService.maxSpeedPoint else savedRouteMaxPoint },
            getMaxSpd = { if (TrackService.isTracking) TrackService.maxSpeedKmh else savedRouteMaxSpeedVal }
        ))
        mapWrapper.addView(mapView)

        mapWrapper.addView(createInteractiveMapControls(
            initialHeatmap = mainMapHeatmapMode,
            onToggleHeatmap = { enabled ->
                mainMapHeatmapMode = enabled
                mapView.invalidate()
            },
            onCenterUser = {
                val loc = currentUserGeoPoint ?: TrackService.currentGeoPoint
                if (loc != null) {
                    mapView.controller.setZoom(16.5)
                    mapView.controller.animateTo(loc)
                } else {
                    startIdleLocationUpdates()
                    Toast.makeText(this, "Obteniendo señal GPS...", Toast.LENGTH_SHORT).show()
                }
            }
        ))
        viewMapContainer.addView(mapWrapper)

        tvPauseBanner = label("", 13f, "#0B0F19", true).apply {
            background = roundedBox("#F59E0B", 22f)
            gravity = Gravity.CENTER
            setPadding(18, 14, 18, 14)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
        }
        viewMapContainer.addView(tvPauseBanner)

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tvSpeed = createMetricCard(row1, "VELOCIDAD ACTUAL", "0 km/h", "#38BDF8")
        tvMaxSpeed = createMetricCard(row1, "VELOCIDAD PUNTA", "0 km/h", "#F43F5E")
        viewMapContainer.addView(row1)

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tvAvgSpeed = createMetricCard(row2, "VELOCIDAD MEDIA", "0 km/h", "#F8FAFC")
        tvDistance = createMetricCard(row2, "DISTANCIA Y TIEMPO", "0.00 km (00:00)", "#F8FAFC")
        viewMapContainer.addView(row2)

        val inputsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(24, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10; bottomMargin = 18 }
        }
        val inputRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        etConsumption = createInputField(inputRow, "Consumo medio (L/100km)", prefs.getString("last_cons", "6.8") ?: "6.8")
        etFuelPrice = createInputField(inputRow, "Precio gasolina (€/L)", prefs.getString("last_price", "1.55") ?: "1.55")
        inputsCard.addView(inputRow)

        tvCost = label("Coste del trayecto: 0.00 € (0.00 L)", 19f, "#10B981", true).apply {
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

        btnPauseResume = modernButton("⏸ Pausar Trayecto", "#F59E0B", "#0B0F19") {
            TrackService.toggleManualPause()
            updateLiveUI()
        }.apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
        }
        viewMapContainer.addView(btnPauseResume)

        btnStartStop = modernButton("▶ INICIAR RUTA", "#10B981", "#0B0F19") { toggleTracking() }.apply {
            textSize = 16f
            setPadding(0, 28, 0, 28)
        }
        viewMapContainer.addView(btnStartStop)

        val filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 36, 4, 14)
        }
        filterRow.addView(label("HISTORIAL RECIENTE", 13f, "#94A3B8", true).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        recentFilterSpinner = Spinner(this)
        filterRow.addView(recentFilterSpinner)
        viewMapContainer.addView(filterRow)

        recentHistoryContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        viewMapContainer.addView(recentHistoryContainer)
    }

    private fun createInteractiveMapControls(
        initialHeatmap: Boolean,
        onToggleHeatmap: (Boolean) -> Unit,
        onCenterUser: () -> Unit,
        onCenterRoute: (() -> Unit)? = null
    ): View {
        var heatmapActive = initialHeatmap
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(8, 4, 8, 4)
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val btnLocate = modernButton("🎯 Mi ubicación actual", "#1E293B", "#38BDF8") { onCenterUser() }.apply {
            textSize = 12f
            setPadding(20, 14, 20, 14)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 8 }
        }
        btnRow.addView(btnLocate)

        if (onCenterRoute != null) {
            val btnRoute = modernButton("🗺️ Ver tramo", "#1E293B", "#F8FAFC") { onCenterRoute() }.apply {
                textSize = 12f
                setPadding(20, 14, 20, 14)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = 8 }
            }
            btnRow.addView(btnRoute)
        }

        val legendRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBox("#0F172A", 18f, "#1E293B")
            setPadding(16, 10, 16, 10)
            visibility = if (heatmapActive) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10 }
        }
        legendRow.addView(label("Leyenda Calor:  🟢 <50   🟡 50-90   🟠 90-120   🔴 >120 km/h", 11f, "#E2E8F0", true))

        val btnHeat = Button(this).apply {
            text = if (heatmapActive) "🔥 Calor: ON" else "🌈 Mapa Calor"
            textSize = 12f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(if (heatmapActive) "#0B0F19" else "#F8FAFC"))
            background = roundedBox(if (heatmapActive) "#F59E0B" else "#334155", 22f)
            setPadding(22, 14, 22, 14)
            setOnClickListener {
                heatmapActive = !heatmapActive
                text = if (heatmapActive) "🔥 Calor: ON" else "🌈 Mapa Calor"
                setTextColor(Color.parseColor(if (heatmapActive) "#0B0F19" else "#F8FAFC"))
                background = roundedBox(if (heatmapActive) "#F59E0B" else "#334155", 22f)
                legendRow.visibility = if (heatmapActive) View.VISIBLE else View.GONE
                onToggleHeatmap(heatmapActive)
            }
        }
        btnRow.addView(btnHeat)

        box.addView(btnRow)
        box.addView(legendRow)
        return box
    }

    private fun speedToColor(spd: Double): Int {
        return when {
            spd < 50.0 -> Color.parseColor("#10B981")
            spd < 90.0 -> Color.parseColor("#FACC15")
            spd < 120.0 -> Color.parseColor("#FB923C")
            else -> Color.parseColor("#F43F5E")
        }
    }

    private fun createRouteAndMarkersOverlay(
        isMainMap: Boolean,
        getPoints: () -> List<GeoPoint>,
        getSpeeds: () -> List<Double>,
        isHeatmap: () -> Boolean,
        getMaxPt: () -> GeoPoint?,
        getMaxSpd: () -> Double
    ): Overlay {
        return object : Overlay() {
            private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 13f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(65, 56, 189, 248); style = Paint.Style.FILL }
            private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
            private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0284C7"); style = Paint.Style.FILL }
            private val maxPinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F43F5E"); style = Paint.Style.FILL }
            private val textBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(230, 15, 23, 42); style = Paint.Style.FILL }
            private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FBBF24"); textSize = 28f; typeface = Typeface.DEFAULT_BOLD }

            override fun draw(canvas: Canvas?, map: MapView?, shadow: Boolean) {
                if (shadow || canvas == null || map == null) return
                val pts = getPoints()
                val spds = getSpeeds()
                val heat = isHeatmap()

                if (pts.size >= 2) {
                    val p1 = Point()
                    val p2 = Point()
                    for (i in 0 until pts.size - 1) {
                        map.projection.toPixels(pts[i], p1)
                        map.projection.toPixels(pts[i + 1], p2)
                        linePaint.color = if (heat) {
                            val s = if (i + 1 < spds.size) spds[i + 1] else 75.0
                            speedToColor(s)
                        } else {
                            Color.parseColor("#38BDF8")
                        }
                        canvas.drawLine(p1.x.toFloat(), p1.y.toFloat(), p2.x.toFloat(), p2.y.toFloat(), linePaint)
                    }
                }

                val loc = currentUserGeoPoint ?: TrackService.currentGeoPoint
                if (loc != null && isMainMap) {
                    val pt = Point()
                    map.projection.toPixels(loc, pt)
                    canvas.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 38f, haloPaint)
                    canvas.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 17f, borderPaint)
                    canvas.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 12f, dotPaint)
                }

                val maxPt = getMaxPt()
                val maxSpd = getMaxSpd()
                if (maxPt != null && maxSpd > 0.0) {
                    val p = Point()
                    map.projection.toPixels(maxPt, p)
                    canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 18f, borderPaint)
                    canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 13f, maxPinPaint)
                    val txt = "📍 Punta: ${String.format("%.0f", maxSpd)} km/h"
                    val tw = textPaint.measureText(txt)
                    val rect = RectF(p.x - tw / 2 - 14f, p.y - 66f, p.x + tw / 2 + 14f, p.y - 24f)
                    canvas.drawRoundRect(rect, 12f, 12f, textBgPaint)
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

    private fun decodeBase64Bitmap(b64: String): Bitmap? {
        if (b64.isEmpty()) return null
        return try {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) { null }
    }

    private fun pickCarPhoto(onPicked: (String) -> Unit) {
        pendingPhotoCallback = onPicked
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
        startActivityForResult(Intent.createChooser(intent, "Selecciona foto de tu coche"), REQ_PICK_PHOTO)
    }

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
            names.add("Sin coche (Pulsa '+ Nuevo')")
            ids.add(-1L)
            consumptions.add(6.8)
        }
        activeCarSpinner.adapter = createModernSpinnerAdapter(names)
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
        recentFilterSpinner.adapter = createModernSpinnerAdapter(labels)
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
        var chosenPhotoB64 = ""
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 32, 48, 16) }
        val inputBrand = EditText(this).apply { hint = "Ej. Ford, Audi, Renault..." }
        val inputModel = EditText(this).apply { hint = "Ej. Fiesta ST, A3, Mégane..." }
        val inputCons = EditText(this).apply { setText("6.8"); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }

        val imgPreview = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 240).apply { topMargin = 16; bottomMargin = 8 }
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        val btnPhoto = modernButton("📷 Elegir foto de mi coche (Opcional)", "#1E293B", "#38BDF8") {
            pickCarPhoto { b64 ->
                chosenPhotoB64 = b64
                decodeBase64Bitmap(b64)?.let {
                    imgPreview.setImageBitmap(it)
                    imgPreview.visibility = View.VISIBLE
                }
            }
        }

        layout.addView(TextView(this).apply { text = "Marca del coche:" })
        layout.addView(inputBrand)
        layout.addView(TextView(this).apply { text = "Modelo:"; setPadding(0, 14, 0, 0) })
        layout.addView(inputModel)
        layout.addView(TextView(this).apply { text = "Consumo estimado (L/100km):"; setPadding(0, 14, 0, 0) })
        layout.addView(inputCons)
        layout.addView(imgPreview)
        layout.addView(btnPhoto)

        AlertDialog.Builder(this)
            .setTitle("Añadir vehículo en propiedad")
            .setView(layout)
            .setPositiveButton("Guardar coche") { _, _ ->
                val brand = inputBrand.text.toString().trim().ifEmpty { "Mi" }
                val model = inputModel.text.toString().trim().ifEmpty { "Coche" }
                val estCons = parseDoubleSafe(inputCons.text.toString()).takeIf { it > 0.0 } ?: 6.8
                val newId = System.currentTimeMillis()
                val arr = getCarsArray()
                arr.put(JSONObject().apply {
                    put("id", newId)
                    put("brand", brand)
                    put("model", model)
                    put("estConsumption", estCons)
                    put("photoBase64", chosenPhotoB64)
                })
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
        var chosenPhotoB64 = carObj.optString("photoBase64", "")
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 32, 48, 16) }
        val inputBrand = EditText(this).apply { setText(carObj.optString("brand", "")) }
        val inputModel = EditText(this).apply { setText(carObj.optString("model", "")) }
        val inputCons = EditText(this).apply {
            setText(carObj.optDouble("estConsumption", 6.8).toString())
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }

        val imgPreview = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 240).apply { topMargin = 16; bottomMargin = 8 }
            scaleType = ImageView.ScaleType.CENTER_CROP
            val bmp = decodeBase64Bitmap(chosenPhotoB64)
            if (bmp != null) { setImageBitmap(bmp); visibility = View.VISIBLE } else visibility = View.GONE
        }
        val btnPhoto = modernButton("📷 Cambiar foto del coche", "#1E293B", "#38BDF8") {
            pickCarPhoto { b64 ->
                chosenPhotoB64 = b64
                decodeBase64Bitmap(b64)?.let {
                    imgPreview.setImageBitmap(it)
                    imgPreview.visibility = View.VISIBLE
                }
            }
        }

        layout.addView(TextView(this).apply { text = "Marca del coche:" })
        layout.addView(inputBrand)
        layout.addView(TextView(this).apply { text = "Modelo:"; setPadding(0, 14, 0, 0) })
        layout.addView(inputModel)
        layout.addView(TextView(this).apply { text = "Consumo estimado (L/100km):"; setPadding(0, 14, 0, 0) })
        layout.addView(inputCons)
        layout.addView(imgPreview)
        layout.addView(btnPhoto)

        val carId = carObj.getLong("id")
        AlertDialog.Builder(this)
            .setTitle("Editar o borrar vehículo")
            .setView(layout)
            .setPositiveButton("Guardar cambios") { _, _ ->
                val newBrand = inputBrand.text.toString().trim().ifEmpty { "Mi" }
                val newModel = inputModel.text.toString().trim().ifEmpty { "Coche" }
                val newCons = parseDoubleSafe(inputCons.text.toString()).takeIf { it > 0.0 } ?: 6.8
                carObj.put("brand", newBrand).put("model", newModel).put("estConsumption", newCons).put("photoBase64", chosenPhotoB64)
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
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 18 }
        }
        topRow.addView(label("MIS COCHES EN PROPIEDAD", 16f, "#F8FAFC", true).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        topRow.addView(modernButton("+ Añadir Coche", "#10B981", "#0B0F19") { showAddCarDialog { renderGarageSection() } })
        viewGarageContainer.addView(topRow)

        val cars = getCarsArray()
        if (cars.length() == 0) {
            viewGarageContainer.addView(label("Aún no has registrado ningún coche. Pulsa '+ Añadir Coche'.", 14f, "#94A3B8"))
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
            val photoB64 = c.optString("photoBase64", "")
            var carKm = 0.0; var carCost = 0.0; var carLiters = 0.0; var carTripsCount = 0

            for (t in 0 until allTrips.length()) {
                val tr = allTrips.getJSONObject(t)
                if (tr.optLong("carId", -1L) == cId) {
                    val d = tr.optDouble("distanceKm", 0.0)
                    val l = (d / 100.0) * tr.optDouble("consumption", estCons)
                    carKm += d; carLiters += l; carCost += l * tr.optDouble("fuelPrice", 1.55)
                    carTripsCount++
                }
            }

            val isSel = (cId == selectedGarageCarId)
            val selectAction = {
                selectedGarageCarId = cId
                setActiveCarId(cId)
                renderGarageSection()
            }

            val folderCard = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = roundedBox(if (isSel) "#1E2D4A" else "#161F30", 28f, if (isSel) "#38BDF8" else "#26334D", if (isSel) 4 else 2)
                setPadding(20, 18, 20, 18)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
                setOnClickListener { selectAction() }
            }

            // FOTO DEL COCHE CLICKABLE COMO REFERENCIA VISUAL
            val bmp = decodeBase64Bitmap(photoB64)
            if (bmp != null) {
                val imgView = ImageView(this).apply {
                    setImageBitmap(bmp)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    layoutParams = LinearLayout.LayoutParams(190, 140).apply { rightMargin = 20 }
                    setOnClickListener { selectAction() }
                }
                folderCard.addView(imgView)
            } else {
                val placeholder = label("🚘\nFoto", 13f, "#38BDF8", true).apply {
                    gravity = Gravity.CENTER
                    background = roundedBox("#0F172A", 20f, "#26334D")
                    layoutParams = LinearLayout.LayoutParams(170, 130).apply { rightMargin = 20 }
                    setOnClickListener { showEditCarDialog(i, c) }
                }
                folderCard.addView(placeholder)
            }

            val infoCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            head.addView(label("$brand $model ${if (isSel) "• Activo" else ""}", 16f, if (isSel) "#38BDF8" else "#F8FAFC", true).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            head.addView(modernButton("✏️", "#334155", "#F8FAFC") { showEditCarDialog(i, c) }.apply {
                setPadding(18, 8, 18, 8)
            })
            infoCol.addView(head)
            infoCol.addView(label("Base: ${String.format("%.1f", estCons)} L/100km • $carTripsCount trayectos", 12f, "#94A3B8").apply { setPadding(0, 6, 0, 2) })
            infoCol.addView(label("${String.format("%.1f", carKm)} km | ${String.format("%.1f", carLiters)} L | ${String.format("%.2f", carCost)} €", 13f, "#10B981", true))

            folderCard.addView(infoCol)
            viewGarageContainer.addView(folderCard)
        }

        val selCar = (0 until cars.length()).map { cars.getJSONObject(it) }.firstOrNull { it.getLong("id") == selectedGarageCarId } ?: cars.getJSONObject(0)
        val selName = "${selCar.optString("brand")} ${selCar.optString("model")}"
        viewGarageContainer.addView(label("📂 HISTORIAL DE ${selName.uppercase()}", 14f, "#38BDF8", true).apply { setPadding(4, 24, 4, 12) })

        var count = 0
        for (i in 0 until allTrips.length()) {
            val item = allTrips.getJSONObject(i)
            if (item.optLong("carId", -1L) == selectedGarageCarId) {
                count++
                viewGarageContainer.addView(createTripHistoryCard(i, item, item.optLong("id", -2L) == highlightedTripId) { renderGarageSection() })
            }
        }
        highlightedTripId = -1L
        if (count == 0) viewGarageContainer.addView(label("No hay trayectos registrados en la carpeta de $selName.", 13f, "#64748B"))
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

        viewAchievementsContainer.addView(label("🔥 TOP 5 RÉCORDS DE VELOCIDAD POR COCHE", 16f, "#F43F5E", true))
        viewAchievementsContainer.addView(label("Toca cualquier récord para abrir su carpeta y el mapa de calor del tramo:", 12f, "#94A3B8").apply { setPadding(0, 4, 0, 14) })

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
            viewAchievementsContainer.addView(label("Aún no hay récords registrados.", 13f, "#64748B").apply { setPadding(0, 0, 0, 20) })
        } else {
            topRecords.forEachIndexed { idx, pair ->
                val tripIdx = pair.first
                val trip = pair.second
                val recCard = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = roundedBox("#161F30", 26f, "#26334D")
                    setPadding(24, 18, 24, 18)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
                    setOnClickListener {
                        selectedGarageCarId = trip.optLong("carId", -1L)
                        highlightedTripId = trip.optLong("id", -1L)
                        navSpinner.setSelection(1)
                        showTripMapAndEditDialog(tripIdx, trip) { renderGarageSection() }
                    }
                }
                recCard.addView(label("#${idx + 1}", 19f, "#FBBF24", true).apply { setPadding(0, 0, 24, 0) })
                val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
                col.addView(label("${trip.optString("carName", "Coche")} — ${String.format("%.0f", trip.optDouble("maxSpeedKmh", 0.0))} km/h", 15f, "#F8FAFC", true))
                col.addView(label("${trip.optString("date")} • ${String.format("%.2f", trip.optDouble("distanceKm", 0.0))} km  [Ver mapa ->]", 12f, "#38BDF8"))
                recCard.addView(col)
                viewAchievementsContainer.addView(recCard)
            }
        }

        if (cars.length() == 0) return
        viewAchievementsContainer.addView(label("SELECCIONA VEHÍCULO PARA VER SUS TROFEOS:", 12f, "#94A3B8", true).apply { setPadding(0, 24, 0, 8) })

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
            adapter = createModernSpinnerAdapter(carNames)
            setSelection(carIds.indexOf(selectedAchievementCarId).coerceAtLeast(0))
            background = roundedBox("#161F30", 22f, "#26334D")
            setPadding(20, 12, 20, 12)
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

        container.addView(label("🛣️ TROFEOS DE DISTANCIA (10-1000 km por trayecto | 10k-100k acumulados)", 14f, "#10B981", true).apply { setPadding(0, 8, 0, 12) })
        for ((target, title, isCum) in kmTrophiesList) {
            val cur = if (isCum) totalCumKm else maxSingleKm
            val mode = if (isCum) "Acumulado" else "En un trayecto"
            container.addView(createTrophyCard("${String.format("%.0f", target)} km — $title", "${String.format("%.1f", cur)} / ${String.format("%.0f", target)} km ($mode)", cur >= target))
        }

        container.addView(label("⚡ TROFEOS DE VELOCIDAD PUNTA (Por coche)", 14f, "#38BDF8", true).apply { setPadding(0, 24, 0, 12) })
        for ((target, title) in speedTrophiesList) {
            container.addView(createTrophyCard("${String.format("%.0f", target)} km/h — $title", "Punta: ${String.format("%.0f", maxCarSpd)} / ${String.format("%.0f", target)} km/h", maxCarSpd >= target))
        }
    }

    private fun createTrophyCard(titleText: String, subText: String, unlocked: Boolean): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBox(if (unlocked) "#132A26" else "#161F30", 24f, if (unlocked) "#10B981" else "#26334D")
            setPadding(22, 16, 22, 16)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
        }
        card.addView(label(if (unlocked) "🏆" else "🔒", 22f, "#FFFFFF").apply { setPadding(0, 0, 20, 0) })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        col.addView(label(titleText, 14f, if (unlocked) "#FBBF24" else "#94A3B8", true))
        col.addView(label(if (unlocked) "¡DESBLOQUEADO! ($subText)" else subText, 12f, if (unlocked) "#10B981" else "#64748B"))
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

        viewProfileContainer.addView(label("👤 RESUMEN DE CONDUCTOR", 16f, "#F8FAFC", true).apply { setPadding(0, 4, 0, 14) })
        val rowA = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        createMetricCard(rowA, "KM TOTALES APP", "${String.format("%.2f", totalKm)} km", "#38BDF8")
        createMetricCard(rowA, "RÉCORD PERSONAL", "${String.format("%.0f", maxSpdUser)} km/h ($maxSpdCar)", "#F43F5E")
        viewProfileContainer.addView(rowA)

        val rowB = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        createMetricCard(rowB, "COCHES EN GARAJE", "${cars.length()} vehículos", "#F8FAFC")
        createMetricCard(rowB, "GASTO Y CONSUMO TOTAL", "${String.format("%.2f", totalCost)} € (${String.format("%.1f", totalLiters)} L)", "#10B981")
        viewProfileContainer.addView(rowB)

        val monthCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(24, 24, 24, 24)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 24; bottomMargin = 20 }
        }
        monthCard.addView(label("📅 CONTROL DE GASTO MENSUAL (Año → Mes)", 14f, "#FBBF24", true).apply { setPadding(0, 0, 0, 12) })

        val filterRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val yearSpinner = Spinner(this).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 12 } }
        val monthSpinner = Spinner(this).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        filterRow.addView(yearSpinner); filterRow.addView(monthSpinner)

        val tvMonthSummary = label("", 14f, "#F8FAFC").apply { setPadding(0, 18, 0, 4) }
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
            tvMonthSummary.text = "• Trayectos realizados ($key): $mCnt\n• Distancia del mes: ${String.format("%.2f", mKm)} km\n• Combustible consumido: ${String.format("%.2f", mLit)} L\n• Gasto total del mes: ${String.format("%.2f", mCost)} €"
        }

        val nowY = SimpleDateFormat("yyyy", Locale.getDefault()).format(Date())
        val nowM = SimpleDateFormat("MM", Locale.getDefault()).format(Date())
        yearSpinner.adapter = createModernSpinnerAdapter(yearsList)
        yearSpinner.setSelection(yearsList.indexOf(nowY).coerceAtLeast(0))

        yearSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                val y = yearsList[pos]
                activeMonthPairs = if (y == "2026") allMonthsEs.subList(9, 12) else allMonthsEs
                monthSpinner.adapter = createModernSpinnerAdapter(activeMonthPairs.map { it.second })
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

        viewProfileContainer.addView(label("🚗 RESUMEN POR VEHÍCULO", 13f, "#94A3B8", true).apply { setPadding(0, 8, 0, 12) })
        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            val cId = c.getLong("id")
            var cKm = 0.0; var cCost = 0.0; var cLit = 0.0; var cMax = 0.0
            for (t in 0 until allTrips.length()) {
                val tr = allTrips.getJSONObject(t)
                if (tr.optLong("carId", -1L) == cId) {
                    val d = tr.optDouble("distanceKm", 0.0)
                    val s = tr.optDouble("maxSpeedKmh", 0.0)
                    val l = (d / 100.0) * tr.optDouble("consumption", 0.0)
                    cKm += d; cLit += l; cCost += l * tr.optDouble("fuelPrice", 0.0)
                    if (s > cMax) cMax = s
                }
            }
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedBox("#161F30", 24f, "#26334D")
                setPadding(22, 16, 22, 16)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
            }
            card.addView(label("${c.optString("brand")} ${c.optString("model")}", 15f, "#F8FAFC", true))
            card.addView(label("Recorrido: ${String.format("%.1f", cKm)} km • Consumido: ${String.format("%.1f", cLit)} L • Punta: ${String.format("%.0f", cMax)} km/h • Total: ${String.format("%.2f", cCost)} €", 13f, "#10B981"))
            viewProfileContainer.addView(card)
        }
    }

    // ==================== SECCIÓN DE AJUSTES (IMPORT/EXPORT, IDIOMA Y ACERCA DE) ====================

    private fun buildBackupJsonString(): String {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        return JSONObject().apply {
            put("app", "RutaCost")
            put("version", 2026)
            put("cars", JSONArray(prefs.getString("cars_json", "[]")))
            put("trips", JSONArray(prefs.getString("history_json", "[]")))
            put("activeCarId", prefs.getLong("active_car_id", -1L))
        }.toString(2)
    }

    private fun restoreFromBackupJsonString(jsonStr: String): Boolean {
        return try {
            val root = JSONObject(jsonStr)
            val cars = root.optJSONArray("cars") ?: JSONArray()
            val trips = root.optJSONArray("trips") ?: JSONArray()
            val activeId = root.optLong("activeCarId", -1L)
            getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit()
                .putString("cars_json", cars.toString())
                .putString("history_json", trips.toString())
                .putLong("active_car_id", activeId)
                .apply()
            refreshActiveCarSpinner()
            refreshRecentFilterSpinner()
            Toast.makeText(this, "✅ Datos importados: ${cars.length()} coches y ${trips.length()} rutas", Toast.LENGTH_LONG).show()
            true
        } catch (e: Exception) {
            Toast.makeText(this, "❌ Archivo de copia no válido", Toast.LENGTH_LONG).show()
            false
        }
    }

    private fun renderSettingsSection() {
        viewSettingsContainer.removeAllViews()
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)

        // 1. COPIA DE SEGURIDAD (EXPORTAR / IMPORTAR)
        val backupCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(24, 24, 24, 24)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 18 }
        }
        backupCard.addView(label("💾 COPIA DE SEGURIDAD (IMPORTAR / EXPORTAR)", 15f, "#38BDF8", true))
        backupCard.addView(label("Guarda todos tus coches (con sus fotos), historial de rutas, mapas de calor y trofeos en un archivo para no perderlos nunca al reinstalar o cambiar de móvil.", 13f, "#94A3B8").apply { setPadding(0, 8, 0, 16) })

        val btnExpFile = modernButton("📤 Exportar Guardado en Archivo (.json)", "#10B981", "#0B0F19") {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
                putExtra(Intent.EXTRA_TITLE, "RutaCost_Backup_${SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())}.json")
            }
            startActivityForResult(intent, REQ_EXPORT_JSON)
        }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 } }

        val btnImpFile = modernButton("📥 Importar Guardado desde Archivo (.json)", "#38BDF8", "#0B0F19") {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            startActivityForResult(intent, REQ_IMPORT_JSON)
        }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 } }

        val btnClipBackup = modernButton("📋 Copiar / Pegar Código de Guardado", "#334155", "#F8FAFC") {
            val input = EditText(this).apply {
                hint = "Pega aquí tu JSON para restaurar..."
                maxLines = 6
            }
            AlertDialog.Builder(this)
                .setTitle("Copia rápida por Portapapeles")
                .setView(input)
                .setPositiveButton("Importar texto pegado") { _, _ ->
                    restoreFromBackupJsonString(input.text.toString())
                }
                .setNeutralButton("Copiar mi copia actual") { _, _ ->
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("RutaCostBackup", buildBackupJsonString()))
                    Toast.makeText(this, "✅ Copia de seguridad copiada al portapapeles", Toast.LENGTH_LONG).show()
                }
                .setNegativeButton("Cerrar", null)
                .show()
        }

        backupCard.addView(btnExpFile)
        backupCard.addView(btnImpFile)
        backupCard.addView(btnClipBackup)
        viewSettingsContainer.addView(backupCard)

        // 2. SELECTOR DE IDIOMA
        val langCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(24, 22, 24, 22)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 18 }
        }
        langCard.addView(label("🌐 IDIOMA DE LA APLICACIÓN", 15f, "#FBBF24", true))
        langCard.addView(label("Selecciona el idioma de la interfaz (preparado para expansión multi-idioma):", 12f, "#94A3B8").apply { setPadding(0, 6, 0, 12) })
        val langs = listOf("🇪🇸 Español (Predeterminado)", "🇬🇧 English (Próximamente)", "🇫🇷 Français (Próximamente)", "🇩🇪 Deutsch (Próximamente)")
        val langSpinner = Spinner(this).apply {
            adapter = createModernSpinnerAdapter(langs)
            setSelection(prefs.getInt("app_lang_idx", 0))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    prefs.edit().putInt("app_lang_idx", pos).apply()
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        langCard.addView(langSpinner)
        viewSettingsContainer.addView(langCard)

        // 3. ACERCA DE RUTACOST
        val aboutCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(24, 24, 24, 24)
        }
        aboutCard.addView(label("ℹ️ ACERCA DE RUTACOST (Edición 2026)", 15f, "#10B981", true))
        aboutCard.addView(label(
            "RutaCost es un asistente de telemetría GPS y control de costes de combustible diseñado para funcionar en segundo plano junto a tus navegadores habituales (Waze, Google Maps).\n\n" +
            "• Telemetría GPS precisa: Registra velocidad en tiempo real, media, distancia y marca el punto exacto de velocidad punta alcanzada.\n" +
            "• Mapa de Calor: Analiza visualmente en qué zonas del tramo has ido más rápido o más lento.\n" +
            "• Auto-Pausa Inteligente: Pausa el cronómetro tras 3 minutos detenido y reanuda al detectar 10 segundos de marcha continua.\n" +
            "• Garaje y Trofeos: Carpetas individuales por vehículo con foto, récords Top 5 y control mensual de gasto.",
            13f, "#E2E8F0"
        ).apply { setPadding(0, 10, 0, 0) })
        viewSettingsContainer.addView(aboutCard)
    }

    // ==================== GRABACIÓN Y TARJETAS DE HISTORIAL ====================

    private fun toggleTracking() {
        if (!TrackService.isTracking) {
            if (!hasLocationPermission()) { checkPermissions(); return }
            if (getCarsArray().length() == 0) {
                Toast.makeText(this, "Primero añade tu coche", Toast.LENGTH_LONG).show()
                showAddCarDialog()
                return
            }
            savedRoutePoints = emptyList()
            savedRouteSpeeds = emptyList()
            savedRouteMaxPoint = null
            savedRouteMaxSpeedVal = 0.0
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
            btnStartStop.text = "⏹ FINALIZAR Y GUARDAR TRAYECTO"
            btnStartStop.background = roundedBox("#F43F5E", 24f)
            btnStartStop.setTextColor(Color.WHITE)
            btnPauseResume.visibility = View.VISIBLE
        } else {
            btnStartStop.text = "▶ INICIAR RUTA"
            btnStartStop.background = roundedBox("#10B981", 24f)
            btnStartStop.setTextColor(Color.parseColor("#0B0F19"))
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
        tvCost.text = "Coste: ${String.format("%.2f", lit * price)} € (${String.format("%.2f", lit)} L)"

        if (TrackService.isTracking) {
            btnPauseResume.visibility = View.VISIBLE
            if (TrackService.isPaused) {
                btnPauseResume.text = "▶ Reanudar Trayecto"
                btnPauseResume.background = roundedBox("#10B981", 24f)
                tvPauseBanner.visibility = View.VISIBLE
                tvPauseBanner.text = if (TrackService.isAutoPaused) {
                    "⏸ AUTO-PAUSA (+3 min parado). Se reanuda al moverte 10 s (${TrackService.movingResumeSec}/10 s)"
                } else {
                    "⏸ PAUSA MANUAL (O muévete 10 s para reanudar: ${TrackService.movingResumeSec}/10 s)"
                }
            } else {
                btnPauseResume.text = "⏸ Pausar Trayecto"
                btnPauseResume.background = roundedBox("#F59E0B", 24f)
                tvPauseBanner.visibility = View.GONE
            }
        }

        TrackService.currentGeoPoint?.let { currentUserGeoPoint = it }
        if (TrackService.isTracking && TrackService.routePoints.isNotEmpty()) {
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
            for (i in TrackService.routePoints.indices) {
                val pt = TrackService.routePoints[i]
                val spd = if (i < TrackService.routeSpeeds.size) TrackService.routeSpeeds[i] else avg
                pts.put(JSONArray().put(pt.latitude).put(pt.longitude).put(spd))
            }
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
        if (count == 0) recentHistoryContainer.addView(label("No hay trayectos registrados para este filtro.", 13f, "#64748B"))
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
            background = roundedBox(if (isHighlighted) "#1E2D4A" else "#161F30", 26f, if (isHighlighted) "#38BDF8" else "#26334D")
            setPadding(24, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
            setOnClickListener {
                drawSavedRouteOnMainMap(item)
                showTripMapAndEditDialog(index, item, onChanged)
            }
        }
        card.addView(label("🚗 ${item.optString("carName", "Coche")}  •  ${item.optString("date")}  —  ${String.format("%.2f", dist)} km", 14f, "#F8FAFC", true))
        card.addView(label("Media: ${String.format("%.1f", avgSpd)} km/h  |  📍 Punta: ${String.format("%.0f", maxSpd)} km/h", 13f, "#38BDF8").apply { setPadding(0, 6, 0, 6) })
        card.addView(label("⛽ Consumido: ${String.format("%.2f", lit)} L (${String.format("%.1f", cons)} L/100km)  •  Coste: ${String.format("%.2f", lit * price)} €   [Ver Mapa]", 13f, "#10B981", true))
        return card
    }

    private fun extractRouteData(tripJson: JSONObject): Triple<List<GeoPoint>, List<Double>, GeoPoint?> {
        val ptsArray = tripJson.optJSONArray("points")
        val pts = mutableListOf<GeoPoint>()
        val spds = mutableListOf<Double>()
        val fallbackSpd = tripJson.optDouble("avgSpeedKmh", 70.0)
        if (ptsArray != null) {
            for (i in 0 until ptsArray.length()) {
                val p = ptsArray.getJSONArray(i)
                pts.add(GeoPoint(p.getDouble(0), p.getDouble(1)))
                spds.add(if (p.length() >= 3) p.optDouble(2, fallbackSpd) else fallbackSpd)
            }
        }
        val maxPt = if (tripJson.has("maxSpeedLat") && tripJson.has("maxSpeedLon")) {
            GeoPoint(tripJson.getDouble("maxSpeedLat"), tripJson.getDouble("maxSpeedLon"))
        } else pts.lastOrNull()
        return Triple(pts, spds, maxPt)
    }

    private fun drawSavedRouteOnMainMap(tripJson: JSONObject) {
        val (pts, spds, maxPt) = extractRouteData(tripJson)
        savedRoutePoints = pts
        savedRouteSpeeds = spds
        savedRouteMaxPoint = maxPt
        savedRouteMaxSpeedVal = tripJson.optDouble("maxSpeedKmh", 0.0)
        if (pts.isNotEmpty()) {
            mapView.controller.setZoom(15.5)
            mapView.controller.setCenter(maxPt ?: pts.first())
            mapView.invalidate()
        }
    }

    private fun showTripMapAndEditDialog(index: Int, tripJson: JSONObject, onChanged: () -> Unit) {
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0B0F19")) }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 24, 28, 16) }

        val (geoPoints, routeSpds, maxPt) = extractRouteData(tripJson)
        val maxSpd = tripJson.optDouble("maxSpeedKmh", 0.0)
        val avgSpd = tripJson.optDouble("avgSpeedKmh", 0.0)
        val dist = tripJson.optDouble("distanceKm", 0.0)
        val cons = tripJson.optDouble("consumption", 6.8)
        val price = tripJson.optDouble("fuelPrice", 1.55)
        val lit = (dist / 100.0) * cons
        var dialogHeatmap = true

        val detailMap = MapView(this).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(15.5)
            controller.setCenter(maxPt ?: geoPoints.firstOrNull() ?: GeoPoint(40.4168, -3.7038))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 560).apply { bottomMargin = 10 }
        }
        lockMapTouchScroll(detailMap)

        detailMap.overlays.add(createRouteAndMarkersOverlay(
            isMainMap = true,
            getPoints = { geoPoints },
            getSpeeds = { routeSpds },
            isHeatmap = { dialogHeatmap },
            getMaxPt = { maxPt },
            getMaxSpd = { maxSpd }
        ))
        box.addView(detailMap)

        box.addView(createInteractiveMapControls(
            initialHeatmap = dialogHeatmap,
            onToggleHeatmap = { enabled ->
                dialogHeatmap = enabled
                detailMap.invalidate()
            },
            onCenterUser = {
                val loc = currentUserGeoPoint ?: TrackService.currentGeoPoint
                if (loc != null) {
                    detailMap.controller.setZoom(16.5)
                    detailMap.controller.animateTo(loc)
                } else {
                    startIdleLocationUpdates()
                    Toast.makeText(this, "Obteniendo señal GPS...", Toast.LENGTH_SHORT).show()
                }
            },
            onCenterRoute = {
                val target = maxPt ?: geoPoints.firstOrNull()
                if (target != null) {
                    detailMap.controller.setZoom(15.5)
                    detailMap.controller.animateTo(target)
                }
            }
        ))

        box.addView(label("📏 ${String.format("%.2f", dist)} km  •  ⚡ Media: ${String.format("%.1f", avgSpd)} km/h  •  🔴 Punta: ${String.format("%.0f", maxSpd)} km/h\n⛽ Consumido: ${String.format("%.2f", lit)} L  •  💶 Coste: ${String.format("%.2f", lit * price)} €", 13f, "#F8FAFC", true).apply { setPadding(4, 14, 4, 16) })
        box.addView(label("⚙️ Ajustar consumo o precio de gasolina (Secundario):", 12f, "#94A3B8", true).apply { setPadding(4, 4, 4, 8) })

        val editRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val inputCons = createInputField(editRow, "Consumo (L/100km)", cons.toString())
        val inputPrice = createInputField(editRow, "Gasolina (€/L)", price.toString())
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

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != Activity.RESULT_OK || data == null) return
        val uri: Uri = data.data ?: return

        when (requestCode) {
            REQ_PICK_PHOTO -> {
                try {
                    contentResolver.openInputStream(uri)?.use { stream ->
                        val raw = BitmapFactory.decodeStream(stream)
                        if (raw != null) {
                            val scaled = Bitmap.createScaledBitmap(raw, 260, 180, true)
                            val out = ByteArrayOutputStream()
                            scaled.compress(Bitmap.CompressFormat.JPEG, 75, out)
                            val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                            pendingPhotoCallback?.invoke(b64)
                        }
                    }
                } catch (_: Exception) {
                    Toast.makeText(this, "No se pudo cargar la imagen", Toast.LENGTH_SHORT).show()
                }
            }
            REQ_EXPORT_JSON -> {
                try {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(buildBackupJsonString().toByteArray(Charsets.UTF_8))
                    }
                    Toast.makeText(this, "✅ Copia de seguridad exportada con éxito", Toast.LENGTH_LONG).show()
                } catch (_: Exception) {
                    Toast.makeText(this, "Error al guardar el archivo", Toast.LENGTH_SHORT).show()
                }
            }
            REQ_IMPORT_JSON -> {
                try {
                    contentResolver.openInputStream(uri)?.use { inp ->
                        val content = inp.bufferedReader(Charsets.UTF_8).readText()
                        restoreFromBackupJsonString(content)
                    }
                } catch (_: Exception) {
                    Toast.makeText(this, "Error al leer el archivo", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun label(txt: String, size: Float, hex: String, bold: Boolean = false): TextView {
        return TextView(this).apply {
            text = txt
            textSize = size
            setTextColor(Color.parseColor(hex))
            if (bold) setTypeface(null, Typeface.BOLD)
        }
    }

    private fun createModernSpinnerAdapter(items: List<String>): ArrayAdapter<String> {
        return object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items) {
            override fun getView(pos: Int, v: View?, parent: ViewGroup): View {
                return (super.getView(pos, v, parent) as TextView).apply { setTextColor(Color.parseColor("#F8FAFC")); textSize = 13f; setTypeface(null, Typeface.BOLD) }
            }
            override fun getDropDownView(pos: Int, v: View?, parent: ViewGroup): View {
                return (super.getDropDownView(pos, v, parent) as TextView).apply { setTextColor(Color.parseColor("#F8FAFC")); setBackgroundColor(Color.parseColor("#1E293B")); setPadding(32, 24, 32, 24) }
            }
        }
    }

    private fun createMetricCard(parent: LinearLayout, title: String, initVal: String, colorHex: String): TextView {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 24f, "#26334D")
            setPadding(22, 18, 22, 18)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(6, 6, 6, 6) }
        }
        val tvVal = label(initVal, 17f, colorHex, true).apply { setPadding(0, 4, 0, 0) }
        card.addView(label(title, 10f, "#94A3B8", true))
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
            setTextColor(Color.parseColor("#F8FAFC"))
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        wrap.addView(label(hintText, 12f, "#94A3B8"))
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
