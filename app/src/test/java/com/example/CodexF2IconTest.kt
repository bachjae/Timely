package com.example

import android.app.Application
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class CodexF2IconTest {
    @Test fun installedAndRoundIconsHaveAllLayers() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertEquals(R.mipmap.ic_launcher, app.applicationInfo.icon)
        for (id in listOf(app.applicationInfo.icon, R.mipmap.ic_launcher_round)) {
            val icon = app.getDrawable(id) as AdaptiveIconDrawable
            assertNotNull(icon.background)
            assertNotNull(icon.foreground)
            assertNotNull(icon.monochrome)
        }
    }
}
