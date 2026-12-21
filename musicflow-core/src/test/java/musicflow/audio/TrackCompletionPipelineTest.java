// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.audio;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;

public final class TrackCompletionPipelineTest {
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    private static File fixture(File root, String name) throws IOException {
        File f = new File(root, name); Files.write(f.toPath(), new byte[] {1,2,3,4}); return f;
    }
    public static void main(String[] args) throws Exception {
        File root = Files.createTempDirectory("musicflow-completion").toFile();
        try {
            File original = fixture(root, "original.opus");
            AtomicInteger history = new AtomicInteger();
            var a = TrackCompletionPipeline.complete(root, original,
                f -> { throw new IOException("simulated metadata failure"); },
                (o,f) -> { throw new IOException("simulated index failure"); },
                f -> { history.incrementAndGet(); throw new IOException("simulated DB failure"); });
            check(a.file().equals(original.getCanonicalFile()) && a.file().length() == 4, "audio must survive optional failures");
            check(a.warnings().size() == 3 && history.get() == 1, "every optional stage must run and report");
            var b = TrackCompletionPipeline.complete(root, original,
                f -> new TrackCompletionPipeline.Metadata(f,List.of("catalog: no verified match")),
                (o,f)->{}, f->{});
            check(b.warnings().size() == 1 && b.file().exists(), "explicit enrichment warning is preserved");
            File renamed = fixture(root, "renamed.opus");
            var c = TrackCompletionPipeline.complete(root, original,
                f -> new TrackCompletionPipeline.Metadata(renamed,List.of()), (o,f)->{}, f->{});
            check(c.file().equals(renamed.getCanonicalFile()) && c.warnings().isEmpty(), "valid final path");
            try {
                TrackCompletionPipeline.complete(root, new File(root,"missing.opus"), f -> { throw new AssertionError(); }, (o,f)->{},f->{});
                throw new AssertionError("missing audio accepted");
            } catch (IOException expected) {}
            try {
                TrackCompletionPipeline.complete(root, original, f -> { throw new CancellationException(); },(o,f)->{},f->{});
                throw new AssertionError("cancellation swallowed");
            } catch (CancellationException expected) {}
            var d = TrackCompletionPipeline.complete(root, original,
                f -> new TrackCompletionPipeline.Metadata(new File(root,"absent.opus"),List.of()),(o,f)->{},f->{});
            check(d.file().equals(original.getCanonicalFile()) && d.warnings().size() == 1, "invalid new path falls back safely");
            File lost = fixture(root, "lost.opus");
            try {
                TrackCompletionPipeline.complete(root,lost,f->{Files.delete(f.toPath()); throw new IOException("lost");},(o,f)->{},f->{});
                throw new AssertionError("lost audio marked complete");
            } catch (IOException expected) {}
            System.out.println("TrackCompletionPipelineTest PASS");
        } finally {
            try (var paths = Files.walk(root.toPath())) {
                paths.sorted(java.util.Comparator.reverseOrder()).forEach(p->{try {Files.deleteIfExists(p);} catch(IOException ignored){}});
            }
        }
    }
}
