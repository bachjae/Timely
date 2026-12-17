package com.example.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun variable(res: Int, weight: Int) = Font(
    res,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight))
)

/** Geist (OFL, by Vercel): the UI face. */
val Geist = FontFamily(listOf(400, 500, 600, 700).map { variable(R.font.geist_variable, it) })

/** Geist Mono: times, distances, timers. */
val GeistMono = FontFamily(listOf(400, 500, 600).map { variable(R.font.geistmono_variable, it) })

/** Type roles from DESIGN_SPEC §2. Tabular figures throughout so changing values don't jitter. */
object TimelyType {
    private const val TNUM = "tnum, lnum"

    val Display = TextStyle(fontFamily = Geist, fontWeight = FontWeight.SemiBold, fontSize = 36.sp, lineHeight = 42.sp, letterSpacing = (-1.2).sp, fontFeatureSettings = TNUM)
    val TitleL = TextStyle(fontFamily = Geist, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.6).sp)
    val TitleM = TextStyle(fontFamily = Geist, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.3).sp)
    val Body = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp, fontFeatureSettings = TNUM)
    val BodyStrong = Body.copy(fontWeight = FontWeight.SemiBold)
    val Label = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp, fontFeatureSettings = TNUM)
    val Caption = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp, fontFeatureSettings = TNUM)
    val MonoS = TextStyle(fontFamily = GeistMono, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp)
    val MonoM = TextStyle(fontFamily = GeistMono, fontWeight = FontWeight.Medium, fontSize = 22.sp, lineHeight = 28.sp)
    val MonoL = TextStyle(fontFamily = GeistMono, fontWeight = FontWeight.Medium, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-1).sp)
    val MonoXL = TextStyle(fontFamily = GeistMono, fontWeight = FontWeight.Medium, fontSize = 60.sp, lineHeight = 72.sp, letterSpacing = (-1).sp)
}
