// ARCHIVO 4: RutaCostScreensController.kt (2371 lineas)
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


// =========================================================================================
// CONTROLADOR DE SECCIONES (C) - TRAMOS, GARAJE, LOGROS, PERFIL, AJUSTES Y DIÁLOGOS
// =========================================================================================

internal fun MainActivity.showQuickFuelAdjustDialog() {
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


internal fun MainActivity.showFinishTripReviewDialog(carId: Long, distKm: Double, durationSec: Long, avgSpdKmh: Double) {
    val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
    val recCons = getAverageConsumptionForCar(carId)
    val rememberedPriceStr = prefs.getString("last_price", etFuelPrice?.text?.toString() ?: "1.55") ?: "1.55"
    val rememberedPrice = parseDoubleSafe(rememberedPriceStr).takeIf { it > 0.1 } ?: 1.55

    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(48, 28, 48, 12)
    }

    val mins = durationSec / 60
    val remSec = durationSec % 60
    box.addView(TextView(this).apply {
        text = "🚗 ${getActiveCarName()}\n📏 ${String.format(Locale.US, "%.2f", distKm)} km  •  ⏱️ ${String.format("%02d:%02d", mins, remSec)}  •  ⚡ ${String.format(Locale.US, "%.1f", avgSpdKmh)} km/h"
        textSize = 13f
        setPadding(0, 0, 0, 16)
    })

    val inCons = EditText(this).apply {
        setText(String.format(Locale.US, "%.2f", recCons))
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
    }
    val inPrice = EditText(this).apply {
        setText(String.format(Locale.US, "%.3f", rememberedPrice))
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
    }

    box.addView(TextView(this).apply {
        text = tr("Consumo medio recomendado (L/100km):", "Recommended avg consumption (L/100km):")
    })
    box.addView(inCons)
    box.addView(TextView(this).apply {
        text = tr("Precio gasolina recordado (€/L):", "Remembered fuel price (€/L):")
        setPadding(0, 14, 0, 0)
    })
    box.addView(inPrice)

    AlertDialog.Builder(this)
        .setTitle(tr("🏁 Finalizar y Guardar Ruta", "🏁 Finish & Save Route"))
        .setView(box)
        .setCancelable(false)
        .setPositiveButton(tr("💾 Guardar Ruta", "💾 Save Route")) { _, _ ->
            val finalCons = parseDoubleSafe(inCons.text.toString()).takeIf { it > 0.1 } ?: recCons
            val finalPrice = parseDoubleSafe(inPrice.text.toString()).takeIf { it > 0.1 } ?: rememberedPrice
            val priceStr = String.format(Locale.US, "%.3f", finalPrice)
            val consStr = String.format(Locale.US, "%.2f", finalCons)

            prefs.edit()
                .putString("last_price", priceStr)
                .putString("last_cons", consStr)
                .apply()
            etFuelPrice?.setText(priceStr)
            etConsumption?.setText(consStr)

            val unlocked = saveCurrentTripAndCheckAchievements(finalCons, finalPrice)
            stopService(Intent(this, TrackService::class.java))
            updateButtonState(false)
            renderRecentHistory()
            updateLiveUI()
            if (unlocked.isNotEmpty()) {
                AlertDialog.Builder(this)
                    .setTitle(tr("🏆 ¡LOGRO DESBLOQUEADO!", "🏆 TROPHY UNLOCKED!"))
                    .setMessage(unlocked.joinToString("\n") { "• 🏆 $it" })
                    .setPositiveButton("OK", null)
                    .show()
            }
        }
        .setNeutralButton(tr("Seguir grabando", "Keep recording"), null)
        .setNegativeButton(tr("Descartar", "Discard")) { _, _ ->
            stopService(Intent(this, TrackService::class.java))
            updateButtonState(false)
            Toast.makeText(this, tr("Ruta descartada", "Route discarded"), Toast.LENGTH_SHORT).show()
        }
        .show()
}

internal fun MainActivity.showRecentTripsBottomSheet() {
    val scroll = SwipeScrollView(this).apply { setBackgroundColor(pc("#0B0F19")) }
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

    val listContainer = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, 16, 0, 0)
    }
    // Deslizar a los lados cambia de vehículo (Todos -> coche 1 -> coche 2 ...)
    scroll.onSwipe = { dir ->
        val n = labels.size
        val cur = ids.indexOf(recentFilterCarId).coerceAtLeast(0)
        animateSwap(listContainer, dir) { filterSpin.setSelection(((cur + dir) % n + n) % n) }
    }

    fun populateSheetList() {
        listContainer.removeAllViews()
        createHistorySelectionBar { populateSheetList() }?.let { listContainer.addView(it) }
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
        .setOnDismissListener {
            historySelectMode = false
            historySelectedKeys.clear()
        }
        .show()
}


internal fun MainActivity.pickCarPhoto(onPicked: (String) -> Unit) {
    pendingPhotoCallback = onPicked
    val intent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
    startActivityForResult(Intent.createChooser(intent, tr("Foto del vehículo", "Vehicle photo")), REQ_PICK_PHOTO)
}


// ==================== SECCIÓN DE TRAMOS (CON MAPA UN 65% MÁS GRANDE: 1100px) ====================

internal fun MainActivity.renderStagesSection() {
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
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, mapH(1100)).apply { bottomMargin = 18 }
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
    mapFrame.addView(createFollowToggleButton(stageMapFollow) { on ->
        stageMapFollow = on
        if (on) {
            mapUserTouchMs = 0L
            val loc = currentUserGeoPoint ?: TrackService.currentGeoPoint
            if (loc != null) {
                if (sMap.zoomLevelDouble < 15.5) sMap.controller.setZoom(16.0)
                sMap.controller.animateTo(loc)
            }
        }
        Toast.makeText(this, if (on) tr("🎯 Modo centrado: ON", "🎯 Follow mode: ON") else tr("🎯 Modo centrado: OFF", "🎯 Follow mode: OFF"), Toast.LENGTH_SHORT).show()
    }.apply {
        layoutParams = FrameLayout.LayoutParams(124, 124, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, 20, 20) }
    })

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
        if (isAttackingStage) tr("❌ ABORTAR TRAMO", "❌ ABORT STAGE")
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

internal fun MainActivity.showStageRunDetailDialog(stageObj: JSONObject, runIdx: Int, runObj: JSONObject) {
    val scroll = ScrollView(this).apply { setBackgroundColor(pc("#0B0F19")) }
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

    box.addView(label("⏱️ ${formatSecToMinSecTenths(tSec)}   •   📏 ${String.format("%.2f", distKm)} km", 18f, "#10B981", true))
    box.addView(label("${tr("Media", "Avg")}: ${String.format("%.1f", avgSpd)} km/h   |   🔴 ${tr("Punta", "Peak")}: ${String.format("%.0f", maxSpd)} km/h", 13f, "#F8FAFC").apply { setPadding(0, 4, 0, 14) })

    val dMap = MapView(this).apply {
        setTileSource(TileSourceFactory.MAPNIK)
        setMultiTouchControls(true)
        controller.setZoom(15.2)
        controller.setCenter(maxPt ?: pts.firstOrNull() ?: GeoPoint(40.4168, -3.7038))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, mapH(580)).apply { bottomMargin = 10 }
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
        getEndFlag = { GeoPoint(stageObj.optDouble("endLat"), stageObj.optDouble("endLon")) }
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
        box.addView(createSelectableGraphSection(spds, alts, distKm, runIsBike))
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
            AlertDialog.Builder(this@showStageRunDetailDialog)
                .setTitle(tr("⚠️ Confirmar borrado", "⚠️ Confirm delete"))
                .setMessage(tr("¿Seguro que deseas borrar este tiempo de tramo?", "Are you sure you want to delete this stage run?"))
                .setPositiveButton(tr("Sí, borrar", "Yes, delete")) { _, _ ->
                    val runs = stageObj.optJSONArray("runs") ?: JSONArray()
                    val updated = JSONArray()
                    for (i in 0 until runs.length()) if (i != runIdx) updated.put(runs.getJSONObject(i))
                    stageObj.put("runs", updated)
                    val allStages = getStagesArray()
                    allStages.put(selectedStageIdx, stageObj)
                    saveStagesArray(allStages)
                    renderStagesSection()
                }
                .setNegativeButton(tr("Cancelar", "Cancel"), null)
                .show()
        }
        .setPositiveButton(tr("Cerrar", "Close"), null)
        .show()
}

