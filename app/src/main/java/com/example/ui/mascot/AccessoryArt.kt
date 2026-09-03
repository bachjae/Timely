package com.example.ui.mascot

import com.example.R
import com.example.domain.gamification.AccessoryCatalog

/** Maps each [AccessoryCatalog] item id to its real Gemini-generated drawable. */
object AccessoryArt {
    private val map: Map<String, Int> = mapOf(
        "acc_glasses_default" to R.drawable.acc_glasses_default,
        "acc_visor_green" to R.drawable.acc_visor_green,
        "acc_headphones" to R.drawable.acc_headphones,
        "acc_beanie" to R.drawable.acc_beanie,
        "acc_tophat" to R.drawable.acc_tophat,
        "acc_aviators" to R.drawable.acc_aviators,
        "acc_monocle" to R.drawable.acc_monocle_gold,
        "acc_coffee_mug" to R.drawable.acc_coffee_mug,
        "acc_brass_clock" to R.drawable.acc_brass_clock,
        "acc_cactus" to R.drawable.acc_mini_cactus,
        "acc_transit_bag" to R.drawable.acc_transit_bag
    )

    fun drawableFor(accessoryId: String): Int? = map[accessoryId]
}
