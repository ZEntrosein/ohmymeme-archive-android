// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.FutureTask
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

internal class QqCachePreviewLoader(
    private val reader: (String, Int) -> ByteArray? = { path, limit -> ShizukuBridge.readFile(path, limit) }
) : AutoCloseable {
    data class Thumbnail(val bitmap: Bitmap? = null, val format: String = "", val error: Int? = null)
    data class Preview(val drawable: Drawable? = null, val format: String = "", val dimensions: String = "", val error: Int? = null)
    private val main = Handler(Looper.getMainLooper())
    private val pool = ThreadPoolExecutor(1, 1, 15, TimeUnit.SECONDS, LinkedBlockingQueue<Runnable>(48))
    @Volatile private var closed = false
    private val cache = object : LruCache<String, Thumbnail>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Thumbnail) = value.bitmap?.allocationByteCount ?: 128
    }
    inner class Request {
        @Volatile var cancelled = false
            private set
        internal var future: FutureTask<Unit>? = null
        fun cancel() { cancelled = true; future?.let { it.cancel(true); pool.remove(it) } }
    }
    private fun submit(block: (Request) -> Unit): Request {
        val request = Request()
        request.future = FutureTask<Unit> { if (!closed && !request.cancelled) block(request); Unit }
        try { if (!closed) pool.execute(request.future!!) }
        catch (_: RejectedExecutionException) { request.cancel() }
        return request
    }
    private fun post(request: Request, block: () -> Unit) {
        main.post { if (!closed && !request.cancelled) block() }
    }
    private fun bytes(entry: QqCacheImporter.Entry): ByteArray? {
        if (entry.size > MemeImporter.MAX_BYTES) return null
        return reader(entry.path, MemeImporter.MAX_BYTES)?.takeIf { it.size <= MemeImporter.MAX_BYTES }
    }
    fun thumbnail(entry: QqCacheImporter.Entry, onReady: (Thumbnail) -> Unit): Request {
        val key = "${entry.path}\n${entry.size}\n${entry.modifiedAt}"
        cache.get(key)?.let { cached -> return Request().also { post(it) { onReady(cached) } } }
        return submit { request ->
            val image = try {
                val bytes = bytes(entry) ?: error("Unreadable image")
                val format = FileUtils.detectExt(bytes.copyOfRange(0, minOf(16, bytes.size)))
                check(format.isNotEmpty())
                val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
                    val scale = minOf(1.0, 192.0 / maxOf(info.size.width, info.size.height))
                    decoder.setTargetSize(maxOf(1, (info.size.width * scale).toInt()), maxOf(1, (info.size.height * scale).toInt()))
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
                Thumbnail(bitmap, format.drop(1).uppercase(Locale.ROOT))
            } catch (_: Exception) {
                Thumbnail(error = if (entry.size > MemeImporter.MAX_BYTES) R.string.qq_preview_too_large else R.string.qq_preview_failed)
            }
            if (!closed && !request.cancelled) cache.put(key, image)
            post(request) { onReady(image) }
        }
    }
    fun preview(entry: QqCacheImporter.Entry, onReady: (Preview) -> Unit): Request = submit { request ->
        val result = try {
            val bytes = bytes(entry) ?: error("Unreadable image")
            val format = FileUtils.detectExt(bytes.copyOfRange(0, minOf(16, bytes.size)))
            check(format.isNotEmpty())
            var dimensions = ""
            val drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
                dimensions = "${info.size.width} × ${info.size.height}"
                decoder.setTargetSampleSize(((maxOf(info.size.width, info.size.height) + 1023) / 1024).coerceAtLeast(1))
            }
            Preview(drawable, format.drop(1).uppercase(Locale.ROOT), dimensions)
        } catch (_: Exception) {
            Preview(error = if (entry.size > MemeImporter.MAX_BYTES) R.string.qq_preview_too_large else R.string.qq_preview_failed)
        }
        post(request) { onReady(result) }
    }
    override fun close() { closed = true; pool.shutdownNow(); cache.evictAll() }
}
