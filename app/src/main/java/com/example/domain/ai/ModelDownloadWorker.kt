package com.example.domain.ai

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Downloads the model to a `.part` file and renames it into place once complete. Every attempt
 * resumes with an HTTP Range request, so a download cut off by the network, a reboot or
 * WorkManager's time limit carries on where it stopped.
 */
class ModelDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val manager = ModelManager.get(applicationContext)
        val url = inputData.getString(KEY_URL) ?: return@withContext Result.failure(error("No download address"))
        val part = manager.partFile().apply { parentFile?.mkdirs() }
        val existing = part.length()
        var expected = 0L
        val request = Request.Builder().url(url).apply {
            if (existing > 0) header("Range", "bytes=$existing-")
        }.build()

        try {
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    401, 403, 404 -> return@withContext Result.failure(error("The model isn't available right now (${response.code}). Try again later or import a file."))
                    416 -> { part.delete(); return@withContext retryOrFail("Couldn’t resume the model download. Try again.") }
                }
                val resumed = response.code == 206
                if (!resumed && response.code != 200) return@withContext retryOrFail("Server error ${response.code}")
                val body = response.body
                val start = if (resumed) existing else 0L
                val total = if (resumed) {
                    val fields = response.header("Content-Range")?.let { CONTENT_RANGE.matchEntire(it) }?.groupValues
                    val size = fields?.get(3)?.toLongOrNull()
                    if (fields == null || size == null || size <= start || fields[1].toLongOrNull() != start ||
                        fields[2].toLongOrNull() != size - 1 ||
                        (body.contentLength() >= 0 && body.contentLength() != size - start)) {
                        part.delete()
                        return@withContext retryOrFail("Couldn’t resume the model download. Try again.")
                    }
                    size
                } else body.contentLength().coerceAtLeast(0)
                ensureActive()
                expected = total
                FileOutputStream(part, resumed).use { out ->
                    body.byteStream().use { input ->
                        val buf = ByteArray(1 shl 16)
                        var written = start
                        var lastReport = 0L
                        while (true) {
                            ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            written += n
                            if (written - lastReport >= 4_000_000) {
                                lastReport = written
                                setProgress(workDataOf(KEY_BYTES to written, KEY_TOTAL to total))
                            }
                        }
                    }
                }
            }
        } catch (e: IOException) {
            return@withContext retryOrFail(e.message ?: "Connection lost")
        }
        // Stopped short (server closed early): keep the bytes and resume on the next attempt.
        if (expected > 0 && part.length() < expected) return@withContext retryOrFail("Download interrupted")
        if (expected > 0 && part.length() > expected) { part.delete(); return@withContext retryOrFail("Couldn’t resume the model download. Try again.") }

        if (part.length() < minBytes || !ModelManager.looksLikeTaskBundle(part)) {
            part.delete()
            return@withContext Result.failure(error("The download wasn't a model file. Try again."))
        }
        ensureActive()
        if (!manager.installDownloaded(part)) return@withContext Result.failure(error("Couldn't save the model. Free up some space."))
        Result.success()
    }

    private fun retryOrFail(message: String): Result =
        if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure(error(message))

    private fun error(message: String) = workDataOf(KEY_ERROR to message)

    companion object {
        const val KEY_URL = "url"
        const val KEY_BYTES = "bytes"
        const val KEY_TOTAL = "total"
        const val KEY_ERROR = "error"
        private const val MAX_ATTEMPTS = 20
        /** Smallest real model; tests lower it so they needn't stream 200 MB. */
        @androidx.annotation.VisibleForTesting internal var minBytes = ModelManager.MIN_BYTES
        /** "bytes 100-199/1000": start, end, total. */
        private val CONTENT_RANGE = Regex("""bytes (\d+)-(\d+)/(\d+)""", RegexOption.IGNORE_CASE)
    }
}
