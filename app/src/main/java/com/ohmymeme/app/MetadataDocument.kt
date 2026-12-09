// Archive modifications, ZEntrosein, 2026-12-09. GPL-3.0.
package com.ohmymeme.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream

class MetadataDocument private constructor(val payload: JSONObject) {
    val data: JSONObject = payload.getJSONObject("data")
    fun rows(table: String): List<JSONObject> = data.getJSONArray(table).let { a ->
        List(a.length()) { a.getJSONObject(it) }
    }

    private val categories by lazy { rows("categories").associateBy { it.getLong("id") } }
    fun categoryPath(id: Long?): List<String> = path(categories, id)

    fun mediaPath(row: JSONObject): String =
        (categoryPath(row.nullableId("category_id")) + row.getString("filename")).joinToString("/")

    fun hiddenMemeIds(): Set<Long> {
        val groups = rows("collections").associateBy { it.getLong("id") }
        fun hidden(id: Long): Boolean {
            var row = groups[id]
            while (row != null) {
                if (row.getInt("is_hidden") == 1) return true
                row = row.nullableId("parent_id")?.let { groups[it] }
            }
            return false
        }
        return rows("meme_collections").filter { hidden(it.getLong("collection_id")) }
            .mapTo(HashSet()) { it.getLong("meme_id") }
    }

