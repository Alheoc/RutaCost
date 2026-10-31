package com.tracker.rutas

import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import org.osmdroid.util.GeoPoint

class TrackService : Service(), LocationListener {

    private lateinit var locationManager: LocationManager
    private var lastLocation: Location? = null
    private var lastLocationUpdateMs = 0L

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
        val routePoints = mutableListOf<GeoPoint>()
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
            routePoints.clear()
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
        createNotificationChannel()
    }

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!isTracking) {
            reset()
            isTracking = true
            lastLocationUpdateMs = System.currentTimeMillis()

            val notification = buildNotification("Iniciando GPS...", "0.00 km | Punta: 0 km/h")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(1, notification)
            }

            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                1000L,
                1f,
                this,
                Looper.getMainLooper()
            )
            tickHandler.post(tickRunnable)
        }
        return START_STICKY
    }

    private fun processSecondTick() {
        // Si hace más de 4 segundos que el chip GPS no reporta movimiento, velocidad = 0
        if (System.currentTimeMillis() - lastLocationUpdateMs > 4000L) {
            currentSpeedKmh = 0.0
        }

        if (!isPaused) {
            activeDurationSec++
            if (currentSpeedKmh < 2.0) {
                stationarySec++
                if (stationarySec >= 180) { // +3 minutos parado -> Auto-Pausa
                    isPaused = true
                    isAutoPaused = true
                    movingResumeSec = 0
                    updateForegroundNotification()
                }
            } else {
                stationarySec = 0
            }
        } else {
            // En pausa: si detecta movimiento continuo durante 10 segundos, reanuda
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
        lastLocationUpdateMs = System.currentTimeMillis()

        if (loc.accuracy > 35f) {
            onUpdate?.invoke()
            return
        }

        val rawSpeedKmh = if (loc.hasSpeed()) (loc.speed * 3.6) else 0.0
        currentSpeedKmh = if (rawSpeedKmh < 1.8) 0.0 else rawSpeedKmh

        if (!isPaused) {
            if (currentSpeedKmh > maxSpeedKmh) {
                maxSpeedKmh = currentSpeedKmh
                maxSpeedPoint = pt
            }

            lastLocation?.let { prev ->
                val distMeters = prev.distanceTo(loc)
                if (distMeters >= 2.0f) {
                    distanceKm += (distMeters / 1000.0)
                    routePoints.add(pt)
                    if (maxSpeedPoint == null) maxSpeedPoint = pt
                    lastLocation = loc
                }
            } ?: run {
                routePoints.add(pt)
                if (maxSpeedPoint == null) maxSpeedPoint = pt
                lastLocation = loc
            }
        } else {
            lastLocation = loc
        }

        updateForegroundNotification()
        onUpdate?.invoke()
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
                "${String.format("\%.2f", distanceKm)} km \vert{} Punta: ${String.format("%.0f", maxSpeedKmh)} km/h"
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
        isTracking = false
        isPaused = false
        isAutoPaused = false
        currentSpeedKmh = 0.0
        lastLocation = null
        onUpdate?.invoke()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}Intent?): IBinder? = null
}
