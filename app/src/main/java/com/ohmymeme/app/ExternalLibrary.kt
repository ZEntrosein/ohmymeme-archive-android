// Archive modifications, ZEntrosein, 2026-12-09 / 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document

object ExternalLibrary {
    private const val PREFS = "archive_external_library"
    private const val ROOT = "media_root"

    fun root(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(ROOT, null)

    fun connect(context: Context, uri: Uri) {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val folder = StorFile.safRoot(context, uri)
        require(folder.exists && folder.isDirectory) { "无法读取所选目录，请检查 CD2 的目录授权" }
        StoragePaths.useLocalMediaStorage(context)
        check(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(ROOT, uri.toString()).commit())
        Thumbnailer.clearCaches()
        ThumbLoader.clear()
    }

    fun disconnect(context: Context) {
        check(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(ROOT).commit())
        Thumbnailer.clearCaches()
        ThumbLoader.clear()
    }

    fun resolve(context: Context, root: String, path: String): StorFile? {
        return Resolver(context, root).resolve(path)
    }

    /** One import owns this index. Successful directory listings (including missing children) are reused. */
    class Resolver(context: Context, root: String) {
        private val context = context.applicationContext
        private val tree = Uri.parse(root)
        private val rootId = DocumentsContract.getTreeDocumentId(tree)
        private data class Entry(val id: String, val directory: Boolean)
        private val directories = HashMap<String, Map<String, Entry>>()
        val directoryCount: Int get() = directories.size

        fun resolve(path: String): StorFile? {
            val parts = MetadataDocument.safePath(path)
            var entry = Entry(rootId, true)
            for (part in parts) {
                if (!entry.directory) return null
                entry = children(entry.id)[part] ?: return null
            }
            if (entry.directory) return null
            val uri = DocumentsContract.buildDocumentUriUsingTree(tree, entry.id)
            return StorFile.safDocument(context, uri).readOnly()
        }

        private fun children(id: String): Map<String, Entry> = directories.getOrPut(id) {
            val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)
            val projection = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
            val cursor = context.contentResolver.query(uri, projection, null, null, null)
                ?: error("无法读取媒体目录，请检查 CD2 连接和目录授权")
            cursor.use {
                check(!it.extras.getBoolean(DocumentsContract.EXTRA_LOADING, false)) {
                    "媒体目录仍在加载，请等待 CD2 目录加载完成后重试；本次未合并元数据"
                }
                val idColumn = it.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID)
                val nameColumn = it.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)
                val typeColumn = it.getColumnIndexOrThrow(Document.COLUMN_MIME_TYPE)
                val entries = HashMap<String, Entry>()
                while (it.moveToNext()) {
                    val name = it.getString(nameColumn) ?: continue
                    val child = Entry(checkNotNull(it.getString(idColumn)), it.getString(typeColumn) == Document.MIME_TYPE_DIR)
                    val previous = entries.put(name, child)
                    check(previous == null || previous == child) { "媒体目录存在重名项目，无法安全匹配：$name" }
                }
                entries
            }
        }
    }

    fun find(context: Context, filename: String): StorFile? {
        val link = MemeDb.get(context).externalMedia(filename) ?: return null
        val configured = root(context) ?: return null
        if (link.first != configured) return null
        return try { resolve(context, link.first, link.second) } catch (_: Exception) { null }
    }
}
