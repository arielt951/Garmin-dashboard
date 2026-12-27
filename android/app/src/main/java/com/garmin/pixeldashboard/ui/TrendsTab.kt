package com.garmin.pixeldashboard.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garmin.pixeldashboard.data.AcclimationData
import com.garmin.pixeldashboard.data.PersonalRecordItem
import com.garmin.pixeldashboard.data.RecoveryPoint
import com.garmin.pixeldashboard.data.RunningToleranceData
import com.garmin.pixeldashboard.data.TrainingBucket
import com.garmin.pixeldashboard.data.TrendInsight
import com.garmin.pixeldashboard.data.TrendsReport
import com.garmin.pixeldashboard.widget.LocalAppColors
import kotlin.math.max

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrendsTabContent(
    selectedRange: String,
    report: TrendsReport?,
    isLoading: Boolean,
    error: String?,
    onSelectRange: (String) -> Unit,
    onRefresh: (Boolean) -> Unit,
    onOpenGarminUrl: (String) -> Unit
) {
    val palette = LocalAppColors.current

    // 1. Time Range Switcher (7D / 30D / 12M)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val ranges = listOf("7d" to "7 Days", "30d" to "30 Days", "12m" to "12 Months")
        ranges.forEach { (key, label) ->
            val selected = selectedRange == key
            Card(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelectRange(key) },
                colors = CardDefaults.cardColors(
                    containerColor = if (selected) palette.aiBg else palette.bgTile
                ),
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) palette.cyan else palette.trackBg
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (selected) palette.cyan else palette.textSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (report == null) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = palette.bgTile),
            shape = RoundedCornerShape(22.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(color = palette.cyan, modifier = Modifier.size(28.dp))
                    Text(
                        text = "Analyzing your ${selectedRange.uppercase()} Garmin trends & PRs...",
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                } else {
                    Text(
                        text = "Performance Trends & Insights",
                        color = palette.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (!error.isNullOrBlank()) {
                        Text(error, color = palette.coral, fontSize = 12.sp)
                    }
                    Button(
                        onClick = { onRefresh(true) },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.cyan)
                    ) {
                        Text("Load Trends", color = Color(0xFF06101B), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        return
    }

    // 2. Active Intelligence Insights Card
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = palette.aiBg),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = palette.cyan,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "PERFORMANCE INSIGHTS · ${report.range.uppercase()}",
                    color = palette.cyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                TrendTagPill(report.sourceBadge(), palette.violet, palette.bgTile)
                TextButton(
                    onClick = { onRefresh(true) },
                    enabled = !isLoading
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 2.dp,
                            color = palette.cyan
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh trends",
                            tint = palette.cyan,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            if (!error.isNullOrBlank()) {
                Text(error, color = palette.coral, fontSize = 11.sp)
            }

            report.insights.forEach { item ->
                InsightRow(item)
            }
        }
    }

    // 3. Summary KPI Grid (2x2)
    val kpis = report.kpis
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TrendKpiTile(
            label = "RUN VOLUME",
            value = "${kpis.totalRunKm} km",
            sub = "${kpis.totalRuns} runs · ${kpis.bestRunPace ?: "—"}",
            accent = palette.cyan,
            modifier = Modifier.weight(1f)
        )
        TrendKpiTile(
            label = "STRENGTH & LOAD",
            value = "${kpis.totalStrengthSessions} lifts",
            sub = "Load ${kpis.totalActivityLoad} · ${kpis.activeDays}d active",
            accent = palette.amber,
            modifier = Modifier.weight(1f)
        )
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TrendKpiTile(
            label = "AVG HRV",
            value = kpis.avgHrv?.let { "${it.toInt()} ms" } ?: "--",
            sub = "BB High ${kpis.avgBodyBatteryHigh?.toInt() ?: "--"}",
            accent = palette.emerald,
            modifier = Modifier.weight(1f)
        )
        TrendKpiTile(
            label = "AVG SLEEP",
            value = kpis.avgSleepScore?.let { "${it.toInt()}/100" } ?: "--",
            sub = "Stress ${kpis.avgStress?.toInt() ?: "--"}",
            accent = palette.violet,
            modifier = Modifier.weight(1f)
        )
    }

    // 4. Chart 1: Training Volume (Bars) + Load (Line) + Strength Markers
    TrainingVolumeLoadChartCard(
        rangeKey = report.range,
        buckets = report.trainingSeries
    )

    // 5. Chart 2: Multi-Metric Recovery Overlay (HRV / Sleep / Body Battery / Stress)
    RecoveryOverlayChartCard(
        rangeKey = report.range,
        points = report.recoverySeries
    )

    // 6. Running Tolerance & Heat/Altitude Acclimation (if present)
    if (report.runningTolerance != null || report.acclimation != null) {
        ToleranceAndAcclimationCard(
            tolerance = report.runningTolerance,
            acclimation = report.acclimation
        )
    }

    // 7. Personal Records Trophy Case
    if (report.personalRecords.isNotEmpty()) {
        PersonalRecordsCard(
            records = report.personalRecords,
            onOpenGarminUrl = onOpenGarminUrl
        )
    }
}

