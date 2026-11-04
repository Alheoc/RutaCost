package com.tracker.rutas

import android.content.Context
import android.location.Location
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

internal data class RadarHit(val radar: RouteRadarItem, val distMeters: Int)

/**
 * MOTOR DE RADARES (independiente de la pantalla y de la ruta planificada).
 *
 * - Descarga de OpenStreetMap (Overpass) los radares de la zona donde estás, por celdas de 0,1° (~10 km),
 *   y los guarda en caché en el móvil (30 días) para que sigan funcionando sin cobertura.
 * - Solo avisa de radares que tienes DELANTE (según tu rumbo), no de los que ya has pasado ni de los de atrás.
 * - Un radar descartado vuelve a avisar cuando te alejas más de 1,5 km (vuelta, otro día, otra pasada).
 * - Lo usan la pantalla (aviso emergente) y el servicio multimedia (aviso en Android Auto).
 */
internal object RadarEngine {
    private const val TAG = "RutaCostRadar"
    private const val CELL_DEG = 0.1
    private const val CACHE_TTL_MS = 30L * 24L * 3600L * 1000L
    private const val RETRY_MS = 20_000L
    private const val PREFS = "rutacost_prefs"
    private const val KEY_CACHE = "radar_cache_json"

    private val lock = Any()
    private val cellItems = mutableMapOf<String, List<RouteRadarItem>>()
    private val cellFetchedAt = mutableMapOf<String, Long>()
    private var cacheLoaded = false

    @Volatile
    private var fetching = false
    private var lastAttemptMs = 0L
    private var prevPt: GeoPoint? = null
    private var headingDeg = Float.NaN

    /** Todos los radares conocidos de las celdas cargadas (para pintarlos en el mapa). */
    @Volatile
    var snapshot: List<RouteRadarItem> = emptyList()
        private set

    /** Texto de aviso para Android Auto ("" si no hay ningún radar delante). */
    @Volatile
    var alertText: String = ""
        private set

    /** Radares descartados con "Aceptar" (se vuelven a armar al alejarte 1,5 km). */
    val dismissed: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    fun clearAlert() {
        alertText = ""
    }

    fun mergedForMap(extra: List<RouteRadarItem>): List<RouteRadarItem> =
        if (extra.isEmpty()) snapshot else (extra + snapshot).distinctBy { it.id }

    // ------------------------------------------------------------------------------------------
    // EVALUACIÓN (se llama con cada posición GPS, desde la pantalla o desde el servicio multimedia)
    // ------------------------------------------------------------------------------------------
    @Synchronized
    fun evaluate(ctx: Context, pt: GeoPoint, extra: List<RouteRadarItem>): RadarHit? {
        ensureAround(ctx.applicationContext, pt)

        val buf = FloatArray(2)

        // Rumbo a partir del movimiento reciente (solo se actualiza si nos hemos movido >= 12 m)
        val prev = prevPt
        if (prev == null) {
            prevPt = pt
        } else {
            Location.distanceBetween(prev.latitude, prev.longitude, pt.latitude, pt.longitude, buf)
            if (buf[0] >= 12f) {
                headingDeg = buf[1]
                prevPt = pt
            }
        }
        val heading = headingDeg

        val all = (if (extra.isEmpty()) snapshot else extra + snapshot).distinctBy { it.id }

        var best: RouteRadarItem? = null
        var bestDist = Float.MAX_VALUE
        var shown: RouteRadarItem? = null
        var shownDist = Float.MAX_VALUE
        val rearm = mutableListOf<String>()

        for (r in all) {
            Location.distanceBetween(pt.latitude, pt.longitude, r.lat, r.lon, buf)
            val d = buf[0]
            if (d > 1500f) {
                if (dismissed.contains(r.id)) rearm.add(r.id)
                continue
            }
            val range = if (r.type == "SPEED") 600f else 90f
            if (d > range) continue
            if (heading.isNaN()) continue // sin rumbo (parado / recién arrancado) no avisamos

            val diff = Math.abs(((buf[1] - heading + 540f) % 360f) - 180f)
            val ahead = diff <= 70f || d <= 40f
            if (!ahead) continue

            if (d < shownDist) { shown = r; shownDist = d }
            if (!dismissed.contains(r.id) && d < bestDist) { best = r; bestDist = d }
        }

        for (id in rearm) dismissed.remove(id)

        alertText = shown?.let { r ->
            if (r.type == "SPEED") {
                val lim = if (r.maxSpeedKmh > 0) " ${r.maxSpeedKmh}" else ""
                "⚠️ RADAR$lim  •  ${shownDist.toInt()} m"
            } else {
                "🚦 RADAR SEMÁFORO  •  ${shownDist.toInt()} m"
            }
        } ?: ""

        return best?.let { RadarHit(it, bestDist.toInt()) }
    }

