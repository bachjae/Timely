package com.example.domain.gamification

/**
 * Furniture for Timmy's room.
 *
 * The habitat is where ordinary seeds go. A hat is a moment; a room that fills up over three
 * months is the thing that makes month four feel different from week one, and it is visibly the
 * user's own rather than a number that happens to be large.
 *
 * Priced so that the early items arrive within the first week — an empty shop is as demotivating
 * as no shop — and the later ones take real commitment.
 */
data class HabitatItem(
    val id: String,
    val name: String,
    val detail: String,
    val emoji: String,
    val seedPrice: Int,
    val slot: Slot
) {
    /** One item per slot at a time, so the room stays legible rather than becoming a pile. */
    enum class Slot { FLOOR, WALL, DESK, WINDOW, COMPANION }
}

object HabitatCatalog {

    val ALL: List<HabitatItem> = listOf(
        HabitatItem("hab_rug", "Woven rug", "Something soft underfoot.", "🟫", 6, HabitatItem.Slot.FLOOR),
        HabitatItem("hab_cushion", "Floor cushion", "For the long afternoons.", "🛋️", 10, HabitatItem.Slot.FLOOR),
        HabitatItem("hab_wheel", "Running wheel", "Squeaks when the day goes well.", "⚙️", 24, HabitatItem.Slot.FLOOR),

        HabitatItem("hab_poster", "Pinned poster", "A little encouragement.", "🖼️", 8, HabitatItem.Slot.WALL),
        HabitatItem("hab_shelf", "Bookshelf", "Slowly fills with what you finish.", "📚", 20, HabitatItem.Slot.WALL),
        HabitatItem("hab_clock", "Wall clock", "He does like to know the time.", "🕰️", 16, HabitatItem.Slot.WALL),

        HabitatItem("hab_lamp", "Desk lamp", "Warm light for late blocks.", "💡", 12, HabitatItem.Slot.DESK),
        HabitatItem("hab_mug", "Chipped mug", "His, not yours.", "☕", 6, HabitatItem.Slot.DESK),
        HabitatItem("hab_notebook", "Tiny notebook", "For tiny plans.", "📓", 10, HabitatItem.Slot.DESK),

        HabitatItem("hab_plant", "Window plant", "Grows as you do.", "🪴", 14, HabitatItem.Slot.WINDOW),
        HabitatItem("hab_curtains", "Curtains", "Drawn at wrap-up.", "🪟", 18, HabitatItem.Slot.WINDOW),
        HabitatItem("hab_birdfeeder", "Bird feeder", "Visitors, occasionally.", "🐦", 30, HabitatItem.Slot.WINDOW),

        HabitatItem("hab_snail", "Resident snail", "Slow, dependable.", "🐌", 40, HabitatItem.Slot.COMPANION),
        HabitatItem("hab_beetle", "Desk beetle", "Keeps him company on deep work.", "🪲", 40, HabitatItem.Slot.COMPANION)
    )

    fun byId(id: String): HabitatItem? = ALL.find { it.id == id }

    fun bySlot(slot: HabitatItem.Slot): List<HabitatItem> = ALL.filter { it.slot == slot }

    /** How full the room is, as a share of everything buyable. Drives the "your room" progress line. */
    fun completionFraction(ownedIds: Set<String>): Float =
        if (ALL.isEmpty()) 0f else ownedIds.count { byId(it) != null }.toFloat() / ALL.size

    fun describeProgress(ownedIds: Set<String>): String {
        val owned = ownedIds.count { byId(it) != null }
        return when {
            owned == 0 -> "The room is bare. Seeds furnish it."
            owned >= ALL.size -> "Every piece bought. The room is finished."
            else -> "$owned of ${ALL.size} pieces in the room."
        }
    }
}
