// Archive test fixture, ZEntrosein, modified 2026-12-10. GPL-3.0. Never included in the app APK.
package com.ohmymeme.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

// This separate APK process cannot rely on Kotlin runtime classes from the target application.
public class TestLibraryProvider extends ContentProvider {
    public static final String AUTHORITY = "com.zentrosein.ohmymeme.archive.test.library";
    private int reads;
    private int directoryQueries;
    private int documentQueries;
    private boolean loading;
    private File root() { return new File(getContext().getCacheDir(), "saf-library"); }
    @Override public boolean onCreate() { return true; }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        try {
            File root = root();
            if (!root.getCanonicalPath().startsWith(getContext().getCacheDir().getCanonicalPath() + File.separator))
                throw new IllegalStateException("Unsafe test directory");
            switch (method) {
                case "setup":
                    if (root.exists()) throw new IllegalStateException("Unexpected fixture remains");
                    write(new File(root, "角色/爱丽丝/a.png"), "selected image");
                    write(new File(root, "其他/a.png"), "unrelated image");
                    reads = 0;
                    directoryQueries = 0;
                    documentQueries = 0;
                    loading = false;
                    break;
                case "populate":
                    for (int i = 0; i < 40; i++) write(new File(root, "角色/爱丽丝/bulk-" + i + ".png"), "bulk image");
                    break;
                case "setup_image":
                    if (root.exists()) throw new IllegalStateException("Unexpected fixture remains");
                    if (!root.mkdirs()) throw new IOException("Cannot create image fixture directory");
                    Bitmap bitmap = Bitmap.createBitmap(8, 4, Bitmap.Config.ARGB_8888);
                    bitmap.eraseColor(Color.rgb(30, 180, 90));
                    try (FileOutputStream out = new FileOutputStream(new File(root, "qq-image.bin"))) {
                        if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new IOException("Cannot encode fixture");
                    } finally { bitmap.recycle(); }
                    write(new File(root, "not-image.bin"), "This is not image data");
                    try (RandomAccessFile large = new RandomAccessFile(new File(root, "too-large.bin"), "rw")) {
                        large.setLength(20L * 1024 * 1024 + 1);
                    }
                    reads = directoryQueries = documentQueries = 0;
                    loading = false;
                    break;
                case "add_later": write(new File(root, "角色/爱丽丝/missing.png"), "new image"); break;
                case "loading": loading = true; break;
                case "ready": loading = false; break;
                case "cleanup": deleteTree(root); break;
                case "stats": break;
                default: throw new IllegalArgumentException("Unsupported test operation");
            }
            Bundle out = new Bundle();
            out.putInt("reads", reads);
            out.putInt("directory_queries", directoryQueries);
            out.putInt("document_queries", documentQueries);
            out.putBoolean("selected_exists", new File(root, "角色/爱丽丝/a.png").exists());
            File unrelated = new File(root, "其他/a.png");
            if (unrelated.exists()) out.putString("unrelated", new String(Files.readAllBytes(unrelated.toPath()), StandardCharsets.UTF_8));
            out.putBoolean("unexpected_writes", new File(root, ".nomedia").exists() ||
                new File(root, ".ohmymeme_probe").exists() || new File(root, "memes.db").exists());
            return out;
        } catch (IOException e) { throw new IllegalStateException(e); }
    }

    private void write(File file, String text) throws IOException {
        if (!file.getParentFile().isDirectory() && !file.getParentFile().mkdirs())
            throw new IOException("Cannot create fixture directory");
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }
    private void deleteTree(File file) throws IOException {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        if (file.exists() && !file.delete()) throw new IOException("Cannot remove fixture");
    }
    private File file(String id) {
        if (!id.equals("root") && !id.startsWith("root/")) throw new IllegalArgumentException("Invalid document ID");
        File root = root();
        File file = id.equals("root") ? root : new File(root, id.substring(5));
        try {
            if (!file.getCanonicalPath().equals(root.getCanonicalPath()) &&
                !file.getCanonicalPath().startsWith(root.getCanonicalPath() + File.separator))
                throw new IllegalArgumentException("Unsafe document path");
            return file;
        } catch (IOException e) { throw new IllegalStateException(e); }
    }
    private void add(MatrixCursor cursor, File file, String id) {
        if (!file.exists()) return;
        MatrixCursor.RowBuilder row = cursor.newRow();
        for (String column : cursor.getColumnNames()) {
            Object value = null;
            switch (column) {
                case Document.COLUMN_DOCUMENT_ID: value = id; break;
                case Document.COLUMN_DISPLAY_NAME: value = file.getName(); break;
                case Document.COLUMN_MIME_TYPE: value = file.isDirectory() ? Document.MIME_TYPE_DIR : "image/png"; break;
                case Document.COLUMN_SIZE: value = file.length(); break;
                case Document.COLUMN_FLAGS: value = 0; break;
                case Document.COLUMN_LAST_MODIFIED: value = file.lastModified(); break;
            }
            row.add(column, value);
        }
    }
    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sortOrder) {
        String id = DocumentsContract.getDocumentId(uri);
        MatrixCursor cursor = new MatrixCursor(projection != null ? projection : new String[] {
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_FLAGS, Document.COLUMN_LAST_MODIFIED });
        Bundle extras = new Bundle();
        extras.putBoolean(DocumentsContract.EXTRA_LOADING, loading);
        cursor.setExtras(extras);
        if ("children".equals(uri.getLastPathSegment())) {
            directoryQueries++;
            File[] children = file(id).listFiles();
            if (children != null) for (File child : children) add(cursor, child, id + "/" + child.getName());
        } else {
            documentQueries++;
            add(cursor, file(id), id);
        }
        return cursor;
    }
    @Override public String getType(Uri uri) {
        return file(DocumentsContract.getDocumentId(uri)).isDirectory() ? Document.MIME_TYPE_DIR : "image/png";
    }
    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!mode.equals("r")) throw new FileNotFoundException("Read-only fixture");
        reads++;
        return ParcelFileDescriptor.open(file(DocumentsContract.getDocumentId(uri)), ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException("Read-only fixture"); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw new UnsupportedOperationException("Read-only fixture"); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException("Read-only fixture"); }
}