    // ------------------------------------------------------------------------------------------
    // CARGA DE CELDAS ALREDEDOR DE LA POSICIÓN
    // ------------------------------------------------------------------------------------------
    private fun ensureAround(app: Context, pt: GeoPoint) {
        if (fetching) return
        val now = System.currentTimeMillis()
        if (now - lastAttemptMs < RETRY_MS) return
        loadCache(app)

        val ci = Math.floor(pt.latitude / CELL_DEG).toInt()
        val cj = Math.floor(pt.longitude / CELL_DEG).toInt()
        val fracLat = pt.latitude / CELL_DEG - ci
        val fracLon = pt.longitude / CELL_DEG - cj
        val di = if (fracLat < 0.3) -1 else if (fracLat > 0.7) 1 else 0
        val dj = if (fracLon < 0.3) -1 else if (fracLon > 0.7) 1 else 0

        val wanted = linkedSetOf("$ci,$cj")
        if (di != 0) wanted.add("${ci + di},$cj")
        if (dj != 0) wanted.add("$ci,${cj + dj}")
        if (di != 0 && dj != 0) wanted.add("${ci + di},${cj + dj}")

        val missing = synchronized(lock) {
            wanted.firstOrNull { now - (cellFetchedAt[it] ?: 0L) > CACHE_TTL_MS }
        } ?: return

        fetching = true
        lastAttemptMs = now
        val parts = missing.split(",")
        val cellI = parts[0].toInt()
        val cellJ = parts[1].toInt()

        Thread {
            try {
                val minLat = cellI * CELL_DEG
                val minLon = cellJ * CELL_DEG
                val items = fetchBox(minLat - 0.003, minLon - 0.004, minLat + CELL_DEG + 0.003, minLon + CELL_DEG + 0.004)
                if (items != null) {
                    synchronized(lock) {
                        cellItems[missing] = items
                        cellFetchedAt[missing] = System.currentTimeMillis()
                        snapshot = cellItems.values.flatten().distinctBy { it.id }
                    }
                    saveCache(app)
                    Log.d(TAG, "Celda $missing: ${items.size} radares (total ${snapshot.size})")
                } else {
                    Log.w(TAG, "Celda $missing: no se pudo descargar (se reintenta en 20 s)")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error cargando radares: ${e.message}")
            } finally {
                fetching = false
            }
        }.start()
    }

    private fun loadCache(app: Context) {
        if (cacheLoaded) return
        cacheLoaded = true
        try {
            val raw = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_CACHE, "{}") ?: "{}"
            val root = JSONObject(raw)
            synchronized(lock) {
                for (key in root.keys()) {
                    val cell = root.getJSONObject(key)
                    val arr = cell.getJSONArray("r")
                    val items = (0 until arr.length()).map { k ->
                        val a = arr.getJSONArray(k)
                        RouteRadarItem(a.getString(0), a.getDouble(1), a.getDouble(2), a.getString(3), a.getInt(4))
                    }
                    cellItems[key] = items
                    cellFetchedAt[key] = cell.optLong("t", 0L)
                }
                snapshot = cellItems.values.flatten().distinctBy { it.id }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Caché de radares ilegible: ${e.message}")
        }
    }

    private fun saveCache(app: Context) {
        try {
            val root = JSONObject()
            synchronized(lock) {
                val keys = cellFetchedAt.entries.sortedByDescending { it.value }.take(80).map { it.key }
                for (k in keys) {
                    val arr = JSONArray()
                    for (r in cellItems[k] ?: emptyList()) {
                        arr.put(JSONArray().put(r.id).put(r.lat).put(r.lon).put(r.type).put(r.maxSpeedKmh))
                    }
                    root.put(k, JSONObject().put("t", cellFetchedAt[k] ?: 0L).put("r", arr))
                }
            }
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_CACHE, root.toString()).apply()
        } catch (_: Exception) {
        }
    }

