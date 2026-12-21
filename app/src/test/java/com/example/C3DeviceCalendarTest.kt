package com.example

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract
import androidx.test.core.app.ApplicationProvider
import com.example.domain.engine.DeviceCalendarReader
import com.example.domain.engine.IcsCalendarImporter
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TimeZone

/** A stand-in for the phone's calendar database: one all-day event and one cancelled one. */
class FakeCalendarProvider : ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor {
        val day = LocalDate.of(2026, 9, 11).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        return MatrixCursor(projection).apply {
            addRow(arrayOf<Any?>(1L, "Holiday", null, null, day, day + 86_400_000L, 1, 1))
            addRow(arrayOf<Any?>(2L, "Gone", null, null, day, day + 3_600_000L, 0, CalendarContract.Instances.STATUS_CANCELED))
        }
    }
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<out String>?) = 0
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class C3DeviceCalendarTest {

    private val original = TimeZone.getDefault()

    @After fun restoreZone() = TimeZone.setDefault(original)

    @Test fun `an all-day phone event stays on its own day west of UTC`() = runBlocking {
        TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)
        Robolectric.buildContentProvider(FakeCalendarProvider::class.java)
            .create(ProviderInfo().apply { authority = CalendarContract.AUTHORITY })

        val result = DeviceCalendarReader.readEvents(app, 1, 0, Long.MAX_VALUE / 2)
        val events = (result as IcsCalendarImporter.ImportResult.Success).events

        assertEquals(listOf("Holiday"), events.map { it.summary })
        val block = IcsCalendarImporter.toTaskBlocks(events, 0, Long.MAX_VALUE / 2).single()
        assertEquals("2026-09-11", block.dateString)
        val start = java.time.Instant.ofEpochMilli(events[0].startMillis).atZone(ZoneId.systemDefault())
        assertEquals("2026-09-11T00:00", start.toLocalDateTime().toString())
        assertEquals(86_400_000L, events[0].endMillis - events[0].startMillis)
    }
}
