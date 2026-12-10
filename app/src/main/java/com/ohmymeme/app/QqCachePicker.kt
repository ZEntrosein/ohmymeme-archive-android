// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import android.app.AlertDialog
import android.graphics.drawable.AnimatedImageDrawable
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Date

internal class QqCachePicker(
    private val activity: AppCompatActivity,
    entries: List<QqCacheImporter.Entry>,
    private val onImport: (List<QqCacheImporter.Entry>) -> Unit,
    private val onExport: (List<QqCacheImporter.Entry>) -> Unit,
    reader: (String, Int) -> ByteArray? = { path, limit -> ShizukuBridge.readFile(path, limit) }
) : DefaultLifecycleObserver {
    private val selection = QqCacheSelection(entries)
    private val loader = QqCachePreviewLoader(reader)
    private lateinit var view: View
    internal lateinit var dialog: AlertDialog
        private set
    internal var previewDialog: AlertDialog? = null
        private set
    private var previewImage: ImageView? = null
    private val adapter = GridAdapter()
    private fun string(id: Int) = activity.getString(id)
    private fun modified(entry: QqCacheImporter.Entry): String = if (entry.modifiedAt <= 0) string(R.string.qq_time_unknown)
        else DateFormat.format("MM-dd HH:mm", Date(entry.modifiedAt * 1000)).toString()
    fun show() {
        view = activity.layoutInflater.inflate(R.layout.dialog_qq_import, null)
        val grid = view.findViewById<RecyclerView>(R.id.qq_grid)
        val layout = GridLayoutManager(activity, 2)
        grid.layoutManager = layout; grid.adapter = adapter
        grid.addOnLayoutChangeListener { _, l, _, r, _, _, _, _, _ ->
            val columns = ((r - l) / (110 * activity.resources.displayMetrics.density)).toInt().coerceIn(2, 6)
            if (layout.spanCount != columns) layout.spanCount = columns
        }
        val directory = view.findViewById<Spinner>(R.id.qq_directory)
        val directories = listOf(activity.getString(R.string.qq_all_caches, selection.entries.size)) + selection.directories.map { name ->
            "$name（${selection.entries.count { QqCacheImporter.dirLabel(it) == name }}）"
        }
        directory.adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, directories)
        directory.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            override fun onItemSelected(parent: AdapterView<*>?, child: View?, position: Int, id: Long) {
                selection.directory = if (position == 0) null else selection.directories[position - 1]
                render()
            }
        }
        view.findViewById<EditText>(R.id.qq_search).doAfterTextChanged { selection.query = it?.toString().orEmpty(); render() }
        view.findViewById<View>(R.id.qq_sel_all).setOnClickListener { selection.toggleVisible(); render() }
        dialog = AlertDialog.Builder(activity).setTitle(R.string.qq_import_title).setView(view)
            .setPositiveButton(R.string.qq_import_confirm, null)
            .setNeutralButton(R.string.qq_export_to, null)
            .setNegativeButton(R.string.cancel, null).create()
        dialog.setOnDismissListener {
            previewDialog?.dismiss()
            grid.adapter = null
            loader.close()
            activity.lifecycle.removeObserver(this)
        }
        dialog.show()
        size(dialog, .90f)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { deliver(onImport) }
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { deliver(onExport) }
        activity.lifecycle.addObserver(this)
        render()
    }
    private fun size(window: AlertDialog, height: Float?) {
        val parent = activity.window.decorView
        window.window?.apply {
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            val width = parent.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
            val availableHeight = parent.height.takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels
            setLayout((width * .96f).toInt(), height?.let { (availableHeight * it).toInt() } ?: ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }
    private fun deliver(action: (List<QqCacheImporter.Entry>) -> Unit) {
        val picked = selection.picked()
        if (picked.isEmpty()) { Toast.makeText(activity, R.string.qq_select_none, Toast.LENGTH_SHORT).show(); return }
        dialog.dismiss()
        action(picked)
    }
    private fun counters() {
        val visible = adapter.items
        view.findViewById<TextView>(R.id.qq_sel_count).text = activity.getString(R.string.qq_selected_visible, selection.checked.size, visible.size)
        view.findViewById<TextView>(R.id.qq_sel_all).setText(
            if (visible.isNotEmpty() && visible.all { it.path in selection.checked }) R.string.qq_clear_visible else R.string.qq_select_visible)
    }
    private fun render() {
        adapter.items = selection.visible()
        adapter.notifyDataSetChanged()
        view.findViewById<View>(R.id.qq_empty).visibility = if (adapter.items.isEmpty()) View.VISIBLE else View.GONE
        counters()
    }
    private fun toggle(entry: QqCacheImporter.Entry) { selection.toggle(entry); render() }
    private fun preview(entry: QqCacheImporter.Entry) {
        previewDialog?.dismiss()
        val content = activity.layoutInflater.inflate(R.layout.dialog_qq_preview, null)
        val image = content.findViewById<ImageView>(R.id.qq_preview_image)
        val density = activity.resources.displayMetrics.density
        val availableHeight = activity.window.decorView.height.takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels
        val imageHeight = minOf((availableHeight * .55f).toInt(), (availableHeight - 220 * density).toInt().coerceAtLeast((80 * density).toInt()))
        image.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, imageHeight)
        previewImage = image
        val info = content.findViewById<TextView>(R.id.qq_preview_info)
        val shown = AlertDialog.Builder(activity).setTitle(R.string.qq_preview_title).setView(content)
            .setPositiveButton(if (entry.path in selection.checked) R.string.qq_unselect_image else R.string.qq_select_image) { _, _ -> toggle(entry) }
            .setNegativeButton(R.string.close, null).create()
        previewDialog = shown
        shown.show(); size(shown, null)
        val request = loader.preview(entry) { result ->
            if (result.error != null) info.setText(result.error)
            else {
                image.setImageDrawable(result.drawable)
                if (activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) (result.drawable as? AnimatedImageDrawable)?.start()
                info.text = activity.getString(R.string.qq_preview_details, result.format, QqCacheImporter.formatSize(entry.size),
                    result.dimensions, modified(entry), entry.path.substringAfterLast('/'))
            }
        }
        shown.setOnDismissListener {
            request.cancel(); (image.drawable as? AnimatedImageDrawable)?.stop(); image.setImageDrawable(null)
            if (previewDialog === shown) { previewDialog = null; previewImage = null }
        }
    }
    override fun onStart(owner: LifecycleOwner) { (previewImage?.drawable as? AnimatedImageDrawable)?.start() }
    override fun onStop(owner: LifecycleOwner) { (previewImage?.drawable as? AnimatedImageDrawable)?.stop() }
    override fun onDestroy(owner: LifecycleOwner) { if (::dialog.isInitialized) dialog.dismiss() }
    private inner class Holder(item: View) : RecyclerView.ViewHolder(item) {
        val image: ImageView = item.findViewById(R.id.qq_thumbnail)
        val check: CheckBox = item.findViewById(R.id.qq_check)
        val format: TextView = item.findViewById(R.id.qq_format)
        val info: TextView = item.findViewById(R.id.qq_item_info)
        var request: QqCachePreviewLoader.Request? = null
    }
    private inner class GridAdapter : RecyclerView.Adapter<Holder>() {
        var items = emptyList<QqCacheImporter.Entry>()
        override fun getItemCount() = items.size
        override fun onCreateViewHolder(parent: ViewGroup, type: Int) = Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_qq_cache, parent, false))
        override fun onBindViewHolder(holder: Holder, position: Int) {
            val entry = items[position]
            holder.request?.cancel()
            holder.image.setImageResource(R.drawable.ic_photo)
            holder.format.text = ""
            holder.info.text = "${QqCacheImporter.formatSize(entry.size)}\n${modified(entry)}"
            holder.check.setOnCheckedChangeListener(null)
            holder.check.isChecked = entry.path in selection.checked
            holder.check.contentDescription = activity.getString(R.string.qq_choose_image, entry.path.substringAfterLast('/'))
            holder.check.setOnCheckedChangeListener { _, _ -> toggle(entry) }
            holder.itemView.setOnClickListener { preview(entry) }
            holder.itemView.setOnLongClickListener { toggle(entry); true }
            holder.request = loader.thumbnail(entry) { result ->
                if (result.bitmap != null) holder.image.setImageBitmap(result.bitmap)
                holder.format.text = result.format
                if (result.error != null) holder.info.setText(result.error)
            }
        }
        override fun onViewRecycled(holder: Holder) { holder.request?.cancel(); holder.image.setImageDrawable(null) }
    }
}
