package com.tracker.rutas

import android.content.Intent
import android.widget.Toast
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.Locale

// =========================================================================================
// SUPERVISIÓN DE LA GUÍA (ruta fijada desde el planificador)
//  - Llegada a B: si estás a < 45 m de B, parado (<= 5 km/h) durante 8 s y has recorrido la
//    ruta, se da por terminada y se guarda. Si sigues circulando, NO se termina.
//  - Desvío: si estás a > 70 m de la ruta circulando durante 8 s, se recalcula desde tu posición
//    hasta B (conservando los checkpoints que aún no has pasado).
// Se evalúa en cada actualización mientras grabas.
// =========================================================================================

private fun segDistM(p: GeoPoint, a: GeoPoint, b: GeoPoint): Double {
    val latScale = 111320.0
    val lonScale = 111320.0 * Math.cos(Math.toRadians(p.latitude))
    val ax = (a.longitude - p.longitude) * lonScale
    val ay = (a.latitude - p.latitude) * latScale
    val bx = (b.longitude - p.longitude) * lonScale
    val by = (b.latitude - p.latitude) * latScale
    val dx = bx - ax
    val dy = by - ay
    val len2 = dx * dx + dy * dy
    val t = if (len2 == 0.0) 0.0 else ((-ax * dx - ay * dy) / len2).coerceIn(0.0, 1.0)
    return Math.hypot(ax + t * dx, ay + t * dy)
}

private fun scanPolyline(p: GeoPoint, poly: List<GeoPoint>, from: Int, to: Int): Pair<Double, Int> {
    var best = Double.MAX_VALUE
    var bestIdx = from
    val end = minOf(to, poly.size - 1)
    for (i in from until end) {
        val d = segDistM(p, poly[i], poly[i + 1])
        if (d < best) {
            best = d
            bestIdx = i
        }
    }
    return Pair(best, bestIdx)
}

/** Distancia (m) del punto a la ruta y tramo más cercano. Busca cerca del último tramo; si no, en toda la ruta. */
private fun distToPolyline(p: GeoPoint, poly: List<GeoPoint>, hint: Int): Pair<Double, Int> {
    val lo = (hint - 120).coerceAtLeast(0)
    var r = scanPolyline(p, poly, lo, hint + 400)
    if (r.first > 120.0) r = scanPolyline(p, poly, 0, poly.size)
    return r
}

private fun polylineKm(poly: List<GeoPoint>): Double {
    var m = 0.0
    for (i in 0 until poly.size - 1) m += poly[i].distanceToAsDouble(poly[i + 1])
    return m / 1000.0
}

internal fun MainActivity.superviseGuide() {
    val guide = activeGuideRoutePoints
    if (guide.size < 2 || !TrackService.isTracking) {
        guideOffSinceMs = 0L
        guideArriveSinceMs = 0L
        return
    }
    val pt = TrackService.currentGeoPoint ?: return
    val now = System.currentTimeMillis()
    val speed = TrackService.currentSpeedKmh
    val dest = guide.last()

    if (guideLenRef !== guide) {
        guideLenRef = guide
        guideLenKm = polylineKm(guide)
        guideNearestIdx = 0
    }

    // ---- Llegada a B (solo se termina si estás parado; si sigues circulando, sigue grabando)
    val dB = pt.distanceToAsDouble(dest)
    val progressOk = TrackService.distanceKm >= minOf(0.3, guideLenKm * 0.5)
    if (dB <= 45.0 && progressOk && speed <= 5.0) {
        if (guideArriveSinceMs == 0L) {
            guideArriveSinceMs = now
        } else if (now - guideArriveSinceMs >= 8000L) {
            finishRouteAtDestination()
            return
        }
    } else {
        guideArriveSinceMs = 0L
    }

    // ---- Desvío de la ruta
    val (dRoute, idx) = distToPolyline(pt, guide, guideNearestIdx)
    guideNearestIdx = idx
    if (dRoute > 70.0 && speed >= 8.0 && dB > 150.0) {
        if (guideOffSinceMs == 0L) {
            guideOffSinceMs = now
        } else if (now - guideOffSinceMs >= 8000L && !guideRecalcBusy && now - guideLastRecalcMs > 30000L) {
            recalcGuideFromHere(pt, idx)
        }
    } else {
        guideOffSinceMs = 0L
    }
}

