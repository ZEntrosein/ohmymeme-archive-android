// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.os.SystemClock
import android.util.Base64
import android.view.View
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class QqCachePickerTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val gif = Base64.decode(DragSourceProvider.GIF, Base64.DEFAULT)
    private val blue = 0xff2563eb.toInt()
    private fun png(): ByteArray {
        val bitmap = Bitmap.createBitmap(24, 16, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(blue)
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it); bitmap.recycle() }.toByteArray()
    }
    private fun entries(count: Int) = (0 until count).map {
        QqCacheImporter.Entry("/fixture/QQ_Favorite/cache-$it.jpg", 135, "/fixture/QQ_Favorite", 1789000000L + it)
    }
    private fun await(scenario: ActivityScenario<DropProbeActivity>, condition: (DropProbeActivity) -> Boolean) {
        val until = SystemClock.uptimeMillis() + 10000
        while (SystemClock.uptimeMillis() < until) {
            var ready = false
            scenario.onActivity { ready = condition(it) }
            if (ready) return
            Thread.sleep(50)
        }
        fail("QQ cache UI did not reach the expected state")
    }
    private fun capture(dialog: AlertDialog, filename: String) {
        val view = dialog.window!!.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(context.cacheDir, filename).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
    private fun row(picker: QqCachePicker, position: Int): View? = picker.dialog.findViewById<RecyclerView>(R.id.qq_grid)
        .layoutManager?.findViewByPosition(position)

    @Test fun visibleThumbnailsUseRealFormatPreviewAnimatesAndOnlyChosenEntryIsDelivered() {
        val png = png(); val reads = AtomicInteger()
        val data = entries(820)
        var picked = emptyList<QqCacheImporter.Entry>()
        lateinit var picker: QqCachePicker
        ActivityScenario.launch<DropProbeActivity>(Intent(context, DropProbeActivity::class.java)).use { scenario ->
            await(scenario) { it.window.decorView.width > 0 && it.window.decorView.height > 0 }
            scenario.onActivity { activity ->
                picker = QqCachePicker(activity, data, { picked = it }, { fail("Export was not requested") }) { path, limit ->
                    assertEquals(MemeImporter.MAX_BYTES, limit)
                    reads.incrementAndGet()
                    if (path.endsWith("cache-819.jpg")) gif else png
                }.also { it.show() }
            }
            await(scenario) { row(picker, 0)?.findViewById<TextView>(R.id.qq_format)?.text == "GIF" }
            assertTrue("Opening the picker read all 820 originals", reads.get() < 100)
            scenario.onActivity {
                capture(picker.dialog, "qq-picker-preview.png")
                row(picker, 0)!!.performClick()
            }
            await(scenario) { picker.previewDialog?.findViewById<ImageView>(R.id.qq_preview_image)?.drawable is AnimatedImageDrawable }
            scenario.onActivity {
                val preview = picker.previewDialog!!
                val image = preview.findViewById<ImageView>(R.id.qq_preview_image)
                assertTrue("The large preview collapsed to the tiny GIF's intrinsic height", image.height > 120 * context.resources.displayMetrics.density)
                assertTrue(preview.findViewById<TextView>(R.id.qq_preview_info).text.contains("GIF"))
                assertTrue((preview.findViewById<ImageView>(R.id.qq_preview_image).drawable as AnimatedImageDrawable).isRunning)
                capture(preview, "qq-media-preview.png")
                preview.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            }
            await(scenario) { row(picker, 0)?.findViewById<CheckBox>(R.id.qq_check)?.isChecked == true }
            scenario.onActivity {
                picker.dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            }
            assertEquals(listOf(data.last()), picked)
        }
    }

    @Test fun recycledCellsCannotReceiveTheOldSlowImage() {
        val png = png(); val entered = CountDownLatch(1); val release = CountDownLatch(1)
        lateinit var picker: QqCachePicker
        ActivityScenario.launch<DropProbeActivity>(Intent(context, DropProbeActivity::class.java)).use { scenario ->
            try {
                await(scenario) { it.window.decorView.width > 0 && it.window.decorView.height > 0 }
                scenario.onActivity { activity ->
                    picker = QqCachePicker(activity, entries(820), {}, {}) { path, _ ->
                        if (path.endsWith("cache-819.jpg")) {
                            entered.countDown()
                            while (release.count > 0) try { release.await(100, TimeUnit.MILLISECONDS) } catch (_: InterruptedException) { }
                            gif
                        } else png
                    }.also { it.show() }
                }
                assertTrue(entered.await(5, TimeUnit.SECONDS))
                scenario.onActivity { picker.dialog.findViewById<RecyclerView>(R.id.qq_grid).scrollToPosition(819) }
                await(scenario) { row(picker, 819) != null }
                release.countDown()
                await(scenario) { row(picker, 819)?.findViewById<ImageView>(R.id.qq_thumbnail)?.drawable is BitmapDrawable }
                scenario.onActivity {
                    val bitmap = (row(picker, 819)!!.findViewById<ImageView>(R.id.qq_thumbnail).drawable as BitmapDrawable).bitmap
                    assertEquals(blue, bitmap.getPixel(0, 0))
                    picker.dialog.dismiss()
                }
            } finally { release.countDown() }
        }
    }

    @Test fun oversizedAndUnreadableFilesStayBoundedAndShowAnExplanation() {
        val large = QqCacheImporter.Entry("/fixture/large", MemeImporter.MAX_BYTES.toLong() + 1, "/fixture", 3)
        val missing = QqCacheImporter.Entry("/fixture/missing", 50, "/fixture", 2)
        val invalid = QqCacheImporter.Entry("/fixture/invalid", 50, "/fixture", 1)
        val reads = java.util.Collections.synchronizedList(mutableListOf<String>())
        lateinit var picker: QqCachePicker
        ActivityScenario.launch<DropProbeActivity>(Intent(context, DropProbeActivity::class.java)).use { scenario ->
            await(scenario) { it.window.decorView.width > 0 && it.window.decorView.height > 0 }
            scenario.onActivity { activity ->
                picker = QqCachePicker(activity, listOf(large, missing, invalid), {}, {}) { path, _ ->
                    reads.add(path); if (path == missing.path) null else "not an image".toByteArray()
                }.also { it.show() }
            }
            await(scenario) { row(picker, 0)?.findViewById<TextView>(R.id.qq_item_info)?.text == context.getString(R.string.qq_preview_too_large) }
            scenario.onActivity { row(picker, 0)!!.performClick() }
            await(scenario) { picker.previewDialog?.findViewById<TextView>(R.id.qq_preview_info)?.text == context.getString(R.string.qq_preview_too_large) }
            assertFalse(reads.contains(large.path))
            scenario.onActivity { picker.previewDialog!!.dismiss(); picker.dialog.dismiss() }
        }
    }
}
