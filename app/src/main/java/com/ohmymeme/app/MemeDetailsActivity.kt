// Archive modifications, ZEntrosein, 2026-12-09. Licensed under GPL-3.0.
package com.ohmymeme.app

import android.app.AlertDialog
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Bundle
import android.text.InputType
import android.text.format.Formatter
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import java.util.concurrent.Executors
import kotlin.math.max

class MemeDetailsActivity : AppCompatActivity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val previewExecutor = Executors.newSingleThreadExecutor()
    private var details: MemeDetails? = null
    private var baseline: MemeDetailsDraft? = null
    private var selectedTags = setOf<String>()
    private var selectedCollections = setOf<Long>()
    private var selectedCategory: Long? = null
    private var categoryLabels = mapOf<Long, String>()
    private var allTags = listOf<String>()
    private var collectionLabels = mapOf<Long, String>()
    private var ids = longArrayOf()
    private var position = 0
    private var generation = 0
    private var busy = false
    private var visible = false
    private lateinit var titleInput: EditText
    private lateinit var descriptionInput: EditText
    private lateinit var textInput: EditText
    private lateinit var preview: ImageView

    companion object {
        const val EXTRA_MEME_ID = "meme_id"
        const val EXTRA_MEME_IDS = "meme_ids"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_meme_details)
        titleInput = findViewById(R.id.details_title)
        descriptionInput = findViewById(R.id.details_description)
        textInput = findViewById(R.id.details_text)
        preview = findViewById(R.id.details_preview)
        val initialId = savedInstanceState?.getLong(EXTRA_MEME_ID)
            ?: intent.getLongExtra(EXTRA_MEME_ID, 0)
        ids = intent.getLongArrayExtra(EXTRA_MEME_IDS)?.filter { it > 0 }?.distinct()?.toLongArray()
            ?: longArrayOf(initialId)
        if (initialId !in ids) ids = longArrayOf(initialId)
        position = ids.indexOf(initialId)
        findViewById<View>(R.id.details_close).setOnClickListener { requestLeave { finish() } }
        findViewById<View>(R.id.details_save).setOnClickListener { save() }
        findViewById<View>(R.id.details_previous).setOnClickListener { navigate(-1) }
        findViewById<View>(R.id.details_next).setOnClickListener { navigate(1) }
        findViewById<View>(R.id.details_tags).setOnClickListener { editTags() }
        findViewById<View>(R.id.details_collections).setOnClickListener { editCollections() }
        findViewById<View>(R.id.details_category).setOnClickListener {
            FolderPicker.show(this, categoryLabels, selectedCategory) { selectedCategory = it; updateChoices() }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = requestLeave { finish() }
        })
        load(savedInstanceState)
    }

    private fun load(restored: Bundle? = null) {
        setBusy(true)
        details = null
        baseline = null
        val ticket = ++generation
        (preview.drawable as? AnimatedImageDrawable)?.stop()
        preview.setImageDrawable(null)
        findViewById<View>(R.id.details_preview_error).visibility = View.GONE
        executor.execute {
            try {
                val db = MemeDb.get(this)
                val loaded = checkNotNull(db.getMemeDetails(ids[position])) { getString(R.string.details_missing) }
                val tags = db.getAllTags()
                val labels = buildCollectionLabels(db.getCollections())
                val categories = FolderTree(db.folders(true).nodes()).labels()
                val category = db.externalCategory(loaded.meme.id)
                runOnUiThread {
                    if (isDestroyed || ticket != generation) return@runOnUiThread
                    details = loaded
                    allTags = tags
                    collectionLabels = labels
                    categoryLabels = categories
                    bind(loaded)
                    findViewById<TextView>(R.id.details_source_category).apply {
                        text = getString(R.string.library_category, category)
                        visibility = if (category.isEmpty()) View.GONE else View.VISIBLE
                    }
                    if (restored?.getBoolean("has_draft") == true) {
                        titleInput.setText(restored.getString("draft_title"))
                        descriptionInput.setText(restored.getString("draft_description"))
                        textInput.setText(restored.getString("draft_text"))
                        selectedTags = restored.getStringArrayList("draft_tags")?.toSet().orEmpty()
                        selectedCollections = restored.getLongArray("draft_collections")?.toSet().orEmpty()
                        selectedCategory = restored.getLong("draft_category").takeIf { it != 0L }
                        updateChoices()
                    }
                    setBusy(false)
                    loadPreview(loaded.meme, ticket)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (isDestroyed || ticket != generation) return@runOnUiThread
                    toast(e.message ?: getString(R.string.details_load_failed))
                    finish()
                }
            }
        }
    }

    private fun bind(value: MemeDetails) {
        baseline = MemeDetailsDraft.from(value)
        val draft = baseline!!
        titleInput.setText(draft.title)
        descriptionInput.setText(draft.description)
        textInput.setText(draft.imageText)
        selectedTags = draft.tags
        selectedCollections = draft.collectionIds
        selectedCategory = draft.categoryId
        findViewById<TextView>(R.id.details_filename).text = value.meme.filename
        findViewById<TextView>(R.id.details_file_info).text = getString(
            R.string.details_file_info, value.meme.width, value.meme.height,
            Formatter.formatFileSize(this, value.meme.fileSize), value.meme.mimeType,
            value.meme.createdAt, value.meme.updatedAt
        )
        findViewById<TextView>(R.id.details_ai_text).apply {
            visibility = if (value.aiDescription.isBlank() && value.aiOcrText.isBlank()) View.GONE else View.VISIBLE
            text = getString(R.string.details_ai_info, value.aiDescription, value.aiOcrText)
        }
        updateChoices()
    }

    private fun currentDraft() = MemeDetailsDraft(
        titleInput.text.toString(), descriptionInput.text.toString(), textInput.text.toString(),
        selectedTags, selectedCollections, selectedCategory
    )

    private fun updateChoices() {
        findViewById<Button>(R.id.details_category).text = selectedCategory?.let { categoryLabels[it] }
            ?: getString(R.string.category_unassigned)
        findViewById<Button>(R.id.details_tags).text = selectedTags.sorted().joinToString("、")
            .ifEmpty { getString(R.string.details_choose_tags) }
        findViewById<Button>(R.id.details_collections).text = selectedCollections
            .map { collectionLabels[it] ?: getString(R.string.details_deleted_collection) }.sorted()
            .joinToString("、").ifEmpty { getString(R.string.details_choose_collections) }
    }

    private fun setBusy(value: Boolean) {
        busy = value
        listOf(R.id.details_save, R.id.details_close, R.id.details_title, R.id.details_description,
            R.id.details_text, R.id.details_tags, R.id.details_collections, R.id.details_category).forEach {
            findViewById<View>(it).isEnabled = !value
        }
        findViewById<View>(R.id.details_previous).isEnabled = !value && position > 0
        findViewById<View>(R.id.details_next).isEnabled = !value && position < ids.lastIndex
        findViewById<TextView>(R.id.details_position).text = getString(R.string.details_position, position + 1, ids.size)
        findViewById<View>(R.id.details_progress).visibility = if (value) View.VISIBLE else View.GONE
    }

    private fun save(afterSuccess: (() -> Unit)? = null) {
        val current = details ?: return
        if (busy) return
        val draft = currentDraft()
        if (draft.title.isBlank()) {
            titleInput.error = getString(R.string.input_empty)
            titleInput.requestFocus()
            return
        }
        setBusy(true)
        executor.execute {
            try {
                val saved = MemeDb.get(this).saveMemeDetails(current.meme.id, draft)
                runOnUiThread {
                    if (isDestroyed) return@runOnUiThread
                    details = saved
                    bind(saved)
                    setResult(RESULT_OK)
                    setBusy(false)
                    toast(getString(R.string.details_saved))
                    afterSuccess?.invoke()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (isDestroyed) return@runOnUiThread
                    setBusy(false)
                    toast(getString(R.string.details_save_failed, e.message.orEmpty()))
                }
            }
        }
    }

    private fun requestLeave(action: () -> Unit) {
        if (busy) return
        if (baseline == null || currentDraft() == baseline) {
            action()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.details_unsaved_title)
            .setMessage(R.string.details_unsaved_message)
            .setPositiveButton(R.string.details_save) { _, _ -> save(action) }
            .setNegativeButton(R.string.details_discard) { _, _ -> action() }
            .setNeutralButton(R.string.cancel, null)
            .show()
    }

    private fun navigate(delta: Int) {
        val target = position + delta
        if (target !in ids.indices) return
        requestLeave {
            position = target
            load()
        }
    }

    private fun loadPreview(meme: Meme, ticket: Int) {
        previewExecutor.execute {
            val drawable = try {
                val file = Thumbnailer.findMemeFile(this, meme.filename)
                    ?: throw IllegalStateException("Missing image")
                val source = file.realFile?.let { ImageDecoder.createSource(it) }
                    ?: ImageDecoder.createSource(contentResolver, checkNotNull(file.uri))
                ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                    val scale = minOf(1.0, 1600.0 / max(info.size.width, info.size.height))
                    decoder.setTargetSize(max(1, (info.size.width * scale).toInt()), max(1, (info.size.height * scale).toInt()))
                }
            } catch (_: Exception) {
                null
            }
            runOnUiThread {
                if (isDestroyed || ticket != generation) return@runOnUiThread
                preview.setImageDrawable(drawable)
                findViewById<View>(R.id.details_preview_error).visibility = if (drawable == null) View.VISIBLE else View.GONE
                if (visible && ConfigStore.get(this).optBoolean("auto_play_gif", true)) {
                    (drawable as? AnimatedImageDrawable)?.start()
                }
            }
        }
    }

    private fun editTags() {
        val choices = (allTags + selectedTags).distinct().sorted().map { it to it }
        choose(R.string.details_tags_label, choices, selectedTags, true) {
            selectedTags = it
            updateChoices()
        }
    }

    private fun editCollections() {
        val choices = collectionLabels.map { it.key.toString() to it.value }
            .sortedWith { a, b -> NameSorter.compare(a.second, b.second) }
        choose(R.string.details_collections_label, choices, selectedCollections.map { it.toString() }.toSet(), false) {
            selectedCollections = it.map { value -> value.toLong() }.toSet()
            updateChoices()
        }
    }

    private fun choose(titleRes: Int, initial: List<Pair<String, String>>, selected: Set<String>,
                       allowNew: Boolean, onCommit: (Set<String>) -> Unit) {
        val options = initial.toMutableList()
        val picked = selected.toMutableSet()
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (20 * resources.displayMetrics.density).toInt()
            setPadding(padding, 0, padding, 0)
        }
        val search = EditText(this).apply {
            hint = getString(if (allowNew) R.string.details_search_tags else R.string.details_search_collections)
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        content.addView(search)
        val summary = TextView(this)
        val list = ListView(this).apply { choiceMode = ListView.CHOICE_MODE_MULTIPLE }
        content.addView(list, LinearLayout.LayoutParams(-1, (240 * resources.displayMetrics.density).toInt()))
        content.addView(summary)
        var filtered = options.toList()
        fun render() {
            val q = search.text.toString().trim()
            filtered = options.filter { q.isEmpty() || it.second.contains(q, ignoreCase = true) }
            list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_multiple_choice, filtered.map { it.second })
            filtered.forEachIndexed { index, entry -> list.setItemChecked(index, entry.first in picked) }
            summary.text = getString(R.string.details_selected_count, picked.size)
        }
        fun addTag() {
            val text = search.text.toString().trim()
            if (text.isNotEmpty()) {
                val existing = options.find { it.second.equals(text, ignoreCase = true) }
                val key = existing?.first ?: text.also { options.add(it to it) }
                picked.add(key)
                search.setText("")
                render()
            }
        }
        if (allowNew) {
            content.addView(Button(this).apply {
                setText(R.string.details_add_tag)
                setOnClickListener { addTag() }
            }, 1)
            search.setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_DONE) { addTag(); true } else false
            }
        }
        search.doAfterTextChanged { render() }
        list.setOnItemClickListener { _, _, index, _ ->
            val key = filtered[index].first
            if (!picked.add(key)) picked.remove(key)
            render()
        }
        render()
        AlertDialog.Builder(this).setTitle(titleRes).setView(content)
            .setPositiveButton(R.string.ok) { _, _ -> onCommit(picked.toSet()) }
            .setNegativeButton(R.string.cancel, null).show()
    }

    private fun buildCollectionLabels(collections: List<MemeDb.Collection>): Map<Long, String> {
        val byId = collections.associateBy { it.id }
        return collections.associate { collection ->
            val parts = mutableListOf<String>()
            val seen = mutableSetOf<Long>()
            var node: MemeDb.Collection? = collection
            while (node != null && seen.add(node.id)) {
                parts.add(node.name)
                node = byId[node.parentId]
            }
            collection.id to parts.asReversed().joinToString(" / ")
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putLong(EXTRA_MEME_ID, ids[position])
        if (details != null) {
            outState.putBoolean("has_draft", true)
            val draft = currentDraft()
            outState.putString("draft_title", draft.title)
            outState.putString("draft_description", draft.description)
            outState.putString("draft_text", draft.imageText)
            outState.putStringArrayList("draft_tags", ArrayList(draft.tags))
            outState.putLong("draft_category", draft.categoryId ?: 0L)
            outState.putLongArray("draft_collections", draft.collectionIds.toLongArray())
        }
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        visible = true
        if (::preview.isInitialized && ConfigStore.get(this).optBoolean("auto_play_gif", true)) {
            (preview.drawable as? AnimatedImageDrawable)?.start()
        }
    }

    override fun onStop() {
        visible = false
        (preview.drawable as? AnimatedImageDrawable)?.stop()
        super.onStop()
    }

    override fun onDestroy() {
        generation++
        executor.shutdown()
        previewExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
