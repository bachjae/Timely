package com.example.ui.mascot

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.AccentIndigo
import com.example.ui.theme.BorderCrisp
import com.example.ui.theme.Slate100
import com.example.ui.theme.Slate200
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate500
import com.example.ui.theme.Slate700
import com.example.ui.theme.Slate900
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/**
 * Mascot animation states corresponding to the attached sprite sheets.
 */
enum class MascotState(val defaultFps: Int, val frameCount: Int) {
    IDLE(defaultFps = 6, frameCount = 4),          // Standing, breathing, cute paw wave
    WORKING(defaultFps = 8, frameCount = 4),       // Typing on tablet / holding hourglass
    RUNNING_WHEEL(defaultFps = 12, frameCount = 4),// Running inside wheel with progress
    TASK_COMPLETE(defaultFps = 8, frameCount = 4), // Checklist thumbs up, green check, wink
    CELEBRATION(defaultFps = 10, frameCount = 4),  // Joyful jump with star confetti
    RESTING(defaultFps = 4, frameCount = 4)        // Cozy night wind-down
}

/**
 * Pixel Art Palette extracted directly from the attached mascot sprite sheet.
 */
object MascotPalette {
    val Outline = Color(0xFF2A1608)       // Crisp 16-bit dark outline
    val FurPrimary = Color(0xFFE89346)    // Warm golden-honey coat
    val FurShading = Color(0xFFC47124)    // Shadow accent
    val FurHighlight = Color(0xFFF9C378)  // Highlight fur
    val FurTummy = Color(0xFFFFFBEB)      // Warm cream belly & paws
    val BlushPink = Color(0xFFFDA4AF)     // Cheeks & inner ear
    val EarInner = Color(0xFFF472B6)      // Deep pink inner ear
    val EyeDark = Color(0xFF1E0D04)       // Glossy dark eyes
    val EyeHighlight = Color(0xFFFFFFFF)  // Sparkle catchlight
    val EmeraldCheck = Color(0xFF10B981)  // Task complete badge
    val TabletBlue = Color(0xFF38BDF8)    // Glowing work tablet
    val WheelGray = Color(0xFF64748B)     // Exercise wheel frame
    val StarGold = Color(0xFFF59E0B)      // Celebration confetti
}

/**
 * Pixel-perfect Canvas sprite engine that scales without blur (pixelated).
 */
@Composable
fun HamsterMascot(
    state: MascotState,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    progressPercent: Float = 0f,
    onClick: (() -> Unit)? = null
) {
    var currentFrame by remember { mutableIntStateOf(0) }

    // Tick frame counter based on the state's exact FPS
    LaunchedEffect(state) {
        val intervalMs = (1000L / state.defaultFps).coerceAtLeast(40L)
        while (true) {
            delay(intervalMs)
            currentFrame = (currentFrame + 1) % state.frameCount
        }
    }

    val clickModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null
        ) { onClick() }
    } else Modifier

    Box(
        modifier = modifier
            .size(size)
            .then(clickModifier)
            .testTag("mascot_sprite_${state.name.lowercase()}"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            when (state) {
                MascotState.IDLE -> drawIdleHamster(currentFrame)
                MascotState.WORKING -> drawWorkingHamster(currentFrame)
                MascotState.RUNNING_WHEEL -> drawRunningWheelHamster(currentFrame, progressPercent)
                MascotState.TASK_COMPLETE -> drawCompletedHamster(currentFrame)
                MascotState.CELEBRATION -> drawCelebrationHamster(currentFrame)
                MascotState.RESTING -> drawRestingHamster(currentFrame)
            }
        }
    }
}

/**
 * Renders IDLE frame (Breathing, blinking, paw wave).
 */
