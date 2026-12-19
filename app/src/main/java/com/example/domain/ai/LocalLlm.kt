package com.example.domain.ai

import android.content.Context
import android.util.Log
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import com.google.mediapipe.tasks.genai.llminference.PromptTemplates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.concurrent.ExecutionException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Something that turns a prompt into text. The app uses [LocalLlm]; tests use a fake. */
fun interface TextGenerator {
    /** The model's answer, or null if it isn't available or took too long. */
    suspend fun generate(prompt: String): String?
}

/**
 * Gemma 3 1B through MediaPipe LLM Inference, entirely on the device. The engine (~1 GB of RAM)
 * loads on first use and is closed after a minute idle. One request runs at a time.
 */
/** Suspends until the future completes; cancelling the coroutine stops generation. */
private suspend fun <T> ListenableFuture<T>.await(onCancel: () -> Unit): T =
    suspendCancellableCoroutine { cont ->
        addListener({
            try {
                cont.resume(get())
            } catch (e: ExecutionException) {
                cont.resumeWithException(e.cause ?: e)
            } catch (e: java.util.concurrent.CancellationException) {
                cont.cancel(e)
            }
        }, Runnable::run)
        cont.invokeOnCancellation { runCatching(onCancel) }
    }

class LocalLlm(
    private val context: Context,
    /** True when the installed model uses ChatML (Qwen) rather than Gemma's turn markers. */
    private val chatMl: () -> Boolean = { false },
    private val modelFile: () -> File?
) : TextGenerator {

    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var engine: LlmInference? = null
    private var loadedPath: String? = null
    private var idleJob: Job? = null

    /** Set when the engine can't load on this device (no native library, bad file). */
    @Volatile var lastError: String? = null
        private set

    private val gemmaTemplates: PromptTemplates = PromptTemplates.builder()
        .setUserPrefix("<start_of_turn>user\n")
        .setUserSuffix("<end_of_turn>\n")
        .setModelPrefix("<start_of_turn>model\n")
        .setModelSuffix("<end_of_turn>\n")
        .setSystemPrefix("")
        .setSystemSuffix("")
        .build()

    private val chatMlTemplates: PromptTemplates = PromptTemplates.builder()
        .setUserPrefix("<|im_start|>user\n")
        .setUserSuffix("<|im_end|>\n")
        .setModelPrefix("<|im_start|>assistant\n")
        .setModelSuffix("<|im_end|>\n")
        .setSystemPrefix("<|im_start|>system\n")
        .setSystemSuffix("<|im_end|>\n")
        .build()

    private fun open(file: File): LlmInference? {
        engine?.let { if (loadedPath == file.path) return it }
        close()
        return try {
            val options = LlmInference.LlmInferenceOptions.builder()
                .setModelPath(file.path)
                .setMaxTokens(1280)
                .setMaxTopK(40)
                .setPreferredBackend(LlmInference.Backend.CPU)
                .build()
            LlmInference.createFromOptions(context, options).also {
                engine = it; loadedPath = file.path; lastError = null
            }
        } catch (t: Throwable) {
            // UnsatisfiedLinkError on 32-bit devices, RuntimeException for a damaged file.
            Log.w(TAG, "Model load failed", t)
            lastError = t.message ?: t.javaClass.simpleName
            null
        }
    }

    override suspend fun generate(prompt: String): String? = withContext(Dispatchers.Default) {
        if (modelFile() == null) return@withContext null
        mutex.withLock {
            // Checked again under the lock: AI may have been switched off or the model removed.
            val file = modelFile() ?: return@withLock null
            idleJob?.cancel()
            val llm = open(file) ?: return@withLock null
            val session = runCatching {
                LlmInferenceSession.createFromOptions(
                    llm,
                    LlmInferenceSession.LlmInferenceSessionOptions.builder()
                        .setTemperature(0.2f)
                        .setTopK(20)
                        .setTopP(0.9f)
                        .setRandomSeed(7)
                        .setPromptTemplates(if (chatMl()) chatMlTemplates else gemmaTemplates)
                        .build()
                )
            }.onFailure { Log.w(TAG, "Session failed", it) }.getOrNull() ?: return@withLock null
            val answer = try {
                session.addQueryChunk(prompt)
                withTimeoutOrNull(TIMEOUT_MS) { session.generateResponseAsync().await { session.cancelGenerateResponseAsync() } }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                Log.w(TAG, "Generation failed", t)
                null
            } finally {
                runCatching { session.close() }
            }
            idleJob = scope.launch { delay(IDLE_MS); mutex.withLock { close() } }
            answer
        }
    }

    /** Closes the engine once no request is using it. */
    suspend fun release() = mutex.withLock { idleJob?.cancel(); close() }

    /** Runs [block] with the engine closed and no request running, e.g. to swap the model file. */
    suspend fun <T> whileClosed(block: () -> T): T = mutex.withLock { idleJob?.cancel(); close(); block() }

    /** [release] without waiting, for callers on the main thread. */
    fun releaseLater() { scope.launch { release() } }

    private fun close() {
        runCatching { engine?.close() }
        engine = null
        loadedPath = null
    }

    companion object {
        private const val TAG = "LocalLlm"
        private const val TIMEOUT_MS = 25_000L
        private const val IDLE_MS = 60_000L
    }
}
