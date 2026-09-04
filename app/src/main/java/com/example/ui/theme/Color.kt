package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// =========================================================================
// Cool-neutral + periwinkle design system (Timmy redesign, v2)
// Cream/warm tones retired in favor of a cool-neutral canvas with a single
// periwinkle hero accent and full-pastel category fills. Light mode only
// for this pass -- dark mode is a deliberate follow-up, not attempted here.
// =========================================================================

// 1. Primary Neutrals (cool, slightly blue-violet biased -- never pure gray)
val Slate900 = Color(0xFF1C1E2E) // Ink -- primary text, buttons, nav
val Slate800 = Color(0xFF2A2C40)
val Slate700 = Color(0xFF3D3F58)
val Slate600 = Color(0xFF52546F)
val Slate500 = Color(0xFF6B6F86) // Secondary text
val Slate400 = Color(0xFF9EA1B5) // Faint text, placeholders, timestamps
val Slate300 = Color(0xFFC3C5D6)
val Slate200 = Color(0xFFE7E8F2) // Crisp 1.dp borders
val Slate100 = Color(0xFFF0F1F9) // Neutral pill/badge fills
val Slate50 = Color(0xFFF5F6FB)  // Cool-neutral app canvas

// Crisp 8-10% opacity border on light backgrounds
val BorderSubtle = Color(0x1A1C1E2E)
val BorderCrisp = Color(0xFFE7E8F2)

// 2. Pastel Category Accents (full-fill task cards; ink colors keep WCAG AA+ contrast)
// Periwinkle: primary brand accent & Deep Work
val AccentIndigo = Color(0xFF6E64F0)
val AccentIndigoBg = Color(0xFFE9E3FB)
val AccentIndigoBorder = Color(0xFFC9BEF5)

// Sage: Health, Exercise & Completed
val AccentEmerald = Color(0xFF2C6B3F)
val AccentEmeraldBg = Color(0xFFDDEFE0)
val AccentEmeraldBorder = Color(0xFFBFE2C6)

// Peach: Essential, Urgent & Deadlines
val AccentAmber = Color(0xFF95531E)
val AccentAmberBg = Color(0xFFFBE3D3)
val AccentAmberBorder = Color(0xFFF3C8A6)

// Sky: Collaborative Work & Meetings
val AccentSky = Color(0xFF25588F)
val AccentSkyBg = Color(0xFFDCEAFC)
val AccentSkyBorder = Color(0xFFB7D4F7)

// Blush: Personal, Relationship & Evening Routines
val AccentViolet = Color(0xFF9B3A56)
val AccentVioletBg = Color(0xFFFCE1E8)
val AccentVioletBorder = Color(0xFFF7C2D3)

// Rose: High Priority & Critical alerts
val AccentRose = Color(0xFFD6295A)
val AccentRoseBg = Color(0xFFFCE1E8)
val AccentRoseBorder = Color(0xFFF5B9CB)

// 3. Canvas Foundation Tokens
val BackgroundLight = Slate50            // Cool-neutral page canvas
val SurfaceLight = Color(0xFFFFFFFF)     // Card surfaces -- soft shadow, no border
val SurfaceVariantLight = Slate100
val TextPrimaryLight = Slate900
val TextSecondaryLight = Slate500
val TextMutedLight = Slate400
val OutlineLight = Slate200
val DividerSubtle = Slate200

// 4. Dark Mode Foundation Tokens -- deliberately not styled this pass (light-only MVP);
// left as a plausible dark companion so the app doesn't break if ever toggled.
val BackgroundDark = Color(0xFF15161F)
val SurfaceDark = Color(0xFF1F2030)
val SurfaceVariantDark = Color(0xFF2B2C40)
val TextPrimaryDark = Color(0xFFEFEFF7)
val TextSecondaryDark = Color(0xFF9C9EB3)
val TextMutedDark = Color(0xFF6B6D82)
val OutlineDark = Color(0xFF34364A)

