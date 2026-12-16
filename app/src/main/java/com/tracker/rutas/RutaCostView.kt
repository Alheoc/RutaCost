// ARCHIVO 3: RutaCostView.kt (792 lineas)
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
import android.view.GestureDetector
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
// VISTA (V) - COMPONENTES VISUALES, GRÁFICAS, OVERLAYS DE MAPA Y TARJETAS
// =========================================================================================

internal fun MainActivity.applyMapDarkMode(map: MapView?) {
    if (map == null) return
    if (isDarkMap) {
        val matrix = ColorMatrix(floatArrayOf(
            -0.85f, 0f, 0f, 0f, 235f,
            0f, -0.82f, 0f, 0f, 240f,
            0f, 0f, -0.72f, 0f, 250f,
            0f, 0f, 0f, 1f, 0f
        ))
        map.overlayManager.tilesOverlay.setColorFilter(ColorMatrixColorFilter(matrix))
    } else {
        map.overlayManager.tilesOverlay.setColorFilter(null)
    }
    map.invalidate()
}


internal fun MainActivity.getHeatmapLegendText(isBike: Boolean): String {
    return if (isBike) {
        "🚵 MTB/VMP:  🟢 <15   🟡 15-25   🟠 25-38   🔴 >38 km/h"
    } else {
        "🚘 Coche:  🟢 <50   🟡 50-90   🟠 90-120   🔴 >120 km/h"
    }
}

internal fun MainActivity.speedToColor(spd: Double, isBike: Boolean = false): Int {
    return if (isBike) {
        when {
            spd < 15.0 -> pc("#10B981")
            spd < 25.0 -> pc("#FACC15")
            spd < 38.0 -> pc("#FB923C")
            else -> pc("#F43F5E")
        }
    } else {
        when {
            spd < 50.0 -> pc("#10B981")
            spd < 90.0 -> pc("#FACC15")
            spd < 120.0 -> pc("#FB923C")
            else -> pc("#F43F5E")
        }
    }
}


// ==================== COMPONENTES COMUNES Y LÓGICA COMPLETA ====================

internal fun MainActivity.createOneTimeTipCard(prefKey: String, titleEs: String, titleEn: String, bodyEs: String, bodyEn: String): View? {
    val prefs = getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE)
    if (prefs.getBoolean(prefKey, false)) return null

    val card = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedBox("#132238", 26f, "#38BDF8")
        setPadding(24, 18, 24, 18)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 18 }
    }
    val topRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    topRow.addView(label("💡 ${tr(titleEs, titleEn)}", 13f, "#38BDF8", true).apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
    topRow.addView(modernButton(tr("Entendido ✓", "Got it ✓"), "#38BDF8", "#0B0F19") {
        prefs.edit().putBoolean(prefKey, true).apply()
        card.visibility = View.GONE
    }.apply { textSize = 11f; setPadding(18, 6, 18, 6) })
    card.addView(topRow)
    card.addView(label(tr(bodyEs, bodyEn), 12f, "#CBD5E1").apply { setPadding(0, 6, 0, 0) })
    return card
}

internal fun MainActivity.pc(hex: String): Int {
    if (!gtaTheme) return Color.parseColor(hex)
    return when (hex.uppercase()) {
        "#070A12", "#0B0F19" -> Color.parseColor("#0D091A")
        "#0F172A" -> Color.parseColor("#16102B")
        "#161F30", "#1E293B" -> Color.parseColor("#23153E")
        "#26334D", "#334155" -> Color.parseColor("#FF2E93")
        "#38BDF8" -> Color.parseColor("#00E5FF")
        "#10B981" -> Color.parseColor("#FF2E93")
        "#FBBF24", "#F59E0B" -> Color.parseColor("#FFB800")
        else -> Color.parseColor(hex)
    }
}

internal fun MainActivity.roundedBox(fillHex: String, radiusDp: Float = 28f, strokeHex: String? = null, strokeWidthPx: Int = 2): GradientDrawable {
    val fill = pc(fillHex)
    return GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusDp
        setColor(fill)
        if (strokeHex != null) setStroke(strokeWidthPx, pc(strokeHex))
    }
}

internal fun MainActivity.modernButton(txt: String, bgHex: String, txtHex: String = "#FFFFFF", onClick: () -> Unit): Button {
    return Button(this).apply {
        text = txt
        textSize = 13f
        isAllCaps = false
        setTypeface(null, Typeface.BOLD)
        setTextColor(pc(txtHex))
        background = roundedBox(bgHex, 24f)
        setPadding(24, 16, 24, 16)
        setOnClickListener { onClick() }
    }
}

@SuppressLint("ClickableViewAccessibility")
internal fun MainActivity.lockMapTouchScroll(map: MapView) {
    map.setOnTouchListener { v, event ->
        when (event.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                mapUserTouchMs = System.currentTimeMillis()
                v.parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.parent?.requestDisallowInterceptTouchEvent(false)
        }
        false
    }
}