internal fun MainActivity.promptSaveMarkedStage(startPt: GeoPoint, endPt: GeoPoint, roadPts: List<GeoPoint>, distKm: Double) {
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

internal fun MainActivity.startLiveStageRecording(isNewStage: Boolean) {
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
    MainActivity.liveStageDeltaText = ""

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

internal fun MainActivity.abortStageAttack() {
    stageTickHandler.removeCallbacks(stageTickRunnable)
    isAttackingStage = false
    isRecordingNewStage = false
    MainActivity.liveStageDeltaText = ""
    Toast.makeText(this, tr("Intento abortado (la ruta principal sigue activa)", "Attempt aborted (main route still active)"), Toast.LENGTH_SHORT).show()
    renderStagesSection()
}

internal fun MainActivity.updateStageLiveTelemetry() {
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
                MainActivity.liveStageDeltaText = dStr
                tvDeltaBig?.text = dStr
                tvDeltaBig?.setTextColor(pc(if (delta <= 0.0) "#10B981" else "#F43F5E"))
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
        tvDeltaBig?.setTextColor(pc("#FBBF24"))
    }

    stageMap?.invalidate()
}


internal fun MainActivity.finishLiveStageRecording(isNewStage: Boolean) {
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
    MainActivity.liveStageDeltaText = ""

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


internal fun MainActivity.showStageComparisonDialog(stageObj: JSONObject) {
    val runs = stageObj.optJSONArray("runs") ?: return
    if (runs.length() < 2) return

    val scroll = ScrollView(this).apply { setBackgroundColor(pc("#0B0F19")) }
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


// ==================== GARAJE CON DESPLEGABLE COCHE VS PATINETE / BICICLETA ====================

internal fun MainActivity.showAddCarDialog(onCreated: (() -> Unit)? = null) {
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
        adapter = ArrayAdapter(this@showAddCarDialog, android.R.layout.simple_spinner_dropdown_item, listOf(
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

internal fun MainActivity.showEditCarDialog(carIndex: Int, carObj: JSONObject) {
    var chosenPhotoB64 = carObj.optString("photoBase64", "")
    var selectedType = carObj.optString("type", "car")
    val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 32, 48, 16) }

    val typeSpinner = Spinner(this).apply {
        adapter = ArrayAdapter(this@showEditCarDialog, android.R.layout.simple_spinner_dropdown_item, listOf(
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
            val cTitle = "${carObj.optString("brand")} ${carObj.optString("model")}".trim()
            AlertDialog.Builder(this@showEditCarDialog)
                .setTitle(tr("⚠️ Borrar vehículo", "⚠️ Delete vehicle"))
                .setMessage(tr("¿Seguro que deseas eliminar '$cTitle' del garaje?", "Are you sure you want to delete '$cTitle' from the garage?"))
                .setPositiveButton(tr("Sí, borrar", "Yes, delete")) { _, _ ->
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
        .setNegativeButton(tr("Cancelar", "Cancel"), null)
        .show()
}

internal fun MainActivity.renderGarageSection() {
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
            infoCol.addView(label(tr("🚵 Bici / VMP", "🚵 Bike / Scooter"), 12f, "#94A3B8").apply { setPadding(0, 6, 0, 2) })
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
    val nCars = cars.length()
    val selIdx = (0 until nCars).indexOfFirst { cars.getJSONObject(it).getLong("id") == selCar.getLong("id") }
    val headerTitle = if (nCars > 1) "📂 ${selName.uppercase()}   ${selIdx + 1}/$nCars" else "📂 ${selName.uppercase()}"
    container.addView(createVehicleHeader(headerTitle, nCars > 1))
    createHistorySelectionBar { renderGarageSection() }?.let { container.addView(it) }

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


internal fun MainActivity.openTripByIdFromRecord(tripId: Long) {
    if (tripId <= 0L) {
        Toast.makeText(this, tr("Sin trayecto asociado a este récord", "No trip linked to this record"), Toast.LENGTH_SHORT).show()
        return
    }
    val arr = getTripsArray()
    for (i in 0 until arr.length()) {
        val obj = arr.getJSONObject(i)
        if (obj.optLong("id", -1L) == tripId) {
            drawSavedRouteOnMainMap(obj)
            showTripMapAndEditDialog(i, obj) {
                if (currentSection == 3) renderAchievementsSection()
                if (currentSection == 4) renderProfileSection()
            }
            return
        }
    }
    Toast.makeText(this, tr("Trayecto no encontrado en el historial", "Trip not found in history"), Toast.LENGTH_SHORT).show()
}

internal fun MainActivity.buildCarPerformanceRecordsView(carId: Long): View {
    val rec = getCarPerformanceRecords(carId)
    val isBike = isCarBike(carId)
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    // Tarjeta destacada: Récord de velocidad punta + km / consumo medio
    val topCard = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedBox("#161F30", 26f, "#F43F5E", 2)
        setPadding(24, 20, 24, 20)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
        if (rec.maxSpeedTripId > 0L) {
            setOnClickListener { openTripByIdFromRecord(rec.maxSpeedTripId) }
        }
    }
    val topHeader = if (rec.maxSpeedTripId > 0L) tr("🏁 RÉCORD DE VELOCIDAD PUNTA (Toca para ver ruta)", "🏁 TOP SPEED RECORD (Tap for trip)") else tr("🏁 RÉCORD DE VELOCIDAD PUNTA", "🏁 TOP SPEED RECORD")
    topCard.addView(label(topHeader, 11f, "#94A3B8", true))
    val spdTxt = if (rec.maxSpeedKmh > 0.0) "${String.format(Locale.US, "%.0f", rec.maxSpeedKmh)} km/h" else "— km/h"
    topCard.addView(label(spdTxt, 34f, "#F43F5E", true).apply { setPadding(0, 4, 0, 6) })
    val subSummary = if (isBike) {
        "${rec.tripsCount} ${tr("rutas", "trips")}   •   ${String.format(Locale.US, "%.1f", rec.totalKm)} km"
    } else {
        "${rec.tripsCount} ${tr("rutas", "trips")}   •   ${String.format(Locale.US, "%.1f", rec.totalKm)} km   •   ⛽ ${tr("Media", "Avg")}: ${String.format(Locale.US, "%.2f", rec.avgConsumption)} L/100"
    }
    topCard.addView(label(subSummary, 12f, "#CBD5E1"))
    box.addView(topCard)

    // Tarjeta de mediciones de Performance (0-100, 60-100, 80-120, 0-400m, 0-1km)
    val perfCard = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedBox("#161F30", 26f, "#38BDF8", 2)
        setPadding(20, 18, 20, 18)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
    }
    perfCard.addView(label(tr("⚡ RÉCORDS DE PERFORMANCE (Toca cada marca)", "⚡ PERFORMANCE RECORDS (Tap any mark)"), 12f, "#38BDF8", true).apply { setPadding(4, 0, 0, 12) })

    fun makePerfCell(parent: LinearLayout, title: String, secVal: Double, colorHex: String, tripId: Long) {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundedBox("#0F172A", 20f, if (tripId > 0L && secVal > 0.0) colorHex else "#26334D")
            setPadding(12, 16, 12, 16)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(6, 0, 6, 0) }
            if (tripId > 0L && secVal > 0.0) {
                setOnClickListener { openTripByIdFromRecord(tripId) }
            }
        }
        cell.addView(label(title, 11f, "#94A3B8", true).apply { gravity = Gravity.CENTER })
        val vStr = if (secVal > 0.0) "${String.format(Locale.US, "%.2f", secVal)} s" else "— s"
        cell.addView(label(vStr, 18f, if (secVal > 0.0) colorHex else "#64748B", true).apply {
            gravity = Gravity.CENTER
            setPadding(0, 6, 0, 0)
        })
        parent.addView(cell)
    }

    val rowSpd = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
    }
    makePerfCell(rowSpd, "0 - 100 km/h", rec.best0to100Sec, "#10B981", rec.best0to100TripId)
    makePerfCell(rowSpd, "60 - 100 km/h", rec.best60to100Sec, "#38BDF8", rec.best60to100TripId)
    makePerfCell(rowSpd, "80 - 120 km/h", rec.best80to120Sec, "#F43F5E", rec.best80to120TripId)
    perfCard.addView(rowSpd)

    val rowDist = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
    }
    makePerfCell(rowDist, "0 - 400 m", rec.best0to400mSec, "#FBBF24", rec.best0to400mTripId)
    makePerfCell(rowDist, "0 - 1 km", rec.best0to1000mSec, "#A855F7", rec.best0to1000mTripId)
    perfCard.addView(rowDist)

    val peakG = maxOf(rec.maxLatG, rec.maxBrakeG, rec.maxAccelG)
    val gTxt = if (peakG > 0.02) {
        "🌀 ${tr("Pico G", "Peak G")}: ${String.format(Locale.US, "%.2f", peakG)}G   •   ↔️ ${String.format(Locale.US, "%.2f", rec.maxLatG)}G   •   🛑 ${String.format(Locale.US, "%.2f", rec.maxBrakeG)}G   •   🚀 ${String.format(Locale.US, "%.2f", rec.maxAccelG)}G"
    } else {
        tr("🌀 Fuerzas G máximas: Sin registros aún", "🌀 Max G-Forces: No records yet")
    }
    val gBanner = label(gTxt, 12f, "#FBBF24", true).apply {
        gravity = Gravity.CENTER
        background = roundedBox("#0F172A", 18f, "#1E293B")
        setPadding(14, 12, 14, 12)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    perfCard.addView(gBanner)
    box.addView(perfCard)

    return box
}

internal fun MainActivity.showCarPerformanceRecordsDialog(carId: Long, carTitle: String) {
    val scroll = ScrollView(this).apply { setBackgroundColor(pc("#0B0F19")) }
    val wrap = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(24, 24, 24, 16)
    }
    wrap.addView(buildCarPerformanceRecordsView(carId))
    scroll.addView(wrap)

    AlertDialog.Builder(this)
        .setTitle("⚡ $carTitle")
        .setView(scroll)
        .setPositiveButton(tr("Cerrar", "Close"), null)
        .show()
}

internal fun MainActivity.renderAchievementsSection() {
    val container = viewAchievementsContainer ?: return
    container.removeAllViews()
    val cars = getCarsArray()
    val allTrips = getTripsArray()

    // Selector de subpestañas: Trofeos & Top 5 | Performance por coche
    val tabRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        background = roundedBox("#161F30", 24f, "#26334D")
        setPadding(6, 6, 6, 6)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 18 }
    }
    val tabLabels = listOf(
        tr("🏆 Trofeos y Top 5", "🏆 Trophies & Top 5"),
        tr("⚡ Performance", "⚡ Performance")
    )
    tabLabels.forEachIndexed { idx, lbl ->
        val active = (selectedAchievementTab == idx)
        val btnTab = TextView(this).apply {
            text = lbl
            textSize = 13f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(pc(if (active) "#0B0F19" else "#94A3B8"))
            background = if (active) roundedBox("#38BDF8", 20f) else null
            setPadding(12, 18, 12, 18)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                if (selectedAchievementTab != idx) {
                    selectedAchievementTab = idx
                    renderAchievementsSection()
                }
            }
        }
        tabRow.addView(btnTab)
    }
    container.addView(tabRow)

    if (selectedAchievementTab == 1) {
        if (cars.length() == 0) {
            container.addView(label(tr("Añade un vehículo en Garaje para ver sus récords de performance.", "Add a vehicle in Garage to see performance records."), 13f, "#94A3B8"))
            return
        }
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

        container.addView(label(tr("SELECCIONA VEHÍCULO:", "SELECT VEHICLE:"), 11f, "#94A3B8", true).apply { setPadding(4, 0, 0, 8) })
        val perfSpinner = Spinner(this).apply {
            adapter = createModernSpinnerAdapter(carNames)
            setSelection(carIds.indexOf(selectedAchievementCarId).coerceAtLeast(0))
            background = roundedBox("#161F30", 24f, "#38BDF8")
            setPadding(20, 14, 20, 14)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 18 }
        }
        val perfHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        perfSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                selectedAchievementCarId = carIds[pos]
                perfHolder.removeAllViews()
                perfHolder.addView(buildCarPerformanceRecordsView(selectedAchievementCarId))
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        container.addView(perfSpinner)
        container.addView(perfHolder)
        return
    }

    container.addView(label(tr("🔥 TOP 5 VELOCIDAD PUNTA", "🔥 TOP 5 PEAK SPEED"), 16f, "#F43F5E", true).apply { setPadding(0, 0, 0, 14) })

    // TOP 5 de todos los viajes por velocidad punta (un mismo vehículo puede repetir)
    val topRecords = (0 until allTrips.length())
        .map { i -> Pair(i, allTrips.getJSONObject(i)) }
        .filter { it.second.optDouble("maxSpeedKmh", 0.0) > 0.0 }
        .sortedByDescending { it.second.optDouble("maxSpeedKmh", 0.0) }
        .take(5)

    val openRecord: (Pair<Int, JSONObject>) -> Unit = { rec ->
        selectedGarageCarId = rec.second.optLong("carId", -1L)
        highlightedTripId = rec.second.optLong("id", -1L)
        showSection(1)
        showTripMapAndEditDialog(rec.first, rec.second) { renderGarageSection() }
    }

    if (topRecords.isEmpty()) {
        container.addView(label(tr("Sin récords todavía.", "No records yet."), 13f, "#64748B").apply { setPadding(0, 0, 0, 20) })
    } else {
        // ---- PODIO (orden visual: 2º, 1º, 3º) ----
        val medals = listOf("🥇", "🥈", "🥉")
        val medalColors = listOf("#FBBF24", "#CBD5E1", "#D97706")
        val pedestalHeights = listOf(210, 150, 110)
        val podium = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 18 }
        }
        listOf(1, 0, 2).filter { it < topRecords.size }.forEach { rank ->
            val rec = topRecords[rank]
            val trip = rec.second
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = 6; rightMargin = 6 }
                setOnClickListener { openRecord(rec) }
            }
            col.addView(label(medals[rank], if (rank == 0) 36f else 28f, medalColors[rank], true).apply { gravity = Gravity.CENTER })
            col.addView(label(String.format("%.0f", trip.optDouble("maxSpeedKmh", 0.0)), if (rank == 0) 28f else 23f, medalColors[rank], true).apply { gravity = Gravity.CENTER })
            col.addView(label("km/h", 11f, "#94A3B8").apply { gravity = Gravity.CENTER })
            col.addView(label(trip.optString("carName", "Vehículo"), 12f, "#F8FAFC", true).apply {
                gravity = Gravity.CENTER
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, 6, 0, 2)
            })
            col.addView(label(trip.optString("date"), 10f, "#64748B").apply { gravity = Gravity.CENTER })
            val pedestal = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = roundedBox("#161F30", 20f, medalColors[rank], 3)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, pedestalHeights[rank]).apply { topMargin = 10 }
            }
            pedestal.addView(label("${rank + 1}", 34f, medalColors[rank], true).apply { gravity = Gravity.CENTER })
            col.addView(pedestal)
            podium.addView(col)
        }
        container.addView(podium)

        // ---- 4º y 5º en lista ----
        topRecords.drop(3).forEachIndexed { i, rec ->
            val trip = rec.second
            val recCard = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = roundedBox("#161F30", 26f, "#26334D")
                setPadding(24, 18, 24, 18)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
                setOnClickListener { openRecord(rec) }
            }
            recCard.addView(label("#${i + 4}", 19f, "#94A3B8", true).apply { setPadding(0, 0, 24, 0) })
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
            col.addView(label("${trip.optString("carName", "Vehículo")} — ${String.format("%.0f", trip.optDouble("maxSpeedKmh", 0.0))} km/h", 15f, "#F8FAFC", true))
            col.addView(label("${trip.optString("date")} • ${String.format("%.2f", trip.optDouble("distanceKm", 0.0))} km", 12f, "#38BDF8"))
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

