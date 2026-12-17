package com.example.domain.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.InputStream
import java.nio.LongBuffer
import java.text.Normalizer
import kotlin.math.sqrt

/** English uncased WordPiece, mean pooling and cosine similarity for all-MiniLM-L6-v2. */
class MiniLm(private val asset: (String) -> InputStream) {
    private val vocab by lazy {
        asset("vocab.txt").bufferedReader().useLines { lines ->
            lines.withIndex().associate { it.value to it.index.toLong() }
        }
    }
    private val env by lazy { OrtEnvironment.getEnvironment() }
    private val session by lazy {
        OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(2)
            asset("model.onnx").use { env.createSession(it.readBytes(), options) }
        }
    }

    private val tokens = Regex("""[\p{L}\p{N}]+|[^\s\p{C}]""")
    private fun encode(text: String): LongArray {
        val input = Normalizer.normalize(text.take(512).lowercase(), Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "")
        val ids = mutableListOf(vocab.getValue("[CLS]"))
        for (token in tokens.findAll(input)) {
            val word = token.value
            var start = 0
            val before = ids.size
            while (start < word.length && ids.size < 63) {
                var end = word.length.coerceAtMost(start + 100)
                var id: Long? = null
                while (end > start) {
                    id = vocab[(if (start == 0) "" else "##") + word.substring(start, end)]
                    if (id != null) break
                    end--
                }
                if (id == null) {
                    ids.subList(before, ids.size).clear()
                    ids.add(vocab.getValue("[UNK]"))
                    break
                }
                ids.add(id)
                start = end
            }
            if (ids.size >= 63) break
        }
        ids.add(vocab.getValue("[SEP]"))
        return ids.toLongArray()
    }

    private fun embed(text: String): FloatArray {
        val ids = encode(text)
        val shape = longArrayOf(1, ids.size.toLong())
        fun tensor(data: LongArray) = OnnxTensor.createTensor(env, LongBuffer.wrap(data), shape)
        tensor(ids).use { input ->
            tensor(LongArray(ids.size) { 1L }).use { mask ->
                tensor(LongArray(ids.size)).use { types ->
                    val feeds = mapOf("input_ids" to input, "attention_mask" to mask, "token_type_ids" to types)
                    session.run(feeds).use { result ->
                        val output = result[0] as OnnxTensor
                        val buffer = output.floatBuffer
                        val pooled = FloatArray(output.info.shape.last().toInt())
                        repeat(ids.size) {
                            for (i in pooled.indices) pooled[i] += buffer.get()
                        }
                        val norm = sqrt(pooled.fold(0f) { sum, v -> sum + v * v }).coerceAtLeast(1e-8f)
                        return FloatArray(pooled.size) { pooled[it] / norm }
                    }
                }
            }
        }
    }

    // Compare against examples, never construct dates, names or coordinates from vectors.
    enum class Intent(val examples: List<String>, val preferredMinute: Int) {
        EVENT(listOf("team meeting and project review", "doctor or dentist appointment", "class, interview or conference", "lunch or dinner with friends",
            "standup, sync or one-on-one call with my manager", "haircut, massage or vet appointment", "flight, train or bus to another city", "party, wedding, concert or game"), 780),
        ERRAND(listOf("pay rent or a bill", "buy groceries and pick up milk", "call mum, send email or reply to messages",
            "pick up dry cleaning or a parcel at the post office", "fix the bike, renew passport or book a repair"), 960),
        DEEP(listOf("write a report or design a project", "study for an exam or work on code",
            "finish the slides, plan the budget or read a book", "practice piano or learn a language"), 540),
        ROUTINE(listOf("evening run, workout at the gym", "cook dinner and wash dishes",
            "walk the dog, meditate or do yoga", "laundry, take out the trash and clean the house"), 1080)
    }

    private val references by lazy { Intent.entries.associateWith { it.examples.map(::embed) } }

    @Synchronized
    fun classify(text: String): Intent? {
        val vector = embed(text)
        val scores = references.mapValues { (_, examples) ->
            examples.maxOf { example -> vector.indices.fold(0f) { sum, i -> sum + vector[i] * example[i] } }
        }.entries.sortedByDescending { it.value }
        val best = scores.first()
        return best.key.takeIf { best.value >= .30f && best.value - scores[1].value >= .035f }
    }
}
