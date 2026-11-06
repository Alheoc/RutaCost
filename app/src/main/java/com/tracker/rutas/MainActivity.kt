// ARCHIVO 1: MainActivity.kt (1077 lineas)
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
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.model.*
import androidx.car.app.validation.HostValidator
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs
import kotlin.math.max


class MainActivity : AppCompatActivity() {

    companion object {
        var liveStageDeltaText: String = ""
    }


    internal var isEn = false
    internal var isDarkMap = true
    internal var isProUi = true // Toggle UI Pro Next-Gen vs Clásica
    internal var isLandscape = false
    internal var currentSection = 0
    internal fun tr(es: String, en: String): String = if (isEn) en else es

    internal lateinit var rootFrame: FrameLayout

    internal var mapView: MapView? = null
    internal var stageMap: MapView? = null
    internal var plannerMap: MapView? = null
    internal var mainMapHeatmapMode = false
    internal var stageMapHeatmap = true
    internal var savedRoutePoints = listOf<GeoPoint>()
    internal var savedRouteSpeeds = listOf<Double>()
    internal var savedRouteMaxPoint: GeoPoint? = null
    internal var savedRouteMaxSpeedVal = 0.0
    internal var savedRouteIsBike = false
    internal var currentUserGeoPoint: GeoPoint? = null
    internal var hasCenteredInitially = false
    internal lateinit var idleLocationManager: LocationManager

    internal var activeCarSpinner: Spinner? = null
    internal var tvSpeed: TextView? = null
    internal var tvMaxSpeed: TextView? = null
    internal var tvAvgSpeed: TextView? = null
    internal var tvDistance: TextView? = null
    internal var tvCost: TextView? = null
    internal var tvCostTitleHud: TextView? = null
    internal var tvLiveGForceHud: TextView? = null
    internal var tvLegendMainHud: TextView? = null
    internal var btnOpenPlannerMain: Button? = null
    internal var tvPauseBanner: TextView? = null
    internal var etConsumption: EditText? = null
    internal var etFuelPrice: EditText? = null
    internal var btnPauseResume: Button? = null
    internal var btnStartStop: Button? = null
    internal var recentFilterSpinner: Spinner? = null
    internal var recentHistoryContainer: LinearLayout? = null

    internal var viewMapContainer: View? = null
    internal var viewGarageContainer: LinearLayout? = null
    internal var viewStagesContainer: View? = null
    internal var viewAchievementsContainer: LinearLayout? = null
    internal var viewProfileContainer: LinearLayout? = null
    internal var viewSettingsContainer: LinearLayout? = null
    internal var viewPlannerContainer: LinearLayout? = null
    internal var isSubscreenPlannerOpen = false
    internal var plannerMapTapMode = 0
    // Modo centrado de los mapas de Tramos y Planificador
    internal var stageMapFollow = false
    internal var plannerMapFollow = false
    internal var mapUserTouchMs = 0L
    // Selección múltiple en el historial (pulsación larga)
    internal var historySelectMode = false
    internal val historySelectedKeys = mutableSetOf<String>()
    internal var favoritesCache: List<Pair<String, GeoPoint>>? = null
    internal var plannerOriginPt: GeoPoint? = null
    internal var plannerDestPt: GeoPoint? = null
    internal val plannerCheckpoints = mutableListOf<GeoPoint>()
    internal var selectedSavedPlaceIdx = 0
    internal var plannerRoadPoints = listOf<GeoPoint>()
    internal var plannerAltitudes = listOf<Double>()
    internal var plannerDistKm = 0.0
    internal var plannerDurationSec = 0.0
    internal var plannerUrbanKm = 0.0
    internal var plannerSecKm = 0.0
    internal var plannerHwyKm = 0.0
    internal var plannerElevGainM = 0.0
    internal var plannerElevLossM = 0.0
    internal var plannerCoastSailKm = 0.0
    internal var plannerSavedFuelLiters = 0.0
    internal var plannerDownhillReductionZones = 0
    internal var plannerTrafficBrakes = 0
    internal var plannerTerrainBrakes = 0
    internal var plannerExpectedConsL100 = 6.8
    internal var plannerMarketFuelPrice = 1.589
    internal var plannerKnownMatchRatio = 0.0
    internal var plannerDetectedBrakes = 0
    internal var plannerDetectedAccels = 0
    internal var plannerBrakePenaltyL100 = 0.0
    internal var isCalculatingPlanner = false
    internal var activeGuideRoutePoints = listOf<GeoPoint>()
    internal var activeGuideCheckpoints = listOf<GeoPoint>()
    internal var bottomDockButtons = mutableListOf<LinearLayout>()

    internal var recentFilterCarId = -1L
    internal var selectedGarageCarId = -1L
    internal var selectedAchievementCarId = -1L
    internal var highlightedTripId = -1L
    internal var suppressConsumptionWatcher = false

    internal var selectedStageIdx = 0
    internal var selectedRivalRunIdx = 0
    internal var isPickingStagePoints = false
    internal var isFetchingRoadRoute = false
    internal var tempStageStartPt: GeoPoint? = null
    internal var tempStageEndPt: GeoPoint? = null
    internal var tempRoadPoints = listOf<GeoPoint>()
    internal var tempRoadDistKm = 0.0

