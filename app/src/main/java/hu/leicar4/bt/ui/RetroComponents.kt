package hu.leicar4.bt.ui

import android.graphics.Paint as AndroidPaint
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Classic Leica R4 horizontal LED shutter scale (15s .. 1/4000s)
 */
@Composable
fun RetroShutterScale(
    meteredZev: Int?,
    manualSetZev: Int?,
    modifier: Modifier = Modifier
) {
    val p = LocalLeicaPalette.current
    val density = LocalDensity.current
    val stops = remember {
        arrayOf("15s", "4s", "1s", "2", "4", "8", "15", "30", "60", "125", "250", "500", "1k", "2k", "4k")
    }
    val stopZevs = remember {
        intArrayOf(50, 70, 90, 100, 110, 120, 130, 140, 150, 160, 170, 180, 190, 200, 210)
    }

    fun zevToIdx(zev: Int): Float {
        if (zev <= stopZevs.first()) return 0f
        if (zev >= stopZevs.last()) return (stops.size - 1).toFloat()
        for (i in 0 until stopZevs.size - 1) {
            val a = stopZevs[i]
            val b = stopZevs[i + 1]
            if (zev in a..b) return i + (zev - a).toFloat() / (b - a).toFloat()
        }
        return 0f
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(p.bgDial)
            .border(1.dp, p.borderSubtle, RoundedCornerShape(10.dp))
    ) {
        val d = density.density
        val padX = 16f * d
        val usableW = max(10f, size.width - 2f * padX)
        val stepX = usableW / (stops.size - 1)
        val trackY = size.height * 0.46f
        val labelY = size.height * 0.82f

        drawLine(
            color = p.borderSubtle,
            start = Offset(padX, trackY),
            end = Offset(size.width - padX, trackY),
            strokeWidth = 1.6f * d
        )

        val mIdx = meteredZev?.let { zevToIdx(it) }
        val nearestIdx = mIdx?.roundToInt()?.coerceIn(0, stops.lastIndex) ?: -1

        val lblPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            textAlign = AndroidPaint.Align.CENTER
            textSize = 9.5f * d
        }

        for (i in stops.indices) {
            val x = padX + i * stepX
            val tickH = if (i % 2 == 0) 4.5f * d else 2.5f * d
            drawLine(
                color = if (i == nearestIdx) p.ledRed else p.textMuted,
                start = Offset(x, trackY - tickH),
                end = Offset(x, trackY + tickH),
                strokeWidth = 1.2f * d
            )
            if (i % 2 == 0 || i == nearestIdx) {
                lblPaint.color = (if (i == nearestIdx) p.ledRed else p.textMuted).toArgb()
                lblPaint.isFakeBoldText = (i == nearestIdx)
                drawContext.canvas.nativeCanvas.drawText(stops[i], x, labelY, lblPaint)
            }
        }

        if (mIdx != null) {
            val x = padX + mIdx * stepX
            drawCircle(color = p.ledRed.copy(alpha = 0.28f), radius = 9f * d, center = Offset(x, trackY))
            drawCircle(color = p.ledRed, radius = 4.2f * d, center = Offset(x, trackY))
        }

        if (manualSetZev != null) {
            val sx = padX + zevToIdx(manualSetZev) * stepX
            val tri = Path().apply {
                moveTo(sx, trackY - 5f * d)
                lineTo(sx - 4.5f * d, trackY - 12f * d)
                lineTo(sx + 4.5f * d, trackY - 12f * d)
                close()
            }
            drawPath(tri, color = p.brass)

            if (meteredZev != null) {
                val diffEv = (meteredZev - manualSetZev) / 10.0
                val txt = if (abs(diffEv) < 0.15) "M: 0.0 FÉ (OK)"
                else String.format("M: %+.1f FÉ", diffEv)
                lblPaint.color = (if (abs(diffEv) < 0.35) p.emerald else p.brass).toArgb()
                lblPaint.isFakeBoldText = true
                lblPaint.textSize = 10f * d
                drawContext.canvas.nativeCanvas.drawText(txt, size.width * 0.5f, 12.5f * d, lblPaint)
            }
        }
    }
}

/**
 * Retro -2 .. 0 .. +2 EV LED balance meter for Phone Manual mode
 */
