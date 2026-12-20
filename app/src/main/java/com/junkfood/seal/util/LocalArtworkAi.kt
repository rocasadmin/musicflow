// SPDX-License-Identifier: GPL-3.0-or-later
package com.junkfood.seal.util

import android.content.Context
import android.util.Log
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import musicflow.metadata.WordPieceTokenizer
import java.io.File
import java.nio.LongBuffer
import java.security.MessageDigest
import kotlin.math.sqrt

/** Local MiniLM semantic ranker, not a remote API or a source of artwork. */
internal class LocalArtworkAi private constructor(context: Context) {
    private val env = OrtEnvironment.getEnvironment()
    private val tokenizer = WordPieceTokenizer(context.assets.open("musicflow-ai/vocab.txt").bufferedReader(Charsets.UTF_8).use { it.readLines() })
    private val session: OrtSession
    private val cache = object : LinkedHashMap<String, FloatArray>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FloatArray>?): Boolean = size > 64
    }
    init {
        val file = File(context.noBackupFilesDir, "musicflow-minilm-0.0.9.onnx")
        if (!file.isFile || digest(file) != MODEL_HASH) {
            val temp = File(file.parentFile, file.name + ".tmp")
            try {
                context.assets.open("musicflow-ai/model.onnx").use { input -> temp.outputStream().use { input.copyTo(it) } }
                check(digest(temp) == MODEL_HASH) { "MusicFlow model checksum mismatch" }
                check(temp.renameTo(file)) { "Cannot install local AI model" }
            } finally { temp.delete() }
        }
        session = OrtSession.SessionOptions().use { opts ->
            opts.setIntraOpNumThreads(2)
            opts.setInterOpNumThreads(1)
            env.createSession(file.absolutePath, opts)
        }
    }
    @Synchronized fun score(query: String, candidate: String): Double {
        if (Thread.currentThread().isInterrupted) throw InterruptedException()
        val a = embedding(query)
        val b = embedding(candidate)
        var dot = 0.0
        for (i in a.indices) dot += a[i].toDouble() * b[i].toDouble()
        return dot.coerceIn(-1.0, 1.0)
    }
    @Suppress("UNCHECKED_CAST")
    private fun embedding(text: String): FloatArray {
        val key = text.take(400)
        cache[key]?.let { return it }
        val ids = tokenizer.encode(key, 64)
        val shape = longArrayOf(1, ids.size.toLong())
        val mask = LongArray(ids.size) { 1L }
        val types = LongArray(ids.size)
        val result = FloatArray(384)
        OnnxTensor.createTensor(env, LongBuffer.wrap(ids), shape).use { input ->
            OnnxTensor.createTensor(env, LongBuffer.wrap(mask), shape).use { attention ->
                OnnxTensor.createTensor(env, LongBuffer.wrap(types), shape).use { segments ->
                    val feed = mutableMapOf("input_ids" to input, "attention_mask" to attention)
                    if (session.inputNames.contains("token_type_ids")) feed["token_type_ids"] = segments
                    session.run(feed).use { out ->
                        val value = out[0].value as Array<Array<FloatArray>>
                        check(value.size == 1 && value[0].size == ids.size)
                        for (token in value[0]) {
                            check(token.size == result.size)
                            for (i in token.indices) result[i] += token[i] / ids.size
                        }
                    }
                }
            }
        }
        val norm = sqrt(result.sumOf { it.toDouble() * it.toDouble() })
        check(norm.isFinite() && norm > 0.000001)
        for (i in result.indices) result[i] = (result[i] / norm).toFloat()
        cache[key] = result
        return result
    }
    companion object {
        private const val MODEL_HASH = "4278337fd0ff3c68bfb6291042cad8ab363e1d9fbc43dcb499fe91c871902474"
        @Volatile private var instance: LocalArtworkAi? = null
        @Volatile private var unavailable = false
        private fun digest(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { stream ->
                val buf = ByteArray(8192)
                while (true) { val n = stream.read(buf); if (n < 0) break; md.update(buf, 0, n) }
            }
            return md.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        }
        @Synchronized fun get(context: Context): LocalArtworkAi? {
            if (unavailable) return null
            instance?.let { return it }
            return try { LocalArtworkAi(context.applicationContext).also { instance = it } }
            catch (e: Exception) { Log.w("MusicFlowArtwork", "Local AI unavailable: " + e.javaClass.simpleName); unavailable = true; null }
            catch (e: LinkageError) { Log.w("MusicFlowArtwork", "Local AI native runtime unavailable"); unavailable = true; null }
        }
        fun safeScore(context: Context, query: String, candidate: String): Double {
            if (Thread.currentThread().isInterrupted) throw InterruptedException()
            return try { get(context)?.score(query, candidate) ?: Double.NaN }
            catch (e: InterruptedException) { throw e }
            catch (e: Exception) { Log.w("MusicFlowArtwork", "Local AI ranking failed: " + e.javaClass.simpleName); Double.NaN }
            catch (e: LinkageError) { Double.NaN }
        }
    }
}
