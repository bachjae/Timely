package com.example.domain.companion

import com.example.domain.gamification.HamsterMood

/**
 * One person's day, reduced to what the other person's copy of Timmy needs to know.
 *
 * Deliberately small. Sharing a pet should not mean sharing a calendar: a partner learns that you
 * have three of five blocks done and nothing overdue, not what any of them are. Whatever transport
 * eventually carries this, it carries only these fields.
 */
data class DaySummary(
    val displayName: String,
    val dateString: String,
    val completedCount: Int,
    val totalCount: Int,
    val overdueCount: Int,
    /** Share of the day's blocks finished, 0-100. Was a weighted score; a count travels better. */
    val progressPercent: Int,
    val updatedAtMillis: Long,
    /** So a partner can see a run worth protecting, and offer to protect it. */
    val streakDays: Int = 0,
    val streakFreezes: Int = 0
) {
    val hasPlan: Boolean get() = totalCount > 0

    /** 0f..1f of the day's blocks finished. A day with nothing planned is not a finished day. */
    val completionFraction: Float
        get() = if (totalCount <= 0) 0f else completedCount.toFloat() / totalCount
}

/**
 * How a shared Timmy is doing, and why.
 *
 * [needsAttentionFrom] names whichever person is holding the pair back, which is the whole point
 * of the feature: it is much harder to abandon a plan when someone else's companion is visibly
 * unhappy about it.
 */
data class SharedState(
    val mood: HamsterMood,
    val jointProgress: Int,
    val needsAttentionFrom: String?,
    val summary: String
)

/**
 * Something one person does *to* the other's companion.
 *
 * A shared number is not a co-op game. What makes two people keep at it is being able to affect
 * each other: a poke when someone is drifting, and the ability to spend your own seeds covering
 * their bad day. Both cost the sender something, which is what stops a nudge becoming spam and
 * makes a rescue mean anything.
 */
sealed interface CompanionAction {

    /** A poke. Costs a seed so it cannot be sent forty times. */
    data class Nudge(val message: String) : CompanionAction {
        companion object {
            const val COST_SEEDS = 1

            /** Suggestions, so nobody has to compose a guilt-trip from scratch. */
            val SUGGESTIONS = listOf(
                "Still with me?",
                "One block. That's all.",
                "He's looking at me. Do something.",
                "Come on, we were doing so well.",
                "Your move.",
                "I'll wait. He won't."
            )
        }
    }

    /** Spending your own seeds to hand your partner a streak freeze. */
    data object Rescue : CompanionAction {
        const val COST_SEEDS = 12
    }
}

/**
 * A week both people have to pull on, for a prize neither can get alone.
 *
 * The cosmetic reward is deliberate: a shared score is abstract, but a hat you can only have
 * because someone else also turned up is a thing you look at.
 */
data class SharedGoal(
    val id: String,
    val title: String,
    val detail: String,
    /** Days each person must keep, inside one week. */
    val daysEachRequired: Int,
    val goldenSeedsEach: Int
) {
    companion object {
        val WEEKLY = SharedGoal(
            id = "shared_week",
            title = "Both of you, five days",
            detail = "Five kept days each inside a week, and you both take the prize.",
            daysEachRequired = 5,
            goldenSeedsEach = 3
        )
    }
}

/** How far along a shared goal the pair are. */
data class SharedGoalProgress(
    val goal: SharedGoal,
    val myDays: Int,
    val partnerDays: Int
) {
    val isComplete: Boolean
        get() = myDays >= goal.daysEachRequired && partnerDays >= goal.daysEachRequired

    /** Who still has ground to make up, for a line that says something useful. */
    fun describe(partnerName: String): String = when {
        isComplete -> "Done. You both earned it."
        myDays < goal.daysEachRequired && partnerDays < goal.daysEachRequired ->
            "You $myDays/${goal.daysEachRequired}, $partnerName $partnerDays/${goal.daysEachRequired}."
        myDays < goal.daysEachRequired ->
            "$partnerName has done their part. You're $myDays/${goal.daysEachRequired}."
        else ->
            "You've done your part. $partnerName is $partnerDays/${goal.daysEachRequired}."
    }
}

/**
 * The rules for a Timmy two people look after together.
 *
 * The central decision: a shared companion is only as happy as the person having the worse day.
 * Averaging would let one person carry the other, which removes exactly the pressure that makes
 * sharing worth doing — and would also mean a partner who has stopped using the app entirely
 * quietly stops mattering.
 *
 * Everything here is pure, so the behaviour is settled by tests rather than by whatever a
 * transport happens to deliver.
 */
