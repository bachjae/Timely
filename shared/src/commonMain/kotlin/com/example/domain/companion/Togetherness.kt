package com.example.domain.companion

/**
 * A streak that belongs to the pair rather than to either person.
 *
 * Two solo streaks side by side are a scoreboard, and a scoreboard between two people who like
 * each other is a bad idea: it makes the other person's good day slightly annoying. One number
 * both people own turns the same data into the opposite feeling — their good day is your good day,
 * and the only way to lose it is together.
 *
 * The freeze is shared too, and there is exactly one. Either person can spend it, on either
 * person's bad day, which makes it a small act of generosity rather than an insurance policy.
 */
object SharedStreak {

    /** Freezes a pair may hold at once. One, so spending it is a decision. */
    const val MAX_FREEZES = 1

    /** Seeds a shared freeze costs, from the jar rather than from a person. */
    const val FREEZE_COST_SEEDS = 20

    data class State(
        val days: Int = 0,
        val freezes: Int = 0,
        val lastCountedDate: String = ""
    )

    enum class Outcome {
        /** Both kept the day; the streak grew. */
        EXTENDED,

        /** Neither had a plan. Rest days are not failures. */
        RESTED,

        /** One of them missed, and the shared freeze covered it. */
        FROZEN,

        /** Someone missed with nothing to spend. The streak is over. */
        BROKEN,

        /** This date was already counted. */
        ALREADY_COUNTED,

        /** One of them has not published this day yet, so there is nothing to judge. */
        WAITING
    }

    data class Result(val state: State, val outcome: Outcome)

    /**
     * Rolls one day into the shared streak.
     *
     * Deliberately refuses to guess. A day where the partner has published nothing is [WAITING],
     * not a miss: breaking a joint streak because someone's phone was in a tunnel is exactly the
     * unfairness that makes people stop trusting a shared number.
     */
    fun closeDay(state: State, dateString: String, mine: DaySummary, partner: DaySummary?): Result {
        if (state.lastCountedDate == dateString) return Result(state, Outcome.ALREADY_COUNTED)
        if (partner == null || partner.dateString != dateString) return Result(state, Outcome.WAITING)

        val counted = state.copy(lastCountedDate = dateString)

        if (!mine.hasPlan && !partner.hasPlan) return Result(counted, Outcome.RESTED)

        val bothKept = (!mine.hasPlan || mine.isKept) && (!partner.hasPlan || partner.isKept)
        if (bothKept) return Result(counted.copy(days = state.days + 1), Outcome.EXTENDED)

        if (state.freezes > 0) {
            return Result(counted.copy(freezes = state.freezes - 1), Outcome.FROZEN)
        }
        return Result(counted.copy(days = 0), Outcome.BROKEN)
    }

    /** Who broke it, for a line that is honest without being an accusation. */
    fun describe(outcome: Outcome, mine: DaySummary, partner: DaySummary?, days: Int): String = when (outcome) {
        Outcome.EXTENDED -> "$days days, the two of you."
        Outcome.RESTED -> "A rest day. Streak's where you left it."
        Outcome.FROZEN -> "Your freeze covered it. You keep the $days."
        Outcome.BROKEN -> when {
            partner == null -> "Streak's over."
            !mine.isKept && !partner.isKept -> "You both let it go. Start again tomorrow."
            !mine.isKept -> "That one was yours. Back to zero."
            else -> "${partner.displayName} didn't get there. Back to zero."
        }
        Outcome.ALREADY_COUNTED -> "Already counted today."
        Outcome.WAITING -> "Waiting on the other half of the day."
    }
}

/**
 * Seeds two people put in together, for things neither would buy alone.
 *
 * The reason for a jar rather than a gift: something bought out of a pot both people fed is a
 * thing you look at and remember the other person paying for half of. That is a different object
 * from the same hat bought alone, even though the pixels are identical.
 *
 * Contributions are tracked per person, not to rank them — nothing here ever compares the two
 * numbers — but because a jar you cannot see yourself in is a jar you stop feeding.
 */
data class SeedJar(
    val total: Int = 0,
    val myContribution: Int = 0,
    val partnerContribution: Int = 0
) {
    fun canAfford(cost: Int): Boolean = total >= cost

    fun contribute(seeds: Int, byMe: Boolean): SeedJar {
        val amount = seeds.coerceAtLeast(0)
        return copy(
            total = total + amount,
            myContribution = myContribution + if (byMe) amount else 0,
            partnerContribution = partnerContribution + if (byMe) 0 else amount
        )
    }

    /** Spends from the jar. Returns null when there is not enough, so a caller cannot overdraw. */
    fun spend(cost: Int): SeedJar? = if (canAfford(cost)) copy(total = total - cost) else null

    /**
     * A line about the jar that never turns into a comparison.
     *
     * Says what is in it and that both of you filled it. It does not say who put in more, and it
     * must not start: the moment it does, the jar becomes a leaderboard with a lid.
     */
    fun describe(partnerName: String): String = when {
        total == 0 && myContribution == 0 && partnerContribution == 0 -> "Nothing in the jar yet."
        partnerContribution == 0 -> "$total seeds. All yours so far."
        myContribution == 0 -> "$total seeds, all from $partnerName."
        else -> "$total seeds, from both of you."
    }
}

