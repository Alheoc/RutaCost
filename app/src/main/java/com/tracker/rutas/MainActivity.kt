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
import android.os.Handler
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
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class MainActivity : AppCompatActivity() {

    private var isEn = false
    private fun tr(es: String, en: String): String = if (isEn) en else es

    private lateinit var navSpinner: Spinner
    private lateinit var viewMapContainer: LinearLayout
    private lateinit var viewGarageContainer: LinearLayout
    private lateinit var viewStagesContainer: LinearLayout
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

    private lateinit var tvVehicleLabel: TextView
    private lateinit var btnNewCarQuick: Button
    private lateinit var activeCarSpinner: Spinner
    private lateinit var tvTitleSpeed: TextView
    private lateinit var tvTitleMaxSpeed: TextView
    private lateinit var tvTitleAvgSpeed: TextView
    private lateinit var tvTitleDist: TextView
    private lateinit var tvSpeed: TextView
    private lateinit var tvMaxSpeed: TextView
    private lateinit var tvAvgSpeed: TextView
    private lateinit var tvDistance: TextView
    private lateinit var tvCost: TextView
    private lateinit var tvPauseBanner: TextView
    private lateinit var tvConsLabel: TextView
    private lateinit var tvPriceLabel: TextView
    private lateinit var etConsumption: EditText
    private lateinit var etFuelPrice: EditText
    private lateinit var btnPauseResume: Button
    private lateinit var btnStartStop: Button
    private lateinit var tvRecentHeader: TextView

    private lateinit var recentFilterSpinner: Spinner
    private lateinit var recentHistoryContainer: LinearLayout
    private var recentFilterCarId = -1L
    private var selectedGarageCarId = -1L
    private var selectedAchievementCarId = -1L
    private var highlightedTripId = -1L
    private var suppressConsumptionWatcher = false
    private var suppressNavSpinner = false

    // Variables de la pestaña TRAMOS (Time Attack & Live Delta)
    private var stageMap: MapView? = null
    private var stageMapHeatmap = true
    private var selectedStageIdx = 0
    private var selectedRivalRunIdx = 0
    private var isPickingStagePoints = false
    private var tempStageStartPt: GeoPoint? = null
    private var tempStageEndPt: GeoPoint? = null
    private var isRecordingNewStage = false
    private var isAttackingStage = false
    private var stageRunStartMs = 0L
    private val liveStageSamples = mutableListOf<JSONArray>() // [lat, lon, spd, elapsedSec, distKm]
    private var tvDeltaBig: TextView? = null
    private var tvStageLiveChrono: TextView? = null
    private var tvStageLiveStatus: TextView? = null

    private val stageTickHandler = Handler(Looper.getMainLooper())
    private val stageTickRunnable = object : Runnable {
        override fun run() {
            if (isRecordingNewStage || isAttackingStage) {
                updateStageLiveTelemetry()
                stageTickHandler.postDelayed(this, 200)
            }
        }
    }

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
            stageMap?.invalidate()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().userAgentValue = packageName
        idleLocationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        isEn = prefs.getInt("app_lang_idx", 0) == 1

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
        headerBar.addView(label("🚘 RutaCost", 19f, "#38BDF8", true).apply { setPadding(0, 0, 20, 0) })
        navSpinner = Spinner(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerBar.addView(navSpinner)
        masterLayout.addView(headerBar)

        viewMapContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        viewGarageContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        viewStagesContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        viewAchievementsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        viewProfileContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        viewSettingsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }

        buildMapSection()
        masterLayout.addView(viewMapContainer)
        masterLayout.addView(viewGarageContainer)
        masterLayout.addView(viewStagesContainer)
        masterLayout.addView(viewAchievementsContainer)
        masterLayout.addView(viewProfileContainer)
        masterLayout.addView(viewSettingsContainer)

        refreshNavSpinnerItems(0)
        navSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (suppressNavSpinner) return
                showSection(pos)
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

    private fun refreshNavSpinnerItems(keepPos: Int) {
        suppressNavSpinner = true
        val items = listOf(
            tr("📍 Mapa y Ruta en Vivo", "📍 Live Map & Route"),
            tr("🚗 Mis Coches e Historial", "🚗 My Garage & History"),
            tr("🏁 Tramos (Time Attack)", "🏁 Stages (Time Attack)"),
            tr("🏆 Logros y Top 5", "🏆 Trophies & Top 5"),
            tr("👤 Mi Perfil y Gastos", "👤 Profile & Expenses"),
            tr("⚙️ Ajustes", "⚙️ Settings")
        )
        navSpinner.adapter = createModernSpinnerAdapter(items)
        navSpinner.setSelection(keepPos)
        suppressNavSpinner = false
    }

    private fun showSection(pos: Int) {
        viewMapContainer.visibility = if (pos == 0) View.VISIBLE else View.GONE
        viewGarageContainer.visibility = if (pos == 1) View.VISIBLE else View.GONE
        viewStagesContainer.visibility = if (pos == 2) View.VISIBLE else View.GONE
        viewAchievementsContainer.visibility = if (pos == 3) View.VISIBLE else View.GONE
        viewProfileContainer.visibility = if (pos == 4) View.VISIBLE else View.GONE
        viewSettingsContainer.visibility = if (pos == 5) View.VISIBLE else View.GONE
        when (pos) {
            0 -> { applyMapTranslations(); refreshActiveCarSpinner(); refreshRecentFilterSpinner(); renderRecentHistory() }
            1 -> renderGarageSection()
            2 -> renderStagesSection()
            3 -> renderAchievementsSection()
            4 -> renderProfileSection()
            5 -> renderSettingsSection()
        }
    }

    private fun applyMapTranslations() {
        tvVehicleLabel.text = tr("Vehículo:", "Vehicle:")
        btnNewCarQuick.text = tr("+ Nuevo", "+ New")
        tvTitleSpeed.text = tr("VELOCIDAD ACTUAL", "CURRENT SPEED")
        tvTitleMaxSpeed.text = tr("VELOCIDAD PUNTA", "TOP SPEED")
        tvTitleAvgSpeed.text = tr("VELOCIDAD MEDIA", "AVERAGE SPEED")
        tvTitleDist.text = tr("DISTANCIA Y TIEMPO", "DISTANCE & TIME")
        tvConsLabel.text = tr("Consumo medio (L/100km)", "Avg Consumption (L/100km)")
        tvPriceLabel.text = tr("Precio gasolina (€/L)", "Fuel Price (€/L)")
        tvRecentHeader.text = tr("HISTORIAL RECIENTE", "RECENT TRIPS")
        updateButtonState(TrackService.isTracking)
        updateLiveUI()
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
            setPadding(26, 18, 26, 18)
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
        tvVehicleLabel = label(tr("Vehículo:", "Vehicle:"), 13f, "#94A3B8", true).apply { setPadding(0, 0, 12, 0) }
        activeCarSpinner = Spinner(this).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        btnNewCarQuick = modernButton(tr("+ Nuevo", "+ New"), "#38BDF8", "#0B0F19") { showAddCarDialog() }
        carBar.addView(tvVehicleLabel)
        carBar.addView(activeCarSpinner)
        carBar.addView(btnNewCarQuick)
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
                    Toast.makeText(this, tr("Obteniendo señal GPS...", "Acquiring GPS signal..."), Toast.LENGTH_SHORT).show()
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
        val c1 = createMetricCardWithTitle(row1, tr("VELOCIDAD ACTUAL", "CURRENT SPEED"), "0 km/h", "#38BDF8")
        tvTitleSpeed = c1.first; tvSpeed = c1.second
        val c2 = createMetricCardWithTitle(row1, tr("VELOCIDAD PUNTA", "TOP SPEED"), "0 km/h", "#F43F5E")
        tvTitleMaxSpeed = c2.first; tvMaxSpeed = c2.second
        viewMapContainer.addView(row1)

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val c3 = createMetricCardWithTitle(row2, tr("VELOCIDAD MEDIA", "AVERAGE SPEED"), "0 km/h", "#F8FAFC")
        tvTitleAvgSpeed = c3.first; tvAvgSpeed = c3.second
        val c4 = createMetricCardWithTitle(row2, tr("DISTANCIA Y TIEMPO", "DISTANCE & TIME"), "0.00 km (00:00)", "#F8FAFC")
        tvTitleDist = c4.first; tvDistance = c4.second
        viewMapContainer.addView(row2)

        val inputsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(24, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10; bottomMargin = 18 }
        }
        val inputRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val f1 = createInputFieldWithLabel(inputRow, tr("Consumo medio (L/100km)", "Avg Consumption (L/100km)"), prefs.getString("last_cons", "6.8") ?: "6.8")
        tvConsLabel = f1.first; etConsumption = f1.second
        val f2 = createInputFieldWithLabel(inputRow, tr("Precio gasolina (€/L)", "Fuel Price (€/L)"), prefs.getString("last_price", "1.55") ?: "1.55")
        tvPriceLabel = f2.first; etFuelPrice = f2.second
        inputsCard.addView(inputRow)

        tvCost = label("0.00 € (0.00 L)", 19f, "#10B981", true).apply {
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

        btnPauseResume = modernButton(tr("⏸ Pausar Trayecto", "⏸ Pause Trip"), "#F59E0B", "#0B0F19") {
            TrackService.toggleManualPause()
            updateLiveUI()
        }.apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
        }
        viewMapContainer.addView(btnPauseResume)

        btnStartStop = modernButton(tr("▶ INICIAR RUTA", "▶ START ROUTE"), "#10B981", "#0B0F19") { toggleTracking() }.apply {
            textSize = 16f
            setPadding(0, 28, 0, 28)
        }
        viewMapContainer.addView(btnStartStop)

        val filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 36, 4, 14)
        }
        tvRecentHeader = label(tr("HISTORIAL RECIENTE", "RECENT TRIPS"), 13f, "#94A3B8", true).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        filterRow.addView(tvRecentHeader)
        recentFilterSpinner = Spinner(this)
        filterRow.addView(recentFilterSpinner)
        viewMapContainer.addView(filterRow)

        recentHistoryContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        viewMapContainer.addView(recentHistoryContainer)
    }

    // CONTROLES DE MAPA (SIN EL BOTÓN "VER TRAMO", SOLO MI UBICACIÓN Y MAPA DE CALOR CON LEYENDA INTERACTIVA)
    private fun createInteractiveMapControls(
        initialHeatmap: Boolean,
        onToggleHeatmap: (Boolean) -> Unit,
        onCenterUser: () -> Unit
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

        val btnLocate = modernButton(tr("🎯 Mi ubicación actual", "🎯 My current location"), "#1E293B", "#38BDF8") { onCenterUser() }.apply {
            textSize = 12f
            setPadding(20, 14, 20, 14)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 10 }
        }
        btnRow.addView(btnLocate)

        val legendRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBox("#0F172A", 18f, "#1E293B")
            setPadding(16, 10, 16, 10)
            visibility = if (heatmapActive) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10 }
        }
        legendRow.addView(label(
            tr("Zonas de Calor:  🟢 <50   🟡 50-90   🟠 90-120   🔴 >120 km/h", "Heat Zones:  🟢 <50   🟡 50-90   🟠 90-120   🔴 >120 km/h"),
            11f, "#E2E8F0", true
        ))

        val btnHeat = Button(this).apply {
            text = if (heatmapActive) tr("🔥 Mapa Calor: ON", "🔥 Heatmap: ON") else tr("🌈 Mapa de Calor", "🌈 Heatmap")
            textSize = 12f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(if (heatmapActive) "#0B0F19" else "#F8FAFC"))
            background = roundedBox(if (heatmapActive) "#F59E0B" else "#334155", 22f)
            setPadding(22, 14, 22, 14)
            setOnClickListener {
                heatmapActive = !heatmapActive
                text = if (heatmapActive) tr("🔥 Mapa Calor: ON", "🔥 Heatmap: ON") else tr("🌈 Mapa de Calor", "🌈 Heatmap")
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

    // GRÁFICA DE VELOCIDAD DEL TRAMO (SIMPLE O DOBLE PARA COMPARAR COCHES)
    private fun createSpeedGraphView(
        speedsA: List<Double>,
        labelA: String = "",
        speedsB: List<Double>? = null,
        labelB: String = ""
    ): View {
        return object : View(this) {
            private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A"); style = Paint.Style.FILL }
            private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E293B"); strokeWidth = 2f; style = Paint.Style.STROKE }
            private val curvePaintA = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 6f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
            private val curvePaintB = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F43F5E"); strokeWidth = 5f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
            private val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#94A3B8"); textSize = 24f; typeface = Typeface.DEFAULT_BOLD }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val w = width.toFloat()
                val h = height.toFloat()
                val padL = 70f; val padR = 24f; val padT = 36f; val padB = 42f
                val gw = w - padL - padR
                val gh = h - padT - padB

                canvas.drawRoundRect(RectF(0f, 0f, w, h), 22f, 22f, bgPaint)
                if (speedsA.isEmpty() && (speedsB == null || speedsB.isEmpty())) {
                    canvas.drawText(tr("Sin datos de velocidad", "No speed data"), padL, h / 2f, txtPaint)
                    return
                }

                val maxVal = max(
                    speedsA.maxOrNull() ?: 120.0,
                    speedsB?.maxOrNull() ?: 0.0
                ).coerceAtLeast(100.0) * 1.1

                for (step in 0..3) {
                    val ratio = step / 3f
                    val y = padT + gh * (1f - ratio)
                    canvas.drawLine(padL, y, w - padR, y, gridPaint)
                    val vLabel = "${(maxVal * ratio).toInt()}"
                    canvas.drawText(vLabel, 14f, y + 8f, txtPaint)
                }

                if (speedsA.size >= 2) {
                    for (i in 0 until speedsA.size - 1) {
                        val x1 = padL + (i.toFloat() / (speedsA.size - 1)) * gw
                        val y1 = padT + gh * (1f - (speedsA[i] / maxVal).toFloat())
                        val x2 = padL + ((i + 1).toFloat() / (speedsA.size - 1)) * gw
                        val y2 = padT + gh * (1f - (speedsA[i + 1] / maxVal).toFloat())
                        curvePaintA.color = if (speedsB == null) speedToColor(speedsA[i + 1]) else Color.parseColor("#38BDF8")
                        canvas.drawLine(x1, y1, x2, y2, curvePaintA)
                    }
                }

                if (speedsB != null && speedsB.size >= 2) {
                    for (i in 0 until speedsB.size - 1) {
                        val x1 = padL + (i.toFloat() / (speedsB.size - 1)) * gw
                        val y1 = padT + gh * (1f - (speedsB[i] / maxVal).toFloat())
                        val x2 = padL + ((i + 1).toFloat() / (speedsB.size - 1)) * gw
                        val y2 = padT + gh * (1f - (speedsB[i + 1] / maxVal).toFloat())
                        canvas.drawLine(x1, y1, x2, y2, curvePaintB)
                    }
                }

                if (speedsB != null) {
                    txtPaint.color = Color.parseColor("#38BDF8")
                    canvas.drawText("🔵 $labelA", padL, h - 10f, txtPaint)
                    txtPaint.color = Color.parseColor("#F43F5E")
                    canvas.drawText("🔴 $labelB", padL + gw / 2f, h - 10f, txtPaint)
                } else {
                    val avg = speedsA.average()
                    val peak = speedsA.maxOrNull() ?: 0.0
                    txtPaint.color = Color.parseColor("#E2E8F0")
                    canvas.drawText(
                        "${tr("Media", "Avg")}: ${String.format("%.1f", avg)} km/h   |   ${tr("Punta", "Peak")}: ${String.format("%.0f", peak)} km/h",
                        padL, h - 10f, txtPaint
                    )
                }
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 300).apply { topMargin = 8; bottomMargin = 12 }
        }
    }

    private fun createRouteAndMarkersOverlay(
        isMainMap: Boolean,
        getPoints: () -> List<GeoPoint>,
        getSpeeds: () -> List<Double>,
        isHeatmap: () -> Boolean,
        getMaxPt: () -> GeoPoint?,
        getMaxSpd: () -> Double,
        getStartFlag: (() -> GeoPoint?)? = null,
        getEndFlag: (() -> GeoPoint?)? = null,
        onMapTap: ((GeoPoint) -> Unit)? = null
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
            private val startPinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#10B981"); style = Paint.Style.FILL }
            private val endPinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FBBF24"); style = Paint.Style.FILL }
            private val textBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(230, 15, 23, 42); style = Paint.Style.FILL }
            private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FBBF24"); textSize = 26f; typeface = Typeface.DEFAULT_BOLD }

            override fun onSingleTapConfirmed(e: MotionEvent?, mapView: MapView?): Boolean {
                if (onMapTap != null && e != null && mapView != null) {
                    val gp = mapView.projection.fromPixels(e.x.toInt(), e.y.toInt()) as GeoPoint
                    onMapTap(gp)
                    return true
                }
                return super.onSingleTapConfirmed(e, mapView)
            }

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

                getStartFlag?.invoke()?.let { sPt ->
                    val p = Point()
                    map.projection.toPixels(sPt, p)
                    canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 18f, borderPaint)
                    canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 13f, startPinPaint)
                    canvas.drawText("🟢 SALIDA", p.x - 50f, p.y - 26f, textPaint)
                }

                getEndFlag?.invoke()?.let { ePt ->
                    val p = Point()
                    map.projection.toPixels(ePt, p)
                    canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 18f, borderPaint)
                    canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 13f, endPinPaint)
                    canvas.drawText("🏁 META", p.x - 45f, p.y - 26f, textPaint)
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
                    val txt = "📍 ${String.format("%.0f", maxSpd)} km/h"
                    val tw = textPaint.measureText(txt)
                    val rect = RectF(p.x - tw / 2 - 14f, p.y - 66f, p.x + tw / 2 + 14f, p.y - 24f)
                    canvas.drawRoundRect(rect, 12f, 12f, textBgPaint)
                    canvas.drawText(txt, p.x - tw / 2, p.y - 34f, textPaint)
                }
            }
        }
    }

    // ==================== DATOS Y RECORTE PROPORCIONAL DE FOTOS (CENTER-CROP) ====================

    private fun getCarsArray(): JSONArray = JSONArray(getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).getString("cars_json", "[]"))
    private fun saveCarsArray(arr: JSONArray) = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putString("cars_json", arr.toString()).apply()
    private fun getActiveCarId(): Long = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).getLong("active_car_id", -1L)
    private fun setActiveCarId(id: Long) = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putLong("active_car_id", id).apply()
    private fun getTripsArray(): JSONArray = JSONArray(getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).getString("history_json", "[]"))
    private fun getStagesArray(): JSONArray = JSONArray(getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).getString("stages_json", "[]"))
    private fun saveStagesArray(arr: JSONArray) = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putString("stages_json", arr.toString()).apply()

    private fun getActiveCarName(): String {
        val cars = getCarsArray()
        val activeId = getActiveCarId()
        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            if (c.getLong("id") == activeId) return "${c.optString("brand")} ${c.optString("model")}"
        }
        return if (cars.length() > 0) {
            val c = cars.getJSONObject(0)
            "${c.optString("brand")} ${c.optString("model")}"
        } else "Coche"
    }

    private fun centerCropBitmap(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val scale = max(targetW.toFloat() / src.width, targetH.toFloat() / src.height)
        val scaledW = (scale * src.width).toInt().coerceAtLeast(targetW)
        val scaledH = (scale * src.height).toInt().coerceAtLeast(targetH)
        val scaled = Bitmap.createScaledBitmap(src, scaledW, scaledH, true)
        val x = ((scaledW - targetW) / 2).coerceAtLeast(0)
        val y = ((scaledH - targetH) / 2).coerceAtLeast(0)
        return Bitmap.createBitmap(scaled, x, y, targetW, targetH)
    }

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
        startActivityForResult(Intent.createChooser(intent, tr("Selecciona foto de tu coche", "Select car photo")), REQ_PICK_PHOTO)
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
            names.add(tr("Sin coche (Pulsa '+ Nuevo')", "No car (Tap '+ New')"))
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
        val labels = mutableListOf(tr("Todos los coches", "All cars"))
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

    // ==================== SECCIÓN DE TRAMOS (TIME ATTACK, ZONAS DE CALOR Y DELTA EN VIVO) ====================

    private fun renderStagesSection() {
        viewStagesContainer.removeAllViews()
        val stages = getStagesArray()
        val cars = getCarsArray()

        val headRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(24, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 16 }
        }
        headRow.addView(label(tr("🏁 TRAMOS Y TELEMETRÍA (TIME ATTACK)", "🏁 STAGES & TELEMETRY (TIME ATTACK)"), 16f, "#38BDF8", true))
        headRow.addView(label(
            tr("Marca un tramo en el mapa (Salida A y Meta B) o grábalo en directo. Compite con cualquier coche de tu garaje viendo el Delta en tiempo real y comparando zonas de calor.",
               "Mark a stage on the map (Start A & Finish B) or record it live. Compete with any garage car with a live Delta timer and heatmap zone telemetry."),
            12f, "#94A3B8"
        ).apply { setPadding(0, 6, 0, 14) })

        val createBtnsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        createBtnsRow.addView(modernButton(tr("📍 Marcar A->B en Mapa", "📍 Mark A->B on Map"), "#38BDF8", "#0B0F19") {
            isPickingStagePoints = true
            tempStageStartPt = null
            tempStageEndPt = null
            Toast.makeText(this, tr("Toca en el mapa el punto de SALIDA (🟢)", "Tap the START point (🟢) on the map"), Toast.LENGTH_LONG).show()
            renderStagesSection()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 8 } })

        createBtnsRow.addView(modernButton(
            if (isRecordingNewStage) tr("🏁 Terminar Nuevo Tramo", "🏁 Finish New Stage") else tr("🔴 Grabar Tramo en Vivo", "🔴 Record Stage Live"),
            if (isRecordingNewStage) "#F43F5E" else "#10B981", "#0B0F19"
        ) {
            if (!isRecordingNewStage) startLiveStageRecording(isNewStage = true) else finishLiveStageRecording(isNewStage = true)
        }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })

        headRow.addView(createBtnsRow)
        viewStagesContainer.addView(headRow)

        if (isPickingStagePoints) {
            val pickBanner = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedBox("#1E2D4A", 24f, "#38BDF8")
                setPadding(20, 16, 20, 16)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
            }
            val stepTxt = when {
                tempStageStartPt == null -> tr("1️⃣ Toca en el mapa inferior dónde empieza la SALIDA (🟢)", "1️⃣ Tap on the map below where START (🟢) is")
                tempStageEndPt == null -> tr("2️⃣ Ahora toca en el mapa dónde está la META (🏁)", "2️⃣ Now tap on the map where FINISH (🏁) is")
                else -> tr("✅ Salida y Meta listas. Pulsa Guardar Tramo.", "✅ Start & Finish ready. Tap Save Stage.")
            }
            pickBanner.addView(label(stepTxt, 13f, "#FBBF24", true))
            if (tempStageStartPt != null && tempStageEndPt != null) {
                pickBanner.addView(modernButton(tr("💾 Guardar Tramo Marcado", "💾 Save Marked Stage"), "#10B981", "#0B0F19") {
                    promptSaveMarkedStage(tempStageStartPt!!, tempStageEndPt!!)
                }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10 } })
            }
            viewStagesContainer.addView(pickBanner)
        }

        // PANEL GIGANTE DE DELTA EN TIEMPO REAL
        val deltaCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundedBox("#0F172A", 28f, "#38BDF8", 3)
            setPadding(24, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 16 }
        }
        deltaCard.addView(label(tr("⏱️ TELEMETRÍA Y DELTA EN TIEMPO REAL", "⏱️ LIVE TELEMETRY & DELTA"), 12f, "#94A3B8", true))
        tvDeltaBig = label("DELTA: 0.00 s", 36f, "#10B981", true).apply {
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 4)
        }
        tvStageLiveChrono = label("00:00.0  |  0 km/h", 18f, "#F8FAFC", true).apply { gravity = Gravity.CENTER }
        tvStageLiveStatus = label(
            tr("Selecciona un tramo debajo y pulsa 'Atacar Tramo' para activar el Delta en vivo", "Select a stage below and tap 'Attack Stage' to activate live Delta"),
            12f, "#38BDF8"
        ).apply { gravity = Gravity.CENTER; setPadding(0, 6, 0, 0) }
        deltaCard.addView(tvDeltaBig)
        deltaCard.addView(tvStageLiveChrono)
        deltaCard.addView(tvStageLiveStatus)
        viewStagesContainer.addView(deltaCard)

        // MAPA DEL TRAMO CON ZONAS DE CALOR
        val activeStage = if (stages.length() > 0) stages.getJSONObject(selectedStageIdx.coerceIn(0, stages.length() - 1)) else null
        val activeRuns = activeStage?.optJSONArray("runs") ?: JSONArray()
        val chosenRivalRun = if (activeRuns.length() > 0) activeRuns.getJSONObject(selectedRivalRunIdx.coerceIn(0, activeRuns.length() - 1)) else null

        val mapBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(12, 12, 12, 16)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 16 }
        }

        val sMap = MapView(this).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(15.0)
            val centerPt = tempStageStartPt
                ?: activeStage?.let { GeoPoint(it.optDouble("startLat", 40.4168), it.optDouble("startLon", -3.7038)) }
                ?: currentUserGeoPoint ?: GeoPoint(40.4168, -3.7038)
            controller.setCenter(centerPt)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 560).apply { bottomMargin = 10 }
        }
        lockMapTouchScroll(sMap)
        stageMap = sMap

        sMap.overlays.add(createRouteAndMarkersOverlay(
            isMainMap = true,
            getPoints = {
                if (isRecordingNewStage || isAttackingStage) TrackService.routePoints
                else extractStageRunPoints(chosenRivalRun, activeStage)
            },
            getSpeeds = {
                if (isRecordingNewStage || isAttackingStage) TrackService.routeSpeeds
                else extractStageRunSpeeds(chosenRivalRun)
            },
            isHeatmap = { stageMapHeatmap },
            getMaxPt = {
                if (isRecordingNewStage || isAttackingStage) TrackService.maxSpeedPoint
                else extractStageRunMaxPt(chosenRivalRun)
            },
            getMaxSpd = {
                if (isRecordingNewStage || isAttackingStage) TrackService.maxSpeedKmh
                else chosenRivalRun?.optDouble("maxSpeedKmh", 0.0) ?: 0.0
            },
            getStartFlag = {
                if (isPickingStagePoints) tempStageStartPt
                else activeStage?.let { GeoPoint(it.optDouble("startLat"), it.optDouble("startLon")) }
            },
            getEndFlag = {
                if (isPickingStagePoints) tempStageEndPt
                else activeStage?.let { GeoPoint(it.optDouble("endLat"), it.optDouble("endLon")) }
            },
            onMapTap = { gp ->
                if (isPickingStagePoints) {
                    if (tempStageStartPt == null) tempStageStartPt = gp
                    else if (tempStageEndPt == null) tempStageEndPt = gp
                    else { tempStageStartPt = gp; tempStageEndPt = null }
                    renderStagesSection()
                }
            }
        ))
        mapBox.addView(sMap)
        mapBox.addView(createInteractiveMapControls(
            initialHeatmap = stageMapHeatmap,
            onToggleHeatmap = { en -> stageMapHeatmap = en; sMap.invalidate() },
            onCenterUser = {
                val loc = currentUserGeoPoint ?: TrackService.currentGeoPoint
                if (loc != null) { sMap.controller.setZoom(16.0); sMap.controller.animateTo(loc) }
            }
        ))
        viewStagesContainer.addView(mapBox)

        if (stages.length() == 0) {
            viewStagesContainer.addView(label(
                tr("Aún no tienes tramos guardados. Usa 'Marcar A->B en Mapa' o 'Grabar Tramo en Vivo' arriba.",
                   "No stages saved yet. Use 'Mark A->B on Map' or 'Record Stage Live' above."),
                13f, "#64748B"
            ))
            return
        }

        // SELECTOR DE TRAMO, COCHE ACTUAL Y RIVAL (RÉCORD)
        val ctrlCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(24, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 16 }
        }

        val stageNames = (0 until stages.length()).map {
            val st = stages.getJSONObject(it)
            "🏁 ${st.optString("name", "Tramo")} (${String.format("%.2f", st.optDouble("distanceKm", 0.0))} km)"
        }
        ctrlCard.addView(label(tr("TRAMO SELECCIONADO:", "SELECTED STAGE:"), 12f, "#94A3B8", true))
        val spStage = Spinner(this).apply {
            adapter = createModernSpinnerAdapter(stageNames)
            setSelection(selectedStageIdx.coerceIn(0, stageNames.size - 1))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    if (selectedStageIdx != pos) {
                        selectedStageIdx = pos
                        selectedRivalRunIdx = 0
                        renderStagesSection()
                    }
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        ctrlCard.addView(spStage)

        if (cars.length() > 0) {
            ctrlCard.addView(label(tr("COCHE CON EL QUE VAS A CORRER AHORA:", "CAR YOU ARE DRIVING NOW:"), 12f, "#94A3B8", true).apply { setPadding(0, 12, 0, 4) })
            val carLabels = (0 until cars.length()).map { "${cars.getJSONObject(it).optString("brand")} ${cars.getJSONObject(it).optString("model")}" }
            val carIds = (0 until cars.length()).map { cars.getJSONObject(it).getLong("id") }
            val spCarNow = Spinner(this).apply {
                adapter = createModernSpinnerAdapter(carLabels)
                setSelection(carIds.indexOf(getActiveCarId()).coerceAtLeast(0))
                onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                        setActiveCarId(carIds[pos])
                    }
                    override fun onNothingSelected(p: AdapterView<*>?) {}
                }
            }
            ctrlCard.addView(spCarNow)
        }

        if (activeRuns.length() > 0) {
            ctrlCard.addView(label(tr("COMPARAR DELTA EN VIVO CONTRA (RIVAL / RÉCORD):", "COMPARE LIVE DELTA AGAINST (RIVAL / RECORD):"), 12f, "#FBBF24", true).apply { setPadding(0, 12, 0, 4) })
            val rivalLabels = (0 until activeRuns.length()).map {
                val r = activeRuns.getJSONObject(it)
                "⏱️ ${formatSecToMinSecTenths(r.optDouble("timeSec", 0.0))} — ${r.optString("carName")} (Media: ${String.format("%.1f", r.optDouble("avgSpeedKmh", 0.0))} km/h)"
            }
            val spRival = Spinner(this).apply {
                adapter = createModernSpinnerAdapter(rivalLabels)
                setSelection(selectedRivalRunIdx.coerceIn(0, rivalLabels.size - 1))
                onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                        if (selectedRivalRunIdx != pos) {
                            selectedRivalRunIdx = pos
                            renderStagesSection()
                        }
                    }
                    override fun onNothingSelected(p: AdapterView<*>?) {}
                }
            }
            ctrlCard.addView(spRival)
        }

        val btnAttack = modernButton(
            if (isAttackingStage) tr("🏁 CRUZAR META / TERMINAR INTENTO", "🏁 CROSS FINISH / STOP RUN")
            else tr("🔥 ATACAR TRAMO AHORA (ACTIVAR DELTA)", "🔥 ATTACK STAGE NOW (LIVE DELTA)"),
            if (isAttackingStage) "#F43F5E" else "#10B981", "#0B0F19"
        ) {
            if (!isAttackingStage) startLiveStageRecording(isNewStage = false)
            else finishLiveStageRecording(isNewStage = false)
        }.apply {
            textSize = 15f
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 16 }
        }
        ctrlCard.addView(btnAttack)

        if (activeRuns.length() >= 2) {
            ctrlCard.addView(modernButton(
                tr("⚔️ Comparar Telemetría y Zonas de Calor entre 2 Coches", "⚔️ Compare Telemetry & Heat Zones between 2 Cars"),
                "#334155", "#38BDF8"
            ) {
                showStageComparisonDialog(activeStage!!)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10 }
            })
        }
        viewStagesContainer.addView(ctrlCard)

        // DESGLOSE DE ZONAS DE CALOR Y TIEMPOS DEL TRAMO SELECCIONADO
        if (activeStage != null) {
            viewStagesContainer.addView(label(
                tr("📊 TIEMPOS Y ZONAS DE CALOR EN: ${activeStage.optString("name").uppercase()}",
                   "📊 TIMES & HEATMAP ZONES IN: ${activeStage.optString("name").uppercase()}"),
                14f, "#38BDF8", true
            ).apply { setPadding(4, 8, 4, 12) })

            for (rIdx in 0 until activeRuns.length()) {
                val run = activeRuns.getJSONObject(rIdx)
                val tSec = run.optDouble("timeSec", 0.0)
                val cName = run.optString("carName", "Coche")
                val avgSpd = run.optDouble("avgSpeedKmh", 0.0)
                val maxSpd = run.optDouble("maxSpeedKmh", 0.0)
                val zonesSummary = run.optString("heatZonesSummary", "")
                val sectorsSummary = run.optString("sectorsSummary", "")

                val runCard = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = roundedBox(if (rIdx == 0) "#132A26" else "#161F30", 24f, if (rIdx == 0) "#10B981" else "#26334D")
                    setPadding(22, 18, 22, 18)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
                    setOnClickListener {
                        selectedRivalRunIdx = rIdx
                        renderStagesSection()
                    }
                }
                val badge = if (rIdx == 0) "🏆 RÉCORD" else "#${rIdx + 1}"
                runCard.addView(label("$badge  •  $cName  —  ⏱️ ${formatSecToMinSecTenths(tSec)}", 15f, "#F8FAFC", true))
                runCard.addView(label("${tr("Media", "Avg")}: ${String.format("%.1f", avgSpd)} km/h  |  ${tr("Punta", "Peak")}: ${String.format("%.0f", maxSpd)} km/h  |  ${run.optString("date")}", 12f, "#38BDF8").apply { setPadding(0, 4, 0, 6) })
                if (zonesSummary.isNotEmpty()) {
                    runCard.addView(label("🔥 $zonesSummary", 12f, "#FBBF24"))
                }
                if (sectorsSummary.isNotEmpty()) {
                    runCard.addView(label("🏁 $sectorsSummary", 12f, "#10B981").apply { setPadding(0, 4, 0, 0) })
                }
                viewStagesContainer.addView(runCard)
            }
        }
    }

    private fun promptSaveMarkedStage(startPt: GeoPoint, endPt: GeoPoint) {
        val inputName = EditText(this).apply { hint = tr("Ej. Puerto de Guadarrama / Tramo A", "E.g. Mountain Pass A") }
        AlertDialog.Builder(this)
            .setTitle(tr("Nombre del nuevo Tramo", "New Stage Name"))
            .setView(inputName)
            .setPositiveButton(tr("Guardar", "Save")) { _, _ ->
                val name = inputName.text.toString().trim().ifEmpty { "Tramo ${getStagesArray().length() + 1}" }
                val res = FloatArray(1)
                Location.distanceBetween(startPt.latitude, startPt.longitude, endPt.latitude, endPt.longitude, res)
                val distKm = (res[0] / 1000.0).coerceAtLeast(0.1)

                val stObj = JSONObject().apply {
                    put("id", System.currentTimeMillis())
                    put("name", name)
                    put("startLat", startPt.latitude)
                    put("startLon", startPt.longitude)
                    put("endLat", endPt.latitude)
                    put("endLon", endPt.longitude)
                    put("distanceKm", distKm)
                    put("runs", JSONArray())
                }
                val arr = getStagesArray()
                arr.put(stObj)
                saveStagesArray(arr)
                selectedStageIdx = arr.length() - 1
                isPickingStagePoints = false
                renderStagesSection()
            }
            .setNegativeButton(tr("Cancelar", "Cancel"), null)
            .show()
    }

    private fun startLiveStageRecording(isNewStage: Boolean) {
        if (!hasLocationPermission()) { checkPermissions(); return }
        if (getCarsArray().length() == 0) {
            Toast.makeText(this, tr("Primero añade un coche en tu garaje", "First add a car to your garage"), Toast.LENGTH_LONG).show()
            showAddCarDialog()
            return
        }
        isRecordingNewStage = isNewStage
        isAttackingStage = !isNewStage
        stageRunStartMs = System.currentTimeMillis()
        liveStageSamples.clear()

        if (!TrackService.isTracking) {
            val intent = Intent(this, TrackService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
        } else {
            TrackService.reset()
        }
        stageTickHandler.post(stageTickRunnable)
        renderStagesSection()
    }

    private fun updateStageLiveTelemetry() {
        val elapsedSec = (System.currentTimeMillis() - stageRunStartMs) / 1000.0
        val spd = TrackService.currentSpeedKmh
        val distKm = TrackService.distanceKm
        val curPt = TrackService.currentGeoPoint ?: currentUserGeoPoint

        if (curPt != null) {
            val lastSample = liveStageSamples.lastOrNull()
            val lastElapsed = lastSample?.optDouble(3, -1.0) ?: -1.0
            if (elapsedSec - lastElapsed >= 0.8) {
                liveStageSamples.put(JSONArray().put(curPt.latitude).put(curPt.longitude).put(spd).put(elapsedSec).put(distKm))
            }
        }

        tvStageLiveChrono?.text = "${formatSecToMinSecTenths(elapsedSec)}   |   ${String.format("%.0f", spd)} km/h   |   ${String.format("%.2f", distKm)} km"

        val stages = getStagesArray()
        if (isAttackingStage && stages.length() > 0) {
            val st = stages.getJSONObject(selectedStageIdx.coerceIn(0, stages.length() - 1))
            val runs = st.optJSONArray("runs") ?: JSONArray()
            if (runs.length() > 0) {
                val rival = runs.getJSONObject(selectedRivalRunIdx.coerceIn(0, runs.length() - 1))
                val rivalTimeAtSamePos = interpolateRivalTime(rival, curPt, distKm)
                if (rivalTimeAtSamePos != null) {
                    val delta = elapsedSec - rivalTimeAtSamePos
                    val sign = if (delta >= 0) "+" else ""
                    tvDeltaBig?.text = "DELTA: $sign${String.format(Locale.US, "%.2f", delta)} s"
                    tvDeltaBig?.setTextColor(Color.parseColor(if (delta <= 0.0) "#10B981" else "#F43F5E"))
                    tvStageLiveStatus?.text = "${tr("Comparando en vivo contra", "Live vs")} ${rival.optString("carName")}"
                }
            }

            // Autodetección de llegada a la bandera de META (menos de 35 metros tras recorrer > 150 m)
            if (curPt != null && distKm > 0.15) {
                val endLat = st.optDouble("endLat", 0.0)
                val endLon = st.optDouble("endLon", 0.0)
                if (endLat != 0.0) {
                    val dRes = FloatArray(1)
                    Location.distanceBetween(curPt.latitude, curPt.longitude, endLat, endLon, dRes)
                    if (dRes[0] <= 35f) {
                        finishLiveStageRecording(isNewStage = false)
                        return
                    }
                }
            }
        } else if (isRecordingNewStage) {
            tvDeltaBig?.text = "🔴 GRABANDO TRAMO"
            tvDeltaBig?.setTextColor(Color.parseColor("#FBBF24"))
        }

        stageMap?.invalidate()
    }

    private fun MutableList<JSONArray>.put(arr: JSONArray) { this.add(arr) }

    private fun interpolateRivalTime(rivalRun: JSONObject, curPt: GeoPoint?, curDistKm: Double): Double? {
        val samples = rivalRun.optJSONArray("samples")
        if (samples != null && samples.length() >= 2) {
            // Primero buscamos por distancia acumulada o punto GPS más cercano
            var bestDiff = Double.MAX_VALUE
            var matchedTime = 0.0
            for (i in 0 until samples.length()) {
                val s = samples.getJSONArray(i)
                val sDist = s.optDouble(4, -1.0)
                if (sDist >= 0.0) {
                    val diff = abs(sDist - curDistKm)
                    if (diff < bestDiff) {
                        bestDiff = diff
                        matchedTime = s.optDouble(3, 0.0)
                    }
                }
            }
            if (bestDiff < 0.5) return matchedTime
        }
        val totalDist = rivalRun.optDouble("distanceKm", 0.0)
        val totalTime = rivalRun.optDouble("timeSec", 0.0)
        if (totalDist > 0.05 && totalTime > 1.0) {
            return (curDistKm / totalDist).coerceIn(0.0, 1.5) * totalTime
        }
        return null
    }

    private fun finishLiveStageRecording(isNewStage: Boolean) {
        stageTickHandler.removeCallbacks(stageTickRunnable)
        val totalSec = ((System.currentTimeMillis() - stageRunStartMs) / 1000.0).coerceAtLeast(1.0)
        val distKm = TrackService.distanceKm.coerceAtLeast(0.05)
        val maxSpd = TrackService.maxSpeedKmh
        val spds = if (TrackService.routeSpeeds.isNotEmpty()) TrackService.routeSpeeds.toList() else listOf(distKm / (totalSec / 3600.0))
        val pts = TrackService.routePoints.toList()
        val maxPt = TrackService.maxSpeedPoint ?: pts.lastOrNull()

        stopService(Intent(this, TrackService::class.java))
        isRecordingNewStage = false
        isAttackingStage = false

        val runObj = buildStageRunObject(totalSec, distKm, spds, pts, maxSpd, maxPt)

        if (isNewStage) {
            val inputName = EditText(this).apply { hint = tr("Nombre del Tramo (ej. Tramo Puerto)", "Stage Name") }
            AlertDialog.Builder(this)
                .setTitle(tr("Guardar Nuevo Tramo y Telemetría", "Save New Stage & Telemetry"))
                .setView(inputName)
                .setPositiveButton(tr("Guardar", "Save")) { _, _ ->
                    val name = inputName.text.toString().trim().ifEmpty { "Tramo ${getStagesArray().length() + 1}" }
                    val sPt = pts.firstOrNull() ?: currentUserGeoPoint ?: GeoPoint(40.4168, -3.7038)
                    val ePt = pts.lastOrNull() ?: sPt
                    val stObj = JSONObject().apply {
                        put("id", System.currentTimeMillis())
                        put("name", name)
                        put("startLat", sPt.latitude)
                        put("startLon", sPt.longitude)
                        put("endLat", ePt.latitude)
                        put("endLon", ePt.longitude)
                        put("distanceKm", distKm)
                        put("runs", JSONArray().put(runObj))
                    }
                    val arr = getStagesArray()
                    arr.put(stObj)
                    saveStagesArray(arr)
                    selectedStageIdx = arr.length() - 1
                    renderStagesSection()
                }
                .setNegativeButton(tr("Cancelar", "Cancel")) { _, _ -> renderStagesSection() }
                .show()
        } else {
            val stages = getStagesArray()
            if (stages.length() > 0) {
                val idx = selectedStageIdx.coerceIn(0, stages.length() - 1)
                val st = stages.getJSONObject(idx)
                val runs = st.optJSONArray("runs") ?: JSONArray()
                val list = (0 until runs.length()).map { runs.getJSONObject(it) }.toMutableList()
                list.add(runObj)
                list.sortBy { it.optDouble("timeSec", 999999.0) } // Ordenado por récord más rápido
                val sortedRuns = JSONArray()
                list.forEach { sortedRuns.put(it) }
                st.put("runs", sortedRuns)
                if (st.optDouble("distanceKm", 0.0) < 0.05) st.put("distanceKm", distKm)
                stages.put(idx, st)
                saveStagesArray(stages)
            }
            renderStagesSection()
        }
    }

    private fun buildStageRunObject(
        totalSec: Double,
        distKm: Double,
        spds: List<Double>,
        pts: List<GeoPoint>,
        maxSpd: Double,
        maxPt: GeoPoint?
    ): JSONObject {
        // Cálculo de medias por Zonas de Calor
        val z1 = spds.filter { it < 50.0 }
        val z2 = spds.filter { it >= 50.0 && it < 90.0 }
        val z3 = spds.filter { it >= 90.0 && it < 120.0 }
        val z4 = spds.filter { it >= 120.0 }

        val zParts = mutableListOf<String>()
        if (z1.isNotEmpty()) zParts.add("🟢 <50: ${String.format("%.0f", z1.average())} km/h")
        if (z2.isNotEmpty()) zParts.add("🟡 50-90: ${String.format("%.0f", z2.average())} km/h")
        if (z3.isNotEmpty()) zParts.add("🟠 90-120: ${String.format("%.0f", z3.average())} km/h")
        if (z4.isNotEmpty()) zParts.add("🔴 >120: ${String.format("%.0f", z4.average())} km/h")
        val heatZonesSummary = zParts.joinToString(" | ").ifEmpty { "Media: ${String.format("%.1f", spds.average())} km/h" }

        // Cálculo de 3 Sectores (S1, S2, S3)
        val n = spds.size
        val s1Avg = if (n >= 3) spds.subList(0, n / 3).average() else spds.average()
        val s2Avg = if (n >= 3) spds.subList(n / 3, (2 * n) / 3).average() else spds.average()
        val s3Avg = if (n >= 3) spds.subList((2 * n) / 3, n).average() else spds.average()
        val sectorsSummary = "S1: ${String.format("%.0f", s1Avg)} km/h  |  S2: ${String.format("%.0f", s2Avg)} km/h  |  S3: ${String.format("%.0f", s3Avg)} km/h"

        val samplesJson = JSONArray()
        if (liveStageSamples.isNotEmpty()) {
            liveStageSamples.forEach { samplesJson.put(it) }
        } else {
            for (i in pts.indices) {
                val p = pts[i]
                val s = if (i < spds.size) spds[i] else spds.average()
                val t = (i.toDouble() / pts.size.coerceAtLeast(1)) * totalSec
                val d = (i.toDouble() / pts.size.coerceAtLeast(1)) * distKm
                samplesJson.put(JSONArray().put(p.latitude).put(p.longitude).put(s).put(t).put(d))
            }
        }

        return JSONObject().apply {
            put("id", System.currentTimeMillis())
            put("carId", getActiveCarId())
            put("carName", getActiveCarName())
            put("date", SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date()))
            put("timeSec", totalSec)
            put("distanceKm", distKm)
            put("avgSpeedKmh", spds.average())
            put("maxSpeedKmh", maxSpd)
            put("heatZonesSummary", heatZonesSummary)
            put("sectorsSummary", sectorsSummary)
            put("s1Avg", s1Avg); put("s2Avg", s2Avg); put("s3Avg", s3Avg)
            if (maxPt != null) { put("maxLat", maxPt.latitude); put("maxLon", maxPt.longitude) }
            put("samples", samplesJson)
        }
    }

    private fun showStageComparisonDialog(stageObj: JSONObject) {
        val runs = stageObj.optJSONArray("runs") ?: return
        if (runs.length() < 2) return

        val scroll = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0B0F19")) }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 24, 28, 20) }

        val labels = (0 until runs.length()).map {
            val r = runs.getJSONObject(it)
            "${r.optString("carName")} (${formatSecToMinSecTenths(r.optDouble("timeSec", 0.0))})"
        }

        var idxA = 0
        var idxB = 1.coerceAtMost(runs.length() - 1)

        val spA = Spinner(this).apply { adapter = createModernSpinnerAdapter(labels); setSelection(idxA) }
        val spB = Spinner(this).apply { adapter = createModernSpinnerAdapter(labels); setSelection(idxB) }

        val dynamicBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        fun refreshComparison() {
            dynamicBox.removeAllViews()
            val runA = runs.getJSONObject(idxA)
            val runB = runs.getJSONObject(idxB)
            val spdsA = extractStageRunSpeeds(runA)
            val spdsB = extractStageRunSpeeds(runB)
            val diffSec = runB.optDouble("timeSec", 0.0) - runA.optDouble("timeSec", 0.0)
            val sign = if (diffSec >= 0) "+" else ""

            dynamicBox.addView(label(
                "⚡ Diferencia final: ${runA.optString("carName")} vs ${runB.optString("carName")} -> $sign${String.format(Locale.US, "%.2f", diffSec)} s",
                14f, "#10B981", true
            ).apply { setPadding(0, 14, 0, 10) })

            dynamicBox.addView(createSpeedGraphView(spdsA, runA.optString("carName"), spdsB, runB.optString("carName")))

            dynamicBox.addView(label("🔵 ${runA.optString("carName")}:\n• ${runA.optString("heatZonesSummary")}\n• ${runA.optString("sectorsSummary")}", 12f, "#38BDF8").apply { setPadding(0, 8, 0, 8) })
            dynamicBox.addView(label("🔴 ${runB.optString("carName")}:\n• ${runB.optString("heatZonesSummary")}\n• ${runB.optString("sectorsSummary")}", 12f, "#F43F5E").apply { setPadding(0, 4, 0, 8) })
        }

        spA.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { idxA = pos; refreshComparison() }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        spB.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { idxB = pos; refreshComparison() }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        box.addView(label(tr("🔵 Coche 1 (Referencia):", "🔵 Car 1 (Reference):"), 12f, "#38BDF8", true))
        box.addView(spA)
        box.addView(label(tr("🔴 Coche 2 (Rival):", "🔴 Car 2 (Rival):"), 12f, "#F43F5E", true).apply { setPadding(0, 10, 0, 0) })
        box.addView(spB)
        box.addView(dynamicBox)
        scroll.addView(box)

        AlertDialog.Builder(this)
            .setTitle(tr("⚔️ Comparativa de Telemetría", "⚔️ Telemetry Comparison"))
            .setView(scroll)
            .setPositiveButton(tr("Cerrar", "Close"), null)
            .show()
    }

    private fun extractStageRunPoints(run: JSONObject?, stage: JSONObject?): List<GeoPoint> {
        val list = mutableListOf<GeoPoint>()
        val samples = run?.optJSONArray("samples")
        if (samples != null && samples.length() > 0) {
            for (i in 0 until samples.length()) {
                val s = samples.getJSONArray(i)
                list.add(GeoPoint(s.optDouble(0), s.optDouble(1)))
            }
            return list
        }
        if (stage != null && stage.has("startLat") && stage.has("endLat")) {
            list.add(GeoPoint(stage.optDouble("startLat"), stage.optDouble("startLon")))
            list.add(GeoPoint(stage.optDouble("endLat"), stage.optDouble("endLon")))
        }
        return list
    }

    private fun extractStageRunSpeeds(run: JSONObject?): List<Double> {
        val list = mutableListOf<Double>()
        val samples = run?.optJSONArray("samples") ?: return list
        for (i in 0 until samples.length()) {
            list.add(samples.getJSONArray(i).optDouble(2, 70.0))
        }
        return list
    }

    private fun extractStageRunMaxPt(run: JSONObject?): GeoPoint? {
        if (run != null && run.has("maxLat") && run.has("maxLon")) {
            return GeoPoint(run.optDouble("maxLat"), run.optDouble("maxLon"))
        }
        return null
    }

    private fun formatSecToMinSecTenths(sec: Double): String {
        val mins = (sec.toInt()) / 60
        val rem = sec - (mins * 60)
        return String.format(Locale.US, "%02d:%04.1f", mins, rem)
    }

    // ==================== GARAJE CON FOTO PROPORCIONAL (SIN APLASTAR) ====================

    private fun showAddCarDialog(onCreated: (() -> Unit)? = null) {
        var chosenPhotoB64 = ""
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 32, 48, 16) }
        val inputBrand = EditText(this).apply { hint = "Ej. Ford, Audi, Renault..." }
        val inputModel = EditText(this).apply { hint = "Ej. Fiesta ST, A3, Mégane..." }
        val inputCons = EditText(this).apply { setText("6.8"); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }

        val imgPreview = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 260).apply { topMargin = 16; bottomMargin = 8 }
            scaleType = ImageView.ScaleType.CENTER_CROP
            adjustViewBounds = true
            visibility = View.GONE
        }
        val btnPhoto = modernButton(tr("📷 Elegir foto de mi coche", "📷 Choose car photo"), "#1E293B", "#38BDF8") {
            pickCarPhoto { b64 ->
                chosenPhotoB64 = b64
                decodeBase64Bitmap(b64)?.let {
                    imgPreview.setImageBitmap(it)
                    imgPreview.visibility = View.VISIBLE
                }
            }
        }

        layout.addView(TextView(this).apply { text = tr("Marca del coche:", "Car Brand:") })
        layout.addView(inputBrand)
        layout.addView(TextView(this).apply { text = tr("Modelo:", "Model:"); setPadding(0, 14, 0, 0) })
        layout.addView(inputModel)
        layout.addView(TextView(this).apply { text = tr("Consumo estimado (L/100km):", "Est. Consumption (L/100km):"); setPadding(0, 14, 0, 0) })
        layout.addView(inputCons)
        layout.addView(imgPreview)
        layout.addView(btnPhoto)

        AlertDialog.Builder(this)
            .setTitle(tr("Añadir vehículo en propiedad", "Add Vehicle to Garage"))
            .setView(layout)
            .setPositiveButton(tr("Guardar coche", "Save Car")) { _, _ ->
                val brand = inputBrand.text.toString().trim().ifEmpty { "Mi" }
                val model = inputModel.text.toString().trim().ifEmpty { "Coche" }
                val estCons = parseDoubleSafe(inputCons.text.toString()).takeIf { it > 0.0 } ?: 6.8
                val newId = System.currentTimeMillis()
                val arr = getCarsArray()
                arr.put(JSONObject().apply {
                    put("id", newId); put("brand", brand); put("model", model); put("estConsumption", estCons); put("photoBase64", chosenPhotoB64)
                })
                saveCarsArray(arr)
                setActiveCarId(newId)
                selectedGarageCarId = newId
                selectedAchievementCarId = newId
                refreshActiveCarSpinner(); refreshRecentFilterSpinner()
                onCreated?.invoke()
            }
            .setNegativeButton(tr("Cancelar", "Cancel"), null)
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
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 260).apply { topMargin = 16; bottomMargin = 8 }
            scaleType = ImageView.ScaleType.CENTER_CROP
            adjustViewBounds = true
            val bmp = decodeBase64Bitmap(chosenPhotoB64)
            if (bmp != null) { setImageBitmap(bmp); visibility = View.VISIBLE } else visibility = View.GONE
        }
        val btnPhoto = modernButton(tr("📷 Cambiar foto del coche", "📷 Change car photo"), "#1E293B", "#38BDF8") {
            pickCarPhoto { b64 ->
                chosenPhotoB64 = b64
                decodeBase64Bitmap(b64)?.let {
                    imgPreview.setImageBitmap(it)
                    imgPreview.visibility = View.VISIBLE
                }
            }
        }

        layout.addView(TextView(this).apply { text = tr("Marca del coche:", "Car Brand:") })
        layout.addView(inputBrand)
        layout.addView(TextView(this).apply { text = tr("Modelo:", "Model:"); setPadding(0, 14, 0, 0) })
        layout.addView(inputModel)
        layout.addView(TextView(this).apply { text = tr("Consumo estimado (L/100km):", "Est. Consumption (L/100km):"); setPadding(0, 14, 0, 0) })
        layout.addView(inputCons)
        layout.addView(imgPreview)
        layout.addView(btnPhoto)

        val carId = carObj.getLong("id")
        AlertDialog.Builder(this)
            .setTitle(tr("Editar o borrar vehículo", "Edit or Delete Vehicle"))
            .setView(layout)
            .setPositiveButton(tr("Guardar cambios", "Save Changes")) { _, _ ->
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
            .setNeutralButton(tr("Borrar coche", "Delete Car")) { _, _ ->
                val cars = getCarsArray()
                val updated = JSONArray()
                for (i in 0 until cars.length()) if (i != carIndex) updated.put(cars.getJSONObject(i))
                saveCarsArray(updated)
                if (selectedGarageCarId == carId) selectedGarageCarId = -1L
                if (getActiveCarId() == carId) setActiveCarId(if (updated.length() > 0) updated.getJSONObject(0).getLong("id") else -1L)
                refreshActiveCarSpinner(); refreshRecentFilterSpinner(); renderGarageSection()
            }
            .setNegativeButton(tr("Cancelar", "Cancel"), null)
            .show()
    }

    private fun renderGarageSection() {
        viewGarageContainer.removeAllViews()
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 18 }
        }
        topRow.addView(label(tr("MIS COCHES EN PROPIEDAD", "MY GARAGE VEHICLES"), 16f, "#F8FAFC", true).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        topRow.addView(modernButton(tr("+ Añadir Coche", "+ Add Car"), "#10B981", "#0B0F19") { showAddCarDialog { renderGarageSection() } })
        viewGarageContainer.addView(topRow)

        val cars = getCarsArray()
        if (cars.length() == 0) {
            viewGarageContainer.addView(label(tr("Aún no has registrado ningún coche.", "No cars registered yet."), 14f, "#94A3B8"))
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

            val bmp = decodeBase64Bitmap(photoB64)
            if (bmp != null) {
                val imgView = ImageView(this).apply {
                    setImageBitmap(bmp)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    adjustViewBounds = true
                    layoutParams = LinearLayout.LayoutParams(210, 132).apply { rightMargin = 20 }
                    setOnClickListener { selectAction() }
                }
                folderCard.addView(imgView)
            } else {
                val placeholder = label(tr("🚘\nFoto", "🚘\nPhoto"), 13f, "#38BDF8", true).apply {
                    gravity = Gravity.CENTER
                    background = roundedBox("#0F172A", 20f, "#26334D")
                    layoutParams = LinearLayout.LayoutParams(190, 125).apply { rightMargin = 20 }
                    setOnClickListener { showEditCarDialog(i, c) }
                }
                folderCard.addView(placeholder)
            }

            val infoCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            head.addView(label("$brand $model ${if (isSel) tr("• Activo", "• Active") else ""}", 16f, if (isSel) "#38BDF8" else "#F8FAFC", true).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            head.addView(modernButton("✏️", "#334155", "#F8FAFC") { showEditCarDialog(i, c) }.apply { setPadding(18, 8, 18, 8) })
            infoCol.addView(head)
            infoCol.addView(label("Base: ${String.format("%.1f", estCons)} L/100km • $carTripsCount ${tr("trayectos", "trips")}", 12f, "#94A3B8").apply { setPadding(0, 6, 0, 2) })
            infoCol.addView(label("${String.format("%.1f", carKm)} km | ${String.format("%.1f", carLiters)} L | ${String.format("%.2f", carCost)} €", 13f, "#10B981", true))

            folderCard.addView(infoCol)
            viewGarageContainer.addView(folderCard)
        }

        val selCar = (0 until cars.length()).map { cars.getJSONObject(it) }.firstOrNull { it.getLong("id") == selectedGarageCarId } ?: cars.getJSONObject(0)
        val selName = "${selCar.optString("brand")} ${selCar.optString("model")}"
        viewGarageContainer.addView(label("📂 ${tr("HISTORIAL DE", "HISTORY OF")} ${selName.uppercase()}", 14f, "#38BDF8", true).apply { setPadding(4, 24, 4, 12) })

        var count = 0
        for (i in 0 until allTrips.length()) {
            val item = allTrips.getJSONObject(i)
            if (item.optLong("carId", -1L) == selectedGarageCarId) {
                count++
                viewGarageContainer.addView(createTripHistoryCard(i, item, item.optLong("id", -2L) == highlightedTripId) { renderGarageSection() })
            }
        }
        highlightedTripId = -1L
        if (count == 0) viewGarageContainer.addView(label(tr("No hay trayectos registrados en la carpeta de $selName.", "No trips recorded for $selName yet."), 13f, "#64748B"))
    }

    // ==================== LOGROS Y TOP 5 ====================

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

        viewAchievementsContainer.addView(label(tr("🔥 TOP 5 RÉCORDS DE VELOCIDAD POR COCHE", "🔥 TOP 5 SPEED RECORDS BY CAR"), 16f, "#F43F5E", true))
        viewAchievementsContainer.addView(label(tr("Toca cualquier récord para abrir su carpeta y la gráfica + mapa de calor:", "Tap any record to open its folder, speed graph & heatmap:"), 12f, "#94A3B8").apply { setPadding(0, 4, 0, 14) })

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
            viewAchievementsContainer.addView(label(tr("Aún no hay récords registrados.", "No records registered yet."), 13f, "#64748B").apply { setPadding(0, 0, 0, 20) })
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
                col.addView(label("${trip.optString("date")} • ${String.format("%.2f", trip.optDouble("distanceKm", 0.0))} km  [${tr("Ver telemetría ->", "View telemetry ->")}]", 12f, "#38BDF8"))
                recCard.addView(col)
                viewAchievementsContainer.addView(recCard)
            }
        }

        if (cars.length() == 0) return
        viewAchievementsContainer.addView(label(tr("SELECCIONA VEHÍCULO PARA VER SUS TROFEOS:", "SELECT VEHICLE TO VIEW TROPHIES:"), 12f, "#94A3B8", true).apply { setPadding(0, 24, 0, 8) })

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

        container.addView(label(tr("🛣️ TROFEOS DE DISTANCIA", "🛣️ DISTANCE TROPHIES"), 14f, "#10B981", true).apply { setPadding(0, 8, 0, 12) })
        for ((target, title, isCum) in kmTrophiesList) {
            val cur = if (isCum) totalCumKm else maxSingleKm
            val mode = if (isCum) tr("Acumulado", "Cumulative") else tr("En un trayecto", "Single trip")
            container.addView(createTrophyCard("${String.format("%.0f", target)} km — $title", "${String.format("%.1f", cur)} / ${String.format("%.0f", target)} km ($mode)", cur >= target))
        }

        container.addView(label(tr("⚡ TROFEOS DE VELOCIDAD PUNTA", "⚡ TOP SPEED TROPHIES"), 14f, "#38BDF8", true).apply { setPadding(0, 24, 0, 12) })
        for ((target, title) in speedTrophiesList) {
            container.addView(createTrophyCard("${String.format("%.0f", target)} km/h — $title", "${tr("Punta", "Peak")}: ${String.format("%.0f", maxCarSpd)} / ${String.format("%.0f", target)} km/h", maxCarSpd >= target))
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
        col.addView(label(if (unlocked) "${tr("¡DESBLOQUEADO!", "UNLOCKED!")} ($subText)" else subText, 12f, if (unlocked) "#10B981" else "#64748B"))
        card.addView(col)
        return card
    }

    // ==================== PERFIL Y GASTO MENSUAL ====================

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

        viewProfileContainer.addView(label(tr("👤 RESUMEN DE CONDUCTOR", "👤 DRIVER SUMMARY"), 16f, "#F8FAFC", true).apply { setPadding(0, 4, 0, 14) })
        val rowA = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        createMetricCardWithTitle(rowA, tr("KM TOTALES APP", "TOTAL APP KM"), "${String.format("%.2f", totalKm)} km", "#38BDF8")
        createMetricCardWithTitle(rowA, tr("RÉCORD PERSONAL", "PERSONAL RECORD"), "${String.format("%.0f", maxSpdUser)} km/h ($maxSpdCar)", "#F43F5E")
        viewProfileContainer.addView(rowA)

        val rowB = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        createMetricCardWithTitle(rowB, tr("COCHES EN GARAJE", "GARAGE CARS"), "${cars.length()}", "#F8FAFC")
        createMetricCardWithTitle(rowB, tr("GASTO Y CONSUMO TOTAL", "TOTAL SPENT & FUEL"), "${String.format("%.2f", totalCost)} € (${String.format("%.1f", totalLiters)} L)", "#10B981")
        viewProfileContainer.addView(rowB)

        val monthCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(24, 24, 24, 24)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 24; bottomMargin = 20 }
        }
        monthCard.addView(label(tr("📅 CONTROL DE GASTO MENSUAL (Año -> Mes)", "📅 MONTHLY EXPENSE TRACKER (Year -> Month)"), 14f, "#FBBF24", true).apply { setPadding(0, 0, 0, 12) })

        val filterRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val yearSpinner = Spinner(this).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 12 } }
        val monthSpinner = Spinner(this).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        filterRow.addView(yearSpinner); filterRow.addView(monthSpinner)

        val tvMonthSummary = label("", 14f, "#F8FAFC").apply { setPadding(0, 18, 0, 4) }
        val yearsList = listOf("2026", "2027", "2028", "2029", "2030")
        val allMonths = listOf(
            "01" to tr("Enero", "January"), "02" to tr("Febrero", "February"), "03" to tr("Marzo", "March"),
            "04" to tr("Abril", "April"), "05" to tr("Mayo", "May"), "06" to tr("Junio", "June"),
            "07" to tr("Julio", "July"), "08" to tr("Agosto", "August"), "09" to tr("Septiembre", "September"),
            "10" to tr("Octubre", "October"), "11" to tr("Noviembre", "November"), "12" to tr("Diciembre", "December")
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
            tvMonthSummary.text =
                "• ${tr("Trayectos", "Trips")} ($key): $mCnt\n" +
                "• ${tr("Distancia", "Distance")}: ${String.format("%.2f", mKm)} km\n" +
                "• ${tr("Combustible consumido", "Fuel consumed")}: ${String.format("%.2f", mLit)} L\n" +
                "• ${tr("Gasto total del mes", "Monthly cost")}: ${String.format("%.2f", mCost)} €"
        }

        val nowY = SimpleDateFormat("yyyy", Locale.getDefault()).format(Date())
        val nowM = SimpleDateFormat("MM", Locale.getDefault()).format(Date())
        yearSpinner.adapter = createModernSpinnerAdapter(yearsList)
        yearSpinner.setSelection(yearsList.indexOf(nowY).coerceAtLeast(0))

        yearSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                val y = yearsList[pos]
                activeMonthPairs = if (y == "2026") allMonths.subList(9, 12) else allMonths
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

        viewProfileContainer.addView(label(tr("🚗 RESUMEN POR VEHÍCULO", "🚗 SUMMARY BY VEHICLE"), 13f, "#94A3B8", true).apply { setPadding(0, 8, 0, 12) })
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
            card.addView(label("${String.format("%.1f", cKm)} km • ${String.format("%.1f", cLit)} L • ${tr("Punta", "Peak")}: ${String.format("%.0f", cMax)} km/h • Total: ${String.format("%.2f", cCost)} €", 13f, "#10B981"))
            viewProfileContainer.addView(card)
        }
    }

    // ==================== SECCIÓN DE AJUSTES (IMPORT/EXPORT, TRADUCCIÓN ACTIVA Y FIRMA @ALHEOC) ====================

    private fun buildBackupJsonString(): String {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        return JSONObject().apply {
            put("app", "RutaCost")
            put("version", 2026)
            put("cars", JSONArray(prefs.getString("cars_json", "[]")))
            put("trips", JSONArray(prefs.getString("history_json", "[]")))
            put("stages", JSONArray(prefs.getString("stages_json", "[]")))
            put("activeCarId", prefs.getLong("active_car_id", -1L))
        }.toString(2)
    }

    private fun restoreFromBackupJsonString(jsonStr: String): Boolean {
        return try {
            val root = JSONObject(jsonStr)
            val cars = root.optJSONArray("cars") ?: JSONArray()
            val trips = root.optJSONArray("trips") ?: JSONArray()
            val stages = root.optJSONArray("stages") ?: JSONArray()
            val activeId = root.optLong("activeCarId", -1L)
            getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit()
                .putString("cars_json", cars.toString())
                .putString("history_json", trips.toString())
                .putString("stages_json", stages.toString())
                .putLong("active_car_id", activeId)
                .apply()
            refreshActiveCarSpinner()
            refreshRecentFilterSpinner()
            Toast.makeText(this, tr("✅ Guardado importado con éxito", "✅ Backup imported successfully"), Toast.LENGTH_LONG).show()
            true
        } catch (e: Exception) {
            Toast.makeText(this, tr("❌ Archivo de copia no válido", "❌ Invalid backup file"), Toast.LENGTH_LONG).show()
            false
        }
    }

    private fun renderSettingsSection() {
        viewSettingsContainer.removeAllViews()
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)

        val backupCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(24, 24, 24, 24)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 18 }
        }
        backupCard.addView(label(tr("💾 COPIA DE SEGURIDAD (IMPORTAR / EXPORTAR)", "💾 BACKUP & RESTORE (IMPORT / EXPORT)"), 15f, "#38BDF8", true))
        backupCard.addView(label(
            tr("Guarda todos tus coches (con fotos), historial, tramos Time Attack y trofeos en un archivo .json.",
               "Save all your cars (with photos), trip history, Time Attack stages and trophies into a .json file."),
            13f, "#94A3B8"
        ).apply { setPadding(0, 8, 0, 16) })

        val btnExpFile = modernButton(tr("📤 Exportar Guardado en Archivo (.json)", "📤 Export Backup to File (.json)"), "#10B981", "#0B0F19") {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
                putExtra(Intent.EXTRA_TITLE, "RutaCost_Backup_${SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())}.json")
            }
            startActivityForResult(intent, REQ_EXPORT_JSON)
        }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 } }

        val btnImpFile = modernButton(tr("📥 Importar Guardado desde Archivo (.json)", "📥 Import Backup from File (.json)"), "#38BDF8", "#0B0F19") {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            startActivityForResult(intent, REQ_IMPORT_JSON)
        }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 } }

        val btnClipBackup = modernButton(tr("📋 Copiar / Pegar Código de Guardado", "📋 Copy / Paste Backup Code"), "#334155", "#F8FAFC") {
            val input = EditText(this).apply { hint = "JSON..."; maxLines = 6 }
            AlertDialog.Builder(this)
                .setTitle(tr("Copia rápida por Portapapeles", "Quick Clipboard Backup"))
                .setView(input)
                .setPositiveButton(tr("Importar texto", "Import text")) { _, _ -> restoreFromBackupJsonString(input.text.toString()) }
                .setNeutralButton(tr("Copiar mi copia actual", "Copy my backup")) { _, _ ->
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("RutaCostBackup", buildBackupJsonString()))
                    Toast.makeText(this, tr("✅ Copiado al portapapeles", "✅ Copied to clipboard"), Toast.LENGTH_LONG).show()
                }
                .setNegativeButton(tr("Cerrar", "Close"), null)
                .show()
        }

        backupCard.addView(btnExpFile)
        backupCard.addView(btnImpFile)
        backupCard.addView(btnClipBackup)
        viewSettingsContainer.addView(backupCard)

        // SELECTOR DE IDIOMA ACTIVO (ESPAÑOL <-> INGLÉS)
        val langCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(24, 22, 24, 22)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 18 }
        }
        langCard.addView(label(tr("🌐 IDIOMA DE LA APLICACIÓN", "🌐 APPLICATION LANGUAGE"), 15f, "#FBBF24", true))
        langCard.addView(label(tr("Cambia el idioma de toda la aplicación en tiempo real:", "Switch the entire application language in real time:"), 12f, "#94A3B8").apply { setPadding(0, 6, 0, 12) })
        val langs = listOf("🇪🇸 Español", "🇬🇧 English")
        val langSpinner = Spinner(this).apply {
            adapter = createModernSpinnerAdapter(langs)
            setSelection(if (isEn) 1 else 0)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    val newEn = (pos == 1)
                    if (newEn != isEn) {
                        isEn = newEn
                        prefs.edit().putInt("app_lang_idx", pos).apply()
                        refreshNavSpinnerItems(5)
                        applyMapTranslations()
                        renderSettingsSection()
                    }
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        langCard.addView(langSpinner)
        viewSettingsContainer.addView(langCard)

        // ACERCA DE Y FIRMA DE AUTOR
        val aboutCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(24, 24, 24, 24)
        }
        aboutCard.addView(label(tr("ℹ️ ACERCA DE RUTACOST (Edición 2026)", "ℹ️ ABOUT RUTACOST (2026 Edition)"), 15f, "#10B981", true))
        aboutCard.addView(label(
            tr(
                "Plataforma de telemetría GPS, mapas de calor de velocidad, modo Tramos (Time Attack con Delta en tiempo real) y gestión de consumo y costes por vehículo en segundo plano.\n\n" +
                "• Telemetría GPS y Gráficas de Velocidad por tramo.\n" +
                "• Modo Tramos con comparación de rivales, sectores y zonas de calor.\n" +
                "• Garaje multi-coche con fotografía, historial y logros.",
                "GPS telemetry platform, speed heatmaps, Stages mode (Time Attack with live Delta timer) and background fuel cost management per vehicle.\n\n" +
                "• GPS Telemetry & Speed Evolution Graphs per trip.\n" +
                "• Stages mode with rival comparison, sectors & heatmap zones.\n" +
                "• Multi-car garage with photos, history & trophies."
            ),
            13f, "#E2E8F0"
        ).apply { setPadding(0, 10, 0, 18) })

        val signatureBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundedBox("#0F172A", 20f, "#38BDF8")
            setPadding(20, 16, 20, 16)
        }
        signatureBox.addView(label("Autor: @Alheoc", 15f, "#38BDF8", true).apply { gravity = Gravity.CENTER })
        signatureBox.addView(label("Alejandro Herrera", 14f, "#F8FAFC", true).apply { gravity = Gravity.CENTER; setPadding(0, 2, 0, 0) })
        aboutCard.addView(signatureBox)

        viewSettingsContainer.addView(aboutCard)
    }

    // ==================== GRABACIÓN DE RUTA NORMAL E HISTORIAL CON GRÁFICA DE VELOCIDAD ====================

    private fun toggleTracking() {
        if (!TrackService.isTracking) {
            if (!hasLocationPermission()) { checkPermissions(); return }
            if (getCarsArray().length() == 0) {
                Toast.makeText(this, tr("Primero añade tu coche", "First add your car"), Toast.LENGTH_LONG).show()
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
                    .setTitle(tr("🏆 ¡NUEVO LOGRO DESBLOQUEADO!", "🏆 NEW TROPHY UNLOCKED!"))
                    .setMessage(unlocked.joinToString("\n") { "• 🏆 $it" })
                    .setPositiveButton(tr("¡Genial!", "Awesome!"), null)
                    .show()
            }
        }
    }

    private fun updateButtonState(tracking: Boolean) {
        if (tracking) {
            btnStartStop.text = tr("⏹ FINALIZAR Y GUARDAR TRAYECTO", "⏹ FINISH & SAVE TRIP")
            btnStartStop.background = roundedBox("#F43F5E", 24f)
            btnStartStop.setTextColor(Color.WHITE)
            btnPauseResume.visibility = View.VISIBLE
        } else {
            btnStartStop.text = tr("▶ INICIAR RUTA", "▶ START ROUTE")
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
        tvCost.text = "${tr("Coste", "Cost")}: ${String.format("%.2f", lit * price)} € (${String.format("%.2f", lit)} L)"

        if (TrackService.isTracking) {
            btnPauseResume.visibility = View.VISIBLE
            if (TrackService.isPaused) {
                btnPauseResume.text = tr("▶ Reanudar Trayecto", "▶ Resume Trip")
                btnPauseResume.background = roundedBox("#10B981", 24f)
                tvPauseBanner.visibility = View.VISIBLE
                tvPauseBanner.text = if (TrackService.isAutoPaused) {
                    tr("⏸ AUTO-PAUSA (+3 min parado). Se reanuda al moverte 10 s (${TrackService.movingResumeSec}/10 s)",
                       "⏸ AUTO-PAUSE (+3 min stopped). Resumes after 10 s moving (${TrackService.movingResumeSec}/10 s)")
                } else {
                    tr("⏸ PAUSA MANUAL (Muévete 10 s para reanudar: ${TrackService.movingResumeSec}/10 s)",
                       "⏸ MANUAL PAUSE (Move 10 s to resume: ${TrackService.movingResumeSec}/10 s)")
                }
            } else {
                btnPauseResume.text = tr("⏸ Pausar Trayecto", "⏸ Pause Trip")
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
        val carName = getActiveCarName()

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
        if (count == 0) recentHistoryContainer.addView(label(tr("No hay trayectos registrados para este filtro.", "No trips recorded for this filter."), 13f, "#64748B"))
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
        card.addView(label("${tr("Media", "Avg")}: ${String.format("%.1f", avgSpd)} km/h  |  📍 ${tr("Punta", "Peak")}: ${String.format("%.0f", maxSpd)} km/h", 13f, "#38BDF8").apply { setPadding(0, 6, 0, 6) })
        card.addView(label("⛽ ${tr("Consumido", "Consumed")}: ${String.format("%.2f", lit)} L (${String.format("%.1f", cons)} L/100km)  •  ${String.format("%.2f", lit * price)} €   [${tr("Mapa y Gráfica", "Map & Graph")}]", 13f, "#10B981", true))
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
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 540).apply { bottomMargin = 10 }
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
                    Toast.makeText(this, tr("Obteniendo señal GPS...", "Acquiring GPS signal..."), Toast.LENGTH_SHORT).show()
                }
            }
        ))

        // GRÁFICA DE EVOLUCIÓN DE VELOCIDAD DEL TRAMO
        box.addView(label(tr("📈 GRÁFICA DE VELOCIDAD DEL TRAMO:", "📈 STAGE SPEED EVOLUTION GRAPH:"), 12f, "#38BDF8", true).apply { setPadding(4, 14, 4, 4) })
        box.addView(createSpeedGraphView(if (routeSpds.isNotEmpty()) routeSpds else listOf(avgSpd, maxSpd)))

        box.addView(label(
            "📏 ${String.format("%.2f", dist)} km  •  ⚡ ${tr("Media", "Avg")}: ${String.format("%.1f", avgSpd)} km/h  •  🔴 ${tr("Punta", "Peak")}: ${String.format("%.0f", maxSpd)} km/h\n" +
            "⛽ ${tr("Consumido", "Consumed")}: ${String.format("%.2f", lit)} L  •  💶 ${tr("Coste", "Cost")}: ${String.format("%.2f", lit * price)} €",
            13f, "#F8FAFC", true
        ).apply { setPadding(4, 10, 4, 16) })

        box.addView(label(tr("⚙️ Ajustar consumo o precio de gasolina:", "⚙️ Adjust consumption or fuel price:"), 12f, "#94A3B8", true).apply { setPadding(4, 4, 4, 8) })
        val editRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val inputCons = createInputFieldWithLabel(editRow, tr("Consumo (L/100km)", "Consumption (L/100km)"), cons.toString()).second
        val inputPrice = createInputFieldWithLabel(editRow, tr("Gasolina (€/L)", "Fuel (€/L)"), price.toString()).second
        box.addView(editRow)
        scroll.addView(box)

        AlertDialog.Builder(this)
            .setTitle("${tripJson.optString("carName")} — ${tripJson.optString("date")}")
            .setView(scroll)
            .setPositiveButton(tr("Guardar cambios", "Save changes")) { _, _ ->
                tripJson.put("consumption", parseDoubleSafe(inputCons.text.toString()))
                tripJson.put("fuelPrice", parseDoubleSafe(inputPrice.text.toString()))
                val arr = getTripsArray()
                arr.put(index, tripJson)
                getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putString("history_json", arr.toString()).apply()
                onChanged()
            }
            .setNeutralButton(tr("Borrar ruta", "Delete trip")) { _, _ ->
                val arr = getTripsArray()
                val updated = JSONArray()
                for (i in 0 until arr.length()) if (i != index) updated.put(arr.getJSONObject(i))
                getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putString("history_json", updated.toString()).apply()
                onChanged()
            }
            .setNegativeButton(tr("Cerrar", "Close"), null)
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
                            val cropped = centerCropBitmap(raw, 320, 200)
                            val out = ByteArrayOutputStream()
                            cropped.compress(Bitmap.CompressFormat.JPEG, 80, out)
                            val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                            pendingPhotoCallback?.invoke(b64)
                        }
                    }
                } catch (_: Exception) {
                    Toast.makeText(this, tr("No se pudo cargar la imagen", "Could not load image"), Toast.LENGTH_SHORT).show()
                }
            }
            REQ_EXPORT_JSON -> {
                try {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(buildBackupJsonString().toByteArray(Charsets.UTF_8))
                    }
                    Toast.makeText(this, tr("✅ Copia exportada con éxito", "✅ Backup exported successfully"), Toast.LENGTH_LONG).show()
                } catch (_: Exception) {
                    Toast.makeText(this, tr("Error al exportar", "Export error"), Toast.LENGTH_SHORT).show()
                }
            }
            REQ_IMPORT_JSON -> {
                try {
                    contentResolver.openInputStream(uri)?.use { inp ->
                        val content = inp.bufferedReader(Charsets.UTF_8).readText()
                        restoreFromBackupJsonString(content)
                    }
                } catch (_: Exception) {
                    Toast.makeText(this, tr("Error al importar", "Import error"), Toast.LENGTH_SHORT).show()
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

    private fun createMetricCardWithTitle(parent: LinearLayout, title: String, initVal: String, colorHex: String): Pair<TextView, TextView> {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 24f, "#26334D")
            setPadding(22, 18, 22, 18)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(6, 6, 6, 6) }
        }
        val tvTitle = label(title, 10f, "#94A3B8", true)
        val tvVal = label(initVal, 17f, colorHex, true).apply { setPadding(0, 4, 0, 0) }
        card.addView(tvTitle)
        card.addView(tvVal)
        parent.addView(card)
        return tvTitle to tvVal
    }

    private fun createInputFieldWithLabel(parent: LinearLayout, hintText: String, defaultVal: String): Pair<TextView, EditText> {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(8, 0, 8, 0) }
        }
        val tvLbl = label(hintText, 12f, "#94A3B8")
        val edit = EditText(this).apply {
            setText(defaultVal)
            setTextColor(Color.parseColor("#F8FAFC"))
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        wrap.addView(tvLbl)
        wrap.addView(edit)
        parent.addView(wrap)
        return tvLbl to edit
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
                idleLocationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1f, idleLocationListener, Looper.getMainLooper())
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
        stageMap?.onResume()
        startIdleLocationUpdates()
        updateButtonState(TrackService.isTracking)
        updateLiveUI()
        TrackService.onUpdate = { runOnUiThread { updateLiveUI() } }
    }

    override fun onPause() {
        super.onPause()
        mapView.onPause()
        stageMap?.onPause()
        idleLocationManager.removeUpdates(idleLocationListener)
        TrackService.onUpdate = null
    }
}
