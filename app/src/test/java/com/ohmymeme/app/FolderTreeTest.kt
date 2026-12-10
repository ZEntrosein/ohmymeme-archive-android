// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import org.junit.Assert.*
import org.junit.Test

class FolderTreeTest {
    private val tree = FolderTree(listOf(FolderTree.Node(1, "根", null), FolderTree.Node(2, "子", 1),
        FolderTree.Node(3, "孙", 2), FolderTree.Node(4, "空分组", null)))

    @Test fun emptyFoldersAreVisibleAndEveryLevelCanExpandOrCollapse() {
        assertEquals(listOf(1L, 4L), tree.rows(emptySet()).map { it.node.id })
        assertEquals(listOf(0, 1, 2, 0), tree.rows(setOf(1, 2)).map { it.depth })
        assertEquals(listOf(1L, 2L, 4L), tree.rows(setOf(1)).map { it.node.id })
        assertEquals("根 / 子 / 孙", tree.labels()[3])
    }
    @Test fun parentCountsDeduplicateMembersAssignedToSeveralDescendants() {
        val counts = tree.counts(listOf(1L to 9L, 2L to 9L, 3L to 10L))
        assertEquals(2, counts[1]); assertEquals(2, counts[2]); assertEquals(1, counts[3])
    }
    @Test fun legacyOrphansRemainVisibleAndCyclesCannotRecurseForever() {
        val bad = FolderTree(listOf(FolderTree.Node(1, "孤立", 99), FolderTree.Node(2, "A", 3), FolderTree.Node(3, "B", 2)))
        assertEquals(1L, bad.rows(setOf(1, 2, 3)).single().node.id)
        assertEquals(setOf(3L), bad.ancestors(2))
    }
}
