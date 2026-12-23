package hu.leicar4.bt

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs

class ShutterScaleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    // 14 classic Leica R4 stops from 15s (ZEV~50) to 1/4000 (ZEV~210)
    private val stops = arrayOf(
        "15s", "4s", "1s", "2", "4", "8", "15", "30", "60", "125", "250", "500", "1k", "2k", "4k"
    )
    private val stopZevs = intArrayOf(
        50, 70, 90, 100, 110, 120, 130, 140, 150, 160, 170, 180, 190, 200, 210
    )

    private var meteredZev: Int? = null
    private var manualSetZev: Int? = null
    private var nightMode = false

    private val d = resources.displayMetrics.density
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#232836")
        strokeWidth = 2f * d
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4B5563")
        strokeWidth = 1.2f * d
    }
    private val ledPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF3B30")
    }
    private val ledGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4DFF3B30")
    }
    private val setPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F59E0B")
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6B7280")
        textAlign = Paint.Align.CENTER
        textSize = 8.5f * d
    }
    private val activeLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF453A")
        textAlign = Paint.Align.CENTER
        textSize = 9.5f * d
        isFakeBoldText = true
    }
    private val devPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F59E0B")
        textAlign = Paint.Align.CENTER
        textSize = 10f * d
        isFakeBoldText = true
    }
    private val triPath = Path()
    private val bgRect = RectF()
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0D0F14")
    }

    fun setState(metered: Int?, manualSet: Int?) {
        meteredZev = metered
        manualSetZev = manualSet
        invalidate()
    }

    fun setNightMode(enabled: Boolean) {
        nightMode = enabled
        invalidate()
    }

    private fun zevToIndex(zev: Int): Float {
        if (zev <= stopZevs.first()) return 0f
        if (zev >= stopZevs.last()) return (stops.size - 1).toFloat()
        for (i in 0 until stopZevs.size - 1) {
            val a = stopZevs[i]
            val b = stopZevs[i + 1]
            if (zev in a..b) {
                return i + (zev - a).toFloat() / (b - a).toFloat()
            }
        }
        return 0f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        bgPaint.color = if (nightMode) Color.parseColor("#140405") else Color.parseColor("#0D0F14")
        bgRect.set(0f, 0f, w, h)
        canvas.drawRoundRect(bgRect, 10f * d, 10f * d, bgPaint)

        val padX = 14f * d
        val usableW = w - 2f * padX
        val stepX = usableW / (stops.size - 1)
        val trackY = h * 0.44f
        val labelY = h * 0.80f

        canvas.drawLine(padX, trackY, w - padX, trackY, trackPaint)

        val mIdx = meteredZev?.let { zevToIndex(it) }
        val nearestIdx = mIdx?.let { Math.round(it).coerceIn(0, stops.lastIndex) } ?: -1

        for (i in stops.indices) {
            val x = padX + i * stepX
            canvas.drawLine(x, trackY - 4f * d, x, trackY + 4f * d, tickPaint)
            val showLabel = (i % 2 == 0) || (i == nearestIdx)
            if (showLabel) {
                val p = if (i == nearestIdx) activeLabelPaint else labelPaint
                canvas.drawText(stops[i], x, labelY, p)
            }
        }

        // Metered LED dot
        if (mIdx != null) {
            val x = padX + mIdx * stepX
            canvas.drawCircle(x, trackY, 8.5f * d, ledGlowPaint)
            canvas.drawCircle(x, trackY, 4.2f * d, ledPaint)
        }

        // Manual SET triangle marker + EV deviation text
        val sZev = manualSetZev
        if (sZev != null) {
            val sx = padX + zevToIndex(sZev) * stepX
            triPath.reset()
            triPath.moveTo(sx, trackY - 5f * d)
            triPath.lineTo(sx - 4.5f * d, trackY - 12f * d)
            triPath.lineTo(sx + 4.5f * d, trackY - 12f * d)
            triPath.close()
            canvas.drawPath(triPath, setPaint)

            if (meteredZev != null) {
                // Positive diff means manual shutter is slower (brighter -> overexposure +EV)
                val diffEv = (meteredZev!! - sZev) / 10.0
                val txt = if (abs(diffEv) < 0.15) "M: 0.0 FÉ (OK)"
                else String.format("M: %+.1f FÉ", diffEv)
                devPaint.color = if (abs(diffEv) < 0.35) Color.parseColor("#10B981") else Color.parseColor("#F59E0B")
                canvas.drawText(txt, w * 0.5f, 12.5f * d, devPaint)
            }
        }
    }
}
