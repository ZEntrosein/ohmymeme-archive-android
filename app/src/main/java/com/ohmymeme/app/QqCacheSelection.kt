// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

internal class QqCacheSelection(entries: List<QqCacheImporter.Entry>) {
    val entries = QqCacheImporter.newestFirst(entries.distinctBy { it.path })
    val directories = this.entries.map { QqCacheImporter.dirLabel(it) }.distinct()
    val checked = linkedSetOf<String>()
    var directory: String? = null
    var query = ""
    fun visible(): List<QqCacheImporter.Entry> = entries.filter {
        (directory == null || QqCacheImporter.dirLabel(it) == directory) &&
            (query.isBlank() || it.path.contains(query.trim(), ignoreCase = true))
    }
    fun toggle(entry: QqCacheImporter.Entry) {
        if (!checked.add(entry.path)) checked.remove(entry.path)
    }
    fun toggleVisible() {
        val paths = visible().map { it.path }
        if (paths.isNotEmpty() && paths.all { it in checked }) checked.removeAll(paths.toSet())
        else checked.addAll(paths)
    }
    fun picked() = entries.filter { it.path in checked }
}