internal fun MainActivity.finishRouteAtDestination() {
    Toast.makeText(this, tr("🏁 Has llegado a tu destino: ruta finalizada", "🏁 You arrived: route finished"), Toast.LENGTH_LONG).show()
    activeGuideRoutePoints = emptyList()
    activeGuideCheckpoints = emptyList()
    guideArriveSinceMs = 0L
    guideOffSinceMs = 0L
    if (TrackService.isTracking) toggleTracking() // guarda el viaje y detiene el servicio
    showSection(currentSection)
    mapView?.invalidate()
}

private fun MainActivity.recalcGuideFromHere(pt: GeoPoint, idx: Int) {
    val old = activeGuideRoutePoints
    if (old.size < 2) return
    // Checkpoints que todavía quedan por delante en la ruta anterior
    val remaining = activeGuideCheckpoints.filter { cp -> distToPolyline(cp, old, 0).second >= idx - 3 }
    val waypoints = mutableListOf(pt)
    waypoints.addAll(remaining)
    waypoints.add(old.last())

    guideRecalcBusy = true
    guideLastRecalcMs = System.currentTimeMillis()
    Toast.makeText(this, tr("🔄 Fuera de ruta: recalculando...", "🔄 Off route: recalculating..."), Toast.LENGTH_SHORT).show()

    Thread {
        val newPts = fetchOsrmPolyline(waypoints)
        runOnUiThread {
            guideRecalcBusy = false
            if (newPts != null && newPts.size >= 2) {
                activeGuideRoutePoints = newPts
                activeGuideCheckpoints = remaining
                guideOffSinceMs = 0L
                guideNearestIdx = 0
                guideLenRef = null
                mapView?.invalidate()
                Toast.makeText(this, tr("🧭 Ruta recalculada", "🧭 Route recalculated"), Toast.LENGTH_SHORT).show()
            }
        }
    }.start()
}

/** Ruta OSRM por varios puntos. Devuelve null si falla (la guía anterior se mantiene). */
internal fun MainActivity.fetchOsrmPolyline(waypoints: List<GeoPoint>): List<GeoPoint>? {
    return try {
        val coords = waypoints.joinToString(";") { String.format(Locale.US, "%.6f,%.6f", it.longitude, it.latitude) }
        val url = "https://router.project-osrm.org/route/v1/driving/$coords?overview=full&geometries=geojson"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("User-Agent", packageName)
        }
        val root = JSONObject(conn.inputStream.bufferedReader().readText())
        val routes = root.optJSONArray("routes")
        if (routes == null || routes.length() == 0) return null
        val arr = routes.getJSONObject(0).getJSONObject("geometry").getJSONArray("coordinates")
        val out = ArrayList<GeoPoint>(arr.length())
        for (i in 0 until arr.length()) {
            val p = arr.getJSONArray(i)
            out.add(GeoPoint(p.getDouble(1), p.getDouble(0)))
        }
        out
    } catch (_: Exception) {
        null
    }
}

// =========================================================================================
// IMPORTAR UN DESTINO DESDE GOOGLE MAPS (Compartir -> RutaCost, o enlaces geo:)
// Android no deja leer la navegación activa de otra app, pero sí recibir el destino compartido:
// RutaCost lo carga como punto B en el planificador y calcula la ruta con sus propios datos.
// =========================================================================================

