package com.example.ui.mascot

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.Slate700
import com.example.ui.theme.Slate900
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Mascot animation states, backed by real hand-drawn pixel-art frames sliced from
 * `assets/spritesheet.timely` (see [SpriteAtlas]) rather than procedural drawing.
 */
enum class MascotState(val defaultFps: Int) {
    IDLE(3),            // Breathing, blink, paw wave loop
    WORKING(4),         // Clipboard / task-list writing
    FOCUS_TIMER(2),     // Hourglass sand-flip, speed reacts to pause state
    RUNNING_WHEEL(6),   // Exercise wheel, frame chosen by live progress
    TASK_COMPLETE(2),   // Checklist thumbs-up wobble
    TASK_MISSED(1),     // Missed-deadline "X" frown
    CELEBRATION(7),     // Joyful wave / happy-face burst
    RESTING(1)          // Curled-up, eyes-closed wind-down
}

/**
 * Static, non-animated companion icons sliced from the same sprite sheet for use in
 * headers, empty states and dialogs (not part of an animation loop).
 */
enum class HamsterIconType(val drawableRes: Int) {
    ClockMorning(R.drawable.spr_hamster_clock_peach),
    ClockMidday(R.drawable.spr_hamster_clock_white),
    ClockFocus(R.drawable.spr_hamster_clock_blue),
    ClockNight(R.drawable.spr_hamster_clock_night),
    Calendar(R.drawable.spr_hamster_calendar_27),
    Analytics(R.drawable.spr_hamster_icon_analytics),
    Alert(R.drawable.spr_hamster_icon_alert),
    Positive(R.drawable.spr_hamster_icon_positive),
    SyncPhone(R.drawable.spr_hamster_phone_sync_1),
    SyncApps(R.drawable.spr_hamster_phone_apps_1),
    TaskComplete(R.drawable.spr_hamster_task_complete),
    TaskMissed(R.drawable.spr_hamster_task_missed),
    Wave(R.drawable.spr_hamster_idle_wave)
}

/** Process-lifetime cache so each sprite frame is decoded from resources exactly once. */
private object SpriteAtlas {
    private val cache = mutableMapOf<Int, ImageBitmap>()

    fun get(context: android.content.Context, @androidx.annotation.DrawableRes resId: Int): ImageBitmap {
        return cache.getOrPut(resId) {
            val options = BitmapFactory.Options().apply {
                // Decode at native resolution -- no density up/down-scaling that would blur pixel edges.
                inScaled = false
            }
            BitmapFactory.decodeResource(context.resources, resId, options).asImageBitmap()
        }
    }
}

private val wheelStages = listOf(
    R.drawable.spr_hamster_wheel_0,
    R.drawable.spr_hamster_wheel_25,
    R.drawable.spr_hamster_wheel_50,
    R.drawable.spr_hamster_wheel_75,
    R.drawable.spr_hamster_wheel_100
)

private fun wheelFrames(progressPercent: Float): List<Int> {
    val p = progressPercent.coerceIn(0f, 1f)
    val idx = (p * (wheelStages.size - 1)).toInt().coerceIn(0, wheelStages.size - 1)
    return if (idx >= wheelStages.size - 1) {
        listOf(wheelStages.last())
    } else {
        listOf(wheelStages[idx], wheelStages[idx + 1])
    }
}

private fun framesFor(state: MascotState, progressPercent: Float): List<Int> = when (state) {
    MascotState.IDLE -> listOf(
        R.drawable.spr_hamster_idle_1,
        R.drawable.spr_hamster_idle_2,
        R.drawable.spr_hamster_idle_3,
        R.drawable.spr_hamster_idle_talk,
        R.drawable.spr_hamster_idle_wave
    )
    MascotState.WORKING -> listOf(
        R.drawable.spr_hamster_clipboard_1,
        R.drawable.spr_hamster_clipboard_wink,
        R.drawable.spr_hamster_clipboard_2
    )
    MascotState.FOCUS_TIMER -> listOf(
        R.drawable.spr_hamster_hourglass_1,
        R.drawable.spr_hamster_hourglass_2
    )
    MascotState.RUNNING_WHEEL -> wheelFrames(progressPercent)
    MascotState.TASK_COMPLETE -> listOf(
        R.drawable.spr_hamster_task_complete,
        R.drawable.spr_hamster_face_happy
    )
    MascotState.TASK_MISSED -> listOf(
        R.drawable.spr_hamster_task_missed,
        R.drawable.spr_hamster_face_shocked
    )
    MascotState.CELEBRATION -> listOf(
        R.drawable.spr_hamster_idle_wave,
        R.drawable.spr_hamster_face_happy,
        R.drawable.spr_hamster_face_laugh,
        R.drawable.spr_hamster_cheer_front
    )
    MascotState.RESTING -> listOf(
        R.drawable.spr_hamster_resting,
        R.drawable.spr_hamster_face_soft
    )
}

/** Draws [bitmap] nearest-neighbor scaled, aspect-fit, anchored to the bottom-center of the box. */
private fun DrawScope.drawSpriteFitBottom(bitmap: ImageBitmap) {
    val srcW = bitmap.width.toFloat()
    val srcH = bitmap.height.toFloat()
    if (srcW <= 0f || srcH <= 0f) return
    val scale = minOf(size.width / srcW, size.height / srcH)
    val dstW = (srcW * scale).toInt().coerceAtLeast(1)
    val dstH = (srcH * scale).toInt().coerceAtLeast(1)
    val dstX = ((size.width - dstW) / 2f).toInt()
    val dstY = (size.height - dstH).toInt()
    drawImage(
        image = bitmap,
        dstOffset = IntOffset(dstX, dstY),
        dstSize = IntSize(dstW, dstH),
        // Nearest-neighbor: keeps individual pixel edges crisp instead of a blurred bilinear upscale.
        filterQuality = FilterQuality.None
    )
}