private fun DrawScope.drawIdleHamster(frame: Int) {
    val pixelSize = size.width / 24f
    val breathOffset = if (frame % 2 == 1) -0.5f else 0f
    val isBlinking = frame == 2
    val isWaving = frame == 3

    // 1. Ears
    drawPixelRect(4, 3, 4, 4, MascotPalette.Outline, pixelSize, 0f, breathOffset)
    drawPixelRect(5, 4, 2, 2, MascotPalette.BlushPink, pixelSize, 0f, breathOffset)

    drawPixelRect(16, 3, 4, 4, MascotPalette.Outline, pixelSize, 0f, breathOffset)
    drawPixelRect(17, 4, 2, 2, MascotPalette.BlushPink, pixelSize, 0f, breathOffset)

    // 2. Head & Body Silhouette
    drawPixelRect(5, 6, 14, 13, MascotPalette.Outline, pixelSize, 0f, breathOffset)
    drawPixelRect(6, 7, 12, 11, MascotPalette.FurPrimary, pixelSize, 0f, breathOffset)
    drawPixelRect(7, 7, 10, 2, MascotPalette.FurHighlight, pixelSize, 0f, breathOffset)

    // 3. Cheeks (Rosy blush)
    drawPixelRect(6, 12, 3, 2, MascotPalette.BlushPink, pixelSize, 0f, breathOffset)
    drawPixelRect(15, 12, 3, 2, MascotPalette.BlushPink, pixelSize, 0f, breathOffset)

    // 4. White Tummy & Snout
    drawPixelRect(9, 10, 6, 4, MascotPalette.FurTummy, pixelSize, 0f, breathOffset)
    drawPixelRect(8, 14, 8, 4, MascotPalette.FurTummy, pixelSize, 0f, breathOffset)

    // 5. Cute Nose & Mouth
    drawPixelRect(11, 11, 2, 1, MascotPalette.Outline, pixelSize, 0f, breathOffset)

    // 6. Eyes (Open or Blink)
    if (isBlinking) {
        drawPixelRect(8, 10, 3, 1, MascotPalette.EyeDark, pixelSize, 0f, breathOffset)
        drawPixelRect(13, 10, 3, 1, MascotPalette.EyeDark, pixelSize, 0f, breathOffset)
    } else {
        drawPixelRect(8, 9, 3, 3, MascotPalette.EyeDark, pixelSize, 0f, breathOffset)
        drawPixelRect(9, 9, 1, 1, MascotPalette.EyeHighlight, pixelSize, 0f, breathOffset)

        drawPixelRect(13, 9, 3, 3, MascotPalette.EyeDark, pixelSize, 0f, breathOffset)
        drawPixelRect(14, 9, 1, 1, MascotPalette.EyeHighlight, pixelSize, 0f, breathOffset)
    }

    // 7. Paws (Waving right paw if frame == 3)
    drawPixelRect(7, 14, 2, 2, MascotPalette.FurTummy, pixelSize, 0f, breathOffset)
    if (isWaving) {
        drawPixelRect(18, 9, 3, 3, MascotPalette.Outline, pixelSize)
        drawPixelRect(19, 10, 2, 2, MascotPalette.FurTummy, pixelSize)
    } else {
        drawPixelRect(15, 14, 2, 2, MascotPalette.FurTummy, pixelSize, 0f, breathOffset)
    }

    // 8. Feet
    drawPixelRect(7, 19, 3, 2, MascotPalette.FurShading, pixelSize)
    drawPixelRect(14, 19, 3, 2, MascotPalette.FurShading, pixelSize)
}

/**
 * Renders WORKING frame (Holding tablet, screen glowing, deep focus).
 */
private fun DrawScope.drawWorkingHamster(frame: Int) {
    val pixelSize = size.width / 24f
    val bounce = if (frame % 2 == 1) 0.5f else 0f

    // Ears
    drawPixelRect(4, 4, 4, 4, MascotPalette.Outline, pixelSize, 0f, bounce)
    drawPixelRect(5, 5, 2, 2, MascotPalette.BlushPink, pixelSize, 0f, bounce)
    drawPixelRect(16, 4, 4, 4, MascotPalette.Outline, pixelSize, 0f, bounce)
    drawPixelRect(17, 5, 2, 2, MascotPalette.BlushPink, pixelSize, 0f, bounce)

    // Body
    drawPixelRect(5, 7, 14, 12, MascotPalette.Outline, pixelSize, 0f, bounce)
    drawPixelRect(6, 8, 12, 10, MascotPalette.FurPrimary, pixelSize, 0f, bounce)

    // Rosy cheeks
    drawPixelRect(6, 12, 3, 2, MascotPalette.BlushPink, pixelSize, 0f, bounce)
    drawPixelRect(15, 12, 3, 2, MascotPalette.BlushPink, pixelSize, 0f, bounce)

    // Focused squint eyes
    drawPixelRect(8, 10, 3, 2, MascotPalette.EyeDark, pixelSize, 0f, bounce)
    drawPixelRect(13, 10, 3, 2, MascotPalette.EyeDark, pixelSize, 0f, bounce)

    // Work Tablet (glowing screen with interactive cursor/text lines)
    val tabletY = 13 + bounce
    drawPixelRect(7, tabletY.toInt(), 10, 6, MascotPalette.Outline, pixelSize)
    drawPixelRect(8, (tabletY + 1).toInt(), 8, 4, MascotPalette.TabletBlue, pixelSize)
    // Typing lines inside tablet
    val cursorX = 9 + (frame % 3)
    drawPixelRect(cursorX, (tabletY + 2).toInt(), 2, 1, Color.White, pixelSize)

    // Paws holding tablet
    drawPixelRect(6, (tabletY + 2).toInt(), 2, 2, MascotPalette.FurTummy, pixelSize)
    drawPixelRect(16, (tabletY + 2).toInt(), 2, 2, MascotPalette.FurTummy, pixelSize)

    // Feet
    drawPixelRect(7, 20, 3, 2, MascotPalette.FurShading, pixelSize)
    drawPixelRect(14, 20, 3, 2, MascotPalette.FurShading, pixelSize)
}

