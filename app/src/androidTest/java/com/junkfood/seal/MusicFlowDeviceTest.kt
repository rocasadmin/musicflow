// SPDX-License-Identifier: GPL-3.0-or-later
package com.junkfood.seal

import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.junkfood.seal.util.MusicFlowDiscography
import com.yausername.ffmpeg.FFmpeg
import musicflow.metadata.CoverArtClient
import musicflow.metadata.RecordingMatcher
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class MusicFlowDeviceTest {
    @Test fun identityAndOrganizerAreRegistered() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(context.packageName.startsWith("com.rocasadmin.musicflow"))
        val info = context.packageManager.getActivityInfo(ComponentName(context, MusicFlowOrganizerActivity::class.java), 0)
        assertFalse(info.exported)
    }

    @Test fun writesAndVerifiesSyntheticAudioAndCoverWithoutNetwork() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        FFmpeg.init(context)
        val root = File(context.cacheDir, "musicflow-test-" + UUID.randomUUID())
        val candidate = RecordingMatcher.Candidate(
            "00000000-0000-4000-8000-000000000001", "00000000-0000-4000-8000-000000000002",
            "Synthetic Track", "Synthetic Artist", 2000, "Synthetic Album", 2000, 2, true, false
        )
        val stage = MusicFlowDiscography.createStage(root, candidate, 7)
        try {
            val encode = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
            assertTrue(encode.canExecute())
            val source = File(stage.dir, "fixture.mp3")
            val pcm = File(root, "fixture.pcm")
            pcm.writeBytes(ByteArray(44100 * 2 * 2))
            val pkg = File(context.noBackupFilesDir, "youtubedl-android/packages")
            val process = ProcessBuilder(encode.absolutePath, "-nostdin", "-v", "error", "-n",
                "-f", "s16le", "-ar", "44100", "-ac", "1", "-i", pcm.absolutePath,
                "-c:a", "libmp3lame", source.absolutePath).apply {
                environment()["LD_LIBRARY_PATH"] = listOf("python", "ffmpeg").joinToString(":") { File(pkg, "$it/usr/lib").absolutePath }
                redirectErrorStream(true)
                redirectOutput(File(root, "encode.log"))
            }.start()
            try { assertTrue(process.waitFor(60, TimeUnit.SECONDS)); assertEquals(0, process.exitValue()) }
            finally { if (process.isAlive) process.destroyForcibly() }
            val bytes = ByteArrayOutputStream()
            val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(0xff45d6b5.toInt())
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes))
            bitmap.recycle()
            val result = MusicFlowDiscography.finish(context, stage) {
                CoverArtClient.Cover("image/png", bytes.toByteArray())
            }
            assertEquals("007 - Synthetic Artist - Synthetic Track.mp3", result.name)
            assertFalse(stage.dir.exists())
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(result.absolutePath)
                assertEquals("Synthetic Track", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE))
                assertEquals("Synthetic Artist", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST))
                assertEquals("Synthetic Album", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM))
                assertTrue(retriever.embeddedPicture?.isNotEmpty() == true)
            } finally { retriever.release() }
        } finally { root.deleteRecursively() }
    }
}
