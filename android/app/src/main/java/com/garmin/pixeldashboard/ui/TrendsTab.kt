package com.garmin.pixeldashboard.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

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

    // 1. Time Range Switcher (7D / 30D / 12M) + Refresh button
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(palette.bgPill)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val ranges = listOf("7d" to "7 Days", "30d" to "30 Days", "12m" to "12 Months")
            ranges.forEach { (key, label) ->
                val selected = selectedRange == key
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) palette.bgTile else Color.Transparent)
                        .clickable { onSelectRange(key) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (selected) palette.emerald else palette.textMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        IconButton(
            onClick = { onRefresh(true) },
            enabled = !isLoading,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(palette.bgPill)
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = palette.cyan
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Refresh trends",
                    tint = palette.cyan,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }

    if (report == null) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = palette.bgTile),
            shape = RoundedCornerShape(24.dp)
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
                        text = "Loading ${selectedRange.uppercase()} trends...",
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                } else {
                    Text(
                        text = "Performance Trends",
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
                        Text("Load Trends", color = palette.onAccentButton, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        return
    }

    if (!error.isNullOrBlank()) {
        Text(error, color = palette.coral, fontSize = 11.sp)
    }

    // 2. Graphs FIRST right at the top
    TrainingVolumeLoadChartCard(
        rangeKey = report.range,
        buckets = report.trainingSeries
    )

    RecoveryOverlayChartCard(
        rangeKey = report.range,
        points = report.recoverySeries
    )

    // 3. Compact KPI Summary Grid (2x2) — tap any tile for 1-line explanation
    val kpis = report.kpis
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TrendKpiTile(
            label = "Run Volume",
            value = "${formatAxisValue(kpis.totalRunKm.toFloat())} km",
            explanation = "${kpis.totalRuns} runs · best pace ${kpis.bestRunPace ?: "—"}",
            accent = palette.cyan,
            modifier = Modifier.weight(1f)
        )
        TrendKpiTile(
            label = "Strength & Load",
            value = "${kpis.totalStrengthSessions} lifts",
            explanation = "Load ${kpis.totalActivityLoad} · ${kpis.activeDays} days active",
            accent = palette.amber,
            modifier = Modifier.weight(1f)
        )
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TrendKpiTile(
            label = "Heart Rate Variability",
            value = kpis.avgHrv?.let { "${it.roundToInt()} ms" } ?: "--",
            explanation = "Peak Body Battery average ${kpis.avgBodyBatteryHigh?.roundToInt() ?: "--"}",
            accent = palette.emerald,
            modifier = Modifier.weight(1f)
        )
        TrendKpiTile(
            label = "Sleep Score",
            value = kpis.avgSleepScore?.let { "${it.roundToInt()}" } ?: "--",
            explanation = "Score /100 · Average Stress ${kpis.avgStress?.roundToInt() ?: "--"}",
            accent = palette.violet,
            modifier = Modifier.weight(1f)
        )
    }

    // 4. Running Tolerance & Heat/Altitude Acclimation visual cards
    if (report.runningTolerance != null || report.acclimation != null) {
        ToleranceAndAcclimationCard(
            tolerance = report.runningTolerance,
            acclimation = report.acclimation
        )
    }

    // 5. Personal Records visual strip
    if (report.personalRecords.isNotEmpty()) {
        PersonalRecordsCard(
            records = report.personalRecords,
            onOpenGarminUrl = onOpenGarminUrl
        )
    }

    // 6. AI Performance Insights AT THE BOTTOM — compact tap-to-expand rows
    if (report.insights.isNotEmpty()) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = palette.bentoBlueBg),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        text = "AI insights · ${report.range.uppercase()}",
                        color = palette.cyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.weight(1f))
                    TrendTagPill(report.sourceBadge(), palette.violet, palette.bgTile)
                }

                report.insights.forEach { item ->
                    InsightRow(item)
                }
            }
        }
    }
}

