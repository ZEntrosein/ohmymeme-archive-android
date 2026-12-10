// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

/** Inspect GIF blocks without allocating decoded frames. This does not prove source-file identity. */
object GifStructure {
    data class Info(val frames: Int, val complete: Boolean)
    fun inspect(bytes: ByteArray): Info {
        fun at(index: Int) = bytes[index].toInt() and 255
        if (bytes.size < 13 || String(bytes, 0, 6, Charsets.US_ASCII) !in listOf("GIF87a", "GIF89a")) return Info(0, false)
        var position = 13
        if (at(10) and 128 != 0) position += 3 * (1 shl ((at(10) and 7) + 1))
        var frames = 0
        fun skipBlocks(): Boolean {
            while (position < bytes.size) {
                val size = at(position++)
                if (size == 0) return true
                if (position + size > bytes.size) return false
                position += size
            }
            return false
        }
        while (position < bytes.size) {
            when (at(position++)) {
                0x21 -> {
                    if (position >= bytes.size) return Info(frames, false)
                    position++
                    if (!skipBlocks()) return Info(frames, false)
                }
                0x2c -> {
                    if (position + 9 > bytes.size) return Info(frames, false)
                    val packed = at(position + 8)
                    position += 9
                    if (packed and 128 != 0) position += 3 * (1 shl ((packed and 7) + 1))
                    if (position >= bytes.size) return Info(frames, false)
                    position++ // LZW minimum code size; the platform decoder validates the pixel data.
                    if (!skipBlocks()) return Info(frames, false)
                    frames++
                }
                0x3b -> return Info(frames, frames > 0)
                else -> return Info(frames, false)
            }
        }
        return Info(frames, false)
    }
}
