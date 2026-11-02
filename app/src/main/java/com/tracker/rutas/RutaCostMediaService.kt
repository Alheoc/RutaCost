package com.tracker.rutas

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.view.KeyEvent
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

                // Reenvío de mandos de volante a la app de música en segundo plano
                override fun onSkipToNext() {
                    forwardKeyToSystemMusic(KeyEvent.KEYCODE_MEDIA_NEXT)
                }

                override fun onSkipToPrevious() {
                    forwardKeyToSystemMusic(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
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

    /**
     * Envía la pulsación de pista siguiente/anterior al reproductor de música activo (Spotify, YT Music, etc.)
     */
    private fun forwardKeyToSystemMusic(keyCode: Int) {
        try {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val down = KeyEvent(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), KeyEvent.ACTION_DOWN, keyCode, 0)
            val up = KeyEvent(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, keyCode, 0)
            audioManager.dispatchMediaKeyEvent(down)
            audioManager.dispatchMediaKeyEvent(up)
        } catch (_: Exception) {}
    }

    private fun handlePlayPause() {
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

        // Clave de refresco
        val currentKey = "$speed|$peak|${String.format(Locale.US, "%.1f", dist)}|${String.format(Locale.US, "%.1f", cost)}|$delta|$isTracking|$isPaused"
        if (currentKey != lastRenderKey || cachedBitmap == null) {
            lastRenderKey = currentKey
            cachedBitmap = drawCockpitBitmap(speed, peak, avg, dist, cost, isBike, delta, isTracking, isPaused)
        }

        val status = when {
            !isTracking -> "Listo para iniciar"
            isPaused -> "⏸ En Pausa"
            delta.isNotEmpty() -> delta
            else -> "Grabando trayecto"
        }

        val meta = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, "$speed km/h • $carName")
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, "Punta: $peak km/h | Med: ${String.format(Locale.US, "%.1f", avg)} km/h")
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, status)
            .putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, cachedBitmap)
            .putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, cachedBitmap)
            .build()
        mediaSession.setMetadata(meta)

        // Habilitamos SKIP_TO_NEXT y PREVIOUS para capturarlos y pasarlos a Spotify
        val actions = PlaybackStateCompat.ACTION_PLAY or
                PlaybackStateCompat.ACTION_PAUSE or
                PlaybackStateCompat.ACTION_STOP or
                PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS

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

    /**
     * Renderizado en 800x800 px para aprovechar todo el contenedor asignado por Android Auto
     */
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
        val size = 800
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        // Fondo
        val bgPaint = Paint().apply { color = Color.parseColor("#080D1A") }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bgPaint)

        // Marco perimetral
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 14f
            color = when {
                !tracking -> Color.parseColor("#1E293B")
                paused -> Color.parseColor("#F59E0B")
                else -> Color.parseColor("#10B981")
            }
        }
        canvas.drawRoundRect(RectF(10f, 10f, size - 10f, size - 10f), 48f, 48f, borderPaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }

        // 1. ZONA SUPERIOR: Estado / Delta
        if (delta.isNotEmpty()) {
            val isGreen = delta.contains("-")
            textPaint.color = Color.parseColor(if (isGreen) "#10B981" else "#F43F5E")
            textPaint.textSize = 58f
            canvas.drawText(delta, size / 2f, 105f, textPaint)
        } else {
            textPaint.color = Color.parseColor(if (tracking) "#38BDF8" else "#64748B")
            textPaint.textSize = 38f
            val label = if (!tracking) "STANDBY" else if (paused) "EN PAUSA" else "TELEMETRÍA EN VIVO"
            canvas.drawText(label, size / 2f, 95f, textPaint)
        }

        // 2. CENTRO: Velocímetro digital
        textPaint.color = Color.parseColor("#FFFFFF")
        textPaint.textSize = 250f
        canvas.drawText("$spd", size / 2f, 380f, textPaint)

        textPaint.color = Color.parseColor("#38BDF8")
        textPaint.textSize = 42f
        canvas.drawText("KM/H", size / 2f, 450f, textPaint)

        // 3. ZONA MEDIA: Punta y Gasto
        textPaint.textSize = 50f
        textPaint.color = Color.parseColor("#F43F5E")
        canvas.drawText("📍 $peak km/h", size * 0.28f, 570f, textPaint)

        if (!isBike) {
            textPaint.color = Color.parseColor("#10B981")
            canvas.drawText("⛽ ${String.format(Locale.US, "%.2f", cost)} €", size * 0.72f, 570f, textPaint)
        }

        // 4. ZONA INFERIOR: Media y Distancia
        textPaint.color = Color.parseColor("#94A3B8")
        textPaint.textSize = 40f
        val bottomLine = "Med: ${String.format(Locale.US, "%.1f", avg)} km/h  •  ${String.format(Locale.US, "%.2f", dist)} km"
        canvas.drawText(bottomLine, size / 2f, 700f, textPaint)

        return bmp
    }

    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?): BrowserRoot {
        if (!TrackService.isTracking) {
            startTrackingRun()
        }
        return BrowserRoot("rutacost_root", null)
    }

    override fun onLoadChildren(parentId: String, result: Result<MutableList<MediaBrowserCompat.MediaItem>>) {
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
