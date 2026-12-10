// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import org.junit.Assert.*
import org.junit.Test

class ShizukuReadLimitTest {
    @Test fun readsExactLimitWithoutChangingBytes() {
        val bytes = ByteArray(65537) { (it % 255).toByte() }
        assertArrayEquals(bytes, ShizukuBridge.readBounded(bytes.inputStream(), bytes.size))
    }
    @Test fun rejectsGrowingOrIncorrectlyReportedSourceWithoutReadingItAll() {
        val source = ByteArray(200000).inputStream()
        assertNull(ShizukuBridge.readBounded(source, 10))
        assertTrue(source.available() > 0)
        assertArrayEquals(byteArrayOf(), ShizukuBridge.readBounded(byteArrayOf().inputStream(), 0))
    }
}
