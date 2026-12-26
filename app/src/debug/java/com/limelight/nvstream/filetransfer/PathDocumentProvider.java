package com.limelight.nvstream.filetransfer;

import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import android.provider.DocumentsProvider;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/** Debug-only SAF provider with path-based IDs, like Android's external storage provider. */
public final class PathDocumentProvider extends DocumentsProvider {
    public static boolean rejectWrites;
    public static boolean rejectRename;
    private static final String[] COLUMNS = {Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_FLAGS, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED};

    public static File root(Context context) {
        File root = new File(context.getCacheDir(), "clipboard-saf-regression");
        if (!root.isDirectory() && !root.mkdirs()) throw new IllegalStateException("Cannot create test root");
        return root;
    }

    public static void reset(Context context) {
        rejectWrites = false;
        rejectRename = false;
        File[] files = root(context).listFiles();
        if (files != null) for (File file : files) remove(file);
    }

    private static void remove(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) remove(child);
        if (!file.delete()) throw new IllegalStateException("Cannot remove test file");
    }

    private File resolve(String id) throws FileNotFoundException {
        try {
            File base = root(getContext()).getCanonicalFile();
            File file = "root".equals(id) ? base : new File(base, id.substring(5)).getCanonicalFile();
            if ((!"root".equals(id) && !id.startsWith("root/")) ||
                    (!file.equals(base) && !file.getPath().startsWith(base.getPath() + File.separator)))
                throw new IOException("Outside test root");
            return file;
        } catch (IOException | IndexOutOfBoundsException error) {
            throw new FileNotFoundException("Invalid test document");
        }
    }

    private String id(File file) throws FileNotFoundException {
        try {
            String base = root(getContext()).getCanonicalPath();
            String path = file.getCanonicalPath();
            if (base.equals(path)) return "root";
            if (!path.startsWith(base + File.separator)) throw new IOException("Outside test root");
            return "root/" + path.substring(base.length() + 1);
        } catch (IOException error) { throw new FileNotFoundException(error.getMessage()); }
    }

    private void add(MatrixCursor cursor, File file) throws FileNotFoundException {
        if (!file.exists()) throw new FileNotFoundException("Missing test document");
        MatrixCursor.RowBuilder row = cursor.newRow();
        for (String column : cursor.getColumnNames()) {
            switch (column) {
                case Document.COLUMN_DOCUMENT_ID: row.add(id(file)); break;
                case Document.COLUMN_DISPLAY_NAME: row.add(file.getName()); break;
                case Document.COLUMN_MIME_TYPE: row.add(file.isDirectory() ? Document.MIME_TYPE_DIR : "application/octet-stream"); break;
                case Document.COLUMN_FLAGS: row.add(Document.FLAG_SUPPORTS_DELETE | Document.FLAG_SUPPORTS_RENAME |
                        (file.isDirectory() ? Document.FLAG_DIR_SUPPORTS_CREATE : Document.FLAG_SUPPORTS_WRITE)); break;
                case Document.COLUMN_SIZE: row.add(file.length()); break;
                case Document.COLUMN_LAST_MODIFIED: row.add(file.lastModified()); break;
                default: row.add(null);
            }
        }
    }

    @Override public boolean onCreate() { return true; }
    @Override public Cursor queryRoots(String[] projection) {
        MatrixCursor cursor = new MatrixCursor(new String[]{Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_FLAGS});
        cursor.addRow(new Object[]{"root", "root", "Clipboard regression", Root.FLAG_SUPPORTS_CREATE});
        return cursor;
    }
    @Override public Cursor queryDocument(String documentId, String[] projection) throws FileNotFoundException {
        MatrixCursor cursor = new MatrixCursor(projection == null ? COLUMNS : projection);
        add(cursor, resolve(documentId));
        return cursor;
    }
    @Override public Cursor queryChildDocuments(String parentId, String[] projection, String sortOrder) throws FileNotFoundException {
        MatrixCursor cursor = new MatrixCursor(projection == null ? COLUMNS : projection);
        File[] files = resolve(parentId).listFiles();
        if (files != null) for (File file : files) add(cursor, file);
        return cursor;
    }
    @Override public boolean isChildDocument(String parentId, String documentId) {
        try {
            File parent = resolve(parentId), child = resolve(documentId);
            return child.equals(parent) || child.getPath().startsWith(parent.getPath() + File.separator);
        } catch (FileNotFoundException error) { return false; }
    }
    @Override public String createDocument(String parentId, String mimeType, String name) throws FileNotFoundException {
        if (name.contains("/") || name.contains("\\")) throw new FileNotFoundException("Invalid name");
        File file = new File(resolve(parentId), name);
        try {
            if (!(Document.MIME_TYPE_DIR.equals(mimeType) ? file.mkdir() : file.createNewFile()))
                throw new IOException("Already exists");
            return id(file);
        } catch (IOException error) { throw new FileNotFoundException(error.getMessage()); }
    }
    @Override public String renameDocument(String documentId, String name) throws FileNotFoundException {
        if (rejectRename) throw new FileNotFoundException("Injected rename failure");
        if (name.contains("/") || name.contains("\\")) throw new FileNotFoundException("Invalid name");
        File before = resolve(documentId), after = new File(before.getParentFile(), name);
        if (after.exists() || !before.renameTo(after)) throw new FileNotFoundException("Cannot rename");
        return id(after);
    }
    @Override public void deleteDocument(String documentId) throws FileNotFoundException {
        if ("root".equals(documentId)) throw new FileNotFoundException("Root cannot be removed");
        remove(resolve(documentId));
    }
    @Override public ParcelFileDescriptor openDocument(String documentId, String mode, CancellationSignal signal) throws FileNotFoundException {
        if (rejectWrites && mode.contains("w")) throw new FileNotFoundException("Injected write failure");
        return ParcelFileDescriptor.open(resolve(documentId), ParcelFileDescriptor.parseMode(mode));
    }
}