internal fun MainActivity.createInteractiveMapControls(
    initialHeatmap: Boolean,
    isBike: Boolean = false,
    onToggleHeatmap: (Boolean) -> Unit,
    onCenterUser: () -> Unit
): View {
    var heatmapActive = initialHeatmap
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(6, 4, 6, 2) }
    val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

    val btnLocate = modernButton(tr("🎯 Mi ubicación", "🎯 My location"), "#1E293B", "#38BDF8") { onCenterUser() }.apply {
        textSize = 13f
        setPadding(22, 16, 22, 16)
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = 10 }
    }
    btnRow.addView(btnLocate)

    val legendRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        background = roundedBox("#0F172A", 18f, "#1E293B")
        setPadding(14, 10, 14, 10)
        visibility = if (heatmapActive) View.VISIBLE else View.GONE
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10 }
    }
    legendRow.addView(label(getHeatmapLegendText(isBike), 11f, "#E2E8F0", true))

    val btnHeat = Button(this).apply {
        text = if (heatmapActive) tr("🔥 Calor: ON", "🔥 Heatmap: ON") else tr("🌈 Mapa Calor", "🌈 Heatmap")
        textSize = 13f
        isAllCaps = false
        setTypeface(null, Typeface.BOLD)
        setTextColor(pc(if (heatmapActive) "#0B0F19" else "#F8FAFC"))
        background = roundedBox(if (heatmapActive) "#F59E0B" else "#334155", 22f)
        setPadding(24, 16, 24, 16)
        setOnClickListener {
            heatmapActive = !heatmapActive
            text = if (heatmapActive) tr("🔥 Calor: ON", "🔥 Heatmap: ON") else tr("🌈 Mapa Calor", "🌈 Heatmap")
            setTextColor(pc(if (heatmapActive) "#0B0F19" else "#F8FAFC"))
            background = roundedBox(if (heatmapActive) "#F59E0B" else "#334155", 22f)
            legendRow.visibility = if (heatmapActive) View.VISIBLE else View.GONE
            onToggleHeatmap(heatmapActive)
        }
    }
    btnRow.addView(btnHeat)
    box.addView(btnRow)
    box.addView(legendRow)
    return box
}

internal fun MainActivity.createSpeedGraphView(
    speedsA: List<Double>,
    labelA: String = "",
    speedsB: List<Double>? = null,
    labelB: String = "",
    isBike: Boolean = false,
    onSelect: ((Int, Double) -> Unit)? = null
): View {
    return object : View(this) {
        private var selIdx = -1
        private val selLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; strokeWidth = 3f; style = Paint.Style.STROKE }
        private val selDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
        private val selBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(235, 30, 41, 59); style = Paint.Style.FILL }
        private val selTxtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 28f; typeface = Typeface.DEFAULT_BOLD }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (speedsB != null || speedsA.size < 2) return super.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    val gw = width - 68f - 24f
                    val idx = ((((event.x - 68f) / gw) * (speedsA.size - 1)) + 0.5f).toInt().coerceIn(0, speedsA.size - 1)
                    if (idx != selIdx) {
                        selIdx = idx
                        invalidate()
                        onSelect?.invoke(idx, speedsA[idx])
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pc("#0F172A"); style = Paint.Style.FILL }
        private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pc("#1E293B"); strokeWidth = 2f; style = Paint.Style.STROKE }
        private val curvePaintA = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 6f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        private val curvePaintB = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pc("#F43F5E"); strokeWidth = 5f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        private val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pc("#94A3B8"); textSize = 24f; typeface = Typeface.DEFAULT_BOLD }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val padL = 68f; val padR = 24f; val padT = 32f; val padB = 42f
            val gw = w - padL - padR
            val gh = h - padT - padB

            canvas.drawRoundRect(RectF(0f, 0f, w, h), 22f, 22f, bgPaint)
            if (speedsA.isEmpty() && (speedsB == null || speedsB.isEmpty())) {
                canvas.drawText(tr("Sin datos de velocidad", "No speed data"), padL, h / 2f, txtPaint)
                return
            }

            val minFloor = if (isBike) 35.0 else 100.0
            val maxVal = max(speedsA.maxOrNull() ?: minFloor, speedsB?.maxOrNull() ?: 0.0).coerceAtLeast(minFloor) * 1.1

            for (step in 0..3) {
                val ratio = step / 3f
                val y = padT + gh * (1f - ratio)
                canvas.drawLine(padL, y, w - padR, y, gridPaint)
                canvas.drawText("${(maxVal * ratio).toInt()}", 14f, y + 8f, txtPaint)
            }

            if (speedsA.size >= 2) {
                for (i in 0 until speedsA.size - 1) {
                    val x1 = padL + (i.toFloat() / (speedsA.size - 1)) * gw
                    val y1 = padT + gh * (1f - (speedsA[i] / maxVal).toFloat())
                    val x2 = padL + ((i + 1).toFloat() / (speedsA.size - 1)) * gw
                    val y2 = padT + gh * (1f - (speedsA[i + 1] / maxVal).toFloat())
                    curvePaintA.color = if (speedsB == null) speedToColor(speedsA[i + 1], isBike) else pc("#38BDF8")
                    canvas.drawLine(x1, y1, x2, y2, curvePaintA)
                }
            }

            if (speedsB != null && speedsB.size >= 2) {
                for (i in 0 until speedsB.size - 1) {
                    val x1 = padL + (i.toFloat() / (speedsB.size - 1)) * gw
                    val y1 = padT + gh * (1f - (speedsB[i] / maxVal).toFloat())
                    val x2 = padL + ((i + 1).toFloat() / (speedsB.size - 1)) * gw
                    val y2 = padT + gh * (1f - (speedsB[i + 1] / maxVal).toFloat())
                    canvas.drawLine(x1, y1, x2, y2, curvePaintB)
                }
            }

            if (speedsB == null && selIdx in speedsA.indices && speedsA.size >= 2) {
                val sx = padL + (selIdx.toFloat() / (speedsA.size - 1)) * gw
                val sy = padT + gh * (1f - (speedsA[selIdx] / maxVal).toFloat())
                canvas.drawLine(sx, padT, sx, padT + gh, selLinePaint)
                canvas.drawCircle(sx, sy, 12f, selDotPaint)
                val selLabel = "${String.format("%.0f", speedsA[selIdx])} km/h"
                val tw = selTxtPaint.measureText(selLabel)
                val bx = (sx - tw / 2f - 14f).coerceIn(4f, maxOf(4f, w - tw - 32f))
                val by = (sy - 62f).coerceAtLeast(4f)
                canvas.drawRoundRect(RectF(bx, by, bx + tw + 28f, by + 44f), 12f, 12f, selBgPaint)
                canvas.drawText(selLabel, bx + 14f, by + 32f, selTxtPaint)
            }

            if (speedsB != null) {
                txtPaint.color = pc("#38BDF8")
                canvas.drawText("🔵 $labelA", padL, h - 10f, txtPaint)
                txtPaint.color = pc("#F43F5E")
                canvas.drawText("🔴 $labelB", padL + gw / 2f, h - 10f, txtPaint)
            } else {
                val avg = speedsA.average()
                val peak = speedsA.maxOrNull() ?: 0.0
                txtPaint.color = pc("#E2E8F0")
                canvas.drawText("${tr("Media", "Avg")}: ${String.format("%.1f", avg)} km/h   •   ${tr("Punta", "Peak")}: ${String.format("%.0f", peak)} km/h", padL, h - 10f, txtPaint)
            }
        }
    }.apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 280).apply { topMargin = 8; bottomMargin = 12 }
    }
}