    // ------------------------------------------------------------------------------------------
    // CONSULTA A OVERPASS (OpenStreetMap). Devuelve null si todas las réplicas fallan.
    // ------------------------------------------------------------------------------------------
    fun fetchBox(minLat: Double, minLon: Double, maxLat: Double, maxLon: Double): List<RouteRadarItem>? {
        val box = String.format(Locale.US, "%.5f,%.5f,%.5f,%.5f", minLat, minLon, maxLat, maxLon)
        val query = "[out:json][timeout:25];" +
            "(node['highway'='speed_camera']($box);" +
            "node['enforcement'~'^(maxspeed|average_speed|traffic_signals|speed)\$']($box););" +
            "out tags center;" +
            "rel['type'='enforcement']($box)->.r;node(r.r);out tags center;"

        val endpoints = listOf(
            "https://overpass-api.de/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter",
            "https://lz4.overpass-api.de/api/interpreter"
        )

        for (ep in endpoints) {
            try {
                val url = URL("$ep?data=" + URLEncoder.encode(query, "UTF-8"))
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 9000
                    readTimeout = 26000
                    setRequestProperty("User-Agent", "RutaCost/2.7 (Android)")
                }
                if (conn.responseCode !in 200..299) { conn.disconnect(); continue }
                val txt = conn.inputStream.bufferedReader().readText()
                conn.disconnect()
                if (!txt.contains("\"elements\"")) continue
                // Overpass responde 200 con "remark" cuando se queda sin tiempo: se trata como fallo
                if (txt.contains("\"remark\"") && txt.contains("runtime error")) continue
                return parse(txt)
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun parse(txt: String): List<RouteRadarItem> {
        val out = mutableListOf<RouteRadarItem>()
        try {
            val elements = JSONObject(txt).optJSONArray("elements") ?: return out
            val dBuf = FloatArray(1)
            for (i in 0 until elements.length()) {
                val el = elements.getJSONObject(i)
                if (el.optString("type") == "relation") continue // el centro de una relación no es un radar
                val tags = el.optJSONObject("tags") ?: continue
                val center = el.optJSONObject("center")
                val lat = if (el.has("lat")) el.optDouble("lat", Double.NaN) else (center?.optDouble("lat", Double.NaN) ?: Double.NaN)
                val lon = if (el.has("lon")) el.optDouble("lon", Double.NaN) else (center?.optDouble("lon", Double.NaN) ?: Double.NaN)
                if (lat.isNaN() || lon.isNaN()) continue

                val enf = tags.optString("enforcement", "")
                val hwy = tags.optString("highway", "")
                // Los nodos miembros de relaciones solo valen si son realmente cámaras de control
                if (hwy != "speed_camera" && enf.isEmpty()) continue

                val ms = Regex("\\d+").find(tags.optString("maxspeed", ""))?.value?.toIntOrNull() ?: 0
                val maxSpd = if (ms in 20..140) ms else 0
                val type = if (enf == "traffic_signals") "RED_LIGHT" else "SPEED"
                val id = "n${el.optLong("id", i.toLong())}"

                val duplicate = out.any { ex ->
                    Location.distanceBetween(lat, lon, ex.lat, ex.lon, dBuf)
                    ex.type == type && dBuf[0] < 30f
                }
                if (!duplicate) out.add(RouteRadarItem(id, lat, lon, type, maxSpd))
            }
        } catch (_: Exception) {
        }
        return out
    }
}