internal fun MainActivity.populateTrophiesForCar(container: LinearLayout, carId: Long) {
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


// ==================== PERFIL Y GASTO MENSUAL ====================

internal fun MainActivity.renderProfileSection() {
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
        val cTitle = "${c.optString("brand")} ${c.optString("model")}".trim()
        val headRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headRow.addView(label("$ic $cTitle", 15f, "#F8FAFC", true).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        headRow.addView(label(tr("⚡ Récords ›", "⚡ Records ›"), 12f, "#38BDF8", true))
        card.addView(headRow)
        val subTxt = if (isBike) {
            "${String.format("%.1f", cKm)} km  •  📍 ${tr("Punta", "Peak")}: ${String.format("%.0f", cMax)} km/h"
        } else {
            "${String.format("%.1f", cKm)} km  •  ${String.format("%.1f", cLit)} L  •  ${String.format("%.0f", cMax)} km/h  •  ${String.format("%.2f", cCost)} €"
        }
        card.addView(label(subTxt, 13f, "#10B981").apply { setPadding(0, 4, 0, 0) })
        card.setOnClickListener { showCarPerformanceRecordsDialog(cId, cTitle) }
        container.addView(card)
    }
}

// ==================== AJUSTES ====================


internal fun MainActivity.renderSettingsSection() {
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

    prefsCard.addView(label(tr("⚡ Rendimiento de pantalla", "⚡ Screen performance"), 12f, "#94A3B8", true).apply { setPadding(4, 0, 0, 6) })
    val perfSpinner = Spinner(this).apply {
        adapter = createModernSpinnerAdapter(listOf(
            tr("🚀 Normal (sin límite)", "🚀 Normal (unlimited)"),
            tr("🔋 Ahorro de batería (60 fps)", "🔋 Battery saver (60 fps)"),
            tr("🪫 Ultra ahorro (45 fps)", "🪫 Ultra saver (45 fps)")
        ))
        setSelection(prefs.getInt("perf_mode", 0).coerceIn(0, 2))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (pos != prefs.getInt("perf_mode", 0)) {
                    prefs.edit().putInt("perf_mode", pos).apply()
                    applyPerformanceMode()
                }
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }
    prefsCard.addView(perfSpinner)

    val btnGtaVi = modernButton(
        if (gtaTheme) tr("🌴 Estética GTA VI (Vice Neon): ACTIVA", "🌴 GTA VI Aesthetic (Vice Neon): ON")
        else tr("🌴 Activar Edición GTA VI", "🌴 Enable GTA VI Edition"),
        if (gtaTheme) "#FF2E93" else "#23153E",
        if (gtaTheme) "#FFFFFF" else "#FF2E93"
    ) {
        gtaTheme = !gtaTheme
        prefs.edit().putBoolean("gta_vi_theme", gtaTheme).apply()
        Toast.makeText(
            this,
            if (gtaTheme) tr("🌴 ¡Bienvenido a Vice! Estética GTA VI activada", "🌴 Welcome to Vice! GTA VI theme active")
            else tr("Estética estándar restaurada", "Standard theme restored"),
            Toast.LENGTH_SHORT
        ).show()
        rebuildEntireUI(5)
    }.apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
    }
    prefsCard.addView(btnGtaVi)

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
    signatureBox.addView(label("Alejandro Herrera", 14f, "#F8FAFC", true).apply { gravity = Gravity.CENTER; setPadding(0, 2, 0, 4) })
    aboutCard.addView(signatureBox)

    container.addView(aboutCard)
}


