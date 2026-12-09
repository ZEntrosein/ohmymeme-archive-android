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
    @Test fun reusesWholeDirectoryListingsAcrossHundredsOfPathsAndRefreshesNextImport() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val ctx = instrumentation.targetContext
        val provider = android.net.Uri.parse("content://${TestLibraryProvider.AUTHORITY}")
        fun call(method: String) = checkNotNull(ctx.contentResolver.call(provider, method, null, null))
        call("setup")
        val uri = DocumentsContract.buildTreeDocumentUri(TestLibraryProvider.AUTHORITY, "root").toString()
        try {
            call("populate")
            val resolver = ExternalLibrary.Resolver(ctx, uri)
            repeat(20) {
                repeat(40) { index -> assertNotNull(resolver.resolve("角色/爱丽丝/bulk-$index.png")) }
                assertNull(resolver.resolve("角色/爱丽丝/missing.png"))
                assertNull(resolver.resolve("不存在/a.png"))
                assertNull(resolver.resolve("角色/爱丽丝"))
                assertNull(resolver.resolve("角色/爱丽丝/a.png/child.png"))
            }
            assertEquals(3, resolver.directoryCount)
            val stats = call("stats")
            assertEquals(3, stats.getInt("directory_queries"))
            assertEquals(0, stats.getInt("document_queries"))
            assertEquals(0, stats.getInt("reads"))
            call("add_later")
            assertNull(resolver.resolve("角色/爱丽丝/missing.png"))
            assertNotNull(ExternalLibrary.Resolver(ctx, uri).resolve("角色/爱丽丝/missing.png"))
            assertEquals(6, call("stats").getInt("directory_queries"))
        } finally { call("cleanup") }
    }

    @Test fun incompleteProviderListingIsNotCachedOrImportedAsMissing() {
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
            val resolver = ExternalLibrary.Resolver(ctx, uri)
            call("loading")
            try {
                db.mergeMetadata(doc, uri, false, { _, path -> resolver.resolve(path) != null })
                fail("An incomplete listing must not be accepted")
            } catch (e: IllegalStateException) { assertTrue(e.message.orEmpty().contains("仍在加载")) }
            assertEquals(0, resolver.directoryCount)
            assertEquals(0, db.totalCount())
            call("ready")
            assertNotNull(resolver.resolve("角色/爱丽丝/a.png"))
            assertEquals(3, resolver.directoryCount)
        } finally { raw.close(); call("cleanup") }
    }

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
