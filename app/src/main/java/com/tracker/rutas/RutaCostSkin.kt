package com.tracker.rutas

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

// =========================================================================================
// SISTEMA DE DISEÑO. Dos interfaces: Clásica (la de siempre) y Premium
// (negro puro para pantallas OLED + morado, tipografía fina, botones tipo píldora,
// panel de datos con la velocidad como protagonista y barra inferior flotante).
// Las funciones son idénticas en las dos: solo cambia cómo se ven.
// =========================================================================================

internal object Skin {
    @Volatile
    var premium = false

    // Paleta Clásica -> Premium (claves en mayúsculas, sin '#')
    private val premiumMap = mapOf(
        // fondos y superficies: negro puro (OLED) con un matiz violeta
        "070A12" to "000000", "070B14" to "000000", "0B0F19" to "000000", "0B0F1A" to "000000",
        "0F172A" to "08060D", "161F30" to "100C18", "1E293B" to "181122", "334155" to "2B2240",
        "26334D" to "251C35", "1E2D4A" to "1B1030", "132A26" to "0F1F1B", "132238" to "16102A",
        "3B1D2A" to "2A0F1A",
        // acentos: violeta como color de marca; verde menta, coral y champán para los datos
        "38BDF8" to "A78BFA", "0284C7" to "6D28D9", "10B981" to "34D399",
        "FBBF24" to "F2C46D", "F59E0B" to "E5A94A", "FACC15" to "F2C46D", "FB923C" to "F29A5C", "D97706" to "C98A2E",
        "F43F5E" to "FB7185", "A855F7" to "C084FC",
        // textos
        "F8FAFC" to "F5F3FF", "E2E8F0" to "E4DEF2", "CBD5E1" to "C9C0DA", "94A3B8" to "9A90B0", "64748B" to "6B6282"
    )

    fun color(hex: String): Int {
        if (!premium) return Color.parseColor(hex)
        val h = hex.removePrefix("#").uppercase()
        return when (h.length) {
            6 -> Color.parseColor("#" + (premiumMap[h] ?: h))
            8 -> Color.parseColor("#" + h.substring(0, 2) + (premiumMap[h.substring(2)] ?: h.substring(2)))
            else -> Color.parseColor(hex)
        }
    }

    fun lighten(c: Int, f: Float): Int {
        val r = (Color.red(c) + (255 - Color.red(c)) * f).toInt().coerceIn(0, 255)
        val g = (Color.green(c) + (255 - Color.green(c)) * f).toInt().coerceIn(0, 255)
        val b = (Color.blue(c) + (255 - Color.blue(c)) * f).toInt().coerceIn(0, 255)
        return Color.argb(Color.alpha(c), r, g, b)
    }

    fun withAlpha(c: Int, a: Int): Int = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

    /** Un color "de acento" (saturado) se dibuja como filete suave en Premium, no como neón. */
    fun isAccent(c: Int): Boolean {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        return hsv[1] > 0.35f && hsv[2] > 0.4f
    }

    /** Tipografía: "negrita" pasa a "medium" y los números muy grandes a "light". */
    fun typeface(bold: Boolean, sizeSp: Float): Typeface? {
        if (!premium) return null
        return when {
            bold && sizeSp >= 34f -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            bold -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            else -> null
        }
    }

    private val leadingSymbols = Regex("^[\\p{So}\\p{Sk}\\uFE0F\\u200D\\u20E3\\s]+")

    /**
     * Frases más limpias en Premium: sin el emoji inicial y, si estaba TODO EN MAYÚSCULAS,
     * en minúsculas normales ("▶ INICIAR RUTA" -> "Iniciar ruta"). Si solo hay emoji, no se toca.
     */
    fun clean(s: String): String {
        if (!premium) return s
        var t = s.trim()
        val m = leadingSymbols.find(t)
        if (m != null && m.value.isNotEmpty() && m.value.length < t.length) {
            val rest = t.substring(m.value.length)
            if (rest.any { it.isLetter() }) t = rest
        }
        val letters = t.filter { it.isLetter() }
        if (letters.length > 3 && letters == letters.uppercase()) {
            t = t.lowercase().replaceFirstChar { it.uppercase() }
        }
        return t
    }
}