internal fun MainActivity.renderRecentHistory() {
    val container = recentHistoryContainer ?: return
    container.removeAllViews()
    createHistorySelectionBar { renderRecentHistory() }?.let { container.addView(it) }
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


internal fun MainActivity.drawSavedRouteOnMainMap(tripJson: JSONObject) {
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

internal fun MainActivity.showTripMapAndEditDialog(index: Int, tripJson: JSONObject, onChanged: () -> Unit) {
    val scroll = ScrollView(this).apply { setBackgroundColor(pc("#0B0F19")) }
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
    var selPoint: GeoPoint? = null
    var selSpeed = 0.0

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
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, mapH(560)).apply { bottomMargin = 10 }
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
        getSelPt = { selPoint },
        getSelSpd = { selSpeed }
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
    box.addView(createSelectableGraphSection(
        speeds = if (routeSpds.isNotEmpty()) routeSpds else listOf(avgSpd, maxSpd),
        altitudes = routeAlts,
        totalDistKm = dist,
        isBike = tripIsBike,
        onSelectSpeed = { idx, spd ->
            if (idx in geoPoints.indices) {
                val gp = geoPoints[idx]
                selPoint = gp
                selSpeed = spd
                detailMap.controller.setCenter(gp)
                detailMap.invalidate()
            }
        }
    ))
    box.addView(createDynamicTelemetryCard(tripJson))

    // Selector para cambiar el vehículo con el que se hizo el trayecto
    val allCars = getCarsArray()
    val carIdsList = mutableListOf<Long>()
    val carLabelsList = mutableListOf<String>()
    val carNamesList = mutableListOf<String>()
    val carBikeList = mutableListOf<Boolean>()
    val currentTripCarId = tripJson.optLong("carId", -1L)
    var chosenCarPos = 0

    for (i in 0 until allCars.length()) {
        val c = allCars.getJSONObject(i)
        val cid = c.getLong("id")
        val isB = c.optString("type", "car") == "bike"
        val cname = "${c.optString("brand")} ${c.optString("model")}".trim()
        carIdsList.add(cid)
        carNamesList.add(cname)
        carBikeList.add(isB)
        carLabelsList.add("${if (isB) "🚵" else "🚗"} $cname")
        if (cid == currentTripCarId) chosenCarPos = i
    }

    val editRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        visibility = if (tripIsBike) View.GONE else View.VISIBLE
    }
    val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
    val defaultPriceStr = if (price > 0.1) String.format(Locale.US, "%.3f", price) else (prefs.getString("last_price", "1.55") ?: "1.55")
    val defaultConsStr = if (cons > 0.1) String.format(Locale.US, "%.2f", cons) else String.format(Locale.US, "%.2f", getAverageConsumptionForCar(currentTripCarId))
    val inputCons = createInputFieldWithLabel(editRow, tr("Consumo (L/100)", "Cons. (L/100)"), defaultConsStr).second
    val inputPrice = createInputFieldWithLabel(editRow, tr("Gasolina (€/L)", "Fuel (€/L)"), defaultPriceStr).second

    if (carIdsList.isNotEmpty()) {
        val carEditBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 20f, "#26334D")
            setPadding(18, 12, 18, 12)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8; bottomMargin = 10 }
        }
        carEditBox.addView(label(tr("🚘 VEHÍCULO DEL TRAYECTO:", "🚘 TRIP VEHICLE:"), 11f, "#94A3B8", true).apply { setPadding(0, 0, 0, 6) })
        val spTripCar = Spinner(this).apply {
            adapter = createModernSpinnerAdapter(carLabelsList)
            setSelection(chosenCarPos)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    chosenCarPos = pos
                    val nowBike = carBikeList[pos]
                    editRow.visibility = if (nowBike) View.GONE else View.VISIBLE
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        carEditBox.addView(spTripCar)
        box.addView(carEditBox)
    }

    box.addView(editRow)
    scroll.addView(box)

    AlertDialog.Builder(this)
        .setTitle("${tripJson.optString("carName")} — ${tripJson.optString("date")}")
        .setView(scroll)
        .setNeutralButton(tr("Borrar", "Delete")) { _, _ ->
            val tName = "${tripJson.optString("carName")} (${tripJson.optString("date")})"
            AlertDialog.Builder(this@showTripMapAndEditDialog)
                .setTitle(tr("⚠️ Borrar ruta", "⚠️ Delete route"))
                .setMessage(tr("¿Seguro que deseas borrar la ruta '$tName' del historial?", "Are you sure you want to delete route '$tName' from history?"))
                .setPositiveButton(tr("Sí, borrar", "Yes, delete")) { _, _ ->
                    val arr = getTripsArray()
                    val updated = JSONArray()
                    for (i in 0 until arr.length()) if (i != index) updated.put(arr.getJSONObject(i))
                    prefs.edit().putString("history_json", updated.toString()).apply()
                    onChanged()
                }
                .setNegativeButton(tr("Cancelar", "Cancel"), null)
                .show()
        }
        .setNegativeButton(tr("Cerrar", "Close"), null)
        .setPositiveButton(tr("Guardar", "Save")) { _, _ ->
            var finalBike = tripIsBike
            if (carIdsList.isNotEmpty() && chosenCarPos in carIdsList.indices) {
                tripJson.put("carId", carIdsList[chosenCarPos])
                tripJson.put("carName", carNamesList[chosenCarPos])
                finalBike = carBikeList[chosenCarPos]
                tripJson.put("isBike", finalBike)
            }
            if (finalBike) {
                tripJson.put("consumption", 0.0)
                tripJson.put("fuelPrice", 0.0)
            } else {
                val newCons = parseDoubleSafe(inputCons.text.toString()).takeIf { it > 0.1 } ?: 6.8
                val newPrice = parseDoubleSafe(inputPrice.text.toString()).takeIf { it > 0.1 } ?: 1.55
                tripJson.put("consumption", newCons)
                tripJson.put("fuelPrice", newPrice)
                val priceStr = String.format(Locale.US, "%.3f", newPrice)
                prefs.edit().putString("last_price", priceStr).apply()
                etFuelPrice?.setText(priceStr)
            }
            val arr = getTripsArray()
            arr.put(index, tripJson)
            prefs.edit().putString("history_json", arr.toString()).apply()
            onChanged()
        }
        .show()
}

