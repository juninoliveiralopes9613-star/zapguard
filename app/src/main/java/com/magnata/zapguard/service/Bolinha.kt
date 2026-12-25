package com.magnata.zapguard.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import com.magnata.zapguard.ui.Rosto
import com.magnata.zapguard.util.Prefs

private const val SOLTA = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

/** A bolinha que flutua no canto direito. Toque grava/termina, segurar troca o modo. */
class Bolinha(
    private val svc: AccessibilityService,
    private val aoTocar: () -> Unit,
    private val aoSegurar: () -> Unit
) {
    private val wm = svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var view: Rosto? = null
    private var inicio = 0L
    var cara = Rosto.Cara.PRONTA
        private set

    fun mostra() {
        if (view != null) return
        val d = svc.resources.displayMetrics.density
        val v = Rosto(svc)
        val p = WindowManager.LayoutParams(
            (60 * d).toInt(), (80 * d).toInt(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, SOLTA, PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (6 * d).toInt()
            y = Prefs.bolaY(svc).takeIf { it >= 0 } ?: (120 * d).toInt()
        }
        gestos(v, p)
        try { wm.addView(v, p); view = v; pinta() } catch (_: Exception) {}
    }

    fun esconde() {
        view?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        view = null
    }

    /** a tela preta entra por cima; isso põe a bolinha na frente dela de novo */
    fun praFrente() { if (view != null) { esconde(); mostra() } }

    fun muda(c: Rosto.Cara) {
        if (c == Rosto.Cara.GRAVANDO && cara != c) inicio = SystemClock.elapsedRealtime()
        cara = c
        pinta()
    }

    private fun pinta() {
        view?.let {
            it.inicio = inicio
            it.cara = cara
            it.contentDescription = when (cara) {
                Rosto.Cara.GRAVANDO -> "Terminar de gravar"
                Rosto.Cara.ABRINDO -> "Abrindo"
                Rosto.Cara.SALVANDO -> "Guardando"
                else -> "Gravar a chamada"
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun gestos(v: View, p: WindowManager.LayoutParams) {
        var y0 = 0; var moveu = false
        val g = GestureDetector(svc, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean { y0 = p.y; moveu = false; return true }
            override fun onSingleTapUp(e: MotionEvent): Boolean { v.performClick(); return true }
            override fun onLongPress(e: MotionEvent) { aoSegurar() }
            override fun onScroll(a: MotionEvent?, b: MotionEvent, dx: Float, dy: Float): Boolean {
                a ?: return false
                moveu = true
                val max = (svc.resources.displayMetrics.heightPixels - v.height).coerceAtLeast(0)
                p.y = (y0 + b.rawY - a.rawY).toInt().coerceIn(0, max)
                try { wm.updateViewLayout(v, p) } catch (_: Exception) {}
                return true
            }
        })
        v.setOnClickListener { aoTocar() }
        v.setOnTouchListener { _, e ->
            g.onTouchEvent(e)
            if (e.actionMasked == MotionEvent.ACTION_UP && moveu) Prefs.setBolaY(svc, p.y)
            true
        }
    }
}

/** Cobre a tela de preto enquanto grava. Dois toques mostram a chamada por alguns segundos. */
class TelaPreta(private val svc: AccessibilityService) {
    private val wm = svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val relogio = Handler(Looper.getMainLooper())
    private var view: View? = null

    @SuppressLint("ClickableViewAccessibility")
    fun mostra() {
        if (view != null) return
        val t = Point()
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.let { t.set(it.width(), it.height()) }
        else wm.defaultDisplay.getRealSize(t)
        val caixa = FrameLayout(svc).apply { setBackgroundColor(0xFF000000.toInt()) }
        val dica = TextView(svc).apply {
            text = "Gravando só o áudio.\nToca 2 vezes pra ver a chamada."
            setTextColor(0xFF8A8A8A.toInt()); textSize = 15f; gravity = Gravity.CENTER
        }
        caixa.addView(dica, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        relogio.postDelayed({ dica.visibility = View.GONE }, 5000)
        val p = WindowManager.LayoutParams(
            t.x, t.y, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            SOLTA or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= 30) layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            else if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        val g = GestureDetector(svc, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onDoubleTap(e: MotionEvent): Boolean {
                caixa.visibility = View.GONE
                relogio.postDelayed({ caixa.visibility = View.VISIBLE }, 6000)
                return true
            }
        })
        caixa.setOnTouchListener { _, e -> g.onTouchEvent(e); true }
        try { wm.addView(caixa, p); view = caixa } catch (_: Exception) {}
    }

    fun esconde() {
        relogio.removeCallbacksAndMessages(null)
        view?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        view = null
    }
}
