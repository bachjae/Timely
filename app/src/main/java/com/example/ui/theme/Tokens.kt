package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Greyscale palette. Keep high contrast on cards as well as over the map. */
object TimelyColors {
    val Canvas = Color(0xFF090909)
    val Well = Color(0xFF131313)
    val Solid = Color(0xFF191919)
    val Raised = Color(0xFF2A2A2A)

    val Glass1 = Color(0xCC181818) // 80%
    val Glass2 = Color(0xDB161616) // 86%
    val Glass3 = Color(0xEB1C1C1C) // 92%
    val Glass1Fallback = Color(0xFF181818)
    val Glass2Fallback = Color(0xFF202020)
    val Glass3Fallback = Color(0xFF151515)

    val Scrim = Color(0x99000000)
    val Veil = Color(0xE6101010)

    val TextPrimary = Color(0xFFF7F7F7)
    val TextSecondary = Color(0xFFCCCCCC)
    val TextMuted = Color(0xFFA8A8A8)
    val TextDisabled = Color(0xFF909090)
    val Inverse = Color(0xFF101010)

    val Hairline = Color(0x29FFFFFF) // 16%
    val Divider = Color(0x1AFFFFFF) // 10%
    val Control = Color(0xFF969696)
    val Selected = Color(0x20FFFFFF)
    val Pressed = Color(0x14FFFFFF) // 8%
    val DestructiveFill = Color(0xFF383838)

    val Accent = Color(0xFFFFFFFF)
    val AccentGlow = Color(0x26FFFFFF)

    val LaneInactive = Color(0xFF262626)
    val LaneArrowInactive = Color(0xFFA6A6A6)
    val RingTrack = Color(0xFF353535)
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
