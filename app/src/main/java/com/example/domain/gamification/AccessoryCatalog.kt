package com.example.domain.gamification

enum class AccessorySlot { HEAD, FACE, DESK }

/**
 * A single wardrobe item. [emoji] is a placeholder visual stand-in until the real
 * Gemini-generated accessory art is dropped into res/drawable-nodpi.
 */
data class AccessoryItem(
    val id: String,
    val displayName: String,
    val slot: AccessorySlot,
    val seedPrice: Int,
    val emoji: String
)

/** Static wardrobe catalog. [id] values are stable and persisted in MascotProfileEntity's CSV sets. */
object AccessoryCatalog {
    val all: List<AccessoryItem> = listOf(
        AccessoryItem("acc_glasses_default", "Reading Glasses", AccessorySlot.FACE, 0, "🤓"),
        AccessoryItem("acc_visor_green", "Executive Visor", AccessorySlot.HEAD, 40, "🧢"),
        AccessoryItem("acc_headphones", "Focus Headphones", AccessorySlot.HEAD, 60, "🎧"),
        AccessoryItem("acc_beanie", "Sleek Beanie", AccessorySlot.HEAD, 35, "🧶"),
        AccessoryItem("acc_tophat", "Tiny Top Hat", AccessorySlot.HEAD, 80, "🎩"),
        AccessoryItem("acc_aviators", "Aviators", AccessorySlot.FACE, 45, "🕶️"),
        AccessoryItem("acc_monocle", "Gold Monocle", AccessorySlot.FACE, 90, "🧐"),
        AccessoryItem("acc_coffee_mug", "Steaming Coffee Mug", AccessorySlot.DESK, 25, "☕"),
        AccessoryItem("acc_brass_clock", "Mini Brass Clock", AccessorySlot.DESK, 55, "🕰️"),
        AccessoryItem("acc_cactus", "Mini Cactus", AccessorySlot.DESK, 30, "🌵"),
        AccessoryItem("acc_transit_bag", "Pilot Transit Bag", AccessorySlot.DESK, 50, "💼")
    )

    fun byId(id: String): AccessoryItem? = all.find { it.id == id }

    fun parseIdSet(csv: String): Set<String> = csv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    fun toCsv(ids: Set<String>): String = ids.joinToString(",")
}