/** Color con la paleta de la interfaz activa (sustituye a Color.parseColor en toda la app). */
internal fun pc(hex: String): Int = Skin.color(hex)

// ---------- formas Premium ----------

internal fun primaryPill(radius: Float = 100f): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.parseColor("#8B5CF6"), Color.parseColor("#6D28D9"))).apply {
        cornerRadius = radius
    }

internal fun ghostPill(strokeHex: String = "#3A2F55", radius: Float = 100f): GradientDrawable =
    GradientDrawable().apply {
        setColor(Color.TRANSPARENT)
        cornerRadius = radius
        setStroke(2, Color.parseColor(strokeHex))
    }

internal fun dangerPill(radius: Float = 100f): GradientDrawable =
    GradientDrawable().apply {
        setColor(Color.parseColor("#2A0F1A"))
        cornerRadius = radius
        setStroke(2, Color.parseColor("#6B2A3A"))
    }

private val neutralFills = setOf("1E293B", "334155", "0F172A", "161F30", "26334D")

/** Estilo Premium de un botón según su color clásico: neutro -> contorno, rojo -> peligro, resto -> morado. */
internal fun premiumButtonStyle(btn: Button, bgHex: String) {
    val h = bgHex.removePrefix("#").uppercase().takeLast(6)
    when {
        h in neutralFills -> {
            btn.background = ghostPill()
            btn.setTextColor(Color.parseColor("#E4DEF2"))
        }
        h == "F43F5E" -> {
            btn.background = dangerPill()
            btn.setTextColor(Color.parseColor("#FB7185"))
        }
        else -> {
            btn.background = primaryPill()
            btn.setTextColor(Color.WHITE)
        }
    }
    btn.setPadding(maxOf(btn.paddingLeft, 30), maxOf(btn.paddingTop, 20), maxOf(btn.paddingRight, 30), maxOf(btn.paddingBottom, 20))
    btn.stateListAnimator = null
}

/** Chip pequeño de la barra superior del mapa. */
internal fun premiumChip(btn: Button, highlighted: Boolean = false) {
    btn.text = Skin.clean(btn.text.toString())
    btn.textSize = 12f
    btn.letterSpacing = 0.02f
    btn.setTypeface(Skin.typeface(true, 12f), Typeface.NORMAL)
    if (highlighted) {
        btn.background = primaryPill()
        btn.setTextColor(Color.WHITE)
    } else {
        btn.background = ghostPill("#2E2447")
        btn.setTextColor(Color.parseColor("#E4DEF2"))
    }
    btn.stateListAnimator = null
}

/** Botón de acción (iniciar / finalizar / pausa / reanudar): mismo comportamiento, aspecto según la interfaz. */
internal fun MainActivity.styleActionButton(btn: Button?, kind: String, text: String) {
    if (btn == null) return
    btn.text = if (Skin.premium) Skin.clean(text) else text
    if (!Skin.premium) {
        when (kind) {
            "stop" -> { btn.background = roundedBox("#F43F5E", 24f); btn.setTextColor(Color.WHITE) }
            "start" -> { btn.background = roundedBox("#10B981", 24f); btn.setTextColor(pc("#0B0F19")) }
            "resume" -> btn.background = roundedBox("#10B981", 24f)
            "pause" -> btn.background = roundedBox("#F59E0B", 24f)
        }
        return
    }
    if (btn === btnStartStop || btn === btnPauseResume) {
        // Premium: control principal redondo (▶ / ■) y pausa circular
        when (kind) {
            "stop" -> premiumRoundAction(btn, "■", "#FB7185", "#E11D48", null)
            "pause" -> premiumRoundAction(btn, "❚❚", null, null, "#3A2F55")
            else -> premiumRoundAction(btn, "▶", "#8B5CF6", "#6D28D9", null)
        }
        btn.textSize = if (btn === btnStartStop) 34f else 18f
        return
    }
    when (kind) {
        "stop" -> { btn.background = dangerPill(); btn.setTextColor(Color.parseColor("#FB7185")) }
        "pause" -> { btn.background = ghostPill(); btn.setTextColor(Color.parseColor("#E4DEF2")) }
        else -> { btn.background = primaryPill(); btn.setTextColor(Color.WHITE) }
    }
}

