package com.example.domain.companion

/**
 * How much of a day a partner is allowed to see.
 *
 * The default is [BUSY], and the reason is worth stating: "when are you free?" is the question two
 * people actually ask each other all day, and answering it needs the *shape* of a day, not its
 * contents. Titles are a separate decision, made deliberately, and never the default — sharing a
 * pet must not quietly mean handing over a diary.
 */
enum class SharingLevel {

    /** Counts only: "3 of 5 done". What the first version of the shared companion sent. */
    COUNTS,

    /** Counts, plus when the day is busy and when it is free. No titles, no places. */
    BUSY,

    /** Counts, shape, and what each block is called. Everything except notes and places. */
    TITLES;

    val showsShape: Boolean get() = this != COUNTS
    val showsTitles: Boolean get() = this == TITLES
}

/**
 * A stretch of someone's day that is taken.
 *
 * [startMinutes] and [endMinutes] are minutes from midnight **in the publisher's own zone**. They
 * are never adjusted before sending: the offset travels alongside them, and the receiving phone
 * does the conversion. Doing it the other way — normalising to UTC on the way out — loses which
 * day it was locally, which is exactly the thing a long-distance pair needs to keep.
 *
 * [label] is null unless the publisher chose [SharingLevel.TITLES], or the block was explicitly
 * shared with this partner.
 */
data class BusySpan(
    val startMinutes: Int,
    val endMinutes: Int,
    val label: String? = null,
    /** True for a block the two of them are in together, which is shown whatever the sharing level. */
    val isShared: Boolean = false
) {
    val durationMinutes: Int get() = (endMinutes - startMinutes).coerceAtLeast(0)
}

/**
 * A span of someone else's day, moved into the reader's own clock.
 *
 * [dayOffset] is which of the reader's days it lands on: -1 for yesterday, 0 for today, +1 for
 * tomorrow. Nine in the morning in Melbourne is the previous evening in London, and a pair spread
 * across those two zones is precisely who this feature is for — so the day it lands on is part of
 * the answer, not a detail to round away.
 */
data class TranslatedSpan(
    val startMinutes: Int,
    val endMinutes: Int,
    val dayOffset: Int,
    val label: String?,
    val isShared: Boolean
)

/**
 * Reading someone else's day from another time zone.
 *
 * Every method here is pure and takes both offsets explicitly. Nothing reads a system clock or a
 * default zone, because the whole difficulty of long distance is that "the current zone" is a
 * different answer on each phone, and a rule that quietly asks the device is a rule that is right
 * on one of them.
 */
object FreeBusy {

    const val MINUTES_PER_DAY = 24 * 60

    /**
     * Moves [spans] from the publisher's clock into the reader's.
     *
     * A span that crosses the reader's midnight is split rather than clipped: half an evening
     * shown and half dropped is worse than either, because the reader cannot tell which they got.
     */
    fun translate(
        spans: List<BusySpan>,
        theirUtcOffsetMinutes: Int,
        myUtcOffsetMinutes: Int
    ): List<TranslatedSpan> {
        val shift = myUtcOffsetMinutes - theirUtcOffsetMinutes
        val out = mutableListOf<TranslatedSpan>()

        for (span in spans) {
            if (span.durationMinutes <= 0) continue
            var cursor = span.startMinutes + shift
            val end = span.endMinutes + shift

            while (cursor < end) {
                val dayOffset = floorDiv(cursor, MINUTES_PER_DAY)
                val dayEnd = (dayOffset + 1) * MINUTES_PER_DAY
                val sliceEnd = minOf(end, dayEnd)
                out += TranslatedSpan(
                    startMinutes = cursor - dayOffset * MINUTES_PER_DAY,
                    endMinutes = sliceEnd - dayOffset * MINUTES_PER_DAY,
                    dayOffset = dayOffset,
                    label = span.label,
                    isShared = span.isShared
                )
                cursor = sliceEnd
            }
        }
        return out.sortedWith(compareBy({ it.dayOffset }, { it.startMinutes }))
    }

