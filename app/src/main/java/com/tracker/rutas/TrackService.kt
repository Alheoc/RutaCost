package com.tracker.rutas

import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import org.osmdroid.util.GeoPoint
import kotlin.math.abs
import kotlin.math.sqrt

class TrackService : Service(), LocationListener, SensorEventListener {

    private lateinit var locationManager: LocationManager
    private lateinit var sensorManager: SensorManager
    private var lastLocation: Location? = null
    private var lastLocationUpdateMs = 0L

    // Variables para cinemática GPS y validación cruzada de Fuerzas G
    private var prevKinLocation: Location? = null
    private var prevKinSpeedMs = 0.0
    private var prevKinBearing = 0.0f
    private var prevKinTimeMs = 0L
    private var gpsLonG = 0.0
    private var gpsLatG = 0.0

    // Filtro anti-falsos positivos por Giroscopio y ventana móvil de acelerómetro
    private var lastPhoneHandlingMs = 0L
    private val accelWindow = ArrayDeque<Pair<Long, Double>>()
    private var filteredSensorG = 0.0

    // Variables de interpolación para 0-100, 60-100 y 80-120 km/h
    private var prevSpeedSampleKmh = 0.0
    private var prevSpeedSampleMs = 0L
    private var start0to100Ms = -1L
    private var start60to100Ms = -1L
    private var start80to120Ms = -1L
    private var startLaunchMs = -1L
    private var startLaunchDistKm = -1.0
    private var prevDistSampleKm = 0.0
    private var prevDistSampleMs = 0L
    private var recorded400mThisLaunch = false
    private var recorded1000mThisLaunch = false
    private var fusedSpeedKmh = 0.0
    private var lastFusionTickMs = 0L

    // Buffer ligero de fixes GPS puros (reloj monotónico del chip) para doble verificación A->B
    private data class GpsFixSample(val timeMs: Long, val speedKmh: Double, val distKm: Double, val lat: Double, val lon: Double)
    private val gpsPullWindow = ArrayDeque<GpsFixSample>()

    // Buffer de suavizado de altitud GPS (5 muestras)
    private val altitudeWindow = ArrayDeque<Double>()

    private val tickHandler = Handler(Looper.getMainLooper())
    private val tickRunnable = object : Runnable {
        override fun run() {
            if (isTracking) {
                processSecondTick()
                tickHandler.postDelayed(this, 1000)
            }
        }
    }

