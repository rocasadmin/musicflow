/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.junkfood.seal.util

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.util.Log
import musicflow.metadata.ArtworkResolver
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import android.media.MediaMetadataRetriever
import android.os.Build
import musicflow.metadata.CoverArtClient
import musicflow.metadata.MetadataTransport
import musicflow.metadata.MusicBrainzResolver
import musicflow.metadata.RecordingMatcher
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Opt-in mode for new, ordinary audio downloads only. Never edits existing library files. */
internal object MusicFlowDiscography {
    private val transport by lazy { MetadataTransport("MusicFlow/0.0.10 (https://github.com/rocasadmin/musicflow)") }
    private val resolver by lazy { MusicBrainzResolver(transport) }
    private val artworkResolver by lazy { ArtworkResolver(transport, CoverArtClient()) { cover ->
        val bytes = cover.bytes()
        val opt = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opt)
        opt.outWidth in 100..2048 && opt.outHeight in 100..2048
    } }

    data class Stage(val dir: File, val destination: File, val match: RecordingMatcher.Candidate, val playlistIndex: Int)

    fun resolve(info: VideoInfo): RecordingMatcher.Candidate? {
        if (Build.VERSION.SDK_INT < 26 || Thread.currentThread().isInterrupted) return null
        val duration = info.duration?.takeIf { it.isFinite() && it > 0 && it < 86400 } ?: return null
        val parts = info.title.split(" - ", limit = 2)
        val artist = info.artist?.takeIf { it.isNotBlank() }
            ?: info.uploader?.takeIf { it.endsWith(" - Topic", ignoreCase = true) }?.dropLast(8)
            ?: parts.firstOrNull()?.takeIf { parts.size == 2 }
            ?: return null
        val title = info.track?.takeIf { it.isNotBlank() }
            ?: if (parts.size == 2 && RecordingMatcher.artistKey(parts[0]) == RecordingMatcher.artistKey(artist)) parts[1] else info.title
        return try {
            val resolution = resolver.resolve(RecordingMatcher.Input(title, artist, (duration * 1000).toLong()))
            if (resolution.status() == MusicBrainzResolver.Status.MATCHED) resolution.candidate() else null
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            null
        } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }
    }

    fun createStage(destination: File, match: RecordingMatcher.Candidate, playlistIndex: Int): Stage {
        val root = destination.canonicalFile
        if (!root.isDirectory && !root.mkdirs()) throw IOException("Cannot create MusicFlow download directory")
        val dir = File(root, ".musicflow-" + UUID.randomUUID())
        if (!dir.mkdir()) throw IOException("Cannot create MusicFlow staging directory")
        return Stage(dir, root, match, playlistIndex)
    }

    fun finish(context: Context, stage: Stage, artworkProvider: ((String) -> CoverArtClient.Cover?)? = null): File {
        // The directory is uniquely allocated for this task; reject ambiguous or non-audio output.
        val root = stage.dir.canonicalFile
        val audio = root.walkTopDown().filter {
            it.isFile && it.extension.lowercase() in setOf("mp3", "m4a") &&
                it.canonicalPath.startsWith(root.path + File.separator) && !Files.isSymbolicLink(it.toPath())
        }.toList().singleOrNull() ?: throw IOException("Expected exactly one MP3/M4A in MusicFlow staging")
        val relativeParent = audio.parentFile!!.relativeTo(root)
        val targetDir = File(stage.destination, relativeParent.path).canonicalFile
        if (targetDir != stage.destination && !targetDir.path.startsWith(stage.destination.path + File.separator))
            throw IOException("Invalid MusicFlow destination")
        if (!targetDir.isDirectory && !targetDir.mkdirs()) throw IOException("Cannot create album directory")
        val match = stage.match
        val extension = audio.extension.lowercase()
        val processed = File(root, "verified-" + UUID.randomUUID() + "." + extension)
        val artwork = try {
            if (artworkProvider != null) artworkProvider(match.releaseId())
            else {
                val ranker = if (MUSICFLOW_LOCAL_AI.getBoolean()) ArtworkResolver.SemanticRanker { query, title ->
                    LocalArtworkAi.safeScore(context, query, title)
                } else null
                artworkResolver.resolve(match, ranker)?.also { Log.i("MusicFlowArtwork", "Cover source: " + it.source()) }?.cover()
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt(); throw IOException("MusicFlow cancelled", e)
        } catch (_: IOException) { null }
        val existingPicture = embeddedPicture(audio)
        val art = artwork?.let {
            val bytes = it.bytes()
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            if (options.outWidth !in 1..2048 || options.outHeight !in 1..2048) null
            else {
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bitmap == null) null else try {
                    val file = File(root, "musicflow-cover.jpg")
                    file.outputStream().use { out ->
                        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out))
                            throw IOException("Cannot encode original artwork")
                    }
                    file
                } finally { bitmap.recycle() }
            }
        }
        val expectedPicture = art?.readBytes() ?: existingPicture
        if (art == null) Log.i("MusicFlowArtwork", if (existingPicture != null) "No verified cover; retaining existing artwork" else "No verified cover; no artwork")
        val bin = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
        if (!bin.isFile || !bin.canExecute()) throw IOException("MusicFlow FFmpeg binary unavailable; original staged audio retained")
        val args = mutableListOf(bin.absolutePath, "-nostdin", "-v", "error", "-n", "-i", audio.absolutePath)
        if (art != null) args += listOf("-i", art.absolutePath)
        args += listOf("-map", "0:a:0", "-c:a", "copy", "-map_metadata", "0")
        if (art != null) args += listOf("-map", "1:v:0", "-c:v", "copy", "-disposition:v:0", "attached_pic")
        else if (existingPicture != null) args += listOf("-map", "0:v:0", "-c:v", "copy", "-disposition:v:0", "attached_pic")
        args += listOf(
            "-metadata", "title=" + match.title(), "-metadata", "artist=" + match.artist(),
            "-metadata", "album=" + match.album(), "-metadata", "date=" + match.year(),
            "-metadata", "track=" + match.track(), processed.absolutePath
        )
        val pkg = File(context.noBackupFilesDir, "youtubedl-android/packages")
        val proc = ProcessBuilder(args).apply {
            environment()["LD_LIBRARY_PATH"] = listOf("python", "ffmpeg").joinToString(":") { File(pkg, "$it/usr/lib").absolutePath }
            redirectErrorStream(true)
            redirectOutput(File(root, "ffmpeg.log"))
        }.start()
        try {
            if (!proc.waitFor(90, TimeUnit.SECONDS)) { proc.destroyForcibly(); throw IOException("MusicFlow tag writing timed out") }
            if (proc.exitValue() != 0 || !processed.isFile || processed.length() <= 0)
                throw IOException("MusicFlow tag writing failed; staged audio retained")
        } catch (e: InterruptedException) { proc.destroyForcibly(); Thread.currentThread().interrupt(); throw IOException("MusicFlow cancelled", e) }
        val before = duration(audio)
        val meta = MediaMetadataRetriever()
        try {
            meta.setDataSource(processed.path)
            val after = meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?: throw IOException("Cannot verify tagged audio duration")
            if (abs(before - after) > 1000 ||
                meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE) != match.title() ||
                meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) != match.artist() ||
                meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM) != match.album() ||
                (expectedPicture != null && (meta.embeddedPicture?.contentEquals(expectedPicture) != true)))
                throw IOException("MusicFlow tag verification failed; staged audio retained")
        } finally { meta.release() }
        val prefix = if (stage.playlistIndex > 0) "%03d - ".format(java.util.Locale.ROOT, stage.playlistIndex) else ""
        val name = prefix + component(match.artist()) + " - " + component(match.title())
        var target = File(targetDir, "$name.$extension")
        var suffix = 1
        while (target.exists() && suffix <= 999) target = File(targetDir, "$name ($suffix).$extension").also { suffix++ }
        // No REPLACE_EXISTING: a concurrent collision fails safely without removing the staged source.
        Files.move(processed.toPath(), target.toPath())
        if (!target.isFile || target.length() <= 0) throw IOException("Cannot verify finalized MusicFlow file")
        // Delete only this task's private staging area after destination verification.
        stage.dir.deleteRecursively()
        return target
    }

    /** Publish the untouched downloaded audio if optional enrichment fails. Never overwrite. */
    fun recoverOriginal(stage: Stage): File {
        val root = stage.dir.canonicalFile
        val audio = root.walkTopDown().filter {
            it.isFile && it.extension.lowercase() in setOf("mp3", "m4a") &&
                !it.name.startsWith("verified-") && it.length() > 0 &&
                it.canonicalPath.startsWith(root.path + File.separator) && !Files.isSymbolicLink(it.toPath())
        }.toList().singleOrNull() ?: throw IOException("No unambiguous original audio to recover")
        val targetDir = File(stage.destination, audio.parentFile!!.relativeTo(root).path).canonicalFile
        if (targetDir != stage.destination && !targetDir.path.startsWith(stage.destination.path + File.separator))
            throw IOException("Invalid recovery directory")
        if (!targetDir.isDirectory && !targetDir.mkdirs()) throw IOException("Cannot create recovery directory")
        val prefix = if (stage.playlistIndex > 0) "%03d - ".format(java.util.Locale.ROOT, stage.playlistIndex) else ""
        val name = prefix + component(stage.match.artist()) + " - " + component(stage.match.title())
        val ext = audio.extension.lowercase()
        var target = File(targetDir, "$name.$ext")
        var suffix = 1
        while (target.exists() && suffix <= 999) target = File(targetDir, "$name ($suffix).$ext").also { suffix++ }
        val size = audio.length()
        Files.move(audio.toPath(), target.toPath())
        if (!target.isFile || target.length() != size) throw IOException("Cannot verify recovered audio")
        stage.dir.deleteRecursively()
        return target
    }

    private fun embeddedPicture(file: File): ByteArray? {
        val meta = MediaMetadataRetriever()
        return try { meta.setDataSource(file.path); meta.embeddedPicture } finally { meta.release() }
    }

    private fun duration(file: File): Long {
        val meta = MediaMetadataRetriever()
        return try {
            meta.setDataSource(file.path)
            meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?: throw IOException("Cannot verify source audio duration")
        } finally { meta.release() }
    }

    private fun component(value: String): String {
        var result = RecordingMatcher.safeComponent(value)
        while (result.toByteArray(Charsets.UTF_8).size > 100) {
            val end = Character.offsetByCodePoints(result, result.length, -1)
            result = result.substring(0, end)
        }
        return result
    }
}
