package com.example.domain.gamification

import kotlin.math.absoluteValue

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

/**
 * What Timmy says, given his mood and what is actually on the day.
 *
 * There used to be exactly one line per mood, so after a couple of days he was repeating himself
 * every time the screen was opened — which reads less like a companion and more like a label. Each
 * mood now draws from a pool.
 *
 * The rotation is seeded by the *content* of the situation rather than by a random source, so the
 * line is stable while nothing changes: it does not flicker between phrases on every recomposition,
 * but it does move on as the day does. `%s` placeholders are filled from real state — he never
 * refers to a block that is not there.
 *
 * @param name what the user chose to call him. Lines address the user, so his own name rarely
 *   appears, but it is threaded through for the few that need it.
 */
fun HamsterMood.dialogueFor(context: MoodContext, name: String = "Timmy"): String {
    val pool = linesFor(context, name)
    if (pool.isEmpty()) return ""
    // Seeded on the facts, not the clock: same situation, same line.
    //
    // Mixed rather than summed. A weighted sum of co-varying inputs collides badly: completed and
    // total both climb together and a task title's hash climbs with them, so the weights added up
    // to a multiple of the pool size and every ordinary day picked the same line. Each field is
    // folded in with a multiply-and-shift so neighbouring situations land far apart.
    var mixed = ordinal.toLong() + 1
    mixed = mix(mixed, context.completedCount.toLong())
    mixed = mix(mixed, context.totalCount.toLong())
    mixed = mix(mixed, (context.overdueTaskTitle?.hashCode() ?: 0).toLong())
    mixed = mix(mixed, (context.activeTaskTitle?.hashCode() ?: 0).toLong())
    return pool[((mixed % pool.size) + pool.size).toInt() % pool.size]
}

/** One round of a splitmix-style fold, so co-varying inputs stop landing on the same index. */
private fun mix(accumulator: Long, value: Long): Long {
    var h = accumulator * 6_364_136_223_846_793_005L + value * 1_442_695_040_888_963_407L
    h = h xor (h ushr 33)
    h *= -49_064_778_989_728_563L
    return h xor (h ushr 29)
}

private fun HamsterMood.linesFor(context: MoodContext, name: String): List<String> {
    val done = context.completedCount
    val total = context.totalCount
    val blocks = if (done == 1) "block" else "blocks"

    return when (this) {
        HamsterMood.HUNGRY -> listOf(
            "My tummy is rumbling. We did $done $blocks today — spare a seed?",
            "I've been very good and I am very hungry. Those are related.",
            "A seed would go down nicely about now.",
            "Working hard is hungry work. Mostly for me.",
            "I'm not saying I've earned a seed. I'm saying it out loud, near you.",
            "Peckish. Just putting that out there.",
            "$done $blocks down and one empty dish. Do the maths."
        )

        HamsterMood.ANGRY_OVERDUE -> {
            val title = context.overdueTaskTitle ?: "that block"
            val late = humanizeMinutes(context.overdueMinutes)
            listOf(
                "$title is $late overdue. Doing it, or shall I move it?",
                "We're $late past $title. I'm not cross. I'm just looking at you.",
                "$title has been waiting $late. It's very patient. I'm less so.",
                "Still $title. Still waiting. $late now.",
                "I'd have moved $title by now, but it's your day, not mine.",
                "$late late on $title — want me to reshuffle what's left?",
                "$title didn't happen. That's allowed. Leaving it there isn't."
            )
        }

        HamsterMood.ANXIOUS_OVERLAP -> listOf(
            "Two blocks are in the same place at the same time. We can't be in both.",
            "Something's overlapping and there's no travel room. Auto-Schedule fixes it.",
            "Did we sprout wings? Because this schedule assumes we did.",
            "There's a clash in here. I'd rather sort it now than at 3 PM.",
            "The day's double-booked. One tap and I'll spread it out.",
            "This plan needs us in two places. Shall I fix it?"
        )

        HamsterMood.FLOW_HAPPY -> if (total == 0) listOf(
            "Nothing planned yet. Add a block, or let me lay the day out.",
            "Clean slate. What are we doing?",
            "Empty runway. Tell me where we're going.",
            "No plan yet — that's either freedom or a problem. Your call.",
            "I'm ready when you are."
        ) else listOf(
            "$done of $total done. The day's holding together nicely.",
            "Everything's where it should be. $done of $total.",
            "This is going well. $done down, ${total - done} to go.",
            "$done of $total, and nothing's slipping. Good day.",
            "Schedule's purring. Keep going.",
            "You're ahead of where I expected. $done of $total.",
            "Nothing overdue, nothing clashing. I've got very little to complain about."
        )

        HamsterMood.WORKING -> {
            val active = context.activeTaskTitle ?: "this block"
            listOf(
                "On $active. I'll keep the rest of the day quiet.",
                "$active, right now. Nothing else needs you yet.",
                "Head down on $active. I'm watching the clock.",
                "We're in $active. I'll say something when it's time to move.",
                "$active is happening. That's the whole job at the moment.",
                "Deflecting everything that isn't $active."
            )
        }

        HamsterMood.RESTING -> listOf(
            "Runway's closed. Good work today.",
            "That's the day. Rest counts too — it's half of tomorrow.",
            "Done. Let's bank some sleep and be sharp in the morning.",
            "Evening. Nothing more needs doing tonight.",
            "$done $blocks today. Enough. Put the phone down.",
            "I'm turning in. You should too.",
            "Tomorrow's problem is tomorrow's. Night."
        )
    }
}

