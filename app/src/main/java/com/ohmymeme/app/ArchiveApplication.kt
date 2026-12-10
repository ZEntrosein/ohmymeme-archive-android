// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import android.app.Application
import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

class ArchiveApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        @Suppress("DEPRECATION")
        val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                CrashReports.file(this).writeText(CrashReports.format(error, version, Build.VERSION.SDK_INT, thread.name))
            }
            previous?.uncaughtException(thread, error)
        }
    }
}

/** Local-only diagnostics; never read application configuration or send reports automatically. */
object CrashReports {
    fun file(context: Context): File = File(context.filesDir, "archive-crash.txt")
    fun pending(context: Context): Boolean = runCatching { file(context).isFile }.getOrDefault(false)
    fun read(context: Context): String = runCatching { file(context).bufferedReader().use { it.readText().take(32000) } }.getOrDefault("")
    fun clear(context: Context) { file(context).delete() }
    fun format(error: Throwable, version: String, sdk: Int, thread: String): String {
        val stack = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
            .replace(Regex("(?:content|file|https?)://[^\\s]+"), "[URI]")
        return "OhMyMeme Archive $version\nAndroid API $sdk\nThread: $thread\n\n$stack".take(32000)
    }
}
