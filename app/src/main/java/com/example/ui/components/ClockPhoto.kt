package com.example.ui.components

import com.example.domain.reminders.CategoryClassifier

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.TaskBlockEntity
import com.example.ui.theme.Radii
import com.example.ui.theme.TimelyColors

/**
 * One black-and-white still life per moment of the day, all from the same shoot as the clock.
 * Every photo keeps its subject in the upper right, so the same crops and scrims work for all.
 */
enum class Mood(@DrawableRes val photo: Int) {
    CLOCK(R.drawable.clock_photo),
    MORNING(R.drawable.photo_morning),
    FOCUS(R.drawable.photo_focus),
    WORKOUT(R.drawable.photo_workout),
    COMMUTE(R.drawable.photo_commute),
    MEAL(R.drawable.photo_meal),
    EVENING(R.drawable.photo_evening),
    NIGHT(R.drawable.photo_night),
    DONE(R.drawable.photo_done),
    CALENDAR(R.drawable.photo_calendar),
    MAP(R.drawable.photo_map),
    AI(R.drawable.photo_ai);

    companion object {
        private val meal = Regex("""(?i)\b(breakfast|brunch|lunch|dinner|supper|meal|eat|coffee)\b""")

        /**
         * The photo for the Today hero: what's next if there is something, else the time of day.
         * A trip to make wins over the block's own subject, because leaving is the next action.
         */
        fun forNext(next: TaskBlockEntity?, mustTravel: Boolean, minuteOfDay: Int, dayHasBlocks: Boolean): Mood = when {
            next == null && dayHasBlocks -> DONE
            next == null -> when (minuteOfDay) {
                in 300 until 660 -> MORNING
                in 660 until 1080 -> CLOCK
                in 1080 until 1320 -> EVENING
                else -> NIGHT
            }
            mustTravel -> COMMUTE
            meal.containsMatchIn(next.title) -> MEAL
            // By category, or by title when a workout was filed elsewhere ("Gym" under Health).
            next.category == "Exercise" || CategoryClassifier.classify(next.title) == "Exercise" -> WORKOUT
            next.category == "Deep Work" || next.category == "Work" -> FOCUS
            minuteOfDay < 660 -> MORNING
            minuteOfDay >= 1080 -> EVENING
            else -> CLOCK
        }
    }
}

/** Use the same photograph at two crops. Keep the subject clear of the text area. */
@Composable
internal fun ClockPhoto(modifier: Modifier, wide: Boolean = false, mood: Mood = Mood.CLOCK) {
    Box(modifier) {
        Image(
            painterResource(mood.photo), null, Modifier.fillMaxSize(),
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

/** A short photo strip above a step or an empty state. Decorative: screen readers skip it. */
@Composable
internal fun PhotoBanner(mood: Mood, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxWidth().height(132.dp).clip(RoundedCornerShape(Radii.Card))
            .background(TimelyColors.Solid)
    ) {
        Image(
            painterResource(mood.photo), null, Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alignment = BiasAlignment(.5f, -.35f)
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.55f to Color.Transparent, 1f to Color.Black.copy(.55f))))
    }
}