/**
 * Renders RUNNING WHEEL frame (Hamster running inside wheel with progress bar beneath).
 */
private fun DrawScope.drawRunningWheelHamster(frame: Int, progressPercent: Float) {
    val center = Offset(size.width / 2f, (size.height / 2f) - 3.dp.toPx())
    val radius = size.width * 0.42f

    // 1. Wheel Outer Ring
    drawCircle(
        color = MascotPalette.WheelGray,
        radius = radius,
        center = center,
        style = Stroke(width = 2.5.dp.toPx())
    )

    // 2. Wheel Spokes (Rotating with animation frame)
    val spokeAngle = (frame * 30f) * (Math.PI / 180f).toFloat()
    for (i in 0 until 4) {
        val angle = spokeAngle + (i * Math.PI / 2f).toFloat()
        val x = center.x + radius * cos(angle)
        val y = center.y + radius * sin(angle)
        drawLine(
            color = MascotPalette.WheelGray.copy(alpha = 0.5f),
            start = center,
            end = Offset(x, y),
            strokeWidth = 1.5.dp.toPx()
        )
    }

    // 3. Hamster Running Profile inside wheel
    val pixelSize = size.width / 26f
    val legStride = if (frame % 2 == 0) 1f else -1f

    // Hamster body
    val bodyX = 8
    val bodyY = 10
    drawPixelRect(bodyX, bodyY, 9, 7, MascotPalette.Outline, pixelSize)
    drawPixelRect(bodyX + 1, bodyY + 1, 7, 5, MascotPalette.FurPrimary, pixelSize)
    drawPixelRect(bodyX + 1, bodyY + 3, 4, 3, MascotPalette.FurTummy, pixelSize)

    // Ear
    drawPixelRect(bodyX + 2, bodyY - 2, 3, 3, MascotPalette.Outline, pixelSize)
    drawPixelRect(bodyX + 3, bodyY - 1, 1, 1, MascotPalette.BlushPink, pixelSize)

    // Determined running eye & cheek
    drawPixelRect(bodyX + 6, bodyY + 2, 2, 2, MascotPalette.EyeDark, pixelSize)
    drawPixelRect(bodyX + 7, bodyY + 2, 1, 1, Color.White, pixelSize)
    drawPixelRect(bodyX + 5, bodyY + 3, 2, 1, MascotPalette.BlushPink, pixelSize)

    // Front & Back Running Legs
    val frontLegX = (bodyX + 6 + legStride).toInt()
    drawPixelRect(frontLegX, bodyY + 6, 2, 2, MascotPalette.FurTummy, pixelSize)
    val backLegX = (bodyX + 1 - legStride).toInt()
    drawPixelRect(backLegX, bodyY + 6, 2, 2, MascotPalette.FurShading, pixelSize)

    // 4. Progress bar beneath wheel (from attached sprite sheet!)
    val barY = size.height - 4.dp.toPx()
    val barWidth = size.width * 0.8f
    val barLeft = (size.width - barWidth) / 2f

    // Background track
    drawRoundRect(
        color = Slate200,
        topLeft = Offset(barLeft, barY),
        size = Size(barWidth, 3.dp.toPx()),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx())
    )
    // Active progress
    val filledWidth = (barWidth * progressPercent.coerceIn(0f, 1f)).coerceAtLeast(3.dp.toPx())
    drawRoundRect(
        color = AccentEmerald,
        topLeft = Offset(barLeft, barY),
        size = Size(filledWidth, 3.dp.toPx()),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx())
    )
}

