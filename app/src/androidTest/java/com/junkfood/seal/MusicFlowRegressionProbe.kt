// SPDX-License-Identifier: GPL-3.0-or-later
package com.junkfood.seal

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.junkfood.seal.util.MusicFlowTrackFinalizer
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import musicflow.audio.OriginalAudioPolicy
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.UUID
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
class MusicFlowRegressionProbe {
    private val tag = "MF_REGRESSION"
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val engine = YoutubeDL.getInstance()
    private val authorized = "https://raw.githubusercontent.com/mdn/webaudio-examples/5582dbc39f241117c27c516b21243b041dc69fcb/audio-param/viper.ogg"
    private fun init() {
        val elf = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
        val header = ByteArray(20)
        elf.inputStream().use { assertEquals(20, it.read(header)) }
        val machine = (header[18].toInt() and 255) or ((header[19].toInt() and 255) shl 8)
        Log.i(tag, "App FFmpeg ELF machine=$machine (183=AArch64); process=${System.getProperty("os.arch")}; deviceABIs=${android.os.Build.SUPPORTED_ABIS.joinToString(",")}")
        assertEquals("ARM64-only package required", 183, machine)
        engine.init(context)
        FFmpeg.init(context)
        val v = runCatching {
            engine.execute(YoutubeDLRequest(authorized).apply { addOption("--version") },
                "mf-version-" + UUID.randomUUID(), null).out.trim()
        }.getOrNull()
        Log.i(tag, "Effective executable --version: " + (v?.takeIf { it.matches(Regex("[0-9.]+")) } ?: "unavailable"))
        val cached = runCatching { engine.version(context) }.getOrNull()
        Log.i(tag, "Displayed API version: " + (cached?.takeIf { it.matches(Regex("[0-9.]+")) } ?: "unavailable"))
    }

    private fun request(url: String, root: File, alpha4: Boolean, playlist: Boolean): YoutubeDLRequest =
        YoutubeDLRequest(url).apply {
            addOption("--no-mtime")
            addOption(if (playlist) "--yes-playlist" else "--no-playlist")
            addOption("--concurrent-fragments", 8)
            addOption("-f", OriginalAudioPolicy.FORMAT)
            addOption("--extract-audio")
            addOption("--audio-format", "best")
            addOption("--postprocessor-args", "ExtractAudio+ffmpeg_o:-c:a copy")
            addOption("--no-overwrites")
            addOption("--print", if (alpha4) OriginalAudioPolicy.PATH_PRINT + "\n" +
                MusicFlowTrackFinalizer.PRINT.removePrefix("after_move:") else OriginalAudioPolicy.PATH_PRINT)
            addOption("--no-simulate")
            addOption("--progress")
            addOption("--socket-timeout", "20")
            addOption("--retries", "0")
            addOption("-P", root.absolutePath)
            addOption("-o", "%(title).200B [%(id)s].%(ext)s")
        }

    private fun runSuccess(url: String, alpha4: Boolean, expected: Int, source: String) {
        val root = File(context.cacheDir, "mf-ab-" + UUID.randomUUID()).apply { mkdirs() }
        val label = if (alpha4) "alpha4" else "alpha3"
        var stage = "engine-download"
        try {
            val out = engine.execute(request(url, root, alpha4, expected > 1),
                "mf-" + UUID.randomUUID(), null).out
            stage = "parse-output"
            val paths = out.lineSequence().filter { it.startsWith(OriginalAudioPolicy.PATH_MARKER) }
                .map { (Json.parseToJsonElement(it.removePrefix(OriginalAudioPolicy.PATH_MARKER)) as JsonPrimitive).content }
                .map { OriginalAudioPolicy.verifiedOutput(root, it) }.distinct().toList()
            val tracks = out.lineSequence().filter { it.startsWith(MusicFlowTrackFinalizer.MARKER) }
                .mapNotNull { MusicFlowTrackFinalizer.read(it) }.toList()
            Log.i(tag, "$label $source: verifiedPaths=${paths.size}, metadataRecords=${tracks.size}")
            assertEquals(expected, paths.size)
            if (alpha4) {
                assertEquals(expected, tracks.size)
                for (path in paths) {
                    stage = "metadata-path-match"
                    val rawMatched = tracks.any { MusicFlowTrackFinalizer.field(it, "filepath") == path.absolutePath }
                    val data = requireNotNull(tracks.firstOrNull {
                        MusicFlowTrackFinalizer.field(it, "filepath")?.let { reported ->
                            runCatching { OriginalAudioPolicy.verifiedOutput(root, reported).absolutePath == path.absolutePath }.getOrDefault(false)
                        } == true
                    }) { "Metadata path did not match after canonicalization" }
                    Log.i(tag, "$label $source: rawPathMatch=$rawMatched canonicalMatch=true")
                    stage = "finalizer"
                    val finalFile = MusicFlowTrackFinalizer.finish(context, path, data, false) { message ->
                        Log.i(tag, "$label $source: finalizer=$message")
                    }
                    assertTrue(finalFile.isFile && finalFile.length() > 0)
                }
            }
            Log.i(tag, "$label $source: PASS")
        } catch (t: Throwable) {
            Log.e(tag, "$label $source: FAIL stage=$stage class=${t.javaClass.simpleName} location=${t.stackTrace.firstOrNull()?.methodName}:${t.stackTrace.firstOrNull()?.lineNumber} http403=${t.message.orEmpty().contains("403")} nullMessage=${t.message == null}")
            throw t
        } finally { root.deleteRecursively() }
    }

