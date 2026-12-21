// SPDX-License-Identifier: GPL-3.0-or-later
package com.junkfood.seal.util

import android.content.Context
import android.os.Build
import android.util.Log
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import musicflow.audio.TrackTags
import musicflow.audio.MusicFlowDiagnostic
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Metadata is collected independently for every after_move event, including playlists. */
internal object MusicFlowTrackFinalizer {
    const val MARKER = "MUSICFLOW_TRACK:"
    const val PRINT = "after_move:" + MARKER +
        "%(.{filepath,id,title,artist,track,uploader,album,release_year,release_date,track_number,genre,duration,webpage_url})j"
    private const val TAG = "MusicFlowTrack"
    private val extensions = setOf("opus", "ogg", "m4a", "mp3", "flac")
    private val json = Json { ignoreUnknownKeys = true }

    fun read(line: String): JsonObject? = try {
        json.parseToJsonElement(line.removePrefix(MARKER)) as? JsonObject
    } catch (_: Exception) { null }

    fun field(data: JsonObject?, key: String): String? =
        (data?.get(key) as? JsonPrimitive)?.contentOrNull

    fun finish(context: Context, source: File, data: JsonObject, rename: Boolean,
               onWarning: (String) -> Unit = {},
               progress: (String) -> Unit): File {
        if (Build.VERSION.SDK_INT < 26 || source.extension.lowercase(Locale.ROOT) !in extensions)
            return source
        var tags = TrackTags.from(field(data, "title"), field(data, "artist"), field(data, "track"),
            field(data, "uploader"), field(data, "album"), field(data, "release_year"),
            field(data, "release_date"), field(data, "track_number"), field(data, "genre"))
        if (tags.title() == null) return source
        val artist = tags.artist()
        // Catalog lookup is opt-in; ordinary downloads work with no extra network calls.
        if (MUSICFLOW_DISCOGRAPHY.getBoolean() && artist != null && tags.album() == null) {
            progress("MusicFlow: buscando álbum y grabación")
            try {
                val match = MusicFlowDiscography.resolve(VideoInfo(title = tags.title(), artist = artist,
                    track = tags.title(), duration = field(data, "duration")?.toDoubleOrNull()))
                tags = tags.withMatch(match)
                if (match == null) onWarning("catalog: no verified match")
            } catch (e: Exception) {
                if (e is java.util.concurrent.CancellationException || e is InterruptedException) throw e
                onWarning("catalog: " + e.javaClass.simpleName)
                Log.w(TAG, "Catalog unavailable; retaining source metadata")
            }
        }
        val metadata = tags.values()
        if (metadata.isEmpty()) return source
        progress("MusicFlow: escribiendo metadatos sin recodificar")
        val parent = source.parentFile ?: return source
        var dir: File? = null
        var phase = "temporary-output"
        try {
            val work = Files.createTempDirectory(parent.toPath(), ".musicflow-tags-").toFile()
            dir = work
            val output = File(work, "tagged." + source.extension.lowercase(Locale.ROOT))
            val args = mutableListOf("-nostdin", "-v", "error", "-n", "-i", source.absolutePath,
                "-map", "0", "-c", "copy", "-map_metadata", "0")
            metadata.forEach { (key, value) -> args += listOf("-metadata", "$key=$value") }
            args += output.absolutePath
            phase = "stream-copy-tags"
            run(context, "libffmpeg.so", args, work)
            if (!output.isFile || output.length() == 0L) throw IOException("No tagged audio")
            progress("MusicFlow: verificando etiquetas y audio original")
            phase = "verify-tags"
            val probe = run(context, "libffprobe.so", listOf("-v", "error", "-show_entries",
                "stream=codec_name,codec_type:stream_tags:format_tags", "-of", "json", output.absolutePath), work)
            val info = json.parseToJsonElement(probe) as? JsonObject ?: throw IOException("Missing probe")
            val stream = (info["streams"] as? JsonArray)?.filterIsInstance<JsonObject>()
                ?.firstOrNull { field(it, "codec_type") == "audio" } ?: throw IOException("Missing audio stream")
            val tagMap = mutableMapOf<String, String>()
            listOf((info["format"] as? JsonObject)?.get("tags"), stream["tags"]).forEach { element ->
                (element as? JsonObject)?.forEach { (k,v) ->
                    (v as? JsonPrimitive)?.contentOrNull?.let { tagMap[k.lowercase(Locale.ROOT)] = it }
                }
            }
            if (metadata.any { (k,v) -> tagMap[k] != v }) throw IOException("Tag verification failed")
            fun audioHash(file: File): String {
                val value = run(context, "libffmpeg.so", listOf("-nostdin", "-v", "error", "-i",
                    file.absolutePath, "-map", "0:a:0", "-c:a", "copy", "-f", "hash",
                    "-hash", "sha256", "-"), work).trim()
                if (!value.matches(Regex("SHA256=[a-fA-F0-9]{64}"))) throw IOException("Cannot verify audio")
                return value
            }
            phase = "verify-audio-hash"
            if (audioHash(source) != audioHash(output)) throw IOException("Audio packet hash changed")
            phase = "publish-file"
            val stem = if (rename) tags.fileStem() else null
            val target = if (stem == null) source else File(parent, "$stem.${source.extension}")
            if (target.canonicalFile == source.canonicalFile) {
                Files.move(output.toPath(), source.toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING)
                progress("MusicFlow: metadatos verificados")
                return source
            }
            // Never overwrite another song. Same-name editions receive a numeric suffix.
            var destination = target
            for (index in 1..1000) {
                try {
                    Files.move(output.toPath(), destination.toPath())
                    if (!destination.isFile || destination.length() == 0L) throw IOException("Cannot publish audio")
                    if (!source.delete()) {
                        onWarning("publish-file: original also retained")
                        Log.w(TAG, "Tagged copy published; original retained")
                    }
                    progress("MusicFlow: archivo renombrado y verificado")
                    return destination
                } catch (e: java.nio.file.FileAlreadyExistsException) {
                    destination = File(parent, "$stem ($index).${source.extension}")
                }
            }
            throw IOException("Too many name collisions")
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            Log.w(TAG, "Tag processing interrupted; retaining original")
            progress("MusicFlow: etiquetas interrumpidas en " + phase + "; audio conservado")
            throw e
        } catch (e: Exception) {
            if (e is java.util.concurrent.CancellationException) throw e
            onWarning(phase + ": " + e.javaClass.simpleName)
            Log.w(TAG, MusicFlowDiagnostic.report(e, phase))
            progress("MusicFlow: etiquetas no verificadas en " + phase + " (" + e.javaClass.simpleName + "); audio conservado")
        } finally {
            dir?.deleteRecursively()
        }
        return source
    }

    private fun run(context: Context, binary: String, args: List<String>, dir: File): String {
        val bin = File(context.applicationInfo.nativeLibraryDir, binary)
        if (!bin.canExecute()) throw IOException("Missing audio utility")
        val log = File(dir, "process.log")
        val pkg = File(context.noBackupFilesDir, "youtubedl-android/packages")
        val proc = ProcessBuilder(listOf(bin.absolutePath) + args).apply {
            environment()["LD_LIBRARY_PATH"] = listOf("python", "ffmpeg").joinToString(":") {
                File(pkg, "$it/usr/lib").absolutePath
            }
            redirectErrorStream(true)
            redirectOutput(log)
        }.start()
        try {
            if (!proc.waitFor(90, TimeUnit.SECONDS)) throw IOException("Audio utility timed out")
            if (proc.exitValue() != 0 || log.length() > 1024 * 1024) throw IOException("Audio utility failed")
            return log.readText()
        } finally { if (proc.isAlive) proc.destroyForcibly() }
    }
}
