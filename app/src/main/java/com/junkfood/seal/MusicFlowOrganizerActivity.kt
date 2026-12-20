// SPDX-License-Identifier: GPL-3.0-or-later
package com.junkfood.seal

import android.net.Uri
import android.os.Bundle
import android.media.MediaMetadataRetriever
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.junkfood.seal.util.MusicFlowDiscography
import com.junkfood.seal.util.VideoInfo
import musicflow.metadata.RecordingMatcher
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** SAF-only correction: preview first, then create verified copies; originals untouched. */
class MusicFlowOrganizerActivity : ComponentActivity() {
    private data class Entry(val uri: Uri, val name: String, val match: RecordingMatcher.Candidate?)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { Organizer() } }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun Organizer() {
        var files by remember { mutableStateOf<List<Uri>>(emptyList()) }
        var preview by remember { mutableStateOf<List<Entry>>(emptyList()) }
        var folder by remember { mutableStateOf<Uri?>(null) }
        var busy by remember { mutableStateOf(false) }
        var status by remember { mutableStateOf("") }
        val scope = rememberCoroutineScope()
        val chooseFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
            files = it.distinct().take(100); preview = emptyList(); status = ""
        }
        val chooseFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
            folder = it
        }
        Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.musicflow_organizer)) }) }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.musicflow_organizer_desc))
                Button(enabled = !busy, onClick = { chooseFiles.launch(arrayOf("audio/mpeg", "audio/mp4", "audio/x-m4a")) }) {
                    Text(stringResource(R.string.musicflow_pick_files))
                }
                Text(stringResource(R.string.musicflow_selected, files.size))
                OutlinedButton(enabled = files.isNotEmpty() && !busy, onClick = {
                    busy = true; preview = emptyList(); status = ""
                    scope.launch {
                        try {
                            val selected = files
                            preview = withContext(Dispatchers.IO) {
                                selected.map { uri -> identify(uri) }
                            }
                            status = getString(R.string.musicflow_matches, preview.count { it.match != null }, preview.size)
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { status = getString(R.string.musicflow_organizer_error) }
                        finally { busy = false }
                    }
                }) { Text(stringResource(R.string.musicflow_preview)) }
                OutlinedButton(enabled = !busy, onClick = { chooseFolder.launch(null) }) {
                    Text(stringResource(R.string.musicflow_pick_folder))
                }
                if (folder != null) Text(stringResource(R.string.musicflow_folder_selected))
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (status.isNotEmpty()) Text(status)
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(preview) { entry ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(entry.name, style = MaterialTheme.typography.titleSmall)
                                val match = entry.match
                                if (match == null) Text(stringResource(R.string.musicflow_review))
                                else {
                                    Text(match.artist() + " — " + match.title(), style = MaterialTheme.typography.bodyMedium)
                                    Text(match.album() + " · " + match.year(), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
                Button(enabled = !busy && folder != null && preview.any { it.match != null }, onClick = {
                    val destination = folder ?: return@Button
                    val accepted = preview.filter { it.match != null }
                    busy = true; status = ""
                    scope.launch {
                        var success = 0
                        try {
                            for (entry in accepted) {
                                val ok = withContext(Dispatchers.IO) {
                                    try { createCopy(entry, destination); true }
                                    catch (e: CancellationException) { throw e }
                                    catch (_: Exception) { false }
                                }
                                if (ok) success++
                                status = getString(R.string.musicflow_copies_done, success, accepted.size)
                            }
                        } finally { busy = false }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.musicflow_create_copies)) }
            }
        }
    }

    private fun sourceName(uri: Uri): String =
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: "Audio"

    private fun identify(uri: Uri): Entry {
        val name = sourceName(uri)
        if (name.substringAfterLast('.', "").lowercase() !in setOf("mp3", "m4a")) return Entry(uri, name, null)
        val meta = MediaMetadataRetriever()
        return try {
            meta.setDataSource(this, uri)
            val title = meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: ""
            val artist = meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: ""
            val duration = meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toDoubleOrNull()
            val match = if (title.isBlank() || artist.isBlank() || duration == null) null else
                MusicFlowDiscography.resolve(VideoInfo(title = title, track = title, artist = artist, duration = duration / 1000))
            Entry(uri, name, match)
        } catch (_: Exception) { Entry(uri, name, null) }
        finally { meta.release() }
    }

    private fun createCopy(entry: Entry, tree: Uri) {
        val match = entry.match ?: return
        val work = File(cacheDir, "musicflow-organizer/" + UUID.randomUUID())
        val stage = MusicFlowDiscography.createStage(work, match, 0)
        val extension = entry.name.substringAfterLast('.').lowercase()
        val source = File(stage.dir, "source.$extension")
        contentResolver.openInputStream(entry.uri)?.use { input ->
            source.outputStream().use { output ->
                val buffer = ByteArray(65536); var total = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n == -1) break
                    total += n
                    if (total > 256L * 1024 * 1024) throw IOException("Source exceeds organizer size limit")
                    output.write(buffer, 0, n)
                }
            }
        } ?: throw IOException("Cannot open source")
        val corrected = MusicFlowDiscography.finish(this, stage)
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val newUri = DocumentsContract.createDocument(contentResolver, parent,
            if (extension == "mp3") "audio/mpeg" else "audio/mp4", corrected.name)
            ?: throw IOException("Cannot create output copy")
        try {
            contentResolver.openOutputStream(newUri, "w")?.use { output ->
                corrected.inputStream().use { it.copyTo(output) }
            } ?: throw IOException("Cannot write output")
            val expected = corrected.inputStream().use { sha256(it) }
            val actual = contentResolver.openInputStream(newUri)?.use { sha256(it) } ?: throw IOException("Cannot verify copy")
            if (!expected.contentEquals(actual)) throw IOException("Output digest mismatch")
        } catch (e: Exception) {
            // Only the newly created output may be rolled back, never the user's source.
            runCatching { DocumentsContract.deleteDocument(contentResolver, newUri) }
            throw e
        }
        work.deleteRecursively()
    }

    private fun sha256(input: java.io.InputStream): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        while (true) { val n = input.read(buffer); if (n == -1) break; digest.update(buffer, 0, n) }
        return digest.digest()
    }
}
