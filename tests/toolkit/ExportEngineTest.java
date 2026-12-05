import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.ConnectivityManager;
import android.os.Environment;
import android.os.StatFs;
import app.morphe.extension.shared.patches.LocalCreationDownloader;
import app.morphe.extension.shared.patches.toolkit.ExportSessionLedger;
import app.morphe.extension.shared.patches.toolkit.ExportSessionLedger.Entry;
import app.morphe.extension.shared.patches.toolkit.ExportSessionLedger.ItemStatus;
import app.morphe.extension.shared.patches.toolkit.ExportSessionLedger.SessionSnapshot;
import app.morphe.extension.shared.patches.toolkit.ExportSessionLedger.SessionState;
import app.morphe.extension.shared.patches.toolkit.MediaExportEngine;
import app.morphe.extension.shared.patches.toolkit.NativeToolkitDialog;
import app.morphe.extension.shared.patches.toolkit.StorageScanner;
import app.morphe.extension.shared.patches.toolkit.StorageScanner.AccountInfo;
import app.morphe.extension.shared.patches.toolkit.StorageScanner.MediaItem;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

public final class ExportEngineTest {
    private static int checks = 0;

    private static void check(boolean ok, String msg) {
        checks++;
        if (!ok) throw new AssertionError(msg);
    }

    private interface MockResponder {
        MockHttpConnection respond(URL url, String authHeader, String rangeHeader);
    }

    private static final Map<String, Queue<MockResponder>> ROUTES = new ConcurrentHashMap<>();

    private static void enqueueRoute(String pathSubstring, MockResponder r) {
        ROUTES.computeIfAbsent(pathSubstring, k -> new ConcurrentLinkedQueue<>()).add(r);
    }

    private static void installMockUrlFactory() {
        URL.setURLStreamHandlerFactory(protocol -> {
            if (!"https".equalsIgnoreCase(protocol)) return null;
            return new URLStreamHandler() {
                @Override
                protected URLConnection openConnection(URL url) {
                    return new DispatchHttpConnection(url);
                }
            };
        });
    }

    private static final class DispatchHttpConnection extends HttpURLConnection {
        private final Map<String, String> reqHeaders = new HashMap<>();
        private MockHttpConnection resolved;

        DispatchHttpConnection(URL u) { super(u); }

        @Override public void setRequestProperty(String k, String v) { reqHeaders.put(k, v); }
        @Override public String getRequestProperty(String k) { return reqHeaders.get(k); }

        private MockHttpConnection ensureResolved() throws IOException {
            if (resolved == null) {
                String path = url.toString();
                for (Map.Entry<String, Queue<MockResponder>> e : ROUTES.entrySet()) {
                    if (path.contains(e.getKey())) {
                        MockResponder r = e.getValue().poll();
                        if (r != null) {
                            resolved = r.respond(url, reqHeaders.get("Authorization"), reqHeaders.get("Range"));
                            break;
                        }
                    }
                }
                if (resolved == null) {
                    throw new IOException("No mock responder left for URL: " + path);
                }
            }
            return resolved;
        }

        @Override public int getResponseCode() throws IOException { return ensureResolved().code; }
        @Override public String getHeaderField(String name) {
            return resolved != null ? resolved.headers.get(name) : null;
        }
        @Override public long getContentLengthLong() {
            return resolved != null ? resolved.contentLength : -1L;
        }
        @Override public InputStream getInputStream() throws IOException { return ensureResolved().bodyStream(); }
        @Override public void disconnect() {}
        @Override public boolean usingProxy() { return false; }
        @Override public void connect() throws IOException { ensureResolved(); }
    }

    private static final class MockHttpConnection {
        final int code;
        final long contentLength;
        final Map<String, String> headers = new HashMap<>();
        final byte[] body;
        final int failAfterBytes;
        final IOException streamError;

        MockHttpConnection(int code, byte[] body, long contentLength, String contentRange) {
            this(code, body, contentLength, contentRange, -1, null);
        }

