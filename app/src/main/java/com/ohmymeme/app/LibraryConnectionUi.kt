// Archive modifications, ZEntrosein, 2026-12-09 / 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import android.app.AlertDialog
import android.net.Uri
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.util.concurrent.Executors

class LibraryConnectionUi(private val activity: AppCompatActivity, private val onChanged: () -> Unit) {
    private val executor = Executors.newSingleThreadExecutor()
    private var busy = false
    private val folderPicker = activity.registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) connect(uri)
    }
    private val metadataPicker = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) readMetadata(uri)
    }

    fun bind() {
        activity.findViewById<TextView>(R.id.btn_link_library).setOnClickListener {
            if (!busy) folderPicker.launch(null)
        }
        activity.findViewById<TextView>(R.id.btn_import_metadata).setOnClickListener {
            if (!busy) {
                if (ExternalLibrary.root(activity) == null) showMessage(activity.getString(R.string.library_choose_first))
                else metadataPicker.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            }
        }
        activity.findViewById<TextView>(R.id.btn_unlink_library).setOnClickListener {
            if (!busy) AlertDialog.Builder(activity).setMessage(R.string.library_disconnect_message)
                .setPositiveButton(R.string.ok) { _, _ ->
                    ExternalLibrary.disconnect(activity); refresh(); onChanged()
                }.setNegativeButton(R.string.cancel, null).show()
        }
        refresh()
    }

    private fun refresh() {
        activity.findViewById<TextView>(R.id.tv_linked_library).text =
            ExternalLibrary.root(activity) ?: activity.getString(R.string.library_not_connected)
    }

    private fun connect(uri: Uri) {
        runTask(activity.getString(R.string.library_connecting)) { _, done ->
            ExternalLibrary.connect(activity, uri)
            activity.runOnUiThread { refresh(); onChanged() }
            done(activity.getString(R.string.library_connected))
        }
    }

    private fun readMetadata(uri: Uri) {
        runTask(activity.getString(R.string.library_reading)) { _, done ->
            val document = activity.contentResolver.openInputStream(uri)?.use { MetadataDocument.read(it) }
                ?: error(activity.getString(R.string.library_read_failed))
            done(null)
            activity.runOnUiThread { confirmImport(document) }
        }
    }

    private fun confirmImport(document: MetadataDocument) {
        if (activity.isDestroyed || activity.isFinishing) return
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, 0, pad, 0)
        }
        content.addView(TextView(activity).apply {
            text = activity.getString(R.string.library_import_summary,
                document.rows("memes").size, document.rows("chat_records").size,
                document.rows("collections").size, document.rows("tags").size)
        })
        val overwrite = CheckBox(activity).apply { setText(R.string.library_overwrite) }
        val verify = CheckBox(activity).apply { setText(R.string.library_verify_hash) }
        content.addView(overwrite)
        content.addView(verify)
        AlertDialog.Builder(activity).setTitle(R.string.library_import_title).setView(content)
            .setPositiveButton(R.string.ok) { _, _ -> import(document, overwrite.isChecked, verify.isChecked) }
            .setNegativeButton(R.string.cancel, null).show()
    }

    private fun import(document: MetadataDocument, overwrite: Boolean, verify: Boolean) {
        val root = ExternalLibrary.root(activity) ?: return
        runTask(activity.getString(R.string.library_checking)) { update, done ->
            val db = MemeDb.get(activity)
            val resolver = ExternalLibrary.Resolver(activity, root)
            val result = db.mergeMetadata(document, root, overwrite, { row, path ->
                val file = resolver.resolve(path)
                if (file == null) false
                else if (!verify) true
                else file.openInputStream().use { FileUtils.sha256(it) } == row.getString("file_hash")
            }, { count, total ->
                val phaseTotal = total / 2
                if (count <= phaseTotal) {
                    update(activity.getString(R.string.library_check_progress, count, phaseTotal, resolver.directoryCount))
                } else {
                    update(activity.getString(R.string.library_merge_progress, count - phaseTotal, phaseTotal))
                }
            })
            Thumbnailer.clearCaches()
            ThumbLoader.clear()
            activity.runOnUiThread { onChanged() }
            done(activity.getString(R.string.library_import_done, result.added, result.matched, result.missing,
                result.conflicts, result.hidden, result.chats))
        }
    }

    private fun runTask(title: String, task: ((String) -> Unit, (String?) -> Unit) -> Unit) {
        if (busy) return
        busy = true
        val status = TextView(activity).apply {
            text = title
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(ProgressBar(activity))
            addView(status)
        }
        val dialog = AlertDialog.Builder(activity).setTitle(R.string.library_section).setView(content)
            .setCancelable(false).show()
        var lastUpdate = 0L
        executor.execute {
            try {
                task({ message ->
                    val now = System.currentTimeMillis()
                    if (now - lastUpdate > 150) {
                        lastUpdate = now
                        activity.runOnUiThread { if (!activity.isDestroyed) status.text = message }
                    }
                }, { message ->
                    activity.runOnUiThread {
                        busy = false
                        if (!activity.isDestroyed) {
                            dialog.dismiss()
                            if (message != null) showMessage(message)
                        }
                    }
                })
            } catch (e: Exception) {
                activity.runOnUiThread {
                    busy = false
                    if (!activity.isDestroyed) {
                        dialog.dismiss()
                        showMessage(activity.getString(R.string.library_failed, e.message.orEmpty()))
                    }
                }
            }
        }
    }

    private fun showMessage(text: String) {
        if (!activity.isDestroyed && !activity.isFinishing) AlertDialog.Builder(activity)
            .setTitle(R.string.library_section).setMessage(text).setPositiveButton(R.string.ok, null).show()
    }

    fun close() { executor.shutdown() }
}
