package com.agdesign.agcinemacamera

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** Lightweight composition guides drawn over the live camera preview. */
class FrameGuideOverlay(context: Context) : View(context) {
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCCFFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * resources.displayMetrics.density
    }
    private val safePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xAAFFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1f * resources.displayMetrics.density
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(7f, 6f), 0f)
    }
    private var mode = 0

    fun setMode(value: Int) {
        mode = value.coerceIn(0, 3)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (mode == 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        when (mode) {
            1 -> {
                val thirdW = w / 3f
                val thirdH = h / 3f
                canvas.drawLine(thirdW, 0f, thirdW, h, linePaint)
                canvas.drawLine(thirdW * 2f, 0f, thirdW * 2f, h, linePaint)
                canvas.drawLine(0f, thirdH, w, thirdH, linePaint)
                canvas.drawLine(0f, thirdH * 2f, w, thirdH * 2f, linePaint)
            }
            2 -> {
                canvas.drawLine(w / 2f, h * 0.43f, w / 2f, h * 0.57f, linePaint)
                canvas.drawLine(w * 0.43f, h / 2f, w * 0.57f, h / 2f, linePaint)
                canvas.drawCircle(w / 2f, h / 2f, 7f * resources.displayMetrics.density, linePaint)
            }
            3 -> {
                val insetX = w * 0.1f
                val insetY = h * 0.1f
                canvas.drawRect(insetX, insetY, w - insetX, h - insetY, safePaint)
            }
        }
    }
}

/** Luma histogram from the CameraX analysis stream (not a RAW sensor waveform). */
class HistogramOverlay(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC101318.toInt() }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE7E9EC.toInt() }
    private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x88FFFFFF.toInt()
        strokeWidth = density
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textSize = 9f * density
    }
    private var bins = IntArray(64)

    fun setHistogram(values: IntArray) {
        if (values.size == 64) {
            bins = values.copyOf()
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawRoundRect(0f, 0f, w, h, 8f * density, 8f * density, backgroundPaint)
        val left = 8f * density
        val right = w - 8f * density
        val top = 19f * density
        val bottom = h - 10f * density
        canvas.drawText("HISTOGRAMA  •  LUMA", left, 12f * density, textPaint)
        canvas.drawLine(left, bottom, right, bottom, axisPaint)
        canvas.drawLine(left, top, left, bottom, axisPaint)
        val maxValue = (bins.maxOrNull() ?: 1).coerceAtLeast(1).toFloat()
        val slot = (right - left) / bins.size
        bins.forEachIndexed { index, value ->
            val barHeight = (bottom - top) * value / maxValue
            val x = left + index * slot
            canvas.drawRect(x + 0.5f * density, bottom - barHeight, x + slot - 0.5f * density, bottom, barPaint)
        }
    }
}
