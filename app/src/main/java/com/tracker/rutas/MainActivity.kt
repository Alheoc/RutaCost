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

    private var isEn = false
    private var isModernHud = true
    private var isDarkMap = true
    private var currentSection = 0
    private fun tr(es: String, en: String): String = if (isEn) en else es

    private lateinit var rootFrame: FrameLayout

    private var mapView: MapView? = null
    private var stageMap: MapView? = null
    private var plannerMap: MapView? = null
    private var mainMapHeatmapMode = false
    private var stageMapHeatmap = true
    private var savedRoutePoints = listOf<GeoPoint>()
    private var savedRouteSpeeds = listOf<Double>()
    private var savedRouteMaxPoint: GeoPoint? = null
    private var savedRouteMaxSpeedVal = 0.0
    private var savedRouteIsBike = false
    private var currentUserGeoPoint: GeoPoint? = null
    private var hasCenteredInitially = false
    private lateinit var idleLocationManager: LocationManager

    private var activeCarSpinner: Spinner? = null
    private var tvSpeed: TextView? = null
    private var tvMaxSpeed: TextView? = null
    private var tvAvgSpeed: TextView? = null
    private var tvDistance: TextView? = null
    private var tvCost: TextView? = null
    private var tvCostTitleHud: TextView? = null
    private var classicInputsCard: View? = null
    private var tvLegendMainHud: TextView? = null
    private var tvPauseBanner: TextView? = null
    private var etConsumption: EditText? = null
    private var etFuelPrice: EditText? = null
    private var btnPauseResume: Button? = null
    private var btnStartStop: Button? = null
    private var recentFilterSpinner: Spinner? = null
    private var recentHistoryContainer: LinearLayout? = null

    private var viewMapContainer: View? = null
    private var viewGarageContainer: LinearLayout? = null
    private var viewStagesContainer: View? = null
    private var viewAchievementsContainer: LinearLayout? = null
    private var viewProfileContainer: LinearLayout? = null
    private var viewSettingsContainer: LinearLayout? = null
    private var viewPlannerContainer: LinearLayout? = null
    private var isSubscreenPlannerOpen = false
    private var plannerMapTapMode = 0
    private var plannerOriginPt: GeoPoint? = null
    private var plannerDestPt: GeoPoint? = null
    private val plannerCheckpoints = mutableListOf<GeoPoint>()
    private var plannerRoadPoints = listOf<GeoPoint>()
    private var plannerAltitudes = listOf<Double>()
    private var plannerDistKm = 0.0
    private var plannerDurationSec = 0.0
    private var plannerUrbanKm = 0.0
    private var plannerSecKm = 0.0
    private var plannerHwyKm = 0.0
    private var plannerElevGainM = 0.0
    private var plannerElevLossM = 0.0
    private var plannerExpectedConsL100 = 6.8
    private var plannerMarketFuelPrice = 1.589
    private var isCalculatingPlanner = false
    private var activeGuideRoutePoints = listOf<GeoPoint>()
    private var activeGuideCheckpoints = listOf<GeoPoint>()
    private var selectedSavedPlaceIdx = 0
    private var navSpinnerClassic: Spinner? = null
    private var bottomDockButtons = mutableListOf<LinearLayout>()

    private var recentFilterCarId = -1L
    private var selectedGarageCarId = -1L
    private var selectedAchievementCarId = -1L
    private var highlightedTripId = -1L
    private var suppressConsumptionWatcher = false
    private var suppressNavSpinner = false

    private var selectedStageIdx = 0
    private var selectedRivalRunIdx = 0
    private var isPickingStagePoints = false
    private var isFetchingRoadRoute = false
    private var tempStageStartPt: GeoPoint? = null
    private var tempStageEndPt: GeoPoint? = null
    private var tempRoadPoints = listOf<GeoPoint>()
    private var tempRoadDistKm = 0.0

    private var isRecordingNewStage = false
    private var isAttackingStage = false
    private var stageRunStartMs = 0L
    private var stageStartDistKm = 0.0
    private var stageStartPointIdx = 0
    private var stageMaxSpeedKmh = 0.0
    private var stageMaxSpeedPt: GeoPoint? = null
    private var stageMaxLatG = 0.0
    private var stageMaxBrakeG = 0.0
    private var stageMaxAccelG = 0.0
    private var stageBest0to100 = 0.0
    private var stageBest60to100 = 0.0
    private var stageBest80to120 = 0.0
    private val liveStageSamples = mutableListOf<JSONArray>()
    private var tvDeltaBig: TextView? = null
    private var tvStageLiveChrono: TextView? = null
    private var tvStageDistToGoal: TextView? = null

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
                mapView?.controller?.setZoom(16.5)
                mapView?.controller?.animateTo(pt)
            }
            mapView?.invalidate()
            stageMap?.invalidate()
            plannerMap?.invalidate()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().userAgentValue = packageName
        idleLocationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        isEn = prefs.getInt("app_lang_idx", 0) == 1
        isModernHud = prefs.getBoolean("ui_modern_hud", true)
        isDarkMap = prefs.getBoolean("map_dark_mode", true)

        rootFrame = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#070A12"))
        }
        setContentView(rootFrame)

        checkPermissions()
        rebuildEntireUI(currentSection)
    }

    private fun applyMapDarkMode(map: MapView?) {
        if (map == null) return
        if (isDarkMap) {
            val matrix = ColorMatrix(floatArrayOf(
                -0.85f, 0f, 0f, 0f, 235f,
                0f, -0.82f, 0f, 0f, 240f,
                0f, 0f, -0.72f, 0f, 250f,
                0f, 0f, 0f, 1f, 0f
            ))
            map.overlayManager.tilesOverlay.setColorFilter(ColorMatrixColorFilter(matrix))
        } else {
            map.overlayManager.tilesOverlay.setColorFilter(null)
        }
        map.invalidate()
    }

    private fun isCarBike(carId: Long): Boolean {
        val cars = getCarsArray()
        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            if (c.getLong("id") == carId) return c.optString("type", "car") == "bike"
        }
        return false
    }

    private fun isActiveVehicleBike(): Boolean = isCarBike(getActiveCarId())

    private fun getHeatmapLegendText(isBike: Boolean): String {
        return if (isBike) {
            "🚵 MTB/VMP:  🟢 <15   🟡 15-25   🟠 25-38   🔴 >38 km/h"
        } else {
            "🚘 Coche:  🟢 <50   🟡 50-90   🟠 90-120   🔴 >120 km/h"
        }
    }

    private fun speedToColor(spd: Double, isBike: Boolean = false): Int {
        return if (isBike) {
            when {
                spd < 15.0 -> Color.parseColor("#10B981")
                spd < 25.0 -> Color.parseColor("#FACC15")
                spd < 38.0 -> Color.parseColor("#FB923C")
                else -> Color.parseColor("#F43F5E")
            }
        } else {
            when {
                spd < 50.0 -> Color.parseColor("#10B981")
                spd < 90.0 -> Color.parseColor("#FACC15")
                spd < 120.0 -> Color.parseColor("#FB923C")
                else -> Color.parseColor("#F43F5E")
            }
        }
    }

    private fun rebuildEntireUI(targetSection: Int = 0) {
        currentSection = targetSection
        mapView?.onPause()
        stageMap?.onPause()
        plannerMap?.onPause()
        rootFrame.removeAllViews()
        bottomDockButtons.clear()

        if (isModernHud) {
            buildModernCockpitUI()
        } else {
            buildClassicUI()
        }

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

    private fun buildModernCockpitUI() {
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
            val sv = ScrollView(this).apply {
                isFillViewport = true
                visibility = View.GONE
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
            val ll = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(32, 36, 32, 48)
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
            setPadding(24, 24, 24, 44)
        }
        stagesScroll.addView(stagesInner)
        contentArea.addView(stagesScroll)
        viewStagesContainer = stagesInner

        viewAchievementsContainer = createScrollablePage().second
        viewProfileContainer = createScrollablePage().second
        viewSettingsContainer = createScrollablePage().second
        viewPlannerContainer = createScrollablePage().second

        mainWrapper.addView(contentArea)

        val dockBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = roundedBox("#0F172A", 0f, "#26334D", 3)
            setPadding(14, 22, 14, 26)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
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
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(6, 0, 6, 0)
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

        mainWrapper.addView(dockBar)
        rootFrame.addView(mainWrapper)
    }

    private fun buildModernHudMapScreen(): View {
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
            getCheckpoints = { activeGuideCheckpoints },
            getGuidePoints = { activeGuideRoutePoints }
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
            background = roundedBox("#F20F172A", 36f, "#38BDF8", 2)
            setPadding(24, 20, 24, 20)
        }

        val carRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBox("#161F30", 24f, "#26334D")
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
            text = if (mainMapHeatmapMode) tr("🔥 Calor: ON", "🔥 Heat: ON") else tr("🌈 Mapa Calor", "🌈 Heatmap")
            textSize = 13f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(if (mainMapHeatmapMode) "#0B0F19" else "#F8FAFC"))
            background = roundedBox(if (mainMapHeatmapMode) "#F59E0B" else "#1E293B", 24f, "#334155")
            setPadding(14, 20, 14, 20)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 10 }
            setOnClickListener {
                mainMapHeatmapMode = !mainMapHeatmapMode
                text = if (mainMapHeatmapMode) tr("🔥 Calor: ON", "🔥 Heat: ON") else tr("🌈 Mapa Calor", "🌈 Heatmap")
                setTextColor(Color.parseColor(if (mainMapHeatmapMode) "#0B0F19" else "#F8FAFC"))
                background = roundedBox(if (mainMapHeatmapMode) "#F59E0B" else "#1E293B", 24f, "#334155")
                legendBanner.text = getHeatmapLegendText(isActiveVehicleBike())
                legendBanner.visibility = if (mainMapHeatmapMode) View.VISIBLE else View.GONE
                mapView?.invalidate()
            }
        }

        val btnCenterQuick = Button(this).apply {
            text = tr("🎯 Mi Ubicación", "🎯 My Location")
            textSize = 13f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#38BDF8"))
            background = roundedBox("#1E293B", 24f, "#38BDF8")
            setPadding(14, 20, 14, 20)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 10 }
            setOnClickListener {
                val loc = currentUserGeoPoint ?: TrackService.currentGeoPoint
                if (loc != null) {
                    mapView?.controller?.setZoom(16.5)
                    mapView?.controller?.animateTo(loc)
                } else {
                    startIdleLocationUpdates()
                    Toast.makeText(this@MainActivity, tr("Buscando señal GPS...", "Searching GPS..."), Toast.LENGTH_SHORT).show()
                }
            }
        }

        val btnHistoryDrawer = Button(this).apply {
            text = tr("📂 Historial", "📂 History")
            textSize = 13f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#F8FAFC"))
            background = roundedBox("#1E293B", 24f, "#334155")
            setPadding(14, 20, 14, 20)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { showRecentTripsBottomSheet() }
        }

        actionsRow.addView(btnHeatQuick)
        actionsRow.addView(btnCenterQuick)
        actionsRow.addView(btnHistoryDrawer)
        topPanel.addView(actionsRow)

        val btnOpenPlanner = Button(this).apply {
            text = if (activeGuideRoutePoints.isNotEmpty()) {
                tr("🧭 Previsión IA / Guía Activa (Toca para abrir)", "🧭 AI Planner / Active Guide (Tap to open)")
            } else {
                tr("🧭 Programar Ruta e IA de Gasto / Checkpoints", "🧭 Route Planner & AI Cost / Checkpoints")
            }
            textSize = 12f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0B0F19"))
            background = roundedBox(if (activeGuideRoutePoints.isNotEmpty()) "#FBBF24" else "#38BDF8", 22f)
            setPadding(16, 14, 16, 14)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10 }
            setOnClickListener { openPlannerSubscreen() }
        }
        topPanel.addView(btnOpenPlanner)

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
        frame.addView(topStack)

        etConsumption = EditText(this).apply { setText(prefs.getString("last_cons", "6.8") ?: "6.8") }
        etFuelPrice = EditText(this).apply { setText(prefs.getString("last_price", "1.55") ?: "1.55") }

        val bottomHud = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#F20B0F19", 40f, "#38BDF8", 2)
            setPadding(28, 22, 28, 24)
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
                setMargins(24, 0, 24, 24)
            }
        }

        val telemetryGrid = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 18 }
        }

        val leftCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        leftCol.addView(label(tr("VEL. PUNTA", "PEAK SPEED"), 11f, "#94A3B8", true))
        tvMaxSpeed = label("0 km/h", 18f, "#F43F5E", true).apply { setPadding(0, 2, 0, 12) }
        leftCol.addView(tvMaxSpeed)
        leftCol.addView(label(tr("VEL. MEDIA", "AVG SPEED"), 11f, "#94A3B8", true))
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
        centerGauge.addView(label("KM/H", 11f, "#94A3B8", true).apply { gravity = Gravity.CENTER })

        val rightCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                if (!isActiveVehicleBike()) showQuickFuelAdjustDialog()
            }
        }
        rightCol.addView(label(tr("DISTANCIA", "DISTANCE"), 11f, "#94A3B8", true))
        tvDistance = label("0.00 km", 16f, "#F8FAFC", true).apply { setPadding(0, 2, 0, 12) }
        rightCol.addView(tvDistance)
        tvCostTitleHud = label(tr("COSTE (Toca ⛽)", "COST (Tap ⛽)"), 11f, "#10B981", true)
        rightCol.addView(tvCostTitleHud)
        tvCost = label("0.00 €", 17f, "#10B981", true)
        rightCol.addView(tvCost)

        telemetryGrid.addView(leftCol)
        telemetryGrid.addView(centerGauge)
        telemetryGrid.addView(rightCol)
        bottomHud.addView(telemetryGrid)

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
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
        bottomHud.addView(actionRow)

        frame.addView(bottomHud)
        return frame
    }

    private fun showQuickFuelAdjustDialog() {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 32, 48, 16) }
        val inCons = EditText(this).apply {
            setText(etConsumption?.text?.toString() ?: "6.8")
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        val inPrice = EditText(this).apply {
            setText(etFuelPrice?.text?.toString() ?: "1.55")
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        box.addView(TextView(this).apply { text = tr("Consumo medio (L/100km):", "Avg Consumption (L/100km):") })
        box.addView(inCons)
        box.addView(TextView(this).apply { text = tr("Precio gasolina (€/L):", "Fuel Price (€/L):"); setPadding(0, 16, 0, 0) })
        box.addView(inPrice)

        AlertDialog.Builder(this)
            .setTitle(tr("⛽ Ajustar Consumo y Precio", "⛽ Adjust Fuel & Consumption"))
            .setView(box)
            .setPositiveButton(tr("Aplicar", "Apply")) { _, _ ->
                etConsumption?.setText(inCons.text.toString())
                etFuelPrice?.setText(inPrice.text.toString())
                prefs.edit().putString("last_cons", inCons.text.toString()).putString("last_price", inPrice.text.toString()).apply()
                updateLiveUI()
            }
            .setNeutralButton(tr("+ Añadir Vehículo", "+ Add Vehicle")) { _, _ -> showAddCarDialog() }
            .setNegativeButton(tr("Cerrar", "Close"), null)
            .show()
    }

    private fun showRecentTripsBottomSheet() {
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0B0F19")) }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 24, 28, 24) }

        val filterSpin = Spinner(this)
        val cars = getCarsArray()
        val labels = mutableListOf(tr("Todos los vehículos", "All vehicles"))
        val ids = mutableListOf(-1L)
        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            ids.add(c.getLong("id"))
            val icon = if (c.optString("type", "car") == "bike") "🚵" else "🚗"
            labels.add("$icon ${c.optString("brand")} ${c.optString("model")}")
        }
        filterSpin.adapter = createModernSpinnerAdapter(labels)
        filterSpin.setSelection(ids.indexOf(recentFilterCarId).coerceAtLeast(0))

        val listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 16, 0, 0) }

        fun populateSheetList() {
            listContainer.removeAllViews()
            val arr = getTripsArray()
            var count = 0
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                if (recentFilterCarId == -1L || item.optLong("carId", -1L) == recentFilterCarId) {
                    count++
                    listContainer.addView(createTripHistoryCard(i, item, false) { populateSheetList() })
                }
            }
            if (count == 0) listContainer.addView(label(tr("Sin trayectos todavía.", "No trips yet."), 13f, "#64748B"))
        }

        filterSpin.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                recentFilterCarId = ids[pos]
                populateSheetList()
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        box.addView(filterSpin)
        box.addView(listContainer)
        scroll.addView(box)

        AlertDialog.Builder(this)
            .setTitle(tr("📂 Historial de Trayectos Recientes", "📂 Recent Trips History"))
            .setView(scroll)
            .setPositiveButton(tr("Cerrar", "Close"), null)
            .show()
    }

    // =========================================================================================
    // 2. INTERFAZ CLÁSICA
    // =========================================================================================

    private fun buildClassicUI() {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        val rootScroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B0F19"))
            isFillViewport = true
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val masterLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 28, 32, 64)
        }

        val headerBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBox("#161F30", 34f, "#26334D")
            setPadding(28, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 24 }
        }
        headerBar.addView(label("🚘 RutaCost", 19f, "#38BDF8", true).apply { setPadding(0, 0, 20, 0) })
        val spNav = Spinner(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            adapter = createModernSpinnerAdapter(listOf(
                tr("📍 Mapa en Vivo", "📍 Live Map"),
                tr("🚗 Garaje e Historial", "🚗 Garage & History"),
                tr("🏁 Tramos (Time Attack)", "🏁 Stages (Time Attack)"),
                tr("🏆 Logros y Top 5", "🏆 Trophies & Top 5"),
                tr("👤 Perfil y Gastos", "👤 Profile & Expenses"),
                tr("⚙️ Ajustes", "⚙️ Settings")
            ))
            setSelection(currentSection)
        }
        navSpinnerClassic = spNav
        headerBar.addView(spNav)
        masterLayout.addView(headerBar)

        val mapClassic = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        viewMapContainer = mapClassic
        viewGarageContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val stagesClassic = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        viewStagesContainer = stagesClassic
        viewAchievementsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        viewProfileContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        viewSettingsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        viewPlannerContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }

        val carBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(24, 14, 20, 14)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 18 }
        }
        activeCarSpinner = Spinner(this).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        carBar.addView(label(tr("Vehículo:", "Vehicle:"), 13f, "#94A3B8", true).apply { setPadding(0, 0, 12, 0) })
        carBar.addView(activeCarSpinner)
        carBar.addView(modernButton(tr("+ Nuevo", "+ New"), "#38BDF8", "#0B0F19") { showAddCarDialog() })
        mapClassic.addView(carBar)
        mapClassic.addView(modernButton(
            if (activeGuideRoutePoints.isNotEmpty()) tr("🧭 Previsión IA / Guía Activa", "🧭 AI Planner / Active Guide")
            else tr("🧭 Programar Ruta e IA de Gasto / Checkpoints", "🧭 Route Planner & AI Cost / Checkpoints"),
            if (activeGuideRoutePoints.isNotEmpty()) "#FBBF24" else "#38BDF8", "#0B0F19"
        ) { openPlannerSubscreen() }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
        })

        val mView = MapView(this).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(15.5)
            controller.setCenter(currentUserGeoPoint ?: GeoPoint(40.4168, -3.7038))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 580).apply { bottomMargin = 12 }
        }
        lockMapTouchScroll(mView)
        mView.overlays.add(createRouteAndMarkersOverlay(
            isMainMap = true,
            getPoints = { if (TrackService.isTracking) TrackService.routePoints else savedRoutePoints },
            getSpeeds = { if (TrackService.isTracking) TrackService.routeSpeeds else savedRouteSpeeds },
            isHeatmap = { mainMapHeatmapMode },
            isBikeMode = { if (TrackService.isTracking) isActiveVehicleBike() else savedRouteIsBike },
            getMaxPt = { if (TrackService.isTracking) TrackService.maxSpeedPoint else savedRouteMaxPoint },
            getMaxSpd = { if (TrackService.isTracking) TrackService.maxSpeedKmh else savedRouteMaxSpeedVal }
        ))
        mapView = mView
        applyMapDarkMode(mView)
        mapClassic.addView(mView)
        mapClassic.addView(createInteractiveMapControls(
            initialHeatmap = mainMapHeatmapMode,
            isBike = isActiveVehicleBike(),
            onToggleHeatmap = { en -> mainMapHeatmapMode = en; mapView?.invalidate() },
            onCenterUser = {
                val loc = currentUserGeoPoint ?: TrackService.currentGeoPoint
                if (loc != null) { mapView?.controller?.setZoom(16.5); mapView?.controller?.animateTo(loc) }
            }
        ))

        tvPauseBanner = label("", 13f, "#0B0F19", true).apply {
            background = roundedBox("#F59E0B", 22f)
            gravity = Gravity.CENTER
            setPadding(18, 14, 18, 14)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10; bottomMargin = 12 }
        }
        mapClassic.addView(tvPauseBanner)

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tvSpeed = createMetricCardWithTitle(row1, tr("ACTUAL", "SPEED"), "0 km/h", "#38BDF8").second
        tvMaxSpeed = createMetricCardWithTitle(row1, tr("PUNTA", "PEAK"), "0 km/h", "#F43F5E").second
        mapClassic.addView(row1)

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tvAvgSpeed = createMetricCardWithTitle(row2, tr("MEDIA", "AVERAGE"), "0 km/h", "#F8FAFC").second
        tvDistance = createMetricCardWithTitle(row2, tr("DISTANCIA", "DISTANCE"), "0.00 km", "#F8FAFC").second
        mapClassic.addView(row2)

        val inputsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(24, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 12; bottomMargin = 18 }
        }
        classicInputsCard = inputsCard
        val inputRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        etConsumption = createInputFieldWithLabel(inputRow, tr("Consumo (L/100)", "Cons. (L/100)"), prefs.getString("last_cons", "6.8") ?: "6.8").second
        etFuelPrice = createInputFieldWithLabel(inputRow, tr("Gasolina (€/L)", "Fuel (€/L)"), prefs.getString("last_price", "1.55") ?: "1.55").second
        inputsCard.addView(inputRow)
        tvCost = label("0.00 €", 19f, "#10B981", true).apply { gravity = Gravity.CENTER; setPadding(0, 14, 0, 4) }
        inputsCard.addView(tvCost)
        mapClassic.addView(inputsCard)

        val watcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                if (suppressConsumptionWatcher) return
                prefs.edit().putString("last_cons", etConsumption?.text.toString()).putString("last_price", etFuelPrice?.text.toString()).apply()
                updateLiveUI()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }
        etConsumption?.addTextChangedListener(watcher)
        etFuelPrice?.addTextChangedListener(watcher)

        btnPauseResume = modernButton(tr("⏸ Pausar", "⏸ Pause"), "#F59E0B", "#0B0F19") {
            TrackService.toggleManualPause(); updateLiveUI()
        }.apply { visibility = View.GONE; layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 } }
        mapClassic.addView(btnPauseResume)

        btnStartStop = modernButton(tr("▶ INICIAR RUTA", "▶ START ROUTE"), "#10B981", "#0B0F19") { toggleTracking() }.apply { textSize = 16f; setPadding(0, 28, 0, 28) }
        mapClassic.addView(btnStartStop)

        val filterRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(4, 34, 4, 14) }
        filterRow.addView(label(tr("RECIENTES", "RECENT"), 13f, "#94A3B8", true).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        recentFilterSpinner = Spinner(this)
        filterRow.addView(recentFilterSpinner)
        mapClassic.addView(filterRow)

        recentHistoryContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        mapClassic.addView(recentHistoryContainer)

        masterLayout.addView(mapClassic)
        masterLayout.addView(viewGarageContainer)
        masterLayout.addView(stagesClassic)
        masterLayout.addView(viewAchievementsContainer)
        masterLayout.addView(viewProfileContainer)
        masterLayout.addView(viewSettingsContainer)
        masterLayout.addView(viewPlannerContainer)

        spNav.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (!suppressNavSpinner) showSection(pos)
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        rootScroll.addView(masterLayout)
        rootFrame.addView(rootScroll)
    }

    private fun showSection(pos: Int) {
        currentSection = pos
        isSubscreenPlannerOpen = false
        plannerMapTapMode = 0
        (viewPlannerContainer?.parent as? View)?.visibility = View.GONE
        viewPlannerContainer?.visibility = View.GONE
        if (isModernHud) {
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
        } else {
            suppressNavSpinner = true
            navSpinnerClassic?.setSelection(pos)
            suppressNavSpinner = false
            viewMapContainer?.visibility = if (pos == 0) View.VISIBLE else View.GONE
            viewGarageContainer?.visibility = if (pos == 1) View.VISIBLE else View.GONE
            viewStagesContainer?.visibility = if (pos == 2) View.VISIBLE else View.GONE
            viewAchievementsContainer?.visibility = if (pos == 3) View.VISIBLE else View.GONE
            viewProfileContainer?.visibility = if (pos == 4) View.VISIBLE else View.GONE
            viewSettingsContainer?.visibility = if (pos == 5) View.VISIBLE else View.GONE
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

    // ==================== COMPONENTES COMUNES Y LÓGICA COMPLETA ====================

    private fun createOneTimeTipCard(prefKey: String, titleEs: String, titleEn: String, bodyEs: String, bodyEn: String): View? {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean(prefKey, false)) return null

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#132238", 26f, "#38BDF8")
            setPadding(24, 18, 24, 18)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 18 }
        }
        val topRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        topRow.addView(label("💡 ${tr(titleEs, titleEn)}", 13f, "#38BDF8", true).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        topRow.addView(modernButton(tr("Entendido ✓", "Got it ✓"), "#38BDF8", "#0B0F19") {
            prefs.edit().putBoolean(prefKey, true).apply()
            card.visibility = View.GONE
        }.apply { textSize = 11f; setPadding(18, 6, 18, 6) })
        card.addView(topRow)
        card.addView(label(tr(bodyEs, bodyEn), 12f, "#CBD5E1").apply { setPadding(0, 6, 0, 0) })
        return card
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
            setPadding(24, 16, 24, 16)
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

    private fun createInteractiveMapControls(
        initialHeatmap: Boolean,
        isBike: Boolean = false,
        onToggleHeatmap: (Boolean) -> Unit,
        onCenterUser: () -> Unit
    ): View {
        var heatmapActive = initialHeatmap
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(6, 4, 6, 2) }
        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

        val btnLocate = modernButton(tr("🎯 Mi ubicación", "🎯 My location"), "#1E293B", "#38BDF8") { onCenterUser() }.apply {
            textSize = 13f
            setPadding(22, 16, 22, 16)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 10 }
        }
        btnRow.addView(btnLocate)

        val legendRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = roundedBox("#0F172A", 18f, "#1E293B")
            setPadding(14, 10, 14, 10)
            visibility = if (heatmapActive) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10 }
        }
        legendRow.addView(label(getHeatmapLegendText(isBike), 11f, "#E2E8F0", true))

        val btnHeat = Button(this).apply {
            text = if (heatmapActive) tr("🔥 Calor: ON", "🔥 Heatmap: ON") else tr("🌈 Mapa Calor", "🌈 Heatmap")
            textSize = 13f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(if (heatmapActive) "#0B0F19" else "#F8FAFC"))
            background = roundedBox(if (heatmapActive) "#F59E0B" else "#334155", 22f)
            setPadding(24, 16, 24, 16)
            setOnClickListener {
                heatmapActive = !heatmapActive
                text = if (heatmapActive) tr("🔥 Calor: ON", "🔥 Heatmap: ON") else tr("🌈 Mapa Calor", "🌈 Heatmap")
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

    @SuppressLint("ClickableViewAccessibility")
    private fun createSpeedGraphView(
        speedsA: List<Double>,
        labelA: String = "",
        speedsB: List<Double>? = null,
        labelB: String = "",
        isBike: Boolean = false,
        onPointSelected: ((Int, Double) -> Unit)? = null
    ): View {
        return object : View(this) {
            private var selectedIdx = -1
            private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A"); style = Paint.Style.FILL }
            private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E293B"); strokeWidth = 2f; style = Paint.Style.STROKE }
            private val curvePaintA = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 6f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
            private val curvePaintB = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F43F5E"); strokeWidth = 5f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
            private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#38BDF8"); strokeWidth = 3.5f; style = Paint.Style.STROKE }
            private val cursorDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#38BDF8"); style = Paint.Style.FILL }
            private val cursorBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
            private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(235, 15, 23, 42); style = Paint.Style.FILL }
            private val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#94A3B8"); textSize = 23f; typeface = Typeface.DEFAULT_BOLD }

            override fun onTouchEvent(event: MotionEvent?): Boolean {
                if (event == null || speedsA.isEmpty() || speedsB != null) return super.onTouchEvent(event)
                when (event.action) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                        parent?.requestDisallowInterceptTouchEvent(true)
                        val padL = 68f
                        val padR = 24f
                        val gw = (width.toFloat() - padL - padR).coerceAtLeast(1f)
                        val ratio = ((event.x - padL) / gw).coerceIn(0f, 1f)
                        val idx = (ratio * (speedsA.size - 1)).toInt().coerceIn(0, speedsA.size - 1)
                        selectedIdx = idx
                        onPointSelected?.invoke(idx, speedsA[idx])
                        invalidate()
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        parent?.requestDisallowInterceptTouchEvent(false)
                        return true
                    }
                }
                return super.onTouchEvent(event)
            }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val w = width.toFloat()
                val h = height.toFloat()
                val padL = 68f; val padR = 24f; val padT = 36f; val padB = 42f
                val gw = w - padL - padR
                val gh = h - padT - padB

                canvas.drawRoundRect(RectF(0f, 0f, w, h), 22f, 22f, bgPaint)
                if (speedsA.isEmpty() && (speedsB == null || speedsB.isEmpty())) {
                    canvas.drawText(tr("Sin datos de velocidad", "No speed data"), padL, h / 2f, txtPaint)
                    return
                }

                val minFloor = if (isBike) 35.0 else 100.0
                val maxVal = max(speedsA.maxOrNull() ?: minFloor, speedsB?.maxOrNull() ?: 0.0).coerceAtLeast(minFloor) * 1.1

                for (step in 0..3) {
                    val ratio = step / 3f
                    val y = padT + gh * (1f - ratio)
                    canvas.drawLine(padL, y, w - padR, y, gridPaint)
                    txtPaint.color = Color.parseColor("#94A3B8")
                    canvas.drawText("${(maxVal * ratio).toInt()}", 14f, y + 8f, txtPaint)
                }

                if (speedsA.size >= 2) {
                    for (i in 0 until speedsA.size - 1) {
                        val x1 = padL + (i.toFloat() / (speedsA.size - 1)) * gw
                        val y1 = padT + gh * (1f - (speedsA[i] / maxVal).toFloat())
                        val x2 = padL + ((i + 1).toFloat() / (speedsA.size - 1)) * gw
                        val y2 = padT + gh * (1f - (speedsA[i + 1] / maxVal).toFloat())
                        curvePaintA.color = if (speedsB == null) speedToColor(speedsA[i + 1], isBike) else Color.parseColor("#38BDF8")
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

                if (selectedIdx in speedsA.indices && speedsB == null) {
                    val selX = if (speedsA.size > 1) padL + (selectedIdx.toFloat() / (speedsA.size - 1)) * gw else padL + gw / 2f
                    val selSpd = speedsA[selectedIdx]
                    val selY = padT + gh * (1f - (selSpd / maxVal).toFloat())
                    canvas.drawLine(selX, padT, selX, padT + gh, cursorPaint)
                    canvas.drawCircle(selX, selY, 12f, cursorBorderPaint)
                    canvas.drawCircle(selX, selY, 8f, cursorDotPaint)

                    val pct = if (speedsA.size > 1) (selectedIdx * 100) / (speedsA.size - 1) else 0
                    val infoTxt = "🎯 ${String.format(Locale.US, "%.1f", selSpd)} km/h (${pct}% ruta)"
                    val tw = txtPaint.measureText(infoTxt)
                    val bx = (selX - tw / 2f).coerceIn(padL, (w - padR - tw).coerceAtLeast(padL))
                    val rect = RectF(bx - 12f, 4f, bx + tw + 12f, 34f)
                    canvas.drawRoundRect(rect, 10f, 10f, badgeBgPaint)
                    txtPaint.color = Color.parseColor("#38BDF8")
                    canvas.drawText(infoTxt, bx, 27f, txtPaint)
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
                    val hint = if (selectedIdx == -1) tr(" (👆 Toca la curva)", " (👆 Tap curve)") else ""
                    canvas.drawText("${tr("Media", "Avg")}: ${String.format("%.1f", avg)} km/h • ${tr("Punta", "Peak")}: ${String.format("%.0f", peak)} km/h$hint", padL, h - 10f, txtPaint)
                }
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 280).apply { topMargin = 8; bottomMargin = 12 }
        }
    }

    private fun createElevationGraphView(altitudes: List<Double>, totalDistKm: Double): View {
        return object : View(this) {
            private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0F172A"); style = Paint.Style.FILL }
            private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E293B"); strokeWidth = 2f; style = Paint.Style.STROKE }
            private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#10B981"); strokeWidth = 6f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
            private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(55, 16, 185, 129); style = Paint.Style.FILL }
            private val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#94A3B8"); textSize = 24f; typeface = Typeface.DEFAULT_BOLD }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val w = width.toFloat()
                val h = height.toFloat()
                val padL = 76f; val padR = 24f; val padT = 32f; val padB = 42f
                val gw = w - padL - padR
                val gh = h - padT - padB

                canvas.drawRoundRect(RectF(0f, 0f, w, h), 22f, 22f, bgPaint)
                val validAlts = altitudes.filter { it != 0.0 }
                if (validAlts.size < 2) {
                    canvas.drawText(tr("Sin datos de desnivel GPS en esta ruta", "No GPS elevation data on this route"), padL, h / 2f, txtPaint)
                    return
                }

                val minAlt = (validAlts.minOrNull() ?: 0.0) - 5.0
                val maxAlt = (validAlts.maxOrNull() ?: 100.0).coerceAtLeast(minAlt + 20.0) + 5.0
                val span = (maxAlt - minAlt).coerceAtLeast(10.0)

                for (step in 0..3) {
                    val ratio = step / 3f
                    val y = padT + gh * (1f - ratio)
                    canvas.drawLine(padL, y, w - padR, y, gridPaint)
                    canvas.drawText("${(minAlt + span * ratio).toInt()}m", 10f, y + 8f, txtPaint)
                }

                val pathFill = Path()
                val pathStroke = Path()
                for (i in validAlts.indices) {
                    val x = padL + (i.toFloat() / (validAlts.size - 1)) * gw
                    val y = padT + gh * (1f - ((validAlts[i] - minAlt) / span).toFloat())
                    if (i == 0) {
                        pathFill.moveTo(x, padT + gh)
                        pathFill.lineTo(x, y)
                        pathStroke.moveTo(x, y)
                    } else {
                        pathFill.lineTo(x, y)
                        pathStroke.lineTo(x, y)
                    }
                    if (i == validAlts.size - 1) {
                        pathFill.lineTo(x, padT + gh)
                        pathFill.close()
                    }
                }
                canvas.drawPath(pathFill, fillPaint)
                canvas.drawPath(pathStroke, linePaint)

                var gain = 0.0
                for (i in 1 until validAlts.size) {
                    val diff = validAlts[i] - validAlts[i - 1]
                    if (diff > 0.4) gain += diff
                }
                val maxSlope = if (totalDistKm > 0.05) ((validAlts.maxOrNull()!! - validAlts.minOrNull()!!) / (totalDistKm * 1000.0)) * 100.0 else 0.0
                txtPaint.color = Color.parseColor("#E2E8F0")
                canvas.drawText(
                    "⛰️ Máx: ${validAlts.maxOrNull()!!.toInt()} m   •   Desnivel +: +${gain.toInt()} m   •   Pend. media: ${String.format(Locale.US, "%.1f", maxSlope)}%",
                    padL, h - 10f, txtPaint
                )
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 280).apply { topMargin = 8; bottomMargin = 12 }
        }
    }

    private fun createSelectableGraphSection(
        speeds: List<Double>,
        altitudes: List<Double>,
        totalDistKm: Double,
        isBike: Boolean,
        onPointSelected: ((Int, Double) -> Unit)? = null
    ): View {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10 }
        }
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBox("#161F30", 20f, "#26334D")
            setPadding(18, 8, 14, 8)
        }
        headerRow.addView(label(tr("📊 GRÁFICA:", "📊 CHART:"), 12f, "#38BDF8", true).apply { setPadding(0, 0, 12, 0) })

        val spGraphMode = Spinner(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            adapter = createModernSpinnerAdapter(listOf(
                tr("📈 Curva de Velocidad (km/h)", "📈 Speed Curve (km/h)"),
                tr("⛰️ Perfil de Desnivel / Altitud (m)", "⛰️ Elevation Profile (m)")
            ))
        }
        headerRow.addView(spGraphMode)
        wrapper.addView(headerRow)

        val chartHolder = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val speedView = createSpeedGraphView(speeds, isBike = isBike, onPointSelected = onPointSelected)
        val elevView = createElevationGraphView(altitudes, totalDistKm).apply { visibility = View.GONE }
        chartHolder.addView(speedView)
        chartHolder.addView(elevView)
        wrapper.addView(chartHolder)

        spGraphMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                speedView.visibility = if (pos == 0) View.VISIBLE else View.GONE
                elevView.visibility = if (pos == 1) View.VISIBLE else View.GONE
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        return wrapper
    }

    private fun createDynamicTelemetryCard(jsonObj: JSONObject): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 24f, "#38BDF8", 2)
            setPadding(22, 18, 22, 18)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 6; bottomMargin = 12 }
        }
        card.addView(label(tr("🏎️ FUERZAS G Y ACELERACIONES (MEJOR MARCA)", "🏎️ G-FORCES & ACCELERATION (BEST RUN)"), 12f, "#38BDF8", true).apply { setPadding(0, 0, 0, 10) })

        val latG = jsonObj.optDouble("maxLatG", 0.0)
        val brakeG = jsonObj.optDouble("maxBrakeG", 0.0)
        val accelG = jsonObj.optDouble("maxAccelG", 0.0)
        val peakG = maxOf(latG, brakeG, accelG)

        val gRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = roundedBox("#0F172A", 18f, "#1E293B")
            setPadding(16, 12, 16, 12)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
        }
        val gText = if (peakG > 0.02) {
            "🌀 Pico: ${String.format(Locale.US, "%.2f", peakG)} G   |   ↔️ Curva: ${String.format(Locale.US, "%.2f", latG)} G   •   🛑 Frenada: ${String.format(Locale.US, "%.2f", brakeG)} G   •   🚀 Acel: ${String.format(Locale.US, "%.2f", accelG)} G"
        } else {
            tr("🌀 Fuerzas G: Sin picos significativos registrados", "🌀 G-Forces: No significant peaks recorded")
        }
        gRow.addView(label(gText, 12f, "#FBBF24", true))
        card.addView(gRow)

        val t0to100 = jsonObj.optDouble("best0to100Sec", 0.0)
        val t60to100 = jsonObj.optDouble("best60to100Sec", 0.0)
        val t80to120 = jsonObj.optDouble("best80to120Sec", 0.0)

        val benchRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        fun addBenchBox(title: String, secVal: Double, colorHex: String) {
            val b = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = roundedBox("#0F172A", 18f, "#26334D")
                setPadding(10, 12, 10, 12)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(4, 0, 4, 0) }
            }
            b.addView(label(title, 10f, "#94A3B8", true).apply { gravity = Gravity.CENTER })
            val valStr = if (secVal > 0.0) "${String.format(Locale.US, "%.2f", secVal)} s" else "— s"
            b.addView(label(valStr, 15f, if (secVal > 0.0) colorHex else "#64748B", true).apply { gravity = Gravity.CENTER; setPadding(0, 4, 0, 0) })
            benchRow.addView(b)
        }

        addBenchBox("0 - 100 km/h", t0to100, "#10B981")
        addBenchBox("60 - 100 km/h", t60to100, "#38BDF8")
        addBenchBox("80 - 120 km/h", t80to120, "#F43F5E")
        card.addView(benchRow)

        return card
    }

    private fun createRouteAndMarkersOverlay(
        isMainMap: Boolean,
        getPoints: () -> List<GeoPoint>,
        getSpeeds: () -> List<Double>,
        isHeatmap: () -> Boolean,
        isBikeMode: () -> Boolean = { false },
        getMaxPt: () -> GeoPoint?,
        getMaxSpd: () -> Double,
        getStartFlag: (() -> GeoPoint?)? = null,
        getEndFlag: (() -> GeoPoint?)? = null,
        getInspectedPt: (() -> Pair<GeoPoint, Double>?)? = null,
        getCheckpoints: (() -> List<GeoPoint>)? = null,
        getGuidePoints: (() -> List<GeoPoint>)? = null,
        onMapTap: ((GeoPoint) -> Unit)? = null
    ): Overlay {
        return object : Overlay() {
            private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 14f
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
            private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FBBF24"); textSize = 25f; typeface = Typeface.DEFAULT_BOLD }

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
                val bike = isBikeMode()

                if (pts.size >= 2) {
                    val p1 = Point()
                    val p2 = Point()
                    for (i in 0 until pts.size - 1) {
                        map.projection.toPixels(pts[i], p1)
                        map.projection.toPixels(pts[i + 1], p2)
                        linePaint.color = if (heat && spds.isNotEmpty()) {
                            val s = if (i + 1 < spds.size) spds[i + 1] else spds.last()
                            speedToColor(s, bike)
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
                    canvas.drawText("🟢 A", p.x - 24f, p.y - 26f, textPaint)
                }

                getEndFlag?.invoke()?.let { ePt ->
                    val p = Point()
                    map.projection.toPixels(ePt, p)
                    canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 20f, borderPaint)
                    canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 14f, endPinPaint)
                    canvas.drawText("🏁 B (10m)", p.x - 50f, p.y - 26f, textPaint)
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

                val guidePts = getGuidePoints?.invoke() ?: emptyList()
                if (guidePts.size >= 2) {
                    val gp1 = Point()
                    val gp2 = Point()
                    val oldColor = linePaint.color
                    val oldWidth = linePaint.strokeWidth
                    linePaint.color = Color.argb(175, 168, 85, 247)
                    linePaint.strokeWidth = 10f
                    for (i in 0 until guidePts.size - 1) {
                        map.projection.toPixels(guidePts[i], gp1)
                        map.projection.toPixels(guidePts[i + 1], gp2)
                        canvas.drawLine(gp1.x.toFloat(), gp1.y.toFloat(), gp2.x.toFloat(), gp2.y.toFloat(), linePaint)
                    }
                    linePaint.color = oldColor
                    linePaint.strokeWidth = oldWidth
                }

                val cps = getCheckpoints?.invoke() ?: emptyList()
                cps.forEachIndexed { idx, cpPt ->
                    val p = Point()
                    map.projection.toPixels(cpPt, p)
                    canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 17f, borderPaint)
                    canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 12f, endPinPaint)
                    canvas.drawText("🟡 CP${idx + 1}", p.x - 36f, p.y - 24f, textPaint)
                }

                getInspectedPt?.invoke()?.let { (inspPt, inspSpd) ->
                    val p = Point()
                    map.projection.toPixels(inspPt, p)
                    canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 24f, haloPaint)
                    canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 16f, borderPaint)
                    canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 11f, dotPaint)
                    val txt = "🎯 ${String.format(Locale.US, "%.1f", inspSpd)} km/h"
                    val tw = textPaint.measureText(txt)
                    val rect = RectF(p.x - tw / 2 - 14f, p.y + 18f, p.x + tw / 2 + 14f, p.y + 60f)
                    canvas.drawRoundRect(rect, 12f, 12f, textBgPaint)
                    val prevCol = textPaint.color
                    textPaint.color = Color.parseColor("#38BDF8")
                    canvas.drawText(txt, p.x - tw / 2, p.y + 48f, textPaint)
                    textPaint.color = prevCol
                }
            }
        }
    }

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
        } else "Vehículo"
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
        startActivityForResult(Intent.createChooser(intent, tr("Foto del vehículo", "Vehicle photo")), REQ_PICK_PHOTO)
    }

    private fun refreshActiveCarSpinner() {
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

    private fun refreshRecentFilterSpinner() {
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

    private fun fetchOsrmRoadRoute(start: GeoPoint, end: GeoPoint, onResult: (List<GeoPoint>, Double) -> Unit) {
        isFetchingRoadRoute = true
        Thread {
            try {
                val urlStr = String.format(
                    Locale.US,
                    "https://router.project-osrm.org/route/v1/driving/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson",
                    start.longitude, start.latitude, end.longitude, end.latitude
                )
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 7000
                    readTimeout = 7000
                    setRequestProperty("User-Agent", packageName)
                }
                val text = conn.inputStream.bufferedReader().readText()
                val root = JSONObject(text)
                val routes = root.optJSONArray("routes")
                if (routes != null && routes.length() > 0) {
                    val r0 = routes.getJSONObject(0)
                    val distKm = r0.optDouble("distance", 100.0) / 1000.0
                    val coords = r0.getJSONObject("geometry").getJSONArray("coordinates")
                    val roadPts = mutableListOf<GeoPoint>()
                    for (i in 0 until coords.length()) {
                        val pair = coords.getJSONArray(i)
                        roadPts.add(GeoPoint(pair.getDouble(1), pair.getDouble(0)))
                    }
                    runOnUiThread {
                        isFetchingRoadRoute = false
                        onResult(roadPts, distKm)
                    }
                    return@Thread
                }
            } catch (_: Exception) {}

            val d = FloatArray(1)
            Location.distanceBetween(start.latitude, start.longitude, end.latitude, end.longitude, d)
            runOnUiThread {
                isFetchingRoadRoute = false
                onResult(listOf(start, end), (d[0] / 1000.0).coerceAtLeast(0.1))
            }
        }.start()
    }

    // ==================== SECCIÓN DE TRAMOS (CON MAPA UN 65% MÁS GRANDE: 1100px) ====================

    private fun renderStagesSection() {
        val container = viewStagesContainer as? LinearLayout ?: return
        container.removeAllViews()
        val stages = getStagesArray()
        val cars = getCarsArray()

        createOneTimeTipCard(
            "seen_tip_stages",
            "Tramos por Carretera y Meta GPS", "Road Stages & GPS Finish",
            "Marca A->B para trazar las curvas por carretera. Al atacar un tramo, el crono solo se detiene al cruzar a menos de 10 m de la Meta por GPS.",
            "Mark A->B to trace real road curves. When attacking a stage, the timer only stops when crossing within 10 m of Finish via GPS."
        )?.let { container.addView(it) }

        val createBtnsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 16 }
        }
        createBtnsRow.addView(modernButton(tr("📍 Marcar A → B", "📍 Mark A → B"), "#38BDF8", "#0B0F19") {
            isPickingStagePoints = true
            tempStageStartPt = null
            tempStageEndPt = null
            tempRoadPoints = emptyList()
            Toast.makeText(this, tr("Toca en el mapa la SALIDA (🟢)", "Tap START (🟢) on map"), Toast.LENGTH_SHORT).show()
            renderStagesSection()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 10 } })

        createBtnsRow.addView(modernButton(
            if (isRecordingNewStage) tr("🏁 Fijar Meta Aquí", "🏁 Set Finish Here") else tr("🔴 Grabar Nuevo", "🔴 Record New"),
            if (isRecordingNewStage) "#F43F5E" else "#10B981", "#0B0F19"
        ) {
            if (!isRecordingNewStage) startLiveStageRecording(isNewStage = true) else finishLiveStageRecording(isNewStage = true)
        }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        container.addView(createBtnsRow)

        if (isPickingStagePoints) {
            val pickBanner = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedBox("#1E2D4A", 24f, "#38BDF8")
                setPadding(22, 16, 22, 16)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 16 }
            }
            val msg = when {
                tempStageStartPt == null -> tr("1️⃣ Toca la carretera donde está la SALIDA (🟢 A)", "1️⃣ Tap road for START (🟢 A)")
                tempStageEndPt == null -> tr("2️⃣ Toca la carretera donde está la META (🏁 B)", "2️⃣ Tap road for FINISH (🏁 B)")
                isFetchingRoadRoute -> tr("⏳ Calculando trazado real por carretera...", "⏳ Calculating real road route...")
                else -> tr("✅ Ruta por carretera lista (${String.format("%.2f", tempRoadDistKm)} km)", "✅ Road route ready (${String.format("%.2f", tempRoadDistKm)} km)")
            }
            pickBanner.addView(label(msg, 13f, "#FBBF24", true))
            if (tempStageStartPt != null && tempStageEndPt != null && !isFetchingRoadRoute) {
                pickBanner.addView(modernButton(tr("💾 Guardar Tramo", "💾 Save Stage"), "#10B981", "#0B0F19") {
                    promptSaveMarkedStage(tempStageStartPt!!, tempStageEndPt!!, tempRoadPoints, tempRoadDistKm)
                }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 12 } })
            }
            container.addView(pickBanner)
        }

        val activeStage = if (stages.length() > 0) stages.getJSONObject(selectedStageIdx.coerceIn(0, stages.length() - 1)) else null
        val activeRuns = activeStage?.optJSONArray("runs") ?: JSONArray()
        val chosenRivalRun = if (activeRuns.length() > 0) activeRuns.getJSONObject(selectedRivalRunIdx.coerceIn(0, activeRuns.length() - 1)) else null

        // MAPA DE TRAMOS UN 65% MÁS GRANDE (1100px DE ALTURA)
        val mapFrame = FrameLayout(this).apply {
            background = roundedBox("#161F30", 32f, "#26334D")
            setPadding(8, 8, 8, 8)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1100).apply { bottomMargin = 18 }
        }

        val sMap = MapView(this).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(15.2)
            val centerPt = tempStageStartPt
                ?: activeStage?.let { GeoPoint(it.optDouble("startLat", 40.4168), it.optDouble("startLon", -3.7038)) }
                ?: currentUserGeoPoint ?: GeoPoint(40.4168, -3.7038)
            controller.setCenter(centerPt)
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        lockMapTouchScroll(sMap)
        stageMap = sMap
        applyMapDarkMode(sMap)

        sMap.overlays.add(createRouteAndMarkersOverlay(
            isMainMap = true,
            getPoints = {
                when {
                    isPickingStagePoints && tempRoadPoints.isNotEmpty() -> tempRoadPoints
                    isRecordingNewStage || isAttackingStage -> {
                        val pts = TrackService.routePoints
                        val idx = stageStartPointIdx.coerceIn(0, pts.size)
                        pts.subList(idx, pts.size)
                    }
                    else -> extractStageRunPoints(chosenRivalRun, activeStage)
                }
            },
            getSpeeds = {
                if (isRecordingNewStage || isAttackingStage) {
                    val spds = TrackService.routeSpeeds
                    val idx = stageStartPointIdx.coerceIn(0, spds.size)
                    spds.subList(idx, spds.size)
                } else extractStageRunSpeeds(chosenRivalRun)
            },
            isHeatmap = { stageMapHeatmap },
            isBikeMode = {
                if (isRecordingNewStage || isAttackingStage) isActiveVehicleBike()
                else chosenRivalRun?.optBoolean("isBike", false) ?: isActiveVehicleBike()
            },
            getMaxPt = {
                if (isRecordingNewStage || isAttackingStage) stageMaxSpeedPt
                else extractStageRunMaxPt(chosenRivalRun)
            },
            getMaxSpd = {
                if (isRecordingNewStage || isAttackingStage) stageMaxSpeedKmh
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
                    if (tempStageStartPt == null) {
                        tempStageStartPt = gp
                        renderStagesSection()
                    } else if (tempStageEndPt == null) {
                        tempStageEndPt = gp
                        renderStagesSection()
                        fetchOsrmRoadRoute(tempStageStartPt!!, gp) { roadPts, distKm ->
                            tempRoadPoints = roadPts
                            tempRoadDistKm = distKm
                            renderStagesSection()
                        }
                    } else {
                        tempStageStartPt = gp
                        tempStageEndPt = null
                        tempRoadPoints = emptyList()
                        renderStagesSection()
                    }
                }
            }
        ))
        mapFrame.addView(sMap)

        val floatingDeltaHud = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundedBox("#EB0B0F19", 28f, "#38BDF8", 2)
            setPadding(24, 14, 24, 14)
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP).apply {
                setMargins(18, 18, 18, 0)
            }
        }
        tvDeltaBig = label("DELTA  0.00 s", 30f, "#10B981", true).apply { gravity = Gravity.CENTER }
        tvStageLiveChrono = label("00:00.0   •   0 km/h", 15f, "#F8FAFC", true).apply { gravity = Gravity.CENTER }
        tvStageDistToGoal = label(tr("Meta GPS: Radio 10 m", "GPS Finish Gate: 10 m"), 12f, "#38BDF8").apply { gravity = Gravity.CENTER }
        floatingDeltaHud.addView(tvDeltaBig)
        floatingDeltaHud.addView(tvStageLiveChrono)
        floatingDeltaHud.addView(tvStageDistToGoal)
        mapFrame.addView(floatingDeltaHud)

        container.addView(mapFrame)
        container.addView(createInteractiveMapControls(
            initialHeatmap = stageMapHeatmap,
            isBike = isActiveVehicleBike(),
            onToggleHeatmap = { en -> stageMapHeatmap = en; sMap.invalidate() },
            onCenterUser = {
                val loc = currentUserGeoPoint ?: TrackService.currentGeoPoint
                if (loc != null) { sMap.controller.setZoom(16.0); sMap.controller.animateTo(loc) }
            }
        ))

        if (stages.length() == 0) return

        val ctrlCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(24, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 14; bottomMargin = 20 }
        }

        val stageNames = (0 until stages.length()).map {
            val st = stages.getJSONObject(it)
            "🏁 ${st.optString("name")} (${String.format("%.2f", st.optDouble("distanceKm", 0.0))} km)"
        }
        val spStage = Spinner(this).apply {
            adapter = createModernSpinnerAdapter(stageNames)
            setSelection(selectedStageIdx.coerceIn(0, stageNames.size - 1))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    if (selectedStageIdx != pos) { selectedStageIdx = pos; selectedRivalRunIdx = 0; renderStagesSection() }
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        ctrlCard.addView(spStage)

        if (cars.length() > 0) {
            val carLabels = (0 until cars.length()).map {
                val c = cars.getJSONObject(it)
                val ic = if (c.optString("type", "car") == "bike") "🚵" else "🚘"
                "$ic ${c.optString("brand")} ${c.optString("model")}"
            }
            val carIds = (0 until cars.length()).map { cars.getJSONObject(it).getLong("id") }
            val spCarNow = Spinner(this).apply {
                adapter = createModernSpinnerAdapter(carLabels)
                setSelection(carIds.indexOf(getActiveCarId()).coerceAtLeast(0))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8 }
                onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { setActiveCarId(carIds[pos]) }
                    override fun onNothingSelected(p: AdapterView<*>?) {}
                }
            }
            ctrlCard.addView(spCarNow)
        }

        if (activeRuns.length() > 0) {
            val rivalLabels = (0 until activeRuns.length()).map {
                val r = activeRuns.getJSONObject(it)
                "🎯 Rival: ${formatSecToMinSecTenths(r.optDouble("timeSec", 0.0))} — ${r.optString("carName")}"
            }
            val spRival = Spinner(this).apply {
                adapter = createModernSpinnerAdapter(rivalLabels)
                setSelection(selectedRivalRunIdx.coerceIn(0, rivalLabels.size - 1))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8 }
                onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                        if (selectedRivalRunIdx != pos) { selectedRivalRunIdx = pos; renderStagesSection() }
                    }
                    override fun onNothingSelected(p: AdapterView<*>?) {}
                }
            }
            ctrlCard.addView(spRival)
        }

        val btnAttack = modernButton(
            if (isAttackingStage) tr("❌ ABORTAR INTENTO (Meta solo por GPS a 10m)", "❌ ABORT RUN (GPS-only at 10m)")
            else tr("🔥 ATACAR TRAMO", "🔥 ATTACK STAGE"),
            if (isAttackingStage) "#F43F5E" else "#10B981", "#0B0F19"
        ) {
            if (!isAttackingStage) startLiveStageRecording(isNewStage = false) else abortStageAttack()
        }.apply {
            textSize = 15f
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 14 }
        }
        ctrlCard.addView(btnAttack)

        if (activeRuns.length() >= 2) {
            ctrlCard.addView(modernButton(tr("⚔️ Comparar 2 Vehículos", "⚔️ Compare 2 Vehicles"), "#334155", "#38BDF8") {
                showStageComparisonDialog(activeStage!!)
            }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10 } })
        }
        container.addView(ctrlCard)

        if (activeStage != null) {
            for (rIdx in 0 until activeRuns.length()) {
                val run = activeRuns.getJSONObject(rIdx)
                val tSec = run.optDouble("timeSec", 0.0)
                val cName = run.optString("carName", "Vehículo")
                val avgSpd = run.optDouble("avgSpeedKmh", 0.0)
                val maxSpd = run.optDouble("maxSpeedKmh", 0.0)

                val runCard = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = roundedBox(if (rIdx == 0) "#132A26" else "#161F30", 26f, if (rIdx == 0) "#10B981" else "#26334D")
                    setPadding(24, 18, 24, 18)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
                    setOnClickListener {
                        selectedRivalRunIdx = rIdx
                        showStageRunDetailDialog(activeStage, rIdx, run)
                    }
                }
                runCard.addView(label(if (rIdx == 0) "🏆" else "#${rIdx + 1}", 20f, "#FBBF24", true).apply { setPadding(0, 0, 20, 0) })
                val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
                col.addView(label("$cName  —  ⏱️ ${formatSecToMinSecTenths(tSec)}", 15f, "#F8FAFC", true))
                col.addView(label("${tr("Media", "Avg")}: ${String.format("%.1f", avgSpd)} km/h  •  ${tr("Punta", "Peak")}: ${String.format("%.0f", maxSpd)} km/h", 12f, "#38BDF8"))
                runCard.addView(col)
                container.addView(runCard)
            }
        }
    }

    private fun showStageRunDetailDialog(stageObj: JSONObject, runIdx: Int, runObj: JSONObject) {
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0B0F19")) }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 24, 28, 20) }

        val pts = extractStageRunPoints(runObj, stageObj)
        val spds = extractStageRunSpeeds(runObj)
        val maxPt = extractStageRunMaxPt(runObj)
        val maxSpd = runObj.optDouble("maxSpeedKmh", 0.0)
        val avgSpd = runObj.optDouble("avgSpeedKmh", 0.0)
        val tSec = runObj.optDouble("timeSec", 0.0)
        val distKm = runObj.optDouble("distanceKm", stageObj.optDouble("distanceKm", 0.0))
        val runIsBike = runObj.optBoolean("isBike", isCarBike(runObj.optLong("carId", -1L)))
        var modalHeat = true
        var inspectedStagePt: Pair<GeoPoint, Double>? = null

        box.addView(label("⏱️ ${formatSecToMinSecTenths(tSec)}   •   📏 ${String.format("%.2f", distKm)} km", 18f, "#10B981", true))
        box.addView(label("${tr("Media", "Avg")}: ${String.format("%.1f", avgSpd)} km/h   |   🔴 ${tr("Punta", "Peak")}: ${String.format("%.0f", maxSpd)} km/h", 13f, "#F8FAFC").apply { setPadding(0, 4, 0, 14) })

        val dMap = MapView(this).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(15.2)
            controller.setCenter(maxPt ?: pts.firstOrNull() ?: GeoPoint(40.4168, -3.7038))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 580).apply { bottomMargin = 10 }
        }
        lockMapTouchScroll(dMap)
        applyMapDarkMode(dMap)
        dMap.overlays.add(createRouteAndMarkersOverlay(
            isMainMap = true,
            getPoints = { pts },
            getSpeeds = { spds },
            isHeatmap = { modalHeat },
            isBikeMode = { runIsBike },
            getMaxPt = { maxPt },
            getMaxSpd = { maxSpd },
            getStartFlag = { GeoPoint(stageObj.optDouble("startLat"), stageObj.optDouble("startLon")) },
            getEndFlag = { GeoPoint(stageObj.optDouble("endLat"), stageObj.optDouble("endLon")) },
            getInspectedPt = { inspectedStagePt }
        ))
        box.addView(dMap)
        box.addView(createInteractiveMapControls(
            initialHeatmap = modalHeat,
            isBike = runIsBike,
            onToggleHeatmap = { en -> modalHeat = en; dMap.invalidate() },
            onCenterUser = {
                val loc = currentUserGeoPoint ?: TrackService.currentGeoPoint
                if (loc != null) { dMap.controller.setZoom(16.0); dMap.controller.animateTo(loc) }
            }
        ))

        val alts = extractStageRunAltitudes(runObj)
        if (spds.isNotEmpty()) {
            box.addView(createSelectableGraphSection(spds, alts, distKm, runIsBike) { idx, spd ->
                if (pts.isNotEmpty()) {
                    val ptIdx = ((idx.toDouble() / (spds.size - 1).coerceAtLeast(1)) * (pts.size - 1)).toInt().coerceIn(0, pts.size - 1)
                    val targetPt = pts[ptIdx]
                    inspectedStagePt = targetPt to spd
                    dMap.controller.animateTo(targetPt)
                    dMap.invalidate()
                }
            })
        }
        box.addView(createDynamicTelemetryCard(runObj))

        val statsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 24f, "#26334D")
            setPadding(20, 16, 20, 16)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8 }
        }
        statsCard.addView(label("🔥 ${runObj.optString("heatZonesSummary", "-")}", 12f, "#FBBF24", true))
        statsCard.addView(label("🏁 ${runObj.optString("sectorsSummary", "-")}", 12f, "#10B981", true).apply { setPadding(0, 6, 0, 0) })
        box.addView(statsCard)
        scroll.addView(box)

        AlertDialog.Builder(this)
            .setTitle("${runObj.optString("carName")} — ${stageObj.optString("name")}")
            .setView(scroll)
            .setNeutralButton(tr("Borrar", "Delete")) { _, _ ->
                val runs = stageObj.optJSONArray("runs") ?: JSONArray()
                val updated = JSONArray()
                for (i in 0 until runs.length()) if (i != runIdx) updated.put(runs.getJSONObject(i))
                stageObj.put("runs", updated)
                val allStages = getStagesArray()
                allStages.put(selectedStageIdx, stageObj)
                saveStagesArray(allStages)
                renderStagesSection()
            }
            .setPositiveButton(tr("Cerrar", "Close"), null)
            .show()
    }

    private fun promptSaveMarkedStage(startPt: GeoPoint, endPt: GeoPoint, roadPts: List<GeoPoint>, distKm: Double) {
        val inputName = EditText(this).apply { hint = tr("Ej. Puerto de Cruz Verde", "E.g. Mountain Stage") }
        AlertDialog.Builder(this)
            .setTitle(tr("Guardar Tramo por Carretera", "Save Road Stage"))
            .setView(inputName)
            .setPositiveButton(tr("Guardar", "Save")) { _, _ ->
                val name = inputName.text.toString().trim().ifEmpty { "Tramo ${getStagesArray().length() + 1}" }
                val rArray = JSONArray()
                for (p in roadPts) rArray.put(JSONArray().put(p.latitude).put(p.longitude))

                val stObj = JSONObject().apply {
                    put("id", System.currentTimeMillis())
                    put("name", name)
                    put("startLat", startPt.latitude)
                    put("startLon", startPt.longitude)
                    put("endLat", endPt.latitude)
                    put("endLon", endPt.longitude)
                    put("distanceKm", distKm)
                    put("roadPoints", rArray)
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
            Toast.makeText(this, tr("Primero añade un vehículo en Garaje", "First add a vehicle in Garage"), Toast.LENGTH_LONG).show()
            showAddCarDialog()
            return
        }
        isRecordingNewStage = isNewStage
        isAttackingStage = !isNewStage
        stageRunStartMs = System.currentTimeMillis()
        liveStageSamples.clear()
        liveStageDeltaText = ""

        if (!TrackService.isTracking) {
            stageStartDistKm = 0.0
            stageStartPointIdx = 0
            val intent = Intent(this, TrackService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
            updateButtonState(true)
        } else {
            if (TrackService.isPaused) TrackService.toggleManualPause()
            stageStartDistKm = TrackService.distanceKm
            stageStartPointIdx = TrackService.routePoints.size
        }
        stageMaxSpeedKmh = TrackService.currentSpeedKmh
        stageMaxSpeedPt = TrackService.currentGeoPoint ?: currentUserGeoPoint
        stageMaxLatG = 0.0
        stageMaxBrakeG = 0.0
        stageMaxAccelG = 0.0
        stageBest0to100 = 0.0
        stageBest60to100 = 0.0
        stageBest80to120 = 0.0

        stageTickHandler.post(stageTickRunnable)
        renderStagesSection()
    }

    private fun abortStageAttack() {
        stageTickHandler.removeCallbacks(stageTickRunnable)
        isAttackingStage = false
        isRecordingNewStage = false
        liveStageDeltaText = ""
        Toast.makeText(this, tr("Intento abortado (la ruta principal sigue activa)", "Attempt aborted (main route still active)"), Toast.LENGTH_SHORT).show()
        renderStagesSection()
    }

    private fun updateStageLiveTelemetry() {
        val elapsedSec = (System.currentTimeMillis() - stageRunStartMs) / 1000.0
        val spd = TrackService.currentSpeedKmh
        val distKm = (TrackService.distanceKm - stageStartDistKm).coerceAtLeast(0.0)
        val curPt = TrackService.currentGeoPoint ?: currentUserGeoPoint

        if (spd > stageMaxSpeedKmh) {
            stageMaxSpeedKmh = spd
            if (curPt != null) stageMaxSpeedPt = curPt
        }
        if (TrackService.maxLatG > stageMaxLatG) stageMaxLatG = TrackService.maxLatG
        if (TrackService.maxBrakeG > stageMaxBrakeG) stageMaxBrakeG = TrackService.maxBrakeG
        if (TrackService.maxAccelG > stageMaxAccelG) stageMaxAccelG = TrackService.maxAccelG
        if (TrackService.best0to100Sec > 0.0 && (stageBest0to100 == 0.0 || TrackService.best0to100Sec < stageBest0to100)) stageBest0to100 = TrackService.best0to100Sec
        if (TrackService.best60to100Sec > 0.0 && (stageBest60to100 == 0.0 || TrackService.best60to100Sec < stageBest60to100)) stageBest60to100 = TrackService.best60to100Sec
        if (TrackService.best80to120Sec > 0.0 && (stageBest80to120 == 0.0 || TrackService.best80to120Sec < stageBest80to120)) stageBest80to120 = TrackService.best80to120Sec

        if (curPt != null) {
            val lastSample = liveStageSamples.lastOrNull()
            val lastElapsed = lastSample?.optDouble(3, -1.0) ?: -1.0
            if (elapsedSec - lastElapsed >= 0.8) {
                liveStageSamples.add(JSONArray().put(curPt.latitude).put(curPt.longitude).put(spd).put(elapsedSec).put(distKm).put(TrackService.currentAltitudeM))
            }
        }

        tvStageLiveChrono?.text = "${formatSecToMinSecTenths(elapsedSec)}   •   ${String.format("%.0f", spd)} km/h   •   ${String.format("%.2f", distKm)} km"

        val stages = getStagesArray()
        if (isAttackingStage && stages.length() > 0) {
            val st = stages.getJSONObject(selectedStageIdx.coerceIn(0, stages.length() - 1))
            val runs = st.optJSONArray("runs") ?: JSONArray()
            if (runs.length() > 0) {
                val rival = runs.getJSONObject(selectedRivalRunIdx.coerceIn(0, runs.length() - 1))
                val rivalTimeAtSamePos = interpolateRivalTime(rival, distKm)
                if (rivalTimeAtSamePos != null) {
                    val delta = elapsedSec - rivalTimeAtSamePos
                    val sign = if (delta >= 0) "+" else ""
                    val dStr = "DELTA $sign${String.format(Locale.US, "%.2f", delta)} s"
                    liveStageDeltaText = dStr
                    tvDeltaBig?.text = dStr
                    tvDeltaBig?.setTextColor(Color.parseColor(if (delta <= 0.0) "#10B981" else "#F43F5E"))
                }
            }

            if (curPt != null) {
                val endLat = st.optDouble("endLat", 0.0)
                val endLon = st.optDouble("endLon", 0.0)
                if (endLat != 0.0) {
                    val dRes = FloatArray(1)
                    Location.distanceBetween(curPt.latitude, curPt.longitude, endLat, endLon, dRes)
                    val metersToGoal = dRes[0]
                    tvStageDistToGoal?.text = "🏁 ${tr("A Meta", "To Finish")}: ${String.format("%.0f", metersToGoal)} m (Radio: 10 m)"

                    val minRequiredKm = (st.optDouble("distanceKm", 0.1) * 0.4).coerceAtMost(0.08)
                    if (metersToGoal <= 10.0f && distKm >= minRequiredKm) {
                        finishLiveStageRecording(isNewStage = false)
                        return
                    }
                }
            }
        } else if (isRecordingNewStage) {
            tvDeltaBig?.text = tr("🔴 GRABANDO TRAMO", "🔴 RECORDING STAGE")
            tvDeltaBig?.setTextColor(Color.parseColor("#FBBF24"))
        }

        stageMap?.invalidate()
    }

    private fun interpolateRivalTime(rivalRun: JSONObject, curDistKm: Double): Double? {
        val samples = rivalRun.optJSONArray("samples")
        if (samples != null && samples.length() >= 2) {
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
        val distKm = (TrackService.distanceKm - stageStartDistKm).coerceAtLeast(0.05)
        val allPts = TrackService.routePoints.toList()
        val allSpds = TrackService.routeSpeeds.toList()
        val startIdx = stageStartPointIdx.coerceIn(0, allPts.size)
        val pts = if (startIdx < allPts.size) allPts.subList(startIdx, allPts.size) else allPts.takeLast(2)
        val spdsSlice = if (startIdx < allSpds.size) allSpds.subList(startIdx, allSpds.size) else emptyList()
        val spds = if (spdsSlice.isNotEmpty()) spdsSlice else listOf(distKm / (totalSec / 3600.0))
        val maxSpd = maxOf(stageMaxSpeedKmh, spds.maxOrNull() ?: 0.0)
        val maxPt = stageMaxSpeedPt ?: pts.lastOrNull()

        // NO detenemos TrackService: la ruta general sigue activa e ininterrumpida
        isRecordingNewStage = false
        isAttackingStage = false
        liveStageDeltaText = ""

        val runObj = buildStageRunObject(totalSec, distKm, spds, pts, maxSpd, maxPt)

        if (isNewStage) {
            val inputName = EditText(this).apply { hint = tr("Nombre del Tramo", "Stage Name") }
            AlertDialog.Builder(this)
                .setTitle(tr("🏁 Guardar Nuevo Tramo", "🏁 Save New Stage"))
                .setView(inputName)
                .setPositiveButton(tr("Guardar", "Save")) { _, _ ->
                    val name = inputName.text.toString().trim().ifEmpty { "Tramo ${getStagesArray().length() + 1}" }
                    val sPt = pts.firstOrNull() ?: currentUserGeoPoint ?: GeoPoint(40.4168, -3.7038)
                    val ePt = pts.lastOrNull() ?: sPt
                    val rArray = JSONArray()
                    for (p in pts) rArray.put(JSONArray().put(p.latitude).put(p.longitude))

                    val stObj = JSONObject().apply {
                        put("id", System.currentTimeMillis())
                        put("name", name)
                        put("startLat", sPt.latitude)
                        put("startLon", sPt.longitude)
                        put("endLat", ePt.latitude)
                        put("endLon", ePt.longitude)
                        put("distanceKm", distKm)
                        put("roadPoints", rArray)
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
                list.sortBy { it.optDouble("timeSec", 999999.0) }
                val sortedRuns = JSONArray()
                list.forEach { sortedRuns.put(it) }
                st.put("runs", sortedRuns)
                stages.put(idx, st)
                saveStagesArray(stages)
                Toast.makeText(this, "🏁 ¡META! ${formatSecToMinSecTenths(totalSec)}", Toast.LENGTH_LONG).show()
                showStageRunDetailDialog(st, list.indexOf(runObj).coerceAtLeast(0), runObj)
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
        val bike = isActiveVehicleBike()
        val zParts = mutableListOf<String>()
        if (bike) {
            val z1 = spds.filter { it < 15.0 }
            val z2 = spds.filter { it >= 15.0 && it < 25.0 }
            val z3 = spds.filter { it >= 25.0 && it < 38.0 }
            val z4 = spds.filter { it >= 38.0 }
            if (z1.isNotEmpty()) zParts.add("🟢 <15: ${String.format("%.1f", z1.average())} km/h")
            if (z2.isNotEmpty()) zParts.add("🟡 15-25: ${String.format("%.1f", z2.average())} km/h")
            if (z3.isNotEmpty()) zParts.add("🟠 25-38: ${String.format("%.1f", z3.average())} km/h")
            if (z4.isNotEmpty()) zParts.add("🔴 >38: ${String.format("%.1f", z4.average())} km/h")
        } else {
            val z1 = spds.filter { it < 50.0 }
            val z2 = spds.filter { it >= 50.0 && it < 90.0 }
            val z3 = spds.filter { it >= 90.0 && it < 120.0 }
            val z4 = spds.filter { it >= 120.0 }
            if (z1.isNotEmpty()) zParts.add("🟢 <50: ${String.format("%.0f", z1.average())} km/h")
            if (z2.isNotEmpty()) zParts.add("🟡 50-90: ${String.format("%.0f", z2.average())} km/h")
            if (z3.isNotEmpty()) zParts.add("🟠 90-120: ${String.format("%.0f", z3.average())} km/h")
            if (z4.isNotEmpty()) zParts.add("🔴 >120: ${String.format("%.0f", z4.average())} km/h")
        }
        val heatZonesSummary = zParts.joinToString("  |  ").ifEmpty { "Media: ${String.format("%.1f", spds.average())} km/h" }

        val n = spds.size
        val s1Avg = if (n >= 3) spds.subList(0, n / 3).average() else spds.average()
        val s2Avg = if (n >= 3) spds.subList(n / 3, (2 * n) / 3).average() else spds.average()
        val s3Avg = if (n >= 3) spds.subList((2 * n) / 3, n).average() else spds.average()
        val sectorsSummary = "S1: ${String.format("%.0f", s1Avg)} km/h   •   S2: ${String.format("%.0f", s2Avg)} km/h   •   S3: ${String.format("%.0f", s3Avg)} km/h"

        val samplesJson = JSONArray()
        if (liveStageSamples.isNotEmpty()) {
            liveStageSamples.forEach { samplesJson.put(it) }
        } else {
            val allAlts = TrackService.routeAltitudes.toList()
            val startIdx = stageStartPointIdx.coerceIn(0, allAlts.size)
            val altsSlice = if (startIdx < allAlts.size) allAlts.subList(startIdx, allAlts.size) else emptyList()
            for (i in pts.indices) {
                val p = pts[i]
                val s = if (i < spds.size) spds[i] else spds.average()
                val alt = if (i < altsSlice.size) altsSlice[i] else TrackService.currentAltitudeM
                val t = (i.toDouble() / pts.size.coerceAtLeast(1)) * totalSec
                val d = (i.toDouble() / pts.size.coerceAtLeast(1)) * distKm
                samplesJson.put(JSONArray().put(p.latitude).put(p.longitude).put(s).put(t).put(d).put(alt))
            }
        }

        return JSONObject().apply {
            put("id", System.currentTimeMillis())
            put("carId", getActiveCarId())
            put("carName", getActiveCarName())
            put("isBike", bike)
            put("date", SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date()))
            put("timeSec", totalSec)
            put("distanceKm", distKm)
            put("avgSpeedKmh", spds.average())
            put("maxSpeedKmh", maxSpd)
            put("maxLatG", maxOf(stageMaxLatG, TrackService.maxLatG))
            put("maxBrakeG", maxOf(stageMaxBrakeG, TrackService.maxBrakeG))
            put("maxAccelG", maxOf(stageMaxAccelG, TrackService.maxAccelG))
            put("best0to100Sec", if (stageBest0to100 > 0.0) stageBest0to100 else TrackService.best0to100Sec)
            put("best60to100Sec", if (stageBest60to100 > 0.0) stageBest60to100 else TrackService.best60to100Sec)
            put("best80to120Sec", if (stageBest80to120 > 0.0) stageBest80to120 else TrackService.best80to120Sec)
            put("heatZonesSummary", heatZonesSummary)
            put("sectorsSummary", sectorsSummary)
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

            dynamicBox.addView(label("⚡ Delta Final: $sign${String.format(Locale.US, "%.2f", diffSec)} s", 16f, "#10B981", true).apply { setPadding(0, 14, 0, 8) })
            dynamicBox.addView(createSpeedGraphView(spdsA, runA.optString("carName"), spdsB, runB.optString("carName")))
            dynamicBox.addView(label("🔵 ${runA.optString("carName")}:\n${runA.optString("heatZonesSummary")}\n${runA.optString("sectorsSummary")}", 12f, "#38BDF8").apply { setPadding(0, 8, 0, 8) })
            dynamicBox.addView(label("🔴 ${runB.optString("carName")}:\n${runB.optString("heatZonesSummary")}\n${runB.optString("sectorsSummary")}", 12f, "#F43F5E").apply { setPadding(0, 4, 0, 8) })
        }

        spA.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { idxA = pos; refreshComparison() }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        spB.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { idxB = pos; refreshComparison() }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        box.addView(label("🔵 Vehículo 1:", 12f, "#38BDF8", true))
        box.addView(spA)
        box.addView(label("🔴 Vehículo 2:", 12f, "#F43F5E", true).apply { setPadding(0, 10, 0, 0) })
        box.addView(spB)
        box.addView(dynamicBox)
        scroll.addView(box)

        AlertDialog.Builder(this)
            .setTitle(tr("⚔️ Comparador de Telemetría", "⚔️ Telemetry Comparison"))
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
        val roadPts = stage?.optJSONArray("roadPoints")
        if (roadPts != null && roadPts.length() > 0) {
            for (i in 0 until roadPts.length()) {
                val pair = roadPts.getJSONArray(i)
                list.add(GeoPoint(pair.optDouble(0), pair.optDouble(1)))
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

    private fun extractStageRunAltitudes(run: JSONObject?): List<Double> {
        val list = mutableListOf<Double>()
        val samples = run?.optJSONArray("samples") ?: return list
        for (i in 0 until samples.length()) {
            val s = samples.getJSONArray(i)
            if (s.length() >= 6) list.add(s.optDouble(5, 0.0))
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

    // ==================== GARAJE CON DESPLEGABLE COCHE VS PATINETE / BICICLETA ====================

    private fun showAddCarDialog(onCreated: (() -> Unit)? = null) {
        var chosenPhotoB64 = ""
        var selectedType = "car"
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 32, 48, 16) }

        val typeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
        }
        typeRow.addView(TextView(this).apply {
            text = tr("Tipo:", "Type:")
            setPadding(0, 0, 16, 0)
        })
        val typeSpinner = Spinner(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf(
                tr("🚗 Coche / Moto (Combustible)", "🚗 Car / Moto (Fuel)"),
                tr("🚵 Patinete / Bicicleta", "🚵 Scooter / Bicycle")
            ))
        }
        typeRow.addView(typeSpinner)
        layout.addView(typeRow)

        val inputBrand = EditText(this).apply { hint = "Ej. Ford, Orbea, Xiaomi..." }
        val inputModel = EditText(this).apply { hint = "Ej. Fiesta ST, Oiz, Pro 2..." }
        val tvConsPrompt = TextView(this).apply { text = tr("Consumo estimado (L/100km):", "Est. Consumption (L/100km):"); setPadding(0, 14, 0, 0) }
        val inputCons = EditText(this).apply { setText("6.8"); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }

        typeSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                selectedType = if (pos == 1) "bike" else "car"
                tvConsPrompt.visibility = if (pos == 1) View.GONE else View.VISIBLE
                inputCons.visibility = if (pos == 1) View.GONE else View.VISIBLE
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        val imgPreview = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 240).apply { topMargin = 16; bottomMargin = 8 }
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            visibility = View.GONE
        }
        val btnPhoto = modernButton(tr("📷 Elegir foto del vehículo", "📷 Choose vehicle photo"), "#1E293B", "#38BDF8") {
            pickCarPhoto { b64 ->
                chosenPhotoB64 = b64
                decodeBase64Bitmap(b64)?.let {
                    imgPreview.setImageBitmap(it)
                    imgPreview.visibility = View.VISIBLE
                }
            }
        }

        layout.addView(TextView(this).apply { text = tr("Marca:", "Brand:") })
        layout.addView(inputBrand)
        layout.addView(TextView(this).apply { text = tr("Modelo:", "Model:"); setPadding(0, 14, 0, 0) })
        layout.addView(inputModel)
        layout.addView(tvConsPrompt)
        layout.addView(inputCons)
        layout.addView(imgPreview)
        layout.addView(btnPhoto)

        AlertDialog.Builder(this)
            .setTitle(tr("Añadir Vehículo", "Add Vehicle"))
            .setView(layout)
            .setPositiveButton(tr("Guardar", "Save")) { _, _ ->
                val brand = inputBrand.text.toString().trim().ifEmpty { "Mi" }
                val model = inputModel.text.toString().trim().ifEmpty { if (selectedType == "bike") "Bici" else "Coche" }
                val estCons = if (selectedType == "bike") 0.0 else (parseDoubleSafe(inputCons.text.toString()).takeIf { it > 0.0 } ?: 6.8)
                val newId = System.currentTimeMillis()
                val arr = getCarsArray()
                arr.put(JSONObject().apply {
                    put("id", newId)
                    put("type", selectedType)
                    put("brand", brand)
                    put("model", model)
                    put("estConsumption", estCons)
                    put("photoBase64", chosenPhotoB64)
                })
                saveCarsArray(arr)
                setActiveCarId(newId)
                selectedGarageCarId = newId
                selectedAchievementCarId = newId
                refreshActiveCarSpinner(); refreshRecentFilterSpinner()
                updateLiveUI()
                onCreated?.invoke()
            }
            .setNegativeButton(tr("Cancelar", "Cancel"), null)
            .show()
    }

    private fun showEditCarDialog(carIndex: Int, carObj: JSONObject) {
        var chosenPhotoB64 = carObj.optString("photoBase64", "")
        var selectedType = carObj.optString("type", "car")
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 32, 48, 16) }

        val typeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf(
                tr("🚗 Coche / Moto (Combustible)", "🚗 Car / Moto (Fuel)"),
                tr("🚵 Patinete / Bicicleta", "🚵 Scooter / Bicycle")
            ))
            setSelection(if (selectedType == "bike") 1 else 0)
        }
        layout.addView(typeSpinner)

        val inputBrand = EditText(this).apply { setText(carObj.optString("brand", "")) }
        val inputModel = EditText(this).apply { setText(carObj.optString("model", "")) }
        val tvConsPrompt = TextView(this).apply { text = tr("Consumo estimado (L/100km):", "Est. Consumption (L/100km):"); setPadding(0, 14, 0, 0) }
        val inputCons = EditText(this).apply {
            setText(carObj.optDouble("estConsumption", 6.8).toString())
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }

        typeSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                selectedType = if (pos == 1) "bike" else "car"
                tvConsPrompt.visibility = if (pos == 1) View.GONE else View.VISIBLE
                inputCons.visibility = if (pos == 1) View.GONE else View.VISIBLE
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        val imgPreview = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 240).apply { topMargin = 16; bottomMargin = 8 }
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            val bmp = decodeBase64Bitmap(chosenPhotoB64)
            if (bmp != null) { setImageBitmap(bmp); visibility = View.VISIBLE } else visibility = View.GONE
        }
        val btnPhoto = modernButton(tr("📷 Cambiar foto", "📷 Change photo"), "#1E293B", "#38BDF8") {
            pickCarPhoto { b64 ->
                chosenPhotoB64 = b64
                decodeBase64Bitmap(b64)?.let {
                    imgPreview.setImageBitmap(it)
                    imgPreview.visibility = View.VISIBLE
                }
            }
        }

        layout.addView(TextView(this).apply { text = tr("Marca:", "Brand:") })
        layout.addView(inputBrand)
        layout.addView(TextView(this).apply { text = tr("Modelo:", "Model:"); setPadding(0, 14, 0, 0) })
        layout.addView(inputModel)
        layout.addView(tvConsPrompt)
        layout.addView(inputCons)
        layout.addView(imgPreview)
        layout.addView(btnPhoto)

        val carId = carObj.getLong("id")
        AlertDialog.Builder(this)
            .setTitle(tr("Editar Vehículo", "Edit Vehicle"))
            .setView(layout)
            .setPositiveButton(tr("Guardar", "Save")) { _, _ ->
                val newBrand = inputBrand.text.toString().trim().ifEmpty { "Mi" }
                val newModel = inputModel.text.toString().trim().ifEmpty { "Vehículo" }
                val newCons = if (selectedType == "bike") 0.0 else (parseDoubleSafe(inputCons.text.toString()).takeIf { it > 0.0 } ?: 6.8)
                carObj.put("type", selectedType).put("brand", newBrand).put("model", newModel).put("estConsumption", newCons).put("photoBase64", chosenPhotoB64)
                val cars = getCarsArray()
                cars.put(carIndex, carObj)
                saveCarsArray(cars)

                val trips = getTripsArray()
                for (i in 0 until trips.length()) {
                    val tr = trips.getJSONObject(i)
                    if (tr.optLong("carId", -1L) == carId) {
                        tr.put("carName", "$newBrand $newModel")
                        tr.put("isBike", selectedType == "bike")
                    }
                }
                getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putString("history_json", trips.toString()).apply()
                refreshActiveCarSpinner(); refreshRecentFilterSpinner(); renderGarageSection(); updateLiveUI()
            }
            .setNeutralButton(tr("Borrar", "Delete")) { _, _ ->
                val cars = getCarsArray()
                val updated = JSONArray()
                for (i in 0 until cars.length()) if (i != carIndex) updated.put(cars.getJSONObject(i))
                saveCarsArray(updated)
                if (selectedGarageCarId == carId) selectedGarageCarId = -1L
                if (getActiveCarId() == carId) setActiveCarId(if (updated.length() > 0) updated.getJSONObject(0).getLong("id") else -1L)
                refreshActiveCarSpinner(); refreshRecentFilterSpinner(); renderGarageSection(); updateLiveUI()
            }
            .setNegativeButton(tr("Cancelar", "Cancel"), null)
            .show()
    }

    private fun renderGarageSection() {
        val container = viewGarageContainer ?: return
        container.removeAllViews()

        createOneTimeTipCard(
            "seen_tip_garage",
            "Tu Garaje Personal", "Your Personal Garage",
            "Puedes añadir tanto Coches como Patinetes/Bicicletas. En modo Bici/Patinete se ocultan los gastos de gasolina y el mapa de calor se adapta a velocidades MTB.",
            "You can add both Cars and Scooters/Bikes. In Bike/Scooter mode, fuel expenses are hidden and the heatmap adapts to MTB speeds."
        )?.let { container.addView(it) }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 20 }
        }
        topRow.addView(label(tr("GARAJE", "GARAGE"), 18f, "#F8FAFC", true).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        topRow.addView(modernButton(tr("+ Añadir Vehículo", "+ Add Vehicle"), "#10B981", "#0B0F19") { showAddCarDialog { renderGarageSection() } })
        container.addView(topRow)

        val cars = getCarsArray()
        if (cars.length() == 0) {
            container.addView(label(tr("Añade tu primer vehículo arriba.", "Add your first vehicle above."), 14f, "#94A3B8"))
            return
        }
        if (selectedGarageCarId == -1L) selectedGarageCarId = getActiveCarId().takeIf { it != -1L } ?: cars.getJSONObject(0).getLong("id")
        val allTrips = getTripsArray()

        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            val cId = c.getLong("id")
            val isBike = c.optString("type", "car") == "bike"
            val brand = c.optString("brand")
            val model = c.optString("model")
            val estCons = c.optDouble("estConsumption", 6.8)
            val photoB64 = c.optString("photoBase64", "")
            var carKm = 0.0; var carCost = 0.0; var carLiters = 0.0; var carMaxSpd = 0.0

            for (t in 0 until allTrips.length()) {
                val tr = allTrips.getJSONObject(t)
                if (tr.optLong("carId", -1L) == cId) {
                    val d = tr.optDouble("distanceKm", 0.0)
                    val s = tr.optDouble("maxSpeedKmh", 0.0)
                    val l = (d / 100.0) * tr.optDouble("consumption", estCons)
                    carKm += d; carLiters += l; carCost += l * tr.optDouble("fuelPrice", 1.55)
                    if (s > carMaxSpd) carMaxSpd = s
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
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 16 }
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
                val placeholder = label(if (isBike) "🚵" else "🚘", 24f, "#38BDF8", true).apply {
                    gravity = Gravity.CENTER
                    background = roundedBox("#0F172A", 22f, "#26334D")
                    layoutParams = LinearLayout.LayoutParams(180, 120).apply { rightMargin = 20 }
                    setOnClickListener { showEditCarDialog(i, c) }
                }
                folderCard.addView(placeholder)
            }

            val infoCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val badgeIcon = if (isBike) "🚵" else "🚗"
            head.addView(label("$badgeIcon $brand $model", 16f, if (isSel) "#38BDF8" else "#F8FAFC", true).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            head.addView(modernButton("✏️", "#334155", "#F8FAFC") { showEditCarDialog(i, c) }.apply { setPadding(18, 8, 18, 8) })
            infoCol.addView(head)

            if (isBike) {
                infoCol.addView(label(tr("Modo Patinete / Bicicleta (Mapa Calor MTB)", "Scooter / Bike Mode (MTB Heatmap)"), 12f, "#94A3B8").apply { setPadding(0, 6, 0, 2) })
                infoCol.addView(label("${String.format("%.1f", carKm)} km   •   📍 ${tr("Punta", "Peak")}: ${String.format("%.0f", carMaxSpd)} km/h", 13f, "#10B981", true))
            } else {
                infoCol.addView(label("${String.format("%.1f", estCons)} L/100km  •  ${String.format("%.0f", carKm)} km", 12f, "#94A3B8").apply { setPadding(0, 6, 0, 2) })
                infoCol.addView(label("${String.format("%.1f", carLiters)} L   •   ${String.format("%.2f", carCost)} €", 13f, "#10B981", true))
            }

            folderCard.addView(infoCol)
            container.addView(folderCard)
        }

        val selCar = (0 until cars.length()).map { cars.getJSONObject(it) }.firstOrNull { it.getLong("id") == selectedGarageCarId } ?: cars.getJSONObject(0)
        val selName = "${selCar.optString("brand")} ${selCar.optString("model")}"
        container.addView(label("📂 ${selName.uppercase()}", 14f, "#38BDF8", true).apply { setPadding(4, 20, 4, 14) })

        var count = 0
        for (i in 0 until allTrips.length()) {
            val item = allTrips.getJSONObject(i)
            if (item.optLong("carId", -1L) == selectedGarageCarId) {
                count++
                container.addView(createTripHistoryCard(i, item, item.optLong("id", -2L) == highlightedTripId) { renderGarageSection() })
            }
        }
        highlightedTripId = -1L
        if (count == 0) container.addView(label(tr("Sin rutas registradas.", "No trips recorded."), 13f, "#64748B"))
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
        val container = viewAchievementsContainer ?: return
        container.removeAllViews()
        val cars = getCarsArray()
        val allTrips = getTripsArray()

        container.addView(label(tr("🔥 PODIUM Y TOP 5 VELOCIDAD PUNTA", "🔥 PODIUM & TOP 5 PEAK SPEED"), 16f, "#F43F5E", true).apply { setPadding(0, 0, 0, 14) })

        val allRanked = mutableListOf<Pair<Int, JSONObject>>()
        for (i in 0 until allTrips.length()) {
            val trObj = allTrips.getJSONObject(i)
            if (trObj.optDouble("maxSpeedKmh", 0.0) > 0.0) {
                allRanked.add(Pair(i, trObj))
            }
        }
        val topRecords = allRanked.sortedByDescending { it.second.optDouble("maxSpeedKmh", 0.0) }.take(5)

        if (topRecords.isEmpty()) {
            container.addView(label(tr("Sin récords todavía.", "No records yet."), 13f, "#64748B").apply { setPadding(0, 0, 0, 20) })
        } else {
            val podiumCard = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.BOTTOM
                background = roundedBox("#111827", 30f, "#26334D")
                setPadding(16, 28, 16, 20)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 18 }
            }

            fun createPodiumPillar(rank: Int, recPair: Pair<Int, JSONObject>?, medal: String, stepBg: String, borderHex: String, stepHeightPx: Int): View {
                val col = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(6, 0, 6, 0) }
                }
                if (recPair != null) {
                    val tIdx = recPair.first
                    val tObj = recPair.second
                    val spd = tObj.optDouble("maxSpeedKmh", 0.0)
                    val cName = tObj.optString("carName", "Vehículo")
                    val shortDate = tObj.optString("date", "").take(10)

                    col.addView(label(medal, if (rank == 1) 24f else 19f, borderHex, true).apply { gravity = Gravity.CENTER })
                    col.addView(label("${String.format("%.0f", spd)} km/h", if (rank == 1) 18f else 15f, borderHex, true).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, 2, 0, 2)
                    })
                    col.addView(label(cName, 11f, "#F8FAFC", true).apply {
                        gravity = Gravity.CENTER
                        maxLines = 1
                        setPadding(4, 0, 4, 8)
                    })

                    val stepBox = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        background = roundedBox(stepBg, 20f, borderHex, if (rank == 1) 4 else 2)
                        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, stepHeightPx)
                        setOnClickListener {
                            selectedGarageCarId = tObj.optLong("carId", -1L)
                            highlightedTripId = tObj.optLong("id", -1L)
                            showSection(1)
                            showTripMapAndEditDialog(tIdx, tObj) { renderGarageSection() }
                        }
                    }
                    stepBox.addView(label("#$rank", if (rank == 1) 22f else 18f, "#F8FAFC", true).apply { gravity = Gravity.CENTER })
                    stepBox.addView(label(shortDate, 10f, "#94A3B8").apply { gravity = Gravity.CENTER })
                    col.addView(stepBox)
                } else {
                    val emptyStep = LinearLayout(this).apply {
                        gravity = Gravity.CENTER
                        background = roundedBox("#0F172A", 20f, "#1E293B")
                        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, stepHeightPx)
                    }
                    emptyStep.addView(label("—", 16f, "#475569", true))
                    col.addView(emptyStep)
                }
                return col
            }

            podiumCard.addView(createPodiumPillar(2, topRecords.getOrNull(1), "🥈", "#1E293B", "#CBD5E1", 130))
            podiumCard.addView(createPodiumPillar(1, topRecords.getOrNull(0), "👑 🥇", "#1E293B", "#FBBF24", 180))
            podiumCard.addView(createPodiumPillar(3, topRecords.getOrNull(2), "🥉", "#1E293B", "#FB923C", 105))
            container.addView(podiumCard)

            topRecords.forEachIndexed { idx, pair ->
                val tripIdx = pair.first
                val trip = pair.second
                val medalBadge = when (idx) { 0 -> "🥇 #1"; 1 -> "🥈 #2"; 2 -> "🥉 #3"; else -> "#${idx + 1}" }
                val recCard = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = roundedBox(if (idx == 0) "#1E293B" else "#161F30", 26f, if (idx == 0) "#FBBF24" else "#26334D")
                    setPadding(24, 18, 24, 18)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
                    setOnClickListener {
                        selectedGarageCarId = trip.optLong("carId", -1L)
                        highlightedTripId = trip.optLong("id", -1L)
                        showSection(1)
                        showTripMapAndEditDialog(tripIdx, trip) { renderGarageSection() }
                    }
                }
                recCard.addView(label(medalBadge, 17f, "#FBBF24", true).apply { setPadding(0, 0, 22, 0) })
                val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
                col.addView(label("${trip.optString("carName", "Vehículo")} — ${String.format("%.0f", trip.optDouble("maxSpeedKmh", 0.0))} km/h", 15f, "#F8FAFC", true))
                col.addView(label("${trip.optString("date")} • ${String.format("%.2f", trip.optDouble("distanceKm", 0.0))} km • Media: ${String.format("%.1f", trip.optDouble("avgSpeedKmh", 0.0))} km/h", 12f, "#38BDF8"))
                recCard.addView(col)
                container.addView(recCard)
            }
        }

        if (cars.length() == 0) return
        container.addView(label(tr("TROFEOS DEL VEHÍCULO:", "VEHICLE TROPHIES:"), 12f, "#94A3B8", true).apply { setPadding(0, 20, 0, 8) })

        val carNames = mutableListOf<String>()
        val carIds = mutableListOf<Long>()
        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            carIds.add(c.getLong("id"))
            val ic = if (c.optString("type", "car") == "bike") "🚵" else "🚗"
            carNames.add("$ic ${c.optString("brand")} ${c.optString("model")}")
        }
        if (selectedAchievementCarId == -1L || !carIds.contains(selectedAchievementCarId)) {
            selectedAchievementCarId = getActiveCarId().takeIf { carIds.contains(it) } ?: carIds[0]
        }

        val achSpinner = Spinner(this).apply {
            adapter = createModernSpinnerAdapter(carNames)
            setSelection(carIds.indexOf(selectedAchievementCarId).coerceAtLeast(0))
            background = roundedBox("#161F30", 24f, "#26334D")
            setPadding(20, 14, 20, 14)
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
        container.addView(achSpinner)
        container.addView(trophiesBox)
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

        container.addView(label(tr("🛣️ DISTANCIA", "🛣️ DISTANCE"), 13f, "#10B981", true).apply { setPadding(0, 6, 0, 10) })
        for ((target, title, isCum) in kmTrophiesList) {
            val cur = if (isCum) totalCumKm else maxSingleKm
            container.addView(createTrophyCard("${String.format("%.0f", target)} km — $title", "${String.format("%.1f", cur)} / ${String.format("%.0f", target)} km", cur >= target))
        }

        container.addView(label(tr("⚡ VELOCIDAD PUNTA", "⚡ TOP SPEED"), 13f, "#38BDF8", true).apply { setPadding(0, 20, 0, 10) })
        for ((target, title) in speedTrophiesList) {
            container.addView(createTrophyCard("${String.format("%.0f", target)} km/h — $title", "${String.format("%.0f", maxCarSpd)} / ${String.format("%.0f", target)} km/h", maxCarSpd >= target))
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
        card.addView(label(if (unlocked) "🏆" else "🔒", 20f, "#FFFFFF").apply { setPadding(0, 0, 18, 0) })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        col.addView(label(titleText, 14f, if (unlocked) "#FBBF24" else "#94A3B8", true))
        col.addView(label(subText, 12f, if (unlocked) "#10B981" else "#64748B"))
        card.addView(col)
        return card
    }

    // ==================== PERFIL Y GASTO MENSUAL ====================

    private fun renderProfileSection() {
        val container = viewProfileContainer ?: return
        container.removeAllViews()
        val cars = getCarsArray()
        val allTrips = getTripsArray()

        var totalKm = 0.0; var maxSpdUser = 0.0; var totalCost = 0.0; var totalLiters = 0.0
        for (i in 0 until allTrips.length()) {
            val tr = allTrips.getJSONObject(i)
            val d = tr.optDouble("distanceKm", 0.0)
            val s = tr.optDouble("maxSpeedKmh", 0.0)
            val bike = tr.optBoolean("isBike", isCarBike(tr.optLong("carId", -1L)))
            val l = if (bike) 0.0 else (d / 100.0) * tr.optDouble("consumption", 0.0)
            totalKm += d; totalLiters += l; totalCost += if (bike) 0.0 else l * tr.optDouble("fuelPrice", 0.0)
            if (s > maxSpdUser) maxSpdUser = s
        }

        val rowA = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        createMetricCardWithTitle(rowA, tr("KM TOTALES", "TOTAL KM"), "${String.format("%.1f", totalKm)} km", "#38BDF8")
        createMetricCardWithTitle(rowA, tr("RÉCORD", "RECORD"), "${String.format("%.0f", maxSpdUser)} km/h", "#F43F5E")
        container.addView(rowA)

        val rowB = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        createMetricCardWithTitle(rowB, tr("VEHÍCULOS", "VEHICLES"), "${cars.length()}", "#F8FAFC")
        createMetricCardWithTitle(rowB, tr("GASTO TOTAL", "TOTAL SPENT"), "${String.format("%.2f", totalCost)} € (${String.format("%.1f", totalLiters)} L)", "#10B981")
        container.addView(rowB)

        val monthCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(24, 22, 24, 22)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 20; bottomMargin = 20 }
        }
        monthCard.addView(label(tr("📅 GASTO MENSUAL", "📅 MONTHLY EXPENSES"), 14f, "#FBBF24", true).apply { setPadding(0, 0, 0, 12) })

        val filterRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val yearSpinner = Spinner(this).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 12 } }
        val monthSpinner = Spinner(this).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        filterRow.addView(yearSpinner); filterRow.addView(monthSpinner)

        val tvMonthSummary = label("", 14f, "#F8FAFC").apply { setPadding(0, 16, 0, 4) }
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
                    val bike = tr.optBoolean("isBike", isCarBike(tr.optLong("carId", -1L)))
                    val l = if (bike) 0.0 else (d / 100.0) * tr.optDouble("consumption", 0.0)
                    mKm += d; mLit += l; mCost += if (bike) 0.0 else l * tr.optDouble("fuelPrice", 0.0); mCnt++
                }
            }
            tvMonthSummary.text = "$mCnt ${tr("rutas", "trips")}   •   ${String.format("%.1f", mKm)} km   •   ${String.format("%.1f", mLit)} L   •   ${String.format("%.2f", mCost)} €"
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
        container.addView(monthCard)

        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            val cId = c.getLong("id")
            val isBike = c.optString("type", "car") == "bike"
            var cKm = 0.0; var cCost = 0.0; var cLit = 0.0; var cMax = 0.0
            for (t in 0 until allTrips.length()) {
                val tr = allTrips.getJSONObject(t)
                if (tr.optLong("carId", -1L) == cId) {
                    val d = tr.optDouble("distanceKm", 0.0)
                    val s = tr.optDouble("maxSpeedKmh", 0.0)
                    val l = if (isBike) 0.0 else (d / 100.0) * tr.optDouble("consumption", 0.0)
                    cKm += d; cLit += l; cCost += if (isBike) 0.0 else l * tr.optDouble("fuelPrice", 0.0)
                    if (s > cMax) cMax = s
                }
            }
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedBox("#161F30", 24f, "#26334D")
                setPadding(22, 16, 22, 16)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
            }
            val ic = if (isBike) "🚵" else "🚗"
            card.addView(label("$ic ${c.optString("brand")} ${c.optString("model")}", 15f, "#F8FAFC", true))
            val subTxt = if (isBike) {
                "${String.format("%.1f", cKm)} km  •  📍 ${tr("Punta", "Peak")}: ${String.format("%.0f", cMax)} km/h"
            } else {
                "${String.format("%.1f", cKm)} km  •  ${String.format("%.1f", cLit)} L  •  ${String.format("%.0f", cMax)} km/h  •  ${String.format("%.2f", cCost)} €"
            }
            card.addView(label(subTxt, 13f, "#10B981"))
            container.addView(card)
        }
    }

    // ==================== AJUSTES ====================

    private fun buildBackupJsonString(): String {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        return JSONObject().apply {
            put("app", "RutaCost")
            put("version", 2026)
            put("cars", JSONArray(prefs.getString("cars_json", "[]")))
            put("trips", JSONArray(prefs.getString("history_json", "[]")))
            put("stages", JSONArray(prefs.getString("stages_json", "[]")))
            put("savedPlaces", JSONArray(prefs.getString("saved_places_json", "[]")))
            put("activeCarId", prefs.getLong("active_car_id", -1L))
        }.toString(2)
    }

    private fun restoreFromBackupJsonString(jsonStr: String): Boolean {
        return try {
            val root = JSONObject(jsonStr)
            val cars = root.optJSONArray("cars") ?: JSONArray()
            val trips = root.optJSONArray("trips") ?: JSONArray()
            val stages = root.optJSONArray("stages") ?: JSONArray()
            val savedPlaces = root.optJSONArray("savedPlaces") ?: JSONArray()
            val activeId = root.optLong("activeCarId", -1L)
            getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit()
                .putString("cars_json", cars.toString())
                .putString("history_json", trips.toString())
                .putString("stages_json", stages.toString())
                .putString("saved_places_json", savedPlaces.toString())
                .putLong("active_car_id", activeId)
                .apply()
            refreshActiveCarSpinner()
            refreshRecentFilterSpinner()
            Toast.makeText(this, tr("✅ Datos restaurados", "✅ Data restored"), Toast.LENGTH_LONG).show()
            true
        } catch (e: Exception) {
            Toast.makeText(this, tr("❌ Archivo no válido", "❌ Invalid file"), Toast.LENGTH_LONG).show()
            false
        }
    }

    private fun renderSettingsSection() {
        val container = viewSettingsContainer ?: return
        container.removeAllViews()
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)

        val backupCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(24, 22, 24, 22)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 18 }
        }
        backupCard.addView(label(tr("💾 COPIA DE SEGURIDAD", "💾 BACKUP & RESTORE"), 15f, "#38BDF8", true).apply { setPadding(0, 0, 0, 14) })

        backupCard.addView(modernButton(tr("📤 Exportar Guardado (.json)", "📤 Export Backup (.json)"), "#10B981", "#0B0F19") {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
                putExtra(Intent.EXTRA_TITLE, "RutaCost_Backup_${SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())}.json")
            }
            startActivityForResult(intent, REQ_EXPORT_JSON)
        }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 } })

        backupCard.addView(modernButton(tr("📥 Importar Guardado (.json)", "📥 Import Backup (.json)"), "#38BDF8", "#0B0F19") {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            startActivityForResult(intent, REQ_IMPORT_JSON)
        }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 } })

        backupCard.addView(modernButton(tr("📋 Portapapeles", "📋 Clipboard"), "#334155", "#F8FAFC") {
            val input = EditText(this).apply { hint = "JSON..."; maxLines = 5 }
            AlertDialog.Builder(this)
                .setTitle(tr("Portapapeles", "Clipboard"))
                .setView(input)
                .setPositiveButton(tr("Importar", "Import")) { _, _ -> restoreFromBackupJsonString(input.text.toString()) }
                .setNeutralButton(tr("Copiar actual", "Copy current")) { _, _ ->
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("RutaCostBackup", buildBackupJsonString()))
                    Toast.makeText(this, tr("✅ Copiado", "✅ Copied"), Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton(tr("Cerrar", "Close"), null)
                .show()
        })
        container.addView(backupCard)

        val prefsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(24, 22, 24, 22)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 18 }
        }
        prefsCard.addView(label(tr("🌐 IDIOMA, MAPA Y AYUDAS", "🌐 LANGUAGE, MAP & TUTORIALS"), 15f, "#FBBF24", true).apply { setPadding(0, 0, 0, 12) })

        val langSpinner = Spinner(this).apply {
            adapter = createModernSpinnerAdapter(listOf("🇪🇸 Español", "🇬🇧 English"))
            setSelection(if (isEn) 1 else 0)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    val newEn = (pos == 1)
                    if (newEn != isEn) {
                        isEn = newEn
                        prefs.edit().putInt("app_lang_idx", pos).apply()
                        rebuildEntireUI(5)
                    }
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        prefsCard.addView(langSpinner)

        val btnDarkMap = modernButton(
            if (isDarkMap) tr("🌙 Mapa en Modo Oscuro: ACTIVADO", "🌙 Dark Mode Map: ON")
            else tr("☀️ Mapa en Modo Claro: ACTIVADO", "☀️ Light Mode Map: ON"),
            if (isDarkMap) "#1E293B" else "#38BDF8",
            if (isDarkMap) "#38BDF8" else "#0B0F19"
        ) {
            isDarkMap = !isDarkMap
            prefs.edit().putBoolean("map_dark_mode", isDarkMap).apply()
            applyMapDarkMode(mapView)
            applyMapDarkMode(stageMap)
            renderSettingsSection()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
        }
        prefsCard.addView(btnDarkMap)

        prefsCard.addView(modernButton(
            tr("💡 Reactivar textos de ayuda / tutoriales", "💡 Re-enable help texts / tutorials"),
            "#1E293B", "#F8FAFC"
        ) {
            prefs.edit()
                .putBoolean("seen_tip_map", false)
                .putBoolean("seen_tip_garage", false)
                .putBoolean("seen_tip_stages", false)
                .putBoolean("seen_tip_ach", false)
                .apply()
            Toast.makeText(this, tr("✅ Tutoriales reactivados", "✅ Tutorials re-enabled"), Toast.LENGTH_SHORT).show()
        })
        container.addView(prefsCard)

        val aboutCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 28f, "#26334D")
            setPadding(24, 22, 24, 22)
        }
        aboutCard.addView(label(tr("ℹ️ ACERCA DE RUTACOST + ANDROID AUTO", "ℹ️ ABOUT RUTACOST + ANDROID AUTO"), 15f, "#10B981", true))
        aboutCard.addView(label(
            tr("Compatible con Android Auto: conecta el móvil al coche para ver velocidad, punta, media, distancia y Delta en la consola del vehículo.",
               "Android Auto compatible: connect your phone to your car to see live speed, peak, average, distance and Delta on your car display."),
            13f, "#CBD5E1"
        ).apply { setPadding(0, 8, 0, 18) })

        val signatureBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundedBox("#0F172A", 22f, "#38BDF8")
            setPadding(20, 18, 20, 18)
        }
        signatureBox.addView(label("Autor: @Alheoc", 15f, "#38BDF8", true).apply { gravity = Gravity.CENTER })
        signatureBox.addView(label("Alejandro Herrera", 14f, "#F8FAFC", true).apply { gravity = Gravity.CENTER; setPadding(0, 2, 0, 14) })

        val btnToggleUI = modernButton(
            if (isModernHud) tr("✨ Interfaz: Cockpit HUD 2026 (ON) — Toca para Clásica", "✨ UI: Cockpit HUD 2026 (ON) — Tap for Classic")
            else tr("📟 Interfaz: Clásica (OFF) — Toca para Cockpit HUD 2026", "📟 UI: Classic (OFF) — Tap for Cockpit HUD 2026"),
            if (isModernHud) "#10B981" else "#F59E0B",
            "#0B0F19"
        ) {
            isModernHud = !isModernHud
            prefs.edit().putBoolean("ui_modern_hud", isModernHud).apply()
            rebuildEntireUI(0)
        }
        signatureBox.addView(btnToggleUI)
        aboutCard.addView(signatureBox)

        container.addView(aboutCard)
    }

    // ==================== RUTA NORMAL E HISTORIAL ====================

    private fun toggleTracking() {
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

    private fun updateButtonState(tracking: Boolean) {
        if (tracking) {
            btnStartStop?.text = if (isModernHud) tr("⏹ FINALIZAR RUTA", "⏹ STOP ROUTE") else tr("⏹ FINALIZAR Y GUARDAR", "⏹ FINISH & SAVE")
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

    private fun updateLiveUI() {
        val dist = TrackService.distanceKm
        val sec = TrackService.activeDurationSec
        val avg = if (sec > 5) (dist / (sec / 3600.0)) else 0.0
        val bike = isActiveVehicleBike()
        val cons = if (bike) 0.0 else parseDoubleSafe(etConsumption?.text?.toString() ?: "6.8")
        val price = if (bike) 0.0 else parseDoubleSafe(etFuelPrice?.text?.toString() ?: "1.55")
        val lit = (dist / 100.0) * cons

        tvSpeed?.text = if (isModernHud) String.format("%.0f", TrackService.currentSpeedKmh) else "${String.format("%.0f", TrackService.currentSpeedKmh)} km/h"
        tvMaxSpeed?.text = "${String.format("%.0f", TrackService.maxSpeedKmh)} km/h"
        tvAvgSpeed?.text = "${String.format("%.1f", avg)} km/h"
        tvDistance?.text = "${String.format("%.2f", dist)} km (${String.format("%02d:%02d", sec / 60, sec % 60)})"

        if (bike) {
            tvCostTitleHud?.visibility = View.GONE
            tvCost?.visibility = View.GONE
            classicInputsCard?.visibility = View.GONE
        } else {
            tvCostTitleHud?.visibility = View.VISIBLE
            tvCost?.visibility = View.VISIBLE
            classicInputsCard?.visibility = View.VISIBLE
            tvCost?.text = if (isModernHud) "${String.format("%.2f", lit * price)} € (${String.format("%.1f", lit)}L)" else "${String.format("%.2f", lit * price)} €   •   ${String.format("%.2f", lit)} L"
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
                    tr("⏸ PAUSA MANUAL (Pulsa Reanudar para continuar)", "⏸ MANUAL PAUSE (Tap Resume to continue)")
                }
            } else {
                btnPauseResume?.text = tr("⏸ Pausa", "⏸ Pause")
                btnPauseResume?.background = roundedBox("#F59E0B", 24f)
                tvPauseBanner?.visibility = View.GONE
            }
        }

        TrackService.currentGeoPoint?.let { currentUserGeoPoint = it }
        if (TrackService.isTracking && TrackService.routePoints.isNotEmpty()) {
            mapView?.controller?.setCenter(TrackService.routePoints.last())
        }
        mapView?.invalidate()
    }

    private fun saveCurrentTripAndCheckAchievements(): List<String> {
        val dist = TrackService.distanceKm
        val sec = TrackService.activeDurationSec
        val avg = if (sec > 5) (dist / (sec / 3600.0)) else 0.0
        val activeId = getActiveCarId()
        val bike = isCarBike(activeId)
        val cons = if (bike) 0.0 else parseDoubleSafe(etConsumption?.text?.toString() ?: "6.8")
        val price = if (bike) 0.0 else parseDoubleSafe(etFuelPrice?.text?.toString() ?: "1.55")
        val carName = getActiveCarName()

        val oldHistory = getTripsArray()
        val before = getUnlockedTrophyTitlesForCar(activeId, oldHistory)
        val maxPt = TrackService.maxSpeedPoint ?: TrackService.routePoints.lastOrNull()
        val now = Date()

        val tripJson = JSONObject().apply {
            put("id", System.currentTimeMillis())
            put("carId", activeId)
            put("carName", carName)
            put("isBike", bike)
            put("date", SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(now))
            put("monthYear", SimpleDateFormat("MM/yyyy", Locale.getDefault()).format(now))
            put("distanceKm", dist)
            put("durationSec", sec)
            put("avgSpeedKmh", avg)
            put("maxSpeedKmh", TrackService.maxSpeedKmh)
            put("maxLatG", TrackService.maxLatG)
            put("maxBrakeG", TrackService.maxBrakeG)
            put("maxAccelG", TrackService.maxAccelG)
            put("best0to100Sec", TrackService.best0to100Sec)
            put("best60to100Sec", TrackService.best60to100Sec)
            put("best80to120Sec", TrackService.best80to120Sec)
            put("consumption", cons)
            put("fuelPrice", price)
            if (maxPt != null) { put("maxSpeedLat", maxPt.latitude); put("maxSpeedLon", maxPt.longitude) }
            val pts = JSONArray()
            for (i in TrackService.routePoints.indices) {
                val pt = TrackService.routePoints[i]
                val spd = if (i < TrackService.routeSpeeds.size) TrackService.routeSpeeds[i] else avg
                val alt = if (i < TrackService.routeAltitudes.size) TrackService.routeAltitudes[i] else 0.0
                pts.put(JSONArray().put(pt.latitude).put(pt.longitude).put(spd).put(alt))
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
        val container = recentHistoryContainer ?: return
        container.removeAllViews()
        val arr = getTripsArray()
        var count = 0
        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            if (recentFilterCarId == -1L || item.optLong("carId", -1L) == recentFilterCarId) {
                count++
                container.addView(createTripHistoryCard(i, item, false) { renderRecentHistory() })
            }
        }
        if (count == 0) container.addView(label(tr("Sin trayectos todavía.", "No trips yet."), 13f, "#64748B"))
    }

    private fun createTripHistoryCard(index: Int, item: JSONObject, isHighlighted: Boolean, onChanged: () -> Unit): View {
        val dist = item.optDouble("distanceKm", 0.0)
        val maxSpd = item.optDouble("maxSpeedKmh", 0.0)
        val avgSpd = item.optDouble("avgSpeedKmh", 0.0)
        val cons = item.optDouble("consumption", 0.0)
        val price = item.optDouble("fuelPrice", 0.0)
        val tripIsBike = item.optBoolean("isBike", isCarBike(item.optLong("carId", -1L)))
        val lit = (dist / 100.0) * cons

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox(if (isHighlighted) "#1E2D4A" else "#161F30", 26f, if (isHighlighted) "#38BDF8" else "#26334D")
            setPadding(24, 18, 24, 18)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
            setOnClickListener {
                drawSavedRouteOnMainMap(item)
                showTripMapAndEditDialog(index, item, onChanged)
            }
        }
        val icon = if (tripIsBike) "🚵" else "🚗"
        card.addView(label("$icon ${item.optString("carName", "Vehículo")}   •   ${item.optString("date")}", 14f, "#F8FAFC", true))
        card.addView(label("${String.format("%.2f", dist)} km   |   ${tr("Media", "Avg")}: ${String.format("%.1f", avgSpd)} km/h   |   📍 ${String.format("%.0f", maxSpd)} km/h", 13f, "#38BDF8").apply { setPadding(0, 6, 0, 6) })
        if (!tripIsBike) {
            card.addView(label("⛽ ${String.format("%.2f", lit)} L   •   💶 ${String.format("%.2f", lit * price)} €", 13f, "#10B981", true))
        }
        return card
    }

    private fun extractRouteData(tripJson: JSONObject): Triple<List<GeoPoint>, List<Double>, GeoPoint?> {
        val ptsArray = tripJson.optJSONArray("points")
        val pts = mutableListOf<GeoPoint>()
        val spds = mutableListOf<Double>()
        val fallbackSpd = tripJson.optDouble("avgSpeedKmh", 25.0)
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

    private fun extractRouteAltitudes(tripJson: JSONObject): List<Double> {
        val ptsArray = tripJson.optJSONArray("points") ?: return emptyList()
        val alts = mutableListOf<Double>()
        for (i in 0 until ptsArray.length()) {
            val p = ptsArray.getJSONArray(i)
            if (p.length() >= 4) alts.add(p.optDouble(3, 0.0))
        }
        return alts
    }

    private fun drawSavedRouteOnMainMap(tripJson: JSONObject) {
        val (pts, spds, maxPt) = extractRouteData(tripJson)
        savedRoutePoints = pts
        savedRouteSpeeds = spds
        savedRouteMaxPoint = maxPt
        savedRouteMaxSpeedVal = tripJson.optDouble("maxSpeedKmh", 0.0)
        savedRouteIsBike = tripJson.optBoolean("isBike", isCarBike(tripJson.optLong("carId", -1L)))
        if (pts.isNotEmpty()) {
            mapView?.controller?.setZoom(15.5)
            mapView?.controller?.setCenter(maxPt ?: pts.first())
            mapView?.invalidate()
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
        val tripIsBike = tripJson.optBoolean("isBike", isCarBike(tripJson.optLong("carId", -1L)))
        val lit = (dist / 100.0) * cons
        var dialogHeatmap = true
        var inspectedTripPt: Pair<GeoPoint, Double>? = null

        val summaryTop = if (tripIsBike) {
            "🚵 ${String.format("%.2f", dist)} km   •   ⚡ ${tr("Media", "Avg")}: ${String.format("%.1f", avgSpd)} km/h   •   🔴 ${tr("Punta", "Peak")}: ${String.format("%.0f", maxSpd)} km/h"
        } else {
            "📏 ${String.format("%.2f", dist)} km   •   ⛽ ${String.format("%.2f", lit)} L   •   💶 ${String.format("%.2f", lit * price)} €"
        }
        box.addView(label(summaryTop, 15f, "#10B981", true).apply { setPadding(0, 0, 0, 12) })

        val detailMap = MapView(this).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(15.5)
            controller.setCenter(maxPt ?: geoPoints.firstOrNull() ?: GeoPoint(40.4168, -3.7038))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 560).apply { bottomMargin = 10 }
        }
        lockMapTouchScroll(detailMap)
        applyMapDarkMode(detailMap)

        detailMap.overlays.add(createRouteAndMarkersOverlay(
            isMainMap = true,
            getPoints = { geoPoints },
            getSpeeds = { routeSpds },
            isHeatmap = { dialogHeatmap },
            isBikeMode = { tripIsBike },
            getMaxPt = { maxPt },
            getMaxSpd = { maxSpd },
            getInspectedPt = { inspectedTripPt }
        ))
        box.addView(detailMap)

        box.addView(createInteractiveMapControls(
            initialHeatmap = dialogHeatmap,
            isBike = tripIsBike,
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
                }
            }
        ))

        val routeAlts = extractRouteAltitudes(tripJson)
        val effectiveSpds = if (routeSpds.isNotEmpty()) routeSpds else listOf(avgSpd, maxSpd)
        box.addView(createSelectableGraphSection(
            speeds = effectiveSpds,
            altitudes = routeAlts,
            totalDistKm = dist,
            isBike = tripIsBike,
            onPointSelected = { idx, spd ->
                if (geoPoints.isNotEmpty()) {
                    val ptIdx = ((idx.toDouble() / (effectiveSpds.size - 1).coerceAtLeast(1)) * (geoPoints.size - 1)).toInt().coerceIn(0, geoPoints.size - 1)
                    val targetPt = geoPoints[ptIdx]
                    inspectedTripPt = targetPt to spd
                    detailMap.controller.animateTo(targetPt)
                    detailMap.invalidate()
                }
            }
        ))
        box.addView(createDynamicTelemetryCard(tripJson))

        var inputCons: EditText? = null
        var inputPrice: EditText? = null
        if (!tripIsBike) {
            val editRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            inputCons = createInputFieldWithLabel(editRow, tr("Consumo (L/100)", "Cons. (L/100)"), cons.toString()).second
            inputPrice = createInputFieldWithLabel(editRow, tr("Gasolina (€/L)", "Fuel (€/L)"), price.toString()).second
            box.addView(editRow)
        }
        scroll.addView(box)

        val builder = AlertDialog.Builder(this)
            .setTitle("${tripJson.optString("carName")} — ${tripJson.optString("date")}")
            .setView(scroll)
            .setNeutralButton(tr("Borrar", "Delete")) { _, _ ->
                val arr = getTripsArray()
                val updated = JSONArray()
                for (i in 0 until arr.length()) if (i != index) updated.put(arr.getJSONObject(i))
                getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putString("history_json", updated.toString()).apply()
                onChanged()
            }
            .setNegativeButton(tr("Cerrar", "Close"), null)

        if (!tripIsBike) {
            builder.setPositiveButton(tr("Guardar", "Save")) { _, _ ->
                tripJson.put("consumption", parseDoubleSafe(inputCons?.text?.toString() ?: "6.8"))
                tripJson.put("fuelPrice", parseDoubleSafe(inputPrice?.text?.toString() ?: "1.55"))
                val arr = getTripsArray()
                arr.put(index, tripJson)
                getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putString("history_json", arr.toString()).apply()
                onChanged()
            }
        }
        builder.show()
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
                return (super.getView(pos, v, parent) as TextView).apply { setTextColor(Color.parseColor("#F8FAFC")); textSize = 15f; setTypeface(null, Typeface.BOLD) }
            }
            override fun getDropDownView(pos: Int, v: View?, parent: ViewGroup): View {
                return (super.getDropDownView(pos, v, parent) as TextView).apply { setTextColor(Color.parseColor("#F8FAFC")); setBackgroundColor(Color.parseColor("#1E293B")); setPadding(32, 28, 32, 28) }
            }
        }
    }

    private fun createMetricCardWithTitle(parent: LinearLayout, title: String, initVal: String, colorHex: String): Pair<TextView, TextView> {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 26f, "#26334D")
            setPadding(24, 18, 24, 18)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(8, 8, 8, 8) }
        }
        val tvTitle = label(title, 10f, "#94A3B8", true)
        val tvVal = label(initVal, 18f, colorHex, true).apply { setPadding(0, 4, 0, 0) }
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

    // ==================== PROGRAMADOR DE RUTAS, CHECKPOINTS E IA LOCAL ====================

    private fun getSavedPlacesArray(): JSONArray =
        JSONArray(getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).getString("saved_places_json", "[]"))

    private fun saveSavedPlacesArray(arr: JSONArray) =
        getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putString("saved_places_json", arr.toString()).apply()

    data class LearnedCarConsumption(
        val urbanL100: Double,
        val secondaryL100: Double,
        val highwayL100: Double,
        val baseL100: Double,
        val tripsCount: Int
    )

    private fun calculateVehicleConsumptionProfile(carId: Long): LearnedCarConsumption {
        val cars = getCarsArray()
        var baseEst = 6.8
        var customUrban = 0.0
        var customSec = 0.0
        var customHwy = 0.0
        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            if (c.getLong("id") == carId) {
                baseEst = c.optDouble("estConsumption", 6.8).takeIf { it > 0.0 } ?: 6.8
                customUrban = c.optDouble("urbanCons", 0.0)
                customSec = c.optDouble("secCons", 0.0)
                customHwy = c.optDouble("hwyCons", 0.0)
                break
            }
        }

        var priorUrban = if (customUrban > 0.0) customUrban else baseEst * 1.24
        var priorSec = if (customSec > 0.0) customSec else baseEst * 1.03
        var priorHwy = if (customHwy > 0.0) customHwy else baseEst * 0.90

        val trips = getTripsArray()
        var uWeightedSum = 0.0; var uWeight = 0.0
        var sWeightedSum = 0.0; var sWeight = 0.0
        var hWeightedSum = 0.0; var hWeight = 0.0
        var carTrips = 0

        for (i in 0 until trips.length()) {
            val t = trips.getJSONObject(i)
            if (t.optLong("carId", -1L) != carId) continue
            if (t.optBoolean("isBike", false)) continue
            val dist = t.optDouble("distanceKm", 0.0)
            val cons = t.optDouble("consumption", 0.0)
            if (dist < 0.3 || cons <= 0.5) continue
            carTrips++

            val avgSpd = t.optDouble("avgSpeedKmh", 50.0)
            val pts = t.optJSONArray("points")
            if (pts != null && pts.length() >= 4) {
                var uCnt = 0; var sCnt = 0; var hCnt = 0
                for (k in 0 until pts.length()) {
                    val spd = pts.getJSONArray(k).optDouble(2, avgSpd)
                    when {
                        spd < 45.0 -> uCnt++
                        spd <= 88.0 -> sCnt++
                        else -> hCnt++
                    }
                }
                val totalPts = (uCnt + sCnt + hCnt).coerceAtLeast(1).toDouble()
                val uRatio = uCnt / totalPts
                val sRatio = sCnt / totalPts
                val hRatio = hCnt / totalPts

                if (uRatio > 0.45) { uWeightedSum += cons * dist * uRatio; uWeight += dist * uRatio }
                if (sRatio > 0.35) { sWeightedSum += cons * dist * sRatio; sWeight += dist * sRatio }
                if (hRatio > 0.35) { hWeightedSum += cons * dist * hRatio; hWeight += dist * hRatio }
            } else {
                when {
                    avgSpd < 42.0 -> { uWeightedSum += cons * dist; uWeight += dist }
                    avgSpd <= 85.0 -> { sWeightedSum += cons * dist; sWeight += dist }
                    else -> { hWeightedSum += cons * dist; hWeight += dist }
                }
            }
        }

        if (uWeight > 1.0) priorUrban = (priorUrban * 3.0 + (uWeightedSum / uWeight) * uWeight) / (3.0 + uWeight)
        if (sWeight > 1.0) priorSec = (priorSec * 3.0 + (sWeightedSum / sWeight) * sWeight) / (3.0 + sWeight)
        if (hWeight > 1.0) priorHwy = (priorHwy * 3.0 + (hWeightedSum / hWeight) * hWeight) / (3.0 + hWeight)

        return LearnedCarConsumption(
            urbanL100 = priorUrban.coerceIn(2.0, 25.0),
            secondaryL100 = priorSec.coerceIn(2.0, 22.0),
            highwayL100 = priorHwy.coerceIn(2.0, 20.0),
            baseL100 = baseEst,
            tripsCount = carTrips
        )
    }

    private fun openPlannerSubscreen() {
        isSubscreenPlannerOpen = true
        if (plannerOriginPt == null) {
            plannerOriginPt = currentUserGeoPoint ?: TrackService.currentGeoPoint ?: GeoPoint(40.4168, -3.7038)
        }
        if (isModernHud) {
            viewMapContainer?.visibility = View.GONE
            (viewGarageContainer?.parent as? View)?.visibility = View.GONE
            (viewStagesContainer?.parent as? View)?.visibility = View.GONE
            (viewAchievementsContainer?.parent as? View)?.visibility = View.GONE
            (viewProfileContainer?.parent as? View)?.visibility = View.GONE
            (viewSettingsContainer?.parent as? View)?.visibility = View.GONE
            (viewPlannerContainer?.parent as? View)?.visibility = View.VISIBLE
        } else {
            viewMapContainer?.visibility = View.GONE
            viewGarageContainer?.visibility = View.GONE
            viewStagesContainer?.visibility = View.GONE
            viewAchievementsContainer?.visibility = View.GONE
            viewProfileContainer?.visibility = View.GONE
            viewSettingsContainer?.visibility = View.GONE
            viewPlannerContainer?.visibility = View.VISIBLE
        }
        renderPlannerSubscreen()
    }

    private fun closePlannerSubscreen() {
        isSubscreenPlannerOpen = false
        plannerMapTapMode = 0
        (viewPlannerContainer?.parent as? View)?.visibility = View.GONE
        viewPlannerContainer?.visibility = View.GONE
        showSection(currentSection)
    }

    private fun renderPlannerSubscreen() {
        val container = viewPlannerContainer ?: return
        container.removeAllViews()
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        val activeCarId = getActiveCarId()
        val bike = isCarBike(activeCarId)
        val profile = calculateVehicleConsumptionProfile(activeCarId)

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 16 }
        }
        topBar.addView(modernButton(tr("⬅️ Volver", "⬅️ Back"), "#1E293B", "#38BDF8") { closePlannerSubscreen() }.apply {
            setPadding(20, 14, 20, 14)
        })
        topBar.addView(label(tr("  🧭 PREVISIÓN E IA DE RUTAS", "  🧭 ROUTE PLANNER & AI"), 16f, "#F8FAFC", true).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        container.addView(topBar)

        if (!bike) {
            val learnCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedBox("#161F30", 26f, "#38BDF8", 2)
                setPadding(22, 16, 22, 16)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 16 }
            }
            learnCard.addView(label("🧠 ${getActiveCarName()} — ${tr("Consumos aprendidos (${profile.tripsCount} viajes)", "Learned consumption (${profile.tripsCount} trips)")}", 13f, "#38BDF8", true))
            learnCard.addView(label(
                "🏙️ ${tr("Ciudad", "City")}: ${String.format(Locale.US, "%.1f", profile.urbanL100)} L/100   •   " +
                "🛣️ ${tr("Secundaria", "Secondary")}: ${String.format(Locale.US, "%.1f", profile.secondaryL100)} L/100   •   " +
                "🛤️ ${tr("Autovía", "Highway")}: ${String.format(Locale.US, "%.1f", profile.highwayL100)} L/100",
                12f, "#FBBF24", true
            ).apply { setPadding(0, 6, 0, 10) })

            learnCard.addView(modernButton(tr("⚙️ Calibrar consumos por tipo de vía", "⚙️ Calibrate road-type consumptions"), "#1E293B", "#F8FAFC") {
                showCalibrateCarConsumptionDialog(activeCarId, profile)
            }.apply { textSize = 11f; setPadding(16, 10, 16, 10) })
            container.addView(learnCard)
        }

        val savedPlaces = getSavedPlacesArray()
        val placesCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 26f, "#26334D")
            setPadding(20, 16, 20, 16)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 16 }
        }
        placesCard.addView(label(tr("📍 PUNTOS GUARDADOS Y DESTINOS HABITUALES", "📍 SAVED POINTS & HABITUAL DESTINATIONS"), 12f, "#94A3B8", true))

        val placeNames = mutableListOf<String>()
        for (i in 0 until savedPlaces.length()) {
            val sp = savedPlaces.getJSONObject(i)
            placeNames.add("⭐ ${sp.optString("name")} (${String.format(Locale.US, "%.4f", sp.optDouble("lat"))}, ${String.format(Locale.US, "%.4f", sp.optDouble("lon"))})")
        }
        if (placeNames.isEmpty()) placeNames.add(tr("Sin puntos guardados todavía (Pulsa '+ Guardar')", "No saved points yet (Tap '+ Save')"))

        val spPlaces = Spinner(this).apply {
            adapter = createModernSpinnerAdapter(placeNames)
            setSelection(selectedSavedPlaceIdx.coerceIn(0, (placeNames.size - 1).coerceAtLeast(0)))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8; bottomMargin = 10 }
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { selectedSavedPlaceIdx = pos }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        placesCard.addView(spPlaces)

        val placeBtnsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        placeBtnsRow.addView(modernButton(tr("🏁 Ir (Destino)", "🏁 Set Dest"), "#10B981", "#0B0F19") {
            if (savedPlaces.length() > 0) {
                val obj = savedPlaces.getJSONObject(selectedSavedPlaceIdx.coerceIn(0, savedPlaces.length() - 1))
                plannerDestPt = GeoPoint(obj.getDouble("lat"), obj.getDouble("lon"))
                calculatePlannedRouteOsrmAndElevation()
            }
        }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 6 }; textSize = 11f })

        placeBtnsRow.addView(modernButton(tr("🟡 + Checkpoint", "🟡 + Checkpoint"), "#F59E0B", "#0B0F19") {
            if (savedPlaces.length() > 0) {
                val obj = savedPlaces.getJSONObject(selectedSavedPlaceIdx.coerceIn(0, savedPlaces.length() - 1))
                plannerCheckpoints.add(GeoPoint(obj.getDouble("lat"), obj.getDouble("lon")))
                if (plannerDestPt != null) calculatePlannedRouteOsrmAndElevation() else renderPlannerSubscreen()
            }
        }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 6 }; textSize = 11f })

        placeBtnsRow.addView(modernButton(tr("⭐ + Guardar", "⭐ + Save"), "#38BDF8", "#0B0F19") {
            plannerMapTapMode = 4
            Toast.makeText(this, tr("Toca en el mapa el punto que quieres guardar", "Tap on the map the point you want to save"), Toast.LENGTH_LONG).show()
            renderPlannerSubscreen()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); textSize = 11f })
        placesCard.addView(placeBtnsRow)
        container.addView(placesCard)

        val tapModeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
        }
        tapModeRow.addView(modernButton(
            if (plannerMapTapMode == 1) tr("🟢 Tocando Salida...", "🟢 Tap Start...") else tr("🟢 Salida (A)", "🟢 Start (A)"),
            if (plannerMapTapMode == 1) "#10B981" else "#1E293B", if (plannerMapTapMode == 1) "#0B0F19" else "#10B981"
        ) {
            plannerMapTapMode = if (plannerMapTapMode == 1) 0 else 1
            renderPlannerSubscreen()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 6 }; textSize = 11f })

        tapModeRow.addView(modernButton(
            if (plannerMapTapMode == 3) tr("🟡 Tocando CP...", "🟡 Tap CP...") else "🟡 +CP (${plannerCheckpoints.size})",
            if (plannerMapTapMode == 3) "#F59E0B" else "#1E293B", if (plannerMapTapMode == 3) "#0B0F19" else "#FBBF24"
        ) {
            plannerMapTapMode = if (plannerMapTapMode == 3) 0 else 3
            renderPlannerSubscreen()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 6 }; textSize = 11f })

        tapModeRow.addView(modernButton(
            if (plannerMapTapMode == 2) tr("🏁 Tocando Destino...", "🏁 Tap Dest...") else tr("🏁 Destino (B)", "🏁 Dest (B)"),
            if (plannerMapTapMode == 2) "#38BDF8" else "#1E293B", if (plannerMapTapMode == 2) "#0B0F19" else "#38BDF8"
        ) {
            plannerMapTapMode = if (plannerMapTapMode == 2) 0 else 2
            renderPlannerSubscreen()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 6 }; textSize = 11f })

        tapModeRow.addView(modernButton("🧹", "#334155", "#F43F5E") {
            plannerCheckpoints.clear()
            plannerDestPt = null
            plannerRoadPoints = emptyList()
            plannerAltitudes = emptyList()
            plannerDistKm = 0.0
            plannerMapTapMode = 0
            renderPlannerSubscreen()
        }.apply { setPadding(18, 14, 18, 14); textSize = 11f })
        container.addView(tapModeRow)

        val pMapFrame = FrameLayout(this).apply {
            background = roundedBox("#161F30", 30f, "#38BDF8", 2)
            setPadding(8, 8, 8, 8)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 760).apply { bottomMargin = 16 }
        }
        val pMap = MapView(this).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(13.5)
            controller.setCenter(plannerDestPt ?: plannerOriginPt ?: currentUserGeoPoint ?: GeoPoint(40.4168, -3.7038))
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        lockMapTouchScroll(pMap)
        plannerMap = pMap
        applyMapDarkMode(pMap)

        pMap.overlays.add(createRouteAndMarkersOverlay(
            isMainMap = true,
            getPoints = { plannerRoadPoints },
            getSpeeds = { emptyList() },
            isHeatmap = { false },
            getMaxPt = { null },
            getMaxSpd = { 0.0 },
            getStartFlag = { plannerOriginPt },
            getEndFlag = { plannerDestPt },
            getCheckpoints = { plannerCheckpoints },
            onMapTap = { gp ->
                when (plannerMapTapMode) {
                    1 -> { plannerOriginPt = gp; plannerMapTapMode = 0; if (plannerDestPt != null) calculatePlannedRouteOsrmAndElevation() else renderPlannerSubscreen() }
                    2 -> { plannerDestPt = gp; plannerMapTapMode = 0; calculatePlannedRouteOsrmAndElevation() }
                    3 -> { plannerCheckpoints.add(gp); if (plannerDestPt != null) calculatePlannedRouteOsrmAndElevation() else renderPlannerSubscreen() }
                    4 -> { plannerMapTapMode = 0; promptSaveNewPlaceDialog(gp) }
                    else -> {
                        if (plannerOriginPt == null) {
                            plannerOriginPt = gp
                            renderPlannerSubscreen()
                        } else {
                            plannerDestPt = gp
                            calculatePlannedRouteOsrmAndElevation()
                        }
                    }
                }
            }
        ))
        pMapFrame.addView(pMap)
        container.addView(pMapFrame)

        plannerDestPt?.let { dest ->
            container.addView(buildHabitualDestinationIntelligenceCard(activeCarId, dest))
        }

        if (isCalculatingPlanner) {
            container.addView(label(tr("⏳ Calculando ruta por carretera, checkpoints y perfil de desnivel...", "⏳ Calculating road route, checkpoints & elevation profile..."), 14f, "#FBBF24", true).apply { setPadding(8, 12, 8, 12) })
        } else if (plannerDistKm > 0.0) {
            val forecastCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedBox("#161F30", 28f, "#10B981", 2)
                setPadding(24, 20, 24, 20)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 16 }
            }

            val mins = (plannerDurationSec / 60.0).toInt().coerceAtLeast(1)
            forecastCard.addView(label("🏁 ${tr("PREVISIÓN DEL TRAYECTO", "TRIP FORECAST")}: ${String.format(Locale.US, "%.2f", plannerDistKm)} km   •   ⏱️ ~${mins} min", 16f, "#10B981", true))
            forecastCard.addView(label(
                "🛣️ Mix: 🏙️ ${String.format(Locale.US, "%.1f", plannerUrbanKm)} km Ciudad  •  " +
                "🛣️ ${String.format(Locale.US, "%.1f", plannerSecKm)} km Secundaria  •  " +
                "🛤️ ${String.format(Locale.US, "%.1f", plannerHwyKm)} km Autovía",
                12f, "#38BDF8"
            ).apply { setPadding(0, 6, 0, 4) })
            forecastCard.addView(label(
                "⛰️ ${tr("Desnivel Positivo", "Elevation Gain")}: +${plannerElevGainM.toInt()} m   •   ${tr("Bajada", "Descent")}: -${plannerElevLossM.toInt()} m",
                12f, "#FBBF24", true
            ).apply { setPadding(0, 2, 0, 12) })

            if (!bike) {
                val tankPriceInit = parseDoubleSafe(prefs.getString("last_price", "1.55") ?: "1.55").takeIf { it > 0.0 } ?: 1.55
                val tvCostExplanation = label("", 14f, "#F8FAFC", true).apply {
                    background = roundedBox("#0F172A", 20f, "#38BDF8")
                    setPadding(18, 14, 18, 14)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
                }

                val editRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                val inExpectedCons = createInputFieldWithLabel(editRow, tr("Consumo IA (L/100)", "AI Cons (L/100)"), String.format(Locale.US, "%.2f", plannerExpectedConsL100)).second
                val inTankPrice = createInputFieldWithLabel(editRow, tr("Tu Depósito (€/L)", "Your Tank (€/L)"), String.format(Locale.US, "%.3f", tankPriceInit)).second
                val inMarketPrice = createInputFieldWithLabel(editRow, tr("Mercado Hoy (€/L)", "Market (€/L)"), String.format(Locale.US, "%.3f", plannerMarketFuelPrice)).second

                fun refreshDualCostBanner() {
                    val cVal = parseDoubleSafe(inExpectedCons.text.toString()).coerceAtLeast(0.1)
                    val pTank = parseDoubleSafe(inTankPrice.text.toString()).coerceAtLeast(0.1)
                    val pMkt = parseDoubleSafe(inMarketPrice.text.toString()).coerceAtLeast(0.1)
                    val litersNeeded = (plannerDistKm / 100.0) * cVal
                    val costTank = litersNeeded * pTank
                    val costMarket = litersNeeded * pMkt
                    prefs.edit().putString("last_price", String.format(Locale.US, "%.3f", pTank)).apply()
                    etFuelPrice?.setText(String.format(Locale.US, "%.3f", pTank))

                    tvCostExplanation.text = tr(
                        "⛽ Vas a gastar ${String.format(Locale.US, "%.2f", costTank)} € en el trayecto con el depósito que acabas de llenar (${String.format(Locale.US, "%.3f", pTank)} €/L)
" +
                        "📈 Y ${String.format(Locale.US, "%.2f", costMarket)} € echando gasolina/diésel a precio de mercado actual (${String.format(Locale.US, "%.3f", pMkt)} €/L)
" +
                        "💧 Combustible estimado: ${String.format(Locale.US, "%.2f", litersNeeded)} Litros",
                        "⛽ You will spend ${String.format(Locale.US, "%.2f", costTank)} € with your current tank (${String.format(Locale.US, "%.3f", pTank)} €/L)
" +
                        "📈 And ${String.format(Locale.US, "%.2f", costMarket)} € refueling at current market price (${String.format(Locale.US, "%.3f", pMkt)} €/L)
" +
                        "💧 Estimated fuel: ${String.format(Locale.US, "%.2f", litersNeeded)} Liters"
                    )
                }

                val watcher = object : TextWatcher {
                    override fun afterTextChanged(s: Editable?) { refreshDualCostBanner() }
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                }
                inExpectedCons.addTextChangedListener(watcher)
                inTankPrice.addTextChangedListener(watcher)
                inMarketPrice.addTextChangedListener(watcher)
                refreshDualCostBanner()

                forecastCard.addView(tvCostExplanation)
                forecastCard.addView(editRow)

                forecastCard.addView(modernButton(tr("⛽ Obtener Precio Oficial de Mercado Hoy (Ministerio)", "⛽ Fetch Official Market Fuel Price Today"), "#0284C7", "#FFFFFF") {
                    fetchOfficialMinistryFuelPrice { officialPrice ->
                        plannerMarketFuelPrice = officialPrice
                        inMarketPrice.setText(String.format(Locale.US, "%.3f", officialPrice))
                        refreshDualCostBanner()
                    }
                }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10 } })
            }

            if (plannerAltitudes.size >= 2) {
                forecastCard.addView(label(tr("⛰️ PERFIL DE DESNIVEL PREVISTO:", "⛰️ PREDICTED ELEVATION PROFILE:"), 12f, "#38BDF8", true).apply { setPadding(0, 14, 0, 4) })
                forecastCard.addView(createElevationGraphView(plannerAltitudes, plannerDistKm))
            }

            val guideBtnsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10 }
            }
            guideBtnsRow.addView(modernButton(tr("🧭 Usar como Guía en Mapa Principal", "🧭 Pin as Guide on Main Map"), "#A855F7", "#FFFFFF") {
                activeGuideRoutePoints = plannerRoadPoints
                activeGuideCheckpoints = plannerCheckpoints.toList()
                Toast.makeText(this, tr("Trazado fijado en el Mapa Principal", "Route pinned on Main Map"), Toast.LENGTH_SHORT).show()
                closePlannerSubscreen()
                mapView?.invalidate()
            }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 8 } })

            if (activeGuideRoutePoints.isNotEmpty()) {
                guideBtnsRow.addView(modernButton(tr("✕ Quitar Guía", "✕ Clear Guide"), "#334155", "#F43F5E") {
                    activeGuideRoutePoints = emptyList()
                    activeGuideCheckpoints = emptyList()
                    renderPlannerSubscreen()
                    mapView?.invalidate()
                })
            }
            forecastCard.addView(guideBtnsRow)
            container.addView(forecastCard)
        }
    }

    private fun buildHabitualDestinationIntelligenceCard(carId: Long, destPt: GeoPoint): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#132238", 26f, "#FBBF24", 2)
            setPadding(22, 16, 22, 16)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 16 }
        }
        val trips = getTripsArray()
        val matchingTrips = mutableListOf<JSONObject>()

        for (i in 0 until trips.length()) {
            val t = trips.getJSONObject(i)
            val pts = t.optJSONArray("points") ?: continue
            if (pts.length() < 2) continue
            val endArr = pts.getJSONArray(pts.length() - 1)
            val dRes = FloatArray(1)
            Location.distanceBetween(destPt.latitude, destPt.longitude, endArr.getDouble(0), endArr.getDouble(1), dRes)
            if (dRes[0] <= 380f) {
                matchingTrips.add(t)
            }
        }

        if (matchingTrips.isEmpty()) {
            card.addView(label(tr("🆕 Destino Nuevo: Aún no tienes viajes finalizados en este punto exacto. RutaCost aprenderá cuánto tardas y gastas en cuanto vayas.", "🆕 New Destination: No past trips ending here yet. RutaCost will learn your time & cost once you visit."), 12f, "#CBD5E1"))
            return card
        }

        val count = matchingTrips.size
        val avgSec = matchingTrips.map { it.optLong("durationSec", 0L) }.average()
        val avgDist = matchingTrips.map { it.optDouble("distanceKm", 0.0) }.average()
        val avgCons = matchingTrips.map { it.optDouble("consumption", 6.8) }.average()
        val avgCost = matchingTrips.map {
            val d = it.optDouble("distanceKm", 0.0)
            val c = it.optDouble("consumption", 6.8)
            val p = it.optDouble("fuelPrice", 1.55)
            (d / 100.0) * c * p
        }.average()

        val bestEco = matchingTrips.minByOrNull {
            val d = it.optDouble("distanceKm", 999.0).coerceAtLeast(0.1)
            val c = it.optDouble("consumption", 6.8)
            (d / 100.0) * c
        }
        val bestFast = matchingTrips.filter { it.optLong("durationSec", 0L) > 30L }.minByOrNull { it.optLong("durationSec", Long.MAX_VALUE) }

        card.addView(label("🧠 ${tr("HISTORIAL APRENDIDO EN ESTE DESTINO", "LEARNED HISTORY AT THIS DESTINATION")} ($count ${tr("visitas", "visits")})", 13f, "#FBBF24", true))
        card.addView(label(
            "⏱️ ${tr("Sueles tardar", "Avg time")}: ${(avgSec / 60).toInt()} min   •   📏 ${String.format(Locale.US, "%.1f", avgDist)} km
" +
            "💶 ${tr("Coste habitual", "Usual cost")}: ${String.format(Locale.US, "%.2f", avgCost)} € (${tr("Consumo adaptado", "Adapted cons")}: ${String.format(Locale.US, "%.1f", avgCons)} L/100)",
            12f, "#F8FAFC"
        ).apply { setPadding(0, 6, 0, 8) })

        if (bestEco != null && bestFast != null && matchingTrips.size >= 2) {
            val ecoL = (bestEco.optDouble("distanceKm", 0.0) / 100.0) * bestEco.optDouble("consumption", 6.8)
            val fastMin = (bestFast.optLong("durationSec", 0L) / 60).coerceAtLeast(1)
            card.addView(label(
                "🌱 ${tr("Ruta más Económica", "Most Economical")}: ${String.format(Locale.US, "%.2f", bestEco.optDouble("distanceKm"))} km (${String.format(Locale.US, "%.2f", ecoL)} L) el ${bestEco.optString("date")}
" +
                "⚡ ${tr("Ruta más Rápida", "Fastest Route")}: ${fastMin} min (${String.format(Locale.US, "%.2f", bestFast.optDouble("distanceKm"))} km) el ${bestFast.optString("date")}",
                11f, "#10B981", true
            ))
        }
        return card
    }

    private fun calculatePlannedRouteOsrmAndElevation() {
        val orig = plannerOriginPt ?: currentUserGeoPoint ?: GeoPoint(40.4168, -3.7038)
        val dest = plannerDestPt ?: return
        plannerOriginPt = orig
        isCalculatingPlanner = true
        renderPlannerSubscreen()

        val allWaypoints = mutableListOf<GeoPoint>()
        allWaypoints.add(orig)
        allWaypoints.addAll(plannerCheckpoints)
        allWaypoints.add(dest)

        Thread {
            var rPts = listOf<GeoPoint>()
            var totalDistKm = 0.0
            var totalDurSec = 0.0
            var uKm = 0.0; var sKm = 0.0; var hKm = 0.0

            try {
                val coordsParam = allWaypoints.joinToString(";") { String.format(Locale.US, "%.6f,%.6f", it.longitude, it.latitude) }
                val urlStr = "https://router.project-osrm.org/route/v1/driving/$coordsParam?overview=full&geometries=geojson&steps=true"
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("User-Agent", packageName)
                }
                val root = JSONObject(conn.inputStream.bufferedReader().readText())
                val routes = root.optJSONArray("routes")
                if (routes != null && routes.length() > 0) {
                    val r0 = routes.getJSONObject(0)
                    totalDistKm = r0.optDouble("distance", 100.0) / 1000.0
                    totalDurSec = r0.optDouble("duration", 60.0)
                    val coords = r0.getJSONObject("geometry").getJSONArray("coordinates")
                    val list = mutableListOf<GeoPoint>()
                    for (i in 0 until coords.length()) {
                        val pair = coords.getJSONArray(i)
                        list.add(GeoPoint(pair.getDouble(1), pair.getDouble(0)))
                    }
                    rPts = list

                    val legs = r0.optJSONArray("legs")
                    if (legs != null) {
                        for (l in 0 until legs.length()) {
                            val steps = legs.getJSONObject(l).optJSONArray("steps") ?: continue
                            for (s in 0 until steps.length()) {
                                val st = steps.getJSONObject(s)
                                val dKm = st.optDouble("distance", 0.0) / 1000.0
                                val durS = st.optDouble("duration", 1.0).coerceAtLeast(0.5)
                                val spdKmh = (dKm / (durS / 3600.0))
                                when {
                                    spdKmh < 45.0 -> uKm += dKm
                                    spdKmh <= 88.0 -> sKm += dKm
                                    else -> hKm += dKm
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {}

            if (rPts.isEmpty()) {
                rPts = allWaypoints
                var dSum = 0.0
                for (i in 0 until allWaypoints.size - 1) {
                    val d = FloatArray(1)
                    Location.distanceBetween(allWaypoints[i].latitude, allWaypoints[i].longitude, allWaypoints[i + 1].latitude, allWaypoints[i + 1].longitude, d)
                    dSum += d[0] / 1000.0
                }
                totalDistKm = (dSum * 1.22).coerceAtLeast(0.1)
                totalDurSec = (totalDistKm / 65.0) * 3600.0
                uKm = totalDistKm * 0.25; sKm = totalDistKm * 0.45; hKm = totalDistKm * 0.30
            }

            val sampledAlts = mutableListOf<Double>()
            try {
                val step = (rPts.size / 24).coerceAtLeast(1)
                val sampledPts = mutableListOf<GeoPoint>()
                for (i in rPts.indices step step) sampledPts.add(rPts[i])
                if (sampledPts.lastOrNull() != rPts.lastOrNull() && rPts.isNotEmpty()) sampledPts.add(rPts.last())

                val lats = sampledPts.take(30).joinToString(",") { String.format(Locale.US, "%.5f", it.latitude) }
                val lons = sampledPts.take(30).joinToString(",") { String.format(Locale.US, "%.5f", it.longitude) }
                val elevUrl = "https://api.open-meteo.com/v1/elevation?latitude=$lats&longitude=$lons"
                val eConn = (URL(elevUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 6000
                    readTimeout = 6000
                }
                val eJson = JSONObject(eConn.inputStream.bufferedReader().readText())
                val eArr = eJson.optJSONArray("elevation")
                if (eArr != null) {
                    for (i in 0 until eArr.length()) sampledAlts.add(eArr.optDouble(i, 650.0))
                }
            } catch (_: Exception) {}

            var gainM = 0.0; var lossM = 0.0
            for (i in 1 until sampledAlts.size) {
                val diff = sampledAlts[i] - sampledAlts[i - 1]
                if (diff > 0.5) gainM += diff else if (diff < -0.5) lossM += abs(diff)
            }

            val profile = calculateVehicleConsumptionProfile(getActiveCarId())
            val mixSum = (uKm + sKm + hKm).coerceAtLeast(0.01)
            val weightedRoadCons = (uKm * profile.urbanL100 + sKm * profile.secondaryL100 + hKm * profile.highwayL100) / mixSum
            val climbPenalty = ((gainM - lossM * 0.5).coerceAtLeast(0.0) / 100.0) * 0.14
            val finalExpectedCons = (weightedRoadCons + climbPenalty).coerceIn(2.0, 25.0)

            runOnUiThread {
                plannerRoadPoints = rPts
                plannerAltitudes = sampledAlts
                plannerDistKm = totalDistKm
                plannerDurationSec = totalDurSec
                plannerUrbanKm = uKm
                plannerSecKm = sKm
                plannerHwyKm = hKm
                plannerElevGainM = gainM
                plannerElevLossM = lossM
                plannerExpectedConsL100 = finalExpectedCons
                isCalculatingPlanner = false
                renderPlannerSubscreen()
            }
        }.start()
    }

    private fun promptSaveNewPlaceDialog(pt: GeoPoint) {
        val input = EditText(this).apply { hint = tr("Ej. Trabajo, Casa, Jarama...", "E.g. Work, Home, Track...") }
        AlertDialog.Builder(this)
            .setTitle(tr("⭐ Guardar Ubicación Habitual", "⭐ Save Favorite Place"))
            .setView(input)
            .setPositiveButton(tr("Guardar", "Save")) { _, _ ->
                val name = input.text.toString().trim().ifEmpty { "Punto ${getSavedPlacesArray().length() + 1}" }
                val arr = getSavedPlacesArray()
                arr.put(JSONObject().apply {
                    put("id", System.currentTimeMillis())
                    put("name", name)
                    put("lat", pt.latitude)
                    put("lon", pt.longitude)
                })
                saveSavedPlacesArray(arr)
                selectedSavedPlaceIdx = arr.length() - 1
                renderPlannerSubscreen()
            }
            .setNegativeButton(tr("Cancelar", "Cancel"), null)
            .show()
    }

    private fun showCalibrateCarConsumptionDialog(carId: Long, currentProfile: LearnedCarConsumption) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 28, 48, 16) }
        val inUrban = EditText(this).apply { setText(String.format(Locale.US, "%.1f", currentProfile.urbanL100)); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }
        val inSec = EditText(this).apply { setText(String.format(Locale.US, "%.1f", currentProfile.secondaryL100)); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }
        val inHwy = EditText(this).apply { setText(String.format(Locale.US, "%.1f", currentProfile.highwayL100)); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }

        box.addView(TextView(this).apply { text = tr("🏙️ Ciudad (L/100km):", "🏙️ City (L/100km):") })
        box.addView(inUrban)
        box.addView(TextView(this).apply { text = tr("🛣️ Carretera Secundaria (L/100km):", "🛣️ Secondary Road (L/100km):"); setPadding(0, 12, 0, 0) })
        box.addView(inSec)
        box.addView(TextView(this).apply { text = tr("🛤️ Autovía (L/100km):", "🛤️ Highway (L/100km):"); setPadding(0, 12, 0, 0) })
        box.addView(inHwy)

        AlertDialog.Builder(this)
            .setTitle(tr("⚙️ Calibrar Consumo Base por Vía", "⚙️ Calibrate Road-Type Consumption"))
            .setView(box)
            .setPositiveButton(tr("Guardar", "Save")) { _, _ ->
                val cars = getCarsArray()
                for (i in 0 until cars.length()) {
                    val c = cars.getJSONObject(i)
                    if (c.getLong("id") == carId) {
                        c.put("urbanCons", parseDoubleSafe(inUrban.text.toString()))
                        c.put("secCons", parseDoubleSafe(inSec.text.toString()))
                        c.put("hwyCons", parseDoubleSafe(inHwy.text.toString()))
                        break
                    }
                }
                saveCarsArray(cars)
                if (plannerDestPt != null) calculatePlannedRouteOsrmAndElevation() else renderPlannerSubscreen()
            }
            .setNegativeButton(tr("Cancelar", "Cancel"), null)
            .show()
    }

    private fun fetchOfficialMinistryFuelPrice(onFetched: (Double) -> Unit) {
        Toast.makeText(this, tr("Consultando precio medio oficial hoy...", "Fetching official market fuel price..."), Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val url = URL("https://sedeaplicaciones.minetur.gob.es/ServiciosRESTCarburantes/PreciosCarburantes/EstacionesTerrestres/")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 9000
                    readTimeout = 9000
                }
                val json = JSONObject(conn.inputStream.bufferedReader().readText())
                val lista = json.getJSONArray("ListaEESSPrecio")
                var sum = 0.0; var cnt = 0
                val limit = minOf(lista.length(), 300)
                for (i in 0 until limit) {
                    val p = lista.getJSONObject(i).optString("Precio Gasolina 95 E5", "").replace(',', '.').toDoubleOrNull()
                    if (p != null && p > 0.8) { sum += p; cnt++ }
                }
                if (cnt > 0) {
                    val avg = sum / cnt
                    runOnUiThread { onFetched(avg) }
                }
            } catch (_: Exception) {
                runOnUiThread { Toast.makeText(this, tr("Sin conexión con el servidor oficial", "Could not reach official server"), Toast.LENGTH_SHORT).show() }
            }
        }.start()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (isSubscreenPlannerOpen && plannerMapTapMode != 0) {
            plannerMapTapMode = 0
            renderPlannerSubscreen()
            return
        }
        if (isSubscreenPlannerOpen) {
            closePlannerSubscreen()
            return
        }
        if (currentSection == 2 && isPickingStagePoints) {
            isPickingStagePoints = false
            tempStageStartPt = null
            tempStageEndPt = null
            tempRoadPoints = emptyList()
            renderStagesSection()
            return
        }
        if (currentSection != 0) {
            showSection(0)
            return
        }
        super.onBackPressed()
    }

    override fun onResume() {
        super.onResume()
        mapView?.onResume()
        stageMap?.onResume()
        plannerMap?.onResume()
        startIdleLocationUpdates()
        updateButtonState(TrackService.isTracking)
        updateLiveUI()
        TrackService.onUpdate = { runOnUiThread { updateLiveUI() } }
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

    private val handler = Handler(Looper.getMainLooper())
    private val refreshTick = object : Runnable {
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
