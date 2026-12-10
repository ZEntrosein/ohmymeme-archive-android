// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.startsWith
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class FolderNavigationTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val db get() = MemeDb.get(context)
    private val prefix = "nav-${UUID.randomUUID().toString().take(6)}"
    private val ids = mutableListOf<Long>()
    private val files = mutableListOf<String>()
    private var categoryRoot = 0L
    private var groupRoot = 0L
    private var previousSetup = false
    private var previousUpdate: Long? = null

    @Before fun setup() {
        previousSetup = !StoragePaths.isFirstRun(context)
        StoragePaths.markSetupDone(context)
        val prefs = context.getSharedPreferences("update_check", 0)
        previousUpdate = if (prefs.contains("last_check_ms")) prefs.getLong("last_check_ms", 0) else null
        UpdateChecker.markChecked(context)
        val leaf = db.folders(true).create("$prefix/子级/孙级")
        categoryRoot = db.folders(true).nodes().first { it.name == prefix }.id
        groupRoot = db.createCollection(prefix)
        db.createCollection("子级/空的孙分组", groupRoot)
        for (i in 0..1) {
            val filename = "$prefix-$i.png"
            val bitmap = Bitmap.createBitmap(8, 4, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(if (i == 0) 0xff3b82f6.toInt() else 0xff16a34a.toInt())
            val file = StoragePaths.cacheDir(context).createFile(filename, "image/png")
            file.openOutputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            files.add(filename)
            ids.add(db.addMeme(filename, file.openInputStream().use { FileUtils.sha256(it) }, originalName = filename))
        }
        db.folders(true).assign(listOf(ids.first()), leaf)
    }

    @After fun cleanup() {
        if (categoryRoot > 0) db.folders(true).delete(categoryRoot, true)
        if (groupRoot > 0) db.folders(false).delete(groupRoot, true)
        for (id in ids) db.getById(id)?.let { Thumbnailer.deleteThumbs(context, it); db.deleteMeme(id) }
        for (file in files) StoragePaths.cacheDir(context).child(file).delete()
        context.getSharedPreferences("ohmymeme_prefs", 0).edit().putBoolean("setup_done", previousSetup).commit()
        context.getSharedPreferences("update_check", 0).edit().apply {
            val previous = previousUpdate
            if (previous == null) remove("last_check_ms") else putLong("last_check_ms", previous)
        }.commit()
    }

    private fun await(scenario: ActivityScenario<MainActivity>, condition: (MainActivity) -> Boolean) {
        val end = System.currentTimeMillis() + 15000
        do {
            var ready = false
            scenario.onActivity { ready = condition(it) }
            if (ready) return
            Thread.sleep(50)
        } while (System.currentTimeMillis() < end)
        fail("Navigation did not settle")
    }

    @Test fun tabsKeepCurrentPageDeepFoldersExpandAndZeroCountRowsRemainVisible() {
        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
            await(scenario) { (it.findViewById<RecyclerView>(R.id.rv_memes).adapter?.itemCount ?: 0) >= 2 }
            scenario.onActivity { it.findViewById<View>(R.id.btn_sidebar).performClick() }
            await(scenario) { it.findViewById<View>(R.id.sidebar_panel).translationX == 0f }
            onView(withId(R.id.sidebar_categories)).perform(click())
            onView(allOf(withId(R.id.tv_sidebar_arrow), hasSibling(withText(startsWith(prefix))))).perform(click())
            onView(allOf(withId(R.id.tv_sidebar_arrow), hasSibling(withText(startsWith("子级"))))).perform(click())
            onView(withText(startsWith("孙级"))).perform(click())
            await(scenario) { it.findViewById<RecyclerView>(R.id.rv_memes).adapter?.itemCount == 1 }
            onView(withId(R.id.sidebar_groups)).perform(click())
            scenario.onActivity { assertEquals(1, it.findViewById<RecyclerView>(R.id.rv_memes).adapter!!.itemCount) }
            onView(allOf(withId(R.id.tv_sidebar_arrow), hasSibling(withText(startsWith(prefix))))).perform(click())
            onView(allOf(withId(R.id.tv_sidebar_arrow), hasSibling(withText(startsWith("子级"))))).perform(click())
            onView(withText(startsWith("空的孙分组"))).perform(click())
            await(scenario) { it.findViewById<RecyclerView>(R.id.rv_memes).adapter?.itemCount == 0 }
            // Capture the two-tab hierarchy for review, without including any user data.
            scenario.onActivity { activity ->
                val view = activity.findViewById<View>(R.id.content_root)
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(android.graphics.Canvas(bitmap))
                java.io.File(context.cacheDir, "folders-preview.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
        }
    }
}