// =========================================================================================
// PANEL DE DATOS PREMIUM (pantalla principal): la velocidad manda; el resto, en rejilla 3x2
// =========================================================================================

internal fun MainActivity.buildPremiumTelemetry(bottomHud: LinearLayout) {
    val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
    val match = ViewGroup.LayoutParams.MATCH_PARENT

    val speedBlock = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(match, wrap).apply { bottomMargin = 10 }
    }
    tvSpeed = label("0", 96f, "#F8FAFC", true).apply {
        gravity = Gravity.CENTER
        includeFontPadding = false
    }
    speedBlock.addView(tvSpeed)
    speedBlock.addView(label("KM/H", 12f, "#38BDF8", true).apply {
        gravity = Gravity.CENTER
        letterSpacing = 0.35f
    })
    bottomHud.addView(speedBlock)

    fun cell(value: TextView, caption: TextView): LinearLayout {
        value.gravity = Gravity.CENTER
        caption.gravity = Gravity.CENTER
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, wrap, 1f)
            addView(value)
            addView(caption)
        }
    }

    tvMaxSpeed = label("0 km/h", 19f, "#F43F5E", true).apply { setPadding(0, 0, 0, 2) }
    tvAvgSpeed = label("0 km/h", 19f, "#F8FAFC", true).apply { setPadding(0, 0, 0, 2) }
    tvDistance = label("0.00 km", 19f, "#F8FAFC", true).apply { setPadding(0, 0, 0, 2) }
    tvElapsed = label("00:00", 19f, "#F8FAFC", true).apply { setPadding(0, 0, 0, 2) }
    tvCost = label("0.00 €", 19f, "#10B981", true).apply { setPadding(0, 0, 0, 2) }
    tvLiters = label("0.0 L", 19f, "#F8FAFC", true).apply { setPadding(0, 0, 0, 2) }
    tvCostTitleHud = label(tr("COSTE", "COST"), 10f, "#94A3B8", true)
    tvLitersTitleHud = label(tr("LITROS", "LITERS"), 10f, "#94A3B8", true)

    val row1 = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(match, wrap).apply { bottomMargin = 16 }
        addView(cell(tvMaxSpeed!!, label(tr("PUNTA", "PEAK"), 10f, "#94A3B8", true)))
        addView(cell(tvAvgSpeed!!, label(tr("MEDIA", "AVG"), 10f, "#94A3B8", true)))
        addView(cell(tvDistance!!, label(tr("DISTANCIA", "DISTANCE"), 10f, "#94A3B8", true)))
    }
    val costCell = cell(tvCost!!, tvCostTitleHud!!).apply {
        setOnClickListener { if (!isActiveVehicleBike()) showQuickFuelAdjustDialog() }
    }
    val row2 = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(match, wrap).apply { bottomMargin = 20 }
        addView(cell(tvElapsed!!, label(tr("TIEMPO", "TIME"), 10f, "#94A3B8", true)))
        addView(costCell)
        addView(cell(tvLiters!!, tvLitersTitleHud!!))
    }
    bottomHud.addView(row1)
    bottomHud.addView(row2)
}

// =========================================================================================
// BARRA INFERIOR PREMIUM: píldora flotante; la pestaña activa se expande con su nombre
// =========================================================================================