internal fun MainActivity.createElevationGraphView(altitudes: List<Double>, totalDistKm: Double): View {
    return object : View(this) {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pc("#0F172A"); style = Paint.Style.FILL }
        private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pc("#1E293B"); strokeWidth = 2f; style = Paint.Style.STROKE }
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pc("#10B981"); strokeWidth = 6f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(55, 16, 185, 129); style = Paint.Style.FILL }
        private val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pc("#94A3B8"); textSize = 24f; typeface = Typeface.DEFAULT_BOLD }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val padL = 76f; val padR = 24f; val padT = 32f; val padB = 42f
            val gw = w - padL - padR
            val gh = h - padT - padB

            canvas.drawRoundRect(RectF(0f, 0f, w, h), 22f, 22f, bgPaint)
            val validAlts = altitudes.filter { it != 0.0 }
            if (validAlts.size < 2) {
                canvas.drawText(tr("Sin datos de desnivel GPS en esta ruta", "No GPS elevation data on this route"), padL, h / 2f, txtPaint)
                return
            }

            val minAlt = (validAlts.minOrNull() ?: 0.0) - 5.0
            val maxAlt = (validAlts.maxOrNull() ?: 100.0).coerceAtLeast(minAlt + 20.0) + 5.0
            val span = (maxAlt - minAlt).coerceAtLeast(10.0)

            for (step in 0..3) {
                val ratio = step / 3f
                val y = padT + gh * (1f - ratio)
                canvas.drawLine(padL, y, w - padR, y, gridPaint)
                canvas.drawText("${(minAlt + span * ratio).toInt()}m", 10f, y + 8f, txtPaint)
            }

            val pathFill = Path()
            val pathStroke = Path()
            for (i in validAlts.indices) {
                val x = padL + (i.toFloat() / (validAlts.size - 1)) * gw
                val y = padT + gh * (1f - ((validAlts[i] - minAlt) / span).toFloat())
                if (i == 0) {
                    pathFill.moveTo(x, padT + gh)
                    pathFill.lineTo(x, y)
                    pathStroke.moveTo(x, y)
                } else {
                    pathFill.lineTo(x, y)
                    pathStroke.lineTo(x, y)
                }
                if (i == validAlts.size - 1) {
                    pathFill.lineTo(x, padT + gh)
                    pathFill.close()
                }
            }
            canvas.drawPath(pathFill, fillPaint)
            canvas.drawPath(pathStroke, linePaint)

            var gain = 0.0
            for (i in 1 until validAlts.size) {
                val diff = validAlts[i] - validAlts[i - 1]
                if (diff > 0.4) gain += diff
            }
            val maxSlope = if (totalDistKm > 0.05) ((validAlts.maxOrNull()!! - validAlts.minOrNull()!!) / (totalDistKm * 1000.0)) * 100.0 else 0.0
            txtPaint.color = pc("#E2E8F0")
            canvas.drawText(
                "⛰️ Máx: ${validAlts.maxOrNull()!!.toInt()} m   •   Desnivel +: +${gain.toInt()} m   •   Pend. media: ${String.format(Locale.US, "%.1f", maxSlope)}%",
                padL, h - 10f, txtPaint
            )
        }
    }.apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 280).apply { topMargin = 8; bottomMargin = 12 }
    }
}

