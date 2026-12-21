package com.example.domain.ai

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Owns the Gemma model file: where it lives, downloading it (resumable, in the background),
 * importing one the user already has, and deleting it. Nothing here runs the model.
 */
class ModelManager private constructor(private val context: Context) {

    sealed interface State {
        data object NotDownloaded : State
        /** [waiting] means queued, not transferring: no Wi‑Fi yet, or between retries. */
        data class Downloading(
            val bytes: Long, val total: Long, val waiting: Boolean = false, val retrying: Boolean = false
        ) : State {
            val fraction: Float get() = if (total > 0) (bytes.toFloat() / total).coerceIn(0f, 1f) else 0f
        }
        data class Importing(val bytes: Long) : State
        data class Ready(val sizeBytes: Long) : State
        data class Failed(val message: String) : State
    }

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(currentFileState())
    val state: StateFlow<State> = _state.asStateFlow()

    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, true))
    /** The user's switch. AI features run only when this is on and the model is [State.Ready]. */
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    val llm = LocalLlm(context) { readyFile() }

    init {
        // WorkManager is absent only in JVM tests; the file state above is then all there is.
        runCatching { WorkManager.getInstance(context) }.getOrNull()?.let { work -> scope.launch {
            work.getWorkInfosForUniqueWorkFlow(WORK_NAME).collect { infos ->
                val info = infos.firstOrNull() ?: return@collect
                _state.value = stateFor(
                    info.state, info.runAttemptCount,
                    info.progress.getLong(ModelDownloadWorker.KEY_BYTES, partFile().length()),
                    info.progress.getLong(ModelDownloadWorker.KEY_TOTAL, 0L),
                    info.outputData.getString(ModelDownloadWorker.KEY_ERROR),
                    currentFileState()
                )
            }
        } }
    }

    val modelFile: File get() = File(context.noBackupFilesDir, "models/$FILE_NAME")
    internal fun partFile() = File(context.noBackupFilesDir, "models/$FILE_NAME.part")

    fun readyFile(): File? = modelFile.takeIf { it.isFile && it.length() >= MIN_BYTES }

    private fun currentFileState(): State = readyFile()?.let { State.Ready(it.length()) } ?: State.NotDownloaded

    /** Bytes of an interrupted download that "Resume" will continue from. */
    val partialBytes: Long get() = partFile().length()

    /** True when Smart add, Plan my day and Travel advice should use the model. */
    val isActive: Boolean get() = _enabled.value && _state.value is State.Ready

    var modelUrl: String
        get() = prefs.getString(KEY_URL, null)?.takeIf { it.isNotBlank() } ?: DEFAULT_URL
        set(value) = prefs.edit().putString(KEY_URL, value.trim()).apply()

    /** Hugging Face read token; the Gemma repository is gated behind its licence. Stays on the device. */
    var token: String
        get() = prefs.getString(KEY_TOKEN, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_TOKEN, value.trim()).apply()

    fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, on).apply()
        _enabled.value = on
        if (!on) llm.close()
    }

    fun download(freeBytes: Long? = null) {
        modelFile.parentFile?.mkdirs()
        val free = freeBytes ?: modelFile.parentFile!!.usableSpace
        spaceProblem(free, EXPECTED_BYTES - partFile().length())?.let {
            _state.value = State.Failed(it)
            return
        }
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
            .setInputData(workDataOf(ModelDownloadWorker.KEY_URL to modelUrl))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        _state.value = State.Downloading(partFile().length(), 0, waiting = true)
    }

    fun cancelDownload() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        _state.value = currentFileState()
    }

    fun delete() {
        cancelDownload()
        llm.close()
        modelFile.delete()
        partFile().delete()
        File(modelFile.parentFile, "$FILE_NAME.import").delete()
        forgetFinishedDownloads()
        _state.value = State.NotDownloaded
    }

    /** Copies a .task file the user picked (e.g. downloaded in a browser) into app storage. */
    suspend fun import(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        llm.close()
        val dir = modelFile.parentFile!!.apply { mkdirs() }
        val tmp = File(dir, "$FILE_NAME.import")
        var copyError: String? = null
        val ok = runCatching {
            context.contentResolver.openInputStream(uri)!!.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(1 shl 16)
                    var copied = 0L
                    var lastReport = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        copied += n
                        if (copied - lastReport > 8_000_000) { lastReport = copied; _state.value = State.Importing(copied) }
                    }
                }
            }
            tmp.length() >= MIN_BYTES && looksLikeTaskBundle(tmp)
        }.getOrElse {
            copyError = "Couldn't copy the file. Check there is enough free space"
            false
        }
        if (ok) {
            modelFile.delete()
            tmp.renameTo(modelFile)
            forgetFinishedDownloads()
            _state.value = currentFileState()
        } else {
            tmp.delete()
            _state.value = State.Failed(copyError ?: "That file isn't a Gemma .task model")
        }
        ok
    }

    /** Stops an old failed download from reappearing as the status after the next start. */
    private fun forgetFinishedDownloads() {
        runCatching { WorkManager.getInstance(context).pruneWork() }
    }

    companion object {
        const val FILE_NAME = "gemma3-1b-it-int4.task"
        const val DEFAULT_URL = "https://huggingface.co/litert-community/Gemma3-1B-IT/resolve/main/gemma3-1b-it-int4.task"
        /** The int4 model is ~530 MB; anything far smaller is an error page or a truncated file. */
        const val MIN_BYTES = 200L * 1024 * 1024
        /** Roughly the published file, used only to check there is room before starting. */
        private const val EXPECTED_BYTES = 560L * 1000 * 1000
        /** Left free for the phone after the model is stored. */
        private const val SPARE_BYTES = 100L * 1000 * 1000

        internal fun spaceProblem(freeBytes: Long, neededBytes: Long): String? {
            val needed = neededBytes.coerceAtLeast(0) + SPARE_BYTES
            return if (freeBytes >= needed) null
            else "Not enough free space: needs about ${needed / 1_000_000} MB, ${freeBytes / 1_000_000} MB free"
        }

        /** MediaPipe's model runtime is 64-bit only. */
        fun unsupportedReason(abis: Array<out String> = android.os.Build.SUPPORTED_ABIS.orEmpty()): String? =
            if (abis.isNotEmpty() && abis.none { it == "arm64-v8a" || it == "x86_64" }) {
                "This phone can't run on-device AI: it needs a 64-bit processor. Quick add still works without it."
            } else null

        internal fun stateFor(
            work: WorkInfo.State, attempts: Int, bytes: Long, total: Long, error: String?, onDisk: State
        ): State = when (work) {
            WorkInfo.State.RUNNING -> State.Downloading(bytes, total)
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED ->
                State.Downloading(bytes, total, waiting = true, retrying = attempts > 0)
            // A model imported after a failed download wins over the stale failure.
            WorkInfo.State.FAILED -> onDisk as? State.Ready ?: State.Failed(error ?: "Download failed")
            else -> onDisk
        }

        internal const val WORK_NAME = "gemma-download"
        private const val PREFS = "on_device_ai"
        private const val KEY_URL = "url"
        private const val KEY_TOKEN = "token"
        private const val KEY_ENABLED = "enabled"

        /** A .task bundle is a zip archive. */
        internal fun looksLikeTaskBundle(file: File): Boolean = runCatching {
            file.inputStream().use { val b = ByteArray(2); it.read(b) == 2 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte() }
        }.getOrDefault(false)

        @Volatile private var instance: ModelManager? = null
        fun get(context: Context): ModelManager =
            instance ?: synchronized(this) { instance ?: ModelManager(context.applicationContext).also { instance = it } }
    }
}
