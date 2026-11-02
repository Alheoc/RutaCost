package com.tracker.rutas

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.media.MediaBrowserServiceCompat
import org.json.JSONArray
import java.util.Locale

class RutaCostMediaService : MediaBrowserServiceCompat() {

    private lateinit var mediaSession: MediaSessionCompat
    private val handler = Handler(Looper.getMainLooper())
    
    private var lastRenderKey = ""
    private var cachedBitmap: Bitmap? = null

    private val ticker = object : Runnable {
        override fun run() {
            updateCarState()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate() {
        super.onCreate()

        // IMPORTANTE: Se elimina FLAG_HANDLES_MEDIA_BUTTONS.
        // Solo se gestionan comandos de transporte táctiles de la UI, dejando el volante libre para la música.
        mediaSession = MediaSessionCompat(this, "RutaCostMediaSession").apply {
            setFlags(MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS)
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    handlePlayPause()
                }

                override fun onPause() {
                    handlePlayPause()
                }

                override fun onStop() {
                    stopTrackingRun()
                }

                override fun onCustomAction(action: String?, extras: Bundle?) {
                    if (action == "ACTION_STOP_RUN") {
                        stopTrackingRun()
                    }
                }
            })
            isActive = true
        }
        sessionToken = mediaSession.sessionToken
        handler.post(ticker)
    }

    private fun handlePlayPause() {
        val svc = Intent(this, TrackService::class.java)
        if (!TrackService.isTracking) {
            startTrackingRun()
        } else {
            TrackService.toggleManualPause()
        }
        updateCarState()
    }

    private fun startTrackingRun() {
        if (!TrackService.isTracking) {
            val svc = Intent(this, TrackService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(svc)
            } else {
                startService(svc)
            }
        }
    }

    private fun stopTrackingRun() {
        if (TrackService.isTracking) {
            stopService(Intent(this, TrackService::class.java))
            MainActivity.liveStageDeltaText = ""
            updateCarState()
        }
    }

    private fun updateCarState() {
        val isTracking = TrackService.isTracking
        val isPaused = TrackService.isPaused
        val speed = TrackService.currentSpeedKmh.toInt()
        val peak = TrackService.maxSpeedKmh.toInt()
        val dist = TrackService.distanceKm
        val sec = TrackService.activeDurationSec
        val avg = if (sec > 5) (dist / (sec / 3600.0)) else 0.0

        val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
        val cars = JSONArray(prefs.getString("cars_json", "[]"))
        val activeId = prefs.getLong("active_car_id", -1L)
        var carName = "Vehículo"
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

        val cons = prefs.getString("last_cons", estCons.toString())?.replace(',', '.')?.toDoubleOrNull() ?: estCons
        val price = prefs.getString("last_price", "1.55")?.replace(',', '.')?.toDoubleOrNull() ?: 1.55
        val cost = (dist / 100.0) * cons * price
        val delta = MainActivity.liveStageDeltaText

        val currentKey = "$speed|$peak|${String.format(Locale.US, "%.1f", dist)}|${String.format(Locale.US, "%.1f", cost)}|$delta|$isTracking|$isPaused"
        if (currentKey != lastRenderKey || cachedBitmap == null) {
            lastRenderKey = currentKey
            cachedBitmap = drawCockpitBitmap(speed, peak, avg, dist, cost, isBike, delta, isTracking, isPaused)
        }

        val status = when {
            !isTracking -> "Grabación lista"
            isPaused -> "⏸ En Pausa"
            delta.isNotEmpty() -> delta
            else -> "Grabando trayecto..."
        }

        val meta = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, "$speed km/h • $carName")
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, "Punta: $peak km/h | Med: ${String.format(Locale.US, "%.1f", avg)} km/h")
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, status)
            .putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, cachedBitmap)
            .putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, cachedBitmap)
            .build()
        mediaSession.setMetadata(meta)

        val actions = PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or PlaybackStateCompat.ACTION_STOP
        val state = when {
            !isTracking || isPaused -> PlaybackStateCompat.STATE_PAUSED
            else -> PlaybackStateCompat.STATE_PLAYING
        }

        val stateBuilder = PlaybackStateCompat.Builder()
            .setActions(actions)
            .setState(state, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 1.0f)

        if (isTracking) {
            val stopAction = PlaybackStateCompat.CustomAction.Builder(
                "ACTION_STOP_RUN",
                "Finalizar",
                R.drawable.ic_stop_auto
            ).build()
            stateBuilder.addCustomAction(stopAction)
        }

        mediaSession.setPlaybackState(stateBuilder.build())
    }

    private fun drawCockpitBitmap(
        spd: Int,
        peak: Int,
        avg: Double,
        dist: Double,
        cost: Double,
        isBike: Boolean,
        delta: String,
        tracking: Boolean,
        paused: Boolean
    ): Bitmap {
        val size = 320
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val bgPaint = Paint().apply { color = Color.parseColor("#070A12") }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bgPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f
            color = when {
                !tracking -> Color.parseColor("#1E293B")
                paused -> Color.parseColor("#F59E0B")
                else -> Color.parseColor("#10B981")
            }
        }
        canvas.drawRoundRect(RectF(4f, 4f, size - 4f, size - 4f), 24f, 24f, borderPaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }

        // 1. ZONA SUPERIOR: Delta en grande (solo si tramo activo)
        if (delta.isNotEmpty()) {
            val isGreen = delta.contains("-")
            textPaint.color = Color.parseColor(if (isGreen) "#10B981" else "#F43F5E")
            textPaint.textSize = 25f
            canvas.drawText(delta, size / 2f, 44f, textPaint)
        } else {
            textPaint.color = Color.parseColor(if (tracking) "#38BDF8" else "#64748B")
            textPaint.textSize = 15f
            val label = if (!tracking) "STANDBY" else if (paused) "PAUSA" else "TELEMETRÍA EN VIVO"
            canvas.drawText(label, size / 2f, 38f, textPaint)
        }

        // 2. CENTRO: Velocidad digital destacada
        textPaint.color = Color.parseColor("#F8FAFC")
        textPaint.textSize = 96f
        canvas.drawText("$spd", size / 2f, 148f, textPaint)

        textPaint.color = Color.parseColor("#38BDF8")
        textPaint.textSize = 18f
        canvas.drawText("KM/H", size / 2f, 176f, textPaint)

        // 3. ZONA MEDIA: Punta y Gasto
        textPaint.textSize = 21f
        textPaint.color = Color.parseColor("#F43F5E")
        canvas.drawText("📍 $peak km/h", size * 0.28f, 230f, textPaint)

        if (!isBike) {
            textPaint.color = Color.parseColor("#10B981")
            canvas.drawText("⛽ ${String.format(Locale.US, "%.2f", cost)} €", size * 0.72f, 230f, textPaint)
        }

        // 4. ZONA INFERIOR: Media y Distancia
        textPaint.color = Color.parseColor("#94A3B8")
        textPaint.textSize = 17f
        val bottomLine = "Med: ${String.format(Locale.US, "%.1f", avg)} km/h   •   ${String.format(Locale.US, "%.2f", dist)} km"
        canvas.drawText(bottomLine, size / 2f, 282f, textPaint)

        return bmp
    }

    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?): BrowserRoot {
        // DETECCIÓN AUTOMÁTICA DE ANDROID AUTO:
        // En cuanto el coche solicita la conexión, se inicia la ruta automáticamente si no está en marcha.
        if (!TrackService.isTracking) {
            startTrackingRun()
        }
        return BrowserRoot("rutacost_root", null)
    }

    override fun onLoadChildren(parentId: String, result: Result<MutableList<MediaBrowserCompat.MediaItem>>) {
        // Garantizar inicio de tracking si el sistema enlaza los elementos multimedia
        if (!TrackService.isTracking) {
            startTrackingRun()
        }

        val item = MediaBrowserCompat.MediaItem(
            android.support.v4.media.MediaDescriptionCompat.Builder()
                .setMediaId("rutacost_telemetry")
                .setTitle("RutaCost Telemetría")
                .setSubtitle("Panel digital activo")
                .build(),
            MediaBrowserCompat.MediaItem.FLAG_PLAYABLE
        )
        result.sendResult(mutableListOf(item))
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        mediaSession.release()
        super.onDestroy()
    }
}
