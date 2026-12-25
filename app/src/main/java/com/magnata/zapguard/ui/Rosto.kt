package com.magnata.zapguard.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/** Bolinha preta com olhinhos e boca brancos. Usada na chamada e na tela da senha. */
class Rosto @JvmOverloads constructor(c: Context, a: AttributeSet? = null) : View(c, a) {

    enum class Cara { PRONTA, ABRINDO, GRAVANDO, SALVANDO, DORMINDO }

    var cara = Cara.PRONTA
        set(v) { field = v; invalidate() }
    var inicio = 0L
    private val d = resources.displayMetrics.density
    private val preto = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF000000.toInt() }
    private val branco = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val aro = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val traco = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = 0xFFFFFFFF.toInt()
    }
    private val letra = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
        setShadowLayer(3 * d, 0f, 0f, 0xFF000000.toInt())
    }
    private val r = RectF()
    private val boca = Path()

    override fun onDraw(cv: Canvas) {
        val t = SystemClock.elapsedRealtime()
        val grava = cara == Cara.GRAVANDO
        val lado = min(width.toFloat(), height.toFloat())
        val u = lado / 60f                       // medidas pensadas numa bolinha de 60
        val cx = width / 2f; val cy = lado / 2f
        cv.drawCircle(cx, cy, 28 * u, preto)
        aro.strokeWidth = (if (grava) 2.6f else 1.2f) * u
        aro.color = if (grava) 0xFFFF3B30.toInt() else 0x66FFFFFF
        if (grava) aro.alpha = (150 + 105 * sin(t / 260.0)).toInt()
        cv.drawCircle(cx, cy, 27.5f * u, aro)

        // olhos: passeiam pros lados e piscam
        val fechado = cara == Cara.DORMINDO
        val pisca = when {
            cara == Cara.ABRINDO || cara == Cara.SALVANDO -> .35f
            t % 3300 < 140 -> .08f
            else -> 1f
        }
        val vx = (sin(t / 700.0) * 2.6).toFloat() * u
        val vy = (sin(t / 1130.0) * 1.5).toFloat() * u
        for (s in intArrayOf(-1, 1)) {
            val ox = cx + s * 9.5f * u; val oy = cy - 5 * u
            if (fechado) {
                traco.strokeWidth = 2.6f * u
                r.set(ox - 6 * u, oy - 3 * u, ox + 6 * u, oy + 5 * u)
                cv.drawArc(r, 20f, 140f, false, traco)
            } else {
                r.set(ox - 7 * u, oy - 8.5f * u * pisca, ox + 7 * u, oy + 8.5f * u * pisca)
                cv.drawOval(r, branco)
                if (pisca > .5f) cv.drawCircle(ox + vx, oy + vy, 3.5f * u, preto)
            }
        }

        // boca: sorriso parado, abrindo e fechando enquanto grava
        val by = cy + 11.5f * u
        if (grava) {
            val h = (1.6f + 4.2f * abs(sin(t / 170.0) * sin(t / 410.0)).toFloat()) * u
            r.set(cx - 6.5f * u, by - h, cx + 6.5f * u, by + h)
            cv.drawOval(r, branco)
        } else {
            boca.reset()
            boca.moveTo(cx - 8 * u, by - 1.5f * u)
            boca.quadTo(cx, by + (if (fechado) 5f else 11f) * u, cx + 8 * u, by - 1.5f * u)
            if (fechado) { traco.strokeWidth = 2.6f * u; cv.drawPath(boca, traco) }
            else { boca.close(); cv.drawPath(boca, branco) }
        }

        if (grava && height > lado + 8 * d) {
            letra.textSize = 13 * d
            val seg = (t - inicio) / 1000
            cv.drawText("%d:%02d".format(seg / 60, seg % 60), cx, lado + 14 * d, letra)
        }
        if (isShown) postInvalidateDelayed(if (fechado) 400 else 50)
    }
}
