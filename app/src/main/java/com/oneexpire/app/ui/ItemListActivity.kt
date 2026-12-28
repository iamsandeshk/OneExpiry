package com.oneexpire.app.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import androidx.appcompat.app.AlertDialog
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.oneexpire.app.R
import com.oneexpire.app.core.Icons
import com.oneexpire.app.data.AppDatabase
import com.oneexpire.app.data.Category
import com.oneexpire.app.databinding.ScreenListBinding
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Items of one category, or everything that was finished. */
class ItemListActivity : BaseActivity() {
    private var category: Category? = null
    private val categoryId by lazy { intent.getLongExtra(EXTRA_CATEGORY, 0L) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ScreenListBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.tools.root.setRecyclerView(binding.list)
        setUpBar(binding.bar, binding.tools, if (categoryId == 0L) getString(R.string.finished_items) else "")
        val rows = RowAdapter()
        binding.list.setUpRows(rows)
        binding.list.setUpScrolling()
        binding.root.onInsets {
            binding.root.updatePadding(left = it.left, top = it.top, right = it.right)
            binding.list.updatePadding(top = binding.list.dp(8), bottom = it.bottom + binding.list.dp(24))
        }
        val source = if (categoryId == 0L) repository.items.observeFinished() else repository.items.observeActive()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(source, repository.categories.observeAll()) { items, categories ->
                    val byId = categories.associateBy { it.id }
                    if (categoryId != 0L && category != byId[categoryId]) {
                        category = byId[categoryId]
                        setBarTitle(binding.bar, binding.tools, category?.name.orEmpty())
                        invalidateOptionsMenu()
                    }
                    items.filter { categoryId == 0L || it.categoryId == categoryId }
                        .map { itemRow(binding.root, it, byId[it.categoryId]) { i -> startActivity(DetailActivity.intent(this@ItemListActivity, i.id)) } }
                        .ifEmpty { listOf(emptyRow()) }
                }.collect { rows.submitList(it) }
            }
        }
    }

    private fun emptyRow(): Row = if (categoryId == 0L) {
        Row.Empty(R.drawable.ic_archive, getString(R.string.empty_category_title), getString(R.string.empty_finished_text))
    } else {
        Row.Empty(
            Icons.forCategory(category), getString(R.string.empty_category_title), getString(R.string.empty_category_text),
            getString(R.string.add_item), ::addItem,
        )
    }

    private fun addItem() = startActivity(EditItemActivity.intent(this, categoryId = categoryId))

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        if (categoryId != 0L) menuInflater.inflate(R.menu.category, menu)
        // Items of deleted categories fall back to "Other", so it has to stay.
        menu.findItem(R.id.action_delete)?.isVisible = categoryId != AppDatabase.CAT_OTHER
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val current = category
        when (item.itemId) {
            R.id.action_add -> addItem()
            R.id.action_edit -> if (current != null) showCategoryDialog(this, current) { name, icon ->
                lifecycleScope.launch { repository.categories.update(current.copy(name = name, icon = icon)) }
            }
            R.id.action_delete -> if (current != null) AlertDialog.Builder(this)
                .setTitle(R.string.delete_category)
                .setMessage(R.string.delete_category_text)
                .setPositiveButton(R.string.delete) { _, _ ->
                    lifecycleScope.launch { repository.deleteCategory(current); finish() }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    companion object {
        private const val EXTRA_CATEGORY = "category"
        fun category(context: Context, id: Long) =
            Intent(context, ItemListActivity::class.java).putExtra(EXTRA_CATEGORY, id)
        fun finished(context: Context) = Intent(context, ItemListActivity::class.java)
    }
}
