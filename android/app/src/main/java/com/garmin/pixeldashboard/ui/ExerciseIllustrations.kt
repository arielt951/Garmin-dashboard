package com.garmin.pixeldashboard.ui

import androidx.annotation.DrawableRes
import com.garmin.pixeldashboard.R

data class ExerciseVisualGuide(
    @DrawableRes val drawableRes: Int,
    val movementPattern: String,
    val targetMuscles: List<String>,
    val formCue: String
)

object ExerciseIllustrations {

    fun resolve(name: String, garminQuery: String = ""): ExerciseVisualGuide {
        val hay = "$name $garminQuery".lowercase()
        return when {
            hay.containsAny("squat", "goblet", "thruster", "wall ball", "leg press") &&
                !hay.containsAny("split squat", "bulgarian") -> ExerciseVisualGuide(
                drawableRes = R.drawable.ex_squat,
                movementPattern = "Lower Push",
                targetMuscles = listOf("Quads", "Glutes", "Core"),
                formCue = "Brace core, drive knees out over toes, reach full depth."
            )

            hay.containsAny("deadlift", "rdl", "romanian", "good morning", "hinge") -> ExerciseVisualGuide(
                drawableRes = R.drawable.ex_deadlift,
                movementPattern = "Hip Hinge",
                targetMuscles = listOf("Hamstrings", "Glutes", "Back"),
                formCue = "Hinge hips back with neutral spine and keep the weight close."
            )

            hay.containsAny("lunge", "split squat", "bulgarian", "step-up", "step up", "pistol") -> ExerciseVisualGuide(
                drawableRes = R.drawable.ex_lunge,
                movementPattern = "Single-Leg",
                targetMuscles = listOf("Quads", "Glutes", "Stability"),
                formCue = "Keep torso tall and drive through the front midfoot."
            )

            hay.containsAny("bench", "chest press", "floor press", "fly", "incline press") -> ExerciseVisualGuide(
                drawableRes = R.drawable.ex_bench_press,
                movementPattern = "Horizontal Push",
                targetMuscles = listOf("Chest", "Triceps", "Shoulders"),
                formCue = "Retract shoulder blades, lower with control, press smoothly."
            )

            hay.containsAny("overhead", "shoulder press", "strict press", "push press", "arnold", "military", "landmine press") -> ExerciseVisualGuide(
                drawableRes = R.drawable.ex_overhead_press,
                movementPattern = "Vertical Push",
                targetMuscles = listOf("Shoulders", "Triceps", "Core"),
                formCue = "Squeeze glutes and ribs down; press straight overhead."
            )

            hay.containsAny("push-up", "push up", "pushup", "dip") -> ExerciseVisualGuide(
                drawableRes = R.drawable.ex_pushup_dip,
                movementPattern = "Bodyweight Push",
                targetMuscles = listOf("Chest", "Triceps", "Core"),
                formCue = "Maintain a straight line from head to heels through full range."
            )

            hay.containsAny("pull-up", "pull up", "pullup", "chin-up", "chin up", "pulldown", "lat") -> ExerciseVisualGuide(
                drawableRes = R.drawable.ex_pullup,
                movementPattern = "Vertical Pull",
                targetMuscles = listOf("Lats", "Upper Back", "Biceps"),
                formCue = "Initiate by pulling shoulder blades down and chest toward the bar."
            )

            hay.containsAny("row", "face pull", "band pull", "inverted", "shrug") -> ExerciseVisualGuide(
                drawableRes = R.drawable.ex_row,
                movementPattern = "Horizontal Pull",
                targetMuscles = listOf("Upper Back", "Lats", "Rear Delts"),
                formCue = "Squeeze shoulder blades together at the top without swinging."
            )

            hay.containsAny("curl", "bicep", "tricep", "lateral raise", "front raise", "skull", "extension") -> ExerciseVisualGuide(
                drawableRes = R.drawable.ex_arms_shoulders,
                movementPattern = "Arm & Shoulder",
                targetMuscles = listOf("Arms", "Shoulders"),
                formCue = "Keep elbows steady and control the lowering phase."
            )

            hay.containsAny("plank", "dead bug", "hollow", "leg raise", "knee raise", "crunch", "twist", "pallof", "ab", "core", "sit-up") -> ExerciseVisualGuide(
                drawableRes = R.drawable.ex_plank_core,
                movementPattern = "Core Stability",
                targetMuscles = listOf("Abs", "Obliques", "Core"),
                formCue = "Brace gently as if preparing for impact; avoid lower-back arch."
            )

            hay.containsAny("swing", "hip thrust", "glute bridge", "bridge", "clean", "snatch", "kettlebell") -> ExerciseVisualGuide(
                drawableRes = R.drawable.ex_kettlebell_hip,
                movementPattern = "Posterior Power",
                targetMuscles = listOf("Glutes", "Hamstrings", "Hips"),
                formCue = "Snap hips forward powerfully instead of lifting with your arms."
            )

            hay.containsAny("carry", "farmer", "sled", "box jump", "jump", "plyo", "burpee", "calf", "run", "erg") -> ExerciseVisualGuide(
                drawableRes = R.drawable.ex_carry_plyo,
                movementPattern = "Carry & Power",
                targetMuscles = listOf("Full Body", "Legs", "Grip"),
                formCue = "Stay tall, breathe steadily, and move with crisp athletic posture."
            )

            else -> ExerciseVisualGuide(
                drawableRes = R.drawable.ex_squat,
                movementPattern = "Strength Movement",
                targetMuscles = listOf("Full Body"),
                formCue = "Move with controlled tempo and stable posture."
            )
        }
    }

    private fun String.containsAny(vararg needles: String): Boolean =
        needles.any { this.contains(it) }
}