// =========================================================================================
// FASES 2 Y 3: PLANIFICADOR A -> B, BUSCADOR DE DIRECCIÓN, CHECKPOINTS Y MODO VELA 0L/100
// =========================================================================================

internal fun MainActivity.openPlannerSubscreen() {
    isSubscreenPlannerOpen = true
    if (plannerOriginPt == null) {
        plannerOriginPt = currentUserGeoPoint ?: TrackService.currentGeoPoint ?: GeoPoint(40.4168, -3.7038)
    }
    viewMapContainer?.visibility = View.GONE
    (viewGarageContainer?.parent as? View)?.visibility = View.GONE
    (viewStagesContainer?.parent as? View)?.visibility = View.GONE
    (viewAchievementsContainer?.parent as? View)?.visibility = View.GONE
    (viewProfileContainer?.parent as? View)?.visibility = View.GONE
    (viewSettingsContainer?.parent as? View)?.visibility = View.GONE
    (viewPlannerContainer?.parent as? View)?.visibility = View.VISIBLE
    viewPlannerContainer?.visibility = View.VISIBLE
    renderPlannerSubscreen()
}

internal fun MainActivity.closePlannerSubscreen() {
    isSubscreenPlannerOpen = false
    plannerMapTapMode = 0
    (viewPlannerContainer?.parent as? View)?.visibility = View.GONE
    viewPlannerContainer?.visibility = View.GONE
    showSection(currentSection)
}

internal fun MainActivity.showAddressSearchResultsDialog(queryText: String, results: List<SearchedPlaceResult>) {
    val act = this
    val titles = results.map { "📍 ${it.displayName}" }.toTypedArray()

    AlertDialog.Builder(act)
        .setTitle(tr("🔍 '$queryText'", "🔍 '$queryText'"))
        .setItems(titles) { _, which ->
            val chosen = results[which]
            val chosenPt = GeoPoint(chosen.lat, chosen.lon)
            val shortName = chosen.displayName.split(",").firstOrNull()?.trim()?.take(35) ?: queryText

            val options = arrayOf(
                tr("🏁 Fijar como Destino (B)", "🏁 Set as Destination (B)"),
                tr("🟢 Fijar como Origen (A)", "🟢 Set as Origin (A)"),
                tr("🟡 Añadir como parada (+CP)", "🟡 Add as stop (+CP)"),
                tr("⭐ Guardar en Favoritos", "⭐ Save to Favorites")
            )
            AlertDialog.Builder(act)
                .setTitle("📍 $shortName")
                .setItems(options) { _, actionIdx ->
                    when (actionIdx) {
                        0 -> {
                            plannerDestPt = chosenPt
                            calculatePlannedRouteOsrm()
                        }
                        1 -> {
                            plannerOriginPt = chosenPt
                            if (plannerDestPt != null) calculatePlannedRouteOsrm() else renderPlannerSubscreen()
                        }
                        2 -> {
                            plannerCheckpoints.add(chosenPt)
                            if (plannerDestPt != null) calculatePlannedRouteOsrm() else renderPlannerSubscreen()
                        }
                        3 -> {
                            val arr = getSavedPlacesArray()
                            arr.put(JSONObject().apply {
                                put("id", System.currentTimeMillis())
                                put("name", shortName)
                                put("lat", chosen.lat)
                                put("lon", chosen.lon)
                            })
                            saveSavedPlacesArray(arr)
                            selectedSavedPlaceIdx = arr.length() - 1
                            Toast.makeText(act, tr("⭐ Guardado: $shortName", "⭐ Saved: $shortName"), Toast.LENGTH_SHORT).show()
                            renderPlannerSubscreen()
                        }
                    }
                }
                .setNegativeButton(tr("Cancelar", "Cancel"), null)
                .show()
        }
        .setNegativeButton(tr("Cerrar", "Close"), null)
        .show()
}