    companion object {
        var isTracking = false
        var isPaused = false
        var isAutoPaused = false
        var activeDurationSec = 0L
        var stationarySec = 0
        var movingResumeSec = 0

        var distanceKm = 0.0
        var currentSpeedKmh = 0.0
        var maxSpeedKmh = 0.0
        var maxSpeedPoint: GeoPoint? = null
        var currentGeoPoint: GeoPoint? = null
        var currentAltitudeM = 0.0

        val routePoints = mutableListOf<GeoPoint>()
        val routeSpeeds = mutableListOf<Double>()
        val routeAltitudes = mutableListOf<Double>()
        val routeTimestamps = mutableListOf<Long>()
        val routeBearings = mutableListOf<Float>()

        // Prestaciones y Fuerzas G máximas de la ruta activa
        var maxLatG = 0.0
        var maxBrakeG = 0.0
        var maxAccelG = 0.0
        var currentTotalG = 0.0

        var best0to100Sec = 0.0
        var best60to100Sec = 0.0
        var best80to120Sec = 0.0
        var best0to400mSec = 0.0
        var best0to1000mSec = 0.0

        var onUpdate: (() -> Unit)? = null

        fun reset() {
            isPaused = false
            isAutoPaused = false
            activeDurationSec = 0L
            stationarySec = 0
            movingResumeSec = 0
            distanceKm = 0.0
            currentSpeedKmh = 0.0
            maxSpeedKmh = 0.0
            maxSpeedPoint = null
            currentAltitudeM = 0.0
            routePoints.clear()
            routeSpeeds.clear()
            routeAltitudes.clear()
            routeTimestamps.clear()
            routeBearings.clear()

            maxLatG = 0.0
            maxBrakeG = 0.0
            maxAccelG = 0.0
            currentTotalG = 0.0
            best0to100Sec = 0.0
            best60to100Sec = 0.0
            best80to120Sec = 0.0
            best0to400mSec = 0.0
            best0to1000mSec = 0.0
        }

        fun toggleManualPause() {
            if (!isTracking) return
            if (isPaused) {
                isPaused = false
                isAutoPaused = false
                stationarySec = 0
                movingResumeSec = 0
            } else {
                isPaused = true
                isAutoPaused = false
                movingResumeSec = 0
            }
            onUpdate?.invoke()
        }
    }

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        createNotificationChannel()
    }

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!isTracking) {
            reset()
            isTracking = true
            lastLocationUpdateMs = SystemClock.elapsedRealtime()
            prevKinLocation = null
            prevSpeedSampleMs = 0L
            start0to100Ms = -1L
            start60to100Ms = -1L
            start80to120Ms = -1L
            startLaunchMs = -1L
            startLaunchDistKm = -1.0
            prevDistSampleKm = 0.0
            prevDistSampleMs = 0L
            recorded400mThisLaunch = false
            recorded1000mThisLaunch = false
            altitudeWindow.clear()
            accelWindow.clear()
            gpsPullWindow.clear()

            val notification = buildNotification("Iniciando GPS...", "0.00 km | Punta: 0 km/h")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(1, notification)
            }

            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                0L,
                0f,
                this,
                Looper.getMainLooper()
            )
            registerInertialSensors()
            tickHandler.post(tickRunnable)
        }
        return START_STICKY
    }

    private fun registerInertialSensors() {
        try {
            sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)?.let {
                sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
            }
            sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let {
                sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
            }
        } catch (_: Exception) {}
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || !isTracking || isPaused) return
        val now = SystemClock.elapsedRealtime()

        if (event.sensor.type == Sensor.TYPE_GYROSCOPE) {
            val wx = event.values[0]
            val wy = event.values[1]
            val wz = event.values[2]
            val omega = sqrt((wx * wx + wy * wy + wz * wz).toDouble())
            // Si el móvil rota bruscamente (> 1.15 rad/s), se está manipulando o resbalando: veto de 2.2 segundos
            if (omega > 1.15) {
                lastPhoneHandlingMs = now
                accelWindow.clear()
                filteredSensorG = 0.0
            }
        } else if (event.sensor.type == Sensor.TYPE_LINEAR_ACCELERATION) {
            if (now - lastPhoneHandlingMs < 2200L) {
                filteredSensorG = 0.0
                return
            }
            val ax = event.values[0].toDouble()
            val ay = event.values[1].toDouble()
            val az = event.values[2].toDouble()
            val rawG = sqrt(ax * ax + ay * ay + az * az) / 9.80665

            // Descartar golpes secos instantáneos (> 2.2 G en un solo tick)
            if (rawG > 2.2) return

            accelWindow.addLast(now to rawG)
            while (accelWindow.isNotEmpty() && now - accelWindow.first().first > 550L) {
                accelWindow.removeFirst()
            }
            // Exigir al menos 6 muestras sostenidas durante > 350 ms para evitar baches
            if (accelWindow.size >= 6 && (now - accelWindow.first().first) >= 350L) {
                filteredSensorG = accelWindow.map { it.second }.average()
            } else {
                filteredSensorG = 0.0
            }

            // Integración ligera de velocidad entre fixes GPS (descontando G lateral en curvas/rotondas)
            if (lastFusionTickMs > 0L && now > lastFusionTickMs && (now - lastFusionTickMs) <= 250L && (now - lastLocationUpdateMs) <= 1200L) {
                val dtS = (now - lastFusionTickMs) / 1000.0
                // Solo integramos aceleración longitudinal si el coche va recto (gpsLatG < 0.20G)
                // y descontamos la componente lateral del módulo total del acelerómetro
                val pureLonSensorG = sqrt((filteredSensorG * filteredSensorG - gpsLatG * gpsLatG).coerceAtLeast(0.0))
                if (gpsLatG < 0.20 && pureLonSensorG > 0.08 && abs(gpsLonG) > 0.05) {
                    val signLon = if (gpsLonG >= 0.0) 1.0 else -1.0
                    // Acotar la aceleración integrada para evitar picos irreales por baches
                    val cappedLonG = pureLonSensorG.coerceAtMost(abs(gpsLonG) + 0.25)
                    val accelMs2 = signLon * cappedLonG * 9.80665
                    val nextSpd = (fusedSpeedKmh + accelMs2 * dtS * 3.6).coerceIn(0.0, 380.0)
                    fusedSpeedKmh = nextSpd
                    if (nextSpd > currentSpeedKmh && (now - lastLocationUpdateMs) in 80..900) {
                        currentSpeedKmh = nextSpd
                        if (currentSpeedKmh > maxSpeedKmh) {
                            maxSpeedKmh = currentSpeedKmh
                            currentGeoPoint?.let { maxSpeedPoint = it }
                        }
                        updateAccelerationBenchmarks(currentSpeedKmh, now)
                    }
                }
            }
            lastFusionTickMs = now
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun processSecondTick() {
        if (SystemClock.elapsedRealtime() - lastLocationUpdateMs > 4000L) {
            currentSpeedKmh = 0.0
            gpsLatG = 0.0
            gpsLonG = 0.0
        }

        if (!isPaused) {
            activeDurationSec++
            if (currentSpeedKmh < 2.0) {
                stationarySec++
                if (stationarySec >= 180) {
                    isPaused = true
                    isAutoPaused = true
                    movingResumeSec = 0
                    updateForegroundNotification()
                }
            } else {
                stationarySec = 0
            }
        } else if (isAutoPaused) {
            // Solo la AUTO-PAUSA se reanuda sola al volver a moverse.
            // Una pausa manual decidida por el usuario NUNCA se desactiva sola.
            if (currentSpeedKmh >= 3.0) {
                movingResumeSec++
                if (movingResumeSec >= 10) {
                    isPaused = false
                    isAutoPaused = false
                    stationarySec = 0
                    movingResumeSec = 0
                    activeDurationSec += 10
                    updateForegroundNotification()
                }
            } else {
                movingResumeSec = 0
            }
        }
        onUpdate?.invoke()
    }

    override fun onLocationChanged(loc: Location) {
        val pt = GeoPoint(loc.latitude, loc.longitude)
        currentGeoPoint = pt
        // Reloj nativo del chip GPS (elimina jitter de entrega de Android)
        val nowMs = if (loc.elapsedRealtimeNanos > 0L) (loc.elapsedRealtimeNanos / 1_000_000L) else SystemClock.elapsedRealtime()
        lastLocationUpdateMs = SystemClock.elapsedRealtime()

        if (loc.accuracy > 35f) {
            onUpdate?.invoke()
            return
        }

        val rawSpeedKmh = if (loc.hasSpeed()) (loc.speed * 3.6) else 0.0
        val cleanGpsSpd = if (rawSpeedKmh < 1.8) 0.0 else rawSpeedKmh
        currentSpeedKmh = cleanGpsSpd
        fusedSpeedKmh = cleanGpsSpd
        lastFusionTickMs = nowMs

        // Suavizado de altitud GPS (media móvil de 5 puntos)
        if (loc.hasAltitude()) {
            altitudeWindow.addLast(loc.altitude)
            if (altitudeWindow.size > 5) altitudeWindow.removeFirst()
            currentAltitudeM = altitudeWindow.average()
        }

        if (!isPaused) {
            if (currentSpeedKmh > maxSpeedKmh) {
                maxSpeedKmh = currentSpeedKmh
                maxSpeedPoint = pt
            }

            // 1. Cálculo de Tiempos de Aceleración y Recuperación (0-100, 60-100, 80-120)
            updateAccelerationBenchmarks(currentSpeedKmh, nowMs)

            // 2. Cálculo de Fuerzas G con Validación Cruzada (Cinemática GPS + Sensor Inercial)
            updateCrossValidatedGForces(loc, currentSpeedKmh / 3.6, nowMs)

            lastLocation?.let { prev ->
                val distMeters = prev.distanceTo(loc)
                if (distMeters >= 2.0f) {
                    distanceKm += (distMeters / 1000.0)
                    updateDistanceBenchmarks(currentSpeedKmh, distanceKm, nowMs)
                    routePoints.add(pt)
                    routeSpeeds.add(currentSpeedKmh)
                    routeAltitudes.add(currentAltitudeM)
                    routeTimestamps.add(nowMs)
                    routeBearings.add(if (loc.hasBearing()) loc.bearing else -1f)
                    if (maxSpeedPoint == null) maxSpeedPoint = pt
                    lastLocation = loc
                }
            } ?: run {
                routePoints.add(pt)
                routeSpeeds.add(currentSpeedKmh)
                routeAltitudes.add(currentAltitudeM)
                routeTimestamps.add(nowMs)
                routeBearings.add(if (loc.hasBearing()) loc.bearing else -1f)
                if (maxSpeedPoint == null) maxSpeedPoint = pt
                lastLocation = loc
            }

            // Guardar fix GPS puro para doble verificación A->B (ventana móvil de 35 s)
            gpsPullWindow.addLast(GpsFixSample(nowMs, cleanGpsSpd, distanceKm, loc.latitude, loc.longitude))
            while (gpsPullWindow.isNotEmpty() && nowMs - gpsPullWindow.first().timeMs > 35_000L) {
                gpsPullWindow.removeFirst()
            }
        } else {
            lastLocation = loc
        }

        updateForegroundNotification()
        onUpdate?.invoke()
    }

    private fun updateAccelerationBenchmarks(spdKmh: Double, nowMs: Long) {
        if (prevSpeedSampleMs == 0L) {
            prevSpeedSampleKmh = spdKmh
            prevSpeedSampleMs = nowMs
            if (spdKmh < 3.5) start0to100Ms = nowMs
            return
        }

        val dtMs = (nowMs - prevSpeedSampleMs).coerceAtLeast(1L)

        // Si nos detenemos o bajamos de 3.5 km/h, rearmamos la salida de 0-100 km/h
        if (spdKmh < 3.5) {
            start0to100Ms = nowMs
        } else if (prevSpeedSampleKmh < 3.5 && spdKmh >= 3.5) {
            val ratio = ((3.5 - prevSpeedSampleKmh) / (spdKmh - prevSpeedSampleKmh).coerceAtLeast(0.1)).coerceIn(0.0, 1.0)
            start0to100Ms = prevSpeedSampleMs + (ratio * dtMs).toLong()
        }

        // Cruce por 60 km/h en subida
        if (spdKmh < 58.0) {
            start60to100Ms = -1L
        } else if (prevSpeedSampleKmh < 60.0 && spdKmh >= 60.0) {
            val ratio = ((60.0 - prevSpeedSampleKmh) / (spdKmh - prevSpeedSampleKmh).coerceAtLeast(0.1)).coerceIn(0.0, 1.0)
            start60to100Ms = prevSpeedSampleMs + (ratio * dtMs).toLong()
        }

        // Cruce por 80 km/h en subida
        if (spdKmh < 78.0) {
            start80to120Ms = -1L
        } else if (prevSpeedSampleKmh < 80.0 && spdKmh >= 80.0) {
            val ratio = ((80.0 - prevSpeedSampleKmh) / (spdKmh - prevSpeedSampleKmh).coerceAtLeast(0.1)).coerceIn(0.0, 1.0)
            start80to120Ms = prevSpeedSampleMs + (ratio * dtMs).toLong()
        }

        // Meta 100 km/h (para 0-100 y 60-100)
        if (prevSpeedSampleKmh < 100.0 && spdKmh >= 100.0) {
            val ratio = ((100.0 - prevSpeedSampleKmh) / (spdKmh - prevSpeedSampleKmh).coerceAtLeast(0.1)).coerceIn(0.0, 1.0)
            val cross100Ms = prevSpeedSampleMs + (ratio * dtMs).toLong()

            if (start0to100Ms > 0L) {
                val rawSec = (cross100Ms - start0to100Ms) / 1000.0
                val verified = verifySpeedPullAB(start0to100Ms, cross100Ms, rawSec, 3.5, 100.0)
                if (verified != null && verified in 2.2..28.0) {
                    if (best0to100Sec == 0.0 || verified < best0to100Sec) best0to100Sec = verified
                }
                start0to100Ms = -1L
            }

            if (start60to100Ms > 0L) {
                val rawSec = (cross100Ms - start60to100Ms) / 1000.0
                val verified = verifySpeedPullAB(start60to100Ms, cross100Ms, rawSec, 60.0, 100.0)
                if (verified != null && verified in 1.0..20.0) {
                    if (best60to100Sec == 0.0 || verified < best60to100Sec) best60to100Sec = verified
                }
                start60to100Ms = -1L
            }
        }

        // Meta 120 km/h (para 80-120)
        if (prevSpeedSampleKmh < 120.0 && spdKmh >= 120.0) {
            val ratio = ((120.0 - prevSpeedSampleKmh) / (spdKmh - prevSpeedSampleKmh).coerceAtLeast(0.1)).coerceIn(0.0, 1.0)
            val cross120Ms = prevSpeedSampleMs + (ratio * dtMs).toLong()

            if (start80to120Ms > 0L) {
                val rawSec = (cross120Ms - start80to120Ms) / 1000.0
                val verified = verifySpeedPullAB(start80to120Ms, cross120Ms, rawSec, 80.0, 120.0)
                if (verified != null && verified in 1.2..25.0) {
                    if (best80to120Sec == 0.0 || verified < best80to120Sec) best80to120Sec = verified
                }
                start80to120Ms = -1L
            }
        }

        prevSpeedSampleKmh = spdKmh
        prevSpeedSampleMs = nowMs
    }

    /**
     * Doble verificación A->B post-lanzada:
     * Contrasta el tiempo en tiempo real contra los fixes GPS puros (reloj del chip)
     * y la distancia real recorrida entre el punto A (salida) y el punto B (meta).
     */
    private fun verifySpeedPullAB(
        startMs: Long,
        endMs: Long,
        rawSec: Double,
        vStartKmh: Double,
        vEndKmh: Double
    ): Double? {
        if (rawSec <= 0.5) return null
        val samples = gpsPullWindow.toList()
        if (samples.size < 3) return rawSec

        // 1. Recalcular tiempo puro GPS por interpolación entre fixes
        var gpsStartMs = -1L
        var gpsEndMs = -1L
        var distAtStartKm = -1.0
        var distAtEndKm = -1.0

        for (i in 1 until samples.size) {
            val a = samples[i - 1]
            val b = samples[i]
            if (b.timeMs < startMs - 1500L) continue
            val dt = (b.timeMs - a.timeMs).coerceAtLeast(1L)

            if (a.speedKmh < vStartKmh && b.speedKmh >= vStartKmh) {
                val r = ((vStartKmh - a.speedKmh) / (b.speedKmh - a.speedKmh).coerceAtLeast(0.1)).coerceIn(0.0, 1.0)
                gpsStartMs = a.timeMs + (r * dt).toLong()
                distAtStartKm = a.distKm + r * (b.distKm - a.distKm)
            }
            if (gpsStartMs > 0L && a.speedKmh < vEndKmh && b.speedKmh >= vEndKmh) {
                val r = ((vEndKmh - a.speedKmh) / (b.speedKmh - a.speedKmh).coerceAtLeast(0.1)).coerceIn(0.0, 1.0)
                gpsEndMs = a.timeMs + (r * dt).toLong()
                distAtEndKm = a.distKm + r * (b.distKm - a.distKm)
                break
            }
        }

        if (gpsStartMs > 0L && gpsEndMs > gpsStartMs) {
            val gpsSec = (gpsEndMs - gpsStartMs) / 1000.0
            // 2. Comprobar coherencia física con la distancia real A->B
            val distABKm = (distAtEndKm - distAtStartKm).coerceAtLeast(0.0)
            if (distABKm > 0.01 && gpsSec > 0.5) {
                val avgSpdAB = distABKm / (gpsSec / 3600.0)
                val minPlausible = if (vStartKmh < 10.0) 32.0 else vStartKmh * 0.85
                val maxPlausible = vEndKmh * 1.12
                if (avgSpdAB !in minPlausible..maxPlausible) {
                    // Descartar falso positivo (salto de satélite en túnel/puente o pico irreal)
                    return null
                }
            }
            // 3. Si el tiempo en vivo con acelerómetro se desvió > 0.35s del GPS puro, priorizar GPS puro
            return if (abs(rawSec - gpsSec) > 0.35) gpsSec else (rawSec * 0.4 + gpsSec * 0.6)
        }
        return rawSec
    }

    private fun updateDistanceBenchmarks(spdKmh: Double, curDistKm: Double, nowMs: Long) {
        if (spdKmh < 3.5) {
            startLaunchMs = nowMs
            startLaunchDistKm = curDistKm
            recorded400mThisLaunch = false
            recorded1000mThisLaunch = false
            prevDistSampleKm = curDistKm
            prevDistSampleMs = nowMs
            return
        }
        if (startLaunchMs > 0L && startLaunchDistKm >= 0.0 && prevDistSampleMs > 0L) {
            val prevDeltaM = (prevDistSampleKm - startLaunchDistKm) * 1000.0
            val curDeltaM = (curDistKm - startLaunchDistKm) * 1000.0
            val dtMs = (nowMs - prevDistSampleMs).coerceAtLeast(1L)

            if (!recorded400mThisLaunch && prevDeltaM < 400.0 && curDeltaM >= 400.0) {
                val ratio = ((400.0 - prevDeltaM) / (curDeltaM - prevDeltaM).coerceAtLeast(0.1)).coerceIn(0.0, 1.0)
                val crossMs = prevDistSampleMs + (ratio * dtMs).toLong()
                val sec400 = (crossMs - startLaunchMs) / 1000.0
                if (sec400 in 6.0..60.0) {
                    if (best0to400mSec == 0.0 || sec400 < best0to400mSec) best0to400mSec = sec400
                }
                recorded400mThisLaunch = true
            }

            if (!recorded1000mThisLaunch && prevDeltaM < 1000.0 && curDeltaM >= 1000.0) {
                val ratio = ((1000.0 - prevDeltaM) / (curDeltaM - prevDeltaM).coerceAtLeast(0.1)).coerceIn(0.0, 1.0)
                val crossMs = prevDistSampleMs + (ratio * dtMs).toLong()
                val sec1000 = (crossMs - startLaunchMs) / 1000.0
                if (sec1000 in 12.0..120.0) {
                    if (best0to1000mSec == 0.0 || sec1000 < best0to1000mSec) best0to1000mSec = sec1000
                }
                recorded1000mThisLaunch = true
            }
        }
        prevDistSampleKm = curDistKm
        prevDistSampleMs = nowMs
    }

    private fun updateCrossValidatedGForces(loc: Location, speedMs: Double, nowMs: Long) {
        if (prevKinTimeMs > 0L && nowMs > prevKinTimeMs) {
            val dtSec = (nowMs - prevKinTimeMs) / 1000.0
            if (dtSec in 0.25..3.0 && loc.accuracy <= 20f && speedMs >= 2.2) {
                // G Longitudinal por derivada de velocidad GPS
                val dv = speedMs - prevKinSpeedMs
                val rawLonG = (dv / dtSec) / 9.80665

                // G Lateral por fuerza centrípeta (v * dTheta/dt)
                var rawLatG = 0.0
                if (loc.hasBearing() && prevKinLocation?.hasBearing() == true && speedMs >= 4.0) {
                    var dHeading = loc.bearing - prevKinBearing
                    while (dHeading > 180f) dHeading -= 360f
                    while (dHeading < -180f) dHeading += 360f
                    val omegaRad = Math.toRadians(abs(dHeading).toDouble()) / dtSec
                    rawLatG = (speedMs * omegaRad) / 9.80665
                }

                // Fusión con acelerómetro filtrado (solo si es coherente con la cinemática del vehículo)
                val gpsMag = sqrt(rawLonG * rawLonG + rawLatG * rawLatG)
                val sensorBoost = if (filteredSensorG > 0.08 && gpsMag > 0.08 && abs(filteredSensorG - gpsMag) <= 0.45) {
                    (filteredSensorG * 0.30 + gpsMag * 0.70) / gpsMag.coerceAtLeast(0.01)
                } else {
                    1.0
                }

                gpsLonG = (rawLonG * sensorBoost).coerceIn(-1.45, 1.35)
                gpsLatG = (rawLatG * sensorBoost).coerceIn(0.0, 1.50)
                currentTotalG = sqrt(gpsLonG * gpsLonG + gpsLatG * gpsLatG)

                if (gpsLatG > maxLatG) maxLatG = gpsLatG
                if (gpsLonG > 0.0 && gpsLonG > maxAccelG) maxAccelG = gpsLonG
                if (gpsLonG < 0.0 && abs(gpsLonG) > maxBrakeG) maxBrakeG = abs(gpsLonG)
            }
        }

        prevKinLocation = loc
        prevKinSpeedMs = speedMs
        if (loc.hasBearing()) prevKinBearing = loc.bearing
        prevKinTimeMs = nowMs
    }

    private fun updateForegroundNotification() {
        val statusTitle = when {
            isAutoPaused -> "⏸ Auto-Pausa (+3 min parado)"
            isPaused -> "⏸ Ruta en Pausa"
            else -> "Grabando (${String.format("%.0f", currentSpeedKmh)} km/h)"
        }
        val notifManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notifManager.notify(
            1,
            buildNotification(
                statusTitle,
                "${String.format("%.2f", distanceKm)} km | Punta: ${String.format("%.0f", maxSpeedKmh)} km/h"
            )
        )
    }

    private fun buildNotification(title: String, content: String): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, "rutacost_channel")
            .setContentTitle(title)
            .setContentText(content)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "rutacost_channel",
                "Grabación de Ruta GPS",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        tickHandler.removeCallbacks(tickRunnable)
        locationManager.removeUpdates(this)
        try { sensorManager.unregisterListener(this) } catch (_: Exception) {}
        isTracking = false
        isPaused = false
        isAutoPaused = false
        currentSpeedKmh = 0.0
        lastLocation = null
        onUpdate?.invoke()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
