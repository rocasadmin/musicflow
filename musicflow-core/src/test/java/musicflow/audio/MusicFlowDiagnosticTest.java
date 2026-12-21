// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.audio;

public final class MusicFlowDiagnosticTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        var trace = new MusicFlowDiagnostic.Trace();
        trace.cachedVersion("2026.12.18.232715");
        trace.stage("engine-download");
        trace.progress(17f, "[debug] yt-dlp version stable@2025.11.12");
        trace.observe("[info] Downloading 1 format(s): 251");
        var secret = "https://private.example/video?sig=secret-cookie&token=private-token 10.43.2.1";
        var error = new RuntimeException(null, new IllegalStateException("HTTP Error 403: Forbidden " + secret));
        var report = trace.failure(error).getMessage();
        check(report.contains("engine-download"), "stage missing");
        check(report.contains("RuntimeException [no message]"), "null message missing");
        check(report.contains("IllegalStateException") && report.contains("HTTP 403"), "nested status missing");
        check(report.contains("2026.12.18.232715") && report.contains("2025.11.12"), "version observations missing");
        check(report.contains("Format: 251") && report.contains("17%"), "progress or format missing");
        for (String value : new String[]{"private.example", "secret-cookie", "private-token", "10.43.2.1"})
            check(!report.contains(value), "secret leaked");
        for (int i = 0; i < 200; i++) trace.event("step-" + i);
        check(!trace.report().contains("step-0\n") && trace.report().contains("step-199"), "bounded report failed");
        System.out.println("MusicFlowDiagnosticTest PASS");
    }
}
