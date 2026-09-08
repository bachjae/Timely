package com.example.domain.companion

/**
 * When someone is not to be disturbed.
 *
 * Minutes from midnight **in the owner's own zone**, and allowed to wrap past midnight, because
 * that is what a sleep window actually looks like. A pair spread across time zones is the case
 * this exists for: a poke that reads "still with me?" at 3am is not encouragement, and the sender
 * has no way of knowing it is 3am unless the app tells them.
 */
data class QuietHours(
    val enabled: Boolean = true,
    val startMinutes: Int = 22 * 60,
    val endMinutes: Int = 7 * 60
) {
    /** Whether [minutesOfDay], in the owner's clock, falls inside the window. */
    fun contains(minutesOfDay: Int): Boolean {
        if (!enabled) return false
        if (startMinutes == endMinutes) return false
        return if (startMinutes < endMinutes) {
            minutesOfDay >= startMinutes && minutesOfDay < endMinutes
        } else {
            // Wraps midnight: 22:00 to 07:00 is two stretches of one day.
            minutesOfDay >= startMinutes || minutesOfDay < endMinutes
        }
    }
}

/**
 * What one phone knows about the other before it is allowed to interrupt it.
 *
 * Everything here travels with a published day. Deliberately small: a quiet window, whether they
 * are in a focus session, and nothing else about what they are doing.
 */
data class PartnerAvailability(
    val quietHours: QuietHours = QuietHours(),
    val utcOffsetMinutes: Int = 0,
    /** Their local minute at which a focus session ends, or -1 when they are not in one. */
    val focusUntilMinutes: Int = -1
)

/** How many of each kind of action have already gone out today, and when the last one did. */
data class NudgeHistory(
    val sentToday: Int = 0,
    val lastSentAtMillis: Long = 0L
)

/**
 * Whether one person may poke the other right now.
 *
 * A shared pet lives or dies on this. The mechanic that makes two people show up for each other is
 * the same mechanic that, unlimited, turns into forty notifications and an uninstall — so every
 * outgoing action passes through here, and the rules are stated in one place rather than
 * re-invented per screen.
 *
 * All pure: the caller supplies both clocks, so nothing here can be right on one phone and wrong
 * on the other.
 */
object Nudges {

    /** Nudges a day. Three is enough to be present; four is nagging. */
    const val MAX_NUDGES_PER_DAY = 3

    /** Thinking-of-yous a day. Freer, because it asks nothing of them. */
    const val MAX_THINKING_PER_DAY = 6

    /** The shortest gap between two of anything, so a double-tap is not two notifications. */
    const val MIN_GAP_MINUTES = 15

    sealed interface Verdict {
        data object Allowed : Verdict

        /** [reason] is shown to the sender. It never says what the other person is doing. */
        data class Blocked(val reason: String) : Verdict
    }

    /**
     * @param nowMillis the sender's clock, for the gap since the last action.
     * @param myMinutesOfDay the sender's minute of their own day.
     * @param myUtcOffsetMinutes the sender's offset, so the partner's local time can be worked out.
     */
    fun verdict(
        action: CompanionAction,
        partnerName: String,
        availability: PartnerAvailability,
        history: NudgeHistory,
        nowMillis: Long,
        myMinutesOfDay: Int,
        myUtcOffsetMinutes: Int
    ): Verdict {
        // A rescue and a hand-over are never rate-limited or held back for quiet hours. One costs
        // twelve seeds and the other is an offer that waits to be read; neither is an interruption
        // in the sense that matters.
        if (action is CompanionAction.Rescue || action is CompanionAction.HandOver) return Verdict.Allowed

        val theirClock = FreeBusy.theirClockNow(
            myMinutesOfDay = myMinutesOfDay,
            myUtcOffsetMinutes = myUtcOffsetMinutes,
            theirUtcOffsetMinutes = availability.utcOffsetMinutes
        )

        if (availability.quietHours.contains(theirClock)) {
            return Verdict.Blocked("It's ${clock(theirClock)} where $partnerName is. This can wait.")
        }

        if (availability.focusUntilMinutes >= 0 && theirClock < availability.focusUntilMinutes) {
            return Verdict.Blocked("$partnerName is in a focus session until ${clock(availability.focusUntilMinutes)} their time.")
        }

        val sinceLast = (nowMillis - history.lastSentAtMillis) / 60_000
        if (history.lastSentAtMillis > 0L && sinceLast < MIN_GAP_MINUTES) {
            return Verdict.Blocked("Give it a minute — you just sent one.")
        }

        val cap = if (action is CompanionAction.Nudge) MAX_NUDGES_PER_DAY else MAX_THINKING_PER_DAY
        if (history.sentToday >= cap) {
            return Verdict.Blocked("That's your $cap for today. $partnerName knows you're there.")
        }

        return Verdict.Allowed
    }

    /** Suggestions for a thinking-of-you, which is a different register from a nudge. */
    val THINKING_OF_YOU = listOf(
        "Thinking of you.",
        "Hope today's being kind.",
        "No reason. Just hello.",
        "He wanted to wave.",
        "Miss you."
    )

    private fun clock(minutesOfDay: Int): String {
        val hour = (minutesOfDay / 60) % 24
        val minute = minutesOfDay % 60
        val display = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        val suffix = if (hour < 12) "am" else "pm"
        return "$display:${minute.toString().padStart(2, '0')}$suffix"
    }
}

/**
 * The pairing code as a link, so setting this up is a tap rather than a conversation.
 *
 * Reading six characters aloud works and is the fallback, but it is also the step where a feature
 * like this dies: one mistyped character, two confused people, nobody tries again. A link — in a
 * message, or as a QR code held up to the other phone — makes the whole flow one tap.
 *
 * The link carries the code and nothing else. It is not a credential: claiming a seat still goes
 * through the pairing, and a code with both seats taken cannot be joined by a third phone.
 */
object PairingLink {

    const val SCHEME = "timely"
    const val HOST = "pair"

    fun encode(code: String): String = "$SCHEME://$HOST/${PairingCode.normalise(code)}"

    /**
     * Pulls a code out of whatever was scanned or tapped.
     *
     * Tolerant on purpose: a QR scanner may hand back the link with a trailing slash, a messaging
     * app may wrap it, and a person may paste the bare code. All three are the same intent.
     */
    fun decode(raw: String): String? {
        val trimmed = raw.trim().trimEnd('/')
        val tail = when {
            trimmed.startsWith("$SCHEME://$HOST/", ignoreCase = true) ->
                trimmed.substringAfterLast('/')
            trimmed.startsWith("https://", ignoreCase = true) && trimmed.contains("/$HOST/", ignoreCase = true) ->
                trimmed.substringAfterLast('/')
            else -> trimmed
        }
        return tail.takeIf { PairingCode.isValid(it) }?.let { PairingCode.normalise(it) }
    }
}
