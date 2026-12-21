// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.audio;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;

/** A verified download is the input to independent, optional completion stages.
 * Failure in enrichment or indexing cannot turn intact audio into a failed download.
 * An invalid/missing audio file remains a hard error. */
public final class TrackCompletionPipeline {
    private TrackCompletionPipeline() {}
    @FunctionalInterface public interface Enricher { Metadata enrich(File original) throws Exception; }
    @FunctionalInterface public interface Indexer { void index(File original, File completed) throws Exception; }
    @FunctionalInterface public interface History { void record(File completed) throws Exception; }
    public record Metadata(File file, List<String> warnings) {
        public Metadata { warnings = List.copyOf(warnings); }
    }
    public record Outcome(File file, List<String> warnings) {
        public Outcome { warnings = List.copyOf(warnings); }
    }
    public static Outcome complete(File root, File downloaded, Enricher enrich, Indexer index,
                                   History history) throws Exception {
        File original = OriginalAudioPolicy.verifiedOutput(root, downloaded.getAbsolutePath());
        File completed = original;
        List<String> warnings = new ArrayList<>();
        try {
            Metadata result = enrich.enrich(original);
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            warnings.addAll(result.warnings());
            completed = OriginalAudioPolicy.verifiedOutput(root, result.file().getAbsolutePath());
        } catch (CancellationException | InterruptedException stop) {
            throw stop;
        } catch (Exception failure) {
            // The original must still exist; never silently mark missing or unverified audio as success.
            try {
                completed = OriginalAudioPolicy.verifiedOutput(root, original.getAbsolutePath());
            } catch (IOException missing) {
                failure.addSuppressed(missing);
                throw failure;
            }
            warnings.add("metadata: " + failure.getClass().getSimpleName());
        }
        try {
            index.index(original, completed);
        } catch (CancellationException | InterruptedException stop) {
            throw stop;
        } catch (Exception failure) {
            warnings.add("media-index: " + failure.getClass().getSimpleName());
        }
        try {
            history.record(completed);
        } catch (CancellationException | InterruptedException stop) {
            throw stop;
        } catch (Exception failure) {
            warnings.add("history: " + failure.getClass().getSimpleName());
        }
        return new Outcome(OriginalAudioPolicy.verifiedOutput(root, completed.getAbsolutePath()), warnings);
    }
}
