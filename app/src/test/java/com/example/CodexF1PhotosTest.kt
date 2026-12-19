package com.example

import android.app.Application
import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.TaskBlockEntity
import com.example.ui.components.Mood
import org.junit.Assert.*
import org.junit.Test

@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class CodexF1PhotosTest {
    @Test fun dayAndSubject() {
        val gym = TaskBlockEntity(title = "Gym", category = "Health", dateString = "2027-03-01", startTimeMinutes = 720, durationMinutes = 60)
        assertEquals(Mood.FOCUS, Mood.forNext(gym.copy(title = "Client meeting", category = "Work"), false, 720, true))
        assertEquals(Mood.COMMUTE, Mood.forNext(gym, true, 720, true))
        assertEquals(Mood.EVENING, Mood.forNext(null, false, 1080, false))
        assertEquals(Mood.MORNING, Mood.forNext(null, false, 480, false))
        assertEquals(Mood.DONE, Mood.forNext(null, false, 1080, true))
        assertEquals(Mood.WORKOUT, Mood.forNext(gym, false, 720, true))
    }

    @Test fun distinctDecodedPhotos() {
        val resources = ApplicationProvider.getApplicationContext<Application>().resources
        val samples = Mood.entries.map { mood ->
            val bitmap = requireNotNull(BitmapFactory.decodeResource(resources, mood.photo)) { mood.name }
            val pixels = List(64) { bitmap.getPixel(it % 8 * bitmap.width / 8, it / 8 * bitmap.height / 8) }
            bitmap.recycle()
            assertTrue(mood.name, pixels.distinct().size > 1)
            pixels
        }
        assertEquals(samples.size, samples.distinct().size)
    }
}
