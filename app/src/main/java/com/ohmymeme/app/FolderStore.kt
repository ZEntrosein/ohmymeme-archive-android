// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase

class FolderStore(private val db: SQLiteDatabase, val categories: Boolean) {
    private val table get() = if (categories) "categories" else "collections"
    fun nodes(): List<FolderTree.Node> = db.rawQuery("SELECT id,name,parent_id,sort_order FROM $table", null).use { cur ->
        buildList { while (cur.moveToNext()) add(FolderTree.Node(cur.getLong(0), cur.getString(1),
            if (cur.isNull(2) || cur.getLong(2) == 0L) null else cur.getLong(2), cur.getInt(3))) }
    }.sortedWith(NameSorter.comparator({ it.order }, { it.name }))

    fun counts(): Map<Long, Int> {
        val sql = if (categories) "SELECT category_id,id FROM memes WHERE category_id IS NOT NULL AND (stego_of_hash IS NULL OR stego_of_hash='')"
            else "SELECT mc.collection_id,m.id FROM meme_collections mc JOIN memes m ON m.id=mc.meme_id WHERE m.stego_of_hash IS NULL OR m.stego_of_hash=''"
        val members = db.rawQuery(sql, null).use { cur -> buildList { while (cur.moveToNext()) add(cur.getLong(0) to cur.getLong(1)) } }
        return FolderTree(nodes()).counts(members)
    }

    fun exists(id: Long): Boolean = db.rawQuery("SELECT 1 FROM $table WHERE id=?", arrayOf(id.toString())).use { it.moveToFirst() }

