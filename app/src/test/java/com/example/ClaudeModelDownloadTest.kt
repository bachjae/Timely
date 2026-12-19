package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.example.domain.ai.ModelDownloadWorker
import com.example.domain.ai.ModelManager
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The model download against a real HTTP server: fresh, resumed, refused and broken responses. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClaudeModelDownloadTest {
    private lateinit var app: Application
    private lateinit var server: MockWebServer
    private val model = ByteArray(64 * 1024) { (it * 31 % 251).toByte() }.also { it[0] = 'P'.code.toByte(); it[1] = 'K'.code.toByte() }
    // The manager is app-wide, so use its own paths.
    private val part get() = ModelManager.get(app).partFile()
    private val installed get() = ModelManager.get(app).modelFile

    @Before fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        server = MockWebServer().apply { start() }
        ModelDownloadWorker.minBytes = 1024
        part.parentFile!!.mkdirs(); part.delete(); installed.delete()
    }

    @After fun tearDown() { server.close(); ModelDownloadWorker.minBytes = ModelManager.MIN_BYTES }

    private fun run(): ListenableWorker.Result = runBlocking {
        TestListenableWorkerBuilder<ModelDownloadWorker>(app)
            .setInputData(workDataOf(ModelDownloadWorker.KEY_URL to server.url("/m.task").toString()))
            .build().doWork()
    }

    private fun body(bytes: ByteArray) = Buffer().write(bytes)

    @Test fun `fresh download installs the model`() {
        server.enqueue(MockResponse.Builder().code(200).body(body(model)).build())
        assertTrue(run() is ListenableWorker.Result.Success)
        assertArrayEquals(model, installed.readBytes())
        assertFalse(part.exists())
    }

    @Test fun `an interrupted download resumes where it stopped`() {
        part.writeBytes(model.copyOfRange(0, 20_000))
        server.enqueue(MockResponse.Builder().code(206)
            .addHeader("Content-Range", "bytes 20000-${model.size - 1}/${model.size}")
            .body(body(model.copyOfRange(20_000, model.size))).build())
        assertTrue(run() is ListenableWorker.Result.Success)
        assertEquals("bytes=20000-", server.takeRequest().headers["Range"])
        assertArrayEquals(model, installed.readBytes())
    }

    @Test fun `a server that ignores the resume starts the file over`() {
        part.writeBytes(ByteArray(20_000) { 7 })
        server.enqueue(MockResponse.Builder().code(200).body(body(model)).build())
        assertTrue(run() is ListenableWorker.Result.Success)
        assertArrayEquals(model, installed.readBytes())
    }

    @Test fun `a resume from the wrong place throws the partial file away`() {
        part.writeBytes(model.copyOfRange(0, 20_000))
        server.enqueue(MockResponse.Builder().code(206)
            .addHeader("Content-Range", "bytes 0-${model.size - 1}/${model.size}").body(body(model)).build())
        assertTrue(run() is ListenableWorker.Result.Retry)
        assertFalse(part.exists())
    }

    @Test fun `a wifi login page is not installed as a model`() {
        server.enqueue(MockResponse.Builder().code(200).body(body(("<html>" + "x".repeat(4000)).toByteArray())).build())
        val result = run()
        assertTrue(result is ListenableWorker.Result.Failure)
        assertTrue((result as ListenableWorker.Result.Failure).outputData.getString(ModelDownloadWorker.KEY_ERROR)!!.contains("wasn't a model"))
        assertFalse(installed.exists())
    }

    @Test fun `a missing file fails with a clear message instead of retrying forever`() {
        server.enqueue(MockResponse.Builder().code(404).build())
        val result = run()
        assertTrue(result is ListenableWorker.Result.Failure)
        assertTrue((result as ListenableWorker.Result.Failure).outputData.getString(ModelDownloadWorker.KEY_ERROR)!!.contains("isn't available"))
    }

    @Test fun `a connection cut short keeps the bytes for the next attempt`() {
        // The connection drops partway through the body.
        server.enqueue(MockResponse.Builder().code(200).body(body(model))
            .onResponseBody(mockwebserver3.SocketEffect.CloseSocket()).build())
        assertTrue(run() is ListenableWorker.Result.Retry)
        assertTrue(part.length() in 1..model.size.toLong())
        assertFalse(installed.exists())
    }
}
