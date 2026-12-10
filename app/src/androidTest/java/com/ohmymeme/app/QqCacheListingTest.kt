// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class QqCacheListingTest {
    @Test fun toyboxStatListsSizeTimestampAndQuotedNamesUsingOnlyOwnTestFiles() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "qq-listing's-fixture").apply { mkdirs() }
        val file = File(root, "image with space's.gif").apply { writeBytes(ByteArray(123)) }
        try {
            val process = ProcessBuilder("sh", "-c", QqCacheImporter.listCommand(root.absolutePath)).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            assertTrue(process.waitFor(10, TimeUnit.SECONDS))
            assertEquals(0, process.exitValue())
            val entries = QqCacheImporter.parseListOutput(output, root.absolutePath)
            assertEquals(1, entries.size)
            assertEquals(file.absolutePath, entries.single().path)
            assertEquals(123L, entries.single().size)
            assertEquals(file.lastModified() / 1000, entries.single().modifiedAt)
            assertTrue(entries.single().modifiedAt > 0)
        } finally { root.deleteRecursively() }
    }
}
