package com.garmin.pixeldashboard.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.garmin.pixeldashboard.data.SuggestedStrengthWorkout
import com.garmin.pixeldashboard.widget.LocalAppColors
import kotlinx.coroutines.delay

private data class RunnerSetState(
    val id: String,
    val blockLabel: String,
    val exerciseName: String,
    val setIndex: Int,
    val restSeconds: Int,
    val isTimed: Boolean,
    var weightText: String,
    var repsOrSecText: String,
    var done: Boolean = false
)

private fun buzzRestComplete(context: Context) {
    runCatching {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        vibrator?.vibrate(VibrationEffect.createOneShot(220L, VibrationEffect.DEFAULT_AMPLITUDE))
    }
}

private fun formatClock(totalSeconds: Int): String {
    val m = totalSeconds / 60
    val s = totalSeconds % 60
    return "${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
}

@Composable
fun LiveStrengthWorkoutDialog(
    workout: SuggestedStrengthWorkout,
    onClose: (summaryMessage: String?) -> Unit
) {
    val palette = LocalAppColors.current
    val context = LocalContext.current

    val allSets = remember(workout.title, workout.blocks) {
        mutableStateListOf<RunnerSetState>().apply {
            workout.blocks.forEachIndexed { bIdx, block ->
                block.exercises.forEachIndexed { eIdx, ex ->
                    val isTimed = ex.reps == null && (ex.durationSeconds ?: 0) > 0
                    val targetTxt = if (isTimed) (ex.durationSeconds ?: 45).toString() else (ex.reps ?: 8).toString()
                    for (s in 1..ex.sets.coerceIn(1, 10)) {
                        add(
                            RunnerSetState(
                                id = "${bIdx}_${eIdx}_${s}",
                                blockLabel = block.label,
                                exerciseName = ex.name,
                                setIndex = s,
                                restSeconds = ex.restSeconds.coerceIn(15, 300),
                                isTimed = isTimed,
                                weightText = "",
                                repsOrSecText = targetTxt,
                                done = false
                            )
                        )
                    }
                }
            }
        }
    }

    var elapsedSeconds by remember { mutableIntStateOf(0) }
    var restRemaining by remember { mutableIntStateOf(0) }
    var restTotal by remember { mutableIntStateOf(60) }
    var showSummary by remember { mutableStateOf(false) }

    // Workout elapsed clock
    LaunchedEffect(showSummary) {
        while (!showSummary) {
            delay(1000L)
            elapsedSeconds += 1
        }
    }

    // Rest countdown timer
    LaunchedEffect(restRemaining > 0) {
        while (restRemaining > 0) {
            delay(1000L)
            restRemaining -= 1
            if (restRemaining == 0) {
                buzzRestComplete(context)
            }
        }
    }

    val doneCount = allSets.count { it.done }
    val totalCount = allSets.size.coerceAtLeast(1)
    val totalRepsDone = allSets.filter { it.done && !it.isTimed }.sumOf { it.repsOrSecText.toIntOrNull() ?: 0 }
    val totalVolumeKg = allSets.filter { it.done && !it.isTimed }.sumOf { s ->
        val w = s.weightText.toDoubleOrNull() ?: 0.0
        val r = s.repsOrSecText.toIntOrNull() ?: 0
        (w * r).toInt()
    }

    Dialog(
        onDismissRequest = { onClose(null) },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.bgCard)
                .statusBarsPadding()
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.bgTile)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { onClose(null) }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close runner", tint = palette.textSecondary)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = workout.title,
                        color = palette.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Text(
                        text = "${formatClock(elapsedSeconds)} · $doneCount / $totalCount sets done",
                        color = palette.cyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Button(
                    onClick = { showSummary = true },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.emerald)
                ) {
                    Text("Finish", color = Color(0xFF06101B), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }

            LinearProgressIndicator(
                progress = { doneCount.toFloat() / totalCount.toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp),
                color = palette.emerald,
                trackColor = palette.trackBg
            )

            // Active Rest Countdown Banner
            if (restRemaining > 0) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    colors = CardDefaults.cardColors(containerColor = palette.aiBg),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Timer, contentDescription = null, tint = palette.cyan, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("REST TIMER", color = palette.cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                text = formatClock(restRemaining),
                                color = palette.textPrimary,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = { restRemaining = (restRemaining - 15).coerceAtLeast(0) }) {
                                    Text("-15s", color = palette.textSecondary, fontSize = 11.sp)
                                }
                                TextButton(onClick = {
                                    restRemaining += 15
                                    restTotal = maxOf(restTotal, restRemaining)
                                }) {
                                    Text("+15s", color = palette.cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                TextButton(onClick = { restRemaining = 0 }) {
                                    Text("Skip", color = palette.amber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        LinearProgressIndicator(
                            progress = { (restRemaining.toFloat() / restTotal.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = palette.cyan,
                            trackColor = palette.trackBg
                        )
                    }
                }
            }

            if (showSummary) {
                // Finished Summary View
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("Session Complete!", color = palette.emerald, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text(workout.title, color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SummaryBox("TIME", formatClock(elapsedSeconds), palette.cyan, Modifier.weight(1f))
                                SummaryBox("SETS", "$doneCount / $totalCount", palette.emerald, Modifier.weight(1f))
                                SummaryBox("VOLUME", "${totalVolumeKg} kg", palette.amber, Modifier.weight(1f))
                            }
                            Text(
                                text = "Logged $totalRepsDone reps. Start/save the Strength activity on your fenix to sync HR & Training Load to Garmin Connect.",
                                color = palette.textSecondary,
                                fontSize = 12.sp
                            )
                            Button(
                                onClick = {
                                    onClose("Finished '${workout.title}': $doneCount/$totalCount sets · ${totalVolumeKg} kg in ${formatClock(elapsedSeconds)}.")
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = palette.emerald)
                            ) {
                                Text("Done", color = Color(0xFF06101B), fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { showSummary = false },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("Back to Sets")
                            }
                        }
                    }
                }
            } else {
                // Interactive Block & Set Checklist
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val groupedByBlock = allSets.withIndex().groupBy { it.value.blockLabel }
                    groupedByBlock.forEach { (blockLabel, indexedSets) ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = palette.bgTile),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(blockLabel, color = palette.amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)

                                val byExercise = indexedSets.groupBy { it.value.exerciseName }
                                byExercise.forEach { (exName, exSets) ->
                                    Text(exName, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    exSets.forEach { (globalIdx, setState) ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (setState.done) palette.emerald.copy(alpha = 0.14f) else palette.bgPill)
                                                .padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = "#${setState.setIndex}",
                                                color = if (setState.done) palette.emerald else palette.textMuted,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.width(24.dp)
                                            )
                                            OutlinedTextField(
                                                value = setState.weightText,
                                                onValueChange = {
                                                    allSets[globalIdx] = setState.copy(weightText = it)
                                                },
                                                placeholder = { Text("kg", fontSize = 11.sp) },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                modifier = Modifier.weight(1f)
                                            )
                                            OutlinedTextField(
                                                value = setState.repsOrSecText,
                                                onValueChange = {
                                                    allSets[globalIdx] = setState.copy(repsOrSecText = it)
                                                },
                                                placeholder = { Text(if (setState.isTimed) "sec" else "reps", fontSize = 11.sp) },
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                modifier = Modifier.weight(0.9f)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(CircleShape)
                                                    .background(if (setState.done) palette.emerald else palette.trackBg)
                                                    .clickable {
                                                        val nextDone = !setState.done
                                                        allSets[globalIdx] = setState.copy(done = nextDone)
                                                        if (nextDone) {
                                                            restTotal = setState.restSeconds
                                                            restRemaining = setState.restSeconds
                                                        }
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = "Complete set",
                                                    tint = if (setState.done) Color(0xFF06101B) else palette.textMuted,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun SummaryBox(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    val palette = LocalAppColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(palette.bgPill)
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(2.dp))
        Text(value, color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
