package com.limelight.nvstream.filetransfer;

import android.content.Context;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;
import android.webkit.MimeTypeMap;
import androidx.documentfile.provider.DocumentFile;

import com.limelight.nvstream.http.NvHTTP;
import com.limelight.transfer.FileManifest;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class ClipboardFileDownloader {
    public interface Listener {
        void onProgress(long transferredBytes, long totalBytes);
    }

    private ClipboardFileDownloader() {
    }

    public static ClipboardFileDownloadResult download(
            Context context,
            NvHTTP http,
            Uri destinationTree,
            String transferId,
            long originId,
            Listener listener) throws IOException {
        return download(
                context,
                http,
                destinationTree,
                transferId,
                originId,
                listener,
                null);
    }

    public static ClipboardFileDownloadResult download(
            Context context,
            NvHTTP http,
            Uri destinationTree,
            String transferId,
            long originId,
            Listener listener,
            CancellationSignal cancellationSignal)
            throws IOException {
        DocumentFile root = DocumentFile.fromTreeUri(context, destinationTree);
        if (root == null || !root.isDirectory() || !root.canWrite()) {
            throw new IOException("Selected directory is no longer writable");
        }

        throwIfCanceled(cancellationSignal);
        byte[] encoded = http.downloadClipboardFileManifest(
                transferId, originId, cancellationSignal);
        FileManifest manifest = FileManifest.decode(encoded);
        Map<String, DocumentFile> documents = new HashMap<>();
        Map<String, String> storedNames = new HashMap<>();
        List<TopLevelItem> topLevelItems = new ArrayList<>();
        List<DownloadedFile> downloadedFiles = new ArrayList<>();
        long transferred = 0;

        try {
            for (int index = 0; index < manifest.entries.size(); index++) {
                throwIfCanceled(cancellationSignal);
                FileManifest.Entry entry = manifest.entries.get(index);
                int separator = entry.path.lastIndexOf('/');
                DocumentFile parent;
                String displayName;
                if (separator < 0) {
                    parent = root;
                    displayName = uniqueStagingName(
                            parent,
                            entry.type == FileManifest.TYPE_DIRECTORY);
                }
                else {
                    parent = documents.get(entry.path.substring(0, separator));
                    displayName = entry.path.substring(separator + 1);
                    if (parent == null || !parent.isDirectory()) {
                        throw new IOException("File manifest parent is unavailable");
                    }
                }

                DocumentFile document;
                if (entry.type == FileManifest.TYPE_DIRECTORY) {
                    document = parent.createDirectory(displayName);
                }
                else {
                    document = parent.createFile("application/octet-stream", displayName);
                }
                if (document == null) {
                    throw new IOException("Unable to create " + displayName);
                }
                if (separator < 0) {
                    topLevelItems.add(new TopLevelItem(
                            document,
                            entry.path,
                            entry.type == FileManifest.TYPE_DIRECTORY));
                }
                documents.put(entry.path, document);
                String storedName = document.getName();
                storedNames.put(entry.path, storedName == null ? displayName : storedName);

                if (entry.type != FileManifest.TYPE_REGULAR) {
                    continue;
                }
                downloadedFiles.add(new DownloadedFile(entry.path));

                try (OutputStream output = context.getContentResolver()
                        .openOutputStream(document.getUri(), "w")) {
                    if (output == null) {
                        throw new IOException("Unable to open " + displayName);
                    }
                    final long completedBeforeFile = transferred;
                    final long[] lastProgressMs = {0};
                    http.downloadClipboardFile(transferId, originId, index, entry.size,
                            output, cancellationSignal, bytes -> {
                                long now = android.os.SystemClock.elapsedRealtime();
                                if (listener != null && (bytes == entry.size || now - lastProgressMs[0] >= 100)) {
                                    lastProgressMs[0] = now;
                                    listener.onProgress(completedBeforeFile + bytes, manifest.totalFileBytes);
                                }
                            });
                    transferred += entry.size;
                    output.flush();
                }
            }

            commitTopLevelItems(root, topLevelItems, cancellationSignal);
            return createResult(topLevelItems, downloadedFiles, storedNames, cancellationSignal);
        } catch (Throwable error) {
            deleteTopLevelItems(topLevelItems);
            if (error instanceof OperationCanceledException) {
                throw (OperationCanceledException)error;
            }
            if (error instanceof IOException) {
                throw (IOException)error;
            }
            throw new IOException("File download failed", error);
        }
    }

    private static void commitTopLevelItems(
            DocumentFile root,
            List<TopLevelItem> topLevelItems,
            CancellationSignal cancellationSignal) throws IOException {
        for (TopLevelItem item : topLevelItems) {
            throwIfCanceled(cancellationSignal);
            String finalName = uniqueName(
                    root,
                    item.requestedName,
                    item.directory);
            if (!item.document.renameTo(finalName)) {
                throw new IOException(
                        "Unable to commit " + item.requestedName);
            }
        }
        throwIfCanceled(cancellationSignal);
    }

    private static void deleteTopLevelItems(
            List<TopLevelItem> topLevelItems) {
        for (int index = topLevelItems.size() - 1; index >= 0; index--) {
            try {
                topLevelItems.get(index).document.delete();
            }
            catch (Throwable ignored) {
            }
        }
    }

    private static ClipboardFileDownloadResult createResult(
            List<TopLevelItem> topLevelItems,
            List<DownloadedFile> downloadedFiles,
            Map<String, String> storedNames,
            CancellationSignal cancellationSignal) throws IOException {
        Map<String, DocumentFile> committedRoots = new HashMap<>();
        for (TopLevelItem item : topLevelItems) {
            committedRoots.put(item.requestedName, item.document);
        }
        // Some SAF providers encode the parent path in every document ID.
        // Renaming a staging directory invalidates its descendants' old URIs.
        // Resolve against the committed roots, indexing each directory once.
        Map<String, Map<String, DocumentFile>> childIndexes = new HashMap<>();
        List<ClipboardFileDownloadResult.ShareableFile> shareableFiles =
                new ArrayList<>(downloadedFiles.size());
        for (DownloadedFile downloadedFile : downloadedFiles) {
            throwIfCanceled(cancellationSignal);
            String[] segments = downloadedFile.requestedPath.split("/");
            String prefix = segments[0];
            DocumentFile document = committedRoots.get(prefix);
            for (int index = 1; index < segments.length && document != null; index++) {
                Map<String, DocumentFile> children = childIndexes.get(prefix);
                if (children == null) {
                    children = new HashMap<>();
                    for (DocumentFile child : document.listFiles()) {
                        throwIfCanceled(cancellationSignal);
                        children.put(child.getName(), child);
                    }
                    childIndexes.put(prefix, children);
                }
                prefix += "/" + segments[index];
                document = children.get(storedNames.get(prefix));
            }
            if (document == null || !document.isFile()) {
                throw new IOException("Committed file is unavailable: " + downloadedFile.requestedPath);
            }
            String displayName = document.getName();
            if (displayName == null || displayName.trim().isEmpty()) {
                displayName = leafName(downloadedFile.requestedPath);
            }
            shareableFiles.add(
                    new ClipboardFileDownloadResult.ShareableFile(
                            document.getUri(),
                            displayName,
                            inferMimeType(displayName)));
        }
        return new ClipboardFileDownloadResult(
                topLevelItems.size(),
                shareableFiles);
    }

    private static String leafName(String path) {
        int separator = path.lastIndexOf('/');
        return separator >= 0 ? path.substring(separator + 1) : path;
    }

    private static String inferMimeType(String displayName) {
        int separator = displayName.lastIndexOf('.');
        if (separator >= 0 && separator < displayName.length() - 1) {
            String extension = displayName
                    .substring(separator + 1)
                    .toLowerCase(Locale.ROOT);
            String mimeType = MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(extension);
            if (mimeType != null && !mimeType.isEmpty()) {
                return mimeType;
            }
        }
        return "application/octet-stream";
    }

    private static String uniqueStagingName(
            DocumentFile parent,
            boolean directory) {
        String requested = ".moonlight-transfer-" + UUID.randomUUID() +
                (directory ? "" : ".part");
        return uniqueName(parent, requested, directory);
    }

    private static void throwIfCanceled(
            CancellationSignal cancellationSignal) {
        if (cancellationSignal != null) {
            cancellationSignal.throwIfCanceled();
        }
    }

    private static String uniqueName(DocumentFile parent, String requested,
                                     boolean directory) {
        String candidate = requested;
        int suffix = 2;
        while (containsName(parent, candidate)) {
            candidate = FileManifest.appendCollisionSuffix(
                    requested, suffix++, directory);
        }
        return candidate;
    }

    private static boolean containsName(DocumentFile parent, String name) {
        for (DocumentFile child : parent.listFiles()) {
            String childName = child.getName();
            if (childName != null && childName.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    private static final class TopLevelItem {
        final DocumentFile document;
        final String requestedName;
        final boolean directory;

        TopLevelItem(DocumentFile document,
                     String requestedName,
                     boolean directory) {
            this.document = document;
            this.requestedName = requestedName;
            this.directory = directory;
        }
    }

    private static final class DownloadedFile {
        final String requestedPath;

        DownloadedFile(String requestedPath) {
            this.requestedPath = requestedPath;
        }
    }
}
