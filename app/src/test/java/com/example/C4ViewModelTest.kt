package com.example

import android.app.Application
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.SavedPlaceEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.remote.RouteSummary
import com.example.data.repository.PlannerRepository
import com.example.data.repository.TravelServices
import com.example.domain.time.Dates
import com.example.ui.viewmodel.PlannerViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

/** The ViewModel's travel wiring, over an in-memory database and a fake router (always 20 min). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class C4ViewModelTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var planner: PlannerViewModel
    private val tomorrow = Dates.format(LocalDate.now().plusDays(1))

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        val services = TravelServices(
            route = { _, _, _, mode -> RouteSummary(1200.0, 8000.0, mode) },
            geocode = { null },
            position = { null }
        )
        planner = PlannerViewModel(app, PlannerRepository(db, app, services))
        await("settings") { planner.settings.value != null }
        runBlocking { db.savedPlaceDao().upsert(SavedPlaceEntity(name = "Home", address = "1 Home St", latitude = 51.50, longitude = -0.10)) }
        await("home") { planner.places.value.size == 1 }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun await(what: String, done: () -> Boolean) {
        repeat(500) {
            idle()
            if (done()) return
            Thread.sleep(10)
        }
        throw AssertionError("Timed out waiting for $what")
    }

    private fun settle() = repeat(30) { idle(); Thread.sleep(10) }

    private fun insert(task: TaskBlockEntity): TaskBlockEntity {
        val saved = runBlocking { task.copy(id = db.taskBlockDao().insertTask(task)) }
        await("task in view model") { planner.tasks.value.any { it.id == saved.id } }
        return saved
    }

    private fun row(id: Long) = runBlocking { db.taskBlockDao().getTaskById(id) }
    private fun rows() = runBlocking { db.taskBlockDao().getAllTasks().first() }

    private fun studio(start: Int = 600) = TaskBlockEntity(
        title = "Studio", dateString = tomorrow, startTimeMinutes = start, durationMinutes = 60,
        location = "North Studio", latitude = 51.56, longitude = -0.12
    )

    private fun preview() {
        planner.selectDate(tomorrow)
        planner.previewAutoSchedule()
        await("preview") { planner.chrome.value.autoPreview != null }
    }

    @Test
    fun previewListsTheJourneyWithItsLeaveTime() {
        val block = insert(studio())
        preview()
        await("measured leg") { planner.chrome.value.autoPreview?.legs?.singleOrNull()?.travelMinutes != null }
        val leg = planner.chrome.value.autoPreview!!.legs.single()
        assertEquals(block.id, leg.targetTaskId)
        assertEquals("Home", leg.originName)
        assertEquals("North Studio", leg.destinationName)
        assertTrue(leg.travelMinutes!! >= 20) // 20 routed, plus any traffic padding
        assertEquals(leg.arriveMinutes - leg.travelMinutes!! - block.leaveAlertMinutes, leg.leaveMinutes)
    }

    @Test
    fun applyingTwiceAddsNothingTwiceAndSavesTheTravelTime() {
        val block = insert(studio())
        insert(TaskBlockEntity(title = "Errand", dateString = tomorrow, startTimeMinutes = 0, durationMinutes = 30, isBacklog = true))
        preview()
        await("measured leg") { planner.chrome.value.autoPreview?.legs?.firstOrNull()?.travelMinutes != null }
        planner.applyAutoSchedule()
        planner.applyAutoSchedule()
        await("travel saved") { row(block.id)?.travelTimeMinutes == 20 }
        settle()
        assertEquals(listOf("Errand", "Studio"), rows().map { it.title }.sorted())
    }

    @Test
    fun noJourneysWhenAutomaticTravelIsOff() {
        planner.setAutoTravel(false)
        await("off") { planner.settings.value?.autoTravelEnabled == false }
        val block = insert(studio())
        preview()
        settle()
        assertTrue(planner.chrome.value.autoPreview!!.legs.isEmpty())
        assertEquals(0, row(block.id)!!.travelTimeMinutes)
    }

    @Test
    fun savingANewPlaceDropsTheOldMeasurementButKeepsATypedTime() {
        val measured = insert(studio().copy(travelTimeMinutes = 35, originLocation = "Home", travelSource = "MEASURED"))
        planner.saveTask(measured.copy(location = "Somewhere else", latitude = null, longitude = null))
        await("saved") { row(measured.id)?.location == "Somewhere else" }
        settle()
        assertEquals(0, row(measured.id)!!.travelTimeMinutes)
        assertEquals("", row(measured.id)!!.travelSource)

        val typed = insert(studio(900).copy(travelTimeMinutes = 45, travelSource = "USER"))
        planner.saveTask(typed.copy(location = "Elsewhere", latitude = null, longitude = null))
        await("saved") { row(typed.id)?.location == "Elsewhere" }
        settle()
        assertEquals(45, row(typed.id)!!.travelTimeMinutes)
        assertEquals("USER", row(typed.id)!!.travelSource)
    }

    @Test
    fun savingALocatedBlockMeasuresItAndLeavesItsTimeAlone() {
        planner.newTask(tomorrow, 600)
        val draft = planner.chrome.value.editingTask!!
        assertEquals(planner.settings.value!!.leaveBufferMinutes, draft.leaveAlertMinutes)
        planner.saveTask(draft.copy(title = "Studio", location = "North Studio", latitude = 51.56, longitude = -0.12))
        await("measured") { rows().singleOrNull()?.travelTimeMinutes == 20 }
        assertEquals(600, rows().single().startTimeMinutes)
        assertEquals(null, planner.chrome.value.editingTask)
    }

    @Test
    fun setHomeReplacesTheOldHome() {
        planner.setHome("12 New Road", "12 New Road, Town", 52.0, 0.1)
        await("new home") { planner.places.value.singleOrNull()?.latitude == 52.0 }
        assertEquals("Home", planner.places.value.single().name)
        assertEquals("12 New Road, Town", planner.places.value.single().address)
    }

    @Test
    fun movingToBacklogAndDeletingWithUndo() {
        val block = insert(studio())
        planner.moveToBacklog(block)
        await("backlog") { row(block.id)?.isBacklog == true }
        // Its message comes a moment after the save; wait, or it can replace the delete's undo.
        await("moved toast") { planner.chrome.value.toast?.message == "Moved to Backlog" }
        planner.deleteTask(row(block.id)!!)
        await("deleted") { row(block.id) == null }
        await("toast") { planner.chrome.value.toast?.undo != null }
        planner.chrome.value.toast!!.undo!!.invoke()
        await("restored") { row(block.id) != null }
    }
}
