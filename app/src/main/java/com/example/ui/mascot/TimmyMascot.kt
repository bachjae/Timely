package com.example.ui.mascot

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.gamification.HamsterMood

/**
 * Drawable lookups for Timmy's real Gemini-generated flat-vector art
 * (res/drawable-nodpi/timmy_*, feed_*, energy_*, xp_*). Unlike the old pixel-art
 * hamster, this art is meant to render smooth/anti-aliased -- never FilterQuality.None.
 */
object TimmyArt {
    fun forMood(mood: HamsterMood): Int = when (mood) {
        HamsterMood.HUNGRY -> R.drawable.timmy_mood_hungry
        HamsterMood.ANGRY_OVERDUE -> R.drawable.timmy_mood_angry
        HamsterMood.ANXIOUS_OVERLAP -> R.drawable.timmy_mood_anxious
        HamsterMood.FLOW_HAPPY -> R.drawable.timmy_mood_flow
        HamsterMood.WORKING -> R.drawable.timmy_mood_working
        HamsterMood.RESTING -> R.drawable.timmy_mood_resting
    }

    val levelUp = R.drawable.timmy_mood_levelup
    val openMouth = R.drawable.timmy_mood_openmouth
    val chewing = R.drawable.timmy_mood_chewing

    val poseFront = R.drawable.timmy_pose_front
    /** Head-only crop -- reads at icon sizes where the full body turns to mush. */
    val head = R.drawable.timmy_head
    /** Thumbs-up with sparkles -- the warmest greeting pose, used for the welcome screen. */
    val poseFlowHappy = R.drawable.timmy_mood_flow
    val poseThreeQuarter = R.drawable.timmy_pose_34
    val poseSide = R.drawable.timmy_pose_side
    val poseSitting = R.drawable.timmy_pose_sitting
    val poseNeutralSitting = R.drawable.timmy_pose_neutral_sitting

    enum class FeedFrame(val drawableRes: Int) {
        IDLE(R.drawable.feed_seed_idle),
        APPROACH(R.drawable.feed_seed_approach),
        MUNCH(R.drawable.feed_seed_munch),
        HAPPY(R.drawable.feed_seed_happy)
    }

    enum class EnergyGlow(val drawableRes: Int) {
        LOW(R.drawable.energy_charge_low),
        MID(R.drawable.energy_charge_mid),
        FULL(R.drawable.energy_charge_full)
    }

    fun energyGlowFor(energy: Float): EnergyGlow = when {
        energy >= 0.66f -> EnergyGlow.FULL
        energy >= 0.33f -> EnergyGlow.MID
        else -> EnergyGlow.LOW
    }
}

/**
 * Renders one of Timmy's illustrations, smoothly scaled (never pixelated -- this is flat
 * vector art, not pixel art). A gentle idle "breathing" pulse is layered on by default so
 * every static pose reads as alive, per the small-animation direction for this mascot.
 */
@Composable
fun TimmyPortrait(
    drawableRes: Int,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    breathing: Boolean = true
) {
    val scale = if (breathing) {
        val transition = rememberInfiniteTransition(label = "timmy_breathe")
        val s by transition.animateFloat(
            initialValue = 1f,
            targetValue = 1.035f,
            animationSpec = infiniteRepeatable(
                animation = tween(1800, easing = LinearOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "timmy_breathe_scale"
        )
        s
    } else 1f

    Image(
        painter = painterResource(id = drawableRes),
        contentDescription = null,
        modifier = modifier
            .size(size)
            .scale(scale)
    )
}

/** Timmy rendered at his current mood, with the idle breathing animation. */
@Composable
fun TimmyMoodPortrait(
    mood: HamsterMood,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp
) {
    TimmyPortrait(drawableRes = TimmyArt.forMood(mood), modifier = modifier, size = size)
}
