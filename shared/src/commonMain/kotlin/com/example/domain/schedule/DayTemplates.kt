package com.example.domain.schedule

import com.example.data.local.DayTemplateBlockEntity
import com.example.data.local.TaskBlockEntity

/**
 * Capturing a day and laying it back down.
 *
 * Pure, so the rules that matter — what gets captured, what happens to what is already on the
 * target day — are settled by tests rather than by whatever the UI happened to pass in.
 */
object DayTemplates {

    /**
     * Turns a day into template blocks.
     *
     * Travel times come along. They were measured between two real places and the app has no way
     * to re-measure them on its own -- it never invents a journey -- so dropping them would mean a
     * template of a commuting day quietly applied with no commute at all. Completion state, seeds
     * and logged minutes are not part of the shape of a day and are left behind.
     */
    fun capture(
        dayBlocks: List<TaskBlockEntity>,
        /** Only blocks starting inside this window. Defaults to the whole day. */
        fromMinutes: Int = 0,
        toMinutes: Int = 24 * 60
    ): List<DayTemplateBlockEntity> = dayBlocks
        .filter { !it.isBacklog }
        .filter { it.startTimeMinutes in fromMinutes until toMinutes }
        .sortedBy { it.startTimeMinutes }
        .map {
            DayTemplateBlockEntity(
                templateId = 0,
                title = it.title,
                category = it.category,
                startTimeMinutes = it.startTimeMinutes,
                durationMinutes = it.durationMinutes,
                hasFixedTime = it.hasFixedTime,
                energyLevel = it.energyLevel,
                location = it.location,
                travelTimeMinutes = it.travelTimeMinutes,
                travelMode = it.travelMode,
                returnsHomeAfter = it.returnsHomeAfter,
                isMeeting = it.isMeeting,
                notes = it.notes
            )
        }

    /**
     * What a template would add to [dateString].
     *
     * Additive, never destructive: applying a template to a day that already has things on it
     * leaves them alone. Wiping someone's Thursday because they tapped a template is not
     * recoverable, and "apply" does not read like "replace".
     *
     * Blocks that would land on top of something already there are skipped and returned in
     * [skipped], so the user is told rather than left to find the gap themselves.
     */
    fun apply(
        blocks: List<DayTemplateBlockEntity>,
        existingOnDay: List<TaskBlockEntity>,
        dateString: String,
        /**
         * Where the first block should land, or null to keep the hours it was saved with.
         *
         * A morning routine is a shape, not a time -- the same four things in the same order with
         * the same gaps, starting whenever you got up. Anchoring shifts the whole set together, so
         * the gaps between them survive.
         */
        anchorMinutes: Int? = null
    ): Applied {
        val sorted = blocks.sortedBy { it.startTimeMinutes }
        val shift = if (anchorMinutes == null || sorted.isEmpty()) 0
            else anchorMinutes - sorted.first().startTimeMinutes
        val occupied = existingOnDay
            .filter { !it.isBacklog }
            .map { it.startTimeMinutes to it.startTimeMinutes + it.durationMinutes }

        val placed = mutableListOf<TaskBlockEntity>()
        val skipped = mutableListOf<DayTemplateBlockEntity>()

        for (block in sorted) {
            val start = (block.startTimeMinutes + shift).coerceIn(0, 24 * 60 - 1)
            val end = start + block.durationMinutes
            val clashesWithExisting = occupied.any { (otherStart, otherEnd) -> start < otherEnd && otherStart < end }
            val clashesWithPlaced = placed.any { start < it.startTimeMinutes + it.durationMinutes && it.startTimeMinutes < end }

            if (clashesWithExisting || clashesWithPlaced) {
                skipped += block
                continue
            }

            placed += TaskBlockEntity(
                title = block.title,
                category = block.category,
                dateString = dateString,
                startTimeMinutes = start,
                durationMinutes = block.durationMinutes,
                hasFixedTime = block.hasFixedTime,
                energyLevel = block.energyLevel,
                location = block.location,
                travelTimeMinutes = block.travelTimeMinutes,
                travelMode = block.travelMode,
                returnsHomeAfter = block.returnsHomeAfter,
                isMeeting = block.isMeeting,
                notes = block.notes
            )
        }

        return Applied(placed, skipped)
    }

    data class Applied(
        val placed: List<TaskBlockEntity>,
        val skipped: List<DayTemplateBlockEntity>
    ) {
        fun describe(templateName: String): String = when {
            placed.isEmpty() && skipped.isEmpty() -> "\"$templateName\" is empty."
            placed.isEmpty() -> "Everything in \"$templateName\" clashes with what's already there."
            skipped.isEmpty() -> "Added ${placed.size} ${blocks(placed.size)} from \"$templateName\"."
            else -> "Added ${placed.size} ${blocks(placed.size)}; ${skipped.size} clashed and " +
                "${if (skipped.size == 1) "was" else "were"} left out."
        }

        private fun blocks(count: Int) = if (count == 1) "block" else "blocks"
    }

    /** The span a template covers, so the sheet can say "07:00 - 09:30" rather than only a name. */
    fun spanOf(blocks: List<DayTemplateBlockEntity>): IntRange? {
        if (blocks.isEmpty()) return null
        return blocks.minOf { it.startTimeMinutes }..blocks.maxOf { it.startTimeMinutes + it.durationMinutes }
    }

    /** A name for a template captured from a day, when the user cannot be bothered to think of one. */
    fun suggestName(dayBlocks: List<TaskBlockEntity>, weekdayLabel: String): String {
        val busiest = dayBlocks
            .filter { !it.isBacklog }
            .groupBy { it.category }
            .maxByOrNull { (_, tasks) -> tasks.sumOf { it.durationMinutes } }
            ?.key
        return if (busiest.isNullOrBlank()) weekdayLabel else "$busiest $weekdayLabel"
    }
}