internal fun MainActivity.createSelectableGraphSection(
    speeds: List<Double>,
    altitudes: List<Double>,
    totalDistKm: Double,
    isBike: Boolean,
    onSelectSpeed: ((Int, Double) -> Unit)? = null
): View {
    val wrapper = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 10 }
    }
    val headerRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = roundedBox("#161F30", 20f, "#26334D")
        setPadding(18, 8, 14, 8)
    }
    headerRow.addView(label(tr("📊 GRÁFICA:", "📊 CHART:"), 12f, "#38BDF8", true).apply { setPadding(0, 0, 12, 0) })

    val spGraphMode = Spinner(this).apply {
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        adapter = createModernSpinnerAdapter(listOf(
            tr("📈 Curva de Velocidad (km/h)", "📈 Speed Curve (km/h)"),
            tr("⛰️ Perfil de Desnivel / Altitud (m)", "⛰️ Elevation Profile (m)")
        ))
    }
    headerRow.addView(spGraphMode)
    wrapper.addView(headerRow)

    val chartHolder = FrameLayout(this).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    val speedView = createSpeedGraphView(speeds, isBike = isBike, onSelect = onSelectSpeed)
    val elevView = createElevationGraphView(altitudes, totalDistKm).apply { visibility = View.GONE }
    chartHolder.addView(speedView)
    chartHolder.addView(elevView)
    wrapper.addView(chartHolder)

    spGraphMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
            speedView.visibility = if (pos == 0) View.VISIBLE else View.GONE
            elevView.visibility = if (pos == 1) View.VISIBLE else View.GONE
        }
        override fun onNothingSelected(p: AdapterView<*>?) {}
    }
    return wrapper
}

internal fun MainActivity.createDynamicTelemetryCard(jsonObj: JSONObject): View {
    val card = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedBox("#161F30", 24f, "#38BDF8", 2)
        setPadding(22, 18, 22, 18)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 6; bottomMargin = 12 }
    }
    card.addView(label(tr("🏎️ TELEMETRÍA DINÁMICA", "🏎️ DYNAMIC TELEMETRY"), 11f, "#38BDF8", true).apply { setPadding(0, 0, 0, 10) })

    val latG = jsonObj.optDouble("maxLatG", 0.0)
    val brakeG = jsonObj.optDouble("maxBrakeG", 0.0)
    val accelG = jsonObj.optDouble("maxAccelG", 0.0)
    val peakG = maxOf(latG, brakeG, accelG)

    val gRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        background = roundedBox("#0F172A", 18f, "#1E293B")
        setPadding(16, 12, 16, 12)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
    }
    val gText = if (peakG > 0.02) {
        "🌀 ${String.format(Locale.US, "%.2f", peakG)}G   •   ↔️ ${String.format(Locale.US, "%.2f", latG)}G   •   🛑 ${String.format(Locale.US, "%.2f", brakeG)}G   •   🚀 ${String.format(Locale.US, "%.2f", accelG)}G"
    } else {
        tr("🌀 Fuerzas G: —", "🌀 G-Forces: —")
    }
    gRow.addView(label(gText, 12f, "#FBBF24", true))
    card.addView(gRow)

    val t0to100 = jsonObj.optDouble("best0to100Sec", 0.0)
    val t60to100 = jsonObj.optDouble("best60to100Sec", 0.0)
    val t80to120 = jsonObj.optDouble("best80to120Sec", 0.0)

    val benchRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

    fun addBenchBox(title: String, secVal: Double, colorHex: String) {
        val b = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundedBox("#0F172A", 18f, "#26334D")
            setPadding(10, 12, 10, 12)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(4, 0, 4, 0) }
        }
        b.addView(label(title, 10f, "#94A3B8", true).apply { gravity = Gravity.CENTER })
        val valStr = if (secVal > 0.0) "${String.format(Locale.US, "%.2f", secVal)} s" else "— s"
        b.addView(label(valStr, 15f, if (secVal > 0.0) colorHex else "#64748B", true).apply { gravity = Gravity.CENTER; setPadding(0, 4, 0, 0) })
        benchRow.addView(b)
    }

    addBenchBox("0 - 100 km/h", t0to100, "#10B981")
    addBenchBox("60 - 100 km/h", t60to100, "#38BDF8")
    addBenchBox("80 - 120 km/h", t80to120, "#F43F5E")
    card.addView(benchRow)

    val t400m = jsonObj.optDouble("best0to400mSec", 0.0)
    val t1000m = jsonObj.optDouble("best0to1000mSec", 0.0)
    val distBenchRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 8 }
    }
    fun addDistBenchBox(title: String, secVal: Double, colorHex: String) {
        val b = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundedBox("#0F172A", 18f, "#26334D")
            setPadding(10, 12, 10, 12)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(4, 0, 4, 0) }
        }
        b.addView(label(title, 10f, "#94A3B8", true).apply { gravity = Gravity.CENTER })
        val valStr = if (secVal > 0.0) "${String.format(Locale.US, "%.2f", secVal)} s" else "— s"
        b.addView(label(valStr, 15f, if (secVal > 0.0) colorHex else "#64748B", true).apply { gravity = Gravity.CENTER; setPadding(0, 4, 0, 0) })
        distBenchRow.addView(b)
    }
    addDistBenchBox("0 - 400 m", t400m, "#FBBF24")
    addDistBenchBox("0 - 1 km", t1000m, "#A855F7")
    card.addView(distBenchRow)

    return card
}

