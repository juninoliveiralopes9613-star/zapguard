package com.magnata.zapguard.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.SystemClock
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.magnata.zapguard.ui.Rosto
import com.magnata.zapguard.util.Prefs

private const val SOLTA = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

/** A bolinha que flutua no canto direito. Toque grava, outro toque termina. Segurar troca o gravador. Dá pra arrastar. */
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
            (46 * d).toInt(), (64 * d).toInt(),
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
            override fun onLongPress(e: MotionEvent) { if (!moveu) aoSegurar() }
            override fun onSingleTapUp(e: MotionEvent): Boolean { v.performClick(); return true }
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
