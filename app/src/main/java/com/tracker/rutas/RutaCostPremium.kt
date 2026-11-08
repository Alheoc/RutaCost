package com.tracker.rutas

import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject

// =========================================================================================
// COMPONENTES DE LA INTERFAZ PREMIUM
// =========================================================================================

/** Botón circular de icono (barra superior del mapa). */
internal fun premiumCircle(btn: Button, icon: String, filled: Boolean, sizePx: Int = 92) {
    btn.text = icon
    btn.textSize = 18f
    btn.gravity = Gravity.CENTER
    btn.setPadding(0, 0, 0, 0)
    btn.minWidth = 0
    btn.minHeight = 0
    btn.minimumWidth = 0
    btn.minimumHeight = 0
    btn.stateListAnimator = null
    btn.background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        if (filled) {
            colors = intArrayOf(Color.parseColor("#8B5CF6"), Color.parseColor("#6D28D9"))
            orientation = GradientDrawable.Orientation.TOP_BOTTOM
        } else {
            setColor(Color.parseColor("#14101D"))
            setStroke(2, Color.parseColor("#2E2447"))
        }
    }
    btn.setTextColor(Color.WHITE)
    btn.layoutParams = LinearLayout.LayoutParams(sizePx, sizePx).apply { leftMargin = 10 }
}

/** Botón redondo de acción principal (iniciar / finalizar) y secundaria (pausa). */
internal fun premiumRoundAction(btn: Button, symbol: String, fillTop: String?, fillBottom: String?, strokeHex: String?) {
    btn.text = symbol
    btn.gravity = Gravity.CENTER
    btn.stateListAnimator = null
    btn.background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        if (fillTop != null && fillBottom != null) {
            colors = intArrayOf(Color.parseColor(fillTop), Color.parseColor(fillBottom))
            orientation = GradientDrawable.Orientation.TOP_BOTTOM
        } else {
            setColor(Color.parseColor("#14101D"))
        }
        if (strokeHex != null) setStroke(2, Color.parseColor(strokeHex))
    }
    btn.setTextColor(Color.WHITE)
}

// =========================================================================================
// CARRUSEL: tarjetas que se arrastran de lado a lado y se quedan encajadas en su sitio
// =========================================================================================

internal class SnapCarousel(ctx: Context) : HorizontalScrollView(ctx) {
    var step = 0
    var count = 0
    var current = 0
    var onPageChanged: ((Int) -> Unit)? = null
    private var flung = false

    init {
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
    }

    private fun nearest(): Int =
        if (step <= 0) 0 else ((scrollX + step / 2) / step).coerceIn(0, maxOf(0, count - 1))

    fun goTo(i: Int, animate: Boolean = true) {
        val t = i.coerceIn(0, maxOf(0, count - 1))
        if (animate) smoothScrollTo(t * step, 0) else scrollTo(t * step, 0)
        if (t != current) {
            current = t
            onPageChanged?.invoke(t)
        }
    }

    override fun fling(velocityX: Int) {
        flung = true
        val target = when {
            velocityX > 400 -> current + 1
            velocityX < -400 -> current - 1
            else -> nearest()
        }
        goTo(target)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) flung = false
        val r = super.onTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            post { if (!flung) goTo(nearest()) }
        }
        return r
    }
}

// =========================================================================================
// GARAJE / HISTORIAL PREMIUM: un carrusel de "fichas de vehículo". Cada ficha lleva su foto,
// sus datos, el botón de uso/edición y TODO su historial de trayectos (con selección múltiple).
// =========================================================================================