internal fun MainActivity.createRouteAndMarkersOverlay(
    isMainMap: Boolean,
    getPoints: () -> List<GeoPoint>,
    getSpeeds: () -> List<Double>,
    isHeatmap: () -> Boolean,
    isBikeMode: () -> Boolean = { false },
    getMaxPt: () -> GeoPoint?,
    getMaxSpd: () -> Double,
    getStartFlag: (() -> GeoPoint?)? = null,
    getEndFlag: (() -> GeoPoint?)? = null,
    onMapTap: ((GeoPoint) -> Unit)? = null,
    getSelPt: (() -> GeoPoint?)? = null,
    getSelSpd: (() -> Double)? = null,
    getGuidePoints: (() -> List<GeoPoint>)? = null,
    getCheckpoints: (() -> List<GeoPoint>)? = null,
    getSavedFavorites: (() -> List<Pair<String, GeoPoint>>)? = null
): Overlay {
    return object : Overlay() {
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 14f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(65, 56, 189, 248); style = Paint.Style.FILL }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pc("#0284C7"); style = Paint.Style.FILL }
        private val maxPinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pc("#F43F5E"); style = Paint.Style.FILL }
        private val startPinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pc("#10B981"); style = Paint.Style.FILL }
        private val endPinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pc("#FBBF24"); style = Paint.Style.FILL }
        private val selPinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pc("#38BDF8"); style = Paint.Style.FILL }
        private val textBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(230, 15, 23, 42); style = Paint.Style.FILL }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pc("#FBBF24"); textSize = 25f; typeface = Typeface.DEFAULT_BOLD }

        override fun onSingleTapConfirmed(e: MotionEvent?, mapView: MapView?): Boolean {
            if (onMapTap != null && e != null && mapView != null) {
                val gp = mapView.projection.fromPixels(e.x.toInt(), e.y.toInt()) as GeoPoint
                onMapTap(gp)
                return true
            }
            return super.onSingleTapConfirmed(e, mapView)
        }

        override fun draw(canvas: Canvas?, map: MapView?, shadow: Boolean) {
            if (shadow || canvas == null || map == null) return
            val pts = getPoints()
            val spds = getSpeeds()
            val heat = isHeatmap()
            val bike = isBikeMode()

            if (pts.size >= 2) {
                val p1 = Point()
                val p2 = Point()
                for (i in 0 until pts.size - 1) {
                    map.projection.toPixels(pts[i], p1)
                    map.projection.toPixels(pts[i + 1], p2)
                    linePaint.color = if (heat && spds.isNotEmpty()) {
                        val s = if (i + 1 < spds.size) spds[i + 1] else spds.last()
                        speedToColor(s, bike)
                    } else {
                        if (gtaTheme) Color.parseColor("#FF2E93") else pc("#38BDF8")
                    }
                    canvas.drawLine(p1.x.toFloat(), p1.y.toFloat(), p2.x.toFloat(), p2.y.toFloat(), linePaint)
                }
            }

            getStartFlag?.invoke()?.let { sPt ->
                val p = Point()
                map.projection.toPixels(sPt, p)
                canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 18f, borderPaint)
                canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 13f, startPinPaint)
                canvas.drawText("🟢 A", p.x - 24f, p.y - 26f, textPaint)
            }

            getEndFlag?.invoke()?.let { ePt ->
                val p = Point()
                map.projection.toPixels(ePt, p)
                canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 20f, borderPaint)
                canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 14f, endPinPaint)
                canvas.drawText("🏁 B (10m)", p.x - 50f, p.y - 26f, textPaint)
            }

            val loc = currentUserGeoPoint ?: TrackService.currentGeoPoint
            if (loc != null && isMainMap) {
                val pt = Point()
                map.projection.toPixels(loc, pt)
                canvas.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 38f, haloPaint)
                canvas.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 17f, borderPaint)
                canvas.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 12f, dotPaint)
            }

            val maxPt = getMaxPt()
            val maxSpd = getMaxSpd()
            if (maxPt != null && maxSpd > 0.0) {
                val p = Point()
                map.projection.toPixels(maxPt, p)
                canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 18f, borderPaint)
                canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 13f, maxPinPaint)
                val txt = "📍 ${String.format("%.0f", maxSpd)} km/h"
                val tw = textPaint.measureText(txt)
                val rect = RectF(p.x - tw / 2 - 14f, p.y - 66f, p.x + tw / 2 + 14f, p.y - 24f)
                canvas.drawRoundRect(rect, 12f, 12f, textBgPaint)
                canvas.drawText(txt, p.x - tw / 2, p.y - 34f, textPaint)
            }

            val guidePts = getGuidePoints?.invoke() ?: emptyList()
            if (guidePts.size >= 2) {
                val gp1 = Point()
                val gp2 = Point()
                val oldColor = linePaint.color
                val oldWidth = linePaint.strokeWidth
                linePaint.color = pc("#A855F7")
                linePaint.strokeWidth = 14f
                for (i in 0 until guidePts.size - 1) {
                    map.projection.toPixels(guidePts[i], gp1)
                    map.projection.toPixels(guidePts[i + 1], gp2)
                    canvas.drawLine(gp1.x.toFloat(), gp1.y.toFloat(), gp2.x.toFloat(), gp2.y.toFloat(), linePaint)
                }
                linePaint.color = oldColor
                linePaint.strokeWidth = oldWidth

                val ps = Point()
                map.projection.toPixels(guidePts.first(), ps)
                canvas.drawCircle(ps.x.toFloat(), ps.y.toFloat(), 17f, borderPaint)
                canvas.drawCircle(ps.x.toFloat(), ps.y.toFloat(), 12f, startPinPaint)
                canvas.drawText("🟢 A", ps.x - 24f, ps.y - 24f, textPaint)

                val pe = Point()
                map.projection.toPixels(guidePts.last(), pe)
                canvas.drawCircle(pe.x.toFloat(), pe.y.toFloat(), 19f, borderPaint)
                canvas.drawCircle(pe.x.toFloat(), pe.y.toFloat(), 13f, endPinPaint)
                canvas.drawText("🏁 Guía B", pe.x - 45f, pe.y - 24f, textPaint)
            }

            // Dibujar Puntos Favoritos guardados (⭐)
            val favs = getSavedFavorites?.invoke() ?: emptyList()
            for ((favName, favPt) in favs) {
                val p = Point()
                map.projection.toPixels(favPt, p)
                canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 15f, borderPaint)
                canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 11f, selPinPaint)
                val shortFav = if (favName.length > 14) favName.take(14) + "…" else favName
                val fTxt = "⭐ $shortFav"
                val fw = textPaint.measureText(fTxt)
                val fRect = RectF(p.x - fw / 2 - 10f, p.y - 56f, p.x + fw / 2 + 10f, p.y - 20f)
                canvas.drawRoundRect(fRect, 10f, 10f, textBgPaint)
                canvas.drawText(fTxt, p.x - fw / 2, p.y - 28f, textPaint)
            }

            // Dibujar Checkpoints de la ruta planificada
            val cps = getCheckpoints?.invoke() ?: emptyList()
            cps.forEachIndexed { idx, cpPt ->
                val p = Point()
                map.projection.toPixels(cpPt, p)
                canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 17f, borderPaint)
                canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 12f, endPinPaint)
                canvas.drawText("🟡 CP${idx + 1}", p.x - 36f, p.y - 22f, textPaint)
            }

            // Punto elegido tocando la gráfica de velocidad (etiqueta debajo del pin)
            val selPt = getSelPt?.invoke()
            if (selPt != null) {
                val p = Point()
                map.projection.toPixels(selPt, p)
                canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 18f, borderPaint)
                canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 13f, selPinPaint)
                val selTxt = "📍 ${String.format("%.0f", getSelSpd?.invoke() ?: 0.0)} km/h"
                val sw = textPaint.measureText(selTxt)
                val selRect = RectF(p.x - sw / 2 - 14f, p.y + 24f, p.x + sw / 2 + 14f, p.y + 66f)
                canvas.drawRoundRect(selRect, 12f, 12f, textBgPaint)
                canvas.drawText(selTxt, p.x - sw / 2, p.y + 56f, textPaint)
            }
        }
    }
}


