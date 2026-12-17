package com.example.domain.ai

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** MiniLM ships with the app. A user-supplied Gemma bundle is optional. */
class ModelManager private constructor(private val context: Context) {

    sealed interface State {
        data object NotDownloaded : State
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

    val llm = LocalLlm(context) { if (_enabled.value) readyFile() else null }

    val offline = OfflinePlanner(MiniLm { context.assets.open("minilm/$it") })

    init {
        // Discard credentials and partial downloads left by the 1.0 demo.
        prefs.edit().remove("token").remove("url").apply()
        partFile().delete()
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
        llm.releaseLater()
        modelFile.delete()
        partFile().delete()
        _state.value = State.NotDownloaded
    }

    /** Copies a .task file the user picked (e.g. downloaded in a browser) into app storage. */
    suspend fun import(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        _state.value = State.Importing(0)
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
        // Swapped while no request runs, so nothing keeps using or reloads the old file.
        val installed = ok && llm.whileClosed { tmp.renameTo(modelFile) }
        if (installed) {
            _state.value = currentFileState()
        } else {
            tmp.delete()
            _state.value = State.Failed("That file isn't a Gemma .task model")
        }
        installed
    }

    companion object {
        const val FILE_NAME = "gemma3-1b-it-int4.task"
        /** The int4 model is ~530 MB; anything far smaller is an error page or a truncated file. */
        const val MIN_BYTES = 200L * 1024 * 1024
        private const val PREFS = "on_device_ai"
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