internal fun MainActivity.renderGaragePremium() {
    val container = viewGarageContainer ?: return
    container.removeAllViews()
    container.setPadding(0, 24, 0, 8)

    val matchW = ViewGroup.LayoutParams.MATCH_PARENT
    val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
    val cars = getCarsArray()

    // ---- Cabecera
    val header = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(34, 0, 28, 8)
        layoutParams = LinearLayout.LayoutParams(matchW, wrap)
    }
    header.addView(label(tr("Garaje", "Garage"), 34f, "#F8FAFC", true).apply {
        layoutParams = LinearLayout.LayoutParams(0, wrap, 1f)
    })
    val btnAdd = Button(this).apply {
        setOnClickListener { showAddCarDialog { renderGarageSection() } }
    }
    premiumCircle(btnAdd, "＋", true, 96)
    header.addView(btnAdd)
    container.addView(header)

    createOneTimeTipCard(
        "seen_tip_garage",
        "Tu Garaje Personal", "Your Personal Garage",
        "Puedes añadir tanto Coches como Patinetes/Bicicletas. En modo Bici/Patinete se ocultan los gastos de gasolina y el mapa de calor se adapta a velocidades MTB.",
        "You can add both Cars and Scooters/Bikes. In Bike/Scooter mode, fuel expenses are hidden and the heatmap adapts to MTB speeds."
    )?.let { tip ->
        container.addView(LinearLayout(this).apply {
            setPadding(28, 6, 28, 6)
            addView(tip)
        })
    }

    if (cars.length() == 0) {
        container.addView(label(tr("Añade tu primer vehículo con el botón ＋", "Add your first vehicle with the ＋ button"), 14f, "#94A3B8").apply {
            setPadding(34, 30, 34, 0)
        })
        return
    }
    if (selectedGarageCarId == -1L) selectedGarageCarId = getActiveCarId().takeIf { it != -1L } ?: cars.getJSONObject(0).getLong("id")

    val allTrips = getTripsArray()
    val n = cars.length()
    var startIdx = 0
    for (i in 0 until n) if (cars.getJSONObject(i).getLong("id") == selectedGarageCarId) startIdx = i

    // ---- Indicador de páginas
    val dots = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(0, 4, 0, 14)
        layoutParams = LinearLayout.LayoutParams(matchW, wrap)
    }
    fun paintDots(active: Int) {
        for (d in 0 until dots.childCount) {
            val on = d == active
            dots.getChildAt(d).background = GradientDrawable().apply {
                cornerRadius = 20f
                setColor(Color.parseColor(if (on) "#8B5CF6" else "#2E2447"))
            }
            dots.getChildAt(d).layoutParams = LinearLayout.LayoutParams(if (on) 40 else 14, 14).apply { setMargins(6, 0, 6, 0) }
        }
    }
    if (n > 1) {
        for (d in 0 until n) dots.addView(View(this))
        paintDots(startIdx)
        container.addView(dots)
    }

    // ---- Carrusel
    val screenW = resources.displayMetrics.widthPixels
    val side = 28
    val peek = if (n > 1) 64 else 0
    val gap = 18
    val cardW = if (isLandscape()) minOf(screenW - 2 * side - peek, 1000) else screenW - 2 * side - peek
    val carouselH = (resources.displayMetrics.heightPixels - (if (isLandscape()) 360 else 640)).coerceAtLeast(620)

    val carousel = SnapCarousel(this).apply {
        step = cardW + gap
        count = n
        current = startIdx
        layoutParams = LinearLayout.LayoutParams(matchW, carouselH)
    }
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(side, 0, side + peek, 0)
        layoutParams = FrameLayout.LayoutParams(wrap, ViewGroup.LayoutParams.MATCH_PARENT)
    }
    for (i in 0 until n) {
        val card = buildGarageCard(i, cars.getJSONObject(i), allTrips)
        card.layoutParams = LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.MATCH_PARENT).apply {
            if (i < n - 1) rightMargin = gap
        }
        row.addView(card)
    }
    carousel.addView(row)
    carousel.onPageChanged = { page ->
        selectedGarageCarId = cars.getJSONObject(page).getLong("id")
        if (n > 1) paintDots(page)
        if (historySelectMode) {
            historySelectMode = false
            historySelectedKeys.clear()
            renderGarageSection()
        }
    }
    container.addView(carousel)
    carousel.post { carousel.scrollTo(startIdx * carousel.step, 0) }
    highlightedTripId = -1L
}