    internal var isRecordingNewStage = false
    internal var isAttackingStage = false
    internal var stageRunStartMs = 0L
    internal var stageStartDistKm = 0.0
    internal var stageStartPointIdx = 0
    internal var stageMaxSpeedKmh = 0.0
    internal var stageMaxSpeedPt: GeoPoint? = null
    internal var stageMaxLatG = 0.0
    internal var stageMaxBrakeG = 0.0
    internal var stageMaxAccelG = 0.0
    internal var stageBest0to100 = 0.0
    internal var stageBest60to100 = 0.0
    internal var stageBest80to120 = 0.0
    internal val liveStageSamples = mutableListOf<JSONArray>()
    internal var tvDeltaBig: TextView? = null
    internal var tvStageLiveChrono: TextView? = null
    internal var tvStageDistToGoal: TextView? = null

    internal val stageTickHandler = Handler(Looper.getMainLooper())
    internal val stageTickRunnable = object : Runnable {
        override fun run() {
            if (isRecordingNewStage || isAttackingStage) {
                updateStageLiveTelemetry()
                stageTickHandler.postDelayed(this, 200)
            }
        }
    }

    internal var pendingPhotoCallback: ((String) -> Unit)? = null
    internal val REQ_PICK_PHOTO = 201
    internal val REQ_EXPORT_JSON = 202
    internal val REQ_IMPORT_JSON = 203

    internal val idleLocationListener = object : LocationListener {
        override fun onLocationChanged(loc: Location) {
            val pt = GeoPoint(loc.latitude, loc.longitude)
            currentUserGeoPoint = pt
            TrackService.currentGeoPoint = pt
            if (!hasCenteredInitially) {
                hasCenteredInitially = true
                mapView?.controller?.setZoom(16.5)
                mapView?.controller?.animateTo(pt)
            }
            applyMapFollow()
            mapView?.invalidate()
            stageMap?.invalidate()
            plannerMap?.invalidate()
        }
    }

