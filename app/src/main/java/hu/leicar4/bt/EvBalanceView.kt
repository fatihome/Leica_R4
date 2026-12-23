package hu.leicar4.bt

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs

class EvBalanceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var diffEv: Double? = null // + = overexposure, - = underexposure
    private var nightMode = false

    private val d = resources.displayMetrics.density
    private val bgRect = RectF()
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#12110F") }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#473F37")
        style = Paint.Style.STROKE
        strokeWidth = 1f * d
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6B6257")
        strokeWidth = 1.2f * d
    }
    private val zeroTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E0A82E")
        strokeWidth = 2f * d
    }
    private val ledOffPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2A2622") }
    private val ledOnPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ledGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#A89F91")
        textSize = 9.5f * d
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    fun setDiffEv(ev: Double?) {
        diffEv = ev
        invalidate()
    }

    fun setNightMode(enabled: Boolean) {
        nightMode = enabled
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        bgPaint.color = if (nightMode) Color.parseColor("#140405") else Color.parseColor("#12110F")
        bgRect.set(1f * d, 1f * d, w - 1f * d, h - 1f * d)
        canvas.drawRoundRect(bgRect, 10f * d, 10f * d, bgPaint)
        canvas.drawRoundRect(bgRect, 10f * d, 10f * d, borderPaint)

        val padX = 22f * d
        val usableW = w - 2f * padX
        val cy = h * 0.38f
        val lblY = h * 0.80f

        // 13 LED positions: -2.0 to +2.0 in 1/3 EV steps (index 0..12, center = 6)
        val count = 13
        val stepX = usableW / (count - 1)
        val clampedEv = diffEv?.coerceIn(-2.0, 2.0)
        val activeIdx = clampedEv?.let { Math.round((it + 2.0) * 3.0).toInt().coerceIn(0, 12) } ?: -1

        for (i in 0 until count) {
            val x = padX + i * stepX
            val isMajor = (i % 3 == 0)
            val isZero = (i == 6)

            if (isMajor) {
                val p = if (isZero) zeroTickPaint else tickPaint
                canvas.drawLine(x, cy + 7f * d, x, cy + 12f * d, p)
                val txt = when (i) {
                    0 -> "-2"
                    3 -> "-1"
                    6 -> "0"
                    9 -> "+1"
                    else -> "+2"
                }
                lblPaint.color = if (isZero) Color.parseColor("#E0A82E") else Color.parseColor("#A89F91")
                canvas.drawText(txt, x, lblY, lblPaint)
            }

            val r = if (isZero) 5.2f * d else if (isMajor) 4.0f * d else 2.8f * d
            if (i == activeIdx) {
                val c = when {
                    abs(diffEv ?: 9.0) <= 0.25 -> Color.parseColor("#22A06B")
                    abs(diffEv ?: 9.0) <= 0.8 -> Color.parseColor("#E0A82E")
                    else -> Color.parseColor("#FF3B2F")
                }
                ledGlowPaint.color = (c and 0x00FFFFFF) or 0x4D000000
                ledOnPaint.color = c
                canvas.drawCircle(x, cy, r + 4f * d, ledGlowPaint)
                canvas.drawCircle(x, cy, r, ledOnPaint)
            } else {
                canvas.drawCircle(x, cy, r, ledOffPaint)
            }
        }

        // Overflow arrows (< -2.1 EV or > +2.1 EV)
        val ev = diffEv
        if (ev != null && ev < -2.1) {
            lblPaint.color = Color.parseColor("#FF3B2F")
            canvas.drawText("◀", 10f * d, cy + 3.5f * d, lblPaint)
        } else if (ev != null && ev > 2.1) {
            lblPaint.color = Color.parseColor("#FF3B2F")
            canvas.drawText("▶", w - 10f * d, cy + 3.5f * d, lblPaint)
        }
    }
}
