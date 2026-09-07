package com.example.domain.gamification

enum class AccessorySlot { HEAD, FACE, DESK }

/**
 * A single wardrobe item.
 *
 * Priced in *golden* seeds. Cosmetics and the day-to-day economy have to be separate purses:
 * while a hat cost ordinary seeds, every purchase was a decision to go without a streak freeze
 * tomorrow, which makes buying one feel like a mistake rather than a reward.
 *
 * [emoji] is the picker's stand-in; the worn art is looked up separately by id.
 */
data class AccessoryItem(
    val id: String,
    val displayName: String,
    val slot: AccessorySlot,
    val goldenPrice: Int,
    val emoji: String
)

/** Static wardrobe catalog. [id] values are stable and persisted in MascotProfileEntity's CSV sets. */
object AccessoryCatalog {
    val all: List<AccessoryItem> = listOf(
        // Golden seeds arrive a few at a time from badges and cleared days, so these are single
        // digits rather than the dozens the old ordinary-seed prices used.
        AccessoryItem("acc_glasses_default", "Reading Glasses", AccessorySlot.FACE, 0, "🤓"),
        AccessoryItem("acc_coffee_mug", "Steaming Coffee Mug", AccessorySlot.DESK, 2, "☕"),
        AccessoryItem("acc_cactus", "Mini Cactus", AccessorySlot.DESK, 3, "🌵"),
        AccessoryItem("acc_beanie", "Sleek Beanie", AccessorySlot.HEAD, 3, "🧶"),
        AccessoryItem("acc_visor_green", "Executive Visor", AccessorySlot.HEAD, 4, "🧢"),
        AccessoryItem("acc_aviators", "Aviators", AccessorySlot.FACE, 4, "🕶️"),
        AccessoryItem("acc_transit_bag", "Pilot Transit Bag", AccessorySlot.DESK, 5, "💼"),
        AccessoryItem("acc_brass_clock", "Mini Brass Clock", AccessorySlot.DESK, 5, "🕰️"),
        AccessoryItem("acc_headphones", "Focus Headphones", AccessorySlot.HEAD, 6, "🎧"),
        AccessoryItem("acc_tophat", "Tiny Top Hat", AccessorySlot.HEAD, 8, "🎩"),
        AccessoryItem("acc_monocle", "Gold Monocle", AccessorySlot.FACE, 10, "🧐")
    )

    fun byId(id: String): AccessoryItem? = all.find { it.id == id }

    fun parseIdSet(csv: String): Set<String> = csv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    fun toCsv(ids: Set<String>): String = ids.joinToString(",")
}