object SharedCompanion {

    /** Beyond this, a partner's day is too old to describe them and is treated as unknown. */
    const val STALE_AFTER_MILLIS = 36L * 60 * 60 * 1000

    /** At or above this share of the day done, things are going fine and nobody needs pointing at. */
    const val HEALTHY_PROGRESS = 70

    fun evaluate(mine: DaySummary, partner: DaySummary?, nowMillis: Long): SharedState {
        if (partner == null) {
            return SharedState(
                mood = soloMood(mine),
                jointProgress = mine.progressPercent,
                needsAttentionFrom = null,
                summary = "Just you two for now."
            )
        }

        if (nowMillis - partner.updatedAtMillis > STALE_AFTER_MILLIS) {
            return SharedState(
                mood = HamsterMood.RESTING,
                jointProgress = mine.progressPercent,
                needsAttentionFrom = partner.displayName,
                summary = "${partner.displayName} hasn't checked in for a while."
            )
        }

        // The lower of the two scores, not the average: one person cannot carry the pair.
        val jointProgress = minOf(mine.progressPercent, partner.progressPercent)

        // Who, if anyone, is holding the pair back.
        //
        // Naming whoever merely scored lower would single someone out on two perfectly good days
        // that happened to differ by a few points -- which turns a companion into a scoreboard.
        // Someone is only "struggling" when there is something genuinely to fix: a block overdue,
        // or a day that has actually gone wrong.
        val strugglingByOverdue = when {
            partner.overdueCount > mine.overdueCount -> partner
            mine.overdueCount > partner.overdueCount -> mine
            else -> null
        }
        val worseOff = if (partner.progressPercent < mine.progressPercent) partner else mine
        val struggling = strugglingByOverdue
            ?: worseOff.takeIf {
                it.progressPercent < HEALTHY_PROGRESS && it.progressPercent != maxOf(mine.progressPercent, partner.progressPercent)
            }

        val mood = when {
            mine.overdueCount > 0 || partner.overdueCount > 0 -> HamsterMood.ANGRY_OVERDUE
            !mine.hasPlan && !partner.hasPlan -> HamsterMood.RESTING
            jointProgress >= 70 -> HamsterMood.FLOW_HAPPY
            jointProgress >= 40 -> HamsterMood.WORKING
            else -> HamsterMood.ANXIOUS_OVERLAP
        }

        return SharedState(
            mood = mood,
            jointProgress = jointProgress,
            needsAttentionFrom = struggling?.displayName,
            summary = describe(mine, partner, struggling)
        )
    }

    private fun soloMood(mine: DaySummary): HamsterMood = when {
        mine.overdueCount > 0 -> HamsterMood.ANGRY_OVERDUE
        !mine.hasPlan -> HamsterMood.RESTING
        mine.progressPercent >= 70 -> HamsterMood.FLOW_HAPPY
        else -> HamsterMood.WORKING
    }

    private fun describe(mine: DaySummary, partner: DaySummary, struggling: DaySummary?): String = when {
        struggling == null && mine.completionFraction >= 1f ->
            "You've both cleared the day. He's thrilled."
        struggling == null ->
            "You're both moving at the same pace."
        struggling.overdueCount > 0 ->
            "${struggling.displayName} has ${struggling.overdueCount} block${plural(struggling.overdueCount)} overdue."
        struggling.displayName == partner.displayName ->
            "${partner.displayName} is behind — ${partner.completedCount} of ${partner.totalCount} done."
        else ->
            "You're the one holding him back today — ${mine.completedCount} of ${mine.totalCount} done."
    }

    private fun plural(count: Int) = if (count == 1) "" else "s"

    /**
     * Whether a partner's streak is worth rescuing right now.
     *
     * Only when they have a run going, nothing banked to save it, and a day that is currently
     * going badly. Offering a rescue to someone who is fine is noise, and offering one they
     * cannot use is worse.
     */
    fun canRescue(partner: DaySummary?, mySeeds: Int): Boolean {
        if (partner == null) return false
        if (mySeeds < CompanionAction.Rescue.COST_SEEDS) return false
        if (partner.streakDays < 2) return false
        if (partner.streakFreezes > 0) return false
        return partner.overdueCount > 0 || (partner.hasPlan && partner.completionFraction < 0.5f)
    }
}
