// Archive modifications, ZEntrosein, 2026-12-09. GPL-3.0.
package com.ohmymeme.app

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class MetadataImportTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var raw: SQLiteDatabase
    private lateinit var db: MemeDb
    private fun document() = InstrumentationRegistry.getInstrumentation().context.assets
        .open("archive_metadata_v2.json").use { MetadataDocument.read(it) }
    @Before fun setup() { raw = SQLiteDatabase.create(null); db = MemeDb(context, raw) }
    @After fun cleanup() { raw.close() }
    private fun count(table: String) = raw.rawQuery("SELECT COUNT(*) FROM $table", null).use {
        it.moveToFirst(); it.getInt(0)
    }

    @Test fun importsPathsDetailsGroupsFavoritesAndRetainsUnimplementedData() {
        val doc = document()
        val checked = mutableListOf<String>()
        val result = db.mergeMetadata(doc, "content://library/root", false, { _, path -> checked.add(path); true })
        assertEquals(2, result.added)
        assertEquals(1, result.chats)
        assertEquals(listOf("角色/爱丽丝/a.png", "角色/爱丽丝/b.gif"), checked)
        val meme = db.getByHash("a".repeat(64))!!
        assertEquals("来源描述", db.getMemeDetails(meme.id)!!.manualDescription)
        assertEquals(listOf("爱丽丝"), db.getMemeTags(meme.id))
        assertTrue(db.isFavorite(meme.id))
        assertEquals("角色 / 爱丽丝", db.externalCategory(meme.id))
        assertEquals("角色/爱丽丝/a.png", db.externalMedia(meme.filename)!!.second)
        val child = db.getCollections().first { it.name == "小分组" }
        assertEquals("常用", db.getCollections().first { it.id == child.parentId }.name)
        raw.rawQuery("SELECT payload FROM archive_metadata", null).use {
            assertTrue(it.moveToFirst())
            assertEquals(doc.payload.toString(), JSONObject(it.getString(0)).toString())
        }
    }
    @Test fun repeatedImportsPreserveLocalEditsGlobalAndMemberOrderWithoutDuplicates() {
        db.mergeMetadata(document(), "root", false, { _, _ -> true })
        val items = db.getAll()
        val group = db.getCollections().first { it.name == "小分组" }.id
        db.reorderMemes(items.reversed().map { it.id })
        db.reorderCollectionMembers(group, items.reversed().map { it.id })
        val originalOrder = db.getAll().map { it.id }
        val memberOrder = db.search(collectionId = group).map { it.id }
        val id = items[0].id
        val draft = MemeDetailsDraft.from(db.getMemeDetails(id)!!).copy(title = "手机编辑", description = "手机描述")
        db.saveMemeDetails(id, draft)
        val result = db.mergeMetadata(document(), "root", false, { _, _ -> true })
        assertEquals(2, result.matched)
        assertEquals(2, count("memes"))
        assertEquals(1, count("archive_metadata"))
        assertEquals(draft, MemeDetailsDraft.from(db.getMemeDetails(id)!!))
        assertEquals(originalOrder, db.getAll().map { it.id })
        assertEquals(memberOrder, db.search(collectionId = group).map { it.id })
        db.mergeMetadata(document(), "root", true, { _, _ -> true })
        assertEquals("来源描述", db.getMemeDetails(id)!!.manualDescription)
        assertEquals(originalOrder, db.getAll().map { it.id })
    }
    @Test fun transactionRollsBackEverythingOnAssociationFailure() {
        raw.execSQL("CREATE TRIGGER fail_tags BEFORE INSERT ON meme_tags BEGIN SELECT RAISE(ABORT,'forced failure'); END")
        try { db.mergeMetadata(document(), "root", false, { _, _ -> true }); fail() }
        catch (_: android.database.sqlite.SQLiteException) {
            for (t in listOf("memes", "collections", "tags", "archive_media", "archive_metadata")) assertEquals(t, 0, count(t))
        }
    }
    @Test fun handlesMissingConflictingAndHiddenFilesWithoutDisclosingHiddenItems() {
        db.addMeme("a.png", fileHash = "c".repeat(64), originalName = "不同图片")
        val r = db.mergeMetadata(document(), "root", false, { row, _ -> row.getLong("id") == 10L })
        assertEquals(1, r.conflicts); assertEquals(1, r.missing); assertEquals(0, r.added)
        val json = document().payload
        json.getJSONObject("data").getJSONArray("collections").getJSONObject(0).put("is_hidden", 1)
        var reads = 0
        val hidden = db.mergeMetadata(MetadataDocument.parse(json.toString()), "root", false, { _, _ -> reads++; true })
        assertEquals(2, hidden.hidden); assertEquals(0, reads); assertEquals(1, count("memes"))
    }
    @Test fun readonlyFileCannotBeChangedOrDeletedEvenThroughChildAndSiblingHandles() {
        val folder = File(context.cacheDir, "readonly-${System.nanoTime()}").apply { mkdirs() }
        val image = File(folder, "a.png").apply { writeText("original") }
        try {
            val root = StorFile.real(context, folder).readOnly()
            assertFalse(root.child("a.png").delete())
            assertFalse(root.child("a.png").sibling("a.png").delete())
            for (file in listOf(root.child("a.png"), root.listFiles()[0])) {
                try { file.writeBytes(byteArrayOf(1)); fail() } catch (_: IllegalStateException) { }
                try { file.writeBytesAtomic(byteArrayOf(2)); fail() } catch (_: IllegalStateException) { }
            }
            try { root.createFile("x.png", "image/png"); fail() } catch (_: IllegalStateException) { }
            assertEquals("original", image.readText())
        } finally { image.delete(); folder.delete() }
    }

    @Test fun removingPhoneRecordsClearsLinksAndRetainsSourceSnapshots() {
        db.mergeMetadata(document(), "root", false, { _, _ -> true })
        val items = db.getAll()
        db.deleteMeme(items[0].id)
        assertEquals(1, count("archive_media"))
        db.deleteMemes(listOf(items[1].id))
        assertEquals(0, count("archive_media"))
        assertEquals(1, count("archive_metadata"))
    }
}
