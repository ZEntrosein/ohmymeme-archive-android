// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import android.content.Intent
import android.content.ClipData
import android.net.Uri

/** Receive local image documents from both system sharing and "open with" choosers. */
object IncomingImages {
    @Suppress("DEPRECATION")
    fun uris(intent: Intent): List<Uri> {
        if (intent.action !in setOf(Intent.ACTION_VIEW, Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE)) return emptyList()
        val candidates = ArrayList<Uri>()
        when (intent.action) {
            Intent.ACTION_VIEW -> intent.data?.let { candidates.add(it) }
            Intent.ACTION_SEND -> intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { candidates.add(it) }
            Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.let { candidates.addAll(it) }
        }
        if (candidates.isEmpty()) {
            candidates.addAll(uris(intent.clipData))
        }
        return candidates.filter { it.scheme == "content" || it.scheme == "file" }.distinct()
    }

    fun uris(clip: ClipData?): List<Uri> = if (clip == null) emptyList() else
        (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
            .filter { it.scheme == "content" || it.scheme == "file" }.distinct()
}