internal fun MainActivity.promptSaveNewPlaceDialog(pt: GeoPoint) {
    val act = this
    val input = EditText(act).apply { hint = tr("Ej. Trabajo, Casa, Jarama...", "E.g. Work, Home, Track...") }
    AlertDialog.Builder(act)
        .setTitle(tr("⭐ Guardar Ubicación", "⭐ Save Location"))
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

internal fun MainActivity.buildHabitualDestinationIntelligenceCard(destPt: GeoPoint): View? {
    val act = this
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

    if (matchingTrips.isEmpty()) return null

    val card = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedBox("#132238", 24f, "#FBBF24", 2)
        setPadding(20, 14, 20, 14)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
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

    card.addView(label("⭐ ${tr("DESTINO HABITUAL", "USUAL DESTINATION")} ($count ${tr("viajes", "trips")})", 12f, "#FBBF24", true))
    val summaryRow = "⏱️ ~${(avgSec / 60).toInt()} min   •   📏 ${String.format(Locale.US, "%.1f", avgDist)} km   •   💶 ${String.format(Locale.US, "%.2f", avgCost)} € (${String.format(Locale.US, "%.1f", avgCons)} L/100)"
    card.addView(label(summaryRow, 12f, "#F8FAFC", true).apply { setPadding(0, 4, 0, 4) })

    if (bestEco != null && bestFast != null && matchingTrips.size >= 2) {
        val ecoL = (bestEco.optDouble("distanceKm", 0.0) / 100.0) * bestEco.optDouble("consumption", 6.8)
        val fastMin = (bestFast.optLong("durationSec", 0L) / 60).coerceAtLeast(1)
        val compareRow = "🌱 Eco: ${String.format(Locale.US, "%.1f", bestEco.optDouble("distanceKm"))} km (${String.format(Locale.US, "%.1f", ecoL)} L)   •   ⚡ Rápida: ${fastMin} min (${String.format(Locale.US, "%.1f", bestFast.optDouble("distanceKm"))} km)"
        card.addView(label(compareRow, 11f, "#10B981", true))
    }
    return card
}

internal fun MainActivity.renderPlannerSubscreen() {
    val act = this
    val container = viewPlannerContainer ?: return
    container.removeAllViews()
    val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
    val activeCarId = getActiveCarId()
    val bike = isCarBike(activeCarId)
    val profile = calculateVehicleConsumptionProfile(activeCarId)

    val topBar = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
    }
    topBar.addView(modernButton(tr("⬅️ Volver", "⬅️ Back"), "#1E293B", "#38BDF8") { closePlannerSubscreen() }.apply {
        setPadding(20, 12, 20, 12)
    })
    topBar.addView(label(tr("  🧭 PLANIFICADOR", "  🧭 PLANNER"), 16f, "#F8FAFC", true).apply {
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    })
    if (!bike) {
        topBar.addView(modernButton(tr("⚙️ Calibrar", "⚙️ Calibrate"), "#1E293B", "#FBBF24") {
            showCalibrateCarConsumptionDialog(activeCarId, profile)
        }.apply { textSize = 11f; setPadding(18, 12, 18, 12) })
    }
    container.addView(topBar)

    if (!bike) {
        val learnCard = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 24f, "#26334D")
            setPadding(20, 14, 20, 14)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
        }
        learnCard.addView(label("🚘 ${getActiveCarName()}   •   ${profile.tripsCount} ${tr("viajes", "trips")}", 12f, "#38BDF8", true))
        learnCard.addView(label(
            "🏙️ 0-60: ${String.format(Locale.US, "%.1f", profile.urbanL100)} L   •   " +
            "🛣️ 60-100: ${String.format(Locale.US, "%.1f", profile.secondaryL100)} L   •   " +
            "🛤️ >100: ${String.format(Locale.US, "%.1f", profile.highwayL100)} L",
            12f, "#FBBF24", true
        ).apply { setPadding(0, 4, 0, 2) })
        learnCard.addView(label(
            "🛑 ${profile.trafficBrakes} ${tr("tráfico", "traffic")}   •   🔄 ${profile.terrainBrakes} ${tr("curvas/cruces", "curves/stops")}   •   ⛵ ${profile.downhillReductionPts} ${tr("zonas vela", "sail zones")}",
            11f, "#94A3B8"
        ))
        container.addView(learnCard)
    }

    // TARJETA UNIFICADA: BUSCADOR POR DIRECCIÓN + FAVORITOS
    val savedPlaces = getSavedPlacesArray()
    val navCard = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedBox("#161F30", 24f, "#26334D")
        setPadding(18, 14, 18, 14)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 12 }
    }

    val searchInputRow = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
    }
    val etSearchAddress = EditText(act).apply {
        hint = tr("🔍 Buscar calle, ciudad o lugar...", "🔍 Search street, city or place...")
        setTextColor(pc("#F8FAFC"))
        setHintTextColor(pc("#64748B"))
        textSize = 13f
        background = roundedBox("#0F172A", 18f, "#26334D")
        setPadding(18, 12, 18, 12)
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 8 }
    }
    val btnDoSearch = modernButton(tr("Buscar", "Search"), "#38BDF8", "#0B0F19") {
        val q = etSearchAddress.text.toString().trim()
        if (q.isEmpty()) {
            Toast.makeText(act, tr("Escribe una dirección primero", "Type an address first"), Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(act, tr("🔎 Buscando '$q'...", "🔎 Searching '$q'..."), Toast.LENGTH_SHORT).show()
            searchAddressLocations(q) { foundList ->
                if (foundList.isEmpty()) {
                    Toast.makeText(act, tr("Sin resultados para '$q'", "No results for '$q'"), Toast.LENGTH_LONG).show()
                } else {
                    showAddressSearchResultsDialog(q, foundList)
                }
            }
        }
    }.apply {
        textSize = 12f
        setPadding(20, 14, 20, 14)
    }
    searchInputRow.addView(etSearchAddress)
    searchInputRow.addView(btnDoSearch)
    navCard.addView(searchInputRow)

    navCard.addView(label(
        tr("⭐ MIS FAVORITOS GUARDADOS (${savedPlaces.length()}):", "⭐ MY SAVED FAVORITES (${savedPlaces.length()}):"),
        11f, "#FBBF24", true
    ).apply { setPadding(2, 2, 2, 6) })

    val placeNames = mutableListOf<String>()
    for (i in 0 until savedPlaces.length()) {
        val sp = savedPlaces.getJSONObject(i)
        placeNames.add("⭐ ${sp.optString("name")}  ▾")
    }
    if (placeNames.isEmpty()) placeNames.add(tr("⭐ Sin favoritos (Pulsa '⭐ Guardar' o busca dirección) ▾", "⭐ No favorites yet (Tap '⭐ Save' or search) ▾"))

    val spPlaces = Spinner(act).apply {
        adapter = createModernSpinnerAdapter(placeNames)
        setSelection(selectedSavedPlaceIdx.coerceIn(0, (placeNames.size - 1).coerceAtLeast(0)))
        background = roundedBox("#0F172A", 18f, "#FBBF24", 2)
        setPadding(20, 14, 20, 14)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 8 }
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { selectedSavedPlaceIdx = pos }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }
    navCard.addView(spPlaces)

    val favBtnsRow = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    favBtnsRow.addView(modernButton(tr("🏁 Ir a Favorito", "🏁 Go to Fav"), "#10B981", "#0B0F19") {
        if (savedPlaces.length() > 0) {
            val obj = savedPlaces.getJSONObject(selectedSavedPlaceIdx.coerceIn(0, savedPlaces.length() - 1))
            plannerDestPt = GeoPoint(obj.getDouble("lat"), obj.getDouble("lon"))
            calculatePlannedRouteOsrm()
        } else {
            Toast.makeText(act, tr("Primero guarda un punto con '⭐ Guardar'", "First save a point with '⭐ Save'"), Toast.LENGTH_SHORT).show()
        }
    }.apply { setPadding(14, 12, 14, 12); textSize = 11f; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 6 } })

    favBtnsRow.addView(modernButton(tr("🟡 +Parada CP", "🟡 +Stop CP"), "#F59E0B", "#0B0F19") {
        if (savedPlaces.length() > 0) {
            val obj = savedPlaces.getJSONObject(selectedSavedPlaceIdx.coerceIn(0, savedPlaces.length() - 1))
            plannerCheckpoints.add(GeoPoint(obj.getDouble("lat"), obj.getDouble("lon")))
            if (plannerDestPt != null) calculatePlannedRouteOsrm() else renderPlannerSubscreen()
        } else {
            Toast.makeText(act, tr("Primero guarda un favorito", "First save a favorite"), Toast.LENGTH_SHORT).show()
        }
    }.apply { setPadding(14, 12, 14, 12); textSize = 11f; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 6 } })

    favBtnsRow.addView(modernButton(tr("⭐ Guardar", "⭐ Save"), "#38BDF8", "#0B0F19") {
        plannerMapTapMode = 4
        Toast.makeText(act, tr("👆 Toca cualquier punto en el mapa para guardarlo", "👆 Tap any point on map to save it"), Toast.LENGTH_SHORT).show()
        renderPlannerSubscreen()
    }.apply { setPadding(14, 12, 14, 12); textSize = 11f; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (savedPlaces.length() > 0) rightMargin = 6 } })

    if (savedPlaces.length() > 0) {
        favBtnsRow.addView(modernButton("🗑️", "#334155", "#F43F5E") {
            val idx = selectedSavedPlaceIdx.coerceIn(0, savedPlaces.length() - 1)
            val pName = savedPlaces.getJSONObject(idx).optString("name", "Punto")
            AlertDialog.Builder(act)
                .setTitle(tr("⚠️ Borrar favorito", "⚠️ Delete favorite"))
                .setMessage(tr("¿Seguro que deseas borrar '$pName'?", "Are you sure you want to delete '$pName'?"))
                .setPositiveButton(tr("Sí, borrar", "Yes, delete")) { _, _ ->
                    val updated = JSONArray()
                    for (i in 0 until savedPlaces.length()) if (i != idx) updated.put(savedPlaces.getJSONObject(i))
                    saveSavedPlacesArray(updated)
                    selectedSavedPlaceIdx = 0
                    renderPlannerSubscreen()
                }
                .setNegativeButton(tr("Cancelar", "Cancel"), null)
                .show()
        }.apply { setPadding(16, 12, 16, 12); textSize = 11f })
    }
    navCard.addView(favBtnsRow)

    // Acceso rápido en píldoras horizontales si hay favoritos guardados
    if (savedPlaces.length() > 0) {
        val chipsScroll = HorizontalScrollView(act).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10 }
        }
        val chipsRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in 0 until savedPlaces.length()) {
            val sp = savedPlaces.getJSONObject(i)
            val fName = sp.optString("name", "Fav")
            val isSel = (i == selectedSavedPlaceIdx)
            val chipBtn = modernButton(
                "⭐ $fName",
                if (isSel) "#FBBF24" else "#0F172A",
                if (isSel) "#0B0F19" else "#F8FAFC"
            ) {
                selectedSavedPlaceIdx = i
                plannerDestPt = GeoPoint(sp.getDouble("lat"), sp.getDouble("lon"))
                calculatePlannedRouteOsrm()
            }.apply {
                textSize = 11f
                setPadding(20, 10, 20, 10)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = 8 }
            }
            chipsRow.addView(chipBtn)
        }
        chipsScroll.addView(chipsRow)
        navCard.addView(chipsScroll)
    }

    container.addView(navCard)

    // FILA DE MODOS DE TOQUE EN EL MAPA
    val tapModeRow = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
    }
    tapModeRow.addView(modernButton(
        if (plannerMapTapMode == 1) tr("🟢 Toca A...", "🟢 Tap A...") else tr("🟢 Origen A", "🟢 Origin A"),
        if (plannerMapTapMode == 1) "#10B981" else "#1E293B", if (plannerMapTapMode == 1) "#0B0F19" else "#10B981"
    ) {
        plannerMapTapMode = if (plannerMapTapMode == 1) 0 else 1
        renderPlannerSubscreen()
    }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 6 }; textSize = 11f })

    tapModeRow.addView(modernButton(
        if (plannerMapTapMode == 3) tr("🟡 Toca CP...", "🟡 Tap CP...") else "🟡 +CP (${plannerCheckpoints.size})",
        if (plannerMapTapMode == 3) "#F59E0B" else "#1E293B", if (plannerMapTapMode == 3) "#0B0F19" else "#FBBF24"
    ) {
        plannerMapTapMode = if (plannerMapTapMode == 3) 0 else 3
        renderPlannerSubscreen()
    }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 6 }; textSize = 11f })

    tapModeRow.addView(modernButton(
        if (plannerMapTapMode == 2) tr("🏁 Toca B...", "🏁 Tap B...") else tr("🏁 Destino B", "🏁 Dest B"),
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
    }.apply { setPadding(18, 12, 18, 12); textSize = 11f })
    container.addView(tapModeRow)

    if (plannerMapTapMode != 0) {
        val hintTxt = when (plannerMapTapMode) {
            1 -> tr("👆 Toca el mapa para situar el ORIGEN (🟢 A)", "👆 Tap map to set ORIGIN (🟢 A)")
            2 -> tr("👆 Toca el mapa para situar el DESTINO (🏁 B)", "👆 Tap map to set DESTINATION (🏁 B)")
            3 -> tr("👆 Toca el mapa para añadir parada (🟡 CP)", "👆 Tap map to add stop (🟡 CP)")
            else -> tr("👆 Toca el mapa para guardar favorito (⭐)", "👆 Tap map to save favorite (⭐)")
        }
        container.addView(label(hintTxt, 12f, "#FBBF24", true).apply { setPadding(4, 0, 4, 8) })
    }

    val pMapFrame = FrameLayout(act).apply {
        background = roundedBox("#161F30", 28f, "#38BDF8", 2)
        setPadding(6, 6, 6, 6)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, mapH(740)).apply { bottomMargin = 14 }
    }
    val pMap = MapView(act).apply {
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
        isMainMap = false,
        getPoints = { plannerRoadPoints },
        getSpeeds = { emptyList() },
        isHeatmap = { false },
        getMaxPt = { null },
        getMaxSpd = { 0.0 },
        getStartFlag = { plannerOriginPt },
        getEndFlag = { plannerDestPt },
        getCheckpoints = { plannerCheckpoints },
        getSavedFavorites = { getFavoritesForMap() },
        onMapTap = { gp ->
            when (plannerMapTapMode) {
                1 -> {
                    plannerOriginPt = gp
                    plannerMapTapMode = 0
                    if (plannerDestPt != null) calculatePlannedRouteOsrm() else renderPlannerSubscreen()
                }
                2 -> {
                    plannerDestPt = gp
                    plannerMapTapMode = 0
                    calculatePlannedRouteOsrm()
                }
                3 -> {
                    plannerCheckpoints.add(gp)
                    plannerMapTapMode = 0
                    if (plannerDestPt != null) calculatePlannedRouteOsrm() else renderPlannerSubscreen()
                }
                4 -> {
                    plannerMapTapMode = 0
                    promptSaveNewPlaceDialog(gp)
                }
                else -> {
                    if (plannerOriginPt == null) {
                        plannerOriginPt = gp
                        renderPlannerSubscreen()
                    } else {
                        plannerDestPt = gp
                        calculatePlannedRouteOsrm()
                    }
                }
            }
        }
    ))
    pMapFrame.addView(pMap)
    pMapFrame.addView(createFollowToggleButton(plannerMapFollow) { on ->
        plannerMapFollow = on
        if (on) {
            mapUserTouchMs = 0L
            val loc = currentUserGeoPoint ?: TrackService.currentGeoPoint
            if (loc != null) {
                if (pMap.zoomLevelDouble < 15.5) pMap.controller.setZoom(16.0)
                pMap.controller.animateTo(loc)
            }
        }
        Toast.makeText(act, if (on) tr("🎯 Modo centrado: ON", "🎯 Follow mode: ON") else tr("🎯 Modo centrado: OFF", "🎯 Follow mode: OFF"), Toast.LENGTH_SHORT).show()
    }.apply {
        layoutParams = FrameLayout.LayoutParams(124, 124, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, 20, 20) }
    })
    container.addView(pMapFrame)

    // DETECCIÓN AUTÓNOMA DE DESTINO HABITUAL (Solo aparece si ya has ido antes)
    plannerDestPt?.let { dest ->
        buildHabitualDestinationIntelligenceCard(dest)?.let { container.addView(it) }
    }

    if (isCalculatingPlanner) {
        container.addView(label(tr("⏳ Calculando ruta y relieve...", "⏳ Calculating route & elevation..."), 13f, "#FBBF24", true).apply { setPadding(8, 10, 8, 10) })
    } else if (plannerDistKm > 0.0) {
        val forecastCard = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#161F30", 26f, "#10B981", 2)
            setPadding(20, 18, 20, 18)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 16 }
        }

        val mins = (plannerDurationSec / 60.0).toInt().coerceAtLeast(1)
        val knownPct = (plannerKnownMatchRatio * 100.0).toInt()
        val headerBadge = if (knownPct > 0) "   •   🛰️ $knownPct% ${tr("conocida", "known")}" else ""
        forecastCard.addView(label("🏁 ~${mins} min   •   ${String.format(Locale.US, "%.2f", plannerDistKm)} km$headerBadge", 17f, "#10B981", true).apply {
            setPadding(0, 0, 0, 10)
        })

        // Bloque desplegable (Acordeón minimalista: oculto por defecto para no saturar la pantalla)
        val detailsAccordionBox = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox("#0F172A", 20f, "#26334D")
            setPadding(16, 14, 16, 14)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8; bottomMargin = 6 }
        }

        detailsAccordionBox.addView(label(
            "🏙️ ${String.format(Locale.US, "%.1f", plannerUrbanKm)} km (0-60)   •   " +
            "🛣️ ${String.format(Locale.US, "%.1f", plannerSecKm)} km (60-100)   •   " +
            "🛤️ ${String.format(Locale.US, "%.1f", plannerHwyKm)} km (>100)",
            12f, "#38BDF8", true
        ))

        detailsAccordionBox.addView(label(
            "⛰️ +${plannerElevGainM.toInt()}m / -${plannerElevLossM.toInt()}m   •   " +
            "⛵ ${tr("Vela 0L", "Sail 0L")}: ${String.format(Locale.US, "%.1f", plannerCoastSailKm)} km (-${String.format(Locale.US, "%.2f", plannerSavedFuelLiters)} L)",
            12f, "#10B981", true
        ).apply { setPadding(0, 6, 0, 4) })

        detailsAccordionBox.addView(label(
            "🛑 ${plannerTrafficBrakes} ${tr("frenazos tráfico", "traffic brakes")}   •   " +
            "🔄 ${plannerTerrainBrakes} ${tr("curva/rotonda/semáforo", "curve/stop")}   •   " +
            "⚡ +${String.format(Locale.US, "%.2f", plannerBrakePenaltyL100)} L/100",
            11f, "#FBBF24"
        ).apply { setPadding(0, 0, 0, 8) })

        if (!bike) {
            val tankPriceInit = parseDoubleSafe(prefs.getString("last_price", "1.55") ?: "1.55").takeIf { it > 0.0 } ?: 1.55
            val savedMktInit = parseDoubleSafe(prefs.getString("last_market_price", String.format(Locale.US, "%.3f", plannerMarketFuelPrice)) ?: "1.589").takeIf { it > 0.5 } ?: plannerMarketFuelPrice
            plannerMarketFuelPrice = savedMktInit

            val costKpiRow = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 6 }
            }
            val (_, tvTankCostBig) = createMetricCardWithTitle(costKpiRow, tr("⛽ DEPÓSITO", "⛽ TANK"), "0.00 €", "#10B981")
            val (_, tvMktCostBig) = createMetricCardWithTitle(costKpiRow, tr("📈 MERCADO", "📈 MARKET"), "0.00 €", "#38BDF8")
            val (_, tvLitersBig) = createMetricCardWithTitle(costKpiRow, tr("💧 LITROS", "💧 LITERS"), "0.00 L", "#FBBF24")

            val editRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            val inExpectedCons = createInputFieldWithLabel(editRow, tr("Consumo (L/100)", "Cons (L/100)"), String.format(Locale.US, "%.2f", plannerExpectedConsL100)).second
            val inTankPrice = createInputFieldWithLabel(editRow, tr("Depósito (€/L)", "Tank (€/L)"), String.format(Locale.US, "%.3f", tankPriceInit)).second
            val inMarketPrice = createInputFieldWithLabel(editRow, tr("Mercado (€/L)", "Market (€/L)"), String.format(Locale.US, "%.3f", savedMktInit)).second

            fun refreshDualCostBanner() {
                val cVal = parseDoubleSafe(inExpectedCons.text.toString()).coerceAtLeast(0.1)
                val pTank = parseDoubleSafe(inTankPrice.text.toString()).coerceAtLeast(0.1)
                val pMkt = parseDoubleSafe(inMarketPrice.text.toString()).coerceAtLeast(0.1)
                plannerMarketFuelPrice = pMkt
                val litersNeeded = (plannerDistKm / 100.0) * cVal
                val costTank = litersNeeded * pTank
                val costMarket = litersNeeded * pMkt
                prefs.edit()
                    .putString("last_price", String.format(Locale.US, "%.3f", pTank))
                    .putString("last_market_price", String.format(Locale.US, "%.3f", pMkt))
                    .apply()
                etFuelPrice?.setText(String.format(Locale.US, "%.3f", pTank))

                tvTankCostBig.text = "${String.format(Locale.US, "%.2f", costTank)} €"
                tvMktCostBig.text = "${String.format(Locale.US, "%.2f", costMarket)} €"
                tvLitersBig.text = "${String.format(Locale.US, "%.2f", litersNeeded)} L"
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

            forecastCard.addView(costKpiRow)
            detailsAccordionBox.addView(editRow)
            detailsAccordionBox.addView(modernButton(tr("⛽ Actualizar Precio Oficial (MITECO)", "⛽ Update Official Price"), "#0284C7", "#FFFFFF") {
                fetchOfficialMinistryFuelPrice { officialPrice ->
                    plannerMarketFuelPrice = officialPrice
                    inMarketPrice.setText(String.format(Locale.US, "%.3f", officialPrice))
                    refreshDualCostBanner()
                }
            }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8 } })
        }

        if (plannerAltitudes.size >= 2) {
            detailsAccordionBox.addView(label(tr("⛰️ PERFIL DE ALTITUD:", "⛰️ ELEVATION PROFILE:"), 11f, "#38BDF8", true).apply { setPadding(0, 12, 0, 2) })
            detailsAccordionBox.addView(createElevationGraphView(plannerAltitudes, plannerDistKm))
        }

        val btnToggleAccordion = modernButton(
            tr("📊 Detalles de ruta, precios y altimetría ▾", "📊 Route details, prices & elevation ▾"),
            "#1E293B", "#38BDF8"
        ) {}.apply {
            textSize = 12f
            setPadding(18, 12, 18, 12)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 6 }
            setOnClickListener {
                val open = detailsAccordionBox.visibility != View.VISIBLE
                detailsAccordionBox.visibility = if (open) View.VISIBLE else View.GONE
                text = if (open) tr("📊 Ocultar detalles técnicos ▴", "📊 Hide technical details ▴")
                else tr("📊 Detalles de ruta, precios y altimetría ▾", "📊 Route details, prices & elevation ▾")
            }
        }
        forecastCard.addView(btnToggleAccordion)
        forecastCard.addView(detailsAccordionBox)

        val guideBtnsRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10 }
        }
        guideBtnsRow.addView(modernButton(tr("🧭 Fijar Guía en Mapa", "🧭 Pin Guide on Map"), "#A855F7", "#FFFFFF") {
            val ptsCopy = plannerRoadPoints.toList()
            activeGuideRoutePoints = ptsCopy
            activeGuideCheckpoints = plannerCheckpoints.toList()
            showSection(0)
            val here = currentUserGeoPoint ?: TrackService.currentGeoPoint
            mapView?.post {
                if (here != null) {
                    // Zoom a tu ubicación actual para arrancar la ruta
                    mapView?.controller?.setZoom(16.5)
                    mapView?.controller?.animateTo(here)
                } else if (ptsCopy.isNotEmpty()) {
                    // Sin GPS todavía: se muestra la ruta entera
                    mapView?.controller?.setZoom(13.8)
                    mapView?.controller?.animateTo(ptsCopy[ptsCopy.size / 2])
                }
            }
            mapView?.invalidate()
            Toast.makeText(act, tr("🟣 Guía fijada en el mapa", "🟣 Guide pinned on map"), Toast.LENGTH_SHORT).show()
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

internal fun MainActivity.showCalibrateCarConsumptionDialog(carId: Long, currentProfile: LearnedCarConsumption) {
    val act = this
    val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 28, 48, 16) }
    val inUrban = EditText(act).apply { setText(String.format(Locale.US, "%.1f", currentProfile.urbanL100)); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }
    val inSec = EditText(act).apply { setText(String.format(Locale.US, "%.1f", currentProfile.secondaryL100)); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }
    val inHwy = EditText(act).apply { setText(String.format(Locale.US, "%.1f", currentProfile.highwayL100)); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }

    box.addView(TextView(act).apply { text = tr("🏙️ Ciudad 0-60 km/h (L/100km):", "🏙️ City 0-60 km/h (L/100km):") })
    box.addView(inUrban)
    box.addView(TextView(act).apply { text = tr("🛣️ Secundaria 60-100 km/h (L/100km):", "🛣️ Secondary 60-100 km/h (L/100km):"); setPadding(0, 12, 0, 0) })
    box.addView(inSec)
    box.addView(TextView(act).apply { text = tr("🛤️ Autopista >100 km/h (L/100km):", "🛤️ Highway >100 km/h (L/100km):"); setPadding(0, 12, 0, 0) })
    box.addView(inHwy)

    AlertDialog.Builder(act)
        .setTitle(tr("⚙️ Calibrar Consumo por Vía", "⚙️ Calibrate Road Consumption"))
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
            if (plannerDestPt != null) calculatePlannedRouteOsrm() else renderPlannerSubscreen()
        }
        .setNegativeButton(tr("Cancelar", "Cancel"), null)
        .show()
}