@Composable
fun RetroEvBalance(
    diffEv: Double?,
    modifier: Modifier = Modifier
) {
    val p = LocalLeicaPalette.current
    val density = LocalDensity.current

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(p.bgDial)
            .border(1.dp, p.borderSubtle, RoundedCornerShape(10.dp))
    ) {
        val d = density.density
        val padX = 24f * d
        val usableW = max(10f, size.width - 2f * padX)
        val cy = size.height * 0.38f
        val lblY = size.height * 0.82f

        val count = 13 // -2.0 to +2.0 in 1/3 EV steps
        val stepX = usableW / (count - 1)
        val activeIdx = diffEv?.coerceIn(-2.0, 2.0)?.let {
            ((it + 2.0) * 3.0).roundToInt().coerceIn(0, 12)
        } ?: -1

        val lblPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            textAlign = AndroidPaint.Align.CENTER
            textSize = 10f * d
            isFakeBoldText = true
        }

        for (i in 0 until count) {
            val x = padX + i * stepX
            val isMajor = (i % 3 == 0)
            val isZero = (i == 6)

            if (isMajor) {
                drawLine(
                    color = if (isZero) p.brass else p.textMuted,
                    start = Offset(x, cy + 7f * d),
                    end = Offset(x, cy + 12f * d),
                    strokeWidth = if (isZero) 2f * d else 1.2f * d
                )
                val txt = when (i) {
                    0 -> "-2"; 3 -> "-1"; 6 -> "0"; 9 -> "+1"; else -> "+2"
                }
                lblPaint.color = (if (isZero) p.brass else p.textSecondary).toArgb()
                drawContext.canvas.nativeCanvas.drawText(txt, x, lblY, lblPaint)
            }

            val r = if (isZero) 5.2f * d else if (isMajor) 3.8f * d else 2.6f * d
            if (i == activeIdx) {
                val c = when {
                    abs(diffEv ?: 9.0) <= 0.25 -> p.emerald
                    abs(diffEv ?: 9.0) <= 0.8 -> p.brass
                    else -> p.ledRed
                }
                drawCircle(color = c.copy(alpha = 0.30f), radius = r + 4.5f * d, center = Offset(x, cy))
                drawCircle(color = c, radius = r, center = Offset(x, cy))
            } else {
                drawCircle(color = p.bgElevated, radius = r, center = Offset(x, cy))
            }
        }

        if (diffEv != null && diffEv < -2.1) {
            lblPaint.color = p.ledRed.toArgb()
            drawContext.canvas.nativeCanvas.drawText("◀", 11f * d, cy + 3.5f * d, lblPaint)
        } else if (diffEv != null && diffEv > 2.1) {
            lblPaint.color = p.ledRed.toArgb()
            drawContext.canvas.nativeCanvas.drawText("▶", size.width - 11f * d, cy + 3.5f * d, lblPaint)
        }
    }
}

/**
 * Tactile, draggable & tappable machined Leica dial strip with haptic detents!
 */
@Composable
fun RetroDialStrip(
    title: String,
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    accentColor: Color? = null,
    modifier: Modifier = Modifier
) {
    val p = LocalLeicaPalette.current
    val haptic = LocalHapticFeedback.current
    val curIdx by rememberUpdatedState(selectedIndex)
    val curItems by rememberUpdatedState(items)
    val curOnSelect by rememberUpdatedState(onSelect)
    var dragAccum by remember { mutableFloatStateOf(0f) }
    val stepPx = with(LocalDensity.current) { 38.dp.toPx() }
    val activeColor = accentColor ?: p.textPrimary

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(p.bgSurface)
            .border(1.dp, p.borderSubtle, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Text(
            text = title,
            color = p.textMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.4.sp,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(p.bgDial, p.bgElevated.copy(alpha = 0.75f), p.bgDial)
                    )
                )
                .border(1.dp, p.borderBrass, RoundedCornerShape(10.dp))
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragAccum = 0f },
                        onDragEnd = { dragAccum = 0f },
                        onDragCancel = { dragAccum = 0f },
                        onHorizontalDrag = { _, dragAmount ->
                            dragAccum += dragAmount
                            while (dragAccum <= -stepPx) {
                                dragAccum += stepPx
                                if (curIdx < curItems.lastIndex) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    curOnSelect(curIdx + 1)
                                }
                            }
                            while (dragAccum >= stepPx) {
                                dragAccum -= stepPx
                                if (curIdx > 0) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    curOnSelect(curIdx - 1)
                                }
                            }
                        }
                    )
                }
        ) {
            // Subtle engraved knurling ticks + red center marker
            Canvas(modifier = Modifier.fillMaxSize()) {
                val ticks = 28
                for (i in 1 until ticks) {
                    val x = size.width * (i.toFloat() / ticks)
                    drawLine(
                        color = p.borderSubtle.copy(alpha = 0.55f),
                        start = Offset(x, size.height - 6.dp.toPx()),
                        end = Offset(x, size.height),
                        strokeWidth = 1.dp.toPx()
                    )
                }
                val cx = size.width * 0.5f
                val tri = Path().apply {
                    moveTo(cx, 7.dp.toPx())
                    lineTo(cx - 4.5.dp.toPx(), 0f)
                    lineTo(cx + 4.5.dp.toPx(), 0f)
                    close()
                }
                drawPath(tri, color = p.leicaRed)
            }

            // 5-slot horizontal dial window (-2, -1, 0, +1, +2)
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (offset in -2..2) {
                    val idx = selectedIndex + offset
                    val label = items.getOrNull(idx) ?: ""
                    val isCenter = (offset == 0)
                    val isNear = (abs(offset) == 1)
                    Box(
                        modifier = Modifier
                            .weight(if (isCenter) 1.55f else if (isNear) 1.0f else 0.72f)
                            .fillMaxHeight()
                            .clickable(enabled = label.isNotEmpty() && !isCenter) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(idx)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = when {
                                isCenter -> activeColor
                                isNear -> p.textSecondary
                                else -> p.textMuted.copy(alpha = 0.65f)
                            },
                            fontSize = if (isCenter) 21.sp else if (isNear) 13.sp else 11.sp,
                            fontWeight = if (isCenter) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
            }
        }
    }
}

