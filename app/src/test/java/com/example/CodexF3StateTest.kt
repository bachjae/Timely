package com.example

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.work.*
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.domain.ai.ModelDownloadWorker
import com.example.domain.ai.ModelManager
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.Shadows.shadowOf

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class CodexF3StateTest {
    // Keep WorkManager scheduling, observation and installation real. Substitute only the transfer.
    private fun exercise(success: Boolean) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val factory = object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String,
                workerParameters: WorkerParameters): ListenableWorker? {
                if (workerClassName != ModelDownloadWorker::class.java.name) return null
                return object : CoroutineWorker(appContext, workerParameters) {
                    override suspend fun doWork(): ListenableWorker.Result {
                        if (!success) return ListenableWorker.Result.failure(
                            workDataOf(ModelDownloadWorker.KEY_ERROR to "No space left"))
                        val manager = ModelManager.get(appContext)
                        val part = manager.partFile()
                        RandomAccessFile(part, "rw").use {
                            it.writeBytes("PK")
                            it.setLength(1597913616L)
                        }
                        check(manager.installDownloaded(part))
                        return ListenableWorker.Result.success()
                    }
                }
            }
        }
        WorkManagerTestInitHelper.initializeTestWorkManager(app, Configuration.Builder().setWorkerFactory(factory).build())
        val manager = ModelManager.get(app)
        manager.delete() // app-wide: forget the previous test's download
        assertEquals(ModelManager.State.NotDownloaded, manager.state.value)
        manager.download()
        assertTrue(manager.state.value is ModelManager.State.Downloading)
        val request = WorkManager.getInstance(app).getWorkInfosForUniqueWork(ModelManager.WORK_NAME)
            .get(5, TimeUnit.SECONDS).single()
        WorkManagerTestInitHelper.getTestDriver(app)!!.setAllConstraintsMet(request.id)
        val end = System.nanoTime() + 8_000_000_000L
        while (manager.state.value is ModelManager.State.Downloading && System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        if (success) {
            assertEquals(ModelManager.State.Ready(1597913616L), manager.state.value)
            assertEquals(1597913616L, manager.readyFile()!!.length())
        } else {
            assertEquals(ModelManager.State.Failed("No space left"), manager.state.value)
            assertNull(manager.readyFile())
        }
    }

    @Test fun installed() = exercise(true)
    @Test fun failed() = exercise(false)
}
