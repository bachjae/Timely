package com.example.domain.gamification

import com.example.data.local.DayWagerEntity
import com.example.data.local.TaskBlockEntity

/**
 * Staking seeds on clearing tomorrow.
 *
 * This is the one mechanic aimed squarely at what actually goes wrong with time-blocking:
 * over-planning. Nothing in the app currently stops someone laying out twelve hours of deep work
 * and then feeling like a failure at 9 PM. Putting a price on the promise makes the plan honest,
 * because the stake is taken when the wager is placed, not when it settles.
 *
 * Two rules make it a bet rather than a formality:
 *
 * - **Only on a day that has not started.** Betting on today let anyone finish their day, see
 *   that it went well, and only then stake on it -- a free double with the answer already known.
 *   A promise about tomorrow is the only kind worth pricing.
 * - **The block count is frozen at the moment of staking.** Otherwise the play is to bet on a
 *   heavy day and delete half of it before bed.
 */
object DayWager {

    /** Below this there is nothing to be honest about. */
    const val MIN_BLOCKS_TO_WAGER = 3

    val STAKE_OPTIONS = listOf(2, 5, 10)

    /** Won stakes come back doubled. */
    const val PAYOUT_MULTIPLIER = 2

    /** A day counts as cleared at this share of the blocks that were there when you staked. */
    const val WIN_THRESHOLD = 0.9f

    sealed interface PlaceResult {
        data class Placed(val wager: DayWagerEntity, val seedsRemaining: Int) : PlaceResult
        data class Refused(val reason: String) : PlaceResult
    }

    /**
     * Takes the stake and records the wager.
     *
     * Refuses rather than silently adjusting: a wager the user did not quite make is worse than no
     * wager, because they will not know what they are on the hook for.
     */
    fun place(
        dateString: String,
        stake: Int,
        seedsAvailable: Int,
        blocksOnDay: Int,
        existing: DayWagerEntity?,
        nowMillis: Long,
        todayDateString: String
    ): PlaceResult {
        if (existing != null) {
            return PlaceResult.Refused("You've already staked on that day.")
        }
        // The whole point. A bet placed on a day already underway is not a promise, it is a
        // report -- and one placed at 11pm on a day you have finished is free money.
        if (dateString <= todayDateString) {
            return PlaceResult.Refused(
                if (dateString == todayDateString) "Today's already started. Bet on tomorrow instead."
                else "That day is over."
            )
        }
        if (blocksOnDay < MIN_BLOCKS_TO_WAGER) {
            return PlaceResult.Refused(
                "Plan at least $MIN_BLOCKS_TO_WAGER blocks before betting on the day."
            )
        }
        if (stake !in STAKE_OPTIONS) {
            return PlaceResult.Refused("Pick one of the offered stakes.")
        }
        if (seedsAvailable < stake) {
            return PlaceResult.Refused("You've only got $seedsAvailable seed${if (seedsAvailable == 1) "" else "s"}.")
        }

        return PlaceResult.Placed(
            wager = DayWagerEntity(
                dateString = dateString,
                stakedSeeds = stake,
                blocksAtStake = blocksOnDay,
                placedAtMillis = nowMillis
            ),
            seedsRemaining = seedsAvailable - stake
        )
    }

    data class Settlement(
        val wager: DayWagerEntity,
        val seedsReturned: Int,
        val won: Boolean,
        val message: String
    )

    /**
     * Settles a staked day once it is over.
     *
     * Judged against the count frozen at staking time, so adding easy blocks afterwards does not
     * help and deleting hard ones does not either.
     */
    fun settle(wager: DayWagerEntity, dayTasks: List<TaskBlockEntity>): Settlement {
        // Auto-settled blocks are excluded deliberately. A day that has passed has its leftovers
        // marked done as a courtesy, and counting those made every wager a guaranteed win --
        // stake, wait for midnight, collect double, having planned nothing at all.
        val completed = dayTasks.count { !it.isBacklog && it.isCompleted && !it.wasAutoSettled }
        val target = wager.blocksAtStake
        val won = target > 0 && completed.toFloat() / target >= WIN_THRESHOLD

        return if (won) {
            val payout = wager.stakedSeeds * PAYOUT_MULTIPLIER
            Settlement(
                wager = wager.copy(isSettled = true, wasWon = true),
                seedsReturned = payout,
                won = true,
                message = "You called it — $completed of $target done. $payout seeds back. 🌻"
            )
        } else {
            Settlement(
                wager = wager.copy(isSettled = true, wasWon = false),
                seedsReturned = 0,
                won = false,
                message = "$completed of $target done, so the ${wager.stakedSeeds} seeds are gone. " +
                    "Plan a little lighter tomorrow."
            )
        }
    }
}