    // Gesto/botón ATRÁS: subpantalla -> pantalla anterior; sección secundaria -> Ruta principal; principal -> salir
    internal val backCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            when {
                historySelectMode -> {
                    historySelectMode = false
                    historySelectedKeys.clear()
                    renderRecentHistory()
                    if (currentSection == 1) renderGarageSection()
                }
                isSubscreenPlannerOpen && plannerMapTapMode != 0 -> {
                    plannerMapTapMode = 0
                    renderPlannerSubscreen()
                }
                isSubscreenPlannerOpen -> {
                    closePlannerSubscreen()
                }
                isPickingStagePoints -> {
                    isPickingStagePoints = false
                    tempStageStartPt = null
                    tempStageEndPt = null
                    tempRoadPoints = emptyList()
                    Toast.makeText(this@MainActivity, tr("Marcado de tramo cancelado", "Stage marking cancelled"), Toast.LENGTH_SHORT).show()
                    renderStagesSection()
                }
                currentSection != 0 -> showSection(0)
                else -> {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, backCallback)
        Configuration.getInstance().userAgentValue = packageName
        idleLocationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        isEn = prefs.getInt("app_lang_idx", 0) == 1
        isDarkMap = prefs.getBoolean("map_dark_mode", true)
        isProUi = prefs.getBoolean("pro_ui_mode", true)
        isLandscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        plannerMarketFuelPrice = parseDoubleSafe(prefs.getString("last_market_price", "1.589") ?: "1.589").takeIf { it > 0.5 } ?: 1.589

        applyPerformanceMode()

        rootFrame = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor(if (isProUi) "#05070B" else "#070A12"))
        }
        setContentView(rootFrame)

        checkPermissions()
        rebuildEntireUI(currentSection)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        val newLand = newConfig.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        if (newLand != isLandscape) {
            isLandscape = newLand
            val wasPlannerOpen = isSubscreenPlannerOpen
            val savedCenter = mapView?.mapCenter?.let { GeoPoint(it.latitude, it.longitude) }
            val savedZoom = mapView?.zoomLevelDouble ?: 16.0
            rebuildEntireUI(currentSection)
            if (savedCenter != null) {
                mapView?.controller?.setZoom(savedZoom)
                mapView?.controller?.setCenter(savedCenter)
            }
            if (wasPlannerOpen) {
                openPlannerSubscreen()
            }
        }
    }

    /**
     * Rendimiento de pantalla (Ajustes): 0 = Normal (sin límite, tasa máxima),
     * 1 = Ahorro de batería (60 fps), 2 = Ultra ahorro (45 fps).
     * Android solo permite las tasas que soporta la pantalla: se pide la más cercana disponible.
     */
    internal fun applyPerformanceMode() {
        try {
            val mode = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).getInt("perf_mode", 0)
            @Suppress("DEPRECATION")
            val d = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else windowManager.defaultDisplay) ?: return
            val all = d.supportedModes
            val cur = d.mode
            // Solo modos con la misma resolución física (evita cambios de pantalla indeseados)
            val same = all.filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
                .ifEmpty { all.toList() }
            val lp = window.attributes
            when (mode) {
                1 -> same.minByOrNull { Math.abs(it.refreshRate - 60f) }?.let {
                    lp.preferredDisplayModeId = it.modeId
                    lp.preferredRefreshRate = 60f
                }
                2 -> same.minByOrNull { Math.abs(it.refreshRate - 45f) }?.let {
                    lp.preferredDisplayModeId = it.modeId
                    lp.preferredRefreshRate = 45f
                }
                else -> same.maxByOrNull { it.refreshRate }?.let {
                    lp.preferredDisplayModeId = it.modeId
                    lp.preferredRefreshRate = it.refreshRate
                }
            }
            window.attributes = lp
        } catch (_: Exception) {
        }
    }

    internal fun rebuildEntireUI(targetSection: Int = 0) {
        currentSection = targetSection
        isLandscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        rootFrame.setBackgroundColor(Color.parseColor(if (isProUi) "#05070B" else "#070A12"))
        mapView?.onPause()
        stageMap?.onPause()
        plannerMap?.onPause()
        rootFrame.removeAllViews()
        bottomDockButtons.clear()

        buildModernCockpitUI()

        showSection(currentSection)
        mapView?.onResume()
        stageMap?.onResume()
        plannerMap?.onResume()
        updateButtonState(TrackService.isTracking)
        updateLiveUI()
    }

    // =========================================================================================
    // 1. INTERFAZ COCKPIT HUD (SOPORTE VERTICAL + HORIZONTAL Y MODO CLÁSICO / PRO NEXT-GEN)
    // =========================================================================================

    internal fun buildModernCockpitUI() {
        val mainWrapper = LinearLayout(this).apply {
            orientation = if (isLandscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        val contentArea = FrameLayout(this).apply {
            layoutParams = if (isLandscape) {
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            } else {
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }
        }

        viewMapContainer = buildModernHudMapScreen()
        contentArea.addView(viewMapContainer)

        val padH = if (isLandscape) 24 else 32
        val padV = if (isLandscape) 18 else 36

        fun createScrollablePage(): Pair<ScrollView, LinearLayout> {
            val sv = ScrollView(this).apply {
                isFillViewport = true
                visibility = View.GONE
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
            val ll = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(padH, padV, padH, 36)
            }
            sv.addView(ll)
            contentArea.addView(sv)
            return sv to ll
        }

        viewGarageContainer = createScrollablePage().second

        val stagesScroll = ScrollView(this).apply {
            isFillViewport = true
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val stagesInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 18, 20, 32)
        }
        stagesScroll.addView(stagesInner)
        contentArea.addView(stagesScroll)
        viewStagesContainer = stagesInner

        viewAchievementsContainer = createScrollablePage().second
        viewProfileContainer = createScrollablePage().second
        viewSettingsContainer = createScrollablePage().second
        viewPlannerContainer = createScrollablePage().second

        val dockBgColor = if (isProUi) "#080C14" else "#0F172A"
        val dockStrokeColor = if (isProUi) "#1E293B" else "#26334D"

        val dockBar = LinearLayout(this).apply {
            orientation = if (isLandscape) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = roundedBox(dockBgColor, 0f, dockStrokeColor, 2)
            if (isLandscape) {
                setPadding(10, 12, 10, 12)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
            } else {
                setPadding(12, 16, 12, 20)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
        }

        val tabs = listOf(
            "📍" to tr("Ruta", "Route"),
            "🚗" to tr("Garaje", "Garage"),
            "🏁" to tr("Tramos", "Stages"),
            "🏆" to tr("Logros", "Trophies"),
            "👤" to tr("Perfil", "Profile"),
            "⚙️" to tr("Ajustes", "Settings")
        )

        tabs.forEachIndexed { index, pair ->
            val tabBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                if (isLandscape) {
                    setPadding(14, 8, 14, 8)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                        setMargins(0, 3, 0, 3)
                    }
                } else {
                    setPadding(8, 12, 8, 12)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        setMargins(4, 0, 4, 0)
                    }
                }
                val iconTv = TextView(this@MainActivity).apply {
                    text = pair.first
                    textSize = if (isLandscape) 18f else 20f
                    gravity = Gravity.CENTER
                }
                val labelTv = TextView(this@MainActivity).apply {
                    text = pair.second
                    textSize = if (isLandscape) 10f else 11.5f
                    gravity = Gravity.CENTER
                    setTypeface(null, Typeface.BOLD)
                    setPadding(0, 2, 0, 0)
                }
                addView(iconTv)
                addView(labelTv)
                setOnClickListener { showSection(index) }
            }
            bottomDockButtons.add(tabBox)
            dockBar.addView(tabBox)
        }

        if (isLandscape) {
            mainWrapper.addView(dockBar)
            mainWrapper.addView(contentArea)
        } else {
            mainWrapper.addView(contentArea)
            mainWrapper.addView(dockBar)
        }
        rootFrame.addView(mainWrapper)
    }

    internal fun buildModernHudMapScreen(): View {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        etConsumption = EditText(this).apply { setText(prefs.getString("last_cons", "6.8") ?: "6.8") }
        etFuelPrice = EditText(this).apply { setText(prefs.getString("last_price", "1.55") ?: "1.55") }

        val mView = MapView(this).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(16.0)
            controller.setCenter(currentUserGeoPoint ?: GeoPoint(40.4168, -3.7038))
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        lockMapTouchScroll(mView)
        mView.overlays.add(createRouteAndMarkersOverlay(
            isMainMap = true,
            getPoints = { if (TrackService.isTracking) TrackService.routePoints else savedRoutePoints },
            getSpeeds = { if (TrackService.isTracking) TrackService.routeSpeeds else savedRouteSpeeds },
            isHeatmap = { mainMapHeatmapMode },
            isBikeMode = { if (TrackService.isTracking) isActiveVehicleBike() else savedRouteIsBike },
            getMaxPt = { if (TrackService.isTracking) TrackService.maxSpeedPoint else savedRouteMaxPoint },
            getMaxSpd = { if (TrackService.isTracking) TrackService.maxSpeedKmh else savedRouteMaxSpeedVal },
            getGuidePoints = { activeGuideRoutePoints },
            getCheckpoints = { activeGuideCheckpoints }
        ))
        mapView = mView
        applyMapDarkMode(mView)

        val panelBg = if (isProUi) "#EB090D16" else "#F20F172A"
        val panelStroke = if (isProUi) "#00E5FF" else "#38BDF8"
        val accentHex = if (isProUi) "#00E5FF" else "#38BDF8"
        val cardRadius = if (isProUi) 32f else 36f

        val carRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBox(if (isProUi) "#111827" else "#161F30", 22f, if (isProUi) "#1F2937" else "#26334D")
            setPadding(16, 10, 14, 10)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = 12
            }
        }
        activeCarSpinner = Spinner(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnQuickAddCar = modernButton(tr("+ Vehículo", "+ Vehicle"), accentHex, "#05070B") {
            showAddCarDialog()
        }.apply {
            textSize = 12f
            setPadding(18, 10, 18, 10)
        }
        carRow.addView(activeCarSpinner)
        carRow.addView(btnQuickAddCar)

        val legendBanner = label(getHeatmapLegendText(isActiveVehicleBike()), 11.5f, "#F8FAFC", true).apply {
            gravity = Gravity.CENTER
            background = roundedBox("#E6090D16", 20f, "#F59E0B")
            setPadding(16, 10, 16, 10)
            visibility = if (mainMapHeatmapMode) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8 }
        }
        tvLegendMainHud = legendBanner

        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val btnHeatQuick = Button(this).apply {
            text = if (mainMapHeatmapMode) tr("🔥 Calor ON", "🔥 Heat ON") else tr("🌈 Calor", "🌈 Heat")
            textSize = 11.5f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(if (mainMapHeatmapMode) "#0B0F19" else "#F8FAFC"))
            background = roundedBox(if (mainMapHeatmapMode) "#F59E0B" else "#151C2C", 20f, "#26334D")
            setPadding(8, 14, 8, 14)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 6 }
            setOnClickListener {
                mainMapHeatmapMode = !mainMapHeatmapMode
                text = if (mainMapHeatmapMode) tr("🔥 Calor ON", "🔥 Heat ON") else tr("🌈 Calor", "🌈 Heat")
                setTextColor(Color.parseColor(if (mainMapHeatmapMode) "#0B0F19" else "#F8FAFC"))
                background = roundedBox(if (mainMapHeatmapMode) "#F59E0B" else "#151C2C", 20f, "#26334D")
                legendBanner.text = getHeatmapLegendText(isActiveVehicleBike())
                legendBanner.visibility = if (mainMapHeatmapMode) View.VISIBLE else View.GONE
                mapView?.invalidate()
            }
        }

        val btnCenterQuick = Button(this).apply {
            text = tr("🎯 Centrar", "🎯 Center")
            textSize = 11.5f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(accentHex))
            background = roundedBox("#151C2C", 20f, accentHex)
            setPadding(8, 14, 8, 14)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 6 }
            setOnClickListener {
                val loc = currentUserGeoPoint ?: TrackService.currentGeoPoint
                if (loc != null) {
                    mapView?.controller?.setZoom(16.5)
                    mapView?.controller?.animateTo(loc)
                } else {
                    startIdleLocationUpdates()
                    Toast.makeText(this@MainActivity, tr("Buscando GPS...", "Searching GPS..."), Toast.LENGTH_SHORT).show()
                }
            }
        }

        val btnHistoryDrawer = Button(this).apply {
            text = tr("📂 Historial", "📂 History")
            textSize = 11.5f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#F8FAFC"))
            background = roundedBox("#151C2C", 20f, "#26334D")
            setPadding(8, 14, 8, 14)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 6 }
            setOnClickListener { showRecentTripsBottomSheet() }
        }

        val btnOpenPlanner = Button(this@MainActivity).apply {
            text = if (activeGuideRoutePoints.isNotEmpty()) tr("🧭 Guía ON", "🧭 Guide ON") else tr("🧭 Ruta A→B", "🧭 Planner")
            textSize = 11.5f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(if (activeGuideRoutePoints.isNotEmpty()) "#0B0F19" else accentHex))
            background = roundedBox(if (activeGuideRoutePoints.isNotEmpty()) "#FBBF24" else "#151C2C", 20f, accentHex)
            setPadding(8, 14, 8, 14)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { openPlannerSubscreen() }
        }
        btnOpenPlannerMain = btnOpenPlanner

        actionsRow.addView(btnHeatQuick)
        actionsRow.addView(btnCenterQuick)
        actionsRow.addView(btnHistoryDrawer)
        actionsRow.addView(btnOpenPlanner)

        tvPauseBanner = label("", 12.5f, "#0B0F19", true).apply {
            background = roundedBox("#F59E0B", 20f)
            gravity = Gravity.CENTER
            setPadding(16, 12, 16, 12)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8 }
        }

        tvMaxSpeed = label("0 km/h", if (isProUi) 19f else 18f, "#F43F5E", true).apply {
            if (isProUi) typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        tvAvgSpeed = label("0 km/h", if (isProUi) 18f else 17f, "#F8FAFC", true).apply {
            if (isProUi) typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        tvSpeed = label("0", if (isLandscape) 40f else (if (isProUi) 48f else 44f), accentHex, true).apply {
            gravity = Gravity.CENTER
            if (isProUi) typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        tvDistance = label("0.00 km", if (isProUi) 16.5f else 16f, "#F8FAFC", true).apply {
            if (isProUi) typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        tvCostTitleHud = label(tr("COSTE ⛽", "COST ⛽"), 10f, "#10B981", true)
        tvCost = label("0.00 €", if (isProUi) 18f else 17f, "#10B981", true).apply {
            if (isProUi) typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        tvLiveGForceHud = label("🌀 PEAK: 0.00 G   •   ↔ 0.00 G   •   🛑 0.00 G", 11f, "#FBBF24", true).apply {
            gravity = Gravity.CENTER
            background = roundedBox("#0D1322", 16f, "#1E293B", 1)
            setPadding(14, 8, 14, 8)
            visibility = if (isProUi) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
        }

        btnPauseResume = modernButton("⏸ Pausa", "#F59E0B", "#0B0F19") {
            TrackService.toggleManualPause()
            updateLiveUI()
        }.apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = 10 }
        }
        btnStartStop = modernButton(tr("▶ INICIAR RUTA", "▶ START ROUTE"), "#10B981", "#05070B") { toggleTracking() }.apply {
            textSize = 15f
            setPadding(0, if (isLandscape) 18 else 22, 0, if (isLandscape) 18 else 22)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        if (isLandscape) {
            val splitRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
            val leftMapFrame = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.25f)
            }
            leftMapFrame.addView(mView)

            val mapOverlayTop = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP).apply {
                    setMargins(16, 16, 16, 0)
                }
            }
            mapOverlayTop.addView(legendBanner)
            mapOverlayTop.addView(tvPauseBanner)
            leftMapFrame.addView(mapOverlayTop)

            val rightScroll = ScrollView(this).apply {
                isFillViewport = true
                background = roundedBox(if (isProUi) "#070B12" else "#0B0F19", 0f, "#1E293B", 2)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            }
            val rightCockpit = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(20, 16, 20, 16)
            }

            rightCockpit.addView(carRow)
            rightCockpit.addView(actionsRow.apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
            })

            val centerCluster = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = roundedBox(if (isProUi) "#0D1322" else "#161F30", 28f, panelStroke, 2)
                setPadding(20, 14, 20, 14)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
            }

            val spdBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            spdBox.addView(tvSpeed)
            spdBox.addView(label("KM/H", 10f, "#94A3B8", true).apply { gravity = Gravity.CENTER })

            val sideMetrics = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f).apply { leftMargin = 14 }
            }
            sideMetrics.addView(label(tr("PUNTA", "PEAK"), 9.5f, "#94A3B8", true))
            sideMetrics.addView(tvMaxSpeed.apply { setPadding(0, 0, 0, 6) })
            sideMetrics.addView(label(tr("MEDIA", "AVG"), 9.5f, "#94A3B8", true))
            sideMetrics.addView(tvAvgSpeed)

            centerCluster.addView(spdBox)
            centerCluster.addView(sideMetrics)
            rightCockpit.addView(centerCluster)

            val distCostRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = roundedBox("#111827", 22f, "#1E293B")
                setPadding(18, 12, 18, 12)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
                setOnClickListener { if (!isActiveVehicleBike()) showQuickFuelAdjustDialog() }
            }
            val dCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            dCol.addView(label(tr("DISTANCIA", "DISTANCE"), 9.5f, "#94A3B8", true))
            dCol.addView(tvDistance)

            val cCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.END
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            cCol.addView(tvCostTitleHud)
            cCol.addView(tvCost)

            distCostRow.addView(dCol)
            distCostRow.addView(cCol)
            rightCockpit.addView(distCostRow)
            rightCockpit.addView(tvLiveGForceHud)

            val actionBtns = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            actionBtns.addView(btnPauseResume)
            actionBtns.addView(btnStartStop)
            rightCockpit.addView(actionBtns)

            rightScroll.addView(rightCockpit)
            splitRow.addView(leftMapFrame)
            splitRow.addView(rightScroll)
            return splitRow
        }

        val frame = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        frame.addView(mView)

        val topStack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP).apply {
                setMargins(22, 22, 22, 0)
            }
        }
        val topPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox(panelBg, cardRadius, panelStroke, 2)
            setPadding(22, 18, 22, 18)
        }
        topPanel.addView(carRow)
        topPanel.addView(actionsRow)
        topStack.addView(topPanel)
        topStack.addView(legendBanner)
        topStack.addView(tvPauseBanner)
        frame.addView(topStack)

        val bottomHud = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox(if (isProUi) "#EB070A12" else "#F20B0F19", 38f, panelStroke, 2)
            setPadding(26, 20, 26, 22)
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
                setMargins(22, 0, 22, 22)
            }
        }

        val telemetryGrid = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
        }

        val leftCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        leftCol.addView(label(tr("PUNTA", "PEAK"), 10f, "#94A3B8", true))
        tvMaxSpeed?.setPadding(0, 2, 0, 10)
        leftCol.addView(tvMaxSpeed)
        leftCol.addView(label(tr("MEDIA", "AVG"), 10f, "#94A3B8", true))
        leftCol.addView(tvAvgSpeed)

        val centerGauge = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundedBox(if (isProUi) "#0D1322" else "#161F30", 36f, panelStroke, 3)
            setPadding(30, 16, 30, 16)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(14, 0, 14, 0)
            }
        }
        centerGauge.addView(tvSpeed)
        centerGauge.addView(label("KM/H", 10f, "#94A3B8", true).apply { gravity = Gravity.CENTER })

        val rightCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                if (!isActiveVehicleBike()) showQuickFuelAdjustDialog()
            }
        }
        rightCol.addView(label(tr("DISTANCIA", "DISTANCE"), 10f, "#94A3B8", true))
        tvDistance?.setPadding(0, 2, 0, 10)
        rightCol.addView(tvDistance)
        rightCol.addView(tvCostTitleHud)
        rightCol.addView(tvCost)

        telemetryGrid.addView(leftCol)
        telemetryGrid.addView(centerGauge)
        telemetryGrid.addView(rightCol)
        bottomHud.addView(telemetryGrid)
        bottomHud.addView(tvLiveGForceHud)

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        actionRow.addView(btnPauseResume)
        actionRow.addView(btnStartStop)
        bottomHud.addView(actionRow)

        frame.addView(bottomHud)
        return frame
    }

    internal fun showSection(pos: Int) {
        historySelectMode = false
        historySelectedKeys.clear()
        currentSection = pos
        isSubscreenPlannerOpen = false
        plannerMapTapMode = 0
        (viewPlannerContainer?.parent as? View)?.visibility = View.GONE
        viewPlannerContainer?.visibility = View.GONE
        viewMapContainer?.visibility = if (pos == 0) View.VISIBLE else View.GONE
        (viewGarageContainer?.parent as? View)?.visibility = if (pos == 1) View.VISIBLE else View.GONE
        (viewStagesContainer?.parent as? View)?.visibility = if (pos == 2) View.VISIBLE else View.GONE
        (viewAchievementsContainer?.parent as? View)?.visibility = if (pos == 3) View.VISIBLE else View.GONE
        (viewProfileContainer?.parent as? View)?.visibility = if (pos == 4) View.VISIBLE else View.GONE
        (viewSettingsContainer?.parent as? View)?.visibility = if (pos == 5) View.VISIBLE else View.GONE

        bottomDockButtons.forEachIndexed { idx, box ->
            val active = (idx == pos)
            val labelTv = box.getChildAt(1) as? TextView
            labelTv?.setTextColor(Color.parseColor(if (active) "#38BDF8" else "#94A3B8"))
            box.background = if (active) roundedBox("#161F30", 24f, "#38BDF8", 3) else null
        }

        btnOpenPlannerMain?.apply {
            val hasGuide = activeGuideRoutePoints.size >= 2
            text = if (hasGuide) tr("🧭 Guía ON", "🧭 Guide ON") else tr("🧭 Planificador", "🧭 Planner")
            setTextColor(Color.parseColor(if (hasGuide) "#0B0F19" else "#38BDF8"))
            background = roundedBox(if (hasGuide) "#FBBF24" else "#1E293B", 24f, "#38BDF8")
        }

        when (pos) {
            0 -> { refreshActiveCarSpinner(); refreshRecentFilterSpinner(); renderRecentHistory(); updateLiveUI() }
            1 -> renderGarageSection()
            2 -> renderStagesSection()
            3 -> renderAchievementsSection()
            4 -> renderProfileSection()
            5 -> renderSettingsSection()
        }
    }


    internal fun refreshActiveCarSpinner() {
        val sp = activeCarSpinner ?: return
        val cars = getCarsArray()
        val names = mutableListOf<String>()
        val ids = mutableListOf<Long>()
        val consumptions = mutableListOf<Double>()

        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            ids.add(c.getLong("id"))
            val isBike = c.optString("type", "car") == "bike"
            val est = if (isBike) 0.0 else c.optDouble("estConsumption", 6.8)
            consumptions.add(est)
            val icon = if (isBike) "🚵" else "🚘"
            val suffix = if (isBike) tr("Bici/VMP", "Bike/Scooter") else "${String.format("%.1f", est)}L"
            names.add("$icon ${c.optString("brand")} ${c.optString("model")} ($suffix)")
        }
        if (names.isEmpty()) {
            names.add(tr("➕ Añadir vehículo", "➕ Add vehicle"))
            ids.add(-1L)
            consumptions.add(6.8)
        }
        sp.adapter = createModernSpinnerAdapter(names)
        sp.setSelection(ids.indexOf(getActiveCarId()).coerceAtLeast(0))
        sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (ids[pos] != -1L) {
                    setActiveCarId(ids[pos])
                    suppressConsumptionWatcher = true
                    etConsumption?.setText(String.format(Locale.US, "%.1f", consumptions[pos]))
                    suppressConsumptionWatcher = false
                    getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putString("last_cons", etConsumption?.text.toString()).apply()
                    tvLegendMainHud?.text = getHeatmapLegendText(isActiveVehicleBike())
                    updateLiveUI()
                    mapView?.invalidate()
                }
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }

    internal fun refreshRecentFilterSpinner() {
        val sp = recentFilterSpinner ?: return
        val cars = getCarsArray()
        val labels = mutableListOf(tr("Todos", "All"))
        val ids = mutableListOf(-1L)
        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            ids.add(c.getLong("id"))
            val icon = if (c.optString("type", "car") == "bike") "🚵" else "🚗"
            labels.add("$icon ${c.optString("brand")} ${c.optString("model")}")
        }
        sp.adapter = createModernSpinnerAdapter(labels)
        sp.setSelection(ids.indexOf(recentFilterCarId).coerceAtLeast(0))
        sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                recentFilterCarId = ids[pos]
                renderRecentHistory()
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }


    // ==================== RUTA NORMAL E HISTORIAL ====================

    internal fun toggleTracking() {
        if (!TrackService.isTracking) {
            if (!hasLocationPermission()) { checkPermissions(); return }
            if (getCarsArray().length() == 0) {
                Toast.makeText(this, tr("Añade tu vehículo primero", "Add your vehicle first"), Toast.LENGTH_LONG).show()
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
                    .setTitle(tr("🏆 ¡LOGRO DESBLOQUEADO!", "🏆 TROPHY UNLOCKED!"))
                    .setMessage(unlocked.joinToString("\n") { "• 🏆 $it" })
                    .setPositiveButton("OK", null)
                    .show()
            }
        }
    }

    internal fun updateButtonState(tracking: Boolean) {
        if (tracking) {
            btnStartStop?.text = tr("⏹ FINALIZAR RUTA", "⏹ STOP ROUTE")
            btnStartStop?.background = roundedBox("#F43F5E", 24f)
            btnStartStop?.setTextColor(Color.WHITE)
            btnPauseResume?.visibility = View.VISIBLE
        } else {
            btnStartStop?.text = tr("▶ INICIAR RUTA", "▶ START ROUTE")
            btnStartStop?.background = roundedBox("#10B981", 24f)
            btnStartStop?.setTextColor(Color.parseColor("#0B0F19"))
            btnPauseResume?.visibility = View.GONE
            tvPauseBanner?.visibility = View.GONE
        }
    }

    internal fun updateLiveUI() {
        val dist = TrackService.distanceKm
        val sec = TrackService.activeDurationSec
        val avg = if (sec > 5) (dist / (sec / 3600.0)) else 0.0
        val bike = isActiveVehicleBike()
        val cons = if (bike) 0.0 else parseDoubleSafe(etConsumption?.text?.toString() ?: "6.8")
        val price = if (bike) 0.0 else parseDoubleSafe(etFuelPrice?.text?.toString() ?: "1.55")
        val lit = (dist / 100.0) * cons

        tvSpeed?.text = String.format("%.0f", TrackService.currentSpeedKmh)
        tvMaxSpeed?.text = "${String.format("%.0f", TrackService.maxSpeedKmh)} km/h"
        tvAvgSpeed?.text = "${String.format("%.1f", avg)} km/h"
        tvDistance?.text = "${String.format("%.2f", dist)} km (${String.format("%02d:%02d", sec / 60, sec % 60)})"
        val pkG = maxOf(TrackService.maxLatG, TrackService.maxBrakeG, TrackService.maxAccelG)
        tvLiveGForceHud?.text = "🌀 PEAK: ${String.format(Locale.US, "%.2f", pkG)}G   •   ↔ ${String.format(Locale.US, "%.2f", TrackService.maxLatG)}G   •   🛑 ${String.format(Locale.US, "%.2f", TrackService.maxBrakeG)}G   •   🚀 ${String.format(Locale.US, "%.2f", TrackService.maxAccelG)}G" 

        if (bike) {
            tvCostTitleHud?.visibility = View.GONE
            tvCost?.visibility = View.GONE
        } else {
            tvCostTitleHud?.visibility = View.VISIBLE
            tvCost?.visibility = View.VISIBLE
            tvCost?.text = "${String.format("%.2f", lit * price)} € (${String.format("%.1f", lit)}L)"
        }

        if (TrackService.isTracking) {
            btnPauseResume?.visibility = View.VISIBLE
            if (TrackService.isPaused) {
                btnPauseResume?.text = tr("▶ Reanudar", "▶ Resume")
                btnPauseResume?.background = roundedBox("#10B981", 24f)
                tvPauseBanner?.visibility = View.VISIBLE
                tvPauseBanner?.text = if (TrackService.isAutoPaused) {
                    tr("⏸ AUTO-PAUSA (+3m). Reanuda en ${TrackService.movingResumeSec}/10s", "⏸ AUTO-PAUSE. Resumes in ${TrackService.movingResumeSec}/10s")
                } else {
                    tr("⏸ PAUSA (${TrackService.movingResumeSec}/10s)", "⏸ PAUSED (${TrackService.movingResumeSec}/10s)")
                }
            } else {
                btnPauseResume?.text = tr("⏸ Pausa", "⏸ Pause")
                btnPauseResume?.background = roundedBox("#F59E0B", 24f)
                tvPauseBanner?.visibility = View.GONE
            }
        }

        TrackService.currentGeoPoint?.let {
            currentUserGeoPoint = it
        }
        if (TrackService.isTracking && TrackService.routePoints.isNotEmpty()) {
            mapView?.controller?.setCenter(TrackService.routePoints.last())
        }
        mapView?.invalidate()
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
                            cropped.compress(Bitmap.CompressFormat.JPEG, 82, out)
                            val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                            pendingPhotoCallback?.invoke(b64)
                        }
                    }
                } catch (_: Exception) {}
            }
            REQ_EXPORT_JSON -> {
                try {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(buildBackupJsonString().toByteArray(Charsets.UTF_8))
                    }
                    Toast.makeText(this, tr("✅ Exportado", "✅ Exported"), Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {}
            }
            REQ_IMPORT_JSON -> {
                try {
                    contentResolver.openInputStream(uri)?.use { inp ->
                        restoreFromBackupJsonString(inp.bufferedReader(Charsets.UTF_8).readText())
                    }
                } catch (_: Exception) {}
            }
        }
    }


    @SuppressLint("MissingPermission")
    internal fun startIdleLocationUpdates() {
        if (!hasLocationPermission()) return
        try {
            val g = idleLocationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            val n = idleLocationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            val best = if (g != null && n != null) (if (g.time >= n.time) g else n) else (g ?: n)
            best?.let {
                val pt = GeoPoint(it.latitude, it.longitude)
                currentUserGeoPoint = pt
                if (!hasCenteredInitially) { hasCenteredInitially = true; mapView?.controller?.setZoom(16.0); mapView?.controller?.setCenter(pt) }
                mapView?.invalidate()
            }
            if (idleLocationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                idleLocationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1f, idleLocationListener, Looper.getMainLooper())
            }
            if (idleLocationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                idleLocationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2000L, 5f, idleLocationListener, Looper.getMainLooper())
            }
        } catch (_: Exception) {}
    }

    internal fun hasLocationPermission(): Boolean = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    internal fun checkPermissions() {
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
        applyPerformanceMode()
        backCallback.isEnabled = true
        mapView?.onResume()
        stageMap?.onResume()
        plannerMap?.onResume()
        startIdleLocationUpdates()
        updateButtonState(TrackService.isTracking)
        updateLiveUI()
        TrackService.onUpdate = { runOnUiThread { updateLiveUI(); applyMapFollow() } }
    }

    override fun onPause() {
        super.onPause()
        mapView?.onPause()
        stageMap?.onPause()
        plannerMap?.onPause()
        idleLocationManager.removeUpdates(idleLocationListener)
        TrackService.onUpdate = null
    }
}