/**
 * Iconic machined circular Leica shutter release button
 */
@Composable
fun RetroShutterButton(
    isRunning: Boolean,
    countdownText: String?,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalLeicaPalette.current
    val haptic = LocalHapticFeedback.current

    Box(
        modifier = modifier
            .size(76.dp)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF5A5248), Color(0xFF282420), Color(0xFF474038))
                )
            )
            .border(1.5.dp, p.borderBrass, CircleShape)
            .clickable(enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.size(60.dp),
            shape = CircleShape,
            color = if (!enabled) p.bgElevated else if (isRunning) p.brass else p.leicaRed,
            border = BorderStroke(2.dp, Color(0xFF100F0E))
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (countdownText != null) {
                    Text(
                        text = countdownText,
                        color = if (isRunning) Color(0xFF100F0E) else Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                } else {
                    // Subtle concave inner ring like a real threaded cable release socket
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .border(1.5.dp, Color.White.copy(alpha = if (enabled) 0.45f else 0.15f), CircleShape)
                    )
                }
            }
        }
    }
}

/**
 * 10-channel AS7341 colored spectrum bar chart
 */
@Composable
fun RetroSpectrumChart(
    channels: IntArray,
    hasData: Boolean,
    modifier: Modifier = Modifier
) {
    val p = LocalLeicaPalette.current
    val density = LocalDensity.current
    val labels = remember { arrayOf("F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "CLR", "NIR") }
    val nm = remember { arrayOf("415", "445", "480", "515", "555", "590", "630", "680", "vis", "910") }
    val barColors = remember {
        listOf(
            Color(0xFF8B5CF6), Color(0xFF6366F1), Color(0xFF3B82F6), Color(0xFF06B6D4),
            Color(0xFF22C55E), Color(0xFFEAB308), Color(0xFFF97316), Color(0xFFEF4444),
            Color(0xFFE5E1D8), Color(0xFFEC4899)
        )
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(180.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(p.bgDial)
            .border(1.dp, p.borderSubtle, RoundedCornerShape(12.dp))
    ) {
        val d = density.density
        val padL = 8f * d
        val padR = 8f * d
        val padT = 20f * d
        val padB = 30f * d
        val chartH = max(20f, size.height - padT - padB)
        val bottom = padT + chartH

        for (i in 0..3) {
            val y = padT + chartH * (i / 3f)
            drawLine(p.borderSubtle.copy(alpha = 0.5f), Offset(padL, y), Offset(size.width - padR, y), 1f * d)
        }

        val maxVal = max(100, channels.maxOrNull() ?: 100)
        val colW = (size.width - padL - padR) / 10f
        val barW = colW * 0.62f
        val cr = CornerRadius(4f * d, 4f * d)

        val lblPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            textAlign = AndroidPaint.Align.CENTER
            textSize = 9.5f * d
            isFakeBoldText = true
        }
        val subPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            textAlign = AndroidPaint.Align.CENTER
            textSize = 8.2f * d
            color = p.textMuted.toArgb()
        }
        val valPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            textAlign = AndroidPaint.Align.CENTER
            textSize = 8.5f * d
        }

        for (i in 0 until 10) {
            val cx = padL + colW * i + colW * 0.5f
            val left = cx - barW * 0.5f
            drawRoundRect(
                color = p.bgElevated,
                topLeft = Offset(left, padT),
                size = Size(barW, chartH),
                cornerRadius = cr
            )
            val v = channels.getOrElse(i) { 0 }
            val ratio = if (hasData) (v.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f) else 0f
            val bh = if (v > 0) max(3f * d, chartH * ratio) else 0f
            if (bh > 0f) {
                drawRoundRect(
                    color = barColors[i],
                    topLeft = Offset(left, bottom - bh),
                    size = Size(barW, bh),
                    cornerRadius = cr
                )
            }

            val numStr = if (!hasData) "-" else if (v >= 10000) "${v / 1000}k" else v.toString()
            valPaint.color = (if (v >= 29500) p.ledRed else p.textSecondary).toArgb()
            drawContext.canvas.nativeCanvas.drawText(numStr, cx, padT - 5f * d, valPaint)

            lblPaint.color = p.textPrimary.toArgb()
            drawContext.canvas.nativeCanvas.drawText(labels[i], cx, bottom + 12f * d, lblPaint)
            drawContext.canvas.nativeCanvas.drawText(nm[i], cx, bottom + 23f * d, subPaint)
        }
    }
}

