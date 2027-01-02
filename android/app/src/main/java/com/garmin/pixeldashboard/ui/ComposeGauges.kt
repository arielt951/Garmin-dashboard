package com.garmin.pixeldashboard.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garmin.pixeldashboard.widget.LocalAppColors

@Composable
fun CircularRingGauge(
    progress: Float,
    ringColor: Color,
    valueText: String,
    labelText: String,
    size: Dp = 66.dp,
    strokeWidth: Dp = 6.5.dp,
    showCenterText: Boolean = true
) {
    val palette = LocalAppColors.current
    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            drawArc(
                color = palette.trackBg,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            val sweep = progress.coerceIn(0f, 1f) * 360f
            if (sweep > 0.5f) {
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        if (showCenterText) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = valueText,
                    color = ringColor,
                    fontSize = if (valueText.length >= 4) 15.sp else 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                if (labelText.isNotEmpty()) {
                    Text(
                        text = labelText,
                        color = palette.textMuted,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun OptimalLoadZoneBar(
    acuteLoad: Int?,
    optimalMin: Int?,
    optimalMax: Int?,
    markerColor: Color,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppColors.current
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(18.dp)
    ) {
        val barH = 8.dp.toPx()
        val cy = size.height / 2f
        val top = cy - barH / 2f
        val radius = CornerRadius(barH / 2f, barH / 2f)
        val pad = 7.dp.toPx()
        val barW = (size.width - pad * 2).coerceAtLeast(10f)

        val minVal = (optimalMin ?: 180).toFloat()
        val maxVal = (optimalMax ?: 380).toFloat().coerceAtLeast(minVal + 50f)
        val acute = (acuteLoad ?: 0).toFloat()
        val scaleMax = maxOf(maxVal * 1.45f, acute * 1.12f, 450f)

        // Track
        drawRoundRect(
            color = palette.trackBg,
            topLeft = Offset(pad, top),
            size = Size(barW, barH),
            cornerRadius = radius
        )

        // Optimal green range window
        val optStart = pad + (minVal / scaleMax).coerceIn(0f, 1f) * barW
        val optEnd = pad + (maxVal / scaleMax).coerceIn(0f, 1f) * barW
        drawRoundRect(
            color = palette.emerald.copy(alpha = 0.48f),
            topLeft = Offset(optStart, top),
            size = Size((optEnd - optStart).coerceAtLeast(4f), barH),
            cornerRadius = radius
        )

        // High zone above optimal
        drawRoundRect(
            color = palette.amber.copy(alpha = 0.25f),
            topLeft = Offset(optEnd, top),
            size = Size((pad + barW - optEnd).coerceAtLeast(0f), barH),
            cornerRadius = radius
        )

        // Marker pin
        if (acuteLoad != null) {
            val mx = pad + (acute / scaleMax).coerceIn(0.02f, 0.98f) * barW
            drawCircle(
                color = palette.bgTile,
                radius = 7.dp.toPx(),
                center = Offset(mx, cy)
            )
            drawCircle(
                color = markerColor,
                radius = 5.dp.toPx(),
                center = Offset(mx, cy)
            )
        }
    }
}
