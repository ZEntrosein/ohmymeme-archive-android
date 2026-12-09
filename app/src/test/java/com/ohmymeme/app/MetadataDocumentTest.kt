// Archive modifications, ZEntrosein, 2026-12-09. GPL-3.0.
package com.ohmymeme.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MetadataDocumentTest {
    private fun fixture() = javaClass.classLoader!!.getResourceAsStream("archive_metadata_v2.json")!!
        .use { it.readBytes().toString(Charsets.UTF_8) }
    private fun document(change: (JSONObject) -> Unit = {}): MetadataDocument {
        val json = JSONObject(fixture()); change(json)
        return MetadataDocument.parse(json.toString())
    }
    private fun rejects(change: (JSONObject) -> Unit) {
        try { document(change); fail("Invalid metadata must fail") } catch (_: IllegalArgumentException) { }
    }

    @Test fun readsActualDesktopSchemaAndNestedCategoryPaths() {
        val d = fixture().byteInputStream().use { MetadataDocument.read(it) }
        assertEquals("角色/爱丽丝/a.png", d.mediaPath(d.rows("memes")[0]))
        assertEquals("角色", d.rows("tags")[0].getString("category"))
        assertEquals(1, d.rows("chat_records").size)
        assertTrue(d.hiddenMemeIds().isEmpty())
    }
    @Test fun acceptsVersionOneMissingUpdateTimeAndBom() {
        val json = JSONObject(fixture()).put("version", 1)
        json.getJSONObject("data").getJSONArray("memes").getJSONObject(0).remove("updated_at")
        val d = ("\uFEFF" + json).byteInputStream().use { MetadataDocument.read(it) }
        assertEquals(d.rows("memes")[0].getString("created_at"), d.rows("memes")[0].getString("updated_at"))
    }
    @Test fun rejectsTraversalAbsolutePathsAndCycles() {
        for (path in listOf("../a.png", "/a.png", "C:/a.png", "a\\b.png", "a//b", "a/./b")) {
            try { MetadataDocument.safePath(path); fail(path) } catch (_: IllegalArgumentException) { }
        }
        rejects { it.getJSONObject("data").getJSONArray("categories").getJSONObject(0).put("parent_id", 2) }
        rejects { it.getJSONObject("data").getJSONArray("memes").getJSONObject(0).put("filename", "../a.png") }
        rejects { it.getJSONObject("data").getJSONArray("meme_tags").getJSONObject(0).put("tag_id", 1000) }
    }
    @Test fun rejectsUnsafeChatPathsAndInvalidHash() {
        rejects {
            val row = it.getJSONObject("data").getJSONArray("chat_records").getJSONObject(0)
            row.put("package_json", """{"source":{},"local_path":"chat-record-media/x/../secret"}""")
        }
        rejects { it.getJSONObject("data").getJSONArray("memes").getJSONObject(0).put("file_hash", "not-a-hash") }
        rejects { it.getJSONObject("data").getJSONArray("memes").getJSONObject(0).put("width", 1.5) }
    }
    @Test fun hiddenAncestorHidesChildGroupMembers() {
        val d = document { it.getJSONObject("data").getJSONArray("collections").getJSONObject(0).put("is_hidden", 1) }
        assertEquals(setOf(10L, 20L), d.hiddenMemeIds())
    }
}
