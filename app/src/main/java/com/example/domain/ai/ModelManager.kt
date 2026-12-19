package com.example.domain.ai

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * MiniLM ships with the app. A generative model is optional: one tap downloads Qwen 2.5 1.5B
 * (Apache 2.0, no account or token), or the user imports any MediaPipe .task bundle.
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
    private val _state = MutableStateFlow(currentFileState())
    val state: StateFlow<State> = _state.asStateFlow()

    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, true))
    /** Applies to both bundled and imported models. */
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    val llm = LocalLlm(context, chatMl = { family == Family.CHATML }) { if (_enabled.value) readyFile() else null }

    val offline = OfflinePlanner(MiniLm { context.assets.open("minilm/$it") })

    init {
        // Discard credentials left by the 1.0 demo; the default model needs none.
        prefs.edit().remove("token").remove("url").apply()
        // WorkManager is absent only in JVM tests.
        runCatching { WorkManager.getInstance(context) }.getOrNull()?.let { work ->
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
                work.getWorkInfosForUniqueWorkFlow(WORK_NAME).collect { infos ->
                    updateDownloadState(infos)
                }
            }
        }
    }

    internal fun updateDownloadState(infos: List<WorkInfo>) {
        if (_state.value is State.Importing) return
        val info = infos.firstOrNull { !it.state.isFinished } ?: infos.firstOrNull()
        if (info == null) {
            if (_state.value is State.Downloading) _state.value = currentFileState()
            return
        }
        _state.value = when (info.state) {
            WorkInfo.State.RUNNING, WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> State.Downloading(
                info.progress.getLong(ModelDownloadWorker.KEY_BYTES, partFile().length()),
                info.progress.getLong(ModelDownloadWorker.KEY_TOTAL, DOWNLOAD_BYTES)
            )
            WorkInfo.State.FAILED -> readyFile()?.let { State.Ready(it.length()) } ?: State.Failed(info.outputData.getString(ModelDownloadWorker.KEY_ERROR) ?: "Download failed. Try again on Wi-Fi.")
            else -> currentFileState()
        }
    }

    /** Chat format of the installed model; downloads are Qwen, imports are assumed Gemma. */
    val family: Family get() = Family.valueOf(prefs.getString(KEY_FAMILY, null) ?: Family.GEMMA.name)

    enum class Family { GEMMA, CHATML }

    /** The Today card offering the smart model was closed. */
    var offerDismissed: Boolean
        get() = prefs.getBoolean(KEY_OFFER_DISMISSED, false)
        set(value) = prefs.edit().putBoolean(KEY_OFFER_DISMISSED, value).apply()

    /** Downloads the default model in the background, resuming after drops. Wi-Fi only. */
    fun download() {
        if (_state.value is State.Importing || _state.value is State.Downloading) return
        modelFile.parentFile?.mkdirs()
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresStorageNotLow(true).build())
            .setInputData(workDataOf(ModelDownloadWorker.KEY_URL to DOWNLOAD_URL))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        _state.value = State.Downloading(partFile().length(), DOWNLOAD_BYTES)
    }

    fun cancelDownload() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        partFile().delete()
        _state.value = currentFileState()
    }

    /** Called by the worker once the file is complete and verified. */
    internal suspend fun installDownloaded(part: File): Boolean = llm.whileClosed {
        part.renameTo(modelFile).also {
            if (it) prefs.edit().putString(KEY_FAMILY, Family.CHATML.name).apply()
            // Ready at once, not only when WorkManager next reports the job.
            _state.value = currentFileState()
        }
    }

    val modelFile: File get() = File(context.noBackupFilesDir, "models/$FILE_NAME")
    internal fun partFile() = File(context.noBackupFilesDir, "models/$FILE_NAME.part")

    fun readyFile(): File? = modelFile.takeIf { it.isFile && it.length() >= MIN_BYTES }

    private fun currentFileState(): State = readyFile()?.let { State.Ready(it.length()) } ?: State.NotDownloaded

    val isActive: Boolean get() = _enabled.value

    fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, on).apply()
        _enabled.value = on
        if (!on) llm.releaseLater()
    }

    fun delete() {
        runCatching { WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME) }
        llm.releaseLater()
        modelFile.delete()
        partFile().delete()
        _state.value = State.NotDownloaded
    }

    /** Copies a .task file the user picked (e.g. downloaded in a browser) into app storage. */
    suspend fun import(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        if (_state.value is State.Downloading || _state.value is State.Importing) return@withContext false
        _state.value = State.Importing(0)
        val dir = modelFile.parentFile!!.apply { mkdirs() }
        val tmp = File(dir, "$FILE_NAME.import")
        var copyFailed = false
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
        }.getOrElse { e -> copyFailed = e is java.io.IOException; false }
        // Swapped while no request runs, so nothing keeps using or reloads the old file.
        val installed = ok && llm.whileClosed {
            tmp.renameTo(modelFile).also { if (it) prefs.edit().putString(KEY_FAMILY, familyOf(displayName(uri)).name).apply() }
        }
        if (installed) {
            _state.value = currentFileState()
        } else {
            tmp.delete()
            _state.value = State.Failed(
                if (copyFailed) "Couldn't copy the model. Free up some storage and try again."
                else "That file isn't a model Timely can use. Pick a MediaPipe .task file."
            )
        }
        installed
    }

    private fun displayName(uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull().orEmpty()

    companion object {
        /** Prompt format from the bundle's file name: Qwen and other ChatML models, else Gemma. */
        internal fun familyOf(fileName: String): Family =
            if (Regex("(?i)qwen|smollm|phi-?[34]|chatml").containsMatchIn(fileName)) Family.CHATML else Family.GEMMA

        const val FILE_NAME = "gemma3-1b-it-int4.task"
        /** Qwen 2.5 1.5B Instruct, int8, from Google's LiteRT community. Public: no sign-in. */
        const val DOWNLOAD_URL = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"
        /** Shown before the server reports a size. */
        const val DOWNLOAD_BYTES = 1_600_000_000L
        internal const val WORK_NAME = "model-download"
        private const val KEY_FAMILY = "family"
        private const val KEY_OFFER_DISMISSED = "offer_dismissed"
        /** The int4 model is ~530 MB; anything far smaller is an error page or a truncated file. */
        const val MIN_BYTES = 200L * 1024 * 1024
        private const val PREFS = "on_device_ai"
        private const val KEY_ENABLED = "enabled"

        /** A .task bundle is a zip archive. */
        /**
         * A MediaPipe .task is a ZIP of weights, tokenizer and metadata. Its writer may pad the
         * start for alignment, so the file needn't begin with "PK": read the central directory.
         */
        internal fun looksLikeTaskBundle(file: File): Boolean = runCatching {
            java.util.zip.ZipFile(file).use { zip -> zip.size() > 0 }
        }.getOrDefault(false)

        @Volatile private var instance: ModelManager? = null
        fun get(context: Context): ModelManager =
            instance ?: synchronized(this) { instance ?: ModelManager(context.applicationContext).also { instance = it } }
    }
}
