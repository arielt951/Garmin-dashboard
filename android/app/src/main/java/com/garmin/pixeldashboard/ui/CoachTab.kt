package com.garmin.pixeldashboard.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.PedalBike
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pool
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.rounded.Waves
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.garmin.pixeldashboard.data.CoachPlan
import com.garmin.pixeldashboard.data.ExtraSportStatus
import com.garmin.pixeldashboard.data.PushWorkoutResponse
import com.garmin.pixeldashboard.data.RunWorkoutStep
import com.garmin.pixeldashboard.data.StrengthBlock
import com.garmin.pixeldashboard.data.SuggestedExtraSportWorkout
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

    var selectedModality by remember { mutableIntStateOf(0) } // 0 = Run, 1 = Strength, 2 = Extra Sport
    var didAutoPickModality by remember { mutableStateOf(false) }

    LaunchedEffect(coachPlan?.generatedAt, coachPlan?.extraSportWorkout?.sport) {
        if (coachPlan != null) {
            if (!didAutoPickModality) {
                selectedModality = when {
                    coachPlan.extraSportWorkout != null && coachPlan.recommendedToday.equals(coachPlan.extraSportWorkout.sport, true) -> 2
                    coachPlan.recommendedToday.equals("strength", true) -> 1
                    else -> 0
                }
                didAutoPickModality = true
            } else if (selectedModality == 2 && coachPlan.extraSportWorkout == null) {
                selectedModality = 0
            }
        }
    }

    // 1. Compact Visual Race Goal & Weekly Target Banner (tap to edit)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onEditGoal() },
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CoachBadge(
                        text = activeProfile.goalLabel.uppercase(),
                        color = palette.cyan,
                        bg = palette.bgPill
                    )
                    if (activeProfile.goalRace != "hybrid_fitness") {
                        val weeksOut = activeProfile.weeksToRace ?: activeProfile.goalWeeks
                        CoachBadge(
                            text = "${weeksOut}w out",
                            color = palette.amber,
                            bg = palette.bgPill
                        )
                    }
                    if (activeProfile.targetTime.isNotBlank()) {
                        CoachBadge(
                            text = activeProfile.targetTime,
                            color = palette.emerald,
                            bg = palette.bgPill
                        )
                    }
                }
                IconButton(
                    onClick = onEditGoal,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(palette.bgPill)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Edit goal",
                        tint = palette.cyan,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Weekly target dots + strength style pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    WeeklyTargetDots("Run", activeProfile.weeklyRunsGoal.coerceIn(0, 7), palette.cyan)
                    WeeklyTargetDots("Lift", activeProfile.weeklyStrengthGoal.coerceIn(0, 7), palette.amber)
                }
                CoachBadge(
                    text = activeProfile.strengthStyleLabel,
                    color = palette.textSecondary,
                    bg = palette.bgPill
                )
            }

            if (activeProfile.enabledSports.isNotEmpty()) {
                val statusMap = (coachPlan?.enabledSportsStatus ?: emptyList()).associateBy { it.sport }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    activeProfile.enabledSports.forEach { sp ->
                        val st = statusMap[sp]
                        val lbl = when (sp) {
                            "bike" -> "Bike"
                            "hike" -> "Hike"
                            "swim" -> "Swim"
                            "kitesurfing" -> "Kite"
                            else -> sp.replaceFirstChar { it.uppercase() }
                        }
                        val active = st?.activeForAi == true
                        CoachBadge(
                            text = if (active) "$lbl · ${st?.sessions30d ?: 0}" else lbl,
                            color = if (active) palette.emerald else palette.textMuted,
                            bg = if (active) palette.bentoEmeraldBg else palette.bgPill
                        )
                    }
                }
            }
        }
    }

    // 2. Loading or Empty State
    if (coachPlan == null) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = palette.bentoBlueBg),
            shape = RoundedCornerShape(24.dp)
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
                        text = "Building today's plan...",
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
                        text = "Today's Hybrid Plan",
                        color = palette.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (!coachError.isNullOrBlank()) {
                        Text(coachError, color = palette.coral, fontSize = 12.sp)
                    }
                    Button(
                        onClick = { onRefreshPlan(true) },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.cyan)
                    ) {
                        Text("Generate Plan", color = palette.onAccentButton, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        return
    }

    // 3. Compact AI Coach Verdict Header Card (tap-to-expand overview)
    var showOverview by remember(coachPlan.generatedAt) { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = palette.bentoBlueBg),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                CoachBadge(
                    text = coachPlan.sourceBadge(),
                    color = palette.violet,
                    bg = palette.bgTile
                )
                Spacer(Modifier.weight(1f))
                if (coachPlan.coachOverview.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.bgTile)
                            .clickable { showOverview = !showOverview }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Why?", color = palette.cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Icon(
                                imageVector = if (showOverview) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = palette.cyan,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
                IconButton(
                    onClick = { onRefreshPlan(true) },
                    enabled = !isLoadingPlan,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(palette.bgTile)
                ) {
                    if (isLoadingPlan) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 2.dp,
                            color = palette.cyan
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Regenerate plan",
                            tint = palette.cyan,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = showOverview && coachPlan.coachOverview.isNotBlank(),
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Text(
                    text = coachPlan.coachOverview,
                    color = palette.textPrimary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }

            if (!coachError.isNullOrBlank()) {
                Text(coachError, color = palette.coral, fontSize = 11.sp)
            }
        }
    }

    // 4. Segmented Modality Selector: Run vs Strength (+ active 30-day Extra Sport if available)
    val extraWorkout = coachPlan.extraSportWorkout
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(palette.bgPill)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        ModalityToggleButton(
            label = if (extraWorkout != null) "Run" else "Run Session",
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
        if (extraWorkout != null) {
            val extraIcon = when (extraWorkout.sport.lowercase()) {
                "bike" -> Icons.Rounded.PedalBike
                "hike" -> Icons.Rounded.Landscape
                "swim" -> Icons.Rounded.Pool
                "kitesurfing" -> Icons.Rounded.Waves
                else -> Icons.Rounded.AutoAwesome
            }
            ModalityToggleButton(
                label = extraWorkout.sportLabel.ifBlank { extraWorkout.sport.replaceFirstChar { it.uppercase() } },
                isRecommended = coachPlan.recommendedToday.equals(extraWorkout.sport, true),
                selected = selectedModality == 2,
                accent = palette.emerald,
                icon = {
                    Icon(
                        imageVector = extraIcon,
                        contentDescription = null,
                        tint = if (selectedModality == 2) palette.emerald else palette.textMuted,
                        modifier = Modifier.size(17.dp)
                    )
                },
                onClick = { selectedModality = 2 },
                modifier = Modifier.weight(1f)
            )
        }
    }

    // 5. Active Suggested Workout Card
    when {
        selectedModality == 0 -> SuggestedRunCard(
            workout = coachPlan.runWorkout,
            isPushing = pushingType == "run",
            pushedResult = pushedRun,
            onPushToGarmin = { onPushWorkout("run") },
            onPlanRoute = { onOpenRoutePlanner(coachPlan.runWorkout.estimatedDistanceKm.coerceIn(2.0, 25.0)) },
            onOpenGarminUrl = onOpenGarminUrl
        )
        selectedModality == 2 && extraWorkout != null -> SuggestedExtraSportCard(
            workout = extraWorkout,
            status = coachPlan.enabledSportsStatus.firstOrNull { it.sport == extraWorkout.sport }
        )
        else -> SuggestedStrengthCard(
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
    val activeTarget = when {
        selectedModality == 0 -> "run"
        selectedModality == 2 && extraWorkout != null -> "extra"
        else -> "strength"
    }
    val quickTweaks = when {
        selectedModality == 0 -> listOf("Shorter (30 min)", "Easier / Zone 2", "Tomorrow evening", "Make it tempo")
        selectedModality == 2 && extraWorkout != null -> listOf("Shorter (30 min)", "Easier recovery", "Harder endurance")
        else -> listOf("Shorter (30 min)", "Dumbbells only", "Lighter RPE", "Upper body only")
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
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            selectedModality == 0 -> "Tweak run"
                            selectedModality == 2 && extraWorkout != null -> "Tweak ${extraWorkout.sportLabel.lowercase()}"
                            else -> "Tweak strength"
                        },
                        color = palette.cyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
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
                            tint = if (correctionText.isNotBlank()) palette.onAccentButton else palette.textMuted,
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
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) palette.bgTile else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            icon()
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = if (selected) accent else palette.textMuted,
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
    var showWhy by remember(workout.title) { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = workout.phaseLabel.ifBlank { "Running session" },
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

            // Key Run Targets Row
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkoutStatBox("Duration", "${workout.durationMinutes} min", palette.textPrimary, Modifier.weight(1f))
                WorkoutStatBox("Dist", String.format("%.1f km", workout.estimatedDistanceKm), palette.cyan, Modifier.weight(1f))
                WorkoutStatBox("Zone", workout.targetHrZone.ifBlank { "Z2" }, palette.emerald, Modifier.weight(1f))
            }

            // Compact chips row: target pace + next run time
            if (workout.targetPace.isNotBlank() || workout.nextRunTime.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (workout.targetPace.isNotBlank()) {
                        CoachBadge(text = workout.targetPace, color = palette.cyan, bg = palette.bgPill)
                    }
                    if (workout.nextRunTime.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.cyan.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, tint = palette.cyan, modifier = Modifier.size(12.dp))
                            Text(workout.nextRunTime, color = palette.textPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            // Collapsible "Why this workout? ▾" pill
            if (workout.rationale.isNotBlank() || workout.coachTip.isNotBlank()) {
                WhyWorkoutToggle(
                    expanded = showWhy,
                    accent = palette.cyan,
                    rationale = workout.rationale,
                    coachTip = workout.coachTip,
                    onToggle = { showWhy = !showWhy }
                )
            }

            // Visual proportional interval timeline bar
            if (workout.steps.isNotEmpty()) {
                RunIntervalTimelineBar(
                    steps = workout.steps,
                    estDistanceKm = workout.estimatedDistanceKm,
                    estDurationMin = workout.durationMinutes
                )
            }

            workout.steps.forEachIndexed { idx, step ->
                RunStepRow(index = idx + 1, step = step)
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
                    text = "Plan Route (${String.format("%.1f", workout.estimatedDistanceKm)} km)",
                    color = palette.emerald,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }

            val pushLabel = workout.nextRunDate?.takeIf { it.isNotBlank() }?.let { d ->
                "Send to Watch ($d)"
            } ?: "Send Run to Watch"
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
private fun RunIntervalTimelineBar(
    steps: List<RunWorkoutStep>,
    estDistanceKm: Double,
    estDurationMin: Int
) {
    val palette = LocalAppColors.current
    val avgMinPerKm = if (estDistanceKm > 0.2 && estDurationMin > 0) {
        estDurationMin.toFloat() / estDistanceKm.toFloat()
    } else 5.5f

    data class Segment(val weight: Float, val color: Color)

    val segments = remember(steps, avgMinPerKm, palette) {
        val list = mutableListOf<Segment>()
        steps.forEach { step ->
            val color = when (step.type.lowercase()) {
                "warmup" -> palette.emerald
                "interval" -> palette.cyan
                "recovery" -> palette.amber
                "cooldown" -> palette.violet
                else -> palette.textSecondary
            }
            val singleMin = when {
                step.durationMinutes != null && step.durationMinutes > 0 -> step.durationMinutes.toFloat()
                step.distanceMeters != null && step.distanceMeters > 0 -> (step.distanceMeters / 1000f) * avgMinPerKm
                else -> 1f
            }.coerceAtLeast(0.4f)

            val reps = step.repeats.coerceAtLeast(1)
            val restMin = (step.restSeconds / 60f).coerceAtLeast(0f)
            if (reps > 1 && restMin > 0f && reps <= 10) {
                for (r in 0 until reps) {
                    list.add(Segment(singleMin, color))
                    if (r < reps - 1) {
                        list.add(Segment(restMin.coerceAtLeast(0.25f), palette.amber.copy(alpha = 0.72f)))
                    }
                }
            } else {
                val totalMin = singleMin * reps + if (reps > 1) restMin * (reps - 1) else 0f
                list.add(Segment(totalMin.coerceAtLeast(0.5f), color))
            }
        }
        list
    }

    if (segments.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(palette.trackBg),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            segments.forEach { seg ->
                Box(
                    modifier = Modifier
                        .weight(seg.weight)
                        .height(12.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(seg.color)
                )
            }
        }
        // Compact color key
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val presentTypes = steps.map { it.type.lowercase() }.toSet()
            if ("warmup" in presentTypes) TinyLegendDot("Warmup", palette.emerald)
            if ("interval" in presentTypes) TinyLegendDot("Work", palette.cyan)
            if ("recovery" in presentTypes || steps.any { it.repeats > 1 && it.restSeconds > 0 }) TinyLegendDot("Rest", palette.amber)
            if ("cooldown" in presentTypes) TinyLegendDot("Cooldown", palette.violet)
        }
    }
}

@Composable
private fun TinyLegendDot(label: String, color: Color) {
    val palette = LocalAppColors.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(color))
        Text(label, color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun RunStepRow(index: Int, step: RunWorkoutStep) {
    val palette = LocalAppColors.current
    var expanded by remember(index, step.label) { mutableStateOf(false) }
    val stepColor = when (step.type.lowercase()) {
        "warmup" -> palette.emerald
        "interval" -> palette.cyan
        "recovery" -> palette.amber
        "cooldown" -> palette.violet
        else -> palette.textSecondary
    }
    val typeTag = when (step.type.lowercase()) {
        "warmup" -> "Warmup"
        "interval" -> "Interval"
        "recovery" -> "Recovery"
        "cooldown" -> "Cooldown"
        else -> "Step $index"
    }
    val hasNote = step.notes.isNotBlank()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.bgPill)
            .clickable(enabled = hasNote) { expanded = !expanded }
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(stepColor.copy(alpha = 0.2f))
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(typeTag, color = stepColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            Text(
                text = step.prescriptionBadge(),
                color = palette.textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            step.targetPaceMinPerKm?.takeIf { it.isNotBlank() }?.let { pace ->
                CoachBadge(text = "$pace", color = stepColor, bg = palette.bgTile)
            }
            step.targetHrZone?.let { z ->
                CoachBadge(text = "Zone $z", color = palette.emerald, bg = palette.bgTile)
            }
            if (hasNote) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = palette.textMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        AnimatedVisibility(
            visible = expanded && hasNote,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Text(
                text = step.notes,
                color = palette.textSecondary,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(top = 6.dp, start = 4.dp)
            )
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
    var showWhy by remember(workout.title) { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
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

            if (workout.rationale.isNotBlank() || workout.coachTip.isNotBlank()) {
                WhyWorkoutToggle(
                    expanded = showWhy,
                    accent = palette.amber,
                    rationale = workout.rationale,
                    coachTip = workout.coachTip,
                    onToggle = { showWhy = !showWhy }
                )
            }

            workout.blocks.forEachIndexed { idx, block ->
                StrengthBlockSection(block = block, blockIndex = idx)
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
                    text = "Start Live Workout",
                    color = palette.emerald,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }

            PushToGarminAction(
                buttonText = "Send Strength to Watch",
                accentColor = palette.amber,
                isPushing = isPushing,
                pushedResult = pushedResult,
                onPush = onPushToGarmin,
                onOpenGarminUrl = onOpenGarminUrl
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StrengthBlockSection(block: StrengthBlock, blockIndex: Int) {
    val palette = LocalAppColors.current
    val blockLetter = remember(block.label, blockIndex) {
        val trimmed = block.label.trim()
        if (trimmed.isNotEmpty() && trimmed[0].isLetter() && (trimmed.length == 1 || trimmed[1] == '.' || trimmed[1] == ' ' || trimmed[1] == ':')) {
            trimmed[0].uppercaseChar().toString()
        } else {
            ('A' + blockIndex.coerceIn(0, 25)).toString()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.bgPill)
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(palette.amber.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Text(blockLetter, color = palette.amber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Text(
                text = block.label,
                color = palette.amber,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (block.subtitle.isNotBlank()) {
                Text(
                    text = block.subtitle,
                    color = palette.textMuted,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        block.exercises.forEach { ex ->
            var expanded by remember(ex.name) { mutableStateOf(false) }
            val guide = remember(ex.name, ex.garminQuery) {
                ExerciseIllustrations.resolve(ex.name, ex.garminQuery)
            }
            val effortText = ex.rpe.replace("RPE", "Effort", ignoreCase = true).trim()
            val cue = listOfNotNull(
                effortText.takeIf { it.isNotBlank() }?.let { if (it.startsWith("Effort", true)) it else "Effort $it" },
                ex.notes.takeIf { it.isNotBlank() }
            ).joinToString(" · ")

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.bgTile.copy(alpha = 0.65f))
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 9.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Image(
                        painter = painterResource(id = guide.drawableRes),
                        contentDescription = ex.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color(0xFF181C22))
                    )
                    Text(
                        text = ex.name,
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    CoachBadge(
                        text = ex.prescriptionText(),
                        color = palette.cyan,
                        bg = palette.bgTile
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Hide exercise guide" else "Show exercise guide",
                        tint = palette.textMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
                AnimatedVisibility(
                    visible = expanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Image(
                            painter = painterResource(id = guide.drawableRes),
                            contentDescription = "${ex.name} illustration",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(108.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF181C22))
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            CoachBadge(
                                text = guide.movementPattern,
                                color = palette.amber,
                                bg = palette.bgPill
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                guide.targetMuscles.forEach { muscle ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(palette.bentoEmeraldBg)
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = muscle,
                                            color = palette.emerald,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            Text(
                                text = guide.formCue,
                                color = palette.textPrimary,
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            )
                            if (cue.isNotBlank()) {
                                Text(
                                    text = cue,
                                    color = palette.textSecondary,
                                    fontSize = 10.sp,
                                    lineHeight = 14.sp
                                )
                            }
                        }
                    }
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
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = palette.emerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (pushedResult.scheduled)
                            "Scheduled · ${pushedResult.scheduledDate ?: "Today"}"
                        else
                            "Saved to Garmin library",
                        color = palette.emerald,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                CoachBadge(
                    text = "Sent to Watch",
                    color = palette.emerald,
                    bg = palette.bgTile
                )
            }
            pushedResult.garminUrl?.let { url ->
                OutlinedButton(
                    onClick = { onOpenGarminUrl(url) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, palette.cyan)
                ) {
                    Text(
                        text = "Open Garmin Connect App",
                        color = palette.cyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.width(6.dp))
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
                    color = palette.onAccentButton
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Sending...",
                    color = palette.onAccentButton,
                    fontWeight = FontWeight.Bold
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Watch,
                    contentDescription = null,
                    tint = palette.onAccentButton,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = buttonText,
                    color = palette.onAccentButton,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun WhyWorkoutToggle(
    expanded: Boolean,
    accent: Color,
    rationale: String,
    coachTip: String,
    onToggle: () -> Unit
) {
    val palette = LocalAppColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(palette.bgPill)
                .clickable { onToggle() }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Why this workout?",
                color = accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(15.dp)
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.aiBg)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (rationale.isNotBlank()) {
                    Text(
                        text = rationale,
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
                if (coachTip.isNotBlank()) {
                    Text(
                        text = "Tip: $coachTip",
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun WeeklyTargetDots(label: String, count: Int, color: Color) {
    val palette = LocalAppColors.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(count.coerceIn(0, 7)) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(color)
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

@Composable
private fun SuggestedExtraSportCard(
    workout: SuggestedExtraSportWorkout,
    status: ExtraSportStatus?
) {
    val palette = LocalAppColors.current
    var showWhy by remember(workout.title) { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = palette.bgTile),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = workout.sportLabel.ifBlank { workout.sport.replaceFirstChar { it.uppercase() } },
                        color = palette.emerald,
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
                status?.let {
                    CoachBadge(
                        text = "${it.sessions30d} in 30d",
                        color = palette.emerald,
                        bg = palette.bentoEmeraldBg
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CoachBadge(text = "${workout.durationMinutes} min", color = palette.cyan, bg = palette.bgPill)
                if (workout.intensity.isNotBlank()) {
                    CoachBadge(text = workout.intensity, color = palette.amber, bg = palette.bgPill)
                }
            }
            if (workout.rationale.isNotBlank() || workout.coachTip.isNotBlank()) {
                WhyWorkoutToggle(
                    expanded = showWhy,
                    accent = palette.emerald,
                    rationale = workout.rationale,
                    coachTip = workout.coachTip,
                    onToggle = { showWhy = !showWhy }
                )
            }
            if (workout.segments.isNotEmpty()) {
                HorizontalDivider(color = palette.trackBg)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    workout.segments.forEachIndexed { idx, seg ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.bgPill)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${idx + 1}",
                                color = palette.emerald,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.width(9.dp))
                            Text(
                                text = seg,
                                color = palette.textPrimary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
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
    var enabledSports by remember(currentProfile) { mutableStateOf(currentProfile.enabledSports.toSet()) }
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
                Text("Running goal", color = palette.textMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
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
                        Text("Weeks to race", color = palette.textMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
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
                Text("Strength program format", color = palette.textMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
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

            // 4b. Optional Extra Sports (30-Day AI Gate)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Optional extra sports", color = palette.textMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "AI Coach only recommends these if you logged them on Garmin in the last 30 days.",
                    color = palette.textMuted,
                    fontSize = 11.sp
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        "bike" to "Bike",
                        "hike" to "Hike",
                        "swim" to "Swim",
                        "kitesurfing" to "Kitesurfing"
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = key in enabledSports,
                            onClick = {
                                enabledSports = if (key in enabledSports) enabledSports - key else enabledSports + key
                            },
                            label = { Text(label) }
                        )
                    }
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
                            enabledSports = enabledSports.toList(),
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
                        color = palette.onAccentButton
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Saving & Generating Plan...", color = palette.onAccentButton, fontWeight = FontWeight.Bold)
                } else {
                    Text("Save Goal & Regenerate Plan", color = palette.onAccentButton, fontWeight = FontWeight.Bold)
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