internal fun MainActivity.createTrophyCard(titleText: String, subText: String, unlocked: Boolean): View {
    val card = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = roundedBox(if (unlocked) "#132A26" else "#161F30", 24f, if (unlocked) "#10B981" else "#26334D")
        setPadding(22, 16, 22, 16)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
    }
    card.addView(label(if (unlocked) "🏆" else "🔒", 20f, "#FFFFFF").apply { setPadding(0, 0, 18, 0) })
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
    col.addView(label(titleText, 14f, if (unlocked) "#FBBF24" else "#94A3B8", true))
    col.addView(label(subText, 12f, if (unlocked) "#10B981" else "#64748B"))
    card.addView(col)
    return card
}


internal fun MainActivity.createTripHistoryCard(index: Int, item: JSONObject, isHighlighted: Boolean, onChanged: () -> Unit): View {
    val dist = item.optDouble("distanceKm", 0.0)
    val maxSpd = item.optDouble("maxSpeedKmh", 0.0)
    val avgSpd = item.optDouble("avgSpeedKmh", 0.0)
    val cons = item.optDouble("consumption", 0.0)
    val price = item.optDouble("fuelPrice", 0.0)
    val tripIsBike = item.optBoolean("isBike", isCarBike(item.optLong("carId", -1L)))
    val lit = (dist / 100.0) * cons

    val selKey = tripSelKey(index, item)
    val isSel = historySelectMode && historySelectedKeys.contains(selKey)
    val card = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = if (isSel) roundedBox("#3B1D2A", 26f, "#F43F5E", 4)
        else roundedBox(if (isHighlighted) "#1E2D4A" else "#161F30", 26f, if (isHighlighted) "#38BDF8" else "#26334D")
        setPadding(24, 18, 24, 18)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
        setOnClickListener {
            if (historySelectMode) {
                if (!historySelectedKeys.add(selKey)) historySelectedKeys.remove(selKey)
                if (historySelectedKeys.isEmpty()) historySelectMode = false
                onChanged()
            } else {
                drawSavedRouteOnMainMap(item)
                showTripMapAndEditDialog(index, item, onChanged)
            }
        }
        // Pulsación larga: entra en modo selección para borrar varios a la vez
        setOnLongClickListener {
            if (!historySelectMode) {
                historySelectMode = true
                historySelectedKeys.clear()
            }
            historySelectedKeys.add(selKey)
            onChanged()
            true
        }
    }
    val icon = if (tripIsBike) "🚵" else "🚗"
    val checkMark = if (historySelectMode) (if (isSel) "☑ " else "☐ ") else ""
    card.addView(label("$checkMark$icon ${item.optString("carName", "Vehículo")}   •   ${item.optString("date")}", 14f, "#F8FAFC", true))
    card.addView(label("${String.format("%.2f", dist)} km   |   ${tr("Media", "Avg")}: ${String.format("%.1f", avgSpd)} km/h   |   📍 ${String.format("%.0f", maxSpd)} km/h", 13f, "#38BDF8").apply { setPadding(0, 6, 0, 6) })
    if (!tripIsBike) {
        card.addView(label("⛽ ${String.format("%.2f", lit)} L   •   💶 ${String.format("%.2f", lit * price)} €", 13f, "#10B981", true))
    }
    return card
}