        MockHttpConnection(int code, byte[] body, long contentLength, String contentRange,
                           int failAfterBytes, IOException streamError) {
            this.code = code;
            this.body = body != null ? body : new byte[0];
            this.contentLength = contentLength;
            if (contentRange != null) headers.put("Content-Range", contentRange);
            this.failAfterBytes = failAfterBytes;
            this.streamError = streamError;
        }

        InputStream bodyStream() {
            ByteArrayInputStream bais = new ByteArrayInputStream(body);
            if (failAfterBytes < 0 || streamError == null) return bais;
            return new FilterInputStream(bais) {
                private int totalRead = 0;

                @Override
                public int read(byte[] b, int off, int len) throws IOException {
                    if (totalRead >= failAfterBytes) {
                        throw streamError;
                    }
                    int allowed = Math.min(len, failAfterBytes - totalRead);
                    int n = super.read(b, off, allowed);
                    if (n > 0) totalRead += n;
                    return n;
                }
            };
        }
    }

    private static byte[] buildMinimalJpeg(int totalLen) {
        byte[] out = new byte[Math.max(16, totalLen)];
        out[0] = (byte) 0xFF; out[1] = (byte) 0xD8; // SOI
        out[2] = (byte) 0xFF; out[3] = (byte) 0xE0; out[4] = 0x00; out[5] = 0x04;
        out[8] = (byte) 0xFF; out[9] = (byte) 0xC0; // SOF0
        int payloadLen = out.length - 12;
        out[10] = (byte) ((payloadLen >>> 8) & 0xFF);
        out[11] = (byte) (payloadLen & 0xFF);
        for (int i = 12; i < out.length; i++) out[i] = (byte) (i & 0x7F);
        return out;
    }

    private static MediaItem remoteItem(String dedupKey, String filename, long sizeBytes, long quotaBytes, String mime) {
        return new MediaItem(
                dedupKey, "mk_" + dedupKey, filename, sizeBytes, quotaBytes,
                1700000000000L, "https://lh3.googleusercontent.com/" + dedupKey,
                0L, 1920, 1080, 0L, false, false, false, mime, 0.0, 0.0, ""
        );
    }