/**
 * Pixel-perfect sprite engine: cycles real hand-drawn frames sliced from the sprite sheet.
 * Renders via [Canvas] + [DrawScope.drawImage] with [FilterQuality.None] so scaling never
 * blurs the pixel art, regardless of display density.
 */
@Composable
fun HamsterMascot(
    state: MascotState,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    progressPercent: Float = 0f,
    isPaused: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val frameIds = remember(state, progressPercent) { framesFor(state, progressPercent) }
    var frameIndex by remember(state) { mutableIntStateOf(0) }

    LaunchedEffect(state, frameIds, isPaused) {
        if (frameIds.size <= 1 || isPaused) return@LaunchedEffect
        val intervalMs = (1000L / state.defaultFps).coerceAtLeast(60L)
        while (true) {
            delay(intervalMs)
            frameIndex = (frameIndex + 1) % frameIds.size
        }
    }

    val safeIndex = frameIndex.coerceIn(0, frameIds.lastIndex)
    val resId = frameIds[safeIndex]
    val bitmap = remember(resId) { SpriteAtlas.get(context, resId) }

    val clickModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null
        ) { onClick() }
    } else Modifier

    Canvas(
        modifier = modifier
            .size(size)
            .then(clickModifier)
            .testTag("mascot_sprite_${state.name.lowercase()}")
    ) {
        drawSpriteFitBottom(bitmap)
    }
}

/**
 * A single static companion icon (clock, calendar, chart, alert, sync...) for headers,
 * empty states and dialogs -- same crisp nearest-neighbor rendering, no animation loop.
 */
@Composable
fun HamsterIcon(
    icon: HamsterIconType,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    val context = LocalContext.current
    val bitmap = remember(icon) { SpriteAtlas.get(context, icon.drawableRes) }
    Canvas(
        modifier = modifier
            .size(size)
            .testTag("mascot_icon_${icon.name.lowercase()}")
    ) {
        drawSpriteFitBottom(bitmap)
    }
}

/**
 * Top Mascot Companion Widget for the Today Screen:
 * Solves the ugly header flaws from the screenshot by providing:
 * 1. An expressive, animated hamster mascot
 * 2. Conversational encouragement & dynamic status
 * 3. Daily hamster-wheel momentum meter
 * 4. Micro-interaction tap celebration
 */
@Composable
fun MascotCompanionCard(
    completedCount: Int,
    totalCount: Int,
    currentFocusTask: String?,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    var temporaryCelebration by remember { mutableStateOf(false) }

    // Derive active mascot state
    val mascotState = when {
        temporaryCelebration -> MascotState.CELEBRATION
        totalCount > 0 && completedCount == totalCount -> MascotState.TASK_COMPLETE
        !currentFocusTask.isNullOrBlank() -> MascotState.RUNNING_WHEEL
        completedCount > 0 -> MascotState.IDLE
        else -> MascotState.IDLE
    }

    val progress = if (totalCount > 0) completedCount.toFloat() / totalCount.toFloat() else 0f
    val progressPercent = (progress * 100).toInt()

    val quoteText = when {
        totalCount == 0 -> "All clear! Add blocks to get rolling 🐹"
        completedCount == totalCount -> "All $totalCount blocks finished! Amazing job! 🏆"
        completedCount == 0 -> "Let's build momentum! Tap a block to begin."
        progressPercent >= 75 -> "75% conquered! Home stretch sprint! ⚡"
        progressPercent >= 50 -> "Halfway mark reached! You're crushing it! 🔥"
        else -> "$completedCount of $totalCount blocks done. Keep the wheel turning!"
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .testTag("mascot_companion_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFFFFFBEB) // Warm honey-cream surface
        ),
        border = BorderStroke(1.dp, Color(0xFFFDE68A)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Mascot Sprite with interactive cheer tap
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(1.dp, Color(0xFFFDE68A), CircleShape)
                    .clickable {
                        coroutineScope.launch {
                            temporaryCelebration = true
                            delay(2200L)
                            temporaryCelebration = false
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                HamsterMascot(
                    state = mascotState,
                    size = 52.dp,
                    progressPercent = progress
                )
            }

            // Companion Dialogue & Motivation
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Hammy Companion",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        ),
                        color = AccentAmber
                    )
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = Color(0xFFFEF3C7)
                    ) {
                        Text(
                            text = if (!currentFocusTask.isNullOrBlank()) "FOCUS MODE" else "$progressPercent% MOMENTUM",
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp
                            ),
                            color = AccentAmber
                        )
                    }
                }

                Text(
                    text = quoteText,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    ),
                    color = Slate900,
                    lineHeight = 17.sp
                )

                // Mini Progress Track
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .weight(1f)
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = AccentEmerald,
                        trackColor = Color(0xFFE2E8F0),
                    )

                    Text(
                        text = "$completedCount/$totalCount",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        ),
                        color = Slate700
                    )
                }
            }
        }
    }
}
