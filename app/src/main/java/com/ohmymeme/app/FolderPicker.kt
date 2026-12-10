// Archive modifications, ZEntrosein, 2026-12-10. GPL-3.0.
package com.ohmymeme.app

import android.content.Context
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.doAfterTextChanged

object FolderPicker {
    fun show(context: Context, labels: Map<Long, String>, selected: Long?, onPick: (Long?) -> Unit) {
        val options = listOf(null to context.getString(R.string.category_unassigned)) + labels.map { it.key to it.value }
        var picked = selected
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(20, 0, 20, 0) }
        val search = EditText(context).apply { hint = context.getString(R.string.folder_search); setSingleLine(true) }
        val list = ListView(context).apply { choiceMode = ListView.CHOICE_MODE_SINGLE }
        box.addView(search)
        box.addView(list, LinearLayout.LayoutParams(-1, (280 * context.resources.displayMetrics.density).toInt()))
        var filtered = options
        fun render() {
            filtered = options.filter { it.second.contains(search.text.toString().trim(), true) }
            list.adapter = ArrayAdapter(context, android.R.layout.simple_list_item_single_choice, filtered.map { it.second })
            filtered.forEachIndexed { index, pair -> list.setItemChecked(index, pair.first == picked) }
        }
        search.doAfterTextChanged { render() }
        list.setOnItemClickListener { _, _, index, _ -> picked = filtered[index].first }
        render()
        val dialog = AlertDialog.Builder(context).setTitle(R.string.category_choose).setView(box)
            .setPositiveButton(R.string.ok) { _, _ -> onPick(picked) }.setNegativeButton(R.string.cancel, null).create()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        dialog.show()
    }
}
