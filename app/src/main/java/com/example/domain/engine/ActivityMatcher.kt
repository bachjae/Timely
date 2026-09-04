package com.example.domain.engine

import com.example.data.local.TaskBlockEntity

/**
 * Decides whether two blocks describe the same activity.
 *
 * The scheduler needs this in two places, and got it wrong in both by comparing titles literally.
 * A habit called "Workout" did not match a calendar event called "Gym", so the auto-scheduler
 * added a second exercise block on a day that already had one. The same blindness let a meeting
 * present in two connected calendars land on the schedule twice.
 *
 * Matching is deliberately conservative: it normalises wording and consults a small table of
 * everyday synonyms, and stops there. It does not attempt to understand what a block *means* --
 * "Call Mum" and "Phone Mum" match; "Review Q3" and "Q3 planning" do not, and should not.
 */
object ActivityMatcher {

    /**
     * Words that name the same activity in ordinary speech. Each row collapses to its first entry.
     *
     * These are the collisions people actually hit between what they call something in their
     * calendar and what the app calls it in a habit. Anything requiring domain knowledge to
     * recognise as a synonym does not belong here.
     */
    private val SYNONYM_GROUPS: List<Set<String>> = listOf(
        setOf("gym", "workout", "work out", "training", "lift", "lifting", "weights", "exercise", "fitness"),
        setOf("run", "running", "jog", "jogging"),
        setOf("walk", "walking", "stroll"),
        setOf("cycle", "cycling", "bike", "biking", "ride"),
        setOf("swim", "swimming"),
        setOf("yoga", "pilates", "stretch", "stretching"),
        setOf("meditate", "meditation", "mindfulness", "breathwork"),
        setOf("read", "reading", "book"),
        setOf("journal", "journalling", "journaling", "diary"),
        setOf("study", "studying", "revision", "revise"),
        setOf("lunch", "dinner", "breakfast", "meal", "eat"),
        setOf("standup", "stand up", "daily", "scrum"),
        setOf("1:1", "1-1", "one to one", "check in", "checkin", "catch up", "catchup"),
        setOf("call", "phone", "ring"),
        setOf("commute", "travel", "drive", "driving")
    )

    /** Filler that carries no activity meaning, so "Morning walk" and "walk" are the same thing. */
    private val STOP_WORDS = setOf(
        "a", "an", "the", "my", "session", "time", "morning", "afternoon", "evening", "night",
        "daily", "weekly", "quick", "at", "in", "on", "to", "for", "with", "and", "of"
    )

    /**
     * The activity a title names, reduced to a comparable form.
     *
     * Returns an empty string for a title that is nothing but filler, which never matches anything
     * -- an untitled block should not be mistaken for every other untitled block.
     */
    fun activityKey(rawTitle: String): String {
        val words = rawTitle
            .lowercase()
            .replace(Regex("[^a-z0-9: -]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() && it !in STOP_WORDS }

        if (words.isEmpty()) return ""

        // Multi-word synonyms ("work out", "catch up") are checked before the words are canonicalised
        // individually, since neither half means the same thing alone.
        val phrase = words.joinToString(" ")
        SYNONYM_GROUPS.firstOrNull { group -> group.any { it.contains(' ') && phrase.contains(it) } }
            ?.let { return it.first() }

        val canonical = words.map { word -> canonicalise(word) }
        // A single distinctive word decides the activity; otherwise the whole normalised phrase
        // does, so "Team retro" and "Team lunch" stay distinct.
        return if (canonical.size == 1) canonical.single() else canonical.sorted().joinToString(" ")
    }

    private fun canonicalise(word: String): String =
        SYNONYM_GROUPS.firstOrNull { word in it }?.first() ?: word

    /** True when two titles name the same activity. Blank titles never match. */
    fun sameActivity(first: String, second: String): Boolean {
        val a = activityKey(first)
        if (a.isEmpty()) return false
        return a == activityKey(second)
    }

    /**
     * True when [candidate] is the same commitment as [existing]: the same activity, on the same
     * day, at overlapping times.
     *
     * All three have to hold. Two gym sessions on the same day at 07:00 and 18:00 are two real
     * commitments, not a duplicate, so time overlap is what separates "the same event arriving
     * twice" from "someone who trains twice".
     */
    fun isDuplicateOf(candidate: TaskBlockEntity, existing: TaskBlockEntity): Boolean {
        if (candidate.dateString != existing.dateString) return false
        if (!sameActivity(candidate.title, existing.title)) return false
        return overlaps(candidate, existing)
    }

    private fun overlaps(a: TaskBlockEntity, b: TaskBlockEntity): Boolean {
        val aStart = a.startTimeMinutes
        val aEnd = aStart + a.durationMinutes.coerceAtLeast(1)
        val bStart = b.startTimeMinutes
        val bEnd = bStart + b.durationMinutes.coerceAtLeast(1)
        return aStart < bEnd && bStart < aEnd
    }

    /**
     * True when [dayTasks] already covers [habitTitle] -- the check that stops a "Workout" habit
     * being added to a day that already has "Gym" on it.
     */
    fun dayAlreadyCovers(dayTasks: List<TaskBlockEntity>, habitTitle: String): Boolean =
        dayTasks.any { sameActivity(it.title, habitTitle) }
}