    fun create(path: String, parentId: Long? = null): Long {
        val parts = path.split('/').map { it.trim() }
        require(parts.isNotEmpty() && parts.all { validName(it) }) { "名称不能为空，也不能包含路径保留字符" }
        require(parentId == null || exists(parentId)) { "父级已被删除" }
        var depth = 0
        var cursor = parentId
        val seen = hashSetOf<Long>()
        while (cursor != null && seen.add(cursor)) {
            depth++
            cursor = db.rawQuery("SELECT parent_id FROM $table WHERE id=?", arrayOf(cursor.toString()))
                .use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0).takeIf { n -> n != 0L } else null }
        }
        require(parts.size + depth <= 100) { "层级最多为 100 级" }
        db.beginTransaction()
        try {
            var parent = parentId
            for (name in parts) {
                val found = sibling(name, parent)
                parent = found ?: db.insertOrThrow(table, null, ContentValues().apply {
                    put("name", name)
                    if (parent == null) putNull("parent_id") else put("parent_id", parent)
                    put("sort_order", db.rawQuery("SELECT sort_order FROM $table ORDER BY sort_order DESC LIMIT 1", null)
                        .use { if (it.moveToFirst()) it.getInt(0) + 1 else 0 })
                })
            }
            db.setTransactionSuccessful()
            return checkNotNull(parent)
        } finally { db.endTransaction() }
    }

    private fun validName(name: String) = name.isNotBlank() && name.length <= 200 && name !in listOf(".", "..") &&
        name.none { it < ' ' || it in "/\\:*?\"<>|" }

    private fun sibling(name: String, parent: Long?): Long? = db.rawQuery(
        "SELECT id FROM $table WHERE name=? COLLATE NOCASE AND COALESCE(parent_id,0)=CAST(? AS INTEGER)",
        arrayOf(name, (parent ?: 0L).toString())).use { if (it.moveToFirst()) it.getLong(0) else null }

    fun rename(id: Long, name: String) {
        val clean = name.trim()
        require(validName(clean)) { "请输入一个有效名称（重命名不使用 /）" }
        val node = nodes().firstOrNull { it.id == id } ?: error("该项目已被删除")
        require(sibling(clean, node.parentId).let { it == null || it == id }) { "同级已有这个名称" }
        db.beginTransaction()
        try {
            if (categories) db.execSQL("INSERT OR IGNORE INTO archive_category_edits(meme_id) SELECT id FROM memes WHERE category_id IN " +
                "(WITH RECURSIVE tree(id) AS (SELECT CAST(? AS INTEGER) UNION SELECT c.id FROM categories c JOIN tree t ON c.parent_id=t.id) SELECT id FROM tree)", arrayOf(id))
            db.execSQL("UPDATE $table SET name=? WHERE id=?", arrayOf(clean, id))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun category(memeId: Long): Long? = db.rawQuery("SELECT category_id FROM memes WHERE id=?", arrayOf(memeId.toString()))
        .use { if (it.moveToFirst() && !it.isNull(0) && it.getLong(0) != 0L) it.getLong(0) else null }

    fun assign(ids: List<Long>, categoryId: Long?) {
        require(categories)
        require(categoryId == null || exists(categoryId)) { "类别已被删除，请重新选择" }
        db.beginTransaction()
        try {
            for (id in ids) {
                check(db.rawQuery("SELECT 1 FROM memes WHERE id=?", arrayOf(id.toString())).use { it.moveToFirst() }) { "表情包已被删除" }
                db.execSQL("UPDATE memes SET category_id=? WHERE id=?", arrayOf(categoryId, id))
                db.execSQL("INSERT OR IGNORE INTO archive_category_edits(meme_id) VALUES (?)", arrayOf(id))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun delete(id: Long, cascade: Boolean) {
        val all = nodes()
        val node = all.firstOrNull { it.id == id } ?: error("项目已被删除")
        val tree = FolderTree(all)
        val removed = if (cascade) all.filter { it.id == id || id in tree.ancestors(it.id) }.map { it.id } else listOf(id)
        db.beginTransaction()
        try {
            if (!cascade) for (child in all.filter { it.parentId == id }) {
                require(sibling(child.name, node.parentId).let { it == null || it == id }) { "父级存在同名项目，请先重命名子级或删除整棵子树" }
                db.execSQL("UPDATE $table SET parent_id=? WHERE id=?", arrayOf(node.parentId, child.id))
            }
            for (target in removed.sortedByDescending { tree.ancestors(it).size }) {
                if (categories) {
                    val ids = db.rawQuery("SELECT id FROM memes WHERE category_id=?", arrayOf(target.toString()))
                        .use { cur -> buildList { while (cur.moveToNext()) add(cur.getLong(0)) } }
                    assign(ids, node.parentId)
                } else db.delete("meme_collections", "collection_id=?", arrayOf(target.toString()))
                db.delete(table, "id=?", arrayOf(target.toString()))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun mergeTree(document: MetadataDocument): Map<Long, Long> {
        require(categories)
        val result = hashMapOf<Long, Long>()
        val pending = document.rows("categories").sortedBy { it.getLong("sort_order") }.toMutableList()
        while (pending.isNotEmpty()) {
            val ready = pending.filter { it.nullableId("parent_id") == null || it.getLong("parent_id") in result }
            check(ready.isNotEmpty()) { "类别层级无效" }
            for (row in ready) result[row.getLong("id")] = create(row.getString("name"), row.nullableId("parent_id")?.let { result.getValue(it) })
            pending.removeAll(ready.toSet())
        }
        return result
    }

    fun assignImported(memeId: Long, categoryId: Long?) {
        val edited = db.rawQuery("SELECT 1 FROM archive_category_edits WHERE meme_id=?", arrayOf(memeId.toString())).use { it.moveToFirst() }
        if (!edited) db.execSQL("UPDATE memes SET category_id=? WHERE id=?", arrayOf(categoryId, memeId))
    }

    fun restoreSnapshots() {
        if (db.rawQuery("SELECT 1 FROM archive_schema WHERE name='categories'", null).use { it.moveToFirst() }) return
        db.beginTransaction()
        try {
            // Full metadata snapshots can exceed CursorWindow's per-row capacity.
            db.compileStatement("SELECT payload FROM archive_metadata WHERE rowid=?").use { snapshot ->
                db.rawQuery("SELECT rowid FROM archive_metadata ORDER BY rowid", null).use { cur ->
                    while (cur.moveToNext()) {
                        snapshot.bindLong(1, cur.getLong(0))
                        val document = MetadataDocument.parse(snapshot.simpleQueryForString())
                        val mapped = mergeTree(document)
                        for (row in document.rows("memes")) {
                            val hash = row.getString("file_hash")
                            if (hash.isEmpty()) continue
                            val id = db.rawQuery("SELECT id FROM memes WHERE file_hash=? LIMIT 1", arrayOf(hash))
                                .use { if (it.moveToFirst()) it.getLong(0) else null } ?: continue
                            assignImported(id, row.nullableId("category_id")?.let { mapped.getValue(it) })
                        }
                    }
                }
            }
            db.execSQL("INSERT INTO archive_schema(name) VALUES ('categories')")
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
}
