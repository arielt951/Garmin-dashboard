package com.garmin.pixeldashboard.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garmin.pixeldashboard.data.CoachPlan
import com.garmin.pixeldashboard.data.PushWorkoutResponse
import com.garmin.pixeldashboard.data.RunWorkoutStep
import com.garmin.pixeldashboard.data.StrengthBlock
import com.garmin.pixeldashboard.data.SuggestedRunWorkout
import com.garmin.pixeldashboard.data.SuggestedStrengthWorkout
import com.garmin.pixeldashboard.data.TrainingProfile
import com.garmin.pixeldashboard.data.TrainingProfileUpdateRequest
import com.garmin.pixeldashboard.widget.LocalAppColors
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CoachTabContent(
    coachPlan: CoachPlan?,
    trainingProfile: TrainingProfile?,
    isLoadingPlan: Boolean,
    isRefiningPlan: Boolean,
    coachError: String?,
    pushingType: String?,
    pushedRun: PushWorkoutResponse?,
    pushedStrength: PushWorkoutResponse?,
    onRefreshPlan: (Boolean) -> Unit,
    onRefinePlan: (feedback: String, target: String) -> Unit,
    onEditGoal: () -> Unit,
    onPushWorkout: (String) -> Unit,
    onStartLiveStrength: (SuggestedStrengthWorkout) -> Unit,
    onOpenRoutePlanner: (Double) -> Unit,
    onOpenGarminUrl: (String) -> Unit
) {
    val palette = LocalAppColors.current
    val activeProfile = coachPlan?.trainingProfile ?: trainingProfile ?: TrainingProfile()

    var selectedModality by remember { mutableIntStateOf(0) } // 0 = Run, 1 = Strength
    var didAutoPickModality by remember { mutableStateOf(false) }

    LaunchedEffect(coachPlan?.generatedAt) {
        if (coachPlan != null && !didAutoPickModality) {
            selectedModality = if (coachPlan.recommendedToday.equals("strength", true)) 1 else 0
            didAutoPickModality = true
        }
    }

    // 1. Race Goal & Strength Format Banner
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onEditGoal() },
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "TRAINING GOAL & STYLE",
                        color = palette.textMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = activeProfile.phaseLabel.ifBlank { activeProfile.goalLabel },
                        color = palette.textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                OutlinedButton(
                    onClick = onEditGoal,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text("Edit Goal", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CoachBadge(
                    text = activeProfile.strengthStyleLabel,
                    color = palette.amber,
                    bg = palette.bgPill
                )
                if (activeProfile.targetTime.isNotBlank()) {
                    CoachBadge(
                        text = "Goal ${activeProfile.targetTime}",
                        color = palette.cyan,
                        bg = palette.bgPill
                    )
                }
                activeProfile.raceDate?.takeIf { activeProfile.goalRace != "hybrid_fitness" }?.let { d ->
                    CoachBadge(
                        text = d,
                        color = palette.textSecondary,
                        bg = palette.bgPill
                    )
                }
            }
        }
    }

    // 2. Loading or Empty State
    if (coachPlan == null) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = palette.aiBg),
            shape = RoundedCornerShape(22.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isLoadingPlan) {
                    CircularProgressIndicator(color = palette.cyan, modifier = Modifier.size(28.dp))
                    Text(
                        text = "Building your Run & Strength plan from Garmin stats...",
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = palette.cyan,
                        modifier = Modifier.size(26.dp)
                    )
                    Text(
                        text = "Ready to generate today's hybrid workouts",
                        color = palette.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Uses your last 10 days of runs & lifts, current Garmin readiness, and your race goal.",
                        color = palette.textSecondary,
                        fontSize = 12.sp
                    )
                    if (!coachError.isNullOrBlank()) {
                        Text(coachError, color = palette.coral, fontSize = 12.sp)
                    }
                    Button(
                        onClick = { onRefreshPlan(true) },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.cyan)
                    ) {
                        Text("Generate Today's Plan", color = Color(0xFF06101B), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        return
    }

    // 3. AI Coach Verdict Header Card
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = palette.aiBg),
        shape = RoundedCornerShape(22.dp)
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
                    text = "TODAY'S COACH PLAN",
                    color = palette.cyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                CoachBadge(
                    text = coachPlan.sourceBadge(),
                    color = palette.violet,
                    bg = palette.bgTile
                )
                val recColor = when (coachPlan.recommendedToday.lowercase()) {
                    "run" -> palette.cyan
                    "strength" -> palette.amber
                    else -> palette.emerald
                }
                CoachBadge(
                    text = "PICK: ${coachPlan.recommendedToday.uppercase()}",
                    color = recColor,
                    bg = palette.bgTile
                )
            }

            if (coachPlan.coachOverview.isNotBlank()) {
                Text(
                    text = coachPlan.coachOverview,
                    color = palette.textPrimary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            }

            if (!coachError.isNullOrBlank()) {
                Text(coachError, color = palette.coral, fontSize = 11.sp)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Based on last 10 days + live Garmin stats",
                    color = palette.textMuted,
                    fontSize = 11.sp
                )
                TextButton(
                    onClick = { onRefreshPlan(true) },
                    enabled = !isLoadingPlan
                ) {
                    if (isLoadingPlan) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = palette.cyan
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Generating...", color = palette.cyan, fontSize = 12.sp)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = palette.cyan,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Regenerate", color = palette.cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // 4. Segmented Modality Selector: Run vs Strength
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ModalityToggleButton(
            label = "Run Session",
            isRecommended = coachPlan.recommendedToday.equals("run", true),
            selected = selectedModality == 0,
            accent = palette.cyan,
            icon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.DirectionsRun,
                    contentDescription = null,
                    tint = if (selectedModality == 0) palette.cyan else palette.textMuted,
                    modifier = Modifier.size(18.dp)
                )
            },
            onClick = { selectedModality = 0 },
            modifier = Modifier.weight(1f)
        )
        ModalityToggleButton(
            label = "Strength",
            isRecommended = coachPlan.recommendedToday.equals("strength", true),
            selected = selectedModality == 1,
            accent = palette.amber,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.FitnessCenter,
                    contentDescription = null,
                    tint = if (selectedModality == 1) palette.amber else palette.textMuted,
                    modifier = Modifier.size(18.dp)
                )
            },
            onClick = { selectedModality = 1 },
            modifier = Modifier.weight(1f)
        )
    }

    // 5. Active Suggested Workout Card
    if (selectedModality == 0) {
        SuggestedRunCard(
            workout = coachPlan.runWorkout,
            isPushing = pushingType == "run",
            pushedResult = pushedRun,
            onPushToGarmin = { onPushWorkout("run") },
            onPlanRoute = { onOpenRoutePlanner(coachPlan.runWorkout.estimatedDistanceKm.coerceIn(2.0, 25.0)) },
            onOpenGarminUrl = onOpenGarminUrl
        )
    } else {
        SuggestedStrengthCard(
            workout = coachPlan.strengthWorkout,
            isPushing = pushingType == "strength",
            pushedResult = pushedStrength,
            onPushToGarmin = { onPushWorkout("strength") },
            onStartLiveWorkout = { onStartLiveStrength(coachPlan.strengthWorkout) },
            onOpenGarminUrl = onOpenGarminUrl
        )
    }

    // 6. Coach Correction / Refinement Prompt Bar
    var correctionText by remember { mutableStateOf("") }
    val activeTarget = if (selectedModality == 0) "run" else "strength"
    val quickTweaks = if (selectedModality == 0) {
        listOf("Shorter (30 min)", "Easier / Zone 2", "Tomorrow evening", "Make it tempo")
    } else {
        listOf("Shorter (30 min)", "Dumbbells only", "Lighter RPE", "Upper body only")
    }
    val submitCorrection: () -> Unit = {
        val clean = correctionText.trim()
        if (clean.isNotBlank() && !isRefiningPlan && !isLoadingPlan) {
            onRefinePlan(clean, activeTarget)
            correctionText = ""
        }
    }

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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "TWEAK THIS ${if (selectedModality == 0) "RUN" else "STRENGTH"} PLAN",
                        color = palette.cyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Almost right? Tell the coach what to change.",
                        color = palette.textSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            coachPlan.lastRefinement?.takeIf { it.isNotBlank() }?.let { note ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.emerald.copy(alpha = 0.14f))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Adjusted: \"$note\"",
                        color = palette.emerald,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                quickTweaks.forEach { chip ->
                    FilterChip(
                        selected = false,
                        enabled = !isRefiningPlan && !isLoadingPlan,
                        onClick = { correctionText = chip },
                        label = { Text(chip, fontSize = 11.sp) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = correctionText,
                    onValueChange = { correctionText = it },
                    placeholder = {
                        Text(
                            text = if (selectedModality == 0)
                                "e.g. Make it 35 min tomorrow morning"
                            else
                                "e.g. Swap barbell bench for dumbbells",
                            fontSize = 12.sp
                        )
                    },
                    enabled = !isRefiningPlan && !isLoadingPlan,
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submitCorrection() }),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                )
                IconButton(
                    onClick = submitCorrection,
                    enabled = correctionText.isNotBlank() && !isRefiningPlan && !isLoadingPlan,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(
                            if (correctionText.isNotBlank() && !isRefiningPlan) palette.cyan
                            else palette.bgPill
                        )
                ) {
                    if (isRefiningPlan) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = palette.cyan
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send correction to coach",
                            tint = if (correctionText.isNotBlank()) Color(0xFF06101B) else palette.textMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModalityToggleButton(
    label: String,
    isRecommended: Boolean,
    selected: Boolean,
    accent: Color,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppColors.current
    Card(
        modifier = modifier.clickable { onClick() },
        colors = CardDefaults.cardColors(
            containerColor = if (selected) palette.bgTile else palette.bgCard
        ),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accent else palette.trackBg
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            icon()
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = if (selected) palette.textPrimary else palette.textSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            if (isRecommended) {
                Spacer(Modifier.width(5.dp))
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(RoundedCornerShape(50))
                        .background(palette.emerald)
                )
            }
        }
    }
}

