// Archive modifications, ZEntrosein, 2026-12-09. Licensed under GPL-3.0.
package com.ohmymeme.app

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MemeDetailsDbTest {
    private lateinit var raw: SQLiteDatabase
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before fun openDatabase() { raw = SQLiteDatabase.create(null) }
    @After fun closeDatabase() { raw.close() }

    @Test fun upgradesLegacyRowsWithoutLosingMetadataOrOrder() {
        raw.execSQL("""CREATE TABLE memes (
            id INTEGER PRIMARY KEY AUTOINCREMENT, filename TEXT NOT NULL,
            file_hash TEXT NOT NULL DEFAULT '', original_name TEXT NOT NULL DEFAULT '',
            width INTEGER DEFAULT 0, height INTEGER DEFAULT 0, file_size INTEGER DEFAULT 0,
            mime_type TEXT DEFAULT 'image/png', sort_order INTEGER DEFAULT 0,
            stego_of_hash TEXT, from_stego INTEGER DEFAULT 0,
            created_at TEXT NOT NULL DEFAULT '2025-01-01', updated_at TEXT NOT NULL DEFAULT '2025-01-01'
        )""")
        raw.execSQL("INSERT INTO memes (id, filename, original_name, sort_order) VALUES (42, 'legacy.png', '旧标题', 17)")
        val db = MemeDb(context, raw)
        val loaded = db.getMemeDetails(42)!!
        assertEquals("旧标题", loaded.meme.originalName)
        assertEquals("legacy.png", loaded.meme.filename)
        assertEquals(17, loaded.meme.sortOrder)
        assertEquals("", loaded.manualDescription)
        assertEquals("", loaded.manualOcrText)
        raw.execSQL("UPDATE memes SET ai_description='AI 来源', ai_ocr_text='AI 文字' WHERE id=42")
        val group = db.createCollection("旧分组")
        db.addToCollection(42, group)
        raw.execSQL("UPDATE meme_collections SET sort_order=23 WHERE meme_id=42")
        val draft = MemeDetailsDraft("新标题", "人工描述", "第一行\n第二行", setOf("爱丽丝"), setOf(group))
        db.saveMemeDetails(42, draft)
        val reopened = MemeDb(context, raw).getMemeDetails(42)!!
        assertEquals(draft, MemeDetailsDraft.from(reopened))
        assertEquals("AI 来源", reopened.aiDescription)
        assertEquals("AI 文字", reopened.aiOcrText)
        assertEquals("legacy.png", reopened.meme.filename)
        assertEquals(17, reopened.meme.sortOrder)
        raw.rawQuery("SELECT sort_order FROM meme_collections WHERE meme_id=42", null).use {
            assertTrue(it.moveToFirst())
            assertEquals(23, it.getInt(0))
        }
    }

    @Test fun rollsBackTextTagsAndMembershipWhenAnInsertFails() {
        val db = MemeDb(context, raw)
        val id = db.addMeme("original.png", originalName = "原标题", tags = listOf("原标签"))
        val oldGroup = db.createCollection("原分组")
        val newGroup = db.createCollection("新分组")
        db.addToCollection(id, oldGroup)
        val before = db.getMemeDetails(id)!!
        raw.execSQL("""CREATE TRIGGER fail_membership BEFORE INSERT ON meme_collections
            WHEN NEW.collection_id=$newGroup BEGIN SELECT RAISE(ABORT, 'forced failure'); END""")
        try {
            db.saveMemeDetails(id, MemeDetailsDraft("改标题", "描述", "文字", setOf("新标签"), setOf(newGroup)))
            fail("The write must fail")
        } catch (_: android.database.sqlite.SQLiteException) {
            assertEquals(before, db.getMemeDetails(id))
            assertEquals(listOf("原标签"), db.getAllTags())
        }
    }

    @Test fun rejectsRemovedMemesAndGroupsWithoutCreatingOrphanTags() {
        val db = MemeDb(context, raw)
        val id = db.addMeme("test.png", originalName = "原标题")
        val before = db.getMemeDetails(id)
        val draft = MemeDetailsDraft("改标题", "描述", "文字", setOf("新标签"), setOf(9999L))
        try { db.saveMemeDetails(id, draft); fail("Missing group must fail") }
        catch (_: IllegalStateException) { assertEquals(before, db.getMemeDetails(id)) }
        db.deleteMeme(id)
        try { db.saveMemeDetails(id, draft.copy(collectionIds = emptySet())); fail("Missing meme must fail") }
        catch (_: IllegalStateException) { assertTrue(db.getAllTags().isEmpty()) }
    }

    @Test fun editingDetailsDoesNotReorderTiedGlobalOrGroupMembers() {
        val db = MemeDb(context, raw)
        val old = db.addMeme("old.png", originalName = "旧表情")
        val newer = db.addMeme("new.png", originalName = "新表情")
        raw.execSQL("UPDATE memes SET created_at='2025-01-01', updated_at='2025-01-01' WHERE id=?", arrayOf(old))
        raw.execSQL("UPDATE memes SET created_at='2025-02-01', updated_at='2025-02-01' WHERE id=?", arrayOf(newer))
        val group = db.createCollection("分组")
        db.addToCollection(old, group)
        db.addToCollection(newer, group)
        val global = db.getAll().map { it.id }
        val grouped = db.search(collectionId = group).map { it.id }
        db.saveMemeDetails(old, MemeDetailsDraft.from(db.getMemeDetails(old)!!).copy(description = "新描述"))
        assertEquals(global, db.getAll().map { it.id })
        assertEquals(grouped, db.search(collectionId = group).map { it.id })
    }
}
