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
    val streakFreezes: Int = 0,
    /**
     * The publisher's offset from UTC, in minutes, at the moment they published.
     *
     * Sent rather than assumed. Two people in one house both send the same number and nothing
     * changes; two people eleven hours apart are the pair this feature is actually for, and every
     * time shown to either of them has to be converted or it is a lie. Offsets are not always
     * whole hours, so this is minutes.
     */
    val utcOffsetMinutes: Int = 0,
    /** How much of this day the publisher agreed to show. */
    val sharingLevel: SharingLevel = SharingLevel.BUSY,
    /**
     * When the day is taken, in the publisher's own clock.
     *
     * Empty at [SharingLevel.COUNTS]. Labels are absent unless the publisher chose to show titles
     * or the block is one the two of them share.
     */
    val busy: List<BusySpan> = emptyList(),
    /**
     * When the publisher is not to be disturbed, in their own clock.
     *
     * Travels with the day rather than being asked for, because the phone that needs it is the
     * other one: a sender cannot know it is 3am where their partner is unless the partner's own
     * phone said so.
     */
    val quietHours: QuietHours = QuietHours(),
    /** Their local minute at which a focus session ends, or -1. Never what they are focusing on. */
    val focusUntilMinutes: Int = -1
) {
    /** What the other phone checks before it is allowed to interrupt this one. */
    val availability: PartnerAvailability
        get() = PartnerAvailability(quietHours, utcOffsetMinutes, focusUntilMinutes)

    val hasPlan: Boolean get() = totalCount > 0

    /** 0f..1f of the day's blocks finished. A day with nothing planned is not a finished day. */
    val completionFraction: Float
        get() = if (totalCount <= 0) 0f else completedCount.toFloat() / totalCount

    /**
     * Whether this day counts as kept, by the same rule a solo streak uses.
     *
     * Shared here rather than recomputed per feature so the joint streak, the shared goal and the
     * pet's growth cannot quietly disagree about what a good day was.
     */
    val isKept: Boolean
        get() = hasPlan && completionFraction >= com.example.domain.gamification.StreakEngine.KEPT_THRESHOLD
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
    val summary: String,
    /** Points the better day lifted the worse one by. 0 when nobody was carried. */
    val carryApplied: Int = 0,
    /** Who was carried, when someone was. Null when both stood on their own. */
    val carriedName: String? = null
) {
    val someoneWasCarried: Boolean get() = carryApplied > 0
}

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

    /**
     * A tap that says nothing except that you thought of them.
     *
     * Free, unlike the other two, and deliberately so. A nudge is about the plan and should cost
     * something; this is not about the plan at all. It is the message people actually send each
     * other most often, and charging for it would be charging for affection. The limit on it is
     * time, not seeds — see [Nudges].
     */
    data object Thinking : CompanionAction {
        const val COST_SEEDS = 0
    }

    /**
     * Offering to take something off their day.
     *
     * The one action that changes the other person's plan rather than their mood, so it is an
     * offer: it lands as something to accept or decline, never as a block that simply appeared.
     */
    data class HandOver(
        val title: String,
        val category: String,
        val durationMinutes: Int,
        val dateString: String,
        val note: String = ""
    ) : CompanionAction {
        companion object {
            const val COST_SEEDS = 0
        }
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
 * The central decision is how a good day and a bad one combine. Two obvious answers are both
 * wrong. The **average** lets one person quietly carry the other forever, which removes the
 * pressure that makes sharing worth doing and means a partner who has stopped using the app
 * entirely stops mattering. The **minimum** — what this used to do — is worse in the other
 * direction: it hands one person the power to ruin the other's day no matter what they did, which
 * is a punishment mechanic dressed up as a pet, and the thing people actually leave over.
 *
 * So: **carry, with limits.** A genuinely good day lifts a bad one, by part of the gap and no
 * more, and only while the person being lifted is having an unusual week rather than a permanent
 * one. Three days running is where it stops — long enough to cover illness, a deadline or a
 * flight, short enough that it cannot become the arrangement.
 *
 * Everything here is pure, so the behaviour is settled by tests rather than by whatever a
 * transport happens to deliver.
 */
object SharedCompanion {

    /** Beyond this, a partner's day is too old to describe them and is treated as unknown. */
    const val STALE_AFTER_MILLIS = 36L * 60 * 60 * 1000

    /** At or above this share of the day done, things are going fine and nobody needs pointing at. */
    const val HEALTHY_PROGRESS = 70

    /** How much of the gap between the two days a good one closes. Half: help, not a substitute. */
    const val CARRY_SHARE = 0.5

    /** The most a carry can ever be worth, however wide the gap. */
    const val CARRY_CEILING = 25

    /**
     * Days in a row one person may be carried before the carry runs out.
     *
     * The limit is the whole point. Without it "carry" is just an average with extra steps, and
     * the person doing the carrying eventually notices that their effort changes nothing.
     */
    const val CARRY_MAX_DAYS = 3

    /**
     * How much a good day lifts a bad one, given how long the lifting has been going on.
     *
     * Returns 0 when nobody is having a good enough day to spare anything — you cannot carry
     * someone while you are also on the floor — and shrinks to 0 as [carriedDaysRunning]
     * approaches [CARRY_MAX_DAYS].
     */
    fun carryPoints(worse: Int, better: Int, carriedDaysRunning: Int): Int {
        if (better < HEALTHY_PROGRESS) return 0
        val gap = better - worse
        if (gap <= 0) return 0
        val allowance = (CARRY_MAX_DAYS - carriedDaysRunning).coerceIn(0, CARRY_MAX_DAYS)
        if (allowance == 0) return 0
        val full = minOf((gap * CARRY_SHARE).toInt(), CARRY_CEILING)
        return full * allowance / CARRY_MAX_DAYS
    }

    /**
     * The running count to store for tomorrow.
     *
     * Counts consecutive days on which a carry actually happened, and resets the moment it does
     * not — one good day of their own and the allowance is whole again, which is the difference
     * between a limit and a punishment.
     */
    fun nextCarriedDays(previous: Int, state: SharedState): Int =
        if (state.someoneWasCarried) previous + 1 else 0

    /**
     * @param carriedDaysRunning how many days in a row a carry has already been applied. Stored by
     *   the caller between days; 0 on the first day, or after any day nobody needed lifting.
     */
    fun evaluate(
        mine: DaySummary,
        partner: DaySummary?,
        nowMillis: Long,
        carriedDaysRunning: Int = 0
    ): SharedState {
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

        // Carried, within limits. See the class comment for why neither the average nor the
        // minimum is the right answer here.
        val worse = minOf(mine.progressPercent, partner.progressPercent)
        val better = maxOf(mine.progressPercent, partner.progressPercent)
        val carry = carryPoints(worse, better, carriedDaysRunning)
        val jointProgress = (worse + carry).coerceAtMost(better)
        val carriedName = when {
            carry <= 0 -> null
            mine.progressPercent <= partner.progressPercent -> mine.displayName
            else -> partner.displayName
        }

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
            summary = describe(mine, partner, struggling, carry, carriedName, carriedDaysRunning),
            carryApplied = carry,
            carriedName = carriedName
        )
    }

    private fun soloMood(mine: DaySummary): HamsterMood = when {
        mine.overdueCount > 0 -> HamsterMood.ANGRY_OVERDUE
        !mine.hasPlan -> HamsterMood.RESTING
        mine.progressPercent >= 70 -> HamsterMood.FLOW_HAPPY
        else -> HamsterMood.WORKING
    }

    private fun describe(
        mine: DaySummary,
        partner: DaySummary,
        struggling: DaySummary?,
        carry: Int,
        carriedName: String?,
        carriedDaysRunning: Int
    ): String {
        // The carry is said out loud, in both directions. Being covered for is the moment the
        // feature earns its keep, and covering for someone is worth being told you did.
        if (carry > 0 && carriedName != null) {
            val carrier = if (carriedName == mine.displayName) partner.displayName else "You"
            val carried = if (carriedName == mine.displayName) "you" else carriedName
            val verb = if (carrier == "You") "You're" else "$carrier is"
            val daysLeft = CARRY_MAX_DAYS - carriedDaysRunning - 1
            val tail = when {
                daysLeft <= 0 -> " That's the last day he'll cover for."
                daysLeft == 1 -> " One more day of that."
                else -> ""
            }
            return "$verb carrying $carried today.$tail"
        }
        return describeProgress(mine, partner, struggling)
    }

    private fun describeProgress(mine: DaySummary, partner: DaySummary, struggling: DaySummary?): String = when {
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
