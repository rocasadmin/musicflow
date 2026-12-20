// SPDX-License-Identifier: GPL-3.0-or-later
package com.junkfood.seal

import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaMetadataRetriever
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.junkfood.seal.util.MusicFlowDiscography
import com.junkfood.seal.util.LocalArtworkAi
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
    @Test fun downloadsPublicDomainAudioAndPlays() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = com.yausername.youtubedl_android.YoutubeDL.getInstance()
        engine.init(context)
        FFmpeg.init(context)
        val root = File(context.cacheDir, "musicflow-live-" + UUID.randomUUID())
        assertTrue(root.mkdirs())
        try {
            // Wikimedia Commons public-domain US national anthem recording.
            val request = com.yausername.youtubedl_android.YoutubeDLRequest(
                "https://upload.wikimedia.org/wikipedia/commons/5/5c/The_Star-Spangled_Banner.ogg")
            request.addOption("-f", "bestaudio")
            request.addOption("--no-playlist")
            request.addOption("--socket-timeout", "20")
            request.addOption("--retries", "1")
            request.addOption("-o", File(root, "fixture.%(ext)s").absolutePath)
            val response = engine.execute(request, "musicflow-live-test", null)
            val audio = root.listFiles()?.singleOrNull { it.extension == "ogg" }
            assertNotNull("No final Ogg file", audio)
            val file = requireNotNull(audio)
            assertTrue(file.length() > 1024)
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                assertTrue((retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0) > 0)
            } finally { retriever.release() }
        } finally { root.deleteRecursively() }
    }

    @Test fun identityAndOrganizerAreRegistered() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(context.packageName.startsWith("com.rocasadmin.musicflow"))
        val info = context.packageManager.getActivityInfo(ComponentName(context, MusicFlowOrganizerActivity::class.java), 0)
        assertFalse(info.exported)
    }

    @Test fun realMiniLmRanksOnDeviceWithoutNetwork() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val model = requireNotNull(LocalArtworkAi.get(context))
        val exact = model.score("original rock album", "original rock album")
        val related = model.score("original rock album", "original rock music record")
        val unrelated = model.score("original rock album", "a bowl of vegetable soup")
        assertTrue(exact > 0.99)
        assertTrue(related > unrelated + 0.15)
        assertTrue(unrelated.isFinite())
    }

    @Test fun closingDownloadDialogClearsNavigationState() {
        val vm = com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel(
            com.junkfood.seal.download.FakeDownloaderV2
        )
        vm.postAction(com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.Action.ShowSheet(listOf("https://example.org/audio")))
        assertTrue(vm.sheetStateFlow.value is com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.SheetState.Configure)
        vm.postAction(com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.Action.HideSheet)
        assertEquals(com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.SheetValue.Hidden, vm.sheetValueFlow.value)
        assertEquals(com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel.SheetState.InputUrl, vm.sheetStateFlow.value)
    }

    @Test fun retainsOriginalWhenEnrichmentFails() = verifyCover(false, recover = true)

    @Test fun replacesExistingThumbnailWithVerifiedCover() = verifyCover(true)
    @Test fun retainsExistingThumbnailWhenNoCoverFound() = verifyCover(false)

    private fun verifyCover(replace: Boolean, recover: Boolean = false) {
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
            val thumbnail = File(root, "thumbnail.jpg")
            val old = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            old.eraseColor(Color.RED)
            thumbnail.outputStream().use { assertTrue(old.compress(Bitmap.CompressFormat.JPEG, 92, it)) }
            old.recycle()
            val pkg = File(context.noBackupFilesDir, "youtubedl-android/packages")
            val process = ProcessBuilder(encode.absolutePath, "-nostdin", "-v", "error", "-n",
                "-f", "s16le", "-ar", "44100", "-ac", "1", "-i", pcm.absolutePath,
                "-i", thumbnail.absolutePath, "-map", "0:a:0", "-map", "1:v:0",
                "-c:a", "libmp3lame", "-c:v", "copy", "-disposition:v:0", "attached_pic", source.absolutePath).apply {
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
            val result = if (recover) MusicFlowDiscography.recoverOriginal(stage) else MusicFlowDiscography.finish(context, stage) {
                if (replace) CoverArtClient.Cover("image/png", bytes.toByteArray()) else null
            }
            assertEquals("007 - Synthetic Artist - Synthetic Track.mp3", result.name)
            assertFalse(stage.dir.exists())
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(result.absolutePath)
                if (!recover) {
                    assertEquals("Synthetic Track", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE))
                    assertEquals("Synthetic Artist", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST))
                    assertEquals("Synthetic Album", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM))
                }
                val embedded = requireNotNull(retriever.embeddedPicture)
                if (!replace) assertArrayEquals(thumbnail.readBytes(), embedded)
                else {
                    assertFalse(thumbnail.readBytes().contentEquals(embedded))
                    val picture = requireNotNull(BitmapFactory.decodeByteArray(embedded, 0, embedded.size))
                    try {
                        val color = picture.getPixel(16,16)
                        assertTrue(Color.green(color) > Color.red(color) + 60)
                    } finally { picture.recycle() }
                }
            } finally { retriever.release() }
        } finally { root.deleteRecursively() }
    }
}
