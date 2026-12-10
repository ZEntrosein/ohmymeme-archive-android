// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import android.database.sqlite.SQLiteDatabase
import android.database.CursorWindow
import android.database.sqlite.SQLiteBlobTooBigException
import android.database.sqlite.SQLiteCursor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FolderDbTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var raw: SQLiteDatabase
    private lateinit var db: MemeDb
    @Before fun setup() { raw = SQLiteDatabase.create(null); db = MemeDb(context, raw) }
    @After fun cleanup() { raw.close() }
    private fun meme(name: String) = db.addMeme("$name.png", name.repeat(64).take(64))
    private fun document() = InstrumentationRegistry.getInstrumentation().context.assets.open("archive_metadata_v2.json").use { MetadataDocument.read(it) }

    @Test fun categoriesAreSingleGroupsAreMultipleAndBothIncludeDeepDescendants() {
        val cat = db.folders(true)
        val c = cat.create("角色/游戏/爱丽丝")
        val parent = cat.nodes().first { it.name == "角色" }.id
        val g1 = db.createCollection("常用/角色/爱丽丝")
        val g2 = db.createCollection("斗图")
        val a = meme("a"); val b = meme("b")
        cat.assign(listOf(a), c)
        db.addToCollection(a, g1); db.addToCollection(a, g2); db.addToCollection(b, g2)
        assertEquals(setOf(g1, g2), db.getMemeDetails(a)!!.collectionIds)
        assertEquals(listOf(a), db.search(categoryId = parent).map { it.id })
        assertEquals(1, db.count(categoryId = parent))
        assertEquals(listOf(b), db.search(categoryId = -1).map { it.id })
        assertEquals(0, db.count(uncategorizedOnly = true))
        assertEquals(1, db.count(categoryId = -1))
        val rootGroup = db.getCollections().first { it.name == "常用" }.id
        assertEquals(listOf(a), db.search(collectionId = rootGroup).map { it.id })
        cat.assign(listOf(a), cat.create("反应"))
        assertTrue(db.search(categoryId = parent).isEmpty())
        assertEquals(setOf(g1, g2), db.getMemeDetails(a)!!.collectionIds)
    }

    @Test fun repeatedNamesUnderDifferentParentsResolveCorrectlyAndPathsAreIdempotent() {
        for (categories in listOf(false, true)) {
            val store = db.folders(categories)
            val first = store.create("A/同名/子级")
            val second = store.create("B/同名/子级")
            assertNotEquals(first, second)
            assertEquals(first, store.create("A/同名/子级"))
            assertEquals(6, store.nodes().size)
            try { store.create("错误/../路径"); fail("Unsafe path accepted") } catch (_: IllegalArgumentException) { }
            assertEquals(6, store.nodes().size)
        }
    }

    @Test fun oldSnapshotsRestoreCategoryTreesAndAssignmentsWithoutReadingMedia() {
        val doc = document()
        val id = db.addMeme("a.png", "a".repeat(64))
        raw.execSQL("INSERT INTO archive_metadata(root_uri,digest,payload) VALUES (?,?,?)", arrayOf("root", "fixture", doc.payload.toString()))
        raw.execSQL("DELETE FROM archive_schema WHERE name='categories'")
        val upgraded = MemeDb(context, raw)
        val category = upgraded.getMemeDetails(id)!!.categoryId
        assertEquals("角色 / 爱丽丝", FolderTree(upgraded.folders(true).nodes()).labels()[category])
        assertEquals(1, upgraded.totalCount())
        val count = upgraded.folders(true).nodes().size
        MemeDb(context, raw)
        assertEquals(count, upgraded.folders(true).nodes().size)
    }

    @Test fun largeMetadataSnapshotRestoresWithoutPuttingJsonInCursorWindow() {
        val doc = document()
        doc.rows("memes").first().put("manual_description", "中文🙂".repeat(400000))
        val payload = doc.payload.toString()
        assertTrue(payload.toByteArray(Charsets.UTF_8).size > 3 * 1024 * 1024)
        val id = db.addMeme("a.png", "a".repeat(64), originalName = "保留手机标题")
        raw.execSQL("INSERT INTO archive_metadata(root_uri,digest,payload) VALUES (?,?,?)", arrayOf("root", "large", payload))
        (raw.rawQuery("SELECT payload FROM archive_metadata", null) as SQLiteCursor).use { cursor ->
            cursor.window = CursorWindow("bounded-regression", 128 * 1024L)
            try { cursor.moveToFirst(); fail("Large payload unexpectedly fit in the bounded window") }
            catch (_: SQLiteBlobTooBigException) { }
        }
        raw.execSQL("DELETE FROM archive_schema WHERE name='categories'")
        val upgraded = MemeDb(context, raw)
        val category = upgraded.getMemeDetails(id)!!.categoryId
        assertEquals("角色 / 爱丽丝", FolderTree(upgraded.folders(true).nodes()).labels()[category])
        assertEquals("保留手机标题", upgraded.getById(id)!!.originalName)
        raw.compileStatement("SELECT payload FROM archive_metadata WHERE digest='large'").use {
            assertEquals(payload, it.simpleQueryForString())
        }
        assertEquals(1, upgraded.totalCount())
        MemeDb(context, raw)
        assertEquals(category, upgraded.getMemeDetails(id)!!.categoryId)
    }

    @Test fun metadataReimportsPreserveExplicitPhoneCategoryIncludingUnassigned() {
        db.mergeMetadata(document(), "root", false, { _, _ -> true })
        val id = db.getByHash("a".repeat(64))!!.id
        assertNotNull(db.getMemeDetails(id)!!.categoryId)
        db.folders(true).assign(listOf(id), null)
        db.mergeMetadata(document(), "root", true, { _, _ -> true })
        assertNull(db.getMemeDetails(id)!!.categoryId)
        val local = db.folders(true).create("手机/自选")
        db.folders(true).assign(listOf(id), local)
        db.mergeMetadata(document(), "root", false, { _, _ -> true })
        assertEquals(local, db.getMemeDetails(id)!!.categoryId)
        assertEquals("角色/爱丽丝/a.png", db.externalMedia("a.png")!!.second)
    }

    @Test fun bothDeletionModesKeepImagesAndPromoteChildrenOrRemoveSubtree() {
        for (category in listOf(true, false)) {
            val store = db.folders(category)
            val leaf = store.create("父/中/叶")
            val mid = store.nodes().first { it.name == "中" }.id
            val parent = store.nodes().first { it.name == "父" }.id
            val id = meme(if (category) "c" else "d")
            if (category) store.assign(listOf(id), leaf) else db.addToCollection(id, leaf)
            store.delete(mid, false)
            assertEquals(parent, store.nodes().first { it.id == leaf }.parentId)
            store.delete(parent, true)
            assertTrue(store.nodes().isEmpty())
            assertNotNull(db.getById(id))
            assertNull(db.getMemeDetails(id)!!.categoryId)
            assertTrue(db.getMemeDetails(id)!!.collectionIds.isEmpty())
        }
    }

    @Test fun assigningDeletedCategoryRollsBackAllDetailEdits() {
        val id = meme("e")
        val before = MemeDetailsDraft.from(db.getMemeDetails(id)!!)
        try {
            db.saveMemeDetails(id, before.copy(title = "不应保存", tags = setOf("新标签"), categoryId = 999999))
            fail("Deleted category accepted")
        } catch (_: IllegalArgumentException) { }
        assertEquals(before, MemeDetailsDraft.from(db.getMemeDetails(id)!!))
    }

    @Test fun renamingImportedCategoryPreservesPhoneMembershipOnReimport() {
        db.mergeMetadata(document(), "root", false, { _, _ -> true })
        val id = db.getByHash("a".repeat(64))!!.id
        val category = db.getMemeDetails(id)!!.categoryId!!
        val root = db.folders(true).nodes().first { it.name == "角色" }.id
        db.folders(true).rename(root, "手机角色")
        db.mergeMetadata(document(), "root", false, { _, _ -> true })
        assertEquals(category, db.getMemeDetails(id)!!.categoryId)
        assertEquals("手机角色 / 爱丽丝", FolderTree(db.folders(true).nodes()).labels()[category])
    }
}