private fun coordsFrom(s: String): GeoPoint? {
    val patterns = listOf(
        "!3d(-?\\d+\\.\\d+)!4d(-?\\d+\\.\\d+)",
        "geo:(-?\\d+\\.\\d+),(-?\\d+\\.\\d+)",
        "[?&](?:destination|daddr|q|query|ll)=(-?\\d+\\.\\d+)(?:,|%2C)(-?\\d+\\.\\d+)",
        "@(-?\\d+\\.\\d+),(-?\\d+\\.\\d+)"
    )
    for (p in patterns) {
        val m = Regex(p).find(s) ?: continue
        val lat = m.groupValues[1].toDoubleOrNull() ?: continue
        val lon = m.groupValues[2].toDoubleOrNull() ?: continue
        if (Math.abs(lat) <= 90.0 && Math.abs(lon) <= 180.0) return GeoPoint(lat, lon)
    }
    return null
}

private fun placeNameFromUrl(url: String): String? {
    val decoded = try { URLDecoder.decode(url, "UTF-8") } catch (_: Exception) { url }
    val m = Regex("/maps/(?:place|dir)/([^@?]+)").find(decoded)
    val seg = m?.groupValues?.get(1)?.split("/")?.lastOrNull { it.isNotBlank() && !it.startsWith("data=") }
    return seg?.replace('+', ' ')?.trim()?.takeIf { it.length > 2 }
}

internal fun MainActivity.handleIncomingIntent(intent: Intent?) {
    if (intent == null) return
    val text: String? = when (intent.action) {
        Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
        Intent.ACTION_VIEW -> intent.dataString
        else -> null
    }
    if (text.isNullOrBlank()) return
    intent.action = Intent.ACTION_MAIN // evita procesarlo dos veces
    importSharedDestination(text)
}

internal fun MainActivity.importSharedDestination(raw: String) {
    Toast.makeText(this, tr("📥 Importando destino...", "📥 Importing destination..."), Toast.LENGTH_SHORT).show()
    Thread {
        var pt: GeoPoint? = coordsFrom(raw)
        var query: String? = null

        if (pt == null) {
            val url = Regex("https?://\\S+").find(raw)?.value
            if (url != null) {
                try {
                    // Los enlaces cortos de Maps redirigen al enlace completo, que sí lleva las coordenadas
                    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = true
                        requestMethod = "GET"
                        connectTimeout = 8000
                        readTimeout = 8000
                        setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) RutaCost")
                    }
                    conn.connect()
                    val finalUrl = conn.url.toString()
                    conn.disconnect()
                    val decoded = try { URLDecoder.decode(finalUrl, "UTF-8") } catch (_: Exception) { finalUrl }
                    pt = coordsFrom(decoded)
                    if (pt == null) query = placeNameFromUrl(finalUrl)
                } catch (_: Exception) {
                }
            }
            if (pt == null && query == null) {
                query = raw.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("http") }
            }
        }

        val finalPt = pt
        val finalQuery = query
        runOnUiThread {
            if (finalPt != null) {
                applySharedDestination(finalPt)
            } else if (!finalQuery.isNullOrBlank()) {
                searchAddressLocations(finalQuery) { results ->
                    runOnUiThread {
                        val first = results.firstOrNull()
                        if (first != null) applySharedDestination(GeoPoint(first.lat, first.lon))
                        else Toast.makeText(this, tr("No pude localizar ese destino", "Couldn't locate that destination"), Toast.LENGTH_LONG).show()
                    }
                }
            } else {
                Toast.makeText(this, tr("No pude leer el destino compartido", "Couldn't read the shared destination"), Toast.LENGTH_LONG).show()
            }
        }
    }.start()
}

private fun MainActivity.applySharedDestination(dest: GeoPoint) {
    plannerDestPt = dest
    plannerOriginPt = currentUserGeoPoint ?: TrackService.currentGeoPoint ?: plannerOriginPt
    plannerCheckpoints.clear()
    plannerMapTapMode = 0
    openPlannerSubscreen()
    calculatePlannedRouteOsrm()
    Toast.makeText(this, tr("📥 Destino importado de Maps", "📥 Destination imported from Maps"), Toast.LENGTH_SHORT).show()
}