private fun MainActivity.buildGarageCard(index: Int, c: JSONObject, allTrips: org.json.JSONArray): View {
    val matchW = ViewGroup.LayoutParams.MATCH_PARENT
    val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
    val cId = c.getLong("id")
    val isBike = c.optString("type", "car") == "bike"
    val brand = c.optString("brand")
    val model = c.optString("model")
    val estCons = c.optDouble("estConsumption", 6.8)
    val photoB64 = c.optString("photoBase64", "")

    var km = 0.0; var cost = 0.0; var liters = 0.0; var maxSpd = 0.0; var trips = 0
    for (t in 0 until allTrips.length()) {
        val tr = allTrips.getJSONObject(t)
        if (tr.optLong("carId", -1L) == cId) {
            trips++
            val d = tr.optDouble("distanceKm", 0.0)
            val s = tr.optDouble("maxSpeedKmh", 0.0)
            val l = (d / 100.0) * tr.optDouble("consumption", estCons)
            km += d; liters += l; cost += l * tr.optDouble("fuelPrice", 1.55)
            if (s > maxSpd) maxSpd = s
        }
    }
    val isActive = (cId == getActiveCarId())
    val useAction = {
        selectedGarageCarId = cId
        setActiveCarId(cId)
        renderGarageSection()
    }

    val scroll = ScrollView(this).apply {
        isVerticalScrollBarEnabled = false
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.parseColor("#150F22"), Color.parseColor("#0A0710"))).apply {
            cornerRadius = 52f
            setStroke(2, Color.parseColor(if (isActive) "#5B3FA8" else "#241B33"))
        }
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) {
                o.setRoundRect(0, 0, v.width, v.height, 52f)
            }
        }
    }
    val col = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(26, 26, 26, 30)
    }

    // ---- Foto / portada
    val hero = FrameLayout(this).apply {
        layoutParams = LinearLayout.LayoutParams(matchW, 290).apply { bottomMargin = 22 }
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#2A1B4D"), Color.parseColor("#0F0A1A"))).apply { cornerRadius = 40f }
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) {
                o.setRoundRect(0, 0, v.width, v.height, 40f)
            }
        }
    }
    val bmp = decodeBase64Bitmap(photoB64)
    if (bmp != null) {
        hero.addView(ImageView(this).apply {
            setImageBitmap(bmp)
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(matchW, ViewGroup.LayoutParams.MATCH_PARENT)
            setOnClickListener { useAction() }
        })
    } else {
        hero.addView(TextView(this).apply {
            text = if (isBike) "🚵" else "🚘"
            textSize = 64f
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(matchW, ViewGroup.LayoutParams.MATCH_PARENT)
            setOnClickListener { showEditCarDialog(index, c) }
        })
    }
    col.addView(hero)

    // ---- Nombre + editar
    val titleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    val titleCol = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, wrap, 1f)
    }
    titleCol.addView(label("$brand $model", 24f, "#F8FAFC", true))
    titleCol.addView(label(
        if (isBike) tr("Bici / Patinete", "Bike / Scooter") else "${String.format("%.1f", estCons)} L/100 km",
        12f, "#94A3B8"
    ).apply { setPadding(0, 4, 0, 0) })
    titleRow.addView(titleCol)
    val btnEdit = Button(this).apply { setOnClickListener { showEditCarDialog(index, c) } }
    premiumCircle(btnEdit, "✏️", false, 88)
    titleRow.addView(btnEdit)
    col.addView(titleRow)

    // ---- Estado: en uso / usar este vehículo
    val useBtn = modernButton(if (isActive) tr("● En uso", "● In use") else tr("Usar este vehículo", "Use this vehicle"), "#334155", "#F8FAFC") {
        if (!isActive) useAction()
    }.apply {
        layoutParams = LinearLayout.LayoutParams(matchW, wrap).apply { topMargin = 18; bottomMargin = 18 }
        if (isActive) {
            background = GradientDrawable().apply {
                cornerRadius = 100f
                setColor(Color.parseColor("#241744"))
                setStroke(2, Color.parseColor("#5B3FA8"))
            }
            setTextColor(Color.parseColor("#C4B5FD"))
        }
    }
    col.addView(useBtn)

    // ---- Datos del vehículo (3 cifras)
    fun stat(value: String, caption: String, hex: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(0, wrap, 1f)
        addView(label(value, 20f, hex, true).apply { gravity = Gravity.CENTER })
        addView(label(caption, 10f, "#94A3B8", true).apply { gravity = Gravity.CENTER; setPadding(0, 2, 0, 0) })
    }
    val stats = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(matchW, wrap).apply { bottomMargin = 22 }
    }
    stats.addView(stat(String.format("%.0f", km), "KM", "#F8FAFC"))
    if (isBike) {
        stats.addView(stat(String.format("%.0f", maxSpd), tr("PUNTA KM/H", "PEAK KM/H"), "#F43F5E"))
        stats.addView(stat("$trips", tr("VIAJES", "TRIPS"), "#F8FAFC"))
    } else {
        stats.addView(stat(String.format("%.1f L", liters), tr("COMBUSTIBLE", "FUEL"), "#F8FAFC"))
        stats.addView(stat(String.format("%.2f €", cost), tr("GASTO", "SPEND"), "#10B981"))
    }
    col.addView(stats)

    // ---- Historial de este vehículo
    col.addView(label(tr("HISTORIAL · $trips", "HISTORY · $trips"), 11f, "#94A3B8", true).apply { setPadding(4, 0, 0, 10) })
    if (cId == selectedGarageCarId) {
        createHistorySelectionBar { renderGarageSection() }?.let { col.addView(it) }
    }
    var count = 0
    for (i in 0 until allTrips.length()) {
        val item = allTrips.getJSONObject(i)
        if (item.optLong("carId", -1L) == cId) {
            count++
            col.addView(createTripHistoryCard(i, item, item.optLong("id", -2L) == highlightedTripId) { renderGarageSection() })
        }
    }
    if (count == 0) col.addView(label(tr("Aún no hay trayectos con este vehículo.", "No trips with this vehicle yet."), 13f, "#64748B"))

    scroll.addView(col)
    return scroll
}
