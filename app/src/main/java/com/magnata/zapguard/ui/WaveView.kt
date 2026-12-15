package com.magnata.zapguard.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

/** Barrinhas de áudio ao vivo (estilo gravador). Alimentado por push(amplitude). */
class WaveView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private val amps = ArrayDeque<Float>()
    private val maxBars = 64
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2AA66E")
        strokeCap = Paint.Cap.ROUND
    }

    fun push(level: Float) {
        amps.addLast(level.coerceIn(0f, 1f))
        while (amps.size > maxBars) amps.removeFirst()
        invalidate()
    }

    fun clear() { amps.clear(); invalidate() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val n = maxBars
        val w = width.toFloat(); val h = height.toFloat()
        val gap = w / n
        val bw = gap * 0.55f
        paint.strokeWidth = bw
        val list = amps.toList()
        val mid = h / 2f
        for (i in 0 until n) {
            val lv = list.getOrNull(list.size - n + i) ?: 0f
            val bh = (h * 0.9f) * (0.04f + lv)
            val x = i * gap + gap / 2f
            canvas.drawLine(x, mid - bh / 2f, x, mid + bh / 2f, paint)
        }
    }
}
