// Archive modifications, ZEntrosein, 2026-12-09. GPL-3.0.
package com.ohmymeme.app

import android.database.sqlite.SQLiteDatabase
import android.provider.DocumentsContract
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ExternalLibrarySafTest {
    @Test fun resolvesExactTreePathWithoutDownloadingAndDoesNotWriteToProvider() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val ctx = instrumentation.targetContext
        val folder = File(instrumentation.context.cacheDir, "saf-library")
        check(!folder.exists()) { "Unexpected test fixture remains" }
        val selected = File(folder, "角色/爱丽丝/a.png").apply { parentFile!!.mkdirs(); writeText("selected image") }
        val unrelated = File(folder, "其他/a.png").apply { parentFile!!.mkdirs(); writeText("unrelated image") }
        val uri = DocumentsContract.buildTreeDocumentUri(TestLibraryProvider.AUTHORITY, "root").toString()
        instrumentation.context.grantUriPermission(ctx.packageName, android.net.Uri.parse(uri),
            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
        val raw = SQLiteDatabase.create(null)
        try {
            val db = MemeDb(ctx, raw)
            val doc = instrumentation.context.assets.open("archive_metadata_v2.json").use { MetadataDocument.read(it) }
            val r = db.mergeMetadata(doc, uri, false, { _, path -> ExternalLibrary.resolve(ctx, uri, path) != null })
            assertEquals(1, r.added); assertEquals(1, r.missing)
            assertFalse(File(folder, "read-count").exists())
            val link = db.externalMedia("a.png")!!
            val file = ExternalLibrary.resolve(ctx, link.first, link.second)!!
            assertEquals("selected image", file.openInputStream().use { it.readBytes().toString(Charsets.UTF_8) })
            assertEquals("1", File(folder, "read-count").readText())
            assertFalse(file.delete())
            assertEquals("unrelated image", unrelated.readText())
            assertTrue(selected.exists())
            assertFalse(File(folder, ".nomedia").exists())
            assertFalse(File(folder, ".ohmymeme_probe").exists())
            assertFalse(File(folder, "memes.db").exists())
        } finally {
            raw.close()
            // Delete only this known test fixture; never a user's selected SAF directory.
            folder.deleteRecursively()
        }
    }
}