    /**
     * Merges overlapping spans so a day reads as blocks of time rather than a pile of rectangles.
     *
     * Two blocks that touch are one busy stretch as far as "are you free at four?" is concerned.
     */
    fun merge(spans: List<BusySpan>): List<BusySpan> {
        val sorted = spans.filter { it.durationMinutes > 0 }.sortedBy { it.startMinutes }
        val merged = mutableListOf<BusySpan>()
        for (span in sorted) {
            val last = merged.lastOrNull()
            if (last != null && span.startMinutes <= last.endMinutes) {
                merged[merged.size - 1] = last.copy(
                    endMinutes = maxOf(last.endMinutes, span.endMinutes),
                    // A merged stretch only keeps a label while it is unambiguously one thing.
                    label = if (last.label == span.label) last.label else null,
                    isShared = last.isShared && span.isShared
                )
            } else {
                merged += span
            }
        }
        return merged
    }

    /** The gaps between [spans] inside a window, which is what "free" actually means. */
    fun freeGaps(spans: List<BusySpan>, windowStart: Int, windowEnd: Int): List<BusySpan> {
        if (windowEnd <= windowStart) return emptyList()
        val busy = merge(spans).filter { it.endMinutes > windowStart && it.startMinutes < windowEnd }
        val gaps = mutableListOf<BusySpan>()
        var cursor = windowStart
        for (span in busy) {
            if (span.startMinutes > cursor) gaps += BusySpan(cursor, span.startMinutes)
            cursor = maxOf(cursor, span.endMinutes)
        }
        if (cursor < windowEnd) gaps += BusySpan(cursor, windowEnd)
        return gaps
    }

    /**
     * When both people are free for at least [minimumMinutes], in the reader's clock.
     *
     * The single most useful thing two phones can compute between them, and the reason the busy
     * shape is shared at all: it replaces the exchange of six messages that ends in "8?" "can't,
     * 9?" — without either person having handed over what they are actually doing.
     */
    fun bothFree(
        mine: List<BusySpan>,
        theirsTranslated: List<TranslatedSpan>,
        windowStart: Int,
        windowEnd: Int,
        minimumMinutes: Int = 30
    ): List<BusySpan> {
        // Only what lands on the reader's own day: a gap in their yesterday is not a time the two
        // of them can meet today.
        val theirsToday = theirsTranslated
            .filter { it.dayOffset == 0 }
            .map { BusySpan(it.startMinutes, it.endMinutes) }

        return freeGaps(mine + theirsToday, windowStart, windowEnd)
            .filter { it.durationMinutes >= minimumMinutes }
    }

    /**
     * What the clock says where they are, given the reader's own minute of the day.
     *
     * Shown next to a partner's name for a reason that matters to the pair this is for: a nudge
     * that reads "still with me?" at what is 3am for the other person is not encouragement.
     */
    fun theirClockNow(myMinutesOfDay: Int, myUtcOffsetMinutes: Int, theirUtcOffsetMinutes: Int): Int {
        val shifted = myMinutesOfDay - myUtcOffsetMinutes + theirUtcOffsetMinutes
        return ((shifted % MINUTES_PER_DAY) + MINUTES_PER_DAY) % MINUTES_PER_DAY
    }

    /** Which of their days the reader's today is, for the "+1 day ahead" line under a name. */
    fun theirDayOffset(myMinutesOfDay: Int, myUtcOffsetMinutes: Int, theirUtcOffsetMinutes: Int): Int =
        floorDiv(myMinutesOfDay - myUtcOffsetMinutes + theirUtcOffsetMinutes, MINUTES_PER_DAY)

    /**
     * How far apart the two clocks are, as a line a person would say.
     *
     * Whole hours where it is whole hours, and minutes where it is not — half-hour and 45-minute
     * offsets are real places with real users, and rounding them away is how an app tells someone
     * their country is a rounding error.
     */
    fun describeDifference(theirUtcOffsetMinutes: Int, myUtcOffsetMinutes: Int, theirName: String): String {
        val delta = theirUtcOffsetMinutes - myUtcOffsetMinutes
        if (delta == 0) return "Same time as you."
        val ahead = delta > 0
        val magnitude = if (ahead) delta else -delta
        val hours = magnitude / 60
        val minutes = magnitude % 60
        val amount = when {
            hours == 0 -> "${minutes}m"
            minutes == 0 -> "${hours}h"
            else -> "${hours}h ${minutes}m"
        }
        return if (ahead) "$theirName is $amount ahead of you." else "$theirName is $amount behind you."
    }

    private fun floorDiv(value: Int, divisor: Int): Int {
        val quotient = value / divisor
        return if (value % divisor != 0 && (value xor divisor) < 0) quotient - 1 else quotient
    }
}