    @Test fun realAuthorizedSingle_A_B() {
        init()
        val a = runCatching { runSuccess(authorized, false, 1, "real-authorized-single") }
        val b = runCatching { runSuccess(authorized, true, 1, "real-authorized-single") }
        assertTrue("A/B run: alpha3=${a.isSuccess}; alpha4=${b.isSuccess}", a.isSuccess && b.isSuccess)
    }

    @Test fun controlledTwoTrackPlaylist_A_B() {
        init()
        val audio = android.util.Base64.decode(
            "T2dnUwACAAAAAAAAAADBmFDUAAAAANlhqXUBE09wdXNIZWFkAQE4AYC7AAAAAABPZ2dTAAAAAAAAAAAAAMGYUNQBAAAAeBRCdwE9T3B1c1RhZ3MMAAAATGF2ZjYxLjcuMTAzAQAAAB0AAABlbmNvZGVyPUxhdmM2MS4xOS4xMDEgbGlib3B1c09nZ1MABLgmAAAAAAAAwZhQ1AIAAABNma9ACwMDAwMDAwMDAwMD+P/++P/++P/++P/++P/++P/++P/++P/++P/++P/++P/+",
            android.util.Base64.DEFAULT)
        ServerSocket(0, 16, InetAddress.getByName("127.0.0.1")).use { server ->
            val worker = thread(isDaemon = true, name = "mf-playlist-fixture") {
                while (!server.isClosed) {
                    try {
                        server.accept().use { socket ->
                            socket.soTimeout = 5000
                            val reader = socket.getInputStream().bufferedReader()
                            val first = reader.readLine().orEmpty()
                            while (!reader.readLine().isNullOrEmpty()) {}
                            val isAudio = first.contains(".opus")
                            val body = if (isAudio) audio else ("""<!doctype html><html><head><title>MusicFlow synthetic playlist</title></head><body><audio controls><source src="http://127.0.0.1:${server.localPort}/a.opus" type="audio/ogg"></audio><audio controls><source src="http://127.0.0.1:${server.localPort}/b.opus" type="audio/ogg"></audio></body></html>""").toByteArray()
                            val type = if (isAudio) "audio/ogg" else "text/html"
                            socket.getOutputStream().apply {
                                write("HTTP/1.1 200 OK\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                if (!first.startsWith("HEAD ")) write(body)
                                flush()
                            }
                        }
                    } catch (_: Exception) { if (server.isClosed) break }
                }
            }
            try {
                val url = "http://127.0.0.1:${server.localPort}/playlist.html"
                val a = runCatching { runSuccess(url, false, 2, "controlled-playlist") }
                val b = runCatching { runSuccess(url, true, 2, "controlled-playlist") }
                assertTrue("Playlist A/B: alpha3=${a.isSuccess}; alpha4=${b.isSuccess}", a.isSuccess && b.isSuccess)
            } finally { server.close(); worker.join(2000) }
        }
    }

    @Test fun controlledHttp403_A_B() {
        init()
        ServerSocket(0, 16, InetAddress.getByName("127.0.0.1")).use { server ->
            val worker = thread(isDaemon = true, name = "mf-denial-fixture") {
                while (!server.isClosed) {
                    try {
                        server.accept().use { socket ->
                            socket.soTimeout = 5000
                            val reader = socket.getInputStream().bufferedReader()
                            while (!reader.readLine().isNullOrEmpty()) {}
                            socket.getOutputStream().apply {
                                write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                                flush()
                            }
                        }
                    } catch (_: Exception) { if (server.isClosed) break }
                }
            }
            try {
                for (alpha4 in listOf(false, true)) {
                    val label = if (alpha4) "alpha4" else "alpha3"
                    val root = File(context.cacheDir, "mf-denial-" + UUID.randomUUID()).apply { mkdirs() }
                    try {
                        val err = runCatching { engine.execute(request("http://127.0.0.1:${server.localPort}/denied.ogg",
                            root, alpha4, false), "mf-denial-" + UUID.randomUUID(), null) }.exceptionOrNull()
                        Log.i(tag, "$label controlled-denial: class=${err?.javaClass?.simpleName ?: "none"} http403=${err?.message.orEmpty().contains("403")} nullMessage=${err?.message == null}")
                        assertNotNull("Expected controlled rejection", err)
                        assertTrue("Expected HTTP 403 diagnostic", err?.message.orEmpty().contains("403"))
                    } finally { root.deleteRecursively() }
                }
            } finally { server.close(); worker.join(2000) }
        }
    }
}
