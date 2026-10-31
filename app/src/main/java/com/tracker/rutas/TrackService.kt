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
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import org.osmdroid.util.GeoPoint

class TrackService : Service(), LocationListener {

    private lateinit var locationManager: LocationManager
    private var lastLocation: Location? = null

    companion object {
        var isTracking = false
        var startTimeMs = 0L
        var distanceKm = 0.0
        var currentSpeedKmh = 0.0
        var maxSpeedKmh = 0.0
        var currentGeoPoint: GeoPoint? = null
        val routePoints = mutableListOf<GeoPoint>()
        var onUpdate: (() -> Unit)? = null

        fun reset() {
            distanceKm = 0.0
            currentSpeedKmh = 0.0
            maxSpeedKmh = 0.0
            routePoints.clear()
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
            startTimeMs = System.currentTimeMillis()

            val notification = buildNotification("Iniciando GPS...", "0.00 km | Punta: 0 km/h")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(1, notification)
            }

            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                1000L,
                2f,
                this,
                Looper.getMainLooper()
            )
        }
        return START_STICKY
    }

    override fun onLocationChanged(loc: Location) {
        currentGeoPoint = GeoPoint(loc.latitude, loc.longitude)
        if (loc.accuracy > 35f) {
            onUpdate?.invoke()
            return
        }

        val speedKmh = if (loc.hasSpeed()) (loc.speed * 3.6) else 0.0
        currentSpeedKmh = if (speedKmh < 1.5) 0.0 else speedKmh

        if (currentSpeedKmh > maxSpeedKmh) {
            maxSpeedKmh = currentSpeedKmh
        }

        lastLocation?.let { prev ->
            val distMeters = prev.distanceTo(loc)
            if (distMeters >= 2.0f) {
                distanceKm += (distMeters / 1000.0)
                routePoints.add(GeoPoint(loc.latitude, loc.longitude))
                lastLocation = loc
            }
        } ?: run {
            routePoints.add(GeoPoint(loc.latitude, loc.longitude))
            lastLocation = loc
        }

        val notifManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notifManager.notify(
            1,
            buildNotification(
                "Grabando (${String.format("%.0f", currentSpeedKmh)} km/h)",
                "${String.format("%.2f", distanceKm)} km | Punta: ${String.format("%.0f", maxSpeedKmh)} km/h"
            )
        )

        onUpdate?.invoke()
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
        locationManager.removeUpdates(this)
        isTracking = false
        currentSpeedKmh = 0.0
        lastLocation = null
        onUpdate?.invoke()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
