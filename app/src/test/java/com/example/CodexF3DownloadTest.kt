package com.example

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.example.domain.ai.ModelDownloadWorker
import com.example.domain.ai.ModelManager
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class CodexF3DownloadTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val manager get() = ModelManager.get(app)
    private val server = MockWebServer()

    @Before fun prepare() {
        server.start()
        manager.modelFile.parentFile!!.mkdirs()
        manager.modelFile.delete()
        manager.partFile().delete()
        ModelDownloadWorker.minBytes = 1024L
    }

    @After fun cleanup() {
        ModelDownloadWorker.minBytes = ModelManager.MIN_BYTES
        server.close()
    }

    // Exercise container validation only. The entries are not neural network weights.
    private fun bundle(padded: Boolean = false): ByteArray {
        val sink = ByteArrayOutputStream()
        if (padded) sink.write(ByteArray(4))
        ZipOutputStream(sink).use { zip ->
            zip.setLevel(0)
            for (name in listOf("TF_LITE_PREFILL_DECODE", "TOKENIZER_MODEL", "METADATA")) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(ByteArray(1024) { it.toByte() })
                zip.closeEntry()
            }
        }
        return sink.toByteArray()
    }

    private fun download(bytes: ByteArray, range: String? = null): ListenableWorker.Result {
        val reply = MockResponse.Builder().body(Buffer().write(bytes))
        if (range != null) reply.code(206).addHeader("Content-Range", range)
        server.enqueue(reply.build())
        return runBlocking {
            TestListenableWorkerBuilder<ModelDownloadWorker>(app)
                .setInputData(workDataOf(ModelDownloadWorker.KEY_URL to server.url("/model.task").toString()))
                .build().doWork()
        }
    }

    @Test fun resumePreservesBundleAndChoosesChatMl() {
        val data = bundle()
        manager.partFile().writeBytes(data.copyOf(500))
        assertTrue(download(data.copyOfRange(500, data.size), "bytes 500-${data.lastIndex}/${data.size}") is ListenableWorker.Result.Success)
        assertEquals("bytes=500-", server.takeRequest(2, TimeUnit.SECONDS)?.headers?.get("Range"))
        assertArrayEquals(data, manager.modelFile.readBytes())
        assertEquals(ModelManager.Family.CHATML, manager.family)
    }

    @Test fun contradictoryRangeEnd() {
        val data = bundle()
        manager.partFile().writeBytes(data.copyOf(500))
        val result = download(data.copyOfRange(500, data.size), "bytes 500-600/${data.size}")
        assertFalse(result is ListenableWorker.Result.Success)
        assertFalse(manager.modelFile.exists())
    }

    @Test fun tooSmallEvenWithSignature() {
        assertTrue(download(bundle().copyOf(512)) is ListenableWorker.Result.Failure)
        assertFalse(manager.modelFile.exists())
    }

    @Test fun fakeZip() {
        assertTrue(download("PK".toByteArray() + ByteArray(4096)) is ListenableWorker.Result.Failure)
        assertFalse(manager.modelFile.exists())
    }

    @Test fun alignedZip() {
        val bytes = bundle(true)
        assertTrue(download(bytes) is ListenableWorker.Result.Success)
        assertArrayEquals(bytes, manager.modelFile.readBytes())
    }

    @Test fun importErrorAndNames() {
        assertEquals(ModelManager.Family.CHATML, ModelManager.familyOf("QWEN2.5-instruct (1).task"))
        assertEquals(ModelManager.Family.GEMMA, ModelManager.familyOf("gemma3-1b-it-int4.task"))
        val bad = File(app.cacheDir, "broken.task").apply { writeText("not a model") }
        assertEquals(ModelManager.State.NotDownloaded, manager.state.value)
        assertFalse(runBlocking { manager.import(Uri.fromFile(bad)) })
        assertTrue((manager.state.value as ModelManager.State.Failed).message.contains("MediaPipe"))
        assertNull(manager.readyFile())
    }
}
