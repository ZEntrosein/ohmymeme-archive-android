// Archive modifications, ZEntrosein, 2026-12-09. GPL-3.0.
package com.ohmymeme.app

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import org.json.JSONObject

data class MetadataResult(var added: Int = 0, var matched: Int = 0, var missing: Int = 0,
    var conflicts: Int = 0, var hidden: Int = 0, var chats: Int = 0)

class MetadataMerger(private val db: SQLiteDatabase) {
    fun merge(document: MetadataDocument, root: String, overwrite: Boolean,
              available: (JSONObject, String) -> Boolean,
              progress: (Int, Int) -> Unit = { _, _ -> }): MetadataResult {
        val result = MetadataResult(chats = document.rows("chat_records").size)
        val hidden = document.hiddenMemeIds()
        val memes = document.rows("memes").sortedWith(
            compareBy<JSONObject> { it.getLong("sort_order") }.thenByDescending { it.getString("updated_at") }
                .thenBy { it.getLong("id") })
        // Network IO stays outside the write transaction; a provider failure cannot partially merge data.
        val paths = HashMap<Long, String>()
        memes.forEachIndexed { i, row ->
            if (row.getLong("id") !in hidden) {
                val path = document.mediaPath(row)
                if (available(row, path)) paths[row.getLong("id")] = path
            }
            progress(i + 1, memes.size * 2)
        }
        db.beginTransaction()
        try {
            fun insert(table: String, row: ContentValues): Long = db.insertOrThrow(table, null, row)
            fun queryId(sql: String, vararg params: String): Long? = db.rawQuery(sql, params).use {
                if (it.moveToFirst()) it.getLong(0) else null
            }
            val categoryStore = FolderStore(db, true)
            val categories = categoryStore.mergeTree(document)
            val groups = hashMapOf<Long, Long>()
            val pending = document.rows("collections").toMutableList()
            while (pending.isNotEmpty()) {
                val ready = pending.filter { it.nullableId("parent_id") == null || it.getLong("parent_id") in groups }
                check(ready.isNotEmpty())
                for (row in ready) {
                    val parent = row.nullableId("parent_id")?.let { groups.getValue(it) }
                    val name = row.getString("name")
                    val found = if (parent == null) queryId("SELECT id FROM collections WHERE name=? COLLATE NOCASE AND (parent_id IS NULL OR parent_id=0)", name)
                        else queryId("SELECT id FROM collections WHERE name=? COLLATE NOCASE AND parent_id=?", name, parent.toString())
                    groups[row.getLong("id")] = found ?: insert("collections", ContentValues().apply {
                        put("name", name); put("sort_order", row.getLong("sort_order"))
                        if (parent != null) put("parent_id", parent)
                    })
                }
                pending.removeAll(ready.toSet())
            }
            val tagNames = document.rows("tags").associate { it.getLong("id") to it.getString("name") }
            val mapped = hashMapOf<Long, Long>()
            var nextOrder = queryId("SELECT MAX(sort_order)+1 FROM memes") ?: 0L
            memes.forEachIndexed { index, row ->
                val sourceId = row.getLong("id")
                val filename = row.getString("filename")
                val hash = row.getString("file_hash")
                val match = if (hash.isEmpty()) null else queryId("SELECT id FROM memes WHERE file_hash=? LIMIT 1", hash)
                val collision = queryId("SELECT id FROM memes WHERE filename=? LIMIT 1", filename)
                val path = paths[sourceId]
                when {
                    sourceId in hidden -> result.hidden++
                    collision != null && collision != match -> result.conflicts++
                    match == null && path == null -> result.missing++
                    else -> {
                        val id: Long
                        if (match == null) {
                            id = insert("memes", ContentValues().apply {
                                for (key in listOf("filename", "file_hash", "original_name", "mime_type", "created_at", "updated_at",
                                    "manual_description", "manual_ocr_text", "ai_description", "ai_ocr_text")) put(key, row.getString(key))
                                for (key in listOf("width", "height", "file_size", "from_stego")) put(key, row.getLong(key))
                                put("sort_order", nextOrder++)
                                if (!row.isNull("stego_of_hash")) put("stego_of_hash", row.getString("stego_of_hash"))
                            })
                            result.added++
                        } else {
                            id = match
                            val values = ContentValues()
                            db.rawQuery("SELECT * FROM memes WHERE id=?", arrayOf(id.toString())).use { cur ->
                                check(cur.moveToFirst())
                                for (key in listOf("original_name", "manual_description", "manual_ocr_text", "ai_description", "ai_ocr_text")) {
                                    val current = cur.getString(cur.getColumnIndexOrThrow(key)).orEmpty()
                                    if (overwrite || current.isEmpty() || (key == "original_name" && current == filename.substringBeforeLast('.'))) {
                                        values.put(key, row.getString(key))
                                    }
                                }
                            }
                            if (values.size() > 0) db.update("memes", values, "id=?", arrayOf(id.toString()))
                            result.matched++
                            if (path == null) result.missing++
                        }
                        mapped[sourceId] = id
                        categoryStore.assignImported(id, row.nullableId("category_id")?.let { categories.getValue(it) })
                        if (path != null) db.insertWithOnConflict("archive_media", null, ContentValues().apply {
                            put("meme_id", id); put("root_uri", root); put("relative_path", path)
                            put("category_path", document.categoryPath(row.nullableId("category_id")).joinToString(" / "))
                        }, SQLiteDatabase.CONFLICT_REPLACE).also { check(it != -1L) }
                    }
                }
                progress(memes.size + index + 1, memes.size * 2)
            }
            for (row in document.rows("meme_tags")) {
                val owner = mapped[row.getLong("meme_id")] ?: continue
                val name = tagNames.getValue(row.getLong("tag_id"))
                val tag = queryId("SELECT id FROM tags WHERE name=? COLLATE NOCASE", name)
                    ?: insert("tags", ContentValues().apply { put("name", name) })
                db.execSQL("INSERT OR IGNORE INTO meme_tags (meme_id,tag_id) VALUES (?,?)", arrayOf(owner, tag))
            }
            for (row in document.rows("meme_collections").sortedWith(compareBy<JSONObject> { it.getLong("sort_order") }.thenBy { it.getLong("meme_id") })) {
                val owner = mapped[row.getLong("meme_id")] ?: continue
                val group = groups.getValue(row.getLong("collection_id"))
                if (queryId("SELECT meme_id FROM meme_collections WHERE meme_id=? AND collection_id=?", owner.toString(), group.toString()) != null) continue
                val order = queryId("SELECT MAX(sort_order)+1 FROM meme_collections WHERE collection_id=?", group.toString()) ?: 0L
                insert("meme_collections", ContentValues().apply { put("meme_id", owner); put("collection_id", group); put("sort_order", order) })
            }
            for (row in document.rows("favorites")) {
                val owner = mapped[row.getLong("meme_id")] ?: continue
                db.execSQL("INSERT OR IGNORE INTO favorites (meme_id,added_at) VALUES (?,?)", arrayOf(owner, row.getString("added_at")))
            }
            // Keep the complete, validated source, including currently unsupported chat/category/tag attributes.
            // Deduplicate identical snapshots; retain earlier unsupported data when later snapshots omit it.
            val payload = document.payload.toString()
            val digest = java.security.MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            db.execSQL("INSERT OR IGNORE INTO archive_metadata (root_uri,digest,payload) VALUES (?,?,?)", arrayOf(root, digest, payload))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        return result
    }
}
