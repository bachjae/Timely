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
        data class Downloading(val bytes: Long, val total: Long) : State {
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
                _state.value = when (info.state) {
                    WorkInfo.State.RUNNING, WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> State.Downloading(
                        info.progress.getLong(ModelDownloadWorker.KEY_BYTES, partFile().length()),
                        info.progress.getLong(ModelDownloadWorker.KEY_TOTAL, 0L)
                    )
                    WorkInfo.State.FAILED -> State.Failed(info.outputData.getString(ModelDownloadWorker.KEY_ERROR) ?: "Download failed")
                    else -> currentFileState()
                }
            }
        } }
    }

    val modelFile: File get() = File(context.noBackupFilesDir, "models/$FILE_NAME")
    internal fun partFile() = File(context.noBackupFilesDir, "models/$FILE_NAME.part")

    fun readyFile(): File? = modelFile.takeIf { it.isFile && it.length() >= MIN_BYTES }

    private fun currentFileState(): State = readyFile()?.let { State.Ready(it.length()) } ?: State.NotDownloaded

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

    fun download() {
        modelFile.parentFile?.mkdirs()
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresStorageNotLow(true).build())
            .setInputData(workDataOf(ModelDownloadWorker.KEY_URL to modelUrl))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        _state.value = State.Downloading(partFile().length(), 0)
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
        _state.value = State.NotDownloaded
    }

    /** Copies a .task file the user picked (e.g. downloaded in a browser) into app storage. */
    suspend fun import(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        llm.close()
        val dir = modelFile.parentFile!!.apply { mkdirs() }
        val tmp = File(dir, "$FILE_NAME.import")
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
        }.getOrDefault(false)
        if (ok) {
            modelFile.delete()
            tmp.renameTo(modelFile)
            _state.value = currentFileState()
        } else {
            tmp.delete()
            _state.value = State.Failed("That file isn't a Gemma .task model")
        }
        ok
    }

    companion object {
        const val FILE_NAME = "gemma3-1b-it-int4.task"
        const val DEFAULT_URL = "https://huggingface.co/litert-community/Gemma3-1B-IT/resolve/main/gemma3-1b-it-int4.task"
        /** The int4 model is ~530 MB; anything far smaller is an error page or a truncated file. */
        const val MIN_BYTES = 200L * 1024 * 1024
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