/**
 * Something one person offered to take off the other's day.
 *
 * An offer, never an insertion. A block that simply appeared on someone's schedule because their
 * partner decided it should be there is the single fastest way to make a shared app feel like
 * surveillance, so this waits to be accepted, and declining costs nothing and says nothing.
 */
data class Handoff(
    val id: String,
    val fromName: String,
    val title: String,
    val category: String,
    val durationMinutes: Int,
    val dateString: String,
    val note: String = "",
    val state: State = State.OFFERED,
    val createdAtMillis: Long = 0L
) {
    enum class State { OFFERED, ACCEPTED, DECLINED }

    /** What the receiving side shows before they have decided. */
    fun describe(): String {
        val length = if (durationMinutes > 0) ", ${durationMinutes}m" else ""
        val when_ = if (dateString.isNotBlank()) " on $dateString" else ""
        return "$fromName asked: $title$length$when_"
    }
}

/**
 * A thing that happened to the two of them, kept.
 *
 * Every one of these is detected from real data — a streak that reached seven, a day you both
 * cleared, the first time one of you covered for the other. Nothing here is generated to fill a
 * shelf, because a memory of something that did not happen is worth less than an empty shelf.
 */
data class Memory(
    val kind: Kind,
    val dateString: String,
    val caption: String
) {
    enum class Kind {
        FIRST_DAY_TOGETHER,
        JOINT_STREAK_7,
        JOINT_STREAK_30,
        BOTH_CLEARED,
        FIRST_RESCUE,
        FIRST_CARRY,
        FIRST_HANDOFF,
        JAR_FILLED
    }
}

/**
 * Which memories a day earned.
 *
 * Pure, and given what is already on the shelf, so a milestone is recorded once. The alternative —
 * re-deriving the shelf from history on every read — would mean a rule change silently rewriting
 * what the pair remember, which is not what a shelf is for.
 */
object MemoryShelf {

    fun detect(
        existing: Set<Memory.Kind>,
        dateString: String,
        mine: DaySummary,
        partner: DaySummary?,
        sharedStreakDays: Int,
        state: SharedState,
        rescuedToday: Boolean = false,
        handedOverToday: Boolean = false
    ): List<Memory> {
        if (partner == null) return emptyList()
        val found = mutableListOf<Memory>()

        fun add(kind: Memory.Kind, caption: String) {
            if (kind !in existing && found.none { it.kind == kind }) {
                found += Memory(kind, dateString, caption)
            }
        }

        add(Memory.Kind.FIRST_DAY_TOGETHER, "The first day you shared him with ${partner.displayName}.")

        if (mine.completionFraction >= 1f && partner.completionFraction >= 1f &&
            mine.hasPlan && partner.hasPlan
        ) {
            add(Memory.Kind.BOTH_CLEARED, "You both cleared the whole day.")
        }
        if (sharedStreakDays >= 7) add(Memory.Kind.JOINT_STREAK_7, "Seven days, neither of you dropped it.")
        if (sharedStreakDays >= 30) add(Memory.Kind.JOINT_STREAK_30, "Thirty days. Together.")
        if (rescuedToday) add(Memory.Kind.FIRST_RESCUE, "The first time one of you paid to save the other's run.")
        if (state.someoneWasCarried) {
            add(Memory.Kind.FIRST_CARRY, "The first day one of you carried the other.")
        }
        if (handedOverToday) add(Memory.Kind.FIRST_HANDOFF, "The first thing one of you took off the other's plate.")

        return found
    }
}

/**
 * What the pair have done, stated as one thing rather than two.
 *
 * There is no ranking here and there never will be. Couple and friend apps that rank the two
 * people against each other measure very well for a fortnight and then lose both users at once,
 * because the loser stops opening it and the winner has nobody to compare against. Everything on
 * this panel is a "we" number: it goes up when either of you does something, and neither of you
 * can read it as a verdict on the other.
 */
data class WeStats(
    val blocksDoneTogether: Int = 0,
    val jointStreakDays: Int = 0,
    val daysSharedTogether: Int = 0,
    val memoriesKept: Int = 0,
    val seedsInJar: Int = 0
) {
    fun headline(partnerName: String): String = when {
        daysSharedTogether == 0 -> "Day one with $partnerName."
        jointStreakDays > 0 -> "$jointStreakDays days running, $daysSharedTogether days in."
        else -> "$daysSharedTogether days with $partnerName."
    }
}