// 5. Semantic Color Lookups
fun getCategoryAccentColor(category: String): Color {
    return when (category.lowercase()) {
        "deep work", "deep" -> AccentIndigo
        "health", "exercise", "wellness" -> AccentEmerald
        "essential", "urgent", "deadline" -> AccentAmber
        "work", "collab", "meeting" -> AccentSky
        "personal", "routine", "home", "relationship" -> AccentViolet
        else -> AccentSlate
    }
}

fun getCategoryBackgroundColor(category: String): Color {
    return when (category.lowercase()) {
        "deep work", "deep" -> AccentIndigoBg
        "health", "exercise", "wellness" -> AccentEmeraldBg
        "essential", "urgent", "deadline" -> AccentAmberBg
        "work", "collab", "meeting" -> AccentSkyBg
        "personal", "routine", "home", "relationship" -> AccentVioletBg
        else -> Slate100
    }
}

val AccentSlate = Slate600
val AccentSlateBg = Slate100

// Backward compatibility mappings (redirect legacy token names to the new palette so every
// screen that already references them picks up the redesign without a call-site rewrite).
val DarkCharcoal = Slate900
val DarkCardSurface = Slate800
val OnDarkCharcoal = Color.White
val LightNeutralCard = Color(0xFFFFFFFF) // Cards are plain white + soft shadow, per the new design
val OnLightNeutral = Slate700

// LimeChartreuse is the *solid* accent fill; LimeContainer is its pale tint. They need different
// on-colors -- OnLimeContainer (the accent itself) is only legible on the pale tint, so anything
// sitting on the solid fill must use OnAccentSolid instead.
val LimeChartreuse = AccentIndigo
val LimeContainer = AccentIndigoBg
val OnLimeContainer = AccentIndigo
val OnAccentSolid = Color.White

// --- Accessible text tokens -------------------------------------------------------------------
//
// The accent colours were designed as fills and read well as such, but several were also being
// used as *text* on their own pale tint, where they did not clear WCAG AA (4.5:1 for text below
// 18pt / 14pt-bold). Measured against their actual backgrounds:
//
//   AccentIndigo on AccentIndigoBg   3.55  (the Deep Work chip, at 10sp -- the most common chip)
//   AccentRose   on AccentRoseBg     3.95
//   Slate500     on Slate100         4.40  (the fallback category chip)
//   Slate400     on white            2.56  (supporting lines, timestamps, disabled labels)
//   white        on AccentIndigo     4.43  (every selected chip label)
//
// These are hue-preserving darkenings of the same colours -- the palette reads identically, the
// text is legible. Each clears 4.7:1, a little above the bar so rounding cannot tip it under.

/** Indigo text on [AccentIndigoBg]. 4.73:1. */
val OnIndigoTint = Color(0xFF5549ED)

/** Rose text on [AccentRoseBg]. 4.71:1. */
val OnRoseTint = Color(0xFFC02551)

/** Neutral text on [Slate100]. 4.74:1. */
val OnNeutralTint = Color(0xFF666A80)

/** Indigo fill dark enough to carry white text at any size. 4.72:1. */
val AccentIndigoDeep = Color(0xFF695EEF)

/**
 * Secondary text that is genuinely read, on white or [Slate50]. 5.08:1 and 4.70:1.
 * [Slate400] stays for hairlines, dividers and true placeholders, where AA does not apply.
 */
val Slate450 = Color(0xFF686D89)
val SoftLavender = AccentIndigoBg
val LavenderAccent = AccentIndigo
val LavenderContainer = AccentIndigoBg
val OnLavenderContainer = AccentIndigo
val CoralPrimary = AccentRose
val CoralContainer = AccentRoseBg
val OnCoralContainer = AccentRose
val MintGreen = AccentEmerald
val MintContainer = AccentEmeraldBg
val OnMintContainer = AccentEmerald
val AmberSun = AccentAmber
val AmberContainer = AccentAmberBg
val OnAmberContainer = AccentAmber
val SkyBlue = AccentSky
val SkyContainer = AccentSkyBg
val OnSkyContainer = AccentSky

val HighDeepWorkColor = AccentIndigo
val MediumCollabColor = AccentSky
val LowShallowColor = AccentEmerald
val EveningRoutineColor = AccentViolet
