package com.tracker.rutas

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

// =========================================================================================
// MOTOR DE INTERFACES ("SKINS"): Clásica (la de siempre) y Premium (grafito + hielo + champán).
// Todas las pantallas pasan por pc()/roundedBox()/label()/modernButton(), así que el cambio es
// global y NO toca ninguna función: solo colores, formas y tipografía.
// =========================================================================================

internal object Skin {
    @Volatile
    var premium = false

    // Paleta Clásica -> Premium (claves en mayúsculas, sin '#')
    private val premiumMap = mapOf(
        // fondos y superficies
        "070A12" to "08090D", "070B14" to "08090D", "0B0F19" to "0A0B10", "0B0F1A" to "0A0B10",
        "0F172A" to "101319", "161F30" to "151922", "1E293B" to "1C212B", "334155" to "2E3441",
        "26334D" to "2A303D", "1E2D4A" to "1D2638", "132A26" to "13231F", "132238" to "131D2C",
        "3B1D2A" to "33191F",
        // acentos
        "38BDF8" to "6EC1FF", "0284C7" to "3B8FD6", "10B981" to "3DD598",
        "FBBF24" to "E9B965", "F59E0B" to "D99A3E", "FACC15" to "E9B965", "FB923C" to "E58D52", "D97706" to "C47D2B",
        "F43F5E" to "EF5F6B", "A855F7" to "A78BFA",
        // textos
        "F8FAFC" to "F2F4F8", "E2E8F0" to "DCE1E9", "CBD5E1" to "BFC6D2", "94A3B8" to "8A93A3", "64748B" to "697181"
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

    /** Un color "de acento" (saturado) en Premium se dibuja como filete suave, no como neón. */
    fun isAccent(c: Int): Boolean {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        return hsv[1] > 0.35f && hsv[2] > 0.4f
    }

    /** Tipografía: en Premium el "negrita" pasa a "medium" y los números muy grandes a "light". */
    fun typeface(bold: Boolean, sizeSp: Float): Typeface? {
        if (!premium) return null
        return when {
            bold && sizeSp >= 34f -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            bold -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            else -> null
        }
    }
}

/** Color con la paleta de la interfaz activa (sustituye a Color.parseColor en toda la app). */
internal fun pc(hex: String): Int = Skin.color(hex)

// =========================================================================================
// MODO HORIZONTAL
// =========================================================================================

internal fun MainActivity.isLandscape(): Boolean =
    resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

/** Altura de un mapa: la normal en vertical; en horizontal, como mucho el 80% de la pantalla. */
internal fun MainActivity.mapH(base: Int): Int =
    if (isLandscape()) minOf(base, (resources.displayMetrics.heightPixels * 0.80f).toInt()) else base

/** Margen lateral de las páginas: en horizontal se centran para que no se estiren de borde a borde. */
internal fun MainActivity.pageHPad(base: Int = 32): Int =
    if (isLandscape()) maxOf(base, (resources.displayMetrics.widthPixels * 0.14f).toInt()) else base

// =========================================================================================
// DESLIZAR LATERALMENTE ENTRE HISTORIALES (vehículos)
// =========================================================================================

/** LinearLayout que detecta un gesto lateral rápido sin impedir el scroll ni los toques de sus hijos. */
internal class SwipeLayout(ctx: Context) : LinearLayout(ctx) {
    var onSwipe: ((Int) -> Unit)? = null

    private val detector = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (e1 == null) return false
            val dx = e2.x - e1.x
            val dy = e2.y - e1.y
            if (Math.abs(dx) > 170f && Math.abs(dx) > Math.abs(dy) * 2f && Math.abs(velocityX) > 700f) {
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

// =========================================================================================
// PÍLDORA DE AJUSTES: Clásica | Premium
// =========================================================================================

internal fun MainActivity.createSkinPill(onChange: (Int) -> Unit): android.view.View {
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
            setTextColor(pc(if (active) "#0B0F19" else "#94A3B8"))
            background = if (active) roundedBox("#38BDF8", 56f) else null
            setPadding(10, 22, 10, 22)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { if (!active) onChange(idx) }
        }
        pill.addView(seg)
    }
    return pill
}

/** Garaje: deslizar a los lados pasa al historial del vehículo siguiente/anterior. */
internal fun MainActivity.swipeGarageVehicle(dir: Int) {
    val cars = getCarsArray()
    val n = cars.length()
    if (n < 2) return
    var cur = 0
    for (i in 0 until n) if (cars.getJSONObject(i).getLong("id") == selectedGarageCarId) cur = i
    val next = ((cur + dir) % n + n) % n
    selectedGarageCarId = cars.getJSONObject(next).getLong("id")
    renderGarageSection()
}
