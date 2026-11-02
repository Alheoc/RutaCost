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
        var isBike = false
        var estCons = 6.8

        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            if (c.getLong("id") == activeId) {
                isBike = c.optString("type", "car") == "bike"
                estCons = c.optDouble("estConsumption", 6.8)
                break
            }
        }

        val cons = prefs.getString("last_cons", estCons.toString())?.replace(',', '.')?.toDoubleOrNull() ?: estCons
        val price = prefs.getString("last_price", "1.55")?.replace(',', '.')?.toDoubleOrNull() ?: 1.55
        val cost = (dist / 100.0) * cons * price
        val delta = MainActivity.liveStageDeltaText

        // Solo redibuja la carátula cuando cambia velocidad, delta o estado
        val currentKey = "$speed|$delta|$isTracking|$isPaused"
        if (currentKey != lastRenderKey || cachedBitmap == null) {
            lastRenderKey = currentKey
            cachedBitmap = drawGiantCockpitBitmap(speed, delta, isTracking, isPaused)
        }

        val costStr = if (isBike) "" else "  •  ⛽ ${String.format(Locale.US, "%.2f", cost)} €"
        val distStr = "${String.format(Locale.US, "%.2f", dist)} km"

        // TÍTULO GIGANTE IZQUIERDO: Si hay tramo activo, muestra el Delta en grande; si no, Distancia + Coste
        val mainTitle = when {
            !isTracking -> "Ruta finalizada • Pulsa Play"
            isPaused -> "⏸ EN PAUSA • $distStr$costStr"
            delta.isNotEmpty() -> "⏱ $delta  |  $distStr"
            else -> "🛣 $distStr$costStr"
        }

        // SUBTÍTULO IZQUIERDO: Punta y Velocidad Media bien legibles
        val subTitle = "📍 Punta: $peak km/h   •   Media: ${String.format(Locale.US, "%.1f", avg)} km/h"

        val meta = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, mainTitle)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, subTitle)
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, "RutaCost")
            .putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, cachedBitmap)
            .putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, cachedBitmap)
            .build()
        mediaSession.setMetadata(meta)

        // Quitamos SKIP_TO_NEXT/PREVIOUS de las acciones visibles para limpiar la pantalla táctil
        val actions = PlaybackStateCompat.ACTION_PLAY or
                PlaybackStateCompat.ACTION_PAUSE or
                PlaybackStateCompat.ACTION_STOP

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
     * Dibuja un velocímetro minimalista de máximo contraste que ocupa todo el bloque de la carátula
     * sin textos pequeños que distraigan al volante.
     */
    private fun drawGiantCockpitBitmap(
        spd: Int,
        delta: String,
        tracking: Boolean,
        paused: Boolean
    ): Bitmap {
        val size = 600
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val isDeltaActive = delta.isNotEmpty()
        val isFaster = delta.contains("-")

        // Color de acento según estado o según si vas ganando/perdiendo tiempo en el tramo
        val accentColor = when {
            !tracking -> Color.parseColor("#475569")
            paused -> Color.parseColor("#F59E0B")
            isDeltaActive && isFaster -> Color.parseColor("#10B981") // Verde intenso si mejoras
            isDeltaActive && !isFaster -> Color.parseColor("#F43F5E") // Rojo intenso si pierdes
            else -> Color.parseColor("#10B981")
        }

        // Fondo oscuro de alto contraste
        val bgPaint = Paint().apply {
            color = when {
                isDeltaActive && isFaster -> Color.parseColor("#042F2E")
                isDeltaActive && !isFaster -> Color.parseColor("#3B0714")
                else -> Color.parseColor("#070B14")
            }
        }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bgPaint)

        // Marco grueso brillante (se ve con visión periférica)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 22f
            color = accentColor
        }
        canvas.drawRoundRect(RectF(14f, 14f, size - 14f, size - 14f), 56f, 56f, borderPaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        // 1. ZONA SUPERIOR: Delta enorme o etiqueta corta
        if (isDeltaActive) {
            textPaint.color = accentColor
            textPaint.textSize = 86f
            canvas.drawText(delta, size / 2f, 130f, textPaint)
        } else {
            textPaint.color = accentColor
            textPaint.textSize = 48f
            val topLabel = if (!tracking) "LISTO" else if (paused) "PAUSA" else "EN VIVO"
            canvas.drawText(topLabel, size / 2f, 110f, textPaint)
        }

        // 2. CENTRO MASIVO: Velocidad ocupando casi toda la altura del cuadro
        textPaint.color = Color.parseColor("#FFFFFF")
        textPaint.textSize = if (spd >= 100) 270f else 310f
        canvas.drawText("$spd", size / 2f, 430f, textPaint)

        // 3. BASE: Unidad KM/H grande y limpia
        textPaint.color = Color.parseColor("#38BDF8")
        textPaint.textSize = 58f
        canvas.drawText("KM/H", size / 2f, 535f, textPaint)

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
