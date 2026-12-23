package hu.leicar4.bt

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.max

class ApertureCurveView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    // 7 points (0 .. -6 EV), values in 250 us steps (0..240 -> 0..60 ms)
    private val steps = intArrayOf(4, 36, 70, 128, 161, 196, 231)
    private val xLabels = arrayOf("0", "-1", "-2", "-3", "-4", "-5", "-6 FÉ")

    private val d = resources.displayMetrics.density
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0E1016") }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#232836")
        strokeWidth = 1f * d
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#D91E2A")
        strokeWidth = 2.4f * d
        style = Paint.Style.STROKE
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF453A")
    }
    private val lblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#9CA3AF")
        textSize = 9f * d
        textAlign = Paint.Align.CENTER
    }
    private val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F59E0B")
        textSize = 8.5f * d
        textAlign = Paint.Align.CENTER
    }
    private val path = Path()
    private val bgRect = RectF()

    fun setPoints(pts: IntArray) {
        if (pts.size >= 7) {
            for (i in 0 until 7) steps[i] = pts[i].coerceIn(0, 240)
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        bgRect.set(0f, 0f, w, h)
        canvas.drawRoundRect(bgRect, 10f * d, 10f * d, bgPaint)

        val padL = 24f * d
        val padR = 16f * d
        val padT = 18f * d
        val padB = 22f * d
        val cw = max(20f, w - padL - padR)
        val ch = max(20f, h - padT - padB)
        val bottom = padT + ch

        // Horizontal grid: 0, 20, 40, 60 ms
        for (i in 0..3) {
            val y = bottom - ch * (i / 3f)
            canvas.drawLine(padL, y, w - padR, y, gridPaint)
            lblPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("${i * 20}", padL - 4f * d, y + 3f * d, lblPaint)
        }

        lblPaint.textAlign = Paint.Align.CENTER
        path.reset()
        for (i in 0 until 7) {
            val x = padL + cw * (i / 6f)
            val ms = steps[i] * 0.25f
            val y = bottom - ch * (ms / 60f).coerceIn(0f, 1f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            canvas.drawText(xLabels[i], x, bottom + 14f * d, lblPaint)
        }
        canvas.drawPath(path, linePaint)

        for (i in 0 until 7) {
            val x = padL + cw * (i / 6f)
            val ms = steps[i] * 0.25f
            val y = bottom - ch * (ms / 60f).coerceIn(0f, 1f)
            canvas.drawCircle(x, y, 4f * d, dotPaint)
            canvas.drawText(String.format("%.1f", ms), x, y - 7f * d, valPaint)
        }
    }
}