/**
 * How the pet grows when it belongs to two people.
 *
 * It levels on **shared** days — days both of them kept — and not on either person's solo effort.
 * That is the whole design: the pet's age is a record of the relationship rather than of two
 * individual habits that happen to be stored in the same app. It also means a pet cannot be
 * levelled by one person grinding while the other watches, which would make the number a lie about
 * what it claims to represent.
 */
object SharedGrowth {

    /** Shared days needed to reach each level. Slower than a solo pet on purpose: this one is rarer. */
    fun levelFor(sharedDays: Int): Int {
        var level = 1
        var needed = 3
        var remaining = sharedDays
        while (remaining >= needed) {
            remaining -= needed
            level += 1
            needed += 2
        }
        return level
    }

    fun daysToNextLevel(sharedDays: Int): Int {
        var needed = 3
        var remaining = sharedDays
        while (remaining >= needed) {
            remaining -= needed
            needed += 2
        }
        return needed - remaining
    }

    fun describe(sharedDays: Int, name: String): String = when (sharedDays) {
        0 -> "$name grows on the days you both turn up."
        1 -> "One shared day so far."
        else -> "$sharedDays shared days. ${daysToNextLevel(sharedDays)} to the next."
    }
}

/**
 * A bet placed against each other rather than against yourself.
 *
 * The solo wager already makes tomorrow cost something. Pointing it at another person changes what
 * it is: you are no longer only trying to beat your own intentions, you are trying not to hand
 * someone the pot. Both stakes are equal on purpose — a bet where one person can outspend the
 * other stops being a bet and starts being a subsidy.
 */
object HeadToHead {

    /** The most either may stake. Small: this is a nudge, not a casino. */
    const val MAX_STAKE = 10

    data class Bet(
        val dateString: String,
        val stakeEach: Int,
        val myName: String,
        val partnerName: String
    )

    sealed interface Settlement {
        /** Both kept the day. Nobody pays; the stakes go back. */
        data class Draw(val refundEach: Int) : Settlement

        data class Won(val winner: String, val takes: Int) : Settlement

        /** Neither kept it. The stakes go to the jar, which is the least bad answer. */
        data class BothLost(val toJar: Int) : Settlement

        /** One of them never published the day; a bet cannot be settled on a guess. */
        data object Unsettled : Settlement
    }

    fun settle(bet: Bet, mine: DaySummary?, partner: DaySummary?): Settlement {
        if (mine == null || partner == null) return Settlement.Unsettled
        if (mine.dateString != bet.dateString || partner.dateString != bet.dateString) {
            return Settlement.Unsettled
        }
        val pot = bet.stakeEach * 2
        val iKept = mine.isKept
        val theyKept = partner.isKept
        return when {
            iKept && theyKept -> Settlement.Draw(bet.stakeEach)
            iKept -> Settlement.Won(bet.myName, pot)
            theyKept -> Settlement.Won(bet.partnerName, pot)
            else -> Settlement.BothLost(pot)
        }
    }
}

/**
 * The week, read as one thing the two of them did.
 *
 * The solo weekly review answers "how did I do". This answers "how did we do", and it is
 * deliberately not that report printed twice: the sections that would invite comparison are absent,
 * and the one thing it asks for is what each person wants help with next week. That question is the
 * point of the whole feature — a shared pet is a pretext for it.
 */
data class JointWeeklyReview(
    val weekStartDate: String,
    val myKeptDays: Int,
    val partnerKeptDays: Int,
    val sharedDays: Int,
    val jointStreakDays: Int,
    val handoffsAccepted: Int,
    val rescues: Int,
    val partnerName: String
) {
    /** The one number the week is actually about. */
    val headline: String
        get() = when (sharedDays) {
            0 -> "No days you both kept this week."
            1 -> "One day you both kept."
            else -> "$sharedDays days you both kept."
        }

    /**
     * The lines shown under it.
     *
     * Note what is not here: no "you did more than $partnerName", no ranking, no per-person score
     * next to each other. Each line is either about both of you or about something one of you did
     * *for* the other.
     */
    fun lines(): List<String> = buildList {
        if (jointStreakDays > 0) add("$jointStreakDays days running as a pair.")
        if (handoffsAccepted > 0) {
            add("$handoffsAccepted thing${if (handoffsAccepted == 1) "" else "s"} one of you took off the other's plate.")
        }
        if (rescues > 0) add("$rescues rescue${if (rescues == 1) "" else "s"}. Somebody paid for that.")
        if (myKeptDays > 0 && partnerKeptDays == 0) {
            add("$partnerName had a week of it. Worth asking about.")
        }
        if (isEmpty()) add("A quiet week. They happen.")
    }

    /** The prompt, which is the actual product. */
    val question: String
        get() = "What's one thing you could take off $partnerName's plate next week?"
}