@Composable
private fun InsightRow(item: TrendInsight) {
    val palette = LocalAppColors.current
    var expanded by remember(item.title) { mutableStateOf(false) }
    val tagColor = when (item.tag.lowercase()) {
        "positive" -> palette.emerald
        "caution" -> palette.amber
        else -> palette.cyan
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.bgTile)
            .clickable(enabled = item.detail.isNotBlank()) { expanded = !expanded }
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(tagColor)
            )
            Text(
                text = item.title,
                color = palette.textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = if (expanded) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (item.detail.isNotBlank()) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse insight" else "Expand insight",
                    tint = palette.textMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        AnimatedVisibility(
            visible = expanded && item.detail.isNotBlank(),
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Text(
                text = item.detail,
                color = palette.textSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(start = 17.dp, top = 6.dp)
            )
        }
    }
}

@Composable
private fun TrendKpiTile(
    label: String,
    value: String,
    explanation: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppColors.current
    var showInfo by remember(label) { mutableStateOf(false) }
    Card(
        modifier = modifier.clickable { showInfo = !showInfo },
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(label, color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                Icon(
                    imageVector = if (showInfo) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = palette.textMuted.copy(alpha = 0.7f),
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(value, color = accent, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            AnimatedVisibility(
                visible = showInfo,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Text(
                    text = explanation,
                    color = palette.textSecondary,
                    fontSize = 10.sp,
                    maxLines = 2,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun TrainingVolumeLoadChartCard(
    rangeKey: String,
    buckets: List<TrainingBucket>
) {
    val palette = LocalAppColors.current
    var selectedIdx by remember(rangeKey, buckets.size) { mutableStateOf<Int?>(null) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Volume & load · ${rangeKey.uppercase()}",
                    color = palette.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    ChartLegendDot("km", palette.cyan)
                    ChartLegendDot("Load", palette.amber)
                    ChartLegendDot("Lift", palette.violet)
                }
            }

            if (buckets.isEmpty()) {
                Text("No sessions in this range.", color = palette.textMuted, fontSize = 12.sp)
            } else {
                val maxKm = max(buckets.maxOf { it.runKm }.toFloat(), 1f)
                val midKm = maxKm / 2f
                val maxLoad = max(buckets.maxOf { it.totalLoad }.toFloat(), 1f)
                val midLoad = maxLoad / 2f
                val effectiveSelected = selectedIdx?.takeIf { it in buckets.indices }
                    ?: buckets.indices.maxByOrNull { buckets[it].runKm }?.takeIf { buckets[it].runKm > 0 }

                // Compact callout pill for tapped/peak bucket
                effectiveSelected?.let { idx ->
                    val b = buckets[idx]
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.bgPill)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (selectedIdx == null) "Peak ${b.label}" else b.label,
                            color = palette.textPrimary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "· ${formatAxisValue(b.runKm.toFloat())} km · Load ${b.totalLoad} · ${b.strengthCount} lifts",
                            color = palette.textSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Unit headers aligned above left/right Y-axis columns
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "km",
                        color = palette.cyan,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(28.dp),
                        textAlign = TextAlign.End
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "load",
                        color = palette.amber,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(30.dp),
                        textAlign = TextAlign.Start
                    )
                }

                // Dual Y-axis + Chart Canvas
                val chartHeight = 148.dp
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(chartHeight),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left Y-axis ticks (km)
                    Column(
                        modifier = Modifier
                            .width(28.dp)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(formatAxisValue(maxKm), color = palette.cyan.copy(alpha = 0.85f), fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                        Text(formatAxisValue(midKm), color = palette.cyan.copy(alpha = 0.7f), fontSize = 9.sp)
                        Text("0", color = palette.textMuted, fontSize = 9.sp)
                    }

                    Spacer(Modifier.width(5.dp))

                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .pointerInput(buckets) {
                                detectTapGestures { offset ->
                                    val n = buckets.size
                                    if (n > 0) {
                                        val idx = ((offset.x / size.width.toFloat()) * n).toInt().coerceIn(0, n - 1)
                                        selectedIdx = if (selectedIdx == idx) null else idx
                                    }
                                }
                            }
                    ) {
                        val topPad = 7.dp.toPx()
                        val bottomPad = 7.dp.toPx()
                        val chartH = (size.height - topPad - bottomPad).coerceAtLeast(20f)
                        val n = buckets.size
                        val slotW = size.width / n.coerceAtLeast(1)
                        val barW = (slotW * 0.54f).coerceIn(6f, 34f)

                        // Horizontal guide lines aligned to top/mid/bottom Y-axis labels
                        for (g in 0..2) {
                            val y = topPad + chartH * (g / 2f)
                            drawLine(
                                color = palette.trackBg,
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1.dp.toPx()
                            )
                        }

                        // Highlight selected slot
                        effectiveSelected?.let { sel ->
                            val cx = sel * slotW + slotW / 2f
                            drawRoundRect(
                                color = palette.cyan.copy(alpha = 0.08f),
                                topLeft = Offset(cx - slotW / 2f, topPad),
                                size = Size(slotW, chartH),
                                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                            )
                        }

                        // Run km bars + strength dots + load pts
                        val loadPts = mutableListOf<Offset>()
                        buckets.forEachIndexed { idx, b ->
                            val cx = idx * slotW + slotW / 2f
                            val kmFrac = (b.runKm.toFloat() / maxKm).coerceIn(0f, 1f)
                            val barH = kmFrac * chartH
                            val isSel = idx == selectedIdx
                            if (barH > 1.5f) {
                                drawRoundRect(
                                    color = if (isSel) palette.cyan else palette.cyan.copy(alpha = 0.72f),
                                    topLeft = Offset(cx - barW / 2f, topPad + chartH - barH),
                                    size = Size(barW, barH),
                                    cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                                )
                            }
                            if (b.strengthCount > 0) {
                                val dotY = (topPad + chartH - barH - 6.dp.toPx()).coerceAtLeast(topPad)
                                drawCircle(
                                    color = palette.violet,
                                    radius = if (isSel) 4.8.dp.toPx() else 3.8.dp.toPx(),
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
                                color = palette.amber,
                                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                            loadPts.forEachIndexed { idx, pt ->
                                drawCircle(
                                    color = palette.amber,
                                    radius = if (idx == selectedIdx) 4.dp.toPx() else 2.8.dp.toPx(),
                                    center = pt
                                )
                            }
                        }
                    }

                    Spacer(Modifier.width(5.dp))

                    // Right Y-axis ticks (load)
                    Column(
                        modifier = Modifier
                            .width(30.dp)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.Start
                    ) {
                        Text(maxLoad.roundToInt().toString(), color = palette.amber.copy(alpha = 0.85f), fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                        Text(midLoad.roundToInt().toString(), color = palette.amber.copy(alpha = 0.7f), fontSize = 9.sp)
                        Text("0", color = palette.textMuted, fontSize = 9.sp)
                    }
                }

                // Interactive X-axis label chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 33.dp, end = 35.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val step = when {
                        buckets.size > 12 -> 3
                        buckets.size > 7 -> 2
                        else -> 1
                    }
                    buckets.forEachIndexed { idx, b ->
                        if (idx % step == 0 || idx == buckets.lastIndex) {
                            val isSel = idx == selectedIdx
                            Text(
                                text = b.label,
                                color = if (isSel) palette.cyan else palette.textMuted,
                                fontSize = 9.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { selectedIdx = if (selectedIdx == idx) null else idx }
                                    .padding(horizontal = 2.dp, vertical = 1.dp)
                            )
                        }
                    }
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
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Recovery · ${rangeKey.uppercase()}",
                color = palette.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )

            val hasHrv = points.any { it.hrv != null }
            val hasSleep = points.any { it.sleepScore != null }
            val hasBb = points.any { it.bodyBatteryHigh != null }
            val hasStress = points.any { it.stressAvg != null }

            // Compact toggle chips with color indicators
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilterChip(
                    selected = showBb && hasBb,
                    onClick = { showBb = !showBb },
                    leadingIcon = { MetricDot(palette.cyan, showBb && hasBb) },
                    label = { Text(if (hasBb) "Body Battery" else "Body Battery —", fontSize = 10.sp) }
                )
                FilterChip(
                    selected = showStress && hasStress,
                    onClick = { showStress = !showStress },
                    leadingIcon = { MetricDot(palette.coral, showStress && hasStress) },
                    label = { Text(if (hasStress) "Stress" else "Stress —", fontSize = 10.sp) }
                )
                FilterChip(
                    selected = showHrv && hasHrv,
                    onClick = { showHrv = !showHrv },
                    leadingIcon = { MetricDot(palette.violet, showHrv && hasHrv) },
                    label = { Text(if (hasHrv) "Variability" else "Variability —", fontSize = 10.sp) }
                )
                FilterChip(
                    selected = showSleep && hasSleep,
                    onClick = { showSleep = !showSleep },
                    leadingIcon = { MetricDot(palette.emerald, showSleep && hasSleep) },
                    label = { Text(if (hasSleep) "Sleep" else "Sleep —", fontSize = 10.sp) }
                )
            }

            val showRightHrvAxis = showHrv && hasHrv
            val hasAnyData = points.any {
                (showHrv && it.hrv != null) ||
                    (showSleep && it.sleepScore != null) ||
                    (showBb && it.bodyBatteryHigh != null) ||
                    (showStress && it.stressAvg != null)
            }

            if (!hasAnyData) {
                Text(
                    text = "No biometrics in this range.",
                    color = palette.textMuted,
                    fontSize = 12.sp
                )
            } else {
                // HRV auto-scaled band when toggled ON
                val hrvVals = points.mapNotNull { it.hrv }
                val hrvMin = (hrvVals.minOrNull() ?: 30.0) - 5.0
                val hrvMax = max((hrvVals.maxOrNull() ?: 90.0) + 5.0, hrvMin + 15.0)
                val hrvMid = (hrvMin + hrvMax) / 2.0

                // Unit headers
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "%",
                        color = palette.textMuted,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(24.dp),
                        textAlign = TextAlign.End
                    )
                    Spacer(Modifier.weight(1f))
                    if (showRightHrvAxis) {
                        Text(
                            text = "ms",
                            color = palette.violet,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(28.dp),
                            textAlign = TextAlign.Start
                        )
                    }
                }

                // Dual Y-axis + Chart Canvas
                val chartHeight = 144.dp
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(chartHeight),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left Y-axis ticks (0..100%)
                    Column(
                        modifier = Modifier
                            .width(24.dp)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.End
                    ) {
                        Text("100", color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                        Text("50", color = palette.textMuted, fontSize = 9.sp)
                        Text("0", color = palette.textMuted, fontSize = 9.sp)
                    }

                    Spacer(Modifier.width(5.dp))

                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        val topPad = 7.dp.toPx()
                        val bottomPad = 7.dp.toPx()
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
                                pts.forEach { drawCircle(color = color, radius = 3.dp.toPx(), center = it) }
                            }
                        }

                        if (showSleep) {
                            drawMetricLine(palette.emerald) { it.sleepScore?.div(100f) }
                        }
                        if (showBb) {
                            drawMetricLine(palette.cyan) { it.bodyBatteryHigh?.div(100f) }
                        }
                        if (showStress) {
                            drawMetricLine(palette.coral) { it.stressAvg?.div(100f) }
                        }
                        if (showRightHrvAxis) {
                            drawMetricLine(palette.violet) { p ->
                                p.hrv?.let { ((it - hrvMin) / (hrvMax - hrvMin)).toFloat() }
                            }
                        }
                    }

                    if (showRightHrvAxis) {
                        Spacer(Modifier.width(5.dp))
                        // Right Y-axis ticks (HRV ms)
                        Column(
                            modifier = Modifier
                                .width(28.dp)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.Start
                        ) {
                            Text("${hrvMax.roundToInt()}", color = palette.violet.copy(alpha = 0.9f), fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                            Text("${hrvMid.roundToInt()}", color = palette.violet.copy(alpha = 0.72f), fontSize = 9.sp)
                            Text("${hrvMin.roundToInt()}", color = palette.violet.copy(alpha = 0.6f), fontSize = 9.sp)
                        }
                    }
                }

                // X-axis labels
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 29.dp, end = if (showRightHrvAxis) 33.dp else 0.dp),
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
private fun MetricDot(color: Color, active: Boolean) {
    Box(
        modifier = Modifier
            .size(7.dp)
            .clip(CircleShape)
            .background(if (active) color else color.copy(alpha = 0.35f))
    )
}

@Composable
private fun ToleranceAndAcclimationCard(
    tolerance: RunningToleranceData?,
    acclimation: AcclimationData?
) {
    val palette = LocalAppColors.current
    var showTolInfo by remember { mutableStateOf(false) }
    var showAccInfo by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            tolerance?.let { tol ->
                val impact = tol.weeklyImpactLoad ?: 0
                val cap = tol.weeklyTolerance ?: 0
                val frac = if (cap > 0) (impact.toFloat() / cap.toFloat()).coerceIn(0f, 1f) else 0f
                val barColor = when (tol.status.lowercase()) {
                    "above" -> palette.coral
                    "below" -> palette.amber
                    else -> palette.emerald
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showTolInfo = !showTolInfo },
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Running tolerance", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Icon(
                                imageVector = if (showTolInfo) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = palette.textMuted,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Text("$impact / $cap", color = barColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    LinearProgressIndicator(
                        progress = { frac },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = barColor,
                        trackColor = palette.trackBg
                    )
                    AnimatedVisibility(
                        visible = showTolInfo,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        val statusHint = when (tol.status.lowercase()) {
                            "above" -> "Above weekly tolerance — ease volume slightly."
                            "below" -> "Below target — room to build aerobic load."
                            else -> "Within optimal impact-load band."
                        }
                        Text(statusHint, color = palette.textSecondary, fontSize = 11.sp)
                    }
                }
            }

            acclimation?.let { acc ->
                if (tolerance != null) HorizontalDivider(color = palette.trackBg)
                val heatFrac = ((acc.heatPct ?: 0) / 100f).coerceIn(0f, 1f)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAccInfo = !showAccInfo },
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.Whatshot,
                                contentDescription = null,
                                tint = palette.amber,
                                modifier = Modifier.size(16.dp)
                            )
                            Text("Heat acclimation", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Icon(
                                imageVector = if (showAccInfo) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = palette.textMuted,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            acc.altitudeM?.takeIf { it > 0 }?.let { alt ->
                                TrendTagPill("${alt}m", palette.cyan, palette.bgPill)
                            }
                            Text(
                                text = acc.heatPct?.let { "$it%" } ?: "--",
                                color = palette.amber,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { heatFrac },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = palette.amber,
                        trackColor = palette.trackBg
                    )
                    AnimatedVisibility(
                        visible = showAccInfo,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        val hint = acc.trend?.takeIf { it.isNotBlank() }
                            ?: "Adaptation to warm outdoor runs over the past 14 days."
                        Text(hint, color = palette.textSecondary, fontSize = 11.sp)
                    }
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
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.EmojiEvents,
                    contentDescription = null,
                    tint = palette.amber,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Personal records",
                    color = palette.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                records.forEach { pr ->
                    Column(
                        modifier = Modifier
                            .width(128.dp)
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
                        Text(
                            text = pr.label.uppercase(),
                            color = palette.textMuted,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = pr.valueDisplay,
                            color = palette.amber,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        pr.date?.let {
                            Text(it, color = palette.textSecondary, fontSize = 10.sp, maxLines = 1)
                        }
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
                .size(7.dp)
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

private fun formatAxisValue(v: Float): String {
    return if (v >= 10f || v % 1f < 0.05f || v % 1f > 0.95f) {
        v.roundToInt().toString()
    } else {
        String.format(Locale.US, "%.1f", v)
    }
}