/**
 * Renders TASK_COMPLETE frame (Hamster holding checklist with green checkmark and wink).
 */
private fun DrawScope.drawCompletedHamster(frame: Int) {
    val pixelSize = size.width / 24f

    // Ears
    drawPixelRect(4, 3, 4, 4, MascotPalette.Outline, pixelSize)
    drawPixelRect(5, 4, 2, 2, MascotPalette.BlushPink, pixelSize)
    drawPixelRect(16, 3, 4, 4, MascotPalette.Outline, pixelSize)
    drawPixelRect(17, 4, 2, 2, MascotPalette.BlushPink, pixelSize)

    // Head/Body
    drawPixelRect(5, 6, 14, 13, MascotPalette.Outline, pixelSize)
    drawPixelRect(6, 7, 12, 11, MascotPalette.FurPrimary, pixelSize)
    drawPixelRect(6, 12, 3, 2, MascotPalette.BlushPink, pixelSize)
    drawPixelRect(15, 12, 3, 2, MascotPalette.BlushPink, pixelSize)
    drawPixelRect(9, 10, 6, 4, MascotPalette.FurTummy, pixelSize)

    // Winking eye (right eye closed, left eye open)
    drawPixelRect(8, 9, 3, 3, MascotPalette.EyeDark, pixelSize)
    drawPixelRect(9, 9, 1, 1, Color.White, pixelSize)
    drawPixelRect(13, 10, 3, 1, MascotPalette.EyeDark, pixelSize) // wink line

    // Holding Checklist on the left
    drawPixelRect(2, 10, 6, 8, MascotPalette.Outline, pixelSize)
    drawPixelRect(3, 11, 4, 6, Color.White, pixelSize)
    // Green checkmark on checklist
    drawPixelRect(4, 13, 1, 2, MascotPalette.EmeraldCheck, pixelSize)
    drawPixelRect(5, 14, 1, 1, MascotPalette.EmeraldCheck, pixelSize)
    drawPixelRect(6, 12, 1, 2, MascotPalette.EmeraldCheck, pixelSize)

    // Right Thumbs Up Paw
    drawPixelRect(17, 11, 3, 3, MascotPalette.Outline, pixelSize)
    drawPixelRect(18, 12, 2, 2, MascotPalette.FurTummy, pixelSize)

    // Feet
    drawPixelRect(7, 19, 3, 2, MascotPalette.FurShading, pixelSize)
    drawPixelRect(14, 19, 3, 2, MascotPalette.FurShading, pixelSize)
}

/**
 * Renders CELEBRATION frame (Joyful jump, paws up, floating star particles).
 */