@Composable
private fun SuggestedRunCard(
    workout: SuggestedRunWorkout,
    isPushing: Boolean,
    pushedResult: PushWorkoutResponse?,
    onPushToGarmin: () -> Unit,
    onPlanRoute: () -> Unit,
    onOpenGarminUrl: (String) -> Unit
) {
    val palette = LocalAppColors.current

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = workout.phaseLabel.ifBlank { "RUNNING SESSION" }.uppercase(),
                        color = palette.cyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = workout.title,
                        color = palette.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                CoachBadge(
                    text = workout.category.replace("_", " ").uppercase(),
                    color = palette.cyan,
                    bg = palette.bgPill
                )
            }

            // Suggested Next Run Time Window Banner
            if (workout.nextRunTime.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.cyan.copy(alpha = 0.14f))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = palette.cyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "SUGGESTED NEXT RUN TIME",
                            color = palette.textMuted,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = workout.nextRunTime,
                            color = palette.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Key Run Targets Row
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkoutStatBox("Duration", "${workout.durationMinutes} min", palette.textPrimary, Modifier.weight(1f))
                WorkoutStatBox("Est. Dist", String.format("%.1f km", workout.estimatedDistanceKm), palette.cyan, Modifier.weight(1f))
                WorkoutStatBox("Target", workout.targetHrZone.ifBlank { "Z2" }, palette.emerald, Modifier.weight(1f))
            }

            if (workout.targetPace.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.bgPill)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Target Pace", color = palette.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(workout.targetPace, color = palette.cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (workout.rationale.isNotBlank()) {
                Text(
                    text = workout.rationale,
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }

            HorizontalDivider(color = palette.trackBg)

            Text(
                text = "WORKOUT STEPS",
                color = palette.textMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )

            workout.steps.forEachIndexed { idx, step ->
                RunStepRow(index = idx + 1, step = step)
            }

            if (workout.coachTip.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.aiBg)
                        .padding(10.dp)
                ) {
                    Text(
                        text = "Tip: ${workout.coachTip}",
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }

            OutlinedButton(
                onClick = onPlanRoute,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.5.dp, palette.emerald)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Route,
                    contentDescription = null,
                    tint = palette.emerald,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Plan Beach & Low-Crossing Route (${String.format("%.1f", workout.estimatedDistanceKm)} km)",
                    color = palette.emerald,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }

            val pushLabel = workout.nextRunDate?.takeIf { it.isNotBlank() }?.let { d ->
                "Send Run to Garmin Watch ($d)"
            } ?: "Send Run to Garmin Watch"
            PushToGarminAction(
                buttonText = pushLabel,
                accentColor = palette.cyan,
                isPushing = isPushing,
                pushedResult = pushedResult,
                onPush = onPushToGarmin,
                onOpenGarminUrl = onOpenGarminUrl
            )
        }
    }
}