    public static void main(String[] args) throws Exception {
        installMockUrlFactory();
        Path tmp = Files.createTempDirectory("morphe-engine-test");
        try {
            File assets = Paths.get("extensions/shared/library/src/main/assets").toFile();
            Environment.mockPicturesDir = tmp.resolve("pictures").toFile();
            Context ctx = new Context(tmp.toFile(), assets);
            AccountInfo acc = new AccountInfo(1, "user@example.com", "/tmp/gphotos2.db", "gaia");
            MediaExportEngine engine = MediaExportEngine.getInstance(ctx);
            ContentResolver cr = ctx.getContentResolver();

            // ------------------------------------------------------------------
            // Scenario 1: HTTP 206 resume from partial .part + Safe Offload dedup check
            // ------------------------------------------------------------------
            StorageScanner.reset();
            LocalCreationDownloader.reset();
            ROUTES.clear();

            byte[] jpeg100k = buildMinimalJpeg(100_000);
            MediaItem jpgResume = remoteItem("dk_resume", "IMG_RESUME.jpg", 100_000L, 100_000L, "image/jpeg");
            MediaItem unsupportedBin = remoteItem("dk_bin", "RAW_BLOB.bin", 64L, 64L, "application/octet-stream");
            MediaItem zeroQuota = remoteItem("dk_free", "FREE_JPG.jpg", 32_768L, 0L, "image/jpeg");

            engine.prepareNewSession(acc, Arrays.asList(jpgResume, unsupportedBin, zeroQuota), true);
            Entry eResume = engine.getLedger().getAllEntriesCopy().get(0);
            File stageResume = engine.getLedger().getStageFile(eResume);
            try (FileOutputStream fos = new FileOutputStream(stageResume)) {
                fos.write(jpeg100k, 0, 40_960);
            }
            eResume.bytesDownloaded = 40_960L;

            enqueueRoute("dk_resume", (url, auth, range) -> {
                check("bytes=40960-".equals(range), "Expected Range: bytes=40960-, got " + range);
                return new MockHttpConnection(
                        206,
                        Arrays.copyOfRange(jpeg100k, 40_960, jpeg100k.length),
                        jpeg100k.length - 40_960,
                        "bytes 40960-99999/100000"
                );
            });
            enqueueRoute("dk_bin", (url, auth, range) -> {
                byte[] bin = new byte[64];
                Arrays.fill(bin, (byte) 0x5A);
                return new MockHttpConnection(200, bin, bin.length, null);
            });
            byte[] freeJpeg = buildMinimalJpeg(32_768);
            enqueueRoute("dk_free", (url, auth, range) ->
                    new MockHttpConnection(200, freeJpeg, freeJpeg.length, null)
            );

            SessionSnapshot snap1 = engine.executeBlocking();
            check(snap1.state == SessionState.COMPLETED && snap1.doneCount == 3 && snap1.failedCount == 0,
                    "Scenario 1 failed: state=" + snap1.state + " done=" + snap1.doneCount + " fail=" + snap1.failedCount);
            check(!stageResume.exists(), "Staged .part file should be cleaned after publish");
            // Verify unsupported binary was NOT trashed even with deleteFromCloudAfter=true
            List<String> trashedKeys = new ArrayList<>();
            for (MediaItem ti : StorageScanner.trashedItems) trashedKeys.add(ti.dedupKey);
            check(trashedKeys.contains("dk_resume") && trashedKeys.contains("dk_free") && !trashedKeys.contains("dk_bin"),
                    "Safe Offload trashed wrong keys (must exclude dedupTagged=false dk_bin): " + trashedKeys);

            // Verify resume after COMPLETED/PAUSED does NOT re-queue dedupTagged=false dk_bin to trash!
            StorageScanner.trashedItems.clear();
            engine.getLedger().state = SessionState.PAUSED;
            engine.prepareResumeSession();
            engine.executeBlocking();
            check(StorageScanner.trashedItems.isEmpty(),
                    "Resumed session leaked dedupTagged=false item into Safe Offload trash batch: " + StorageScanner.trashedItems.size());

            // ------------------------------------------------------------------
            // Scenario 2: 401 token refresh -> 200 OK, plus 416 full restart recovery
            // ------------------------------------------------------------------
            StorageScanner.reset();
            LocalCreationDownloader.reset();
            ROUTES.clear();

            MediaItem authItem = remoteItem("dk_auth", "AUTH.jpg", 32_768L, 0L, "image/jpeg");
            MediaItem stale416Item = remoteItem("dk_416", "RESTART.jpg", 32_768L, 0L, "image/jpeg");
            engine.prepareNewSession(acc, Arrays.asList(authItem, stale416Item), false);

            Entry e416 = engine.getLedger().getAllEntriesCopy().get(1);
            File stage416 = engine.getLedger().getStageFile(e416);
            try (FileOutputStream fos = new FileOutputStream(stage416)) {
                fos.write(new byte[10_000]);
            }
            e416.bytesDownloaded = 10_000L;

            enqueueRoute("dk_auth", (url, auth, range) -> {
                check("Bearer token-1".equals(auth), "Expected initial token-1");
                return new MockHttpConnection(401, new byte[0], 0, null);
            });
            enqueueRoute("dk_auth", (url, auth, range) -> {
                check("Bearer token-2".equals(auth), "Expected refreshed token-2 after 401");
                return new MockHttpConnection(200, freeJpeg, freeJpeg.length, null);
            });
            // Server sends 416 indicating stale range beyond EOF (< 10_000 or */* triggers clean full restart)
            enqueueRoute("dk_416", (url, auth, range) ->
                    new MockHttpConnection(416, new byte[0], 0, "bytes */*")
            );
            enqueueRoute("dk_416", (url, auth, range) -> {
                check(range == null, "Expected Range cleared after 416 full restart, got " + range);
                return new MockHttpConnection(200, freeJpeg, freeJpeg.length, null);
            });

            SessionSnapshot snap2 = engine.executeBlocking();
            check(snap2.state == SessionState.COMPLETED && snap2.doneCount == 2 && snap2.failedCount == 0,
                    "Scenario 2 (401 refresh + 416 restart) failed");
            check(LocalCreationDownloader.invalidateCalls.get() == 1,
                    "Expected exactly 1 auth token invalidation on 401");

            // ------------------------------------------------------------------
            // Scenario 3: Mid-stream SocketTimeoutException after >= 65536 bytes resumes cleanly
            // ------------------------------------------------------------------
            StorageScanner.reset();
            LocalCreationDownloader.reset();
            ROUTES.clear();

            byte[] jpg80k = buildMinimalJpeg(80_000);
            MediaItem dropItem = remoteItem("dk_drop", "DROP.jpg", 80_000L, 0L, "image/jpeg");
            engine.prepareNewSession(acc, Collections.singletonList(dropItem), false);

            enqueueRoute("dk_drop", (url, auth, range) ->
                    new MockHttpConnection(
                            200, jpg80k, jpg80k.length, null,
                            70_000, new SocketTimeoutException("Simulated mid-transfer stall")
                    )
            );
            enqueueRoute("dk_drop", (url, auth, range) -> {
                check("bytes=70000-".equals(range), "Expected resume at bytes=70000-, got " + range);
                return new MockHttpConnection(
                        206,
                        Arrays.copyOfRange(jpg80k, 70_000, jpg80k.length),
                        10_000L,
                        "bytes 70000-79999/80000"
                );
            });

            SessionSnapshot snap3 = engine.executeBlocking();
            check(snap3.state == SessionState.COMPLETED && snap3.doneCount == 1,
                    "Scenario 3 (mid-stream stall resume) failed");

            // ------------------------------------------------------------------
            // Scenario 4: Low device space pauses without trashing or failing
            // ------------------------------------------------------------------
            StorageScanner.reset();
            ROUTES.clear();
            StatFs.mockAvailableBytes = 50L * 1024L * 1024L; // Below 150 MB safety reserve
            try {
                MediaItem bigItem = remoteItem("dk_lowspace", "BIG.mp4", 500_000_000L, 500_000_000L, "video/mp4");
                engine.prepareNewSession(acc, Collections.singletonList(bigItem), true);
                SessionSnapshot snap4 = engine.executeBlocking();
                check(snap4.state == SessionState.PAUSED && snap4.failedCount == 0 && snap4.doneCount == 0,
                        "Low storage should PAUSE cleanly with 0 failures/done, got " + snap4.state);
                check(StorageScanner.trashedItems.isEmpty(), "Low storage pause must never trash items");
            } finally {
                StatFs.mockAvailableBytes = 64L * 1024L * 1024L * 1024L;
            }

            // ------------------------------------------------------------------
            // Scenario 5: MediaStore IS_PENDING commit failure deletes pending row and skips trash
            // ------------------------------------------------------------------
            StorageScanner.reset();
            ROUTES.clear();
            MediaItem commitFailItem = remoteItem("dk_commitfail", "COMMIT_FAIL.jpg", 32_768L, 32_768L, "image/jpeg");
            engine.prepareNewSession(acc, Collections.singletonList(commitFailItem), true);
            for (int i = 0; i < 4; i++) {
                enqueueRoute("dk_commitfail", (url, auth, range) ->
                        new MockHttpConnection(200, freeJpeg, freeJpeg.length, null)
                );
            }
            // Fail commit on initial attempt + all 3 retries by re-arming via listener or single-shot failNextCommit test
            cr.failNextCommit = true;
            SessionSnapshot snap5 = engine.executeBlocking();
            check(snap5.state == SessionState.COMPLETED && snap5.doneCount == 1,
                    "Transient MediaStore commit failure should recover via retry");
            boolean sawDeletedOrphan = false;
            for (ContentResolver.PublishedEntry pe : cr.entries.values()) {
                if ("COMMIT_FAIL.jpg".equals(pe.displayName) && pe.deleted) sawDeletedOrphan = true;
            }
            check(sawDeletedOrphan, "Failed MediaStore publish attempt must delete its orphaned IS_PENDING row");

            // ------------------------------------------------------------------
            // Scenario 6: Oversized stale .part (> expectedBytes) must wipe & re-download cleanly
            // ------------------------------------------------------------------
            StorageScanner.reset();
            ROUTES.clear();
            MediaItem oversizedStageItem = remoteItem("dk_oversize", "OVERSIZE.jpg", 32_768L, 0L, "image/jpeg");
            engine.prepareNewSession(acc, Collections.singletonList(oversizedStageItem), false);
            Entry eOver = engine.getLedger().getAllEntriesCopy().get(0);
            File stageOver = engine.getLedger().getStageFile(eOver);
            try (FileOutputStream fos = new FileOutputStream(stageOver)) {
                fos.write(new byte[60_000]);
            }
            enqueueRoute("dk_oversize", (url, auth, range) -> {
                check(range == null, "Oversized corrupt .part must reset rangeStart to 0, got " + range);
                return new MockHttpConnection(200, freeJpeg, freeJpeg.length, null);
            });
            SessionSnapshot snap6 = engine.executeBlocking();
            check(snap6.state == SessionState.COMPLETED && snap6.doneCount == 1,
                    "Scenario 6 (oversized .part recovery) failed");

            // ------------------------------------------------------------------
            // Scenario 7: Thumbnail fallback rules: blocked under Safe Offload, allowed on zero-quota export
            // ------------------------------------------------------------------
            StorageScanner.reset();
            ROUTES.clear();
            NativeToolkitDialog.mockThumb = new Bitmap(freeJpeg);
            try {
                // Case A: Safe Offload (deleteFromCloudAfter=true) must BLOCK thumbnail fallback and fail safely
                MediaItem offloadThumbDenied = new MediaItem(
                        "dk_thumb_offload", "mk_thumb", "OFFLOAD_NO_THUMB.jpg", 32_768L, 0L,
                        1700000000000L, "https://invalid.example.invalid/thumb",
                        0L, 1920, 1080, 0L, false, false, false, "image/jpeg", 0.0, 0.0, ""
                );
                engine.prepareNewSession(acc, Collections.singletonList(offloadThumbDenied), true);
                SessionSnapshot snap7a = engine.executeBlocking();
                check(snap7a.failedCount == 1 && snap7a.doneCount == 0 && StorageScanner.trashedItems.isEmpty(),
                        "Safe Offload must refuse thumbnail fallback and fail without trashing");

                // Case B: Regular zero-quota export (deleteFromCloudAfter=false) uses thumbnail fallback cleanly
                MediaItem regularThumbAllowed = new MediaItem(
                        "dk_thumb_ok", "mk_thumb2", "THUMB_OK.jpg", 32_768L, 0L,
                        1700000000000L, "https://invalid.example.invalid/thumb",
                        0L, 1920, 1080, 0L, false, false, false, "image/jpeg", 0.0, 0.0, ""
                );
                engine.prepareNewSession(acc, Collections.singletonList(regularThumbAllowed), false);
                SessionSnapshot snap7b = engine.executeBlocking();
                Entry thumbEntry = engine.getLedger().getAllEntriesCopy().get(0);
                check(snap7b.state == SessionState.COMPLETED && thumbEntry.usedThumbFallback,
                        "Zero-quota non-Safe-Offload export should recover via thumbnail fallback");
            } finally {
                NativeToolkitDialog.mockThumb = null;
            }

            engine.clearSession();
        } finally {
            Files.walk(tmp).sorted((a, b) -> b.compareTo(a)).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (Exception ignored) {}
            });
        }
        System.out.println("Passed " + checks + " export engine runtime checks.");
    }
}
