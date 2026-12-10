// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import org.junit.Assert.*
import org.junit.Test

class CrashReportsTest {
    @Test fun keepsExceptionCausesAndFramesButRedactsUris() {
        val report = CrashReports.format(IllegalStateException("content://private/item", IllegalArgumentException("https://example.invalid/private")), "test", 30, "main")
        assertTrue(report.contains("Android API 30"))
        assertTrue(report.contains("Caused by: java.lang.IllegalArgumentException"))
        assertTrue(report.contains("CrashReportsTest"))
        assertFalse(report.contains("content://"))
        assertFalse(report.contains("https://"))
    }
    @Test fun boundsPersistedDiagnosticText() {
        assertEquals(32000, CrashReports.format(IllegalStateException("x".repeat(40000)), "test", 30, "main").length)
    }
}