@Composable
private fun InsightRow(item: TrendInsight) {
    val palette = LocalAppColors.current
    val tagColor = when (item.tag.lowercase()) {
        "positive" -> palette.emerald
        "caution" -> palette.amber
        else -> palette.cyan
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.bgTile)
            .padding(11.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 4.dp)
                .size(8.dp)
                .clip(CircleShape)
                .background(tagColor)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.title,
                color = palette.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = item.detail,
                color = palette.textSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
        }
    }
}

@Composable
private fun TrendKpiTile(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppColors.current
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Text(value, color = accent, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(sub, color = palette.textSecondary, fontSize = 10.sp, maxLines = 1)
        }
    }
}

@Composable
private fun TrainingVolumeLoadChartCard(
    rangeKey: String,
    buckets: List<TrainingBucket>
) {
    val palette = LocalAppColors.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "RUNNING VOLUME & LOAD (${rangeKey.uppercase()})",
                        color = palette.textMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Distance bars · Load line · Strength dots",
                        color = palette.textSecondary,
                        fontSize = 11.sp
                    )
                }
            }

            // Legend
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                ChartLegendDot("Run km", palette.cyan)
                ChartLegendDot("Load", palette.violet)
                ChartLegendDot("Strength", palette.amber)
            }

            if (buckets.isEmpty()) {
                Text("No workout data in this window.", color = palette.textMuted, fontSize = 12.sp)
            } else {
                val maxKm = max(buckets.maxOf { it.runKm }.toFloat(), 1f)
                val maxLoad = max(buckets.maxOf { it.totalLoad }.toFloat(), 1f)

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(155.dp)
                ) {
                    val topPad = 14.dp.toPx()
                    val bottomPad = 6.dp.toPx()
                    val chartH = (size.height - topPad - bottomPad).coerceAtLeast(20f)
                    val n = buckets.size
                    val slotW = size.width / n.coerceAtLeast(1)
                    val barW = (slotW * 0.52f).coerceIn(8f, 36f)

                    // Horizontal guide lines
                    for (g in 0..2) {
                        val y = topPad + chartH * (g / 2f)
                        drawLine(
                            color = palette.trackBg,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    // Run km bars + strength dots
                    val loadPts = mutableListOf<Offset>()
                    buckets.forEachIndexed { idx, b ->
                        val cx = idx * slotW + slotW / 2f
                        val kmFrac = (b.runKm.toFloat() / maxKm).coerceIn(0f, 1f)
                        val barH = kmFrac * chartH
                        if (barH > 1.5f) {
                            drawRoundRect(
                                color = palette.cyan.copy(alpha = 0.78f),
                                topLeft = Offset(cx - barW / 2f, topPad + chartH - barH),
                                size = Size(barW, barH),
                                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                            )
                        }
                        if (b.strengthCount > 0) {
                            val dotY = (topPad + chartH - barH - 7.dp.toPx()).coerceAtLeast(6.dp.toPx())
                            drawCircle(
                                color = palette.amber,
                                radius = 4.dp.toPx(),
                                center = Offset(cx, dotY)
                            )
                        }
                        val loadFrac = (b.totalLoad.toFloat() / maxLoad).coerceIn(0f, 1f)
                        loadPts.add(Offset(cx, topPad + chartH - loadFrac * chartH))
                    }

                    // Load overlay polyline
                    if (loadPts.size >= 2 && buckets.any { it.totalLoad > 0 }) {
                        val path = Path().apply {
                            moveTo(loadPts.first().x, loadPts.first().y)
                            for (i in 1 until loadPts.size) {
                                lineTo(loadPts[i].x, loadPts[i].y)
                            }
                        }
                        drawPath(
                            path = path,
                            color = palette.violet,
                            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        loadPts.forEach { pt ->
                            drawCircle(color = palette.violet, radius = 3.dp.toPx(), center = pt)
                        }
                    }
                }

                // X-axis labels
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val step = if (buckets.size > 7) 2 else 1
                    buckets.forEachIndexed { idx, b ->
                        if (idx % step == 0 || idx == buckets.lastIndex) {
                            Text(
                                text = b.label,
                                color = palette.textMuted,
                                fontSize = 9.sp,
                                maxLines = 1
                            )
                        }
                    }
                }

                val peak = buckets.maxByOrNull { it.runKm }
                if (peak != null && peak.runKm > 0) {
                    Text(
                        text = "Peak: ${peak.label} (${peak.runKm} km · Load ${peak.totalLoad})",
                        color = palette.textSecondary,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecoveryOverlayChartCard(
    rangeKey: String,
    points: List<RecoveryPoint>
) {
    val palette = LocalAppColors.current
    var showHrv by remember { mutableStateOf(true) }
    var showSleep by remember { mutableStateOf(true) }
    var showBb by remember { mutableStateOf(true) }
    var showStress by remember { mutableStateOf(true) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column {
                Text(
                    text = "RECOVERY & BIOMETRICS OVERLAY (${rangeKey.uppercase()})",
                    color = palette.textMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Toggle metrics to spot sleep, HRV & stress correlations",
                    color = palette.textSecondary,
                    fontSize = 11.sp
                )
            }

            val hasHrv = points.any { it.hrv != null }
            val hasSleep = points.any { it.sleepScore != null }
            val hasBb = points.any { it.bodyBatteryHigh != null }
            val hasStress = points.any { it.stressAvg != null }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilterChip(
                    selected = showBb && hasBb,
                    onClick = { showBb = !showBb },
                    label = { Text(if (hasBb) "Body Battery" else "BB (—)", fontSize = 11.sp) }
                )
                FilterChip(
                    selected = showStress && hasStress,
                    onClick = { showStress = !showStress },
                    label = { Text(if (hasStress) "Stress" else "Stress (—)", fontSize = 11.sp) }
                )
                FilterChip(
                    selected = showHrv && hasHrv,
                    onClick = { showHrv = !showHrv },
                    label = { Text(if (hasHrv) "HRV" else "HRV (—)", fontSize = 11.sp) }
                )
                FilterChip(
                    selected = showSleep && hasSleep,
                    onClick = { showSleep = !showSleep },
                    label = { Text(if (hasSleep) "Sleep" else "Sleep (—)", fontSize = 11.sp) }
                )
            }

            val hasAnyData = points.any {
                (showHrv && it.hrv != null) ||
                    (showSleep && it.sleepScore != null) ||
                    (showBb && it.bodyBatteryHigh != null) ||
                    (showStress && it.stressAvg != null)
            }

            if (!hasAnyData) {
                Text(
                    text = "No biometric points recorded for selected metrics in this range.",
                    color = palette.textMuted,
                    fontSize = 12.sp
                )
            } else {
                // Normalized 0..100 scale (HRV auto-scaled to its min..max band so trends pop clearly)
                val hrvVals = points.mapNotNull { it.hrv }
                val hrvMin = (hrvVals.minOrNull() ?: 30.0) - 5.0
                val hrvMax = max((hrvVals.maxOrNull() ?: 90.0) + 5.0, hrvMin + 15.0)

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                ) {
                    val topPad = 10.dp.toPx()
                    val bottomPad = 10.dp.toPx()
                    val chartH = (size.height - topPad - bottomPad).coerceAtLeast(20f)
                    val n = points.size.coerceAtLeast(2)

                    for (g in 0..2) {
                        val y = topPad + chartH * (g / 2f)
                        drawLine(
                            color = palette.trackBg,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    fun drawMetricLine(color: Color, selector: (RecoveryPoint) -> Float?) {
                        val pts = mutableListOf<Offset>()
                        points.forEachIndexed { i, p ->
                            val v = selector(p) ?: return@forEachIndexed
                            val x = if (n == 1) size.width / 2f else (i.toFloat() / (n - 1)) * size.width
                            val y = topPad + chartH * (1f - v.coerceIn(0f, 1f))
                            pts.add(Offset(x, y))
                        }
                        if (pts.size >= 2) {
                            val path = Path().apply {
                                moveTo(pts.first().x, pts.first().y)
                                for (k in 1 until pts.size) lineTo(pts[k].x, pts[k].y)
                            }
                            drawPath(
                                path = path,
                                color = color,
                                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                        if (pts.size <= 14) {
                            pts.forEach { drawCircle(color = color, radius = 3.2.dp.toPx(), center = it) }
                        }
                    }

                    if (showSleep) {
                        drawMetricLine(palette.violet) { it.sleepScore?.div(100f) }
                    }
                    if (showBb) {
                        drawMetricLine(palette.cyan) { it.bodyBatteryHigh?.div(100f) }
                    }
                    if (showStress) {
                        drawMetricLine(palette.coral) { it.stressAvg?.div(100f) }
                    }
                    if (showHrv) {
                        drawMetricLine(palette.emerald) { p ->
                            p.hrv?.let { ((it - hrvMin) / (hrvMax - hrvMin)).toFloat() }
                        }
                    }
                }

                // Legend & latest readings
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showHrv) ChartLegendDot("HRV", palette.emerald)
                    if (showSleep) ChartLegendDot("Sleep", palette.violet)
                    if (showBb) ChartLegendDot("BB", palette.cyan)
                    if (showStress) ChartLegendDot("Stress", palette.coral)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(points.firstOrNull()?.label.orEmpty(), color = palette.textMuted, fontSize = 9.sp)
                    if (points.size >= 3) {
                        Text(points[points.size / 2].label, color = palette.textMuted, fontSize = 9.sp)
                    }
                    Text(points.lastOrNull()?.label.orEmpty(), color = palette.textMuted, fontSize = 9.sp)
                }
            }
        }
    }
}

@Composable
private fun ToleranceAndAcclimationCard(
    tolerance: RunningToleranceData?,
    acclimation: AcclimationData?
) {
    val palette = LocalAppColors.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "RUNNING TOLERANCE & ACCLIMATION",
                color = palette.textMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )

            tolerance?.let { tol ->
                val impact = tol.weeklyImpactLoad ?: 0
                val cap = tol.weeklyTolerance ?: 0
                val frac = if (cap > 0) (impact.toFloat() / cap.toFloat()).coerceIn(0f, 1f) else 0f
                val barColor = when (tol.status.lowercase()) {
                    "above" -> palette.coral
                    "below" -> palette.amber
                    else -> palette.emerald
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Weekly Impact vs Tolerance", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("$impact / $cap", color = barColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    LinearProgressIndicator(
                        progress = { frac },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = barColor,
                        trackColor = palette.trackBg
                    )
                }
            }

            acclimation?.let { acc ->
                if (tolerance != null) HorizontalDivider(color = palette.trackBg)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Whatshot,
                            contentDescription = null,
                            tint = palette.amber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("Heat Acclimation", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            acc.trend?.let { Text(it, color = palette.textMuted, fontSize = 11.sp) }
                        }
                    }
                    Text(
                        text = acc.heatPct?.let { "$it%" } ?: "--",
                        color = palette.amber,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun PersonalRecordsCard(
    records: List<PersonalRecordItem>,
    onOpenGarminUrl: (String) -> Unit
) {
    val palette = LocalAppColors.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.EmojiEvents,
                    contentDescription = null,
                    tint = palette.amber,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "PERSONAL RECORDS TROPHY CASE",
                    color = palette.textMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            records.chunked(2).forEach { pair ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { pr ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.bgPill)
                                .clickable(enabled = pr.activityId != null) {
                                    pr.activityId?.let { id ->
                                        onOpenGarminUrl("https://connect.garmin.com/modern/activity/$id")
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(pr.label.uppercase(), color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            Text(pr.valueDisplay, color = palette.amber, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            pr.date?.let { Text(it, color = palette.textSecondary, fontSize = 10.sp) }
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartLegendDot(label: String, color: Color) {
    val palette = LocalAppColors.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(label, color = palette.textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun TrendTagPill(text: String, color: Color, bg: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text = text, color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
