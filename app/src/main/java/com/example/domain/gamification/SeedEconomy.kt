package com.example.domain.gamification

/**
 * The names of the things a seed can be earned for.
 *
 * Seeds were previously granted by the *action*: `awardSeeds(1)` on the click handler. Two ways
 * out of that were trivially exploitable -- Auto-Schedule paid every press, and a task ticked and
 * unticked paid on every tick -- and no amount of UI guarding fixes it, because the flaw is that
 * the grant had no memory.
 *
 * So a grant is keyed on the *event in the user's life* that earned it. "Task 42 was completed"
 * happens once no matter how many times the checkbox moves; "the 4th of September was
 * auto-scheduled" happens once however many times the button is pressed. The ledger stores the
 * key, and re-earning is impossible because the second insert is a no-op.
 *
 * Keys must stay stable across releases: changing one re-opens every earning it names.
 */
object SeedEconomy {

    /** Finishing a block. Reversible: unticking it forgets the key, so genuinely redoing it pays. */
    fun taskCompleted(taskId: Long): String = "task_complete:$taskId"

    /** Auto-scheduling a day. Once per date, however many times the button is pressed. */
    fun dayAutoScheduled(dateString: String): String = "auto_schedule:$dateString"

    /** The morning kickoff ritual, once per day. */
    fun morningKickoff(dateString: String): String = "morning_kickoff:$dateString"

    /** The evening wrap-up, once per day. */
    fun eveningWrapup(dateString: String): String = "evening_wrapup:$dateString"

    /** Clearing all three Daily Contract objectives, once per day. */
    fun contractCleared(dateString: String): String = "contract:$dateString"

    /**
     * Moving a block to another day rather than letting it rot. Keyed by block *and* destination:
     * pushing the same task to tomorrow, then the day after, is two decisions and pays twice;
     * pushing it to the same day twice is one.
     */
    fun taskRescheduled(taskId: Long, toDateString: String): String = "reschedule:$taskId:$toDateString"

    /** Logging real focus minutes against a block, once per block. */
    fun focusLogged(taskId: Long): String = "focus:$taskId"

    /** Finishing first-run setup. */
    const val ONBOARDING = "onboarding"

    /** What each kind of earning is worth. */
    object Payout {
        const val TASK_COMPLETED = 1
        const val DAY_AUTO_SCHEDULED = 1
        const val RITUAL = 1
        const val CONTRACT_CLEARED = 3
        const val RESCHEDULED = 1
        const val FOCUS_LOGGED = 1
        const val ONBOARDING = 5
    }
}
