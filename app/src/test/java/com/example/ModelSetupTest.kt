package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import com.example.data.local.AppDatabase
import com.example.data.repository.PlannerRepository
import com.example.domain.ai.ModelDownloadWorker
import com.example.domain.ai.ModelManager
import com.example.domain.ai.ModelManager.State
import com.example.ui.screens.onboarding.AiSetup
import com.example.ui.theme.TimelyTheme
import com.example.ui.viewmodel.PlannerViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The on-device model's failure paths, without any network. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xxhdpi")
class ModelSetupTest {

    @get:Rule val compose = createComposeRule()

    private lateinit var app: Application
    private lateinit var manager: ModelManager

    @Before fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        manager = ModelManager.get(app)
        // The manager is a process-wide singleton, so clear its folder, not this test app's.
        manager.modelFile.parentFile!!.deleteRecursively()
    }

    @Test fun `bad or missing token and wrong address are explained`() {
        assertTrue(ModelDownloadWorker.permanentError(401, hasToken = false)!!.contains("needs a Hugging Face token"))
        assertTrue(ModelDownloadWorker.permanentError(403, hasToken = true)!!.contains("refused the token"))
        assertTrue(ModelDownloadWorker.permanentError(404, hasToken = true)!!.contains("not found"))
        assertNull(ModelDownloadWorker.permanentError(500, hasToken = true))
    }

    @Test fun `no space is said up front instead of waiting`() {
        assertNull(ModelManager.spaceProblem(freeBytes = 2_000_000_000, neededBytes = 560_000_000))
        manager.download(freeBytes = 50_000_000)
        val state = manager.state.value
        assertTrue("$state", state is State.Failed && state.message.startsWith("Not enough free space"))
    }

    @Test fun `queued, retrying and running downloads are told apart`() {
        fun state(work: WorkInfo.State, attempts: Int, onDisk: State = State.NotDownloaded) =
            ModelManager.stateFor(work, attempts, 10, 0, "boom", onDisk)
        assertEquals(State.Downloading(10, 0, waiting = true), state(WorkInfo.State.ENQUEUED, 0))
        assertEquals(State.Downloading(10, 0, waiting = true, retrying = true), state(WorkInfo.State.ENQUEUED, 2))
        assertEquals(State.Downloading(10, 0), state(WorkInfo.State.RUNNING, 0))
        assertEquals(State.Failed("boom"), state(WorkInfo.State.FAILED, 0))
        assertEquals(State.Ready(5), state(WorkInfo.State.FAILED, 0, State.Ready(5)))
        assertEquals(State.NotDownloaded, state(WorkInfo.State.CANCELLED, 0))
    }

    @Test fun `32-bit phones are told`() {
        assertNotNull(ModelManager.unsupportedReason(arrayOf("armeabi-v7a", "armeabi")))
        assertNull(ModelManager.unsupportedReason(arrayOf("arm64-v8a", "armeabi-v7a")))
        assertNull(ModelManager.unsupportedReason(emptyArray<String>()))
    }

    @Test fun `delete removes the model and the part file`() {
        manager.modelFile.apply { parentFile!!.mkdirs(); writeText("x") }
        val part = File(manager.modelFile.path + ".part").apply { writeText("half") }
        assertEquals(4L, manager.partialBytes)
        androidx.work.WorkManager.initialize(app, androidx.work.Configuration.Builder().build())
        manager.delete()
        assertFalse(manager.modelFile.exists())
        assertFalse(part.exists())
    }

    @Test fun `importing the wrong file fails with a reason`() = runBlocking {
        val wrong = File(app.cacheDir, "photo.jpg").apply { writeText("not a model") }
        assertFalse(manager.import(android.net.Uri.fromFile(wrong)))
        assertEquals(State.Failed("That file isn't a Gemma .task model"), manager.state.value)
    }

    private fun show(state: State, unsupported: String? = null, loadError: String? = null) {
        val db = AppDatabase.getDatabase(app)
        val planner = PlannerViewModel(app, PlannerRepository(db, app, offlineTravel()))
        compose.setContent {
            TimelyTheme { AiSetup(planner, "hf_x", {}, {}, unsupported, state, loadError) }
        }
    }

    @Test fun `interrupted download offers resume`() {
        File(manager.modelFile.path + ".part").apply { parentFile!!.mkdirs(); writeText("half") }
        show(State.NotDownloaded)
        compose.onNodeWithText("Resume download").assertIsEnabled()
    }

    @Test fun `waiting for wifi is said`() {
        show(State.Downloading(0, 0, waiting = true))
        compose.onNodeWithText("Waiting for Wi-Fi (mobile data isn't used)…").assertExists()
    }

    @Test fun `unsupported phone cannot download and can skip`() {
        show(State.NotDownloaded, unsupported = "This phone can't run on-device AI")
        compose.onNodeWithText("This phone can't run on-device AI").assertExists()
        compose.onNodeWithText("Download").assertIsNotEnabled()
        compose.onNodeWithText("Not now").assertExists()
    }

    @Test fun `a model that fails to load says why`() {
        show(State.Ready(600_000_000), loadError = "dlopen failed")
        compose.onNodeWithText("dlopen failed", substring = true).assertExists()
    }
}
