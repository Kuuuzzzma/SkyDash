package com.mynissan.skyline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
fun NismoDial(
    title: String,
    subtitle: String,
    value: Float,
    maxValue: Float,
    majorStep: Float,
    redlineStart: Float,
    labelDivisor: Float,
    digitalText: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    hasLamp: Boolean = false,
    lampActive: Boolean = false,
    lampColor: Color = Color(0xFFEF4444)
) {
    BoxWithConstraints(
        modifier
            .clip(RoundedCornerShape(if (compact) 14.dp else 18.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF171C28), Color(0xFF0E121A))))
            .border(
                width = if (lampActive) 2.dp else 1.dp,
                color = if (lampActive) lampColor else Color(0xFF2A3347),
                shape = RoundedCornerShape(if (compact) 14.dp else 18.dp)
            )
            .padding(if (compact) 4.dp else 6.dp),
        contentAlignment = Alignment.Center
    ) {
        val dialMinDp = minOf(maxWidth, maxHeight)
        val scaleRatio = (dialMinDp.value / if (compact) 130f else 250f).coerceIn(0.45f, 1.8f)

        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val r = min(w, h) * 0.47f
            val c = Offset(w / 2f, h / 2f)

            drawCircle(
                brush = Brush.radialGradient(listOf(Color(0xFF1E2638), Color(0xFF090B10)), center = c, radius = r),
                radius = r,
                center = c
            )
            drawCircle(
                color = if (lampActive) lampColor else Color(0xFF3E4B63),
                radius = r,
                center = c,
                style = Stroke(width = (if (compact) 3f else 5f) * scaleRatio)
            )

            // Размах 256° (от 142° до 398°), чтобы 0 и максимум стояли широко и не перекрывались стрелкой
            val startDeg = 142f
            val sweepDeg = 256f
            val redFrac = ((maxValue - redlineStart) / maxValue).coerceIn(0f, 1f)
            if (redFrac > 0f) {
                drawArc(
                    color = Color(0xFFE11D48),
                    startAngle = startDeg + sweepDeg * (1f - redFrac),
                    sweepAngle = sweepDeg * redFrac,
                    useCenter = false,
                    topLeft = Offset(c.x - r * 0.87f, c.y - r * 0.87f),
                    size = Size(r * 1.74f, r * 1.74f),
                    style = Stroke(width = (if (compact) 6f else 9.5f) * scaleRatio, cap = StrokeCap.Butt)
                )
            }

            val totalMajor = (maxValue / majorStep).toInt()
            val subDiv = if (compact) 2 else 5
            val totalMinor = totalMajor * subDiv
            val textPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.rgb(241, 245, 249)
                textSize = r * (if (compact) 0.145f else 0.132f)
                textAlign = android.graphics.Paint.Align.CENTER
                isFakeBoldText = true
                isAntiAlias = true
            }

            for (i in 0..totalMinor) {
                val frac = i.toFloat() / totalMinor
                val ang = Math.toRadians((startDeg + frac * sweepDeg).toDouble())
                val isMajor = i % subDiv == 0
                val inner = r * if (isMajor) 0.80f else 0.86f
                val outer = r * 0.92f
                val tickVal = frac * maxValue
                val tickColor = if (tickVal >= redlineStart) Color(0xFFFB7185) else Color.White
                drawLine(
                    color = tickColor,
                    start = Offset(c.x + (cos(ang) * inner).toFloat(), c.y + (sin(ang) * inner).toFloat()),
                    end = Offset(c.x + (cos(ang) * outer).toFloat(), c.y + (sin(ang) * outer).toFloat()),
                    strokeWidth = (if (isMajor) (if (compact) 2.2f else 3.2f) else 1.2f) * scaleRatio
                )
                if (isMajor) {
                    val tr = r * 0.65f
                    val num = tickVal / labelDivisor
                    val lbl = if (num % 1f == 0f) num.toInt().toString() else "%.1f".format(num)
                    drawContext.canvas.nativeCanvas.drawText(
                        lbl,
                        c.x + (cos(ang) * tr).toFloat(),
                        c.y + (sin(ang) * tr).toFloat() + textPaint.textSize * 0.36f,
                        textPaint
                    )
                }
            }

            // Масштабируемая лампа SHIFT (зелёная) / KNOCK (красная)
            if (hasLamp) {
                val lampCenter = Offset(c.x, c.y - r * 0.33f)
                val lampRadius = r * 0.085f
                if (lampActive) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(lampColor.copy(alpha = 0.82f), Color.Transparent),
                            center = lampCenter,
                            radius = lampRadius * 2.8f
                        ),
                        radius = lampRadius * 2.8f,
                        center = lampCenter
                    )
                }
                drawCircle(
                    color = if (lampActive) lampColor else Color(0xFF1A2234),
                    radius = lampRadius,
                    center = lampCenter
                )
                drawCircle(
                    color = if (lampActive) Color.White.copy(alpha = 0.9f) else Color(0xFF334155),
                    radius = lampRadius * 0.38f,
                    center = Offset(lampCenter.x - lampRadius * 0.24f, lampCenter.y - lampRadius * 0.24f)
                )
                drawCircle(
                    color = if (lampActive) Color.White else Color(0xFF475569),
                    radius = lampRadius,
                    center = lampCenter,
                    style = Stroke(width = (1.6f * scaleRatio).coerceAtLeast(1f))
                )
            }

            // Стрелка
            val clamped = value.coerceIn(0f, maxValue)
            val needleAng = Math.toRadians((startDeg + (clamped / maxValue) * sweepDeg).toDouble())
            drawLine(
                color = Color(0xFFFF1E56),
                start = Offset(c.x - (cos(needleAng) * r * 0.13f).toFloat(), c.y - (sin(needleAng) * r * 0.13f).toFloat()),
                end = Offset(c.x + (cos(needleAng) * r * 0.80f).toFloat(), c.y + (sin(needleAng) * r * 0.80f).toFloat()),
                strokeWidth = (if (compact) 4f else 6f) * scaleRatio,
                cap = StrokeCap.Round
            )
            drawCircle(color = Color(0xFF0F172A), radius = r * 0.125f, center = c)
            drawCircle(color = Color(0xFF334155), radius = r * 0.125f, center = c, style = Stroke(width = 1.8f * scaleRatio))
            drawCircle(color = Color(0xFFE11D48), radius = r * 0.052f, center = c)
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = ((if (compact) 40f else 84f) * scaleRatio).dp)
        ) {
            Text(
                title,
                color = Color(0xFFE11D48),
                fontWeight = FontWeight.Black,
                fontSize = ((if (compact) 9f else 11.5f) * scaleRatio).coerceIn(7f, 20f).sp,
                letterSpacing = 1.3.sp
            )
            Text(
                subtitle,
                color = Color(0xFF94A3B8),
                fontSize = ((if (compact) 7f else 9f) * scaleRatio).coerceIn(6f, 14f).sp
            )
            Spacer(Modifier.height((2f * scaleRatio).dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape((6f * scaleRatio).dp))
                    .background(Color(0xFF07090E))
                    .border(1.dp, Color(0xFF334155), RoundedCornerShape((6f * scaleRatio).dp))
                    .padding(
                        horizontal = ((if (compact) 8f else 12f) * scaleRatio).dp,
                        vertical = (2f * scaleRatio).dp
                    )
            ) {
                Text(
                    digitalText,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = ((if (compact) 12f else 16f) * scaleRatio).coerceIn(8f, 26f).sp
                )
            }
        }
    }
}
