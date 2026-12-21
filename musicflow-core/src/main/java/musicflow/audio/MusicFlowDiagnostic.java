// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.audio;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Bounded support report. Engine/cause text is classified, never copied verbatim:
 * debug output may contain signed URLs, IPs, cookies, command arguments and private paths. */
public final class MusicFlowDiagnostic {
    private MusicFlowDiagnostic() {}
    private static final Pattern HTTP = Pattern.compile("(?i)\\bHTTP(?:\\s+Error|\\s+status(?:\\s+code)?)?\\s*[:=]?\\s*([1-5][0-9]{2})\\b");
    private static final Pattern VERSION = Pattern.compile("(?i)yt-dlp version\\s+(?:(?:stable|nightly|master)@)?([0-9]{4}\\.[0-9]{2}\\.[0-9]{2}(?:\\.[0-9]+)?)");
    private static final Pattern VERSION_ONLY = Pattern.compile("(?:(?:stable|nightly|master)@)?[0-9]{4}\\.[0-9]{2}\\.[0-9]{2}(?:\\.[0-9]+)?");
    private static final Pattern FORMAT = Pattern.compile("(?i)Downloading [0-9]+ format\\(s\\):\\s*([0-9]+(?:\\+[0-9]+)?)");

    public static final class Failure extends IOException {
        public Failure(String report, Throwable cause) { super(report, cause); }
    }

    public static final class Trace {
        private final long started = System.nanoTime();
        private final ArrayDeque<String> events = new ArrayDeque<>();
        private final Set<String> warnings = new LinkedHashSet<>();
        private String stage = "prepare";
        private String versionReported = "unknown";
        private String versionEffective = "unknown";
        private String format = "unknown";
        private String progressPhase = "unknown";
        private int percent = -1;

        /** Only call with application-owned, non-sensitive text (stage names, counts, booleans). */
        public synchronized void stage(String name) {
            stage = name; event(name);
        }
        public synchronized void event(String message) {
            if (events.size() >= 36) events.removeFirst();
            events.addLast("+" + elapsedMs() + "ms " + message);
        }
        public synchronized void cachedVersion(String version) {
            if (version != null && VERSION_ONLY.matcher(version).matches()) versionReported = version;
        }
        public synchronized void progress(float value, String line) {
            if (Float.isFinite(value) && value >= 0 && value <= 100) percent = (int) value;
            observe(line);
        }
        public synchronized void observe(String raw) {
            if (raw == null) return;
            Matcher version = VERSION.matcher(raw);
            if (version.find()) versionEffective = version.group(1);
            Matcher selected = FORMAT.matcher(raw);
            if (selected.find()) format = selected.group(1);
            String lower = raw.toLowerCase(Locale.ROOT);
            if (lower.contains("[download]")) progressPhase = "download";
            if (lower.contains("[extractaudio]")) progressPhase = "extract-audio";
            if (lower.contains("[metadata]")) progressPhase = "metadata";
            if (lower.contains("[movefiles]")) progressPhase = "move-file";
            classify(raw, warnings);
        }
        private long elapsedMs() { return (System.nanoTime() - started) / 1_000_000; }
        public synchronized Failure failure(Throwable cause) {
            if (cause instanceof Failure f) return f;
            observe(cause == null ? null : cause.getMessage());
            return new Failure(report() + "\n" + describe(cause), cause);
        }
        public synchronized String report() {
            return "MusicFlow diagnostic\nCurrent stage: " + stage +
                "\nElapsed: " + elapsedMs() + "ms" +
                "\nyt-dlp API version: " + versionReported +
                "\nyt-dlp version observed in engine output: " + versionEffective +
                "\nFormat: " + format + "\nLast engine phase: " + progressPhase +
                "\nLast progress: " + (percent < 0 ? "unknown" : percent + "%") +
                "\nSignals: " + (warnings.isEmpty() ? "none observed" : String.join(", ", warnings)) +
                "\nEvents:\n" + String.join("\n", events);
        }
    }

    /** Safe even for null-message, nested and malformed exceptions. */
    public static String report(Throwable error, String fallbackStage) {
        if (error instanceof Failure) return error.getMessage();
        return "MusicFlow diagnostic\nCurrent stage: " + fallbackStage + "\n" + describe(error);
    }

    private static String describe(Throwable error) {
        if (error == null) return "Exception: unavailable";
        StringBuilder result = new StringBuilder("Exception chain:");
        Set<Throwable> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (int i = 0; error != null && i < 5 && seen.add(error); i++, error = error.getCause()) {
            result.append("\n").append(error.getClass().getSimpleName());
            String message = error.getMessage();
            result.append(message == null ? " [no message]" : " [message classified; raw text omitted]");
            Set<String> flags = new LinkedHashSet<>();
            classify(message, flags);
            if (!flags.isEmpty()) result.append(": ").append(String.join(", ", flags));
            StackTraceElement[] frames = error.getStackTrace();
            for (int j = 0; j < Math.min(3, frames.length); j++) {
                StackTraceElement f = frames[j];
                result.append("\n  at ").append(f.getClassName()).append(".").append(f.getMethodName())
                    .append(":").append(f.getLineNumber());
            }
        }
        return result.toString();
    }
    private static void classify(String raw, Set<String> out) {
        if (raw == null) return;
        Matcher status = HTTP.matcher(raw);
        while (status.find() && out.size() < 20) out.add("HTTP " + status.group(1));
        String lower = raw.toLowerCase(Locale.ROOT);
        if (lower.contains("403 forbidden")) out.add("HTTP 403");
        if (lower.contains("429 too many")) out.add("HTTP 429");
        if (lower.contains("timed out") || lower.contains("timeout")) out.add("timeout");
        if (lower.contains("no space left") || lower.contains("enospc")) out.add("storage full");
        if (lower.contains("permission denied") || lower.contains("eacces")) out.add("permission denied");
        if (lower.contains("not report a verified") || lower.contains("missing or out-of-directory") || lower.contains("incomplete audio output")) out.add("output verification");
        if (lower.contains("unable to download") || lower.contains("unable to extract")) out.add("extractor/download failure");
        if (lower.contains("ffmpeg") && (lower.contains("error") || lower.contains("failed"))) out.add("FFmpeg failure");
        if (lower.contains("sabr")) out.add("SABR warning");
        if (lower.contains("js runtime") && lower.contains("none")) out.add("JS runtime absent");
        if (lower.contains("older than 90 days")) out.add("engine outdated");
        if (lower.contains("cancel")) out.add("cancellation");
    }
}
