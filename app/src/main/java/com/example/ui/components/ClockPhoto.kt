package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.R

/** Use the same photograph at two crops. Keep the dial clear of the text area. */
@Composable
internal fun ClockPhoto(modifier: Modifier, wide: Boolean = false) {
    Box(modifier) {
        Image(
            painterResource(R.drawable.clock_photo), null, Modifier.fillMaxSize(),
            colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }),
            contentScale = ContentScale.Crop,
            alignment = BiasAlignment(.55f, if (wide) -.21f else 0f)
        )
        val scrim = if (wide) {
            Brush.horizontalGradient(
                0f to Color.Black.copy(.62f), .43f to Color.Black.copy(.54f), .76f to Color.Transparent
            )
        } else {
            Brush.verticalGradient(
                0f to Color.Black.copy(.5f), .25f to Color.Transparent, .45f to Color.Transparent,
                .73f to Color.Black.copy(.88f), 1f to Color.Black
            )
        }
        Box(Modifier.fillMaxSize().background(scrim))
    }
}
