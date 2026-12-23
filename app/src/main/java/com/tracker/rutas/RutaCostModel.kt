// ARCHIVO 2: RutaCostModel.kt (1048 lineas)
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
// MODELO (M) - GESTIÓN DE DATOS, JSON, CÁLCULOS DE TELEMETRÍA, RED Y BACKUPS
// =========================================================================================

internal fun MainActivity.isCarBike(carId: Long): Boolean {
    val cars = getCarsArray()
    for (i in 0 until cars.length()) {
        val c = cars.getJSONObject(i)
        if (c.getLong("id") == carId) return c.optString("type", "car") == "bike"
    }
    return false
}

internal fun MainActivity.isActiveVehicleBike(): Boolean = isCarBike(getActiveCarId())


internal fun MainActivity.getCarsArray(): JSONArray = JSONArray(getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).getString("cars_json", "[]"))
internal fun MainActivity.saveCarsArray(arr: JSONArray) = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putString("cars_json", arr.toString()).apply()
internal fun MainActivity.getActiveCarId(): Long = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).getLong("active_car_id", -1L)
internal fun MainActivity.setActiveCarId(id: Long) = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putLong("active_car_id", id).apply()
internal fun MainActivity.getTripsArray(): JSONArray {
    tripsCache?.let { return it }
    val parsed = JSONArray(getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).getString("history_json", "[]"))
    tripsCache = parsed
    return parsed
}

internal fun MainActivity.saveTripsArray(arr: JSONArray) {
    tripsCache = arr
    getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putString("history_json", arr.toString()).apply()
}
internal fun MainActivity.getStagesArray(): JSONArray = JSONArray(getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).getString("stages_json", "[]"))
internal fun MainActivity.saveStagesArray(arr: JSONArray) = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putString("stages_json", arr.toString()).apply()

