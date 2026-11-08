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
    internal var tvLegendMainHud: TextView? = null
    internal var btnOpenPlannerMain: Button? = null
    internal var tvPauseBanner: TextView? = null
    internal var etConsumption: EditText? = null
    internal var etFuelPrice: EditText? = null
    internal var tvElapsed: TextView? = null
    internal var tvLiters: TextView? = null
    internal var tvLitersTitleHud: TextView? = null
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
    // Supervisión de la guía: llegada a B y recálculo por desvío
    internal var guideNearestIdx = 0
    internal var guideOffSinceMs = 0L
    internal var guideRecalcBusy = false
    internal var guideLastRecalcMs = 0L
    internal var guideArriveSinceMs = 0L
    internal var guideLenRef: List<GeoPoint>? = null
    internal var guideLenKm = 0.0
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
        Skin.premium = prefs.getInt("ui_skin", 0) == 1
        plannerMarketFuelPrice = parseDoubleSafe(prefs.getString("last_market_price", "1.589") ?: "1.589").takeIf { it > 0.5 } ?: 1.589

        applyPerformanceMode()

        rootFrame = FrameLayout(this).apply {
            setBackgroundColor(pc("#070A12"))
        }
        setContentView(rootFrame)

        checkPermissions()
        rebuildEntireUI(currentSection)
        handleIncomingIntent(intent)
    }

    // Destino compartido desde Google Maps con la app ya abierta
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    // Girar el móvil: se reconstruye la interfaz con el diseño vertical u horizontal
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        rebuildEntireUI(currentSection)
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
    // 1. INTERFAZ COCKPIT HUD 2026
    // =========================================================================================

    internal fun buildModernCockpitUI() {
        val mainWrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        val contentArea = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        viewMapContainer = buildModernHudMapScreen()
        contentArea.addView(viewMapContainer)

        fun createScrollablePage(): Pair<ScrollView, LinearLayout> {
            val sv = SwipeScrollView(this).apply {
                isFillViewport = true
                visibility = View.GONE
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
            val ll = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(pageHPad(32), 36, pageHPad(32), 48)
            }
            sv.addView(ll)
            contentArea.addView(sv)
            return sv to ll
        }

        viewGarageContainer = createScrollablePage().second
        (viewGarageContainer?.parent as? SwipeScrollView)?.onSwipe = { dir -> swipeGarageVehicle(dir) }

        val stagesScroll = ScrollView(this).apply {
            isFillViewport = true
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val stagesInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pageHPad(24), 24, pageHPad(24), 44)
        }
        stagesScroll.addView(stagesInner)
        contentArea.addView(stagesScroll)
        viewStagesContainer = stagesInner

        viewAchievementsContainer = createScrollablePage().second
        viewProfileContainer = createScrollablePage().second
        viewSettingsContainer = createScrollablePage().second
        viewPlannerContainer = createScrollablePage().second

        mainWrapper.addView(contentArea)

        val land = isLandscape()
        val dockBar = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            if (land) {
                // Horizontal: carril de navegación a la izquierda
                orientation = LinearLayout.VERTICAL
                background = if (Skin.premium) roundedBox("#101319", 0f, "#262C38") else roundedBox("#0F172A", 0f, "#26334D", 3)
                setPadding(8, 14, 8, 14)
                layoutParams = LinearLayout.LayoutParams(176, ViewGroup.LayoutParams.MATCH_PARENT)
            } else if (Skin.premium) {
                // Premium vertical: barra flotante redondeada
                orientation = LinearLayout.HORIZONTAL
                background = roundedBox("#101319", 44f, "#262C38")
                setPadding(12, 14, 12, 14)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(22, 6, 22, 22) }
            } else {
                orientation = LinearLayout.HORIZONTAL
                background = roundedBox("#0F172A", 0f, "#26334D", 3)
                setPadding(14, 22, 14, 26)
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
                setPadding(10, 18, 10, 18)
                layoutParams = if (land) {
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { setMargins(0, 4, 0, 4) }
                } else {
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(6, 0, 6, 0) }
                }
                val iconTv = TextView(this@MainActivity).apply {
                    text = pair.first
                    textSize = 22f
                    gravity = Gravity.CENTER
                }
                val labelTv = TextView(this@MainActivity).apply {
                    text = pair.second
                    textSize = 13f
                    gravity = Gravity.CENTER
                    setTypeface(null, Typeface.BOLD)
                    setPadding(0, 4, 0, 0)
                }
                addView(iconTv)
                addView(labelTv)
                setOnClickListener { showSection(index) }
            }
            bottomDockButtons.add(tabBox)
            dockBar.addView(tabBox)
        }

        if (land) {
            mainWrapper.orientation = LinearLayout.HORIZONTAL
            mainWrapper.removeAllViews()
            contentArea.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            mainWrapper.addView(dockBar)
            mainWrapper.addView(contentArea)
        } else {
            mainWrapper.addView(dockBar)
        }
        rootFrame.addView(mainWrapper)
    }

    internal fun buildModernHudMapScreen(): View {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        val frame = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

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
        frame.addView(mView)

        val topStack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP).apply {
                setMargins(24, 24, 24, 0)
            }
        }

        val topPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = if (Skin.premium) roundedBox("#E6000000", 46f) else roundedBox("#F20F172A", 36f, "#38BDF8", 2)
            setPadding(24, 20, 24, 20)
        }

        val carRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = if (Skin.premium) null else roundedBox("#161F30", 24f, "#26334D")
            setPadding(20, 12, 16, 12)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = 16
            }
        }
        activeCarSpinner = Spinner(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnQuickAddCar = modernButton(tr("+ Vehículo", "+ Vehicle"), "#38BDF8", "#0B0F19") {
            showAddCarDialog()
        }.apply {
            textSize = 13f
            setPadding(22, 12, 22, 12)
        }
        if (Skin.premium) premiumCircle(btnQuickAddCar, "＋", true)
        carRow.addView(activeCarSpinner)
        carRow.addView(btnQuickAddCar)
        topPanel.addView(carRow)

        val legendBanner = label(getHeatmapLegendText(isActiveVehicleBike()), 12f, "#F8FAFC", true).apply {
            gravity = Gravity.CENTER
            background = roundedBox("#E60F172A", 22f, "#F59E0B")
            setPadding(18, 12, 18, 12)
            visibility = if (mainMapHeatmapMode) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10 }
        }
        tvLegendMainHud = legendBanner

        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val btnHeatQuick = Button(this).apply {
            text = if (mainMapHeatmapMode) tr("🔥 Calor ON", "🔥 Heat ON") else tr("🌈 Calor", "🌈 Heat")
            textSize = 12f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(pc(if (mainMapHeatmapMode) "#0B0F19" else "#F8FAFC"))
            background = roundedBox(if (mainMapHeatmapMode) "#F59E0B" else "#1E293B", 24f, "#334155")
            setPadding(10, 18, 10, 18)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 8 }
            setOnClickListener {
                mainMapHeatmapMode = !mainMapHeatmapMode
                text = if (mainMapHeatmapMode) tr("🔥 Calor ON", "🔥 Heat ON") else tr("🌈 Calor", "🌈 Heat")
                setTextColor(pc(if (mainMapHeatmapMode) "#0B0F19" else "#F8FAFC"))
                background = roundedBox(if (mainMapHeatmapMode) "#F59E0B" else "#1E293B", 24f, "#334155")
                if (Skin.premium) premiumCircle(this, if (mainMapHeatmapMode) "🔥" else "🌈", mainMapHeatmapMode)
                legendBanner.text = getHeatmapLegendText(isActiveVehicleBike())
                legendBanner.visibility = if (mainMapHeatmapMode) View.VISIBLE else View.GONE
                mapView?.invalidate()
            }
        }

        val btnCenterQuick = Button(this).apply {
            text = tr("🎯 Centrar", "🎯 Center")
            textSize = 12f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(pc("#38BDF8"))
            background = roundedBox("#1E293B", 24f, "#38BDF8")
            setPadding(10, 18, 10, 18)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 8 }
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
            textSize = 12f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(pc("#F8FAFC"))
            background = roundedBox("#1E293B", 24f, "#334155")
            setPadding(10, 18, 10, 18)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 8 }
            setOnClickListener { showRecentTripsBottomSheet() }
        }

        val btnOpenPlanner = Button(this@MainActivity).apply {
            text = if (activeGuideRoutePoints.isNotEmpty()) tr("🧭 Guía ON", "🧭 Guide ON") else tr("🧭 Planificador", "🧭 Planner")
            textSize = 12f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(pc(if (activeGuideRoutePoints.isNotEmpty()) "#0B0F19" else "#38BDF8"))
            background = roundedBox(if (activeGuideRoutePoints.isNotEmpty()) "#FBBF24" else "#1E293B", 24f, "#38BDF8")
            setPadding(10, 18, 10, 18)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { openPlannerSubscreen() }
        }
        btnOpenPlannerMain = btnOpenPlanner

        if (Skin.premium) {
            // Premium: una sola barra con el selector de vehículo y cinco botones circulares de icono
            premiumCircle(btnHeatQuick, if (mainMapHeatmapMode) "🔥" else "🌈", mainMapHeatmapMode)
            premiumCircle(btnCenterQuick, "🎯", false)
            premiumCircle(btnHistoryDrawer, "📂", false)
            premiumCircle(btnOpenPlanner, "🧭", activeGuideRoutePoints.isNotEmpty())
            carRow.addView(btnHeatQuick)
            carRow.addView(btnCenterQuick)
            carRow.addView(btnHistoryDrawer)
            carRow.addView(btnOpenPlanner)
        } else {
            actionsRow.addView(btnHeatQuick)
            actionsRow.addView(btnCenterQuick)
            actionsRow.addView(btnHistoryDrawer)
            actionsRow.addView(btnOpenPlanner)
            topPanel.addView(actionsRow)
        }

        topStack.addView(topPanel)
        topStack.addView(legendBanner)

        tvPauseBanner = label("", 13f, "#0B0F19", true).apply {
            background = roundedBox("#F59E0B", 24f)
            gravity = Gravity.CENTER
            setPadding(18, 14, 18, 14)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10 }
        }
        topStack.addView(tvPauseBanner)
        val landPane: LinearLayout? = if (isLandscape()) LinearLayout(this).apply { orientation = LinearLayout.VERTICAL } else null
        if (landPane != null) {
            topStack.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            landPane.addView(topStack)
        } else {
            frame.addView(topStack)
        }

        etConsumption = EditText(this).apply { setText(prefs.getString("last_cons", "6.8") ?: "6.8") }
        etFuelPrice = EditText(this).apply { setText(prefs.getString("last_price", "1.55") ?: "1.55") }

        val bottomHud = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = if (Skin.premium) roundedBox("#F2000000", 46f) else roundedBox("#F20B0F19", 40f, "#38BDF8", 2)
            setPadding(28, 22, 28, 24)
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
                setMargins(24, 0, 24, 24)
            }
        }

        if (Skin.premium) {
            buildPremiumTelemetry(bottomHud)
        } else {
        val telemetryGrid = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 18 }
        }

        val leftCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        leftCol.addView(label(tr("PUNTA", "PEAK"), 10f, "#94A3B8", true))
        tvMaxSpeed = label("0 km/h", 18f, "#F43F5E", true).apply { setPadding(0, 2, 0, 12) }
        leftCol.addView(tvMaxSpeed)
        leftCol.addView(label(tr("MEDIA", "AVG"), 10f, "#94A3B8", true))
        tvAvgSpeed = label("0 km/h", 17f, "#F8FAFC", true)
        leftCol.addView(tvAvgSpeed)

        val centerGauge = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundedBox("#161F30", 38f, "#38BDF8", 3)
            setPadding(32, 18, 32, 18)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(16, 0, 16, 0)
            }
        }
        tvSpeed = label("0", 44f, "#38BDF8", true).apply { gravity = Gravity.CENTER }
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
        tvDistance = label("0.00 km", 16f, "#F8FAFC", true).apply { setPadding(0, 2, 0, 12) }
        rightCol.addView(tvDistance)
        tvCostTitleHud = label(tr("COSTE ⛽", "COST ⛽"), 10f, "#10B981", true)
        rightCol.addView(tvCostTitleHud)
        tvCost = label("0.00 €", 17f, "#10B981", true)
        rightCol.addView(tvCost)

        telemetryGrid.addView(leftCol)
        telemetryGrid.addView(centerGauge)
        telemetryGrid.addView(rightCol)
        bottomHud.addView(telemetryGrid)
        }

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (Skin.premium) Gravity.CENTER else Gravity.CENTER_VERTICAL
        }
        btnPauseResume = modernButton("⏸ Pausa", "#F59E0B", "#0B0F19") {
            TrackService.toggleManualPause()
            updateLiveUI()
        }.apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = 12 }
        }
        btnStartStop = modernButton(tr("▶ INICIAR RUTA", "▶ START ROUTE"), "#10B981", "#0B0F19") { toggleTracking() }.apply {
            textSize = 16f
            setPadding(0, 24, 0, 24)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        actionRow.addView(btnPauseResume)
        actionRow.addView(btnStartStop)
        if (Skin.premium) {
            btnPauseResume?.apply {
                layoutParams = LinearLayout.LayoutParams(112, 112).apply { rightMargin = 40 }
                setPadding(0, 0, 0, 0); minWidth = 0; minHeight = 0
            }
            btnStartStop?.apply {
                layoutParams = LinearLayout.LayoutParams(176, 176)
                setPadding(0, 0, 0, 0); minWidth = 0; minHeight = 0
            }
            styleActionButton(btnStartStop, "start", "▶")
            styleActionButton(btnPauseResume, "pause", "⏸")
        }
        bottomHud.addView(actionRow)

        if (landPane != null) {
            bottomHud.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 14 }
            landPane.addView(bottomHud)
            val paneScroll = ScrollView(this).apply {
                isVerticalScrollBarEnabled = false
                clipToPadding = false
                setPadding(20, 20, 10, 20)
                layoutParams = FrameLayout.LayoutParams((resources.displayMetrics.widthPixels * 0.46f).toInt(), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START)
            }
            paneScroll.addView(landPane)
            frame.addView(paneScroll)
        } else {
            frame.addView(bottomHud)
        }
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
            labelTv?.setTextColor(pc(if (active) "#38BDF8" else "#94A3B8"))
            box.background = if (active) roundedBox("#161F30", 24f, "#38BDF8", 3) else null
        }
        if (Skin.premium) styleDockPremium(pos)

        btnOpenPlannerMain?.apply {
            val hasGuide = activeGuideRoutePoints.size >= 2
            text = if (hasGuide) tr("🧭 Guía ON", "🧭 Guide ON") else tr("🧭 Planificador", "🧭 Planner")
            setTextColor(pc(if (hasGuide) "#0B0F19" else "#38BDF8"))
            background = roundedBox(if (hasGuide) "#FBBF24" else "#1E293B", 24f, "#38BDF8")
            if (Skin.premium) premiumCircle(this, "🧭", hasGuide)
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
            styleActionButton(btnStartStop, "stop", tr("⏹ FINALIZAR RUTA", "⏹ STOP ROUTE"))
            btnPauseResume?.visibility = View.VISIBLE
        } else {
            styleActionButton(btnStartStop, "start", tr("▶ INICIAR RUTA", "▶ START ROUTE"))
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
        tvDistance?.text = if (Skin.premium) "${String.format("%.2f", dist)} km"
        else "${String.format("%.2f", dist)} km (${String.format("%02d:%02d", sec / 60, sec % 60)})"
        tvElapsed?.text = String.format("%02d:%02d", sec / 60, sec % 60)

        if (bike) {
            tvCostTitleHud?.visibility = View.GONE
            tvCost?.visibility = View.GONE
            tvLitersTitleHud?.visibility = View.GONE
            tvLiters?.visibility = View.GONE
        } else {
            tvCostTitleHud?.visibility = View.VISIBLE
            tvCost?.visibility = View.VISIBLE
            tvLitersTitleHud?.visibility = View.VISIBLE
            tvLiters?.visibility = View.VISIBLE
            tvCost?.text = if (Skin.premium) "${String.format("%.2f", lit * price)} €"
            else "${String.format("%.2f", lit * price)} € (${String.format("%.1f", lit)}L)"
            tvLiters?.text = "${String.format("%.1f", lit)} L"
        }

        if (TrackService.isTracking) {
            btnPauseResume?.visibility = View.VISIBLE
            if (TrackService.isPaused) {
                styleActionButton(btnPauseResume, "resume", tr("▶ Reanudar", "▶ Resume"))
                tvPauseBanner?.visibility = View.VISIBLE
                tvPauseBanner?.text = if (TrackService.isAutoPaused) {
                    tr("⏸ AUTO-PAUSA (+3m). Reanuda en ${TrackService.movingResumeSec}/10s", "⏸ AUTO-PAUSE. Resumes in ${TrackService.movingResumeSec}/10s")
                } else {
                    tr("⏸ PAUSA (${TrackService.movingResumeSec}/10s)", "⏸ PAUSED (${TrackService.movingResumeSec}/10s)")
                }
            } else {
                styleActionButton(btnPauseResume, "pause", tr("⏸ Pausa", "⏸ Pause"))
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
        TrackService.onUpdate = { runOnUiThread { updateLiveUI(); applyMapFollow(); superviseGuide() } }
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
