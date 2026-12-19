package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.example.domain.ai.ModelDownloadWorker
import com.example.domain.ai.ModelManager
import java.io.ByteArrayOutputStream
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
class CoreW1DownloadTest {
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
        manager.modelFile.delete()
        manager.partFile().delete()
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

    private fun download(bytes: ByteArray, range: String? = null, code: Int = 206, attempts: Int = 0): ListenableWorker.Result {
        val reply = MockResponse.Builder().body(Buffer().write(bytes))
        if (range != null) reply.code(code).addHeader("Content-Range", range)
        server.enqueue(reply.build())
        return runBlocking {
            TestListenableWorkerBuilder<ModelDownloadWorker>(app)
                .setRunAttemptCount(attempts)
                .setInputData(workDataOf(ModelDownloadWorker.KEY_URL to server.url("/model.task").toString()))
                .build().doWork()
        }
    }

    @Test fun malformedRangeCannotInstall() {
        val bytes = bundle()
        for (total in listOf("*", "999999999999999999999", "${bytes.size}junk")) {
            assertTrue(download(bytes, "bytes 0-${bytes.lastIndex}/$total") is ListenableWorker.Result.Retry)
            assertFalse(manager.modelFile.exists())
        }
    }

    @Test fun fullResponseIgnoresRange() {
        val bytes = bundle()
        assertTrue(download(bytes, "bytes 0-9/10", 200) is ListenableWorker.Result.Success)
        assertArrayEquals(bytes, manager.modelFile.readBytes())
    }

    @Test fun rangeRetriesStop() {
        for (code in listOf(416, 206)) {
            assertTrue(download(byteArrayOf(), "invalid", code, 20) is ListenableWorker.Result.Failure)
        }
    }

    @Test fun failedSwapPreservesInstalledFile() = runBlocking {
        manager.modelFile.writeText("previous")
        assertFalse(manager.installDownloaded(manager.partFile()))
        assertEquals("previous", manager.modelFile.readText())
    }

    @Test fun liveWorkWinsAndPruningClearsProgress() {
        fun work(state: androidx.work.WorkInfo.State) =
            androidx.work.WorkInfo(java.util.UUID.randomUUID(), state, emptySet())
        manager.updateDownloadState(listOf(work(androidx.work.WorkInfo.State.FAILED), work(androidx.work.WorkInfo.State.RUNNING)))
        assertTrue(manager.state.value is ModelManager.State.Downloading)
        manager.updateDownloadState(emptyList())
        assertEquals(ModelManager.State.NotDownloaded, manager.state.value)
    }

    @Test fun oldFailureCannotHideReadyModel() {
        java.io.RandomAccessFile(manager.modelFile, "rw").use { it.setLength(ModelManager.MIN_BYTES) }
        val failed = androidx.work.WorkInfo(java.util.UUID.randomUUID(), androidx.work.WorkInfo.State.FAILED, emptySet())
        manager.updateDownloadState(listOf(failed))
        assertEquals(ModelManager.State.Ready(ModelManager.MIN_BYTES), manager.state.value)
    }
}