/**
 * AP0..AP6 Aperture Magnet Curve Chart (0..-6 EV vs 0..60 ms)
 */
@Composable
fun RetroApertureCurveChart(
    points: List<Int>,
    xLabels: List<String>,
    modifier: Modifier = Modifier
) {
    val p = LocalLeicaPalette.current
    val density = LocalDensity.current
    val count = points.size.coerceAtLeast(2)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(170.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(p.bgDial)
            .border(1.dp, p.borderSubtle, RoundedCornerShape(12.dp))
    ) {
        val d = density.density
        val padL = 30f * d
        val padR = 16f * d
        val padT = 20f * d
        val padB = 24f * d
        val cw = max(20f, size.width - padL - padR)
        val ch = max(20f, size.height - padT - padB)
        val bottom = padT + ch

        val lblPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.5f * d
            color = p.textSecondary.toArgb()
        }
        val valPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            textAlign = AndroidPaint.Align.CENTER
            textSize = 9f * d
            color = p.brass.toArgb()
            isFakeBoldText = true
        }

        for (i in 0..3) {
            val y = bottom - ch * (i / 3f)
            drawLine(p.borderSubtle.copy(alpha = 0.6f), Offset(padL, y), Offset(size.width - padR, y), 1f * d)
            lblPaint.textAlign = AndroidPaint.Align.RIGHT
            drawContext.canvas.nativeCanvas.drawText("${i * 80}", padL - 5f * d, y + 3f * d, lblPaint)
        }

        val denom = (count - 1).toFloat()
        val curvePath = Path()
        lblPaint.textAlign = AndroidPaint.Align.CENTER
        for (i in 0 until count) {
            val x = padL + cw * (i / denom)
            val v = points.getOrElse(i) { 0 }.coerceIn(0, 240)
            val y = bottom - ch * (v / 240f).coerceIn(0f, 1f)
            if (i == 0) curvePath.moveTo(x, y) else curvePath.lineTo(x, y)
            val xLbl = xLabels.getOrElse(i) { if (i == 0) "0" else "-$i" }
            drawContext.canvas.nativeCanvas.drawText(xLbl, x, bottom + 15f * d, lblPaint)
        }
        drawPath(curvePath, color = p.leicaRed, style = Stroke(width = 2.5f * d, cap = StrokeCap.Round))

        for (i in 0 until count) {
            val x = padL + cw * (i / denom)
            val v = points.getOrElse(i) { 0 }.coerceIn(0, 240)
            val y = bottom - ch * (v / 240f).coerceIn(0f, 1f)
            drawCircle(color = p.ledRed, radius = 4.0f * d, center = Offset(x, y))
            drawContext.canvas.nativeCanvas.drawText(v.toString(), x, y - 7f * d, valPaint)
        }
    }
}