/**
 * Something to read on a quiet screen.
 *
 * Deliberately plain rather than the usual motivational-poster register — the app is a planner
 * used by someone who is probably tired, and a wall of exclamation marks reads as nagging. Kept
 * short enough to sit on one line of a widget.
 */
object Encouragement {

    val LINES: List<String> = listOf(
        "A plan you can actually keep beats a perfect one you can't.",
        "Start the block. The motivation shows up afterwards.",
        "Half an hour of the real thing beats a day of thinking about it.",
        "You can do a lot in twenty minutes.",
        "The hardest part is usually the first two minutes.",
        "Done is a state, not a feeling.",
        "Rest is part of the work, not a break from it.",
        "Nobody clears every day. The point is the next one.",
        "Small and finished beats big and abandoned.",
        "You don't have to feel like it. You just have to start it.",
        "A missed block isn't a missed day.",
        "Protect the mornings. They don't come back.",
        "If it keeps slipping, it's probably too big. Cut it in half.",
        "The schedule serves you, not the other way round.",
        "Slow progress is still the direction you wanted.",
        "One thing at a time is not a limitation, it's the method.",
        "Being busy and being useful aren't the same thing.",
        "Leave room for the day to go wrong. It will.",
        "You've done harder things than this block.",
        "Finish the thing you keep walking past.",
        "Momentum is easier to keep than to find.",
        "Plan the day you'll actually have, not the one you'd like.",
        "An honest ninety minutes is a good day's work.",
        "Tired is a reason to do less, not a reason to do nothing.",
        "The list will still be there. Pick one item off it.",
        "Good enough, today, is genuinely good enough.",
        "You're allowed to change the plan. That's what it's for.",
        "Consistency is just a lot of ordinary days in a row.",
        "It doesn't have to be a good day to be a useful one.",
        "Put the hard thing first. It only gets heavier."
    )

    /**
     * One line for a given day. Stable within the day, different the next — so it reads as today's
     * thought rather than a slot machine.
     */
    fun forDate(dateString: String): String =
        LINES[(dateString.hashCode().absoluteValue) % LINES.size]
}

/** "45m", "2h", "11h 11m" -- a raw minute count past an hour or so stops reading as a duration. */
internal fun humanizeMinutes(minutes: Int): String {
    if (minutes < 60) return "${minutes}m"
    val hours = minutes / 60
    val remainder = minutes % 60
    return if (remainder == 0) "${hours}h" else "${hours}h ${remainder}m"
}

/** What Timmy knows about the day when he speaks. */
data class MoodContext(
    val completedCount: Int = 0,
    val totalCount: Int = 0,
    val overdueTaskTitle: String? = null,
    val overdueMinutes: Int = 0,
    val activeTaskTitle: String? = null
)
