// Archive modifications, ZEntrosein, 2026-12-09. Licensed under GPL-3.0.
package com.ohmymeme.app

data class MemeDetails(
    val meme: Meme,
    val manualDescription: String,
    val manualOcrText: String,
    val aiDescription: String,
    val aiOcrText: String,
    val tags: List<String>,
    val collectionIds: Set<Long>,
    val categoryId: Long? = null
)

data class MemeDetailsDraft(
    val title: String,
    val description: String,
    val imageText: String,
    val tags: Set<String>,
    val collectionIds: Set<Long>,
    val categoryId: Long? = null
) {
    companion object {
        fun from(details: MemeDetails) = MemeDetailsDraft(
            details.meme.originalName.ifBlank { details.meme.filename.substringBeforeLast('.') },
            details.manualDescription,
            details.manualOcrText,
            details.tags.toSet(),
            details.collectionIds,
            details.categoryId
        )
    }
}
