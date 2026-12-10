// Archive modifications, ZEntrosein, 2026-12-09. Licensed under GPL-3.0.
package com.ohmymeme.app

import android.content.Intent
import android.graphics.Bitmap
import android.widget.EditText
import android.widget.ImageView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class MemeDetailsActivityTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: MemeDb
    private var id = 0L
    private lateinit var filename: String

    @Before fun seedMeme() {
        db = MemeDb.get(context)
        filename = "details-test-${UUID.randomUUID()}.png"
        val bitmap = Bitmap.createBitmap(4, 2, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.rgb(59, 130, 246))
        val file = StoragePaths.cacheDir(context).createFile(filename, "image/png")
        file.openOutputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        id = db.addMeme(filename, originalName = "原标题", width = 4, height = 2, fileSize = file.length)
    }

    @After fun removeFixture() {
        db.deleteMeme(id)
        StoragePaths.cacheDir(context).child(filename).delete()
    }

    @Test fun categorySelectionSurvivesRotationAndSavesOnlyOnConfirmation() {
        val db = MemeDb.get(context)
        val rootName = "category-${UUID.randomUUID()}"
        val category = db.folders(true).create("$rootName/子类别")
        val root = db.folders(true).nodes().first { it.name == rootName }.id
        try {
            launch().use { scenario ->
                awaitReady(scenario, "原标题")
                onView(withId(R.id.details_category)).perform(scrollTo(), click())
                onView(withText("$rootName / 子类别")).perform(click())
                onView(withText(R.string.ok)).perform(click())
                assertNull(db.getMemeDetails(id)!!.categoryId)
                scenario.recreate()
                awaitReady(scenario, "原标题")
                onView(withId(R.id.details_category)).check(matches(withText("$rootName / 子类别")))
                onView(withId(R.id.details_save)).perform(click())
                val end = System.currentTimeMillis() + 10000
                while (db.getMemeDetails(id)!!.categoryId != category && System.currentTimeMillis() < end) Thread.sleep(50)
                assertEquals(category, db.getMemeDetails(id)!!.categoryId)
            }
        } finally { db.folders(true).delete(root, true) }
    }

    private fun launch(nextId: Long? = null): ActivityScenario<MemeDetailsActivity> = ActivityScenario.launch(
        Intent(context, MemeDetailsActivity::class.java).apply {
            putExtra(MemeDetailsActivity.EXTRA_MEME_ID, id)
            if (nextId != null) putExtra(MemeDetailsActivity.EXTRA_MEME_IDS, longArrayOf(id, nextId))
        }
    )

    private fun awaitReady(scenario: ActivityScenario<MemeDetailsActivity>, title: String) {
        val deadline = System.currentTimeMillis() + 15000
        do {
            var ready = false
            scenario.onActivity {
                val input = it.findViewById<EditText>(R.id.details_title)
                ready = input.isEnabled && input.text.toString() == title
            }
            if (ready) return
            Thread.sleep(50)
        } while (System.currentTimeMillis() < deadline)
        fail("Details did not finish loading")
    }

    @Test fun retainsUnsavedDraftOnRecreationThenSavesThroughFixedFooter() {
        launch().use { scenario ->
            awaitReady(scenario, "原标题")
            scenario.onActivity {
                assertEquals(ImageView.ScaleType.FIT_CENTER, it.findViewById<ImageView>(R.id.details_preview).scaleType)
                it.findViewById<EditText>(R.id.details_title).setText("爱丽丝")
                it.findViewById<EditText>(R.id.details_description).setText("人工图片描述")
                it.findViewById<EditText>(R.id.details_text).setText("第一行\n第二行")
            }
            scenario.recreate()
            awaitReady(scenario, "爱丽丝")
            assertEquals("原标题", db.getById(id)!!.originalName)
            onView(withId(R.id.details_save)).check(matches(isDisplayed())).perform(click())
            awaitReady(scenario, "爱丽丝")
            val result = db.getMemeDetails(id)!!
            assertEquals("人工图片描述", result.manualDescription)
            assertEquals("第一行\n第二行", result.manualOcrText)
            assertEquals(filename, result.meme.filename)
            val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            java.io.File(context.cacheDir, "details-preview.png").outputStream().use {
                screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            screenshot.recycle()
        }
    }

    @Test fun closingUnsavedEditsRequiresAChoiceAndCancelKeepsTheDraft() {
        launch().use { scenario ->
            awaitReady(scenario, "原标题")
            scenario.onActivity { it.findViewById<EditText>(R.id.details_title).setText("未保存") }
            closeSoftKeyboard()
            pressBack()
            onView(withText(R.string.details_unsaved_title)).check(matches(isDisplayed()))
            onView(withText(R.string.cancel)).perform(click())
            awaitReady(scenario, "未保存")
            assertEquals("原标题", db.getById(id)!!.originalName)
            onView(withId(R.id.details_close)).perform(click())
            onView(withText(R.string.details_discard)).perform(click())
            assertEquals("原标题", db.getById(id)!!.originalName)
        }
    }

    @Test fun switchingImagesConfirmsDiscardAndRetainsPositionAfterRecreation() {
        val second = db.addMeme(filename, originalName = "第二张")
        try {
            launch(second).use { scenario ->
                awaitReady(scenario, "原标题")
                scenario.onActivity { it.findViewById<EditText>(R.id.details_title).setText("未保存") }
                onView(withId(R.id.details_next)).perform(scrollTo(), click())
                onView(withText(R.string.details_unsaved_title)).check(matches(isDisplayed()))
                onView(withText(R.string.details_discard)).perform(click())
                scenario.recreate()
                awaitReady(scenario, "第二张")
                assertEquals("原标题", db.getById(id)!!.originalName)
                onView(withId(R.id.details_previous)).perform(scrollTo(), click())
                awaitReady(scenario, "原标题")
            }
        } finally {
            db.deleteMeme(second)
        }
    }
}
