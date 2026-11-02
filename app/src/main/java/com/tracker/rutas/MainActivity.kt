package com.tracker.rutas

import android.Manifest
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {

    private lateinit var mapView: MapView
    private var locationOverlay: MyLocationNewOverlay? = null
    private lateinit var livePolyline: Polyline
    private val mapRouteLines = mutableListOf<Polyline>()

    private lateinit var tvSpeed: TextView
    private lateinit var tvPeakSpeed: TextView
    private lateinit var tvAvgSpeed: TextView
    private lateinit var tvDuration: TextView
    private lateinit var tvDistance: TextView
    private lateinit var tvCost: TextView
    private lateinit var tvStatusBadge: TextView
    private lateinit var tvActiveCarHeader: TextView

    private lateinit var etConsumption: EditText
    private lateinit var etFuelPrice: EditText
    private lateinit var rowFuelInputs: LinearLayout
    private lateinit var cardCostBox: LinearLayout

    private lateinit var btnToggleTrack: Button
    private lateinit var btnPauseResume: Button
    private lateinit var layoutActiveControls: LinearLayout

    private lateinit var tabTrack: TextView
    private lateinit var tabRoutes: TextView
    private lateinit var tabGarage: TextView

    private lateinit var panelTrack: LinearLayout
    private lateinit var panelRoutes: LinearLayout
    private lateinit var panelGarage: LinearLayout

    private lateinit var routesContainer: LinearLayout
    private lateinit var garageContainer: LinearLayout
    private lateinit var spinnerRouteFilter: Spinner
    private lateinit var tvRouteStatsSummary: TextView

    private var isHeatmapMode = false
    private val uiHandler = Handler(Looper.getMainLooper())
    private var isCenteredOnce = false
    private var selectedFilterCarId: Long = -1L

    private var isDarkMode = true
    private lateinit var rootLayout: LinearLayout
    private lateinit var bottomSheet: LinearLayout
    private lateinit var tabBarLayout: LinearLayout
    private lateinit var btnThemeToggle: TextView
    private lateinit var btnHeatmapToggle: TextView

    private val darkTileSource = object : OnlineTileSourceBase(
        "CartoDark", 0, 20, 256, ".png",
        arrayOf("https://a.basemaps.cartocdn.com/dark_all/", "https://b.basemaps.cartocdn.com/dark_all/", "https://c.basemaps.cartocdn.com/dark_all/")
    ) {
        override fun getTileURLString(pMapTileIndex: Long): String {
            return baseUrl + MapTileIndex.getZoom(pMapTileIndex) + "/" + MapTileIndex.getX(pMapTileIndex) + "/" + MapTileIndex.getY(pMapTileIndex) + mImageFilenameEnding
        }
    }

    private val bgMain get() = if (isDarkMode) "#0B0F19" else "#F1F5F9"
    private val bgCard get() = if (isDarkMode) "#161F30" else "#FFFFFF"
    private val bgInput get() = if (isDarkMode) "#0F172A" else "#E2E8F0"
    private val strokeCard get() = if (isDarkMode) "#26334D" else "#CBD5E1"
    private val txtPrimary get() = if (isDarkMode) "#F8FAFC" else "#0F172A"
    private val txtSecondary get() = if (isDarkMode) "#94A3B8" else "#475569"

    private val uiUpdater = object : Runnable {
        override fun run() {
            updateTelemetryUI()
            uiHandler.postDelayed(this, 250)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().userAgentValue = packageName
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        isDarkMode = prefs.getBoolean("dark_mode", true)

        ensureDefaultGarage()
        buildCompleteUI()
        checkAndRequestPermissions()
        loadSavedFuelParams()
        refreshActiveCarEnvironment()
    }

    override fun onResume() {
        super.onResume()
        mapView.onResume()
        uiHandler.post(uiUpdater)
    }

    override fun onPause() {
        super.onPause()
        mapView.onPause()
        uiHandler.removeCallbacks(uiUpdater)
        saveFuelParams()
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private fun roundedBox(fillHex: String, strokeHex: String? = null, radiusDp: Int = 14, strokeWidthDp: Int = 1): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(Color.parseColor(fillHex))
            if (strokeHex != null) setStroke(dp(strokeWidthDp), Color.parseColor(strokeHex))
        }
    }

    private fun buildCompleteUI() {
        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(bgMain))
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setBackgroundColor(Color.parseColor(bgCard))
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val appTitleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val appTitle = TextView(this).apply {
            text = "RutaCost"
            setTextColor(Color.parseColor(txtPrimary))
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
        }

        val authorBadge = TextView(this).apply {
            text = " @Alheoc"
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
        }
        appTitleRow.addView(appTitle)
        appTitleRow.addView(authorBadge)

        tvActiveCarHeader = TextView(this).apply {
            text = "🚗 Cargando..."
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 12f
            setOnClickListener { switchTab(2) }
        }

        titleCol.addView(appTitleRow)
        titleCol.addView(tvActiveCarHeader)

        btnHeatmapToggle = TextView(this).apply {
            text = "🗺️ Normal"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#38BDF8"))
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = roundedBox(bgInput, strokeCard, 8)
            setOnClickListener { toggleHeatmapMode() }
        }

        btnThemeToggle = TextView(this).apply {
            text = if (isDarkMode) "☀️" else "🌙"
            textSize = 15f
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setOnClickListener { toggleTheme() }
        }

        tvStatusBadge = TextView(this).apply {
            text = "EN ESPERA"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = roundedBox(bgInput, strokeCard, 16)
        }

        header.addView(titleCol)
        header.addView(btnHeatmapToggle)
        header.addView(btnThemeToggle)
        header.addView(tvStatusBadge)
        rootLayout.addView(header)

        val mapContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.38f)
        }

        mapView = MapView(this).apply {
            setTileSource(if (isDarkMode) darkTileSource else TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(16.0)
            controller.setCenter(GeoPoint(40.4168, -3.7038))
        }

        livePolyline = Polyline().apply {
            outlinePaint.color = Color.parseColor("#38BDF8")
            outlinePaint.strokeWidth = 13f
        }
        mapView.overlays.add(livePolyline)
        mapContainer.addView(mapView)

        val btnCenterGps = TextView(this).apply {
            text = "🎯"
            textSize = 17f
            gravity = Gravity.CENTER
            background = roundedBox(bgCard, "#38BDF8", 25)
            layoutParams = FrameLayout.LayoutParams(dp(42), dp(42)).apply {
                gravity = Gravity.BOTTOM or Gravity.END
                setMargins(0, 0, dp(12), dp(12))
            }
            setOnClickListener {
                val lastPt = TrackService.routePoints.lastOrNull()
                if (lastPt != null) {
                    mapView.controller.animateTo(lastPt)
                    mapView.controller.setZoom(17.5)
                } else {
                    locationOverlay?.myLocation?.let {
                        mapView.controller.animateTo(it)
                        mapView.controller.setZoom(17.5)
                    }
                }
            }
        }
        mapContainer.addView(btnCenterGps)
        rootLayout.addView(mapContainer)

        bottomSheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(bgMain))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.62f)
        }

        tabBarLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
            setBackgroundColor(Color.parseColor(bgCard))
        }

        tabTrack = createTabButton("📡 Telemetría", true) { switchTab(0) }
        tabRoutes = createTabButton("🗂️ Rutas", false) { switchTab(1) }
        tabGarage = createTabButton("🚘 Garaje", false) { switchTab(2) }

        tabBarLayout.addView(tabTrack)
        tabBarLayout.addView(tabRoutes)
        tabBarLayout.addView(tabGarage)
        bottomSheet.addView(tabBarLayout)

        panelTrack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        val speedRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val speedBox = createMetricCard("VELOCIDAD ACTUAL", "0", "km/h", "#38BDF8", 1f)
        tvSpeed = speedBox.second
        val peakBox = createMetricCard("VEL. PUNTA", "0", "km/h", "#F43F5E", 1f)
        tvPeakSpeed = peakBox.second
        val avgBox = createMetricCard("VEL. MEDIA", "0.0", "km/h", "#A855F7", 1f)
        tvAvgSpeed = avgBox.second

        speedRow.addView(speedBox.first)
        speedRow.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(dp(6), 1) })
        speedRow.addView(peakBox.first)
        speedRow.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(dp(6), 1) })
        speedRow.addView(avgBox.first)
        panelTrack.addView(speedRow)

        panelTrack.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(6)) })

        val statsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val distBox = createMetricCard("DISTANCIA", "0.00", "km", txtPrimary, 1f)
        tvDistance = distBox.second
        val timeBox = createMetricCard("TIEMPO ACTIVO", "00:00", "min", "#F59E0B", 1f)
        tvDuration = timeBox.second
        val costPair = createMetricCard("COSTE REAL", "0.00", "€", "#10B981", 1f)
        cardCostBox = costPair.first
        tvCost = costPair.second

        statsRow.addView(distBox.first)
        statsRow.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(dp(6), 1) })
        statsRow.addView(timeBox.first)
        statsRow.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(dp(6), 1) })
        statsRow.addView(cardCostBox)
        panelTrack.addView(statsRow)

        panelTrack.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(8)) })

        rowFuelInputs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        etConsumption = createCompactInput("Consumo (L/100)", "6.8")
        etFuelPrice = createCompactInput("Precio (€/L)", "1.55")

        val btnFetchPrice = Button(this).apply {
            text = "⛽ Oficial"
            setTextColor(Color.WHITE)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            background = roundedBox("#0284C7", null, 10)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)).apply { leftMargin = dp(6) }
            setOnClickListener { fetchSpainFuelPrice() }
        }

        rowFuelInputs.addView(etConsumption, LinearLayout.LayoutParams(0, dp(40), 1f))
        rowFuelInputs.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(dp(6), 1) })
        rowFuelInputs.addView(etFuelPrice, LinearLayout.LayoutParams(0, dp(40), 1f))
        rowFuelInputs.addView(btnFetchPrice)
        panelTrack.addView(rowFuelInputs)

        panelTrack.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(8)) })

        btnToggleTrack = Button(this).apply {
            text = "▶  INICIAR RUTA"
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            background = roundedBox("#10B981", null, 12)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46))
            setOnClickListener { startTrackingRun() }
        }
        panelTrack.addView(btnToggleTrack)

        layoutActiveControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46))
        }

        btnPauseResume = Button(this).apply {
            text = "⏸ PAUSAR"
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            background = roundedBox("#F59E0B", null, 12)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            setOnClickListener {
                TrackService.toggleManualPause()
                updateTelemetryUI()
            }
        }

        val btnFinishTrack = Button(this).apply {
            text = "⏹ FINALIZAR"
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            background = roundedBox("#EF4444", null, 12)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { leftMargin = dp(8) }
            setOnClickListener { stopAndSaveRun() }
        }

        layoutActiveControls.addView(btnPauseResume)
        layoutActiveControls.addView(btnFinishTrack)
        panelTrack.addView(layoutActiveControls)

        bottomSheet.addView(panelTrack)

        panelRoutes = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        val filterBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
        }

        spinnerRouteFilter = Spinner(this).apply {
            background = roundedBox(bgCard, strokeCard, 8)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f)
        }

        val btnShowAllMap = Button(this).apply {
            text = "🌍 Ver Todas"
            setTextColor(Color.WHITE)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            background = roundedBox("#3B82F6", null, 8)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply { leftMargin = dp(6) }
            setOnClickListener { drawAllFilteredRoutesOnMap() }
        }

        val btnExportBackup = Button(this).apply {
            text = "💾 Backup"
            setTextColor(Color.WHITE)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            background = roundedBox("#059669", null, 8)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply { leftMargin = dp(6) }
            setOnClickListener { showBackupDialog() }
        }

        filterBar.addView(spinnerRouteFilter)
        filterBar.addView(btnShowAllMap)
        filterBar.addView(btnExportBackup)
        panelRoutes.addView(filterBar)

        tvRouteStatsSummary = TextView(this).apply {
            text = "Selecciona un filtro o pulsa una ruta"
            setTextColor(Color.parseColor(txtSecondary))
            textSize = 11f
            setPadding(dp(4), 0, dp(4), dp(6))
        }
        panelRoutes.addView(tvRouteStatsSummary)

        val scrollRoutes = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        routesContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scrollRoutes.addView(routesContainer)
        panelRoutes.addView(scrollRoutes)
        bottomSheet.addView(panelRoutes)

        panelGarage = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        val btnAddCar = Button(this).apply {
            text = "➕ AÑADIR VEHÍCULO O BICI"
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            background = roundedBox("#3B82F6", null, 10)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)).apply { bottomMargin = dp(8) }
            setOnClickListener { showAddOrEditVehicleDialog(null) }
        }
        panelGarage.addView(btnAddCar)

        val scrollGarage = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        garageContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scrollGarage.addView(garageContainer)
        panelGarage.addView(scrollGarage)
        bottomSheet.addView(panelGarage)

        rootLayout.addView(bottomSheet)
        setContentView(rootLayout)
    }

    private fun toggleTheme() {
        isDarkMode = !isDarkMode
        getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putBoolean("dark_mode", isDarkMode).apply()
        recreate()
    }

    private fun toggleHeatmapMode() {
        isHeatmapMode = !isHeatmapMode
        btnHeatmapToggle.text = if (isHeatmapMode) "🔥 Mapa Calor" else "🗺️ Normal"
        btnHeatmapToggle.setTextColor(Color.parseColor(if (isHeatmapMode) "#F97316" else "#38BDF8"))
        Toast.makeText(this, if (isHeatmapMode) "Modo Mapa de Calor activado" else "Modo de línea normal activado", Toast.LENGTH_SHORT).show()
    }

    private fun createTabButton(title: String, active: Boolean, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = title
            gravity = Gravity.CENTER
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(4), dp(8), dp(4), dp(8))
            setTextColor(Color.parseColor(if (active) "#F8FAFC" else txtSecondary))
            background = if (active) roundedBox("#1E293B", "#38BDF8", 8) else null
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onClick() }
        }
    }

    private fun switchTab(index: Int) {
        panelTrack.visibility = if (index == 0) View.VISIBLE else View.GONE
        panelRoutes.visibility = if (index == 1) View.VISIBLE else View.GONE
        panelGarage.visibility = if (index == 2) View.VISIBLE else View.GONE

        val tabs = listOf(tabTrack, tabRoutes, tabGarage)
        tabs.forEachIndexed { i, tv ->
            val active = i == index
            tv.setTextColor(Color.parseColor(if (active) "#F8FAFC" else txtSecondary))
            tv.background = if (active) roundedBox("#1E293B", "#38BDF8", 8) else null
        }

        if (index == 1) {
            setupRouteFilterSpinner()
            renderRoutesList()
        }
        if (index == 2) renderGarageList()
    }

    private fun createMetricCard(label: String, initialValue: String, unit: String, colorHex: String, weight: Float): Pair<LinearLayout, TextView> {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = roundedBox(bgCard, strokeCard, 12)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
        }
        val tvLabel = TextView(this).apply {
            text = label
            setTextColor(Color.parseColor(txtSecondary))
            textSize = 9f
            typeface = Typeface.DEFAULT_BOLD
        }
        val valueRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
        }
        val tvVal = TextView(this).apply {
            text = initialValue
            setTextColor(Color.parseColor(colorHex))
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
        }
        val tvUnit = TextView(this).apply {
            text = " $unit"
            setTextColor(Color.parseColor(txtSecondary))
            textSize = 10f
            setPadding(0, 0, 0, dp(2))
        }
        valueRow.addView(tvVal)
        valueRow.addView(tvUnit)
        box.addView(tvLabel)
        box.addView(valueRow)
        return Pair(box, tvVal)
    }

    private fun createCompactInput(hintText: String, defaultVal: String): EditText {
        return EditText(this).apply {
            hint = hintText
            setText(defaultVal)
            setTextColor(Color.parseColor(txtPrimary))
            setHintTextColor(Color.parseColor(txtSecondary))
            textSize = 12f
            setPadding(dp(10), dp(4), dp(10), dp(4))
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            background = roundedBox(bgCard, strokeCard, 10)
        }
    }

    private fun ensureDefaultGarage() {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        val carsStr = prefs.getString("cars_json", "[]") ?: "[]"
        val arr = JSONArray(carsStr)
        if (arr.length() == 0) {
            val defaultCar = JSONObject().apply {
                put("id", 1L)
                put("type", "car")
                put("brand", "Ford")
                put("model", "Fiesta ST")
                put("fuelType", "G95")
                put("odoKm", 0.0)
                put("estConsumption", 6.8)
            }
            arr.put(defaultCar)
            prefs.edit()
                .putString("cars_json", arr.toString())
                .putLong("active_car_id", 1L)
                .apply()
        }
    }

    private fun getCarsArray(): JSONArray {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        return JSONArray(prefs.getString("cars_json", "[]") ?: "[]")
    }

    private fun getActiveCar(): JSONObject {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        val activeId = prefs.getLong("active_car_id", 1L)
        val arr = getCarsArray()
        for (i in 0 until arr.length()) {
            val c = arr.getJSONObject(i)
            if (c.getLong("id") == activeId) return c
        }
        return arr.getJSONObject(0)
    }

    private fun refreshActiveCarEnvironment() {
        val car = getActiveCar()
        val isBike = car.optString("type", "car") == "bike"
        val icon = if (isBike) "🚲" else "🚗"
        val odo = car.optDouble("odoKm", 0.0)
        tvActiveCarHeader.text = "$icon ${car.getString("brand")} ${car.getString("model")} • ${String.format(Locale.US, "%.1f", odo)} km"

        if (isBike) {
            rowFuelInputs.visibility = View.GONE
            cardCostBox.visibility = View.GONE
        } else {
            rowFuelInputs.visibility = View.VISIBLE
            cardCostBox.visibility = View.VISIBLE
            val est = car.optDouble("estConsumption", 6.8)
            etConsumption.setText(String.format(Locale.US, "%.1f", est))
        }
    }

    private fun renderGarageList() {
        garageContainer.removeAllViews()
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        val activeId = prefs.getLong("active_car_id", 1L)
        val arr = getCarsArray()

        for (i in 0 until arr.length()) {
            val c = arr.getJSONObject(i)
            val id = c.getLong("id")
            val isCurrent = (id == activeId)
            val isBike = c.optString("type", "car") == "bike"

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = roundedBox(bgCard, if (isCurrent) "#38BDF8" else strokeCard, 12, if (isCurrent) 2 else 1)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
            }

            val title = TextView(this).apply {
                val badge = if (isCurrent) "  [ACTIVO]" else ""
                val icon = if (isBike) "🚲" else "🚗"
                text = "$icon ${c.getString("brand")} ${c.getString("model")}$badge"
                setTextColor(Color.parseColor(if (isCurrent) "#38BDF8" else txtPrimary))
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
            }

            val details = TextView(this).apply {
                val odo = String.format(Locale.US, "%.1f", c.optDouble("odoKm", 0.0))
                text = if (isBike) {
                    "Tipo: Bicicleta / Patinete (0.00 €)  |  Odómetro: $odo km"
                } else {
                    "Combustible: ${c.optString("fuelType", "G95")}  |  Consumo: ${c.optDouble("estConsumption", 6.8)} L/100  |  Odómetro: $odo km"
                }
                setTextColor(Color.parseColor(txtSecondary))
                textSize = 11f
                setPadding(0, dp(3), 0, dp(8))
            }

            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

            if (!isCurrent) {
                val btnSelect = Button(this).apply {
                    text = "✅ Seleccionar"
                    textSize = 11f
                    setTextColor(Color.WHITE)
                    background = roundedBox("#10B981", null, 8)
                    layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f).apply { rightMargin = dp(6) }
                    setOnClickListener {
                        prefs.edit().putLong("active_car_id", id).apply()
                        refreshActiveCarEnvironment()
                        renderGarageList()
                    }
                }
                actions.addView(btnSelect)
            }

            val btnEdit = Button(this).apply {
                text = "✏️ Editar"
                textSize = 11f
                setTextColor(Color.WHITE)
                background = roundedBox("#3B82F6", null, 8)
                layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f).apply { rightMargin = dp(6) }
                setOnClickListener { showAddOrEditVehicleDialog(c) }
            }
            actions.addView(btnEdit)

            if (arr.length() > 1) {
                val btnDel = Button(this).apply {
                    text = "🗑️"
                    textSize = 11f
                    setTextColor(Color.WHITE)
                    background = roundedBox("#EF4444", null, 8)
                    layoutParams = LinearLayout.LayoutParams(dp(42), dp(32))
                    setOnClickListener { deleteVehicle(id) }
                }
                actions.addView(btnDel)
            }

            card.addView(title)
            card.addView(details)
            card.addView(actions)
            garageContainer.addView(card)
        }
    }

    private fun showAddOrEditVehicleDialog(existingCar: JSONObject?) {
        val isEdit = existingCar != null
        val dialogLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(8))
        }

        val typeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("🚗 Coche / Moto (Usa Combustible)", "🚲 Bicicleta / Patinete (Coste 0 €)"))
        }
        val inputBrand = EditText(this).apply { hint = "Marca (ej. Ford, Orbea)" }
        val inputModel = EditText(this).apply { hint = "Modelo (ej. Fiesta ST)" }
        val fuelSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("Gasolina 95 E5 (G95)", "Gasolina 98 E5 (G98)", "Diésel Gasóleo A (GOA)", "Diésel Premium (GOA+)", "GLP Autogás (GLP)"))
        }
        val inputCons = EditText(this).apply {
            hint = "Consumo medio (L/100km)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText("6.8")
        }
        val inputOdo = EditText(this).apply {
            hint = "Kilómetros actuales (Odómetro)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText("0.0")
        }

        if (isEdit) {
            val t = existingCar!!.optString("type", "car")
            typeSpinner.setSelection(if (t == "bike") 1 else 0)
            inputBrand.setText(existingCar.optString("brand", ""))
            inputModel.setText(existingCar.optString("model", ""))
            inputCons.setText(existingCar.optDouble("estConsumption", 6.8).toString())
            inputOdo.setText(existingCar.optDouble("odoKm", 0.0).toString())
        }

        dialogLayout.addView(typeSpinner)
        dialogLayout.addView(inputBrand)
        dialogLayout.addView(inputModel)
        dialogLayout.addView(fuelSpinner)
        dialogLayout.addView(inputCons)
        dialogLayout.addView(inputOdo)

        AlertDialog.Builder(this)
            .setTitle(if (isEdit) "Editar Vehículo" else "Nuevo Vehículo")
            .setView(dialogLayout)
            .setPositiveButton("Guardar") { _, _ ->
                val isBike = typeSpinner.selectedItemPosition == 1
                val brand = inputBrand.text.toString().trim().ifEmpty { if (isBike) "Bici" else "Coche" }
                val model = inputModel.text.toString().trim().ifEmpty { " Principal" }
                val fuelCode = when (fuelSpinner.selectedItemPosition) {
                    1 -> "G98"; 2 -> "GOA"; 3 -> "GOA+"; 4 -> "GLP"; else -> "G95"
                }
                val cons = inputCons.text.toString().replace(',', '.').toDoubleOrNull() ?: 6.8
                val odo = inputOdo.text.toString().replace(',', '.').toDoubleOrNull() ?: 0.0

                val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
                val arr = getCarsArray()

                if (isEdit) {
                    val editId = existingCar!!.getLong("id")
                    for (i in 0 until arr.length()) {
                        val c = arr.getJSONObject(i)
                        if (c.getLong("id") == editId) {
                            c.put("type", if (isBike) "bike" else "car")
                            c.put("brand", brand)
                            c.put("model", model)
                            c.put("fuelType", fuelCode)
                            c.put("estConsumption", cons)
                            c.put("odoKm", odo)
                            break
                        }
                    }
                } else {
                    val newId = System.currentTimeMillis()
                    val newCar = JSONObject().apply {
                        put("id", newId)
                        put("type", if (isBike) "bike" else "car")
                        put("brand", brand)
                        put("model", model)
                        put("fuelType", fuelCode)
                        put("estConsumption", cons)
                        put("odoKm", odo)
                    }
                    arr.put(newCar)
                    prefs.edit().putLong("active_car_id", newId).apply()
                }

                prefs.edit().putString("cars_json", arr.toString()).apply()
                refreshActiveCarEnvironment()
                renderGarageList()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun deleteVehicle(carId: Long) {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        val arr = getCarsArray()
        val newArr = JSONArray()
        for (i in 0 until arr.length()) {
            val c = arr.getJSONObject(i)
            if (c.getLong("id") != carId) newArr.put(c)
        }
        val nextActive = newArr.getJSONObject(0).getLong("id")
        prefs.edit().putString("cars_json", newArr.toString()).putLong("active_car_id", nextActive).apply()
        refreshActiveCarEnvironment()
        renderGarageList()
    }

    private fun startTrackingRun() {
        saveFuelParams()
        clearMapRoutes()
        val intent = Intent(this, TrackService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent)
        else startService(intent)
        updateTelemetryUI()
    }

    private fun stopAndSaveRun() {
        val dist = TrackService.distanceKm
        val peak = TrackService.maxSpeedKmh
        val durationSec = TrackService.activeDurationSec
        val avg = if (durationSec > 5) (dist / (durationSec / 3600.0)) else 0.0
        val pointsCopy = TrackService.routePoints.toList()

        val car = getActiveCar()
        val isBike = car.optString("type", "car") == "bike"
        val cons = if (isBike) 0.0 else (etConsumption.text.toString().replace(',', '.').toDoubleOrNull() ?: 6.8)
        val price = if (isBike) 0.0 else (etFuelPrice.text.toString().replace(',', '.').toDoubleOrNull() ?: 1.55)
        val fuelLiters = (dist / 100.0) * cons
        val totalCost = fuelLiters * price

        stopService(Intent(this, TrackService::class.java))

        if (dist >= 0.01 || pointsCopy.size >= 2) {
            saveRouteRecord(dist, peak, avg, durationSec, fuelLiters, totalCost, pointsCopy)
            incrementCarOdometer(car.getLong("id"), dist)
            refreshActiveCarEnvironment()
            Toast.makeText(this, "✅ Ruta guardada en el historial", Toast.LENGTH_LONG).show()
            switchTab(1)
        } else {
            Toast.makeText(this, "Ruta descartada (sin distancia recorrida)", Toast.LENGTH_SHORT).show()
        }
        updateTelemetryUI()
    }

    private fun incrementCarOdometer(carId: Long, addedKm: Double) {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        val arr = getCarsArray()
        for (i in 0 until arr.length()) {
            val c = arr.getJSONObject(i)
            if (c.getLong("id") == carId) {
                val current = c.optDouble("odoKm", 0.0)
                c.put("odoKm", current + addedKm)
                break
            }
        }
        prefs.edit().putString("cars_json", arr.toString()).apply()
    }

    private fun updateTelemetryUI() {
        val isTracking = TrackService.isTracking
        val isPaused = TrackService.isPaused
        val autoPaused = TrackService.isAutoPaused

        if (isTracking) {
            btnToggleTrack.visibility = View.GONE
            layoutActiveControls.visibility = View.VISIBLE

            when {
                isPaused -> {
                    tvStatusBadge.text = "⏸ PAUSADO"
                    tvStatusBadge.setTextColor(Color.parseColor("#F59E0B"))
                    btnPauseResume.text = "▶ REANUDAR"
                    btnPauseResume.background = roundedBox("#10B981", null, 12)
                }
                autoPaused -> {
                    tvStatusBadge.text = "🚦 AUTO-PAUSA"
                    tvStatusBadge.setTextColor(Color.parseColor("#F59E0B"))
                    btnPauseResume.text = "⏸ PAUSAR"
                    btnPauseResume.background = roundedBox("#F59E0B", null, 12)
                }
                else -> {
                    tvStatusBadge.text = "● GRABANDO"
                    tvStatusBadge.setTextColor(Color.parseColor("#10B981"))
                    btnPauseResume.text = "⏸ PAUSAR"
                    btnPauseResume.background = roundedBox("#F59E0B", null, 12)
                }
            }
        } else {
            btnToggleTrack.visibility = View.VISIBLE
            layoutActiveControls.visibility = View.GONE
            tvStatusBadge.text = "EN ESPERA"
            tvStatusBadge.setTextColor(Color.parseColor(txtSecondary))
        }

        val speed = TrackService.currentSpeedKmh
        val peak = TrackService.maxSpeedKmh
        val dist = TrackService.distanceKm
        val sec = TrackService.activeDurationSec
        val avg = if (sec > 5) (dist / (sec / 3600.0)) else 0.0

        tvSpeed.text = String.format(Locale.US, "%.0f", speed)
        tvPeakSpeed.text = String.format(Locale.US, "%.0f", peak)
        tvAvgSpeed.text = String.format(Locale.US, "%.1f", avg)
        tvDistance.text = String.format(Locale.US, "%.2f", dist)

        val mins = sec / 60
        val remSec = sec % 60
        tvDuration.text = String.format(Locale.US, "%02d:%02d", mins, remSec)

        val cons = etConsumption.text.toString().replace(',', '.').toDoubleOrNull() ?: 0.0
        val price = etFuelPrice.text.toString().replace(',', '.').toDoubleOrNull() ?: 0.0
        val cost = (dist / 100.0) * cons * price
        tvCost.text = String.format(Locale.US, "%.2f", cost)

        val pts = TrackService.routePoints
        if (isTracking && pts.isNotEmpty()) {
            livePolyline.setPoints(pts)
            mapView.invalidate()

            val latestPt = pts.last()
            if (!isCenteredOnce) {
                mapView.controller.animateTo(latestPt)
                isCenteredOnce = true
            }
        }
    }

    private fun fetchSpainFuelPrice() {
        val car = getActiveCar()
        val fuelType = car.optString("fuelType", "G95")
        Toast.makeText(this, "Consultando Ministerio ($fuelType)...", Toast.LENGTH_SHORT).show()

        Thread {
            try {
                val url = URL("https://sedeaplicaciones.minetur.gob.es/ServiciosRESTCarburantes/PreciosCarburantes/EstacionesTerrestres/")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 10000
                conn.readTimeout = 10000

                val reader = BufferedReader(InputStreamReader(conn.inputStream))
                val response = reader.readText()
                reader.close()

                val json = JSONObject(response)
                val lista = json.getJSONArray("ListaEESSPrecio")
                val fieldName = when (fuelType) {
                    "G98" -> "Precio Gasolina 98 E5"
                    "GOA" -> "Precio Gasoleo A"
                    "GOA+" -> "Precio Gasoleo Premium"
                    "GLP" -> "Precio Gases licuados del petroleo"
                    else -> "Precio Gasolina 95 E5"
                }

                var sum = 0.0
                var count = 0
                val limit = minOf(lista.length(), 350)
                for (i in 0 until limit) {
                    val st = lista.getJSONObject(i)
                    val raw = st.optString(fieldName, "").replace(',', '.')
                    val p = raw.toDoubleOrNull()
                    if (p != null && p > 0.5) {
                        sum += p
                        count++
                    }
                }

                if (count > 0) {
                    val avgPrice = sum / count
                    runOnUiThread {
                        etFuelPrice.setText(String.format(Locale.US, "%.3f", avgPrice))
                        saveFuelParams()
                        Toast.makeText(this, "⛽ Media oficial $fuelType: ${String.format(Locale.US, "%.3f", avgPrice)} €/L", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Sin conexión al servidor del Ministerio", Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    private fun saveRouteRecord(
        distKm: Double, peakKmh: Double, avgKmh: Double, durationSec: Long,
        liters: Double, costEur: Double, points: List<GeoPoint>
    ) {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString("routes_json", "[]") ?: "[]")

        val car = getActiveCar()
        val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

        val ptsArray = JSONArray()
        val step = if (points.size > 400) (points.size / 400) else 1
        for (i in points.indices step step) {
            val pt = points[i]
            ptsArray.put(JSONObject().apply {
                put("lat", pt.latitude)
                put("lon", pt.longitude)
                put("spd", avgKmh)
            })
        }

        val obj = JSONObject().apply {
            put("id", System.currentTimeMillis())
            put("name", "Ruta ${arr.length() + 1} (${car.getString("model")})")
            put("date", sdf.format(Date()))
            put("carId", car.getLong("id"))
            put("carName", "${car.getString("brand")} ${car.getString("model")}")
            put("distKm", distKm)
            put("peakKmh", peakKmh)
            put("avgKmh", avgKmh)
            put("durationSec", durationSec)
            put("liters", liters)
            put("costEur", costEur)
            put("points", ptsArray)
        }

        val newArr = JSONArray()
        newArr.put(obj)
        for (i in 0 until arr.length()) newArr.put(arr.getJSONObject(i))
        prefs.edit().putString("routes_json", newArr.toString()).apply()
    }

    private fun setupRouteFilterSpinner() {
        val cars = getCarsArray()
        val names = mutableListOf("🚘 Todos los vehículos")
        val ids = mutableListOf(-1L)

        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            names.add("${c.getString("brand")} ${c.getString("model")}")
            ids.add(c.getLong("id"))
        }

        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, names)
        spinnerRouteFilter.adapter = adapter
        spinnerRouteFilter.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                selectedFilterCarId = ids[position]
                renderRoutesList()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun renderRoutesList() {
        routesContainer.removeAllViews()
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString("routes_json", "[]") ?: "[]")

        var totalDist = 0.0
        var totalCost = 0.0
        var count = 0

        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            val routeCarId = r.optLong("carId", -1L)
            if (selectedFilterCarId != -1L && routeCarId != selectedFilterCarId) continue

            count++
            val dist = r.optDouble("distKm", 0.0)
            val cost = r.optDouble("costEur", 0.0)
            totalDist += dist
            totalCost += cost

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = roundedBox(bgCard, strokeCard, 12)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
            }

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val tvTitle = TextView(this).apply {
                text = r.optString("name", "Ruta")
                setTextColor(Color.parseColor(txtPrimary))
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }

            val tvDate = TextView(this).apply {
                text = r.optString("date", "")
                setTextColor(Color.parseColor(txtSecondary))
                textSize = 10f
            }

            topRow.addView(tvTitle)
            topRow.addView(tvDate)

            val durSec = r.optLong("durationSec", 0L)
            val mins = durSec / 60
            val secs = durSec % 60

            val tvInfo = TextView(this).apply {
                text = "🚘 ${r.optString("carName", "Vehículo")}\n" +
                        "🛣️ ${String.format(Locale.US, "%.2f", dist)} km  •  ⏱️ ${mins}m ${secs}s  •  💶 ${String.format(Locale.US, "%.2f", cost)} €\n" +
                        "🚀 Punta: ${String.format(Locale.US, "%.0f", r.optDouble("peakKmh", 0.0))} km/h  •  📊 Media: ${String.format(Locale.US, "%.1f", r.optDouble("avgKmh", 0.0))} km/h"
                setTextColor(Color.parseColor("#CBD5E1"))
                textSize = 11f
                setPadding(0, dp(4), 0, dp(8))
            }

            val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

            val btnMap = Button(this).apply {
                text = "🗺️ Trazado"
                textSize = 10f
                setTextColor(Color.WHITE)
                background = roundedBox("#0284C7", null, 8)
                layoutParams = LinearLayout.LayoutParams(0, dp(32), 1.1f).apply { rightMargin = dp(5) }
                setOnClickListener { drawSingleRouteOnMap(r) }
            }

            val btnRename = Button(this).apply {
                text = "✏️ Nombre"
                textSize = 10f
                setTextColor(Color.WHITE)
                background = roundedBox("#475569", null, 8)
                layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f).apply { rightMargin = dp(5) }
                setOnClickListener { showRenameRouteDialog(r.getLong("id"), r.optString("name", "Ruta")) }
            }

            val btnGpx = Button(this).apply {
                text = "📤 GPX"
                textSize = 10f
                setTextColor(Color.WHITE)
                background = roundedBox("#059669", null, 8)
                layoutParams = LinearLayout.LayoutParams(0, dp(32), 0.9f).apply { rightMargin = dp(5) }
                setOnClickListener { shareRouteGpx(r) }
            }

            val btnDelete = Button(this).apply {
                text = "🗑️"
                textSize = 10f
                setTextColor(Color.WHITE)
                background = roundedBox("#EF4444", null, 8)
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(32))
                setOnClickListener { deleteRoute(r.getLong("id")) }
            }

            btnRow.addView(btnMap)
            btnRow.addView(btnRename)
            btnRow.addView(btnGpx)
            btnRow.addView(btnDelete)

            card.addView(topRow)
            card.addView(tvInfo)
            card.addView(btnRow)
            routesContainer.addView(card)
        }

        tvRouteStatsSummary.text = "📊 Total ($count rutas): ${String.format(Locale.US, "%.2f", totalDist)} km  |  Gasto acumulado: ${String.format(Locale.US, "%.2f", totalCost)} €"
    }

    private fun clearMapRoutes() {
        mapRouteLines.forEach { mapView.overlays.remove(it) }
        mapRouteLines.clear()
        mapView.invalidate()
    }

    private fun speedToColor(spd: Double, maxSpd: Double): Int {
        val ratio = (spd / maxSpd.coerceAtLeast(50.0)).coerceIn(0.0, 1.0)
        return when {
            ratio < 0.45 -> Color.parseColor("#10B981")
            ratio < 0.75 -> Color.parseColor("#F59E0B")
            else -> Color.parseColor("#F43F5E")
        }
    }

    private fun drawSingleRouteOnMap(routeObj: JSONObject) {
        clearMapRoutes()
        val ptsArr = routeObj.optJSONArray("points") ?: return
        if (ptsArr.length() < 2) {
            Toast.makeText(this, "Esta ruta no tiene suficientes puntos GPS", Toast.LENGTH_SHORT).show()
            return
        }

        val geoPoints = mutableListOf<GeoPoint>()
        val peak = routeObj.optDouble("peakKmh", 100.0)

        for (i in 0 until ptsArr.length()) {
            val p = ptsArr.getJSONObject(i)
            geoPoints.add(GeoPoint(p.getDouble("lat"), p.getDouble("lon")))
        }

        if (isHeatmapMode) {
            for (i in 0 until ptsArr.length() - 1) {
                val p1 = ptsArr.getJSONObject(i)
                val p2 = ptsArr.getJSONObject(i + 1)
                val seg = Polyline().apply {
                    outlinePaint.color = speedToColor(p2.optDouble("spd", 50.0), peak)
                    outlinePaint.strokeWidth = 14f
                    setPoints(listOf(GeoPoint(p1.getDouble("lat"), p1.getDouble("lon")), GeoPoint(p2.getDouble("lat"), p2.getDouble("lon"))))
                }
                mapRouteLines.add(seg)
                mapView.overlays.add(seg)
            }
        } else {
            val poly = Polyline().apply {
                outlinePaint.color = Color.parseColor("#10B981")
                outlinePaint.strokeWidth = 13f
                setPoints(geoPoints)
            }
            mapRouteLines.add(poly)
            mapView.overlays.add(poly)
        }

        mapView.invalidate()
        try {
            val box = BoundingBox.fromGeoPoints(geoPoints)
            mapView.zoomToBoundingBox(box, true, dp(36))
        } catch (_: Exception) {
            mapView.controller.animateTo(geoPoints.first())
        }
    }

    private fun drawAllFilteredRoutesOnMap() {
        clearMapRoutes()
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString("routes_json", "[]") ?: "[]")
        val palette = listOf("#38BDF8", "#10B981", "#F59E0B", "#A855F7", "#F43F5E", "#EC4899")
        val allPoints = mutableListOf<GeoPoint>()

        var colorIdx = 0
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            val routeCarId = r.optLong("carId", -1L)
            if (selectedFilterCarId != -1L && routeCarId != selectedFilterCarId) continue

            val ptsArr = r.optJSONArray("points") ?: continue
            if (ptsArr.length() < 2) continue

            val geoPoints = mutableListOf<GeoPoint>()
            for (k in 0 until ptsArr.length()) {
                val p = ptsArr.getJSONObject(k)
                val gp = GeoPoint(p.getDouble("lat"), p.getDouble("lon"))
                geoPoints.add(gp)
                allPoints.add(gp)
            }

            val poly = Polyline().apply {
                outlinePaint.color = Color.parseColor(palette[colorIdx % palette.size])
                outlinePaint.strokeWidth = 10f
                setPoints(geoPoints)
            }
            colorIdx++
            mapRouteLines.add(poly)
            mapView.overlays.add(poly)
        }

        mapView.invalidate()
        if (allPoints.isNotEmpty()) {
            try {
                val box = BoundingBox.fromGeoPoints(allPoints)
                mapView.zoomToBoundingBox(box, true, dp(36))
            } catch (_: Exception) {}
        }
    }

    private fun shareRouteGpx(r: JSONObject) {
        val ptsArr = r.optJSONArray("points") ?: JSONArray()
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"RutaCost @Alheoc\">\n<trk><name>${r.optString("name")}</name><trkseg>\n")
        for (i in 0 until ptsArr.length()) {
            val p = ptsArr.getJSONObject(i)
            sb.append("<trkpt lat=\"${p.getDouble("lat")}\" lon=\"${p.getDouble("lon")}\"></trkpt>\n")
        }
        sb.append("</trkseg></trk></gpx>")

        val sendIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, sb.toString())
            putExtra(Intent.EXTRA_SUBJECT, "${r.optString("name")}.gpx")
            type = "text/plain"
        }
        startActivity(Intent.createChooser(sendIntent, "Exportar trazado GPX"))
    }

    private fun showBackupDialog() {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        val options = arrayOf("📤 Copiar Copia de Seguridad Completa (Portapapeles)", "📥 Restaurar Copia de Seguridad")
        AlertDialog.Builder(this)
            .setTitle("💾 Copia de Seguridad RutaCost")
            .setItems(options) { _, which ->
                if (which == 0) {
                    val fullBackup = JSONObject().apply {
                        put("cars", JSONArray(prefs.getString("cars_json", "[]")))
                        put("routes", JSONArray(prefs.getString("routes_json", "[]")))
                        put("stages", JSONArray(prefs.getString("stages_json", "[]")))
                    }
                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("RutaCostBackup", fullBackup.toString()))
                    Toast.makeText(this, "✅ Backup completo copiado al portapapeles", Toast.LENGTH_LONG).show()
                } else {
                    val input = EditText(this).apply { hint = "Pega aquí tu JSON de Backup" }
                    AlertDialog.Builder(this)
                        .setTitle("📥 Restaurar Backup")
                        .setView(input)
                        .setPositiveButton("Restaurar") { _, _ ->
                            try {
                                val obj = JSONObject(input.text.toString().trim())
                                prefs.edit()
                                    .putString("cars_json", obj.getJSONArray("cars").toString())
                                    .putString("routes_json", obj.getJSONArray("routes").toString())
                                    .putString("stages_json", obj.getJSONArray("stages").toString())
                                    .apply()
                                refreshActiveCarEnvironment()
                                renderRoutesList()
                                Toast.makeText(this, "✅ Todos los datos han sido restaurados", Toast.LENGTH_LONG).show()
                            } catch (e: Exception) {
                                Toast.makeText(this, "Error: formato de backup no válido", Toast.LENGTH_SHORT).show()
                            }
                        }
                        .show()
                }
            }
            .show()
    }

    private fun showRenameRouteDialog(routeId: Long, currentName: String) {
        val input = EditText(this).apply { setText(currentName) }
        AlertDialog.Builder(this)
            .setTitle("Renombrar Ruta")
            .setView(input)
            .setPositiveButton("Guardar") { _, _ ->
                val newName = input.text.toString().trim().ifEmpty { currentName }
                val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
                val arr = JSONArray(prefs.getString("routes_json", "[]") ?: "[]")
                for (i in 0 until arr.length()) {
                    val r = arr.getJSONObject(i)
                    if (r.getLong("id") == routeId) {
                        r.put("name", newName)
                        break
                    }
                }
                prefs.edit().putString("routes_json", arr.toString()).apply()
                renderRoutesList()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun deleteRoute(routeId: Long) {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        val arr = JSONArray(prefs.getString("routes_json", "[]") ?: "[]")
        val newArr = JSONArray()
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            if (r.getLong("id") != routeId) newArr.put(r)
        }
        prefs.edit().putString("routes_json", newArr.toString()).apply()
        clearMapRoutes()
        renderRoutesList()
    }

    private fun saveFuelParams() {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("last_cons", etConsumption.text.toString())
            .putString("last_price", etFuelPrice.text.toString())
            .apply()
    }

    private fun loadSavedFuelParams() {
        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        etConsumption.setText(prefs.getString("last_cons", "6.8"))
        etFuelPrice.setText(prefs.getString("last_price", "1.55"))
    }

    private fun checkAndRequestPermissions() {
        val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = perms.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 101)
        } else {
            setupMapLocationOverlay()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        setupMapLocationOverlay()
    }

    private fun setupMapLocationOverlay() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            locationOverlay = MyLocationNewOverlay(GpsMyLocationProvider(this), mapView).apply {
                enableMyLocation()
                enableFollowLocation()
            }
            mapView.overlays.add(locationOverlay)
        }
    }
}