@Composable
private fun RunStepRow(index: Int, step: RunWorkoutStep) {
    val palette = LocalAppColors.current
    val stepColor = when (step.type.lowercase()) {
        "warmup" -> palette.emerald
        "interval" -> palette.cyan
        "recovery" -> palette.amber
        "cooldown" -> palette.violet
        else -> palette.textSecondary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.bgPill)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(stepColor.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Text("$index", color = stepColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = step.label.ifBlank { step.type.replaceFirstChar { it.uppercase() } },
                    color = palette.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = step.prescriptionBadge(),
                    color = stepColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            val meta = buildList {
                step.targetPaceMinPerKm?.takeIf { it.isNotBlank() }?.let { add("$it /km") }
                step.targetHrZone?.let { add("Z$it") }
                if (step.notes.isNotBlank()) add(step.notes)
            }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(meta, color = palette.textSecondary, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun SuggestedStrengthCard(
    workout: SuggestedStrengthWorkout,
    isPushing: Boolean,
    pushedResult: PushWorkoutResponse?,
    onPushToGarmin: () -> Unit,
    onStartLiveWorkout: () -> Unit,
    onOpenGarminUrl: (String) -> Unit
) {
    val palette = LocalAppColors.current

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = workout.styleLabel.uppercase(),
                        color = palette.amber,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = workout.title,
                        color = palette.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                CoachBadge(
                    text = "${workout.durationMinutes} min",
                    color = palette.amber,
                    bg = palette.bgPill
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkoutStatBox("Focus", workout.focus, palette.textPrimary, Modifier.weight(1.3f))
                WorkoutStatBox("Intensity", workout.rpeTarget, palette.amber, Modifier.weight(1f))
            }

            if (workout.rationale.isNotBlank()) {
                Text(
                    text = workout.rationale,
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }

            HorizontalDivider(color = palette.trackBg)

            workout.blocks.forEach { block ->
                StrengthBlockSection(block)
            }

            if (workout.coachTip.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.aiBg)
                        .padding(10.dp)
                ) {
                    Text(
                        text = "Coach Note: ${workout.coachTip}",
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }

            OutlinedButton(
                onClick = onStartLiveWorkout,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.5.dp, palette.emerald)
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = palette.emerald,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Start Live Workout (Set Logger & Rest Timer)",
                    color = palette.emerald,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }

            PushToGarminAction(
                buttonText = "Send Strength to Garmin Watch",
                accentColor = palette.amber,
                isPushing = isPushing,
                pushedResult = pushedResult,
                onPush = onPushToGarmin,
                onOpenGarminUrl = onOpenGarminUrl
            )
        }
    }
}

@Composable
private fun StrengthBlockSection(block: StrengthBlock) {
    val palette = LocalAppColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.bgPill)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column {
            Text(
                text = block.label,
                color = palette.amber,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            if (block.subtitle.isNotBlank()) {
                Text(
                    text = block.subtitle,
                    color = palette.textMuted,
                    fontSize = 11.sp
                )
            }
        }
        block.exercises.forEach { ex ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = ex.name,
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = ex.prescriptionText(),
                        color = palette.cyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                val cue = listOfNotNull(
                    ex.rpe.takeIf { it.isNotBlank() },
                    ex.notes.takeIf { it.isNotBlank() }
                ).joinToString(" · ")
                if (cue.isNotBlank()) {
                    Text(cue, color = palette.textSecondary, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun PushToGarminAction(
    buttonText: String,
    accentColor: Color,
    isPushing: Boolean,
    pushedResult: PushWorkoutResponse?,
    onPush: () -> Unit,
    onOpenGarminUrl: (String) -> Unit
) {
    val palette = LocalAppColors.current
    if (pushedResult != null && pushedResult.status == "ok") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.emerald.copy(alpha = 0.14f))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = palette.emerald,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (pushedResult.scheduled)
                        "Scheduled on Garmin (${pushedResult.scheduledDate ?: "Today"}) — sync your watch!"
                    else
                        "Uploaded to Garmin Connect workout library!",
                    color = palette.emerald,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            pushedResult.garminUrl?.let { url ->
                Row(
                    modifier = Modifier.clickable { onOpenGarminUrl(url) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Open in Garmin Connect",
                        color = palette.cyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        tint = palette.cyan,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    } else {
        Button(
            onClick = onPush,
            enabled = !isPushing,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accentColor)
        ) {
            if (isPushing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = Color(0xFF06101B)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Sending to Garmin Connect...",
                    color = Color(0xFF06101B),
                    fontWeight = FontWeight.Bold
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Watch,
                    contentDescription = null,
                    tint = Color(0xFF06101B),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = buttonText,
                    color = Color(0xFF06101B),
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun WorkoutStatBox(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(palette.bgPill)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(label.uppercase(), color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(2.dp))
        Text(value, color = valueColor, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun CoachBadge(text: String, color: Color, bg: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text = text, color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TrainingGoalSheet(
    currentProfile: TrainingProfile,
    isSaving: Boolean,
    onSave: (TrainingProfileUpdateRequest) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAppColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var goalRace by remember(currentProfile) { mutableStateOf(currentProfile.goalRace) }
    var goalWeeks by remember(currentProfile) {
        mutableIntStateOf((currentProfile.weeksToRace ?: currentProfile.goalWeeks).coerceIn(1, 52))
    }
    var targetTime by remember(currentProfile) { mutableStateOf(currentProfile.targetTime) }
    var strengthStyle by remember(currentProfile) { mutableStateOf(currentProfile.strengthStyle) }
    var runsPerWeek by remember(currentProfile) { mutableIntStateOf(currentProfile.weeklyRunsGoal.coerceIn(1, 7)) }
    var strengthPerWeek by remember(currentProfile) { mutableIntStateOf(currentProfile.weeklyStrengthGoal.coerceIn(1, 7)) }
    var notes by remember(currentProfile) { mutableStateOf(currentProfile.notes) }

    val raceOptions = listOf(
        "5k" to "5K",
        "10k" to "10K",
        "half_marathon" to "Half Marathon",
        "marathon" to "Marathon",
        "hybrid_fitness" to "Hybrid Fitness"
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Training Goal & Coach Style",
                color = palette.textPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Saved to your backend profile so every AI run & strength suggestion adapts as race day gets closer.",
                color = palette.textSecondary,
                fontSize = 12.sp
            )

            // 1. Running Goal Distance
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("RUNNING GOAL", color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    raceOptions.forEach { (key, label) ->
                        FilterChip(
                            selected = goalRace == key,
                            onClick = { goalRace = key },
                            label = { Text(label) }
                        )
                    }
                }
            }

            // 2. Weeks Until Race (if race goal selected)
            if (goalRace != "hybrid_fitness") {
                val estDate = runCatching { LocalDate.now().plusWeeks(goalWeeks.toLong()).toString() }.getOrDefault("")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.bgTile)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("WEEKS TO RACE", color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = "$goalWeeks weeks ($estDate)",
                            color = palette.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = { if (goalWeeks > 1) goalWeeks -= 1 },
                            shape = RoundedCornerShape(10.dp)
                        ) { Text("-1w") }
                        OutlinedButton(
                            onClick = { if (goalWeeks < 52) goalWeeks += 1 },
                            shape = RoundedCornerShape(10.dp)
                        ) { Text("+1w") }
                    }
                }

                OutlinedTextField(
                    value = targetTime,
                    onValueChange = { targetTime = it },
                    label = { Text("Target Finish Time (optional, e.g. 1:40:00)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 3. Strength Training Style
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("STRENGTH PROGRAM FORMAT", color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                StyleOptionCard(
                    title = "Functional Strength (A–E Blocks)",
                    description = "A. Primer → B. Primary Strength (4×5) → C. Superset → D. Accessories → E. Optional Finisher",
                    selected = strengthStyle != "hybrid_athlete",
                    onClick = { strengthStyle = "functional_blocks" }
                )
                StyleOptionCard(
                    title = "Hybrid Athlete Strength",
                    description = "Compound strength (4×6–8 @ 1–2 RIR to protect running legs) + hypertrophy supersets + runner prehab & carries",
                    selected = strengthStyle == "hybrid_athlete",
                    onClick = { strengthStyle = "hybrid_athlete" }
                )
            }

            // 4. Weekly Split
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Runs/wk:", color = palette.textSecondary, fontSize = 12.sp)
                listOf(1, 2, 3, 4, 5).forEach { g ->
                    FilterChip(selected = runsPerWeek == g, onClick = { runsPerWeek = g }, label = { Text("$g") })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Strength/wk:", color = palette.textSecondary, fontSize = 12.sp)
                listOf(1, 2, 3, 4, 5).forEach { g ->
                    FilterChip(selected = strengthPerWeek == g, onClick = { strengthPerWeek = g }, label = { Text("$g") })
                }
            }

            // 5. Optional Notes
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Equipment or notes (optional)") },
                placeholder = { Text("e.g. Full gym + barbell, avoid heavy calves day before long run") },
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    onSave(
                        TrainingProfileUpdateRequest(
                            goalRace = goalRace,
                            goalWeeks = if (goalRace != "hybrid_fitness") goalWeeks else null,
                            targetTime = targetTime.trim(),
                            strengthStyle = strengthStyle,
                            weeklyRunsGoal = runsPerWeek,
                            weeklyStrengthGoal = strengthPerWeek,
                            notes = notes.trim()
                        )
                    )
                },
                enabled = !isSaving,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.cyan)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Color(0xFF06101B)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Saving & Generating Plan...", color = Color(0xFF06101B), fontWeight = FontWeight.Bold)
                } else {
                    Text("Save Goal & Regenerate Plan", color = Color(0xFF06101B), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun StyleOptionCard(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalAppColors.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = if (selected) palette.aiBg else palette.bgTile),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) palette.amber else palette.trackBg
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                if (selected) {
                    CoachBadge("SELECTED", palette.amber, palette.bgTile)
                }
            }
            Text(description, color = palette.textSecondary, fontSize = 11.sp, lineHeight = 16.sp)
        }
    }
}