internal fun MainActivity.styleDockPremium(pos: Int) {
    val land = isLandscape()
    bottomDockButtons.forEachIndexed { idx, box ->
        val active = idx == pos
        val icon = box.getChildAt(0) as? TextView
        val label = box.getChildAt(1) as? TextView
        icon?.alpha = if (active) 1f else 0.55f
        label?.visibility = if (active || land) View.VISIBLE else View.GONE
        label?.setTextColor(Color.parseColor(if (active) "#F5F3FF" else "#9A90B0"))
        label?.setTypeface(Skin.typeface(true, 12f), Typeface.NORMAL)
        label?.textSize = 11f
        box.background = if (active) {
            GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.parseColor("#2A1B4D"), Color.parseColor("#1B1033"))).apply {
                cornerRadius = 80f
                setStroke(2, Color.parseColor("#4C3A7A"))
            }
        } else null
        if (!land) {
            val lp = box.layoutParams as? LinearLayout.LayoutParams
            if (lp != null) {
                lp.weight = if (active) 1.9f else 1f
                box.layoutParams = lp
            }
        }
    }
}

// =========================================================================================
// MODO HORIZONTAL
// =========================================================================================

internal fun MainActivity.isLandscape(): Boolean =
    resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

/** Altura de un mapa: la normal en vertical; en horizontal, como mucho el 80% de la pantalla. */
internal fun MainActivity.mapH(base: Int): Int =
    if (isLandscape()) minOf(base, (resources.displayMetrics.heightPixels * 0.80f).toInt()) else base

/** Margen lateral de las páginas: en horizontal se centran; en Premium, algo más de aire. */
internal fun MainActivity.pageHPad(base: Int = 32): Int {
    val b = if (Skin.premium) base + 10 else base
    return if (isLandscape()) maxOf(b, (resources.displayMetrics.widthPixels * 0.14f).toInt()) else b
}

// =========================================================================================
// DESLIZAR LATERALMENTE ENTRE HISTORIALES (vehículos)
// El detector vive en el propio ScrollView y mira TODOS los toques antes de que el scroll
// vertical pueda quedárselos (por eso antes no respondía).
// =========================================================================================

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

/** Transición lateral al cambiar de vehículo: sale por un lado, el contenido cambia y entra por el otro. */
internal fun animateSwap(v: View, dir: Int, change: () -> Unit) {
    v.animate().cancel()
    v.animate().translationX(-dir * 90f).alpha(0f).setDuration(90L).withEndAction {
        change()
        v.translationX = dir * 90f
        v.animate().translationX(0f).alpha(1f).setDuration(140L).start()
    }.start()
}

/** Garaje: deslizar a los lados (o tocar las flechas) pasa al historial del vehículo siguiente/anterior. */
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

/** Cabecera del historial de un vehículo con flechas ‹ › (alternativa táctil al deslizamiento). */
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

// =========================================================================================
// PÍLDORA DE AJUSTES: Clásica | Premium
// =========================================================================================

internal fun MainActivity.createSkinPill(onChange: (Int) -> Unit): View {
    val selected = if (Skin.premium) 1 else 0
    val pill = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        background = roundedBox("#0F172A", 60f, "#26334D")
        setPadding(6, 6, 6, 6)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 6 }
    }
    val names = listOf(tr("Clásica", "Classic"), tr("✦ Premium", "✦ Premium"))
    names.forEachIndexed { idx, name ->
        val active = idx == selected
        val seg = TextView(this).apply {
            text = name
            textSize = 14f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(if (active && Skin.premium) Color.WHITE else pc(if (active) "#0B0F19" else "#94A3B8"))
            background = if (active) (if (Skin.premium) primaryPill() else roundedBox("#38BDF8", 56f)) else null
            setPadding(10, 22, 10, 22)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { if (!active) onChange(idx) }
        }
        pill.addView(seg)
    }
    return pill
}