    companion object {
        const val MAX_BYTES = 32 * 1024 * 1024
        private val fields = mapOf(
            "memes" to "id filename file_hash source_file_hash compressed_only original_name width height file_size mime_type sort_order stego_of_hash from_stego perceptual_hash ai_description ai_ocr_text manual_description manual_ocr_text category_id created_at updated_at",
            "categories" to "id name parent_id sort_order",
            "collections" to "id name parent_id sort_order is_hidden",
            "tags" to "id name category",
            "meme_tags" to "meme_id tag_id",
            "meme_collections" to "meme_id collection_id sort_order",
            "favorites" to "meme_id added_at",
            "chat_records" to "id account_id source_message_id source_message_seq message_type peer_id category_id title name media_folder node_count record_count package_json created_at updated_at",
            "chat_tags" to "chat_id tag_id",
            "chat_collections" to "chat_id collection_id sort_order"
        ).mapValues { it.value.split(' ').toSet() }
        private val numbers = "id parent_id category_id meme_id chat_id tag_id collection_id compressed_only width height file_size sort_order from_stego is_hidden node_count record_count".split(' ').toSet()
        private val nullable = setOf("parent_id", "category_id", "stego_of_hash", "perceptual_hash")
        private val hash = Regex("[0-9a-f]{64}")

        fun read(input: InputStream): MetadataDocument {
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(65536)
            while (true) {
                val size = input.read(buffer)
                if (size < 0) break
                require(out.size().toLong() + size <= MAX_BYTES) { "手机端元数据文件上限为 32 MiB" }
                out.write(buffer, 0, size)
            }
            val bytes = out.toByteArray()
            return parse(bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF"))
        }

        fun safePath(value: String): List<String> {
            val parts = value.split('/')
            require(parts.size in 1..101 && parts.all { p ->
                p.isNotBlank() && p != "." && p != ".." && p.none { it < ' ' || it in "\\:" }
            }) { "元数据包含不安全的相对路径" }
            return parts
        }

        fun parse(text: String): MetadataDocument {
            val payload = JSONObject(text)
            require(payload.optString("format") == "ohmymeme-metadata" && payload.opt("version") in listOf(1, 2)) {
                "请选择电脑版“导出元数据”生成的 JSON 文件，不是数据库或完整备份"
            }
            val document = MetadataDocument(payload)
            require(document.data.keys().asSequence().toSet() == fields.keys) { "元数据表不完整或版本不兼容" }
            var count = 0
            val ids = mutableMapOf<String, Set<Long>>()
            for ((table, columns) in fields) {
                val a = document.data.getJSONArray(table)
                count += a.length()
                require(count <= 100000) { "元数据超过手机端 10 万行限制" }
                val identities = HashSet<Long>()
                for (i in 0 until a.length()) {
                    val row = a.getJSONObject(i)
                    if (table == "memes" && payload.getInt("version") == 1 && !row.has("updated_at")) {
                        row.put("updated_at", row.getString("created_at"))
                    }
                    require(row.keys().asSequence().toSet() == columns) { "元数据字段不完整：$table" }
                    for (key in columns) {
                        if (row.isNull(key) && key in nullable) continue
                        val value = row.get(key)
                        if (key in numbers) {
                            require((value is Int || value is Long) && (value as Number).toLong() >= 0) { "数字字段无效：$key" }
                            if (key == "id" || key.endsWith("_id")) require(row.getLong(key) > 0)
                        } else require(value is String) { "文字字段无效：$key" }
                    }
                    if (row.has("id")) require(identities.add(row.getLong("id"))) { "元数据含重复 ID" }
                    if (table in setOf("categories", "collections", "tags")) require(row.getString("name").isNotBlank())
                    if (table == "categories") require(safePath(row.getString("name")).size == 1)
                    if (table == "collections") require(row.getInt("is_hidden") in 0..1 &&
                        (row.getInt("is_hidden") == 0 || row.isNull("parent_id")))
                    if (table == "memes") {
                        require(safePath(row.getString("filename")).size == 1)
                        for (key in listOf("file_hash", "source_file_hash")) {
                            require(row.getString(key).isEmpty() || hash.matches(row.getString(key))) { "图片哈希无效" }
                        }
                    }
                    if (table == "chat_records") {
                        require(safePath(row.getString("media_folder")).size == 1)
                        val pack = JSONObject(row.getString("package_json"))
                        require(pack.opt("source") is JSONObject)
                        validatePackage(pack, 0)
                    }
                }
                ids[table] = identities
            }
            fun references(table: String, key: String, target: String) {
                document.rows(table).forEach { row ->
                    row.nullableId(key)?.let { require(it in ids.getValue(target)) { "元数据关联不存在：$table.$key" } }
                }
            }
            for (table in listOf("categories", "collections")) {
                references(table, "parent_id", table)
                val rows = document.rows(table)
                val index = rows.associateBy { it.getLong("id") }
                rows.forEach { path(index, it.getLong("id")) }
            }
            references("memes", "category_id", "categories")
            references("chat_records", "category_id", "categories")
            for ((table, owner, target) in listOf(
                Triple("meme_tags", "meme_id", "memes"), Triple("meme_collections", "meme_id", "memes"),
                Triple("favorites", "meme_id", "memes"), Triple("chat_tags", "chat_id", "chat_records"),
                Triple("chat_collections", "chat_id", "chat_records")
            )) {
                references(table, owner, target)
                if (table.endsWith("tags")) references(table, "tag_id", "tags")
                if (table.endsWith("collections")) references(table, "collection_id", "collections")
            }
            return document
        }

        private fun validatePackage(value: Any, depth: Int) {
            require(depth <= 100) { "聊天记录嵌套过深" }
            when (value) {
                is JSONObject -> for (key in value.keys()) {
                    val item = value.get(key)
                    if (key == "local_path" && item != JSONObject.NULL && item != "") {
                        require(item is String)
                        val parts = safePath(item)
                        require(parts.size >= 3 && parts[0] == "chat-record-media")
                    }
                    validatePackage(item, depth + 1)
                }
                is JSONArray -> for (i in 0 until value.length()) validatePackage(value.get(i), depth + 1)
            }
        }

        private fun path(index: Map<Long, JSONObject>, id: Long?): List<String> {
            val names = mutableListOf<String>()
            val seen = HashSet<Long>()
            var current = id
            while (current != null) {
                require(seen.add(current) && seen.size <= 100) { "类别/分组存在循环或层级过深" }
                val row = requireNotNull(index[current]) { "父级不存在" }
                names.add(row.getString("name"))
                current = row.nullableId("parent_id")
            }
            return names.asReversed()
        }
    }
}

fun JSONObject.nullableId(key: String): Long? = if (isNull(key)) null else getLong(key)
