package hu.leicar4.bt

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.max

class SpectrumBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val labels = arrayOf("F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "CLR", "NIR")
    private val subLabels = arrayOf("415", "445", "480", "515", "555", "590", "630", "680", "vis", "910")
    private val barColors = intArrayOf(
        Color.parseColor("#8B5CF6"), // F1 415nm violet
        Color.parseColor("#6366F1"), // F2 445nm indigo
        Color.parseColor("#3B82F6"), // F3 480nm blue
        Color.parseColor("#06B6D4"), // F4 515nm cyan
        Color.parseColor("#22C55E"), // F5 555nm green
        Color.parseColor("#EAB308"), // F6 590nm yellow
        Color.parseColor("#F97316"), // F7 630nm orange
        Color.parseColor("#EF4444"), // F8 680nm red
        Color.parseColor("#E5E7EB"), // CLR visible
        Color.parseColor("#EC4899")  // NIR 910nm
    )

    private var values = IntArray(10)
    private var hasData = false

    private val density = resources.displayMetrics.density
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bgBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1E222D")
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#252A36")
        strokeWidth = 1f * density
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#D1D5DB")
        textAlign = Paint.Align.CENTER
        textSize = 10f * density
        isFakeBoldText = true
    }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6B7280")
        textAlign = Paint.Align.CENTER
        textSize = 8.5f * density
    }
    private val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#9CA3AF")
        textAlign = Paint.Align.CENTER
        textSize = 8.5f * density
    }
    private val rect = RectF()

    fun setChannels(ch: IntArray) {
        if (ch.size >= 10) {
            for (i in 0 until 10) values[i] = max(0, ch[i])
            hasData = true
            invalidate()
        }
    }

    fun clearData() {
        values = IntArray(10)
        hasData = false
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val padL = 6f * density
        val padR = 6f * density
        val padTop = 18f * density
        val padBot = 28f * density
        val chartH = max(20f, h - padTop - padBot)
        val chartBottom = padTop + chartH

        // Horizontal reference grid
        for (i in 0..3) {
            val y = padTop + chartH * (i / 3f)
            canvas.drawLine(padL, y, w - padR, y, gridPaint)
        }

        val maxVal = max(100, values.maxOrNull() ?: 100)
        val colW = (w - padL - padR) / 10f
        val barW = colW * 0.62f
        val corner = 4f * density

        for (i in 0 until 10) {
            val cx = padL + colW * i + colW * 0.5f
            val left = cx - barW * 0.5f
            val right = cx + barW * 0.5f

            // Background slot
            rect.set(left, padTop, right, chartBottom)
            canvas.drawRoundRect(rect, corner, corner, bgBarPaint)

            // Active bar
            val v = values[i]
            val ratio = if (hasData) (v.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f) else 0f
            val barH = if (v > 0) max(3f * density, chartH * ratio) else 0f
            if (barH > 0f) {
                barPaint.color = barColors[i]
                rect.set(left, chartBottom - barH, right, chartBottom)
                canvas.drawRoundRect(rect, corner, corner, barPaint)
            }

            // Numeric value above bar
            val numStr = if (!hasData) "-" else if (v >= 10000) "${v / 1000}k" else v.toString()
            valPaint.color = if (v >= 29500) Color.parseColor("#FF3B30") else Color.parseColor("#9CA3AF")
            canvas.drawText(numStr, cx, padTop - 4f * density, valPaint)

            // Bottom labels
            canvas.drawText(labels[i], cx, chartBottom + 12f * density, labelPaint)
            canvas.drawText(subLabels[i], cx, chartBottom + 23f * density, subPaint)
        }
    }
}
