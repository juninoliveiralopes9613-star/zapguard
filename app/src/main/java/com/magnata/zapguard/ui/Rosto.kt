package com.magnata.zapguard.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.math.min
import kotlin.math.sin

/** Bolinha preta com olhinhos puxados e boca curvada, tudo branco. Usada na chamada e na tela da senha. */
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
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = 0xFFFFFFFF.toInt()
    }
    private val letra = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
        setShadowLayer(3 * d, 0f, 0f, 0xFF000000.toInt())
    }
    private val boca = Path()
    private val olho = Path()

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

        // olhos: so brancos, fininhos e puxados pro lado; passeiam e piscam
        val fechado = cara == Cara.DORMINDO
        val alto = when {
            fechado -> .12f
            cara == Cara.ABRINDO || cara == Cara.SALVANDO -> .45f
            t % 3300 < 140 -> .1f
            else -> 1f
        }
        val vx = (sin(t / 800.0) * 2.2).toFloat() * u
        val vy = (sin(t / 1270.0) * 1.1).toFloat() * u
        for (s in intArrayOf(-1, 1)) {
            cv.save()
            cv.translate(cx + s * 10.5f * u + vx, cy - 4.5f * u + vy)
            cv.rotate(-14f * s)                  // canto de fora mais alto
            cv.scale(1f, alto)
            olho.reset()
            olho.moveTo(-7.6f * u, 0f)
            olho.quadTo(0f, -6.4f * u, 7.6f * u, 0f)
            olho.quadTo(0f, 4.6f * u, -7.6f * u, 0f)
            olho.close()
            cv.drawPath(olho, branco)
            cv.restore()
        }

        // boca: linha curvada que de vez em quando abre (gravando, abre mais)
        val ciclo = if (grava) 1500 else 4600
        val fase = (t % ciclo) / 650f
        val abre = if (!fechado && fase < 1f) sin(fase * Math.PI).toFloat() else 0f
        val by = cy + 8.5f * u + vy * .5f
        val bx = cx + vx * .5f
        val larga = (8.5f - 1.5f * abre) * u
        boca.reset()
        boca.moveTo(bx - larga, by)
        boca.quadTo(bx, by + (8.5f + 7f * abre) * u, bx + larga, by)
        if (abre > .05f) {
            boca.quadTo(bx, by + (8.5f - 6f * abre) * u, bx - larga, by)
            cv.drawPath(boca, branco)
        }
        traco.strokeWidth = 2.3f * u
        cv.drawPath(boca, traco)

        if (grava && height > lado + 8 * d) {
            letra.textSize = 12 * d
            val seg = (t - inicio) / 1000
            cv.drawText("%d:%02d".format(seg / 60, seg % 60), cx, lado + 13 * d, letra)
        }
        if (isShown) postInvalidateDelayed(if (fechado) 400 else 50)
    }
}
