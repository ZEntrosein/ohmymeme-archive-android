// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

/** Shared hierarchy for the single-category and multiple-group views. */
class FolderTree(val nodes: List<Node>) {
    data class Node(val id: Long, val name: String, val parentId: Long?, val order: Int = 0)
    data class Row(val node: Node, val depth: Int, val hasChildren: Boolean, val expanded: Boolean)
    private val byId = nodes.associateBy { it.id }
    private val children = nodes.groupBy { it.parentId?.takeIf { id -> id in byId } }

    fun ancestors(id: Long?): Set<Long> {
        val result = linkedSetOf<Long>()
        var next = id?.let { byId[it]?.parentId }
        while (next != null && next in byId && next != id && result.add(next)) next = byId[next]?.parentId
        return result
    }

    fun labels(): Map<Long, String> = nodes.associate { node ->
        node.id to (ancestors(node.id).toList().asReversed().mapNotNull { byId[it]?.name } + node.name).joinToString(" / ")
    }

    fun rows(expanded: Set<Long>): List<Row> {
        val result = mutableListOf<Row>()
        val seen = mutableSetOf<Long>()
        fun emit(node: Node, depth: Int) {
            if (!seen.add(node.id)) return
            val kids = children[node.id].orEmpty()
            result.add(Row(node, depth, kids.isNotEmpty(), node.id in expanded))
            if (node.id in expanded) kids.forEach { emit(it, depth + 1) }
        }
        children[null].orEmpty().forEach { emit(it, 0) }
        // Corrupt legacy cycles must not recurse indefinitely or hide unrelated roots.
        return result
    }

    fun counts(members: List<Pair<Long, Long>>): Map<Long, Int> {
        val sets = hashMapOf<Long, MutableSet<Long>>()
        for ((folder, meme) in members) for (id in ancestors(folder) + folder) {
            sets.getOrPut(id) { hashSetOf() }.add(meme)
        }
        return sets.mapValues { it.value.size }
    }
}
