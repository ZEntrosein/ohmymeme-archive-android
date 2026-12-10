// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Bundle
import android.text.format.Formatter
import android.view.DragEvent
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.Executors

/** The source app grants ordinary drag URI access. There is no cache, Shizuku, or computer fallback. */
class DropProbeActivity : AppCompatActivity() {
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var status: TextView
    private lateinit var report: TextView
    private lateinit var preview: ImageView
    private var pending: Pair<ByteArray, String>? = null
    @Volatile private var generation = 0
    private var dropped = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_drop_probe)
        status = findViewById(R.id.drop_status)
        report = findViewById(R.id.drop_report)
        preview = findViewById(R.id.drop_preview)
        report.text = savedInstanceState?.getString("report")
            ?: getSharedPreferences("drop_probe", 0).getString("last_report", "").orEmpty().let {
                if (it.isEmpty()) getString(R.string.drop_no_events) else getString(R.string.drop_previous, it)
            }
        findViewById<View>(R.id.drop_close).setOnClickListener { finish() }
        findViewById<View>(R.id.drop_reset).setOnClickListener { reset() }
        findViewById<View>(R.id.drop_copy).setOnClickListener {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("OMM 拖入检测", report.text))
        }
        findViewById<View>(R.id.drop_import).setOnClickListener { importCandidate() }
        findViewById<View>(R.id.drop_root).setOnDragListener { _, event -> receive(event) }
    }

    private fun reset() {
        generation++
        pending = null
        dropped = false
        (preview.drawable as? AnimatedImageDrawable)?.stop()
        preview.setImageDrawable(null)
        status.setText(R.string.drop_waiting)
        report.setText(R.string.drop_no_events)
        findViewById<View>(R.id.drop_import).isEnabled = false
        getSharedPreferences("drop_probe", 0).edit().remove("last_report").apply()
    }

    private fun result(text: String) {
        report.text = text
        getSharedPreferences("drop_probe", 0).edit().putString("last_report", text.take(6000)).apply()
    }

    private fun receive(event: DragEvent): Boolean {
        when (event.action) {
            DragEvent.ACTION_DRAG_STARTED -> {
                reset()
                status.setText(R.string.drop_started)
                val desc = event.clipDescription
                result(getString(R.string.drop_types, desc?.let { (0 until it.mimeTypeCount).joinToString(", ") { i -> desc.getMimeType(i) } }.orEmpty()))
            }
            DragEvent.ACTION_DRAG_ENTERED -> status.setText(R.string.drop_release)
            DragEvent.ACTION_DRAG_EXITED -> if (!dropped) status.setText(R.string.drop_left)
            DragEvent.ACTION_DROP -> {
                dropped = true
                val clip = event.clipData
                val uris = IncomingImages.uris(clip)
                var prefix = report.text.toString() + "\n" + getString(R.string.drop_items, clip?.itemCount ?: 0, uris.size)
                if (uris.isEmpty()) {
                    status.setText(R.string.drop_no_file)
                    result(prefix + "\n" + getString(R.string.drop_no_file_detail))
                    return true
                }
                val permission = try { requestDragAndDropPermissions(event) } catch (_: SecurityException) { null }
                prefix += "\n" + getString(if (permission == null) R.string.drop_no_grant else R.string.drop_granted)
                status.setText(R.string.drop_reading)
                val ticket = generation
                executor.execute {
                    val detailsPrefix = prefix
                    try {
                        val bytes = contentResolver.openInputStream(uris.first())?.use { MemeImporter.readBounded(it) }
                            ?: error(getString(R.string.drop_unreadable))
                        val ext = FileUtils.detectExt(bytes.take(16).toByteArray())
                        check(ext.isNotEmpty()) { getString(R.string.drop_invalid_image) }
                        val gif = if (ext == ".gif") GifStructure.inspect(bytes) else null
                        check(gif == null || gif.complete) { getString(R.string.drop_truncated) }
                        var dimensions = ""
                        val drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
                            dimensions = "${info.size.width} × ${info.size.height}"
                            decoder.setTargetSampleSize(((maxOf(info.size.width, info.size.height) + 1023) / 1024).coerceAtLeast(1))
                        }
                        val frames = gif?.frames ?: if (ext == ".webp") WebpAnim.parse(bytes)?.frames?.size else null
                        val animated = drawable is AnimatedImageDrawable && (frames == null || frames > 1)
                        val animation = if (animated) getString(R.string.drop_animation, frames?.toString() ?: "?")
                            else getString(R.string.drop_static)
                        val info = getString(R.string.drop_image_info, ext.drop(1).uppercase(Locale.ROOT),
                            Formatter.formatFileSize(this, bytes.size.toLong()), dimensions, animation,
                            FileUtils.sha256(bytes.inputStream()))
                        runOnUiThread {
                            if (isDestroyed || ticket != generation) return@runOnUiThread
                            pending = bytes to ext
                            preview.setImageDrawable(drawable)
                            (drawable as? AnimatedImageDrawable)?.start()
                            status.setText(if (animated) R.string.drop_received_animation else R.string.drop_received_static)
                            result(detailsPrefix + "\n" + info)
                            findViewById<View>(R.id.drop_import).isEnabled = true
                        }
                    } catch (e: Exception) {
                        val reason = when (e) {
                            is SecurityException -> getString(R.string.drop_permission_denied)
                            is MemeImporter.InputTooLarge -> getString(R.string.drop_too_large)
                            is java.io.FileNotFoundException -> getString(R.string.drop_unreadable)
                            else -> e.message?.takeIf { !it.contains("://") }?.take(300) ?: getString(R.string.drop_unreadable)
                        }
                        runOnUiThread {
                            if (!isDestroyed && ticket == generation) {
                                status.setText(R.string.drop_read_failed)
                                result(detailsPrefix + "\n" + reason)
                            }
                        }
                    } finally { permission?.release() }
                }
            }
            DragEvent.ACTION_DRAG_ENDED -> if (!dropped) {
                status.setText(R.string.drop_cancelled)
                result(report.text.toString() + "\n" + getString(R.string.drop_cancelled))
            }
        }
        return true
    }

    private fun importCandidate() {
        val image = pending ?: return
        val ticket = generation
        findViewById<View>(R.id.drop_import).isEnabled = false
        executor.execute {
            val outcome = try { MemeImporter.importBytes(this, image.first, "QQ拖入的图片", image.second) }
                catch (_: Exception) { MemeImporter.ImportOutcome.FAILED }
            runOnUiThread {
                if (isDestroyed || ticket != generation) return@runOnUiThread
                val message = when (outcome) {
                    MemeImporter.ImportOutcome.IMPORTED -> { Thumbnailer.clearMissing(); setResult(RESULT_OK); getString(R.string.drop_imported) }
                    MemeImporter.ImportOutcome.DUPLICATE -> getString(R.string.drop_duplicate)
                    MemeImporter.ImportOutcome.OVER_LIMIT -> getString(R.string.drop_import_limit)
                    else -> getString(R.string.drop_import_failed)
                }
                result(report.text.toString() + "\n" + message)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("report", report.text.toString())
        super.onSaveInstanceState(outState)
    }
    override fun onStop() { (preview.drawable as? AnimatedImageDrawable)?.stop(); super.onStop() }
    override fun onStart() { super.onStart(); (preview.drawable as? AnimatedImageDrawable)?.start() }
    override fun onDestroy() { generation++; pending = null; executor.shutdown(); super.onDestroy() }
}