// =========================================================================================
// 3. MOTOR DE ANDROID AUTO (CONSOLA DEL COCHE EN TIEMPO REAL)
// =========================================================================================

class RutaCostCarService : CarAppService() {
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
    override fun onCreateSession(): Session = RutaCostCarSession()
}

class RutaCostCarSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen = RutaCostAutoScreen(carContext)
}

class RutaCostAutoScreen(carContext: CarContext) : Screen(carContext) {

    internal val handler = Handler(Looper.getMainLooper())
    internal val refreshTick = object : Runnable {
        override fun run() {
            invalidate()
            handler.postDelayed(this, 1000)
        }
    }

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                handler.post(refreshTick)
            }
            override fun onStop(owner: LifecycleOwner) {
                handler.removeCallbacks(refreshTick)
            }
        })
    }

    override fun onGetTemplate(): Template {
        val prefs = carContext.getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        val cars = JSONArray(prefs.getString("cars_json", "[]"))
        val activeId = prefs.getLong("active_car_id", -1L)
        var carName = "RutaCost"
        var isBike = false
        var estCons = 6.8

        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            if (c.getLong("id") == activeId) {
                carName = "${c.optString("brand")} ${c.optString("model")}"
                isBike = c.optString("type", "car") == "bike"
                estCons = c.optDouble("estConsumption", 6.8)
                break
            }
        }

        val spd = TrackService.currentSpeedKmh
        val maxSpd = TrackService.maxSpeedKmh
        val dist = TrackService.distanceKm
        val sec = TrackService.activeDurationSec
        val avg = if (sec > 5) (dist / (sec / 3600.0)) else 0.0
        val cons = prefs.getString("last_cons", estCons.toString())?.replace(',', '.')?.toDoubleOrNull() ?: estCons
        val price = prefs.getString("last_price", "1.55")?.replace(',', '.')?.toDoubleOrNull() ?: 1.55
        val lit = (dist / 100.0) * cons
        val cost = lit * price

        val paneBuilder = Pane.Builder()

        val statusStr = when {
            !TrackService.isTracking -> "En espera (Pulsa Iniciar)"
            TrackService.isPaused -> "⏸ EN PAUSA"
            MainActivity.liveStageDeltaText.isNotEmpty() -> "🏁 ${MainActivity.liveStageDeltaText}"
            else -> "🟢 Grabando telemetría"
        }

        paneBuilder.addRow(
            Row.Builder()
                .setTitle("⚡ ${String.format("%.0f", spd)} km/h   |   📍 Punta: ${String.format("%.0f", maxSpd)} km/h")
                .addText("$carName  •  $statusStr")
                .build()
        )

        val secondLine = if (isBike) {
            "📏 ${String.format("%.2f", dist)} km   |   ⏱️ ${String.format("%02d:%02d", sec / 60, sec % 60)}"
        } else {
            "⛽ ${String.format("%.2f", lit)} L (${String.format("%.2f", cost)} €)   |   ⏱️ ${String.format("%02d:%02d", sec / 60, sec % 60)}"
        }

        paneBuilder.addRow(
            Row.Builder()
                .setTitle("📏 ${String.format("%.2f", dist)} km   |   Media: ${String.format("%.1f", avg)} km/h")
                .addText(secondLine)
                .build()
        )

        paneBuilder.addAction(
            Action.Builder()
                .setTitle(if (TrackService.isTracking) "⏹ Finalizar" else "▶ Iniciar Ruta")
                .setOnClickListener {
                    val svc = Intent(carContext, TrackService::class.java)
                    if (!TrackService.isTracking) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) carContext.startForegroundService(svc)
                        else carContext.startService(svc)
                    } else {
                        carContext.stopService(svc)
                    }
                    invalidate()
                }
                .build()
        )

        if (TrackService.isTracking) {
            paneBuilder.addAction(
                Action.Builder()
                    .setTitle(if (TrackService.isPaused) "▶ Reanudar" else "⏸ Pausar")
                    .setOnClickListener {
                        TrackService.toggleManualPause()
                        invalidate()
                    }
                    .build()
            )
        }

        return PaneTemplate.Builder(paneBuilder.build())
            .setTitle("🚘 RutaCost Auto — @Alheoc")
            .setHeaderAction(Action.APP_ICON)
            .build()
    }
}