internal fun MainActivity.getActiveCarName(): String {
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

internal fun MainActivity.centerCropBitmap(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
    val scale = max(targetW.toFloat() / src.width, targetH.toFloat() / src.height)
    val scaledW = (scale * src.width).toInt().coerceAtLeast(targetW)
    val scaledH = (scale * src.height).toInt().coerceAtLeast(targetH)
    val scaled = Bitmap.createScaledBitmap(src, scaledW, scaledH, true)
    val x = ((scaledW - targetW) / 2).coerceAtLeast(0)
    val y = ((scaledH - targetH) / 2).coerceAtLeast(0)
    return Bitmap.createBitmap(scaled, x, y, targetW, targetH)
}

internal fun MainActivity.decodeBase64Bitmap(b64: String): Bitmap? {
    if (b64.isEmpty()) return null
    val key = "${b64.length}_${b64.hashCode()}"
    bitmapCache[key]?.let { return it }
    return try {
        val bytes = Base64.decode(b64, Base64.DEFAULT)
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        if (bmp != null) bitmapCache[key] = bmp
        bmp
    } catch (_: Exception) { null }
}


internal fun MainActivity.fetchOsrmRoadRoute(start: GeoPoint, end: GeoPoint, onResult: (List<GeoPoint>, Double) -> Unit) {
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


internal fun MainActivity.interpolateRivalTime(rivalRun: JSONObject, curDistKm: Double): Double? {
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


internal fun MainActivity.buildStageRunObject(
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
        put("best0to400mSec", TrackService.best0to400mSec)
        put("best0to1000mSec", TrackService.best0to1000mSec)
        put("heatZonesSummary", heatZonesSummary)
        put("sectorsSummary", sectorsSummary)
        if (maxPt != null) { put("maxLat", maxPt.latitude); put("maxLon", maxPt.longitude) }
        put("samples", samplesJson)
    }
}


internal fun MainActivity.extractStageRunPoints(run: JSONObject?, stage: JSONObject?): List<GeoPoint> {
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

internal fun MainActivity.extractStageRunSpeeds(run: JSONObject?): List<Double> {
    val list = mutableListOf<Double>()
    val samples = run?.optJSONArray("samples") ?: return list
    for (i in 0 until samples.length()) {
        list.add(samples.getJSONArray(i).optDouble(2, 70.0))
    }
    return list
}

internal fun MainActivity.extractStageRunAltitudes(run: JSONObject?): List<Double> {
    val list = mutableListOf<Double>()
    val samples = run?.optJSONArray("samples") ?: return list
    for (i in 0 until samples.length()) {
        val s = samples.getJSONArray(i)
        if (s.length() >= 6) list.add(s.optDouble(5, 0.0))
    }
    return list
}

internal fun MainActivity.extractStageRunMaxPt(run: JSONObject?): GeoPoint? {
    if (run != null && run.has("maxLat") && run.has("maxLon")) {
        return GeoPoint(run.optDouble("maxLat"), run.optDouble("maxLon"))
    }
    return null
}

internal fun MainActivity.formatSecToMinSecTenths(sec: Double): String {
    val mins = (sec.toInt()) / 60
    val rem = sec - (mins * 60)
    return String.format(Locale.US, "%02d:%04.1f", mins, rem)
}


internal val kmTrophiesList = listOf(
    Triple(10.0, "¡A por el pan!", false),
    Triple(50.0, "¡Buen viaje!", false),
    Triple(100.0, "¿Viajecito de negocios?", false),
    Triple(500.0, "¡Disfruta las vacaciones!", false),
    Triple(1000.0, "De ruta por el colorado", false),
    Triple(10000.0, "¡Revisa mantenimientos!", true),
    Triple(100000.0, "¡¡¡Vehículo amortizado!!!", true)
)

internal val speedTrophiesList = listOf(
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

internal fun MainActivity.getUnlockedTrophyTitlesForCar(carId: Long, tripsArray: JSONArray): Set<String> {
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


internal fun MainActivity.buildBackupJsonString(): String {
    val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
    return JSONObject().apply {
        put("app", "RutaCost")
        put("version", 2026)
        put("cars", JSONArray(prefs.getString("cars_json", "[]")))
        put("trips", JSONArray(prefs.getString("history_json", "[]")))
        put("stages", JSONArray(prefs.getString("stages_json", "[]")))
        put("savedPlaces", JSONArray(prefs.getString("saved_places_json", "[]")))
        put("lastMarketPrice", prefs.getString("last_market_price", String.format(Locale.US, "%.3f", plannerMarketFuelPrice)))
        put("activeCarId", prefs.getLong("active_car_id", -1L))
    }.toString(2)
}

internal fun MainActivity.restoreFromBackupJsonString(jsonStr: String): Boolean {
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
        favoritesCache = null
        tripsCache = null
        refreshActiveCarSpinner()
        refreshRecentFilterSpinner()
        Toast.makeText(this, tr("✅ Datos restaurados", "✅ Data restored"), Toast.LENGTH_LONG).show()
        true
    } catch (e: Exception) {
        Toast.makeText(this, tr("❌ Archivo no válido", "❌ Invalid file"), Toast.LENGTH_LONG).show()
        false
    }
}


internal fun MainActivity.saveCurrentTripAndCheckAchievements(
    overrideCons: Double? = null,
    overridePrice: Double? = null
): List<String> {
    val dist = TrackService.distanceKm
    val sec = TrackService.activeDurationSec
    val avg = if (sec > 5) (dist / (sec / 3600.0)) else 0.0
    val activeId = getActiveCarId()
    val bike = isCarBike(activeId)
    val cons = if (bike) 0.0 else (overrideCons ?: parseDoubleSafe(etConsumption?.text?.toString() ?: "6.8"))
    val price = if (bike) 0.0 else (overridePrice ?: parseDoubleSafe(etFuelPrice?.text?.toString() ?: "1.55"))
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
        put("best0to400mSec", TrackService.best0to400mSec)
        put("best0to1000mSec", TrackService.best0to1000mSec)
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

    val tripId = tripJson.getLong("id")
    val tsSnap = TrackService.routeTimestamps.toList()
    val brgSnap = TrackService.routeBearings.toList()

    val newHistory = JSONArray().apply { put(tripJson) }
    for (i in 0 until oldHistory.length()) newHistory.put(oldHistory.getJSONObject(i))
    saveTripsArray(newHistory)

    // Reconstrucción automática en segundo plano de túneles / cortes GPS con OSRM (ruta más rápida y lógica)
    if (TrackService.routePoints.size >= 2) {
        reconstructTunnelGapsAsync(tripId, tsSnap, brgSnap)
    }

    val after = getUnlockedTrophyTitlesForCar(activeId, newHistory)
    return (after - before).toList()
}

private fun fetchLogicalTunnelOsrm(
    a: GeoPoint,
    b: GeoPoint,
    bearingA: Float,
    bearingB: Float,
    userAgent: String
): Pair<List<GeoPoint>, Double>? {
    fun query(useBearings: Boolean): Pair<List<GeoPoint>, Double>? {
        return try {
            val base = String.format(
                Locale.US,
                "https://router.project-osrm.org/route/v1/driving/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson",
                a.longitude, a.latitude, b.longitude, b.latitude
            )
            val urlStr = if (useBearings && bearingA >= 0f && bearingB >= 0f) {
                val bA = ((bearingA.toInt() % 360) + 360) % 360
                val bB = ((bearingB.toInt() % 360) + 360) % 360
                "$base&bearings=$bA,45;$bB,45"
            } else {
                base
            }
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7000
                readTimeout = 7000
                setRequestProperty("User-Agent", userAgent)
            }
            val root = JSONObject(conn.inputStream.bufferedReader().readText())
            val routes = root.optJSONArray("routes")
            if (routes != null && routes.length() > 0) {
                // OSRM devuelve en routes[0] la ruta por carretera más rápida
                val r0 = routes.getJSONObject(0)
                val distKm = r0.optDouble("distance", 0.0) / 1000.0
                val coords = r0.getJSONObject("geometry").getJSONArray("coordinates")
                val pts = mutableListOf<GeoPoint>()
                for (i in 0 until coords.length()) {
                    val pair = coords.getJSONArray(i)
                    pts.add(GeoPoint(pair.getDouble(1), pair.getDouble(0)))
                }
                if (pts.size >= 2 && distKm > 0.05) Pair(pts, distKm) else null
            } else null
        } catch (_: Exception) { null }
    }
    // Primero intentamos forzando el sentido exacto de entrada y salida (evita cambios de sentido o vías de servicio)
    return query(true) ?: query(false)
}

internal fun MainActivity.reconstructTunnelGapsAsync(
    tripId: Long,
    timestampsSnap: List<Long>,
    bearingsSnap: List<Float>
) {
    val act = this
    Thread {
        try {
            val allTrips = act.getTripsArray()
            var targetIdx = -1
            var tripObj: JSONObject? = null
            for (i in 0 until allTrips.length()) {
                val o = allTrips.getJSONObject(i)
                if (o.optLong("id", -1L) == tripId) {
                    targetIdx = i
                    tripObj = o
                    break
                }
            }
            if (targetIdx == -1 || tripObj == null) return@Thread

            val oldPts = tripObj.optJSONArray("points") ?: return@Thread
            if (oldPts.length() < 2) return@Thread

            val dBuf = FloatArray(1)
            val newPts = JSONArray()
            var totalAddedKm = 0.0
            var reconstructedGaps = 0

            newPts.put(oldPts.getJSONArray(0))

            for (i in 1 until oldPts.length()) {
                val prev = oldPts.getJSONArray(i - 1)
                val curr = oldPts.getJSONArray(i)
                val latA = prev.getDouble(0); val lonA = prev.getDouble(1)
                val spdA = if (prev.length() >= 3) prev.optDouble(2, 60.0) else 60.0
                val altA = if (prev.length() >= 4) prev.optDouble(3, 0.0) else 0.0

                val latB = curr.getDouble(0); val lonB = curr.getDouble(1)
                val spdB = if (curr.length() >= 3) curr.optDouble(2, 60.0) else 60.0
                val altB = if (curr.length() >= 4) curr.optDouble(3, 0.0) else 0.0

                Location.distanceBetween(latA, lonA, latB, lonB, dBuf)
                val straightM = dBuf[0].toDouble()
                val straightKm = straightM / 1000.0

                val dtSec = if (i < timestampsSnap.size && (i - 1) < timestampsSnap.size) {
                    ((timestampsSnap[i] - timestampsSnap[i - 1]) / 1000.0).coerceAtLeast(1.0)
                } else {
                    (straightKm / (((spdA + spdB) / 2.0).coerceAtLeast(30.0)) * 3600.0).coerceAtLeast(1.0)
                }

                // Detectar hueco de túnel / pérdida de señal GPS (>300 m y >12 s, o salto >500 m)
                val isTunnelGap = (straightM >= 300.0 && dtSec >= 12.0) || straightM >= 500.0
                if (isTunnelGap) {
                    val bA = if ((i - 1) < bearingsSnap.size) bearingsSnap[i - 1] else -1f
                    val bB = if (i < bearingsSnap.size) bearingsSnap[i] else -1f
                    val osrmRes = fetchLogicalTunnelOsrm(GeoPoint(latA, lonA), GeoPoint(latB, lonB), bA, bB, act.packageName)

                    if (osrmRes != null) {
                        val (roadPts, osrmDistKm) = osrmRes
                        // Validación lógica: la ruta por túnel debe ser coherente (ni más corta que la recta ni un rodeo > 2.5x)
                        if (osrmDistKm >= straightKm * 0.95 && osrmDistKm <= straightKm * 2.5) {
                            val tunnelSpd = (osrmDistKm / (dtSec / 3600.0)).coerceIn(20.0, 140.0)
                            val innerCount = (roadPts.size - 2).coerceAtLeast(0)
                            for (k in 1 until roadPts.size - 1) {
                                val frac = k.toDouble() / (innerCount + 1).coerceAtLeast(1)
                                val interpAlt = altA + (altB - altA) * frac
                                val rp = roadPts[k]
                                newPts.put(JSONArray().put(rp.latitude).put(rp.longitude).put(tunnelSpd).put(interpAlt))
                            }
                            totalAddedKm += (osrmDistKm - straightKm).coerceAtLeast(0.0)
                            reconstructedGaps++
                        }
                    }
                }
                newPts.put(curr)
            }

            if (reconstructedGaps > 0) {
                val oldDist = tripObj.optDouble("distanceKm", 0.0)
                val newDist = oldDist + totalAddedKm
                val durSec = tripObj.optLong("durationSec", 0L)
                tripObj.put("points", newPts)
                tripObj.put("distanceKm", newDist)
                if (durSec > 5L) {
                    tripObj.put("avgSpeedKmh", newDist / (durSec / 3600.0))
                }
                allTrips.put(targetIdx, tripObj)
                act.saveTripsArray(allTrips)

                act.runOnUiThread {
                    act.renderRecentHistory()
                    if (act.currentSection == 1) act.renderGarageSection()
                    Toast.makeText(
                        act,
                        act.tr(
                            "🚇 Túnel reconstruido (+${String.format(Locale.US, "%.2f", totalAddedKm)} km)",
                            "🚇 Tunnel reconstructed (+${String.format(Locale.US, "%.2f", totalAddedKm)} km)"
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        } catch (_: Exception) {}
    }.start()
}


internal fun MainActivity.extractRouteData(tripJson: JSONObject): Triple<List<GeoPoint>, List<Double>, GeoPoint?> {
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

internal fun MainActivity.extractRouteAltitudes(tripJson: JSONObject): List<Double> {
    val ptsArray = tripJson.optJSONArray("points") ?: return emptyList()
    val alts = mutableListOf<Double>()
    for (i in 0 until ptsArray.length()) {
        val p = ptsArray.getJSONArray(i)
        if (p.length() >= 4) alts.add(p.optDouble(3, 0.0))
    }
    return alts
}


internal fun MainActivity.parseDoubleSafe(str: String): Double = str.replace(',', '.').toDoubleOrNull() ?: 0.0

internal fun MainActivity.getAverageConsumptionForCar(carId: Long): Double {
    val trips = getTripsArray()
    var weightedSum = 0.0
    var totalDist = 0.0
    for (i in 0 until trips.length()) {
        val t = trips.getJSONObject(i)
        if (t.optLong("carId", -1L) != carId) continue
        if (t.optBoolean("isBike", false)) continue
        val d = t.optDouble("distanceKm", 0.0)
        val c = t.optDouble("consumption", 0.0)
        if (d >= 0.05 && c > 0.5) {
            weightedSum += c * d
            totalDist += d
        }
    }
    if (totalDist > 0.0) return weightedSum / totalDist

    val cars = getCarsArray()
    for (i in 0 until cars.length()) {
        val c = cars.getJSONObject(i)
        if (c.getLong("id") == carId) {
            return c.optDouble("estConsumption", 6.8).takeIf { it > 0.5 } ?: 6.8
        }
    }
    return 6.8
}

internal data class CarPerformanceRecords(
    val carId: Long,
    val maxSpeedKmh: Double,
    val maxSpeedTripId: Long,
    val best0to100Sec: Double,
    val best0to100TripId: Long,
    val best60to100Sec: Double,
    val best60to100TripId: Long,
    val best80to120Sec: Double,
    val best80to120TripId: Long,
    val best0to400mSec: Double,
    val best0to400mTripId: Long,
    val best0to1000mSec: Double,
    val best0to1000mTripId: Long,
    val maxLatG: Double,
    val maxBrakeG: Double,
    val maxAccelG: Double,
    val avgConsumption: Double,
    val totalKm: Double,
    val tripsCount: Int
)

internal fun MainActivity.getCarPerformanceRecords(carId: Long): CarPerformanceRecords {
    var maxSpd = 0.0
    var maxSpdTripId = -1L
    var b0100 = 0.0
    var b0100TripId = -1L
    var b60100 = 0.0
    var b60100TripId = -1L
    var b80120 = 0.0
    var b80120TripId = -1L
    var b400m = 0.0
    var b400mTripId = -1L
    var b1000m = 0.0
    var b1000mTripId = -1L
    var mLat = 0.0
    var mBrake = 0.0
    var mAccel = 0.0
    var totalKm = 0.0
    var tripsCount = 0

    val trips = getTripsArray()
    for (i in 0 until trips.length()) {
        val obj = trips.getJSONObject(i)
        if (obj.optLong("carId", -1L) != carId) continue
        val tid = obj.optLong("id", -1L)
        tripsCount++
        totalKm += obj.optDouble("distanceKm", 0.0)

        val spd = obj.optDouble("maxSpeedKmh", 0.0)
        if (spd > maxSpd) { maxSpd = spd; maxSpdTripId = tid }

        val t0100 = obj.optDouble("best0to100Sec", 0.0)
        if (t0100 > 0.0 && (b0100 == 0.0 || t0100 < b0100)) { b0100 = t0100; b0100TripId = tid }

        val t60100 = obj.optDouble("best60to100Sec", 0.0)
        if (t60100 > 0.0 && (b60100 == 0.0 || t60100 < b60100)) { b60100 = t60100; b60100TripId = tid }

        val t80120 = obj.optDouble("best80to120Sec", 0.0)
        if (t80120 > 0.0 && (b80120 == 0.0 || t80120 < b80120)) { b80120 = t80120; b80120TripId = tid }

        val t400 = obj.optDouble("best0to400mSec", 0.0)
        if (t400 > 0.0 && (b400m == 0.0 || t400 < b400m)) { b400m = t400; b400mTripId = tid }

        val t1000 = obj.optDouble("best0to1000mSec", 0.0)
        if (t1000 > 0.0 && (b1000m == 0.0 || t1000 < b1000m)) { b1000m = t1000; b1000mTripId = tid }

        val lg = obj.optDouble("maxLatG", 0.0)
        if (lg > mLat) mLat = lg
        val bg = obj.optDouble("maxBrakeG", 0.0)
        if (bg > mBrake) mBrake = bg
        val ag = obj.optDouble("maxAccelG", 0.0)
        if (ag > mAccel) mAccel = ag
    }

    val stages = getStagesArray()
    for (i in 0 until stages.length()) {
        val runs = stages.getJSONObject(i).optJSONArray("runs") ?: continue
        for (r in 0 until runs.length()) {
            val obj = runs.getJSONObject(r)
            if (obj.optLong("carId", -1L) != carId) continue
            val spd = obj.optDouble("maxSpeedKmh", 0.0)
            if (spd > maxSpd) maxSpd = spd
            val t0100 = obj.optDouble("best0to100Sec", 0.0)
            if (t0100 > 0.0 && (b0100 == 0.0 || t0100 < b0100)) b0100 = t0100
            val t60100 = obj.optDouble("best60to100Sec", 0.0)
            if (t60100 > 0.0 && (b60100 == 0.0 || t60100 < b60100)) b60100 = t60100
            val t80120 = obj.optDouble("best80to120Sec", 0.0)
            if (t80120 > 0.0 && (b80120 == 0.0 || t80120 < b80120)) b80120 = t80120
            val t400 = obj.optDouble("best0to400mSec", 0.0)
            if (t400 > 0.0 && (b400m == 0.0 || t400 < b400m)) b400m = t400
            val t1000 = obj.optDouble("best0to1000mSec", 0.0)
            if (t1000 > 0.0 && (b1000m == 0.0 || t1000 < b1000m)) b1000m = t1000
            val lg = obj.optDouble("maxLatG", 0.0)
            if (lg > mLat) mLat = lg
            val bg = obj.optDouble("maxBrakeG", 0.0)
            if (bg > mBrake) mBrake = bg
            val ag = obj.optDouble("maxAccelG", 0.0)
            if (ag > mAccel) mAccel = ag
        }
    }

    return CarPerformanceRecords(
        carId = carId,
        maxSpeedKmh = maxSpd,
        maxSpeedTripId = maxSpdTripId,
        best0to100Sec = b0100,
        best0to100TripId = b0100TripId,
        best60to100Sec = b60100,
        best60to100TripId = b60100TripId,
        best80to120Sec = b80120,
        best80to120TripId = b80120TripId,
        best0to400mSec = b400m,
        best0to400mTripId = b400mTripId,
        best0to1000mSec = b1000m,
        best0to1000mTripId = b1000mTripId,
        maxLatG = mLat,
        maxBrakeG = mBrake,
        maxAccelG = mAccel,
        avgConsumption = getAverageConsumptionForCar(carId),
        totalKm = totalKm,
        tripsCount = tripsCount
    )
}

// =========================================================================================
// FASES 2 Y 3: PUNTOS GUARDADOS, CHECKPOINTS, MODO VELA 0L/100 Y CLASIFICADOR DE FRENAZOS
// =========================================================================================

internal fun MainActivity.getSavedPlacesArray(): JSONArray =
    JSONArray(getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).getString("saved_places_json", "[]"))

internal fun MainActivity.saveSavedPlacesArray(arr: JSONArray) {
    getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putString("saved_places_json", arr.toString()).apply()
    favoritesCache = null
}

/** Favoritos (nombre + punto) para dibujarlos en el mapa. Se cachean: el mapa los pide en cada fotograma. */
internal fun MainActivity.getFavoritesForMap(): List<Pair<String, GeoPoint>> {
    favoritesCache?.let { return it }
    val out = mutableListOf<Pair<String, GeoPoint>>()
    try {
        val arr = getSavedPlacesArray()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val lat = o.optDouble("lat", Double.NaN)
            val lon = o.optDouble("lon", Double.NaN)
            if (lat.isNaN() || lon.isNaN()) continue
            out.add(Pair(o.optString("name", "Fav"), GeoPoint(lat, lon)))
        }
    } catch (_: Exception) {
    }
    favoritesCache = out
    return out
}

internal data class LearnedCarConsumption(
    val urbanL100: Double,
    val secondaryL100: Double,
    val highwayL100: Double,
    val baseL100: Double,
    val tripsCount: Int,
    val totalBrakes: Int,
    val totalAccels: Int,
    val trafficBrakes: Int,
    val terrainBrakes: Int,
    val downhillReductionPts: Int
)

internal data class HistoricalSamplePt(
    val lat: Double,
    val lon: Double,
    val spdKmh: Double,
    val deltaSpdKmh: Double,
    val altM: Double,
    val slopePct: Double,
    val headingChangeDeg: Double,
    val brakeCause: Int, // 0: normal, 1: tráfico/pendiente, 2: terreno (curva/rotonda/semáforo), 3: reducción en bajada/modo vela
    val tripCons: Double
)

internal fun computeBearingDeg(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLon = Math.toRadians(lon2 - lon1)
    val y = kotlin.math.sin(dLon) * kotlin.math.cos(Math.toRadians(lat2))
    val x = kotlin.math.cos(Math.toRadians(lat1)) * kotlin.math.sin(Math.toRadians(lat2)) -
            kotlin.math.sin(Math.toRadians(lat1)) * kotlin.math.cos(Math.toRadians(lat2)) * kotlin.math.cos(dLon)
    return (Math.toDegrees(kotlin.math.atan2(y, x)) + 360.0) % 360.0
}

internal fun MainActivity.collectCarHistoricalSamples(carId: Long): List<HistoricalSamplePt> {
    val trips = getTripsArray()
    val out = mutableListOf<HistoricalSamplePt>()
    val distBuf = FloatArray(1)

    for (i in 0 until trips.length()) {
        val t = trips.getJSONObject(i)
        if (t.optLong("carId", -1L) != carId) continue
        if (t.optBoolean("isBike", false)) continue
        val cons = t.optDouble("consumption", 6.8).takeIf { it > 0.5 } ?: 6.8
        val avgSpd = t.optDouble("avgSpeedKmh", 50.0)
        val pts = t.optJSONArray("points") ?: continue
        var prevLat = 0.0
        var prevLon = 0.0
        var prevSpd = -1.0
        var prevAlt = 0.0
        var prevBearing = -1.0

        for (k in 0 until pts.length()) {
            val p = pts.getJSONArray(k)
            val lat = p.optDouble(0, 0.0)
            val lon = p.optDouble(1, 0.0)
            val spd = if (p.length() >= 3) p.optDouble(2, avgSpd) else avgSpd
            val alt = if (p.length() >= 4) p.optDouble(3, 0.0) else 0.0
            val dSpd = if (prevSpd >= 0.0) (spd - prevSpd) else 0.0

            var slopePct = 0.0
            var headingDiff = 0.0
            if (prevLat != 0.0 && lat != 0.0) {
                Location.distanceBetween(prevLat, prevLon, lat, lon, distBuf)
                val distM = distBuf[0].toDouble()
                if (distM >= 4.0 && alt != 0.0 && prevAlt != 0.0) {
                    slopePct = ((alt - prevAlt) / distM) * 100.0
                }
                if (distM >= 3.0) {
                    val curB = computeBearingDeg(prevLat, prevLon, lat, lon)
                    if (prevBearing >= 0.0) {
                        var diff = abs(curB - prevBearing)
                        if (diff > 180.0) diff = 360.0 - diff
                        headingDiff = diff
                    }
                    prevBearing = curB
                }
            }

            // Clasificación inteligente de la reducción de velocidad:
            // 2 = Terreno (curva cerrada / rotonda por giro > 22°, o semáforo/cruce por llegada a < 12 km/h)
            // 3 = Reducción en desnivel descendente / modo vela (pendiente <= -1.8% y coche sin acelerar dSpd <= 1.2)
            // 1 = Frenazo por tráfico o retención en pendiente en línea recta (giro < 15° y velocidad > 15 km/h)
            val cause = when {
                slopePct <= -1.8 && dSpd <= 1.2 -> 3
                dSpd <= -10.0 && (headingDiff >= 22.0 || spd < 12.0) -> 2
                dSpd <= -10.0 -> 1
                else -> 0
            }

            prevLat = lat
            prevLon = lon
            prevSpd = spd
            prevAlt = alt

            if (lat != 0.0 && lon != 0.0) {
                out.add(HistoricalSamplePt(lat, lon, spd, dSpd, alt, slopePct, headingDiff, cause, cons))
            }
        }
    }
    return out
}

internal fun MainActivity.calculateVehicleConsumptionProfile(carId: Long): LearnedCarConsumption {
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

    var priorUrban = if (customUrban > 0.0) customUrban else baseEst * 1.25
    var priorSec = if (customSec > 0.0) customSec else baseEst * 1.02
    var priorHwy = if (customHwy > 0.0) customHwy else baseEst * 0.88

    val samples = collectCarHistoricalSamples(carId)
    val trafficCnt = samples.count { it.brakeCause == 1 }
    val terrainCnt = samples.count { it.brakeCause == 2 }
    val downhillRedCnt = samples.count { it.brakeCause == 3 }

    val trips = getTripsArray()
    var uWeightedSum = 0.0; var uWeight = 0.0
    var sWeightedSum = 0.0; var sWeight = 0.0
    var hWeightedSum = 0.0; var hWeight = 0.0
    var carTrips = 0
    var globalBrakes = 0
    var globalAccels = 0

    for (i in 0 until trips.length()) {
        val t = trips.getJSONObject(i)
        if (t.optLong("carId", -1L) != carId) continue
        if (t.optBoolean("isBike", false)) continue
        val dist = t.optDouble("distanceKm", 0.0)
        val cons = t.optDouble("consumption", 0.0)
        if (dist < 0.2 || cons <= 0.5) continue
        carTrips++

        val avgSpd = t.optDouble("avgSpeedKmh", 50.0)
        val pts = t.optJSONArray("points")
        if (pts != null && pts.length() >= 3) {
            var uCnt = 0; var sCnt = 0; var hCnt = 0
            var tripBrakes = 0; var tripAccels = 0
            var prevSpd = -1.0
            for (k in 0 until pts.length()) {
                val spd = pts.getJSONArray(k).optDouble(2, avgSpd)
                if (prevSpd >= 0.0) {
                    val dSpd = spd - prevSpd
                    if (dSpd <= -10.0) { tripBrakes++; globalBrakes++ }
                    else if (dSpd >= 12.0) { tripAccels++; globalAccels++ }
                }
                prevSpd = spd
                when {
                    spd < 60.0 -> uCnt++
                    spd <= 100.0 -> sCnt++
                    else -> hCnt++
                }
            }
            val totalPts = (uCnt + sCnt + hCnt).coerceAtLeast(1).toDouble()
            val uRatio = uCnt / totalPts
            val sRatio = sCnt / totalPts
            val hRatio = hCnt / totalPts

            val eventsPerKm = (tripBrakes + tripAccels) / dist.coerceAtLeast(0.5)
            val dynFactor = (1.0 + (eventsPerKm * 0.015)).coerceIn(0.95, 1.20)

            if (uRatio > 0.25) { uWeightedSum += (cons * dynFactor) * dist * uRatio; uWeight += dist * uRatio }
            if (sRatio > 0.25) { sWeightedSum += (cons * dynFactor) * dist * sRatio; sWeight += dist * sRatio }
            if (hRatio > 0.25) { hWeightedSum += (cons * dynFactor) * dist * hRatio; hWeight += dist * hRatio }
        } else {
            when {
                avgSpd < 60.0 -> { uWeightedSum += cons * dist; uWeight += dist }
                avgSpd <= 100.0 -> { sWeightedSum += cons * dist; sWeight += dist }
                else -> { hWeightedSum += cons * dist; hWeight += dist }
            }
        }
    }

    if (uWeight > 0.8 && customUrban <= 0.0) priorUrban = (priorUrban * 2.5 + (uWeightedSum / uWeight) * uWeight) / (2.5 + uWeight)
    if (sWeight > 0.8 && customSec <= 0.0) priorSec = (priorSec * 2.5 + (sWeightedSum / sWeight) * sWeight) / (2.5 + sWeight)
    if (hWeight > 0.8 && customHwy <= 0.0) priorHwy = (priorHwy * 2.5 + (hWeightedSum / hWeight) * hWeight) / (2.5 + hWeight)

    return LearnedCarConsumption(
        urbanL100 = priorUrban.coerceIn(2.0, 25.0),
        secondaryL100 = priorSec.coerceIn(2.0, 22.0),
        highwayL100 = priorHwy.coerceIn(2.0, 20.0),
        baseL100 = baseEst,
        tripsCount = carTrips,
        totalBrakes = globalBrakes,
        totalAccels = globalAccels,
        trafficBrakes = trafficCnt,
        terrainBrakes = terrainCnt,
        downhillReductionPts = downhillRedCnt
    )
}

internal data class SearchedPlaceResult(
    val displayName: String,
    val lat: Double,
    val lon: Double
)

internal fun MainActivity.searchAddressLocations(queryText: String, onResults: (List<SearchedPlaceResult>) -> Unit) {
    val act = this
    val cleanQuery = queryText.trim()
    if (cleanQuery.isEmpty()) {
        onResults(emptyList())
        return
    }
    Thread {
        val list = mutableListOf<SearchedPlaceResult>()
        // 1. Intentar con Geocoder nativo de Android si está disponible
        try {
            if (android.location.Geocoder.isPresent()) {
                val geocoder = android.location.Geocoder(act, Locale.getDefault())
                @Suppress("DEPRECATION")
                val addresses = geocoder.getFromLocationName(cleanQuery, 5)
                if (addresses != null) {
                    for (addr in addresses) {
                        if (addr.hasLatitude() && addr.hasLongitude()) {
                            val lines = (0..addr.maxAddressLineIndex).mapNotNull { addr.getAddressLine(it) }
                            val title = if (lines.isNotEmpty()) lines.joinToString(", ") else (addr.featureName ?: cleanQuery)
                            list.add(SearchedPlaceResult(title, addr.latitude, addr.longitude))
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        // 2. Respaldo y ampliación con Nominatim (OpenStreetMap) para calles, ciudades y PDI
        if (list.isEmpty()) {
            try {
                val encoded = java.net.URLEncoder.encode(cleanQuery, "UTF-8")
                val url = URL("https://nominatim.openstreetmap.org/search?format=json&limit=5&addressdetails=1&q=$encoded")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("User-Agent", "${act.packageName}/2.6")
                    setRequestProperty("Accept-Language", if (act.isEn) "en" else "es")
                }
                val arr = JSONArray(conn.inputStream.bufferedReader().readText())
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val lat = obj.optString("lat", "").toDoubleOrNull()
                    val lon = obj.optString("lon", "").toDoubleOrNull()
                    val name = obj.optString("display_name", cleanQuery)
                    if (lat != null && lon != null) {
                        list.add(SearchedPlaceResult(name, lat, lon))
                    }
                }
            } catch (_: Exception) {}
        }

        act.runOnUiThread { onResults(list) }
    }.start()
}

internal fun MainActivity.calculatePlannedRouteOsrm() {
    val act = this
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
        var osrmUrbanKm = 0.0; var osrmSecKm = 0.0; var osrmHwyKm = 0.0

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
                                spdKmh < 60.0 -> osrmUrbanKm += dKm
                                spdKmh <= 100.0 -> osrmSecKm += dKm
                                else -> osrmHwyKm += dKm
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
            osrmUrbanKm = totalDistKm * 0.25; osrmSecKm = totalDistKm * 0.45; osrmHwyKm = totalDistKm * 0.30
        }

        // 1. Obtener perfil de desniveles programados (Open-Meteo Elevation API)
        val sampledAlts = mutableListOf<Double>()
        try {
            val step = (rPts.size / 25).coerceAtLeast(1)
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

        // 2. Cruce espacial con carreteras recorridas, modo vela (0.0 L/100km en bajadas sin acelerar) y clasificación de frenazos
        val histSamples = act.collectCarHistoricalSamples(act.getActiveCarId())
        var uKm = 0.0; var sKm = 0.0; var hKm = 0.0
        var coastSailKm = 0.0
        var matchedSegments = 0
        var totalSegments = 0
        var routeTrafficBrakes = 0
        var routeTerrainBrakes = 0
        var routeDownhillRedZones = 0
        var routeAccels = 0
        var weightedSpeedSum = 0.0
        var weightedDistSum = 0.0

        val stepStride = (rPts.size / 80).coerceAtLeast(1)
        val dBuf = FloatArray(1)
        val oSum = (osrmUrbanKm + osrmSecKm + osrmHwyKm).coerceAtLeast(0.01)

        var idx = 0
        var segCounter = 0
        while (idx < rPts.size - 1) {
            val nextIdx = (idx + stepStride).coerceAtMost(rPts[rPts.size - 1].let { rPts.size - 1 })
            val p1 = rPts[idx]
            val p2 = rPts[nextIdx]
            Location.distanceBetween(p1.latitude, p1.longitude, p2.latitude, p2.longitude, dBuf)
            val segKm = (dBuf[0] / 1000.0).coerceAtLeast(0.005)
            totalSegments++

            // Calcular pendiente programada de este segmento según el perfil de altitud
            var segSlopePct = 0.0
            if (sampledAlts.size >= 2) {
                val aIdx1 = ((idx.toDouble() / (rPts.size - 1).coerceAtLeast(1)) * (sampledAlts.size - 1)).toInt().coerceIn(0, sampledAlts.size - 1)
                val aIdx2 = ((nextIdx.toDouble() / (rPts.size - 1).coerceAtLeast(1)) * (sampledAlts.size - 1)).toInt().coerceIn(0, sampledAlts.size - 1)
                if (aIdx2 > aIdx1) {
                    val dAlt = sampledAlts[aIdx2] - sampledAlts[aIdx1]
                    segSlopePct = (dAlt / (segKm * 1000.0).coerceAtLeast(10.0)) * 100.0
                }
            }

            val nearby = if (histSamples.isNotEmpty()) {
                histSamples.filter { hp ->
                    abs(hp.lat - p1.latitude) < 0.0012 && abs(hp.lon - p1.longitude) < 0.0015
                }
            } else emptyList()

            var acceleratingOnSegment = false
            if (nearby.isNotEmpty()) {
                matchedSegments++
                val realSpd = nearby.map { it.spdKmh }.average()
                val avgDeltaSpd = nearby.map { it.deltaSpdKmh }.average()
                acceleratingOnSegment = avgDeltaSpd > 1.8

                val tBrakes = nearby.count { it.brakeCause == 1 }
                val gBrakes = nearby.count { it.brakeCause == 2 }
                val dRed = nearby.count { it.brakeCause == 3 }
                val accs = nearby.count { it.deltaSpdKmh >= 12.0 }

                if (tBrakes > 0) routeTrafficBrakes++
                if (gBrakes > 0) routeTerrainBrakes++
                if (dRed > 0) routeDownhillRedZones++
                if (accs > 0) routeAccels++

                weightedSpeedSum += realSpd * segKm
                weightedDistSum += segKm

                when {
                    realSpd < 60.0 -> uKm += segKm
                    realSpd <= 100.0 -> sKm += segKm
                    else -> hKm += segKm
                }

                // Si el coche aprendió reducción en desnivel descendente en este punto o hay bajada y no acelera -> Modo Vela (0.0 L/100km)
                if ((segSlopePct <= -1.8 || dRed > 0) && !acceleratingOnSegment) {
                    coastSailKm += segKm
                }
            } else {
                uKm += segKm * (osrmUrbanKm / oSum)
                sKm += segKm * (osrmSecKm / oSum)
                hKm += segKm * (osrmHwyKm / oSum)
                if (segSlopePct <= -2.0) {
                    coastSailKm += segKm * 0.85
                }
            }

            segCounter++
            idx = nextIdx
        }

        val rawMix = (uKm + sKm + hKm).coerceAtLeast(0.01)
        val scale = totalDistKm / rawMix
        uKm *= scale
        sKm *= scale
        hKm *= scale
        coastSailKm = (coastSailKm * scale).coerceAtMost(totalDistKm * 0.45)

        val knownRatio = if (totalSegments > 0) (matchedSegments.toDouble() / totalSegments.toDouble()) else 0.0
        if (weightedDistSum > 0.2 && knownRatio >= 0.25) {
            val learnedAvgSpd = (weightedSpeedSum / weightedDistSum).coerceIn(20.0, 140.0)
            val learnedDurSec = (totalDistKm / learnedAvgSpd) * 3600.0
            totalDurSec = totalDurSec * (1.0 - knownRatio * 0.6) + learnedDurSec * (knownRatio * 0.6)
        }

        val profile = act.calculateVehicleConsumptionProfile(act.getActiveCarId())
        val mixSum = (uKm + sKm + hKm).coerceAtLeast(0.01)
        val baseRoadCons = (uKm * profile.urbanL100 + sKm * profile.secondaryL100 + hKm * profile.highwayL100) / mixSum

        // 3. Ecuación final con Modo Vela (0.0 L/100km en tramos descendentes sin acelerar), subida y clasificación de frenazos
        val poweredKm = (totalDistKm - coastSailKm).coerceAtLeast(0.05)
        val savedLitersBySail = (coastSailKm / 100.0) * baseRoadCons
        val consAfterSail = (baseRoadCons * (poweredKm / totalDistKm.coerceAtLeast(0.1)))

        val climbPenalty = (gainM / 100.0) * 0.12
        // Diferenciamos frenazo de tráfico (mayor pérdida energética) vs frenazo de terreno (curva/rotonda/semáforo)
        val totalBrakes = routeTrafficBrakes + routeTerrainBrakes
        val eventsDensity = (routeTrafficBrakes * 1.5 + routeTerrainBrakes * 0.9 + routeAccels * 1.1) / totalDistKm.coerceAtLeast(0.5)
        val brakePenalty = (eventsDensity * 0.16).coerceIn(0.0, 1.8)
        val finalExpectedCons = (consAfterSail + climbPenalty + brakePenalty).coerceIn(1.5, 25.0)

        act.runOnUiThread {
            act.plannerRoadPoints = rPts
            act.plannerAltitudes = sampledAlts
            act.plannerDistKm = totalDistKm
            act.plannerDurationSec = totalDurSec
            act.plannerUrbanKm = uKm
            act.plannerSecKm = sKm
            act.plannerHwyKm = hKm
            act.plannerElevGainM = gainM
            act.plannerElevLossM = lossM
            act.plannerCoastSailKm = coastSailKm
            act.plannerSavedFuelLiters = savedLitersBySail
            act.plannerDownhillReductionZones = routeDownhillRedZones
            act.plannerTrafficBrakes = routeTrafficBrakes
            act.plannerTerrainBrakes = routeTerrainBrakes
            act.plannerKnownMatchRatio = knownRatio
            act.plannerDetectedBrakes = totalBrakes
            act.plannerDetectedAccels = routeAccels
            act.plannerBrakePenaltyL100 = brakePenalty
            act.plannerExpectedConsL100 = finalExpectedCons
            act.isCalculatingPlanner = false
            act.renderPlannerSubscreen()
        }
    }.start()
}

internal fun MainActivity.fetchOfficialMinistryFuelPrice(onFetched: (Double) -> Unit) {
    val act = this
    Toast.makeText(act, tr("Consultando precio medio oficial hoy...", "Fetching official market fuel price..."), Toast.LENGTH_SHORT).show()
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
                act.getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
                    .edit()
                    .putString("last_market_price", String.format(Locale.US, "%.3f", avg))
                    .apply()
                act.runOnUiThread { onFetched(avg) }
            }
        } catch (_: Exception) {
            act.runOnUiThread { Toast.makeText(act, tr("Sin conexión con el servidor oficial", "Could not reach official server"), Toast.LENGTH_SHORT).show() }
        }
    }.start()
}
