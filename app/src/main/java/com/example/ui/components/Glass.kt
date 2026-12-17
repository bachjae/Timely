package com.example.ui.components

import android.os.Build
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.example.ui.theme.TimelyColors
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.Shadow as BackdropShadow
import kotlin.random.Random

/**
 * Two glass materials, both from DESIGN_SPEC §2.
 *
 * - Liquid glass (floating chrome: dock, composer, nav card, lane bar, search, toasts, map
 *   buttons): the screen content is recorded into a [LayerBackdrop] and each panel samples it
 *   through Kyant0's Backdrop library — lens refraction at the rim (Android 13+), blur and
 *   vibrancy (12+), a smoky tint, a specular rim highlight and a soft shadow.
 * - Frosted glass (list cards): a flat tinted fill with grain and a gradient hairline, so long
 *   lists stay calm and cheap to draw.
 */
val LocalBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

@Composable
fun rememberBackdrop(): LayerBackdrop = rememberLayerBackdrop()

/** Marks the content liquid glass samples. Never put a liquid panel inside its own source. */
fun Modifier.backdropSource(backdrop: LayerBackdrop): Modifier = this.layerBackdrop(backdrop)

enum class GlassLevel(
    val fallback: Color,
    val shadowY: Dp,
    val shadowBlur: Dp,
    val shadowAlpha: Float,
    /** Smoky tint over the refracted backdrop: dark enough for white text on any map. */
    val liquidTint: Color,
    val liquidBlur: Dp,
    val refractionHeight: Dp,
    val refractionAmount: Dp
) {
    One(TimelyColors.Glass1Fallback, 2.dp, 8.dp, 0.20f, Color(0x8C101010), 6.dp, 12.dp, 24.dp),
    Two(TimelyColors.Glass2Fallback, 6.dp, 20.dp, 0.32f, Color(0x99101010), 8.dp, 16.dp, 32.dp),
    Three(TimelyColors.Glass3Fallback, 12.dp, 36.dp, 0.44f, Color(0xB3121212), 12.dp, 20.dp, 40.dp)
}

private val strokeBrush = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.24f),
    0.55f to Color.White.copy(alpha = 0.08f),
    1f to Color.White.copy(alpha = 0.14f),
    start = Offset.Zero,
    end = Offset.Infinite
)

private val grain: ImageBitmap by lazy {
    val size = 128
    val random = Random(7)
    val pixels = IntArray(size * size) {
        val v = random.nextInt(256)
        (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    }
    android.graphics.Bitmap.createBitmap(pixels, size, size, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
}
private val grainBrush by lazy { ShaderBrush(ImageShader(grain, TileMode.Repeated, TileMode.Repeated)) }

/**
 * The glass stack. [blur] = true asks for liquid glass (floating chrome that sits outside the
 * backdrop source); otherwise the frosted card material.
 */
fun Modifier.glass(
    shape: Shape,
    level: GlassLevel = GlassLevel.One,
    blur: Boolean = false,
    shadow: Boolean = true
): Modifier = composed {
    val backdrop = LocalBackdrop.current
    if (blur && backdrop != null) {
        liquidGlass(backdrop, shape, level, shadow)
    } else {
        val density = LocalDensity.current
        val hairline = with(density) { 1f.toDp() }
        this
            .then(
                if (shadow) Modifier.dropShadow(
                    shape,
                    androidx.compose.ui.graphics.shadow.Shadow(
                        radius = level.shadowBlur,
                        color = Color.Black.copy(alpha = level.shadowAlpha),
                        offset = DpOffset(0.dp, level.shadowY)
                    )
                ) else Modifier
            )
            .clip(shape)
            .drawBehind {
                drawRect(level.fallback)
                drawRect(grainBrush, alpha = 0.02f)
            }
            .border(hairline, strokeBrush, shape)
    }
}

/** Shader-based effects (refraction, specular highlight). Off only where SkSL isn't available (JVM screenshot tests). */
object LiquidGlassConfig {
    @Volatile var shaders: Boolean = true
}

@Volatile private var refractionSupported = true

/** Liquid glass: refraction + blur + vibrancy, smoky tint, specular rim. */
fun Modifier.liquidGlass(
    backdrop: LayerBackdrop,
    shape: Shape,
    level: GlassLevel = GlassLevel.Two,
    shadow: Boolean = true
): Modifier {
    val canRefract = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    // Without blur the tint must carry legibility on its own.
    val tint = when {
        canBlur -> level.liquidTint
        else -> level.fallback
    }
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            if (LiquidGlassConfig.shaders) vibrancy()
            blur(level.liquidBlur.toPx())
            // A GPU driver that rejects the refraction shader still gets blurred glass.
            if (canRefract && refractionSupported && LiquidGlassConfig.shaders) {
                try {
                    lens(level.refractionHeight.toPx(), level.refractionAmount.toPx(), depthEffect = true)
                } catch (e: IllegalArgumentException) {
                    refractionSupported = false
                }
            }
        },
        highlight = { Highlight(width = 1.dp, alpha = 0.55f, style = if (LiquidGlassConfig.shaders) HighlightStyle.Default else HighlightStyle.Plain) },
        shadow = if (shadow) {
            { BackdropShadow(radius = level.shadowBlur, offset = DpOffset(0.dp, level.shadowY), color = Color.Black.copy(alpha = level.shadowAlpha)) }
        } else null,
        onDrawSurface = {
            drawRect(tint)
            // Top sheen: light catches the upper edge of the glass.
            drawRect(
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.06f),
                    0.45f to Color.Transparent
                )
            )
            drawRect(grainBrush, alpha = 0.015f)
        }
    )
}

/** A plain glass container. */
@Composable
fun GlassSurface(
    shape: Shape,
    modifier: Modifier = Modifier,
    level: GlassLevel = GlassLevel.One,
    blur: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier.glass(shape, level, blur), content = content)
}
