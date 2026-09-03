package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// =========================================================================
// Refined Material 3 Neutral Foundation (Eliminate AI Slop)
// Subtle slate/stone backgrounds, crisp borders, and muted semantic accents.
// =========================================================================

// 1. Primary Neutrals (Light Mode)
val Slate900 = Color(0xFF0F172A) // Deep charcoal / slate text & high-contrast primary
val Slate800 = Color(0xFF1E293B)
val Slate700 = Color(0xFF334155)
val Slate600 = Color(0xFF475569)
val Slate500 = Color(0xFF64748B) // Secondary text & muted icons
val Slate400 = Color(0xFF94A3B8) // Time labels & placeholders
val Slate300 = Color(0xFFCBD5E1)
val Slate200 = Color(0xFFE2E8F0) // Crisp 1.dp borders
val Slate100 = Color(0xFFF1F5F9) // Card surfaces / light neutral pills
val Slate50 = Color(0xFFF8F9FA)  // Clean stone/slate app background

// Crisp 10% opacity border on light backgrounds
val BorderSubtle = Color(0x1A0F172A)
val BorderCrisp = Color(0xFFE2E8F0)

// 2. Muted Semantic Accents (Category Left Border Accents & Tags)
// Indigo: Deep Work & Focus
val AccentIndigo = Color(0xFF4F46E5)
val AccentIndigoBg = Color(0xFFEEF2FF)
val AccentIndigoBorder = Color(0xFFC7D2FE)

// Emerald: Health, Exercise & Completed
val AccentEmerald = Color(0xFF059669)
val AccentEmeraldBg = Color(0xFFECFDF5)
val AccentEmeraldBorder = Color(0xFFA7F3D0)

// Amber: Essential, Urgent & Deadlines
val AccentAmber = Color(0xFFD97706)
val AccentAmberBg = Color(0xFFFFFBEB)
val AccentAmberBorder = Color(0xFFFDE68A)

// Sky: Collaborative Work & Meetings
val AccentSky = Color(0xFF0284C7)
val AccentSkyBg = Color(0xFFF0F9FF)
val AccentSkyBorder = Color(0xFFBAE6FD)

// Violet: Personal & Evening Routines
val AccentViolet = Color(0xFF7C3AED)
val AccentVioletBg = Color(0xFFF5F3FF)
val AccentVioletBorder = Color(0xFFDDD6FE)

// Rose: High Priority & Critical
val AccentRose = Color(0xFFE11D48)
val AccentRoseBg = Color(0xFFFFF1F2)
val AccentRoseBorder = Color(0xFFFECDD3)

// 3. Canvas Foundation Tokens -- warm, tactile paper (never clinical cool-gray)
val BackgroundLight = Color(0xFFFBF9F5) // Warm cream page canvas
val SurfaceLight = Color(0xFFFDFBF7)    // Warm paper card surface (replaces stark white)
val SurfaceVariantLight = Slate100
val TextPrimaryLight = Slate900
val TextSecondaryLight = Slate500
val TextMutedLight = Slate400
val OutlineLight = Slate200
val DividerSubtle = Slate200

// 4. Dark Mode Foundation Tokens -- deep espresso, matching the warm light canvas
val BackgroundDark = Color(0xFF1C1917)     // Deep espresso page canvas
val SurfaceDark = Color(0xFF26221F)        // Warm espresso card surface
val SurfaceVariantDark = Color(0xFF332E2A)
val TextPrimaryDark = Color(0xFFF5F0EA)    // Warm off-white ink
val TextSecondaryDark = Color(0xFFA39C93)
val TextMutedDark = Color(0xFF716A62)
val OutlineDark = Color(0xFF3D3733)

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

// Backward compatibility mappings (redirecting old garish tokens to refined neutral palette)
val DarkCharcoal = Slate900
val DarkCardSurface = Slate800
val OnDarkCharcoal = Color.White
val LightNeutralCard = Color(0xFFF4EFE6) // Warm oat card surface (replaces cool slate)
val OnLightNeutral = Slate700

// Replace neon lime & purple with refined M3 semantic tokens
val LimeChartreuse = AccentIndigo
val LimeContainer = AccentIndigoBg
val OnLimeContainer = AccentIndigo
val SoftLavender = Slate100
val LavenderAccent = AccentViolet
val LavenderContainer = AccentVioletBg
val OnLavenderContainer = AccentViolet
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



