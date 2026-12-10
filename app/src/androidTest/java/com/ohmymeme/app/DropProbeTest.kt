// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.SystemClock
import android.util.Base64
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class DropProbeTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val uri = Uri.parse("content://${DragSourceProvider.AUTHORITY}/image.gif")
    private val hash = FileUtils.sha256(Base64.decode(DragSourceProvider.GIF, Base64.DEFAULT).inputStream())
    private var previousReport: String? = null

    @Before fun setup() {
        check(MemeDb.get(context).getByHash(hash) == null)
        previousReport = context.getSharedPreferences("drop_probe", 0).getString("last_report", null)
        assertUnreadableWithoutGrant()
    }
    @After fun cleanup() {
        val db = MemeDb.get(context)
        db.getByHash(hash)?.let { image ->
            Thumbnailer.deleteThumbs(context, image)
            StoragePaths.cacheDir(context).child(image.filename).delete()
            db.deleteMeme(image.id)
        }
        context.getSharedPreferences("drop_probe", 0).edit().putString("last_report", previousReport).commit()
    }
    private fun assertUnreadableWithoutGrant() {
        try { context.contentResolver.openInputStream(uri)?.close(); fail("Private source file was readable without a drag grant") }
        catch (_: SecurityException) { }
    }

    private fun drag(scenario: ActivityScenario<DropProbeActivity>, grant: Boolean, text: Boolean = false) {
        val ready = CountDownLatch(1)
        var startX = 0f; var startY = 0f
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                startX = intent.getIntExtra("x", 0).toFloat(); startY = intent.getIntExtra("y", 0).toFloat(); ready.countDown()
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(DragSourceActivity.READY), ContextCompat.RECEIVER_EXPORTED)
        try {
            var endX = 0f; var endY = 0f
            val layoutDeadline = SystemClock.uptimeMillis() + 5000
            while (endX == 0f && SystemClock.uptimeMillis() < layoutDeadline) {
                scenario.onActivity {
                    val bounds = Rect()
                    if (it.findViewById<View>(R.id.drop_preview).getGlobalVisibleRect(bounds) && !bounds.isEmpty) {
                        endX = bounds.exactCenterX(); endY = bounds.exactCenterY()
                    }
                }
                if (endX == 0f) Thread.sleep(50)
            }
            assertTrue("Drop destination was not laid out", endX > 0f && endY > 0f)
            scenario.onActivity {
                it.startActivity(Intent().setClassName(instrumentation.context.packageName, DragSourceActivity::class.java.name)
                    .putExtra("grant", grant).putExtra("text", text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            assertTrue("Separate source activity did not appear", ready.await(8, TimeUnit.SECONDS))
            android.util.Log.i("DropProbeTest", "Drag from ($startX,$startY) to ($endX,$endY)")
            val down = SystemClock.uptimeMillis()
            fun inject(action: Int, x: Float, y: Float) {
                val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                try { assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true)) } finally { event.recycle() }
            }
            inject(MotionEvent.ACTION_DOWN, startX, startY)
            Thread.sleep(ViewConfiguration.getLongPressTimeout().toLong() + 400)
            for (step in 1..12) {
                inject(MotionEvent.ACTION_MOVE, startX + (endX - startX) * step / 12, startY + (endY - startY) * step / 12)
                Thread.sleep(25)
            }
            inject(MotionEvent.ACTION_UP, endX, endY)
        } finally { context.unregisterReceiver(receiver) }
    }
    private fun await(scenario: ActivityScenario<DropProbeActivity>, text: String): String {
        val until = SystemClock.uptimeMillis() + 15000
        var report = ""
        while (SystemClock.uptimeMillis() < until) {
            var status = ""
            scenario.onActivity {
                report = it.findViewById<TextView>(R.id.drop_report).text.toString()
                status = it.findViewById<TextView>(R.id.drop_status).text.toString()
            }
            if (status.contains(text)) return report
            Thread.sleep(50)
        }
        fail("No expected drop result '$text': $report")
        return report
    }

    @Test fun realCrossUidDragReadsTwoFrameGifOnlyWithSystemGrantAndImportsOnTap() {
        ActivityScenario.launch<DropProbeActivity>(Intent(context, DropProbeActivity::class.java)).use { scenario ->
            drag(scenario, grant = true)
            val report = await(scenario, "可播放的动画")
            assertTrue(report, report.contains("实际格式：GIF"))
            assertTrue(report, report.contains("2 帧"))
            assertTrue(report, report.contains(hash))
            assertNull(MemeDb.get(context).getByHash(hash))
            scenario.onActivity {
                val root = it.window.decorView
                val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                root.draw(android.graphics.Canvas(bitmap))
                java.io.File(context.cacheDir, "drop-probe-preview.png").outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
                bitmap.recycle()
                it.findViewById<View>(R.id.drop_import).performClick()
            }
            val until = SystemClock.uptimeMillis() + 10000
            while (MemeDb.get(context).getByHash(hash) == null && SystemClock.uptimeMillis() < until) Thread.sleep(50)
            val stored = checkNotNull(MemeDb.get(context).getByHash(hash))
            assertEquals("image/gif", stored.mimeType)
            assertArrayEquals(Base64.decode(DragSourceProvider.GIF, Base64.DEFAULT), StoragePaths.cacheDir(context).child(stored.filename).readBytes())
        }
    }
    @Test fun aPrivateUriWithoutReadFlagIsReportedWithoutPrivilegeFallback() {
        ActivityScenario.launch<DropProbeActivity>(Intent(context, DropProbeActivity::class.java)).use { scenario ->
            drag(scenario, grant = false)
            val report = await(scenario, "读取或解码失败")
            assertTrue(report, report.contains("没有授予文件读取权限"))
            assertNull(MemeDb.get(context).getByHash(hash))
        }
    }
    @Test fun textLinkDropIsDiagnosedWithoutDownloadingAnything() {
        ActivityScenario.launch<DropProbeActivity>(Intent(context, DropProbeActivity::class.java)).use { scenario ->
            drag(scenario, grant = false, text = true)
            val report = await(scenario, "未提供本地图片文件")
            assertTrue(report, report.contains("本地文件：0"))
            assertFalse(report.contains("https://"))
            assertNull(MemeDb.get(context).getByHash(hash))
        }
    }
}
