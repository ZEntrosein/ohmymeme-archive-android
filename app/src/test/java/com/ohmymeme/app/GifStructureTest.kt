// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import org.junit.Assert.*
import org.junit.Test

class GifStructureTest {
    private fun gif(frames: Int): ByteArray = GifEncoder.encodeAnimated(
        (0 until frames).map { n -> ByteArray(4 * 2 * 2) { if (it % 4 == 3) 255.toByte() else (n * 60 + 30).toByte() } },
        List(frames) { 120 }, 2, 2)

    @Test fun countsActualImageBlocksInsteadOfTreatingGif89aAsProofOfAnimation() {
        assertEquals(GifStructure.Info(1, true), GifStructure.inspect(gif(1)))
        assertEquals(GifStructure.Info(3, true), GifStructure.inspect(gif(3)))
    }
    @Test fun refusesTruncatedAndNonGifStreams() {
        val data = gif(2)
        assertFalse(GifStructure.inspect(data.copyOf(data.size - 1)).complete)
        assertFalse(GifStructure.inspect(data.copyOf(data.size / 2)).complete)
        assertEquals(GifStructure.Info(0, false), GifStructure.inspect("not a gif".toByteArray()))
    }
    @Test fun allowsTrailingPayloadOnlyAfterTheRealTrailer() {
        val data = gif(2)
        assertTrue(GifStructure.inspect(data).complete)
        assertFalse(GifStructure.inspect(data.copyOf(14)).complete)
        assertEquals(GifStructure.Info(2, true), GifStructure.inspect(data + "unrelated trailing data".toByteArray()))
    }
}
