package com.garmin.pixeldashboard.ui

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garmin.pixeldashboard.data.LastStrengthData
import com.garmin.pixeldashboard.data.StrengthProgressionReport
import com.garmin.pixeldashboard.data.StrengthSetEditItem
import com.garmin.pixeldashboard.widget.LocalAppColors
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun StrengthProgressionCard(
    report: StrengthProgressionReport?,
    selectedRange: String,
    isLoading: Boolean,
    onSelectRange: (String) -> Unit,
    onRefresh: () -> Unit
) {
    val palette = LocalAppColors.current
    var selectedExerciseIdx by remember(report?.generatedAt) { mutableIntStateOf(0) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.FitnessCenter,
                        contentDescription = null,
                        tint = palette.amber,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Strength progression",
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = selectedRange == "30d",
                        onClick = { onSelectRange("30d") },
                        label = { Text("60D", fontSize = 10.sp) }
                    )
                    FilterChip(
                        selected = selectedRange == "12m",
                        onClick = { onSelectRange("12m") },
                        label = { Text("12M", fontSize = 10.sp) }
                    )
                    IconButton(onClick = onRefresh, enabled = !isLoading, modifier = Modifier.size(28.dp)) {
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = palette.amber)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh progression", tint = palette.amber, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            val exercises = report?.exercises.orEmpty()
            if (isLoading && exercises.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = palette.amber, modifier = Modifier.size(22.dp))
                }
            } else if (exercises.isEmpty()) {
                Text(
                    text = "No labeled sets yet.",
                    color = palette.textMuted,
                    fontSize = 12.sp
                )
            } else {
                // Exercise selector pills
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    exercises.forEachIndexed { idx, ex ->
                        FilterChip(
                            selected = selectedExerciseIdx == idx,
                            onClick = { selectedExerciseIdx = idx },
                            label = { Text(ex.name, fontSize = 11.sp) }
                        )
                    }
                }

                val active = exercises.getOrElse(selectedExerciseIdx) { exercises.first() }
                val isWeighted = active.prWeightKg > 0.0
                var selectedPtIdx by remember(active.name, selectedRange) { mutableStateOf<Int?>(null) }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.bgPill)
                            .padding(10.dp)
                    ) {
                        Text(if (isWeighted) "PR WEIGHT" else "TOTAL REPS", color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (isWeighted) "${active.prWeightKg} kg" else "${active.totalReps}",
                            color = palette.amber,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.bgPill)
                            .padding(10.dp)
                    ) {
                        Text(if (isWeighted) "PROGRESS" else "TOTAL SETS", color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        val deltaTxt = if (isWeighted) {
                            if (active.weightDeltaKg >= 0) "+${active.weightDeltaKg} kg" else "${active.weightDeltaKg} kg"
                        } else {
                            "${active.totalSets} sets"
                        }
                        Text(
                            text = deltaTxt,
                            color = if (active.weightDeltaKg >= 0) palette.emerald else palette.coral,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Line chart of max weight (or reps if bodyweight) with explicit Y-axis unit + ticks
                val pts = active.points
                if (pts.isNotEmpty()) {
                    val values = pts.map { if (isWeighted) it.maxWeightKg.toFloat() else it.reps.toFloat() }
                    val minW = (values.minOrNull() ?: 0f) * 0.85f
                    val maxW = max((values.maxOrNull() ?: 10f) * 1.1f, minW + 5f)
                    val midW = (minW + maxW) / 2f

                    val activePtIdx = selectedPtIdx?.takeIf { it in pts.indices }
                    activePtIdx?.let { idx ->
                        val p = pts[idx]
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.bgPill)
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(p.label, color = palette.amber, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            val detail = if (isWeighted) {
                                "· ${p.maxWeightKg} kg · ${p.sets}×${p.reps}"
                            } else {
                                "· ${p.reps} reps · ${p.sets} sets"
                            }
                            Text(detail, color = palette.textSecondary, fontSize = 10.sp)
                        }
                    }

                    // Y-axis unit header
                    Text(
                        text = if (isWeighted) "kg" else "reps",
                        color = palette.amber,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(30.dp),
                        textAlign = TextAlign.End
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(128.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .width(30.dp)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.End
                        ) {
                            Text("${maxW.roundToInt()}", color = palette.amber.copy(alpha = 0.9f), fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                            Text("${midW.roundToInt()}", color = palette.amber.copy(alpha = 0.72f), fontSize = 9.sp)
                            Text("${minW.roundToInt()}", color = palette.textMuted, fontSize = 9.sp)
                        }

                        Spacer(Modifier.width(6.dp))

                        Canvas(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .pointerInput(pts) {
                                    detectTapGestures { offset ->
                                        val n = pts.size
                                        if (n == 1) {
                                            selectedPtIdx = if (selectedPtIdx == 0) null else 0
                                        } else if (n > 1) {
                                            val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                            val idx = (frac * (n - 1)).roundToInt().coerceIn(0, n - 1)
                                            selectedPtIdx = if (selectedPtIdx == idx) null else idx
                                        }
                                    }
                                }
                        ) {
                            val topPad = 7.dp.toPx()
                            val bottomPad = 7.dp.toPx()
                            val chartH = (size.height - topPad - bottomPad).coerceAtLeast(20f)

                            for (g in 0..2) {
                                val y = topPad + chartH * (g / 2f)
                                drawLine(palette.trackBg, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                            }

                            val offsets = values.mapIndexed { idx, v ->
                                val x = if (values.size == 1) size.width / 2f else (idx.toFloat() / (values.size - 1)) * size.width
                                val norm = ((v - minW) / (maxW - minW)).coerceIn(0f, 1f)
                                Offset(x, topPad + chartH * (1f - norm))
                            }

                            if (offsets.size >= 2) {
                                val path = Path().apply {
                                    moveTo(offsets.first().x, offsets.first().y)
                                    for (i in 1 until offsets.size) lineTo(offsets[i].x, offsets[i].y)
                                }
                                drawPath(
                                    path = path,
                                    color = palette.amber,
                                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                            offsets.forEachIndexed { idx, pt ->
                                val isSel = idx == activePtIdx
                                drawCircle(color = palette.bgTile, radius = if (isSel) 7.dp.toPx() else 5.dp.toPx(), center = pt)
                                drawCircle(color = palette.amber, radius = if (isSel) 4.8.dp.toPx() else 3.5.dp.toPx(), center = pt)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 36.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(pts.first().label, color = palette.textMuted, fontSize = 9.sp)
                        if (pts.size >= 3) Text(pts[pts.size / 2].label, color = palette.textMuted, fontSize = 9.sp)
                        Text(pts.last().label, color = palette.textMuted, fontSize = 9.sp)
                    }
                }
            }
        }
    }
}

private data class EditableSetRowState(
    val setNumber: Int,
    var exercise: String,
    var weightText: String,
    var repsText: String
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditStrengthSetsSheet(
    strength: LastStrengthData,
    isSaving: Boolean,
    errorMessage: String?,
    onSave: (Long, List<StrengthSetEditItem>) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAppColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val rows = remember(strength.id, strength.setDetails) {
        mutableStateListOf<EditableSetRowState>().apply {
            strength.setDetails.forEach { s ->
                add(
                    EditableSetRowState(
                        setNumber = s.setNumber,
                        exercise = s.exercise,
                        weightText = if (s.weightKg > 0) {
                            if (s.weightKg % 1.0 == 0.0) s.weightKg.toInt().toString() else s.weightKg.toString()
                        } else "0",
                        repsText = s.reps.toString()
                    )
                )
            }
        }
    }

    var focusedSetIdx by remember { mutableIntStateOf(0) }
    val presets = listOf(
        "Barbell Back Squat",
        "Barbell Bench Press",
        "Romanian Deadlift",
        "Pull-Up",
        "Dumbbell Row",
        "Shoulder Press",
        "Bulgarian Split Squat",
        "Push-Up"
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.bgCard,
        contentColor = palette.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Edit Garmin Strength Sets",
                color = palette.textPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "${strength.name} (${strength.shortDate()}) · Fix watch misdetections and write straight back to Garmin Connect.",
                color = palette.textSecondary,
                fontSize = 12.sp
            )

            // Quick exercise preset chips apply to the selected set
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "QUICK FILL FOR SET #${rows.getOrNull(focusedSetIdx)?.setNumber ?: 1}",
                    color = palette.textMuted,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    presets.forEach { preset ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                if (focusedSetIdx in rows.indices) {
                                    rows[focusedSetIdx] = rows[focusedSetIdx].copy(exercise = preset)
                                }
                            },
                            label = { Text(preset, fontSize = 10.sp) }
                        )
                    }
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Text(errorMessage, color = palette.coral, fontSize = 12.sp)
            }

            rows.forEachIndexed { idx, row ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (idx == focusedSetIdx) palette.aiBg else palette.bgTile
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "SET #${row.setNumber}",
                                color = palette.amber,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (idx != focusedSetIdx) {
                                FilterChip(
                                    selected = false,
                                    onClick = { focusedSetIdx = idx },
                                    label = { Text("Select for quick fill", fontSize = 10.sp) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = row.exercise,
                            onValueChange = {
                                focusedSetIdx = idx
                                rows[idx] = row.copy(exercise = it)
                            },
                            label = { Text("Exercise") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = row.weightText,
                                onValueChange = { rows[idx] = row.copy(weightText = it) },
                                label = { Text("Weight (kg)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = row.repsText,
                                onValueChange = { rows[idx] = row.copy(repsText = it) },
                                label = { Text("Reps") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val actId = strength.id ?: return@Button
                    val edits = rows.map { r ->
                        StrengthSetEditItem(
                            setNumber = r.setNumber,
                            exercise = r.exercise.trim().ifBlank { "Unlabeled" },
                            reps = r.repsText.trim().toIntOrNull()?.coerceAtLeast(0) ?: 0,
                            weightKg = r.weightText.trim().toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                        )
                    }
                    onSave(actId, edits)
                },
                enabled = !isSaving && strength.id != null && rows.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.amber)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF06101B))
                    Spacer(Modifier.width(8.dp))
                    Text("Updating Garmin Connect...", color = Color(0xFF06101B), fontWeight = FontWeight.Bold)
                } else {
                    Text("Save Sets to Garmin Connect", color = Color(0xFF06101B), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
