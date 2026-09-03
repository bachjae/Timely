package com.example.domain.gamification

/**
 * Timmy's live emotional state, recomputed from the real calendar + profile state
 * every time the UI collects it (see [GamificationEngine.evaluateMood]).
 */
enum class HamsterMood(val displayName: String) {
    HUNGRY("Hungry"),
    ANGRY_OVERDUE("Pouting"),
    ANXIOUS_OVERLAP("Anxious"),
    FLOW_HAPPY("Flow · Happy"),
    WORKING("Working"),
    RESTING("Resting")
}

/** A single dialogue line Timmy can say for a given mood -- rotated by a stable per-day seed. */
fun HamsterMood.dialogueFor(context: MoodContext): String = when (this) {
    HamsterMood.HUNGRY -> "My tummy is rumbling... we knocked out ${context.completedCount} block${if (context.completedCount == 1) "" else "s"} today, can your butler get a sunflower seed?"
    HamsterMood.ANGRY_OVERDUE -> {
        val title = context.overdueTaskTitle ?: "that block"
        "$title is ${humanizeMinutes(context.overdueMinutes)} overdue! Are we doing it, or should I reshuffle the rest of the day?"
    }
    HamsterMood.ANXIOUS_OVERLAP -> "Did we sprout wings? A couple of blocks are overlapping with zero travel room. Tap Auto-Schedule before we crash."
    HamsterMood.FLOW_HAPPY -> if (context.totalCount == 0) {
        "All clear! Add a block or tap Auto-Schedule and I'll get the runway ready."
    } else {
        "Schedule's purring like a kitten — ${context.completedCount}/${context.totalCount} blocks done. Everything has its place!"
    }
    HamsterMood.WORKING -> "Locked in on ${context.activeTaskTitle ?: "this block"}. I'm deflecting distractions."
    HamsterMood.RESTING -> "Runway closed for the night. Great work today. Let's bank rest so we're sharp tomorrow."
}

/** "45m", "2h", "11h 11m" -- a raw minute count past an hour or so stops reading as a duration. */
internal fun humanizeMinutes(minutes: Int): String {
    if (minutes < 60) return "${minutes}m"
    val hours = minutes / 60
    val remainder = minutes % 60
    return if (remainder == 0) "${hours}h" else "${hours}h ${remainder}m"
}

data class MoodContext(
    val completedCount: Int = 0,
    val totalCount: Int = 0,
    val overdueTaskTitle: String? = null,
    val overdueMinutes: Int = 0,
    val activeTaskTitle: String? = null
)
