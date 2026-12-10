// Synthetic cross-application fixture, ZEntrosein, 2026-12-10. GPL-3.0. Test APK only.
package com.ohmymeme.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.util.Base64;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;

/** Intentionally NOT exported: the receiving application needs a real temporary drag URI grant. */
public class DragSourceProvider extends ContentProvider {
    public static final String AUTHORITY = "com.zentrosein.ohmymeme.archive.test.drag-source";
    public static final String GIF = "R0lGODlhDAAIAIEAAB60WgAAAAAAAAAAACH/C05FVFNDQVBFMi4wAwEAAAAh+QQADwAAACwAAAAADAAIAAAIEgABCBxIsKDBgwgTKlzIsGHBgAAh+QQBFAABACwAAAAADAAIAIFGWtIAAAAAAAAAAAAIEgABCBxIsKDBgwgTKlzIsGHBgAA7";
    private File image() { return new File(getContext().getCacheDir(), "drag-source-fixture.gif"); }
    @Override public boolean onCreate() {
        try (FileOutputStream out = new FileOutputStream(image())) { out.write(Base64.decode(GIF, Base64.DEFAULT)); }
        catch (IOException e) { throw new IllegalStateException(e); }
        return true;
    }
    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode) || !"/image.gif".equals(uri.getPath())) throw new FileNotFoundException("Unsupported fixture");
        return ParcelFileDescriptor.open(image(), ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public String getType(Uri uri) { return "image/gif"; }
    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
}