internal fun MainActivity.label(txt: String, size: Float, hex: String, bold: Boolean = false): TextView {
    return TextView(this).apply {
        text = txt
        textSize = size
        setTextColor(pc(hex))
        if (bold) setTypeface(null, Typeface.BOLD)
    }
}

internal fun MainActivity.createModernSpinnerAdapter(items: List<String>): ArrayAdapter<String> {
    return object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items) {
        override fun getView(pos: Int, v: View?, parent: ViewGroup): View {
            return (super.getView(pos, v, parent) as TextView).apply {
                setTextColor(pc("#F8FAFC"))
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
        }
        override fun getDropDownView(pos: Int, v: View?, parent: ViewGroup): View {
            return (super.getDropDownView(pos, v, parent) as TextView).apply {
                setTextColor(pc("#F8FAFC"))
                setBackgroundColor(pc("#1E293B"))
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setPadding(32, 26, 32, 26)
            }
        }
    }
}

internal fun MainActivity.createMetricCardWithTitle(parent: LinearLayout, title: String, initVal: String, colorHex: String): Pair<TextView, TextView> {
    val card = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedBox("#161F30", 26f, "#26334D")
        setPadding(24, 18, 24, 18)
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(8, 8, 8, 8) }
    }
    val tvTitle = label(title, 10f, "#94A3B8", true)
    val tvVal = label(initVal, 18f, colorHex, true).apply { setPadding(0, 4, 0, 0) }
    card.addView(tvTitle)
    card.addView(tvVal)
    parent.addView(card)
    return tvTitle to tvVal
}

internal fun MainActivity.createInputFieldWithLabel(parent: LinearLayout, hintText: String, defaultVal: String): Pair<TextView, EditText> {
    val wrap = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(8, 0, 8, 0) }
    }
    val tvLbl = label(hintText, 12f, "#94A3B8")
    val edit = EditText(this).apply {
        setText(defaultVal)
        setTextColor(pc("#F8FAFC"))
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
    }
    wrap.addView(tvLbl)
    wrap.addView(edit)
    parent.addView(wrap)
    return tvLbl to edit
}


// ==================== MODO CENTRADO DE MAPAS (Tramos y Planificador) ====================

/** Botón flotante 🎯: activa/desactiva el modo centrado (el mapa sigue tu ubicación). */
internal fun MainActivity.createFollowToggleButton(initial: Boolean, onToggle: (Boolean) -> Unit): TextView {
    var on = initial
    val btn = TextView(this)
    fun paint() {
        btn.text = "🎯"
        btn.textSize = 22f
        btn.gravity = Gravity.CENTER
        btn.background = roundedBox(if (on) "#38BDF8" else "#E60B0F19", 40f, "#38BDF8", 2)
    }
    paint()
    btn.setOnClickListener {
        on = !on
        paint()
        onToggle(on)
    }
    return btn
}

private fun followMapTo(m: MapView, pt: GeoPoint) {
    val c = m.mapCenter
    if (GeoPoint(c.latitude, c.longitude).distanceToAsDouble(pt) > 6.0) m.controller.animateTo(pt)
}

/** Si el modo centrado está activo, el mapa sigue tu posición (se pausa 6 s si lo tocas). */
internal fun MainActivity.applyMapFollow() {
    if (!stageMapFollow && !plannerMapFollow) return
    val pt = TrackService.currentGeoPoint ?: currentUserGeoPoint ?: return
    if (System.currentTimeMillis() - mapUserTouchMs < 6000L) return
    if (stageMapFollow) stageMap?.let { followMapTo(it, pt) }
    if (plannerMapFollow) plannerMap?.let { followMapTo(it, pt) }
}

