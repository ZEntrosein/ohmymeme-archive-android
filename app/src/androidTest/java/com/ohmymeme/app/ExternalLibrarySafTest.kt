// Archive modifications, ZEntrosein, 2026-12-09. GPL-3.0.
package com.ohmymeme.app

import android.database.sqlite.SQLiteDatabase
import android.provider.DocumentsContract
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExternalLibrarySafTest {
    @Test fun resolvesExactTreePathWithoutDownloadingAndDoesNotWriteToProvider() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val ctx = instrumentation.targetContext
        val provider = android.net.Uri.parse("content://${TestLibraryProvider.AUTHORITY}")
        fun call(method: String) = checkNotNull(ctx.contentResolver.call(provider, method, null, null))
        call("setup")
        val uri = DocumentsContract.buildTreeDocumentUri(TestLibraryProvider.AUTHORITY, "root").toString()
        val raw = SQLiteDatabase.create(null)
        try {
            val db = MemeDb(ctx, raw)
            val doc = instrumentation.context.assets.open("archive_metadata_v2.json").use { MetadataDocument.read(it) }
            val r = db.mergeMetadata(doc, uri, false, { _, path -> ExternalLibrary.resolve(ctx, uri, path) != null })
            assertEquals(1, r.added); assertEquals(1, r.missing)
            assertEquals(0, call("stats").getInt("reads"))
            val link = db.externalMedia("a.png")!!
            val file = ExternalLibrary.resolve(ctx, link.first, link.second)!!
            assertEquals("selected image", file.openInputStream().use { it.readBytes().toString(Charsets.UTF_8) })
            assertEquals(1, call("stats").getInt("reads"))
            assertFalse(file.delete())
            val stats = call("stats")
            assertEquals("unrelated image", stats.getString("unrelated"))
            assertTrue(stats.getBoolean("selected_exists"))
            assertFalse(stats.getBoolean("unexpected_writes"))
        } finally {
            raw.close()
            call("cleanup")
        }
    }
}
