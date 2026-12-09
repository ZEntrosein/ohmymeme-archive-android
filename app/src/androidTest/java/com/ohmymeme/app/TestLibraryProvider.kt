// Archive test fixture, ZEntrosein, 2026-12-09. GPL-3.0. Never included in the app APK.
package com.ohmymeme.app

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.File

class TestLibraryProvider : ContentProvider() {
    companion object { const val AUTHORITY = "com.zentrosein.ohmymeme.archive.test.library" }
    private val root get() = File(context!!.cacheDir, "saf-library")
    override fun onCreate() = true
    private var reads = 0
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        check(root.canonicalPath.startsWith(context!!.cacheDir.canonicalPath + File.separator))
        when (method) {
            "setup" -> {
                check(!root.exists())
                File(root, "角色/爱丽丝/a.png").apply { parentFile!!.mkdirs(); writeText("selected image") }
                File(root, "其他/a.png").apply { parentFile!!.mkdirs(); writeText("unrelated image") }
                reads = 0
            }
            "cleanup" -> root.deleteRecursively()
            "stats" -> Unit
            else -> error("Unsupported test operation")
        }
        return Bundle().apply {
            putInt("reads", reads)
            putBoolean("selected_exists", File(root, "角色/爱丽丝/a.png").exists())
            putString("unrelated", File(root, "其他/a.png").takeIf { it.exists() }?.readText())
            putBoolean("unexpected_writes", listOf(".nomedia", ".ohmymeme_probe", "memes.db").any { File(root, it).exists() })
        }
    }
    private fun file(id: String): File {
        require(id == "root" || id.startsWith("root/"))
        val file = if (id == "root") root else File(root, id.removePrefix("root/"))
        require(file.canonicalPath == root.canonicalPath || file.canonicalPath.startsWith(root.canonicalPath + File.separator))
        return file
    }
    private fun cursor(projection: Array<out String>?) = MatrixCursor(projection ?: arrayOf(
        Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
        Document.COLUMN_SIZE, Document.COLUMN_FLAGS, Document.COLUMN_LAST_MODIFIED
    ))
    private fun add(cursor: MatrixCursor, file: File, id: String) {
        if (!file.exists()) return
        cursor.newRow().apply {
            for (column in cursor.columnNames) add(column, when (column) {
                Document.COLUMN_DOCUMENT_ID -> id
                Document.COLUMN_DISPLAY_NAME -> file.name
                Document.COLUMN_MIME_TYPE -> if (file.isDirectory) Document.MIME_TYPE_DIR else "image/png"
                Document.COLUMN_SIZE -> file.length()
                Document.COLUMN_FLAGS -> 0
                Document.COLUMN_LAST_MODIFIED -> file.lastModified()
                else -> null
            })
        }
    }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val id = DocumentsContract.getDocumentId(uri)
        return cursor(projection).also { cursor ->
            if (uri.lastPathSegment == "children") {
                file(id).listFiles().orEmpty().forEach { add(cursor, it, "$id/${it.name}") }
            } else add(cursor, file(id), id)
        }
    }
    override fun getType(uri: Uri): String =
        if (file(DocumentsContract.getDocumentId(uri)).isDirectory) Document.MIME_TYPE_DIR else "image/png"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        require(mode == "r") { "Fixture is read-only" }
        reads++
        return ParcelFileDescriptor.open(file(DocumentsContract.getDocumentId(uri)), ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri = error("Read-only fixture")
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = error("Read-only fixture")
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = error("Read-only fixture")
}
