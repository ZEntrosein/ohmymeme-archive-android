// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class IncomingImagesTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val provider = Uri.parse("content://${TestLibraryProvider.AUTHORITY}")
    private val image = Uri.parse("$provider/document/root%2Fqq-image.bin")
    private var previousSetup = false
    private var previousUpdateCheck: Long? = null
    private var hash = ""

    @Before fun setup() {
        previousSetup = !StoragePaths.isFirstRun(context)
        StoragePaths.markSetupDone(context)
        val updates = context.getSharedPreferences("update_check", 0)
        previousUpdateCheck = if (updates.contains("last_check_ms")) updates.getLong("last_check_ms", 0) else null
        UpdateChecker.markChecked(context)
        call("setup_image")
        hash = context.contentResolver.openInputStream(image)!!.use { FileUtils.sha256(it) }
        check(MemeDb.get(context).getByHash(hash) == null) { "Unexpected fixture in app database" }
    }

    @After fun cleanup() {
        MemeDb.get(context).getByHash(hash)?.let {
            StoragePaths.cacheDir(context).child(it.filename).delete()
            Thumbnailer.deleteThumbs(context, it)
            MemeDb.get(context).deleteMeme(it.id)
        }
        context.getSharedPreferences("ohmymeme_prefs", 0).edit().putBoolean("setup_done", previousSetup).commit()
        context.getSharedPreferences("update_check", 0).edit().apply {
            val previous = previousUpdateCheck
            if (previous == null) remove("last_check_ms") else putLong("last_check_ms", previous)
        }.commit()
        call("cleanup")
    }

    private fun call(method: String) = checkNotNull(context.contentResolver.call(provider, method, null, null))

    private fun open(type: String = "application/octet-stream") = Intent(Intent.ACTION_VIEW)
        .setDataAndType(image, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    @Suppress("DEPRECATION")
    private fun isOffered(intent: Intent): Boolean = context.packageManager
        .queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).any {
            it.activityInfo.packageName == context.packageName && it.activityInfo.name == MainActivity::class.java.name
        }

    @Test fun systemOpenWithOffersArchiveForImagesGenericFilesAndUntypedLocalFiles() {
        assertTrue(isOffered(open("image/png")))
        assertTrue(isOffered(open("image/gif")))
        assertTrue(isOffered(open()))
        assertTrue(isOffered(Intent(Intent.ACTION_VIEW).setData(Uri.parse("file:///sdcard/example.bin"))))
        assertTrue(isOffered(Intent(Intent.ACTION_SEND).setType("application/octet-stream")))
        assertTrue(isOffered(Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/*")))
        assertFalse(isOffered(Intent(Intent.ACTION_VIEW).setDataAndType(image, "application/pdf")))
        assertFalse(isOffered(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("https://example.invalid/a.png"), "image/png")))
    }

    @Test fun receivesViewStreamMultiStreamAndClipDataAndRejectsTextOrWebUrls() {
        assertEquals(listOf(image), IncomingImages.uris(open()))
        val stream = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, image)
        assertEquals(listOf(image), IncomingImages.uris(stream))
        val multi = Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM,
            arrayListOf(image, image, Uri.parse("https://example.invalid/a.png")))
        assertEquals(listOf(image), IncomingImages.uris(multi))
        val clip = Intent(Intent.ACTION_SEND).apply { clipData = ClipData.newRawUri("image", image) }
        assertEquals(listOf(image), IncomingImages.uris(clip))
        assertTrue(IncomingImages.uris(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "some text")).isEmpty())
        assertTrue(IncomingImages.uris(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.invalid/a.png"))).isEmpty())
        assertTrue(IncomingImages.uris(Intent(Intent.ACTION_EDIT, image)).isEmpty())
    }

    @Test fun opensGenericBinImageIntoLibraryAndRejectsNonImageOversizeOrUnreadableFiles() {
        val uris = listOf(image,
            Uri.parse("$provider/document/root%2Fnot-image.bin"),
            Uri.parse("$provider/document/root%2Ftoo-large.bin"),
            Uri.parse("$provider/document/root%2Fmissing.bin"))
        val result = MemeImporter.importUris(context, uris)
        assertEquals(1, result.imported)
        assertEquals(2, result.rejected)
        assertEquals(1, result.errors.size)
        val imported = MemeDb.get(context).getByHash(hash)!!
        assertTrue(imported.filename.endsWith(".png"))
        assertEquals("qq-image", imported.originalName)
        assertEquals(8, imported.width)
        assertEquals(4, imported.height)
    }

    private fun awaitImported() {
        val deadline = System.currentTimeMillis() + 15000
        while (System.currentTimeMillis() < deadline) {
            if (MemeDb.get(context).getByHash(hash) != null) return
            Thread.sleep(50)
        }
        fail("MainActivity did not import the opened image")
    }

    private fun awaitBackground(scenario: ActivityScenario<MainActivity>) {
        lateinit var executor: ExecutorService
        scenario.onActivity {
            executor = MainActivity::class.java.getDeclaredField("executor").apply { isAccessible = true }
                .get(it) as ExecutorService
        }
        executor.submit {}.get(15, TimeUnit.SECONDS)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }

    @Test fun coldOpenImportsImageAndRotationDoesNotReplayIncomingFile() {
        val intent = open().setClass(context, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            awaitImported()
            awaitBackground(scenario)
            val readsBefore = call("stats").getInt("reads")
            scenario.recreate()
            awaitBackground(scenario)
            assertEquals(readsBefore, call("stats").getInt("reads"))
        }
    }

    @Test fun openWhileMainIsRunningDeliversNewIntentToTheSameActivity() {
        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
            lateinit var activity: MainActivity
            lateinit var initialIntent: Intent
            scenario.onActivity {
                activity = it
                initialIntent = it.intent
                it.startActivity(open().setClass(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
            }
            try {
                awaitImported()
                assertEquals("qq-image", MemeDb.get(context).getByHash(hash)!!.originalName)
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    val resumed = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                        .filterIsInstance<MainActivity>().single()
                    assertSame(activity, resumed)
                }
            } finally {
                // ActivityScenario matches lifecycle events against its original launch intent.
                InstrumentationRegistry.getInstrumentation().runOnMainSync { activity.intent = initialIntent }
            }
        }
    }
}
