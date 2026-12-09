// Archive test fixture, ZEntrosein, 2026-12-09. GPL-3.0. Never included in the app APK.
package com.ohmymeme.app

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import java.io.File

class TestLibraryProvider : DocumentsProvider() {
    companion object { const val AUTHORITY = "com.zentrosein.ohmymeme.archive.test.library" }
    private val root get() = File(context!!.cacheDir, "saf-library")
    override fun onCreate() = true
    private fun file(id: String): File {
        require(id == "root" || id.startsWith("root/"))
        val file = if (id == "root") root else File(root, id.removePrefix("root/"))
        require(file.canonicalPath == root.canonicalPath || file.canonicalPath.startsWith(root.canonicalPath + File.separator))
        return file
    }
    override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(projection ?: arrayOf(
        Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_FLAGS
    )).apply {
        newRow().apply {
            for (column in columnNames) add(column, when (column) {
                Root.COLUMN_ROOT_ID -> "fixture"
                Root.COLUMN_DOCUMENT_ID -> "root"
                Root.COLUMN_TITLE -> "Read-only test library"
                Root.COLUMN_FLAGS -> Root.FLAG_SUPPORTS_IS_CHILD
                else -> null
            })
        }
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
    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor =
        cursor(projection).also { add(it, file(documentId), documentId) }
    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor =
        cursor(projection).also { cursor ->
            file(parentDocumentId).listFiles().orEmpty().forEach { add(cursor, it, "$parentDocumentId/${it.name}") }
        }
    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean =
        file(documentId).canonicalPath.startsWith(file(parentDocumentId).canonicalPath + File.separator)
    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        require(mode == "r") { "Fixture is read-only" }
        File(root, "read-count").apply { writeText(((takeIf { exists() }?.readText()?.toInt() ?: 0) + 1).toString()) }
        return ParcelFileDescriptor.open(file(documentId), ParcelFileDescriptor.MODE_READ_ONLY)
    }
}