private fun DrawScope.drawCelebrationHamster(frame: Int) {
    val pixelSize = size.width / 24f
    val jumpOffset = if (frame % 2 == 1) -2f else 0f

    // Floating celebration stars
    if (frame % 2 == 1) {
        drawPixelRect(2, 4, 2, 2, MascotPalette.StarGold, pixelSize)
        drawPixelRect(20, 5, 2, 2, MascotPalette.EmeraldCheck, pixelSize)
        drawPixelRect(12, 1, 2, 2, MascotPalette.StarGold, pixelSize)
    }

    // Ears
    drawPixelRect(4, 3, 4, 4, MascotPalette.Outline, pixelSize, 0f, jumpOffset)
    drawPixelRect(5, 4, 2, 2, MascotPalette.BlushPink, pixelSize, 0f, jumpOffset)
    drawPixelRect(16, 3, 4, 4, MascotPalette.Outline, pixelSize, 0f, jumpOffset)
    drawPixelRect(17, 4, 2, 2, MascotPalette.BlushPink, pixelSize, 0f, jumpOffset)

    // Body
    drawPixelRect(5, 6, 14, 12, MascotPalette.Outline, pixelSize, 0f, jumpOffset)
    drawPixelRect(6, 7, 12, 10, MascotPalette.FurPrimary, pixelSize, 0f, jumpOffset)

    // Rosy cheeks
    drawPixelRect(6, 11, 3, 2, MascotPalette.BlushPink, pixelSize, 0f, jumpOffset)
    drawPixelRect(15, 11, 3, 2, MascotPalette.BlushPink, pixelSize, 0f, jumpOffset)

    // Big happy laughing eyes ^_^
    drawPixelRect(8, 9, 3, 1, MascotPalette.EyeDark, pixelSize, 0f, jumpOffset)
    drawPixelRect(7, 10, 1, 1, MascotPalette.EyeDark, pixelSize, 0f, jumpOffset)
    drawPixelRect(10, 10, 1, 1, MascotPalette.EyeDark, pixelSize, 0f, jumpOffset)

    drawPixelRect(13, 9, 3, 1, MascotPalette.EyeDark, pixelSize, 0f, jumpOffset)
    drawPixelRect(12, 10, 1, 1, MascotPalette.EyeDark, pixelSize, 0f, jumpOffset)
    drawPixelRect(15, 10, 1, 1, MascotPalette.EyeDark, pixelSize, 0f, jumpOffset)

    // Happy open mouth
    drawPixelRect(11, 12, 2, 2, MascotPalette.BlushPink, pixelSize, 0f, jumpOffset)

    // Both paws up in celebration!
    drawPixelRect(3, 8, 3, 3, MascotPalette.Outline, pixelSize, 0f, jumpOffset)
    drawPixelRect(4, 9, 2, 2, MascotPalette.FurTummy, pixelSize, 0f, jumpOffset)

    drawPixelRect(18, 8, 3, 3, MascotPalette.Outline, pixelSize, 0f, jumpOffset)
    drawPixelRect(18, 9, 2, 2, MascotPalette.FurTummy, pixelSize, 0f, jumpOffset)

    // Feet off ground
    drawPixelRect(7, 18, 3, 2, MascotPalette.FurShading, pixelSize, 0f, jumpOffset)
    drawPixelRect(14, 18, 3, 2, MascotPalette.FurShading, pixelSize, 0f, jumpOffset)
}

/**
 * Renders RESTING frame (Evening snooze, peaceful sleep Zzz).
 */
private fun DrawScope.drawRestingHamster(frame: Int) {
    val pixelSize = size.width / 24f

    // Ears
    drawPixelRect(4, 6, 4, 3, MascotPalette.Outline, pixelSize)
    drawPixelRect(16, 6, 4, 3, MascotPalette.Outline, pixelSize)

    // Curled round body
    drawPixelRect(5, 8, 14, 11, MascotPalette.Outline, pixelSize)
    drawPixelRect(6, 9, 12, 9, MascotPalette.FurPrimary, pixelSize)
    drawPixelRect(8, 12, 8, 5, MascotPalette.FurTummy, pixelSize)
    drawPixelRect(6, 12, 3, 2, MascotPalette.BlushPink, pixelSize)

    // Closed sleepy eyes
    drawPixelRect(8, 11, 3, 1, MascotPalette.EyeDark, pixelSize)
    drawPixelRect(13, 11, 3, 1, MascotPalette.EyeDark, pixelSize)

    // Zzz indicator
    if (frame % 2 == 1) {
        drawPixelRect(18, 4, 3, 1, MascotPalette.WheelGray, pixelSize)
        drawPixelRect(19, 5, 1, 1, MascotPalette.WheelGray, pixelSize)
        drawPixelRect(18, 6, 3, 1, MascotPalette.WheelGray, pixelSize)
    }
}

/**
 * Helper to draw an integer-aligned pixel block on the canvas with optional offset.
 */
private fun DrawScope.drawPixelRect(
    gridX: Int,
    gridY: Int,
    gridW: Int,
    gridH: Int,
    color: Color,
    pixelSize: Float,
    offsetX: Float = 0f,
    offsetY: Float = 0f
) {
    drawRect(
        color = color,
        topLeft = Offset((gridX + offsetX) * pixelSize, (gridY + offsetY) * pixelSize),
        size = Size(gridW * pixelSize, gridH * pixelSize)
    )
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
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("mascot_companion_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFFFFFBEB) // Warm honey-cream surface
        ),
        border = BorderStroke(1.dp, Color(0xFFFDE68A)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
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
                    size = 50.dp,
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
