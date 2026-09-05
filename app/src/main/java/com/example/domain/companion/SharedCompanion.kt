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
    val harmonyScore: Int,
    val updatedAtMillis: Long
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
    val jointHarmony: Int,
    val needsAttentionFrom: String?,
    val summary: String
)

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

    /** At or above this, a day is going fine and nobody needs pointing at. */
    const val HEALTHY_HARMONY = 70

    fun evaluate(mine: DaySummary, partner: DaySummary?, nowMillis: Long): SharedState {
        if (partner == null) {
            return SharedState(
                mood = soloMood(mine),
                jointHarmony = mine.harmonyScore,
                needsAttentionFrom = null,
                summary = "Just you two for now."
            )
        }

        if (nowMillis - partner.updatedAtMillis > STALE_AFTER_MILLIS) {
            return SharedState(
                mood = HamsterMood.RESTING,
                jointHarmony = mine.harmonyScore,
                needsAttentionFrom = partner.displayName,
                summary = "${partner.displayName} hasn't checked in for a while."
            )
        }

        // The lower of the two scores, not the average: one person cannot carry the pair.
        val jointHarmony = minOf(mine.harmonyScore, partner.harmonyScore)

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
        val worseOff = if (partner.harmonyScore < mine.harmonyScore) partner else mine
        val struggling = strugglingByOverdue
            ?: worseOff.takeIf {
                it.harmonyScore < HEALTHY_HARMONY && it.harmonyScore != maxOf(mine.harmonyScore, partner.harmonyScore)
            }

        val mood = when {
            mine.overdueCount > 0 || partner.overdueCount > 0 -> HamsterMood.ANGRY_OVERDUE
            !mine.hasPlan && !partner.hasPlan -> HamsterMood.RESTING
            jointHarmony >= 70 -> HamsterMood.FLOW_HAPPY
            jointHarmony >= 40 -> HamsterMood.WORKING
            else -> HamsterMood.ANXIOUS_OVERLAP
        }

        return SharedState(
            mood = mood,
            jointHarmony = jointHarmony,
            needsAttentionFrom = struggling?.displayName,
            summary = describe(mine, partner, struggling)
        )
    }

    private fun soloMood(mine: DaySummary): HamsterMood = when {
        mine.overdueCount > 0 -> HamsterMood.ANGRY_OVERDUE
        !mine.hasPlan -> HamsterMood.RESTING
        mine.harmonyScore >= 70 -> HamsterMood.FLOW_HAPPY
        else -> HamsterMood.WORKING
    }

    private fun describe(mine: DaySummary, partner: DaySummary, struggling: DaySummary?): String = when {
        struggling == null && mine.completionFraction >= 1f ->
            "You've both cleared the day. Timmy is thrilled."
        struggling == null ->
            "You're both moving at the same pace."
        struggling.overdueCount > 0 ->
            "${struggling.displayName} has ${struggling.overdueCount} block${plural(struggling.overdueCount)} overdue."
        struggling.displayName == partner.displayName ->
            "${partner.displayName} is behind — ${partner.completedCount} of ${partner.totalCount} done."
        else ->
            "You're the one holding Timmy back today — ${mine.completedCount} of ${mine.totalCount} done."
    }

    private fun plural(count: Int) = if (count == 1) "" else "s"
}
