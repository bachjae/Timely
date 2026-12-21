package com.example.domain.ai

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.R
import com.example.domain.notifications.AppNotifications
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Downloads the model to a `.part` file, resuming with an HTTP Range request after any
 * interruption, and renames it into place once complete. Runs as a foreground job with a
 * progress notification so a ~530 MB download survives the app leaving the screen.
 */
class ModelDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    override suspend fun getForegroundInfo(): ForegroundInfo = foreground(0, 0)

    private fun foreground(bytes: Long, total: Long): ForegroundInfo {
        AppNotifications.ensureChannels(applicationContext)
        val percent = if (total > 0) (bytes * 100 / total).toInt() else 0
        val notification = NotificationCompat.Builder(applicationContext, AppNotifications.CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_stat_timely)
            .setContentTitle("Downloading on-device AI")
            .setContentText(if (total > 0) "$percent% of ${total / 1_000_000} MB" else "Starting")
            .setProgress(100, percent, total <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val manager = ModelManager.get(applicationContext)
        val url = inputData.getString(KEY_URL) ?: return@withContext Result.failure(error("No download address"))
        val part = manager.partFile().apply { parentFile?.mkdirs() }
        runCatching { setForeground(foreground(part.length(), 0)) }

        val existing = part.length()
        val request = Request.Builder().url(url).apply {
            manager.token.takeIf { it.isNotBlank() }?.let { header("Authorization", "Bearer $it") }
            if (existing > 0) header("Range", "bytes=$existing-")
        }.build()

        try {
            client.newCall(request).execute().use { response ->
                permanentError(response.code, manager.token.isNotBlank())?.let {
                    return@withContext Result.failure(error(it))
                }
                if (response.code == 416) { part.delete(); return@withContext Result.retry() }
                if (!response.isSuccessful) return@withContext retryOrFail("Server error ${response.code}")
                val body = response.body
                val resumed = response.code == 206
                val start = if (resumed) existing else 0L
                val total = start + body.contentLength().coerceAtLeast(0)
                ModelManager.spaceProblem(part.parentFile!!.usableSpace, total - start)?.let {
                    return@withContext Result.failure(error(it))
                }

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
                                runCatching { setForeground(foreground(written, total)) }
                            }
                        }
                    }
                }
            }
        } catch (e: IOException) {
            // Retrying can't help a full disk; the part file is kept so the download can resume.
            if (part.parentFile!!.usableSpace < 1_000_000) {
                return@withContext Result.failure(error("Your phone ran out of space. Free some up, then resume"))
            }
            return@withContext retryOrFail(e.message ?: "Connection lost")
        }

        if (part.length() < ModelManager.MIN_BYTES || !ModelManager.looksLikeTaskBundle(part)) {
            part.delete()
            return@withContext Result.failure(error("The download wasn't a model file. Check the address"))
        }
        manager.modelFile.delete()
        if (!part.renameTo(manager.modelFile)) return@withContext Result.failure(error("Couldn't save the model"))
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
        private const val NOTIFICATION_ID = 7301
        private const val MAX_ATTEMPTS = 8

        /** What to tell the user for a response that retrying won't fix, or null. */
        internal fun permanentError(code: Int, hasToken: Boolean): String? = when (code) {
            401, 403 ->
                if (!hasToken) "Gemma needs a Hugging Face token: accept the licence, then add a read token"
                else "Hugging Face refused the token. Check it has read access and the licence is accepted"
            404 -> "Model not found at that address"
            else -> null
        }
    }
}
