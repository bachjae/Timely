package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Colour tokens from docs/design/DESIGN_SPEC.md §2. Greyscale; blue is reserved for direction. */
object TimelyColors {
    val Canvas = Color(0xFF0B0B0B)
    val Well = Color(0xFF101010)
    val Solid = Color(0xFF181818)
    val Raised = Color(0xFF252525)

    val Glass1 = Color(0xCC181818) // 80%
    val Glass2 = Color(0xDB161616) // 86%
    val Glass3 = Color(0xEB1C1C1C) // 92%
    val Glass1Fallback = Color(0xF0181818) // 94%
    val Glass2Fallback = Color(0xF2161616) // 95%
    val Glass3Fallback = Color(0xF71C1C1C) // 97%

    val Scrim = Color(0x99000000)
    val Veil = Color(0xE6101010)

    val TextPrimary = Color(0xFFF8F8F8)
    val TextSecondary = Color(0xFFCECECE)
    val TextMuted = Color(0xFFB4B4B4)
    val TextDisabled = Color(0xFF828282)
    val Inverse = Color(0xFF101010)

    val Hairline = Color(0x29FFFFFF) // 16%
    val Divider = Color(0x1AFFFFFF) // 10%
    val Control = Color(0xFF969696)
    val Selected = Color(0x1FFFFFFF) // 12%
    val Pressed = Color(0x14FFFFFF) // 8%
    val DestructiveFill = Color(0xFF383838)

    val Accent = Color(0xFF4FB3FF)
    val AccentGlow = Color(0x3D4FB3FF) // 24%

    val LaneInactive = Color(0xFF262626)
    val LaneArrowInactive = Color(0xFFA6A6A6)
    val RingTrack = Color(0xFF666666)
}

object Radii {
    val Small = 8.dp
    val Field = 12.dp
    val Button = 16.dp
    val Card = 20.dp
    val Dock = 24.dp
    val Modal = 28.dp
    val Navigation = 32.dp
}

object Space {
    val xxs = 2.dp
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val x3 = 32.dp
    val x4 = 40.dp
    val x5 = 48.dp
    val x6 = 64.dp
    val Gutter = 20.dp
}
