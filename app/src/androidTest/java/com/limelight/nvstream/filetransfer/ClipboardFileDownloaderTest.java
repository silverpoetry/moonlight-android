package com.limelight.nvstream.filetransfer;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;
import android.provider.DocumentsContract;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.documentfile.provider.DocumentFile;
import com.limelight.BuildConfig;
import com.limelight.nvstream.http.ClipboardTlsFixture;
import com.limelight.transfer.FileManifest;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class ClipboardFileDownloaderTest {
    private final Context context = selectedTreeContext();
    private final Uri tree = DocumentsContract.buildTreeDocumentUri(BuildConfig.APPLICATION_ID + ".clipboarddocumentstest", "root");

    private static Context selectedTreeContext() {
        Context target = InstrumentationRegistry.getInstrumentation().getTargetContext();
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.P) return target;
        // Android 9 omits URI grants to the provider's own UID. Model the picker
        // grant for this test tree only; all document I/O still uses the real
        // ContentResolver and DocumentsProvider (including rename and failures).
        return new ContextWrapper(target) {
            @Override public int checkCallingOrSelfUriPermission(Uri uri, int modeFlags) {
                if ((BuildConfig.APPLICATION_ID + ".clipboarddocumentstest").equals(uri.getAuthority()) &&
                        DocumentsContract.isTreeUri(uri) &&
                        "root".equals(DocumentsContract.getTreeDocumentId(uri)) &&
                        (modeFlags & ~(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION)) == 0) {
                    return PackageManager.PERMISSION_GRANTED;
                }
                return super.checkCallingOrSelfUriPermission(uri, modeFlags);
            }
        };
    }
    @Before public void setUp() {
        PathDocumentProvider.reset(context);
        context.grantUriPermission(context.getPackageName(), tree,
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        DocumentFile root = DocumentFile.fromTreeUri(context, tree);
        assertNotNull(root);
        assertTrue("SAF fixture must be a directory", root.isDirectory());
        assertTrue("SAF fixture must be writable; URI grant=" + context.checkCallingOrSelfUriPermission(
                root.getUri(), Intent.FLAG_GRANT_WRITE_URI_PERMISSION), root.canWrite());
    }
    @After public void tearDown() {
        PathDocumentProvider.reset(context);
        context.revokeUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
    }

    @Test public void committedNestedFilesRemainReadableAndShareable() throws Exception {
        byte[] payload = ClipboardTlsFixture.payload(1024 * 1024 + 7);
        try (ClipboardTlsFixture server = new ClipboardTlsFixture(context)) {
            server.setEntries(Arrays.asList(
                    new FileManifest.Entry(FileManifest.TYPE_DIRECTORY, "中文目录", 0, 0),
                    new FileManifest.Entry(FileManifest.TYPE_DIRECTORY, "中文目录/子目录", 0, 0),
                    new FileManifest.Entry(FileManifest.TYPE_REGULAR, "中文目录/子目录/测试.bin", payload.length, 0),
                    new FileManifest.Entry(FileManifest.TYPE_REGULAR, "空文件.txt", 0, 0)));
            server.files.put(2, payload); server.files.put(3, new byte[0]);
            ClipboardFileDownloadResult result = ClipboardFileDownloader.download(context, server.client(), tree,
                    ClipboardTlsFixture.ID, ClipboardTlsFixture.ORIGIN, null, null);
            assertEquals(2, result.getTopLevelItemCount());
            assertEquals(2, result.getShareableFiles().size());
            for (ClipboardFileDownloadResult.ShareableFile file : result.getShareableFiles()) {
                try (InputStream input = context.getContentResolver().openInputStream(file.getUri())) {
                    assertNotNull(input);
                    if (file.getDisplayName().equals("测试.bin")) assertArrayEquals(payload, readAll(input));
                    else { assertEquals("空文件.txt", file.getDisplayName()); assertEquals(-1, input.read()); }
                }
            }
            assertNoStagingFiles();
        }
    }
    @Test public void collisionNeverOverwritesExistingFile() throws Exception {
        File existing = new File(PathDocumentProvider.root(context), "report.txt");
        try (FileOutputStream output = new FileOutputStream(existing)) { output.write(99); }
        try (ClipboardTlsFixture server = singleFile()) {
            ClipboardFileDownloadResult result = ClipboardFileDownloader.download(context, server.client(), tree,
                    ClipboardTlsFixture.ID, ClipboardTlsFixture.ORIGIN, null, null);
            assertNotEquals("report.txt", result.getShareableFiles().get(0).getDisplayName());
            try (InputStream input = new FileInputStream(existing)) { assertEquals(99, input.read()); assertEquals(-1, input.read()); }
            assertNoStagingFiles();
        }
    }
    @Test(timeout = 20000) public void transferFailureRemovesStagedDocuments() throws Exception {
        for (String fault : new String[]{"truncate", "write", "rename", "cancel"}) {
            android.util.Log.i("ClipboardRegression", "Failure case: " + fault);
            PathDocumentProvider.reset(context);
            try (ClipboardTlsFixture server = singleFile()) {
                server.fault = "truncate".equals(fault) ? fault : "";
                PathDocumentProvider.rejectWrites = "write".equals(fault);
                PathDocumentProvider.rejectRename = "rename".equals(fault);
                CancellationSignal cancellation = new CancellationSignal();
                try {
                    ClipboardFileDownloader.download(context, server.client(), tree, ClipboardTlsFixture.ID, ClipboardTlsFixture.ORIGIN,
                            (done, total) -> { if ("cancel".equals(fault)) cancellation.cancel(); }, cancellation);
                    fail("Accepted " + fault);
                } catch (IOException | OperationCanceledException expected) { /* Expected cleanup. */ }
                assertEquals("Leaked files after " + fault, 0, Objects.requireNonNull(PathDocumentProvider.root(context).list()).length);
                android.util.Log.i("ClipboardRegression", "Cleanup verified: " + fault);
            }
            android.util.Log.i("ClipboardRegression", "Fixture closed: " + fault);
        }
    }
    private ClipboardTlsFixture singleFile() throws Exception {
        ClipboardTlsFixture server = new ClipboardTlsFixture(context);
        byte[] bytes = ClipboardTlsFixture.payload(1024 * 1024);
        server.files.put(0, bytes);
        server.setEntries(Collections.singletonList(new FileManifest.Entry(FileManifest.TYPE_REGULAR, "report.txt", bytes.length, 0)));
        return server;
    }
    private void assertNoStagingFiles() {
        for (String name : Objects.requireNonNull(PathDocumentProvider.root(context).list())) assertFalse(name.startsWith(".moonlight-transfer-"));
    }
    private static byte[] readAll(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[65536]; int count;
        while ((count = input.read(buffer)) >= 0) output.write(buffer, 0, count);
        return output.toByteArray();
    }
}
