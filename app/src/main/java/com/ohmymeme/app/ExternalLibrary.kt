// Archive modifications, ZEntrosein, 2026-12-09. GPL-3.0.
package com.ohmymeme.app

import android.content.Context
import android.content.Intent
import android.net.Uri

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
        val parts = MetadataDocument.safePath(path)
        var file = StorFile.safRoot(context, Uri.parse(root)).readOnly()
        for (part in parts) {
            file = file.child(part)
            if (!file.exists) return null
        }
        return file.takeUnless { it.isDirectory }
    }

    fun find(context: Context, filename: String): StorFile? {
        val link = MemeDb.get(context).externalMedia(filename) ?: return null
        val configured = root(context) ?: return null
        if (link.first != configured) return null
        return try { resolve(context, link.first, link.second) } catch (_: Exception) { null }
    }
}
