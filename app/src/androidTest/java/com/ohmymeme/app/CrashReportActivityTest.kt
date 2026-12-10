// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import android.content.ClipboardManager
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CrashReportActivityTest {
    @Test fun localReportCanBeCopiedWithoutInitializingLibraryOrDeletingIt() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = CrashReports.file(context)
        val previous = file.takeIf { it.exists() }?.readBytes()
        val text = CrashReports.format(IllegalStateException("synthetic startup failure"), "test", 35, "main")
        try {
            file.writeText(text)
            ActivityScenario.launch<CrashReportActivity>(Intent(context, CrashReportActivity::class.java)).use { scenario ->
                onView(withText(R.string.crash_copy)).perform(click())
                scenario.onActivity {
                    assertEquals(text, it.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text.toString())
                }
                assertTrue(CrashReports.pending(context))
                assertEquals(text, file.readText())
            }
        } finally {
            if (previous == null) file.delete() else file.writeBytes(previous)
        }
    }
}