// ==================== SELECCIÓN MÚLTIPLE EN EL HISTORIAL ====================

internal fun tripSelKey(index: Int, item: JSONObject): String {
    val id = item.optLong("id", -1L)
    return if (id > 0L) "id$id" else "i$index"
}

/** Barra "☑ N · Borrar · Cancelar" que aparece arriba de la lista mientras hay selección. */
internal fun MainActivity.createHistorySelectionBar(onChanged: () -> Unit): View? {
    if (!historySelectMode) return null
    val bar = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = roundedBox("#0F172A", 22f, "#F43F5E")
        setPadding(20, 12, 20, 12)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
    }
    bar.addView(label("☑ ${historySelectedKeys.size}", 16f, "#F8FAFC", true).apply {
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    })
    bar.addView(modernButton(tr("🗑 Borrar", "🗑 Delete"), "#F43F5E", "#FFFFFF") {
        confirmDeleteSelectedTrips(onChanged)
    }.apply { textSize = 12f; setPadding(22, 12, 22, 12) })
    bar.addView(modernButton(tr("Cancelar", "Cancel"), "#334155", "#F8FAFC") {
        historySelectMode = false
        historySelectedKeys.clear()
        onChanged()
    }.apply {
        textSize = 12f
        setPadding(22, 12, 22, 12)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = 8 }
    })
    return bar
}

internal fun MainActivity.confirmDeleteSelectedTrips(onChanged: () -> Unit) {
    val n = historySelectedKeys.size
    AlertDialog.Builder(this)
        .setTitle(tr("⚠️ Borrar $n trayectos", "⚠️ Delete $n trips"))
        .setMessage(tr("Esta acción no se puede deshacer.", "This cannot be undone."))
        .setPositiveButton(tr("Sí, borrar", "Yes, delete")) { _, _ ->
            val arr = getTripsArray()
            val kept = JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!historySelectedKeys.contains(tripSelKey(i, o))) kept.put(o)
            }
            getSharedPreferences("rutacost_prefs", Context.MODE_PRIVATE).edit().putString("history_json", kept.toString()).apply()
            historySelectMode = false
            historySelectedKeys.clear()
            onChanged()
            renderRecentHistory()
        }
        .setNegativeButton(tr("Cancelar", "Cancel"), null)
        .show()
}


// =========================================================================================
// UTILIDADES DE ORIENTACIÓN Y DESLIZAMIENTO LATERAL EN GARAJE
// =========================================================================================

internal fun MainActivity.isLandscape(): Boolean =
    resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

internal fun MainActivity.mapH(base: Int): Int =
    if (isLandscape()) minOf(base, (resources.displayMetrics.heightPixels * 0.80f).toInt()) else base

internal fun MainActivity.pageHPad(base: Int = 32): Int =
    if (isLandscape()) maxOf(base, (resources.displayMetrics.widthPixels * 0.14f).toInt()) else base

internal class SwipeScrollView(ctx: Context) : ScrollView(ctx) {
    var onSwipe: ((Int) -> Unit)? = null

    private val detector = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (e1 == null) return false
            val dx = e2.x - e1.x
            val dy = e2.y - e1.y
            if (Math.abs(dx) > 140f && Math.abs(dx) > Math.abs(dy) * 1.6f && Math.abs(velocityX) > 600f) {
                onSwipe?.invoke(if (dx < 0) 1 else -1)
                return true
            }
            return false
        }
    })

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (onSwipe != null) detector.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }
}

internal fun animateSwap(v: View, dir: Int, change: () -> Unit) {
    v.animate().cancel()
    v.animate().translationX(-dir * 90f).alpha(0f).setDuration(90L).withEndAction {
        change()
        v.translationX = dir * 90f
        v.animate().translationX(0f).alpha(1f).setDuration(140L).start()
    }.start()
}

internal fun MainActivity.swipeGarageVehicle(dir: Int) {
    val cars = getCarsArray()
    val n = cars.length()
    if (n < 2) return
    var cur = 0
    for (i in 0 until n) if (cars.getJSONObject(i).getLong("id") == selectedGarageCarId) cur = i
    val next = ((cur + dir) % n + n) % n
    val change = {
        selectedGarageCarId = cars.getJSONObject(next).getLong("id")
        renderGarageSection()
    }
    val v = viewGarageContainer
    if (v != null) animateSwap(v, dir, change) else change()
}

internal fun MainActivity.createVehicleHeader(title: String, multi: Boolean): View {
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, 16, 0, 8)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    fun arrow(sym: String, dir: Int): TextView = TextView(this).apply {
        text = sym
        textSize = 28f
        gravity = Gravity.CENTER
        setTextColor(pc("#38BDF8"))
        setPadding(30, 0, 30, 4)
        visibility = if (multi) View.VISIBLE else View.INVISIBLE
        setOnClickListener { swipeGarageVehicle(dir) }
    }
    row.addView(arrow("‹", -1))
    row.addView(label(title, 14f, "#38BDF8", true).apply {
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    })
    row.addView(arrow("›", 1))
    return row
}
