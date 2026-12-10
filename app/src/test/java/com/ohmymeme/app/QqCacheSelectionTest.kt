// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import org.junit.Assert.*
import org.junit.Test

class QqCacheSelectionTest {
    private val a = QqCacheImporter.Entry("/cache/favorite/a.jpg", 10, "/cache/favorite", 100)
    private val b = QqCacheImporter.Entry("/cache/chatpic/b.gif", 20, "/cache/chatpic", 200)
    @Test fun defaultsToAllNewestFirstAndDeduplicatesPaths() {
        val selection = QqCacheSelection(listOf(a, b, a))
        assertEquals(listOf(b, a), selection.visible())
        assertEquals(2, selection.directories.size)
    }
    @Test fun filtersPreserveChoicesAndSelectAllOnlyAffectsVisibleResults() {
        val selection = QqCacheSelection(listOf(a, b))
        selection.toggle(a)
        selection.directory = "chatpic"
        selection.toggleVisible()
        assertEquals(setOf(a.path, b.path), selection.checked)
        selection.toggleVisible()
        assertEquals(listOf(a), selection.picked())
        selection.directory = null
        selection.query = "B.GIF"
        assertEquals(listOf(b), selection.visible())
        selection.query = "not-found"
        selection.toggleVisible()
        assertEquals(listOf(a), selection.picked())
    }
}
