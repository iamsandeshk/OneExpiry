package com.oneexpire.app.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.GridLayout
import android.widget.ImageView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import com.oneexpire.app.R
import com.oneexpire.app.core.ExpiryText
import com.oneexpire.app.core.Icons
import com.oneexpire.app.data.Category
import com.oneexpire.app.databinding.DialogCategoryBinding
import com.oneexpire.app.databinding.ScreenListBinding
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class CategoriesFragment : ListFragment() {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val bar = checkNotNull(binding).bar
        bar.collapsing.title = getString(R.string.tab_categories)
        checkNotNull(binding).tools.toolbar.title = getString(R.string.tab_categories)
    }

    override suspend fun observe(binding: ScreenListBinding) {
        combine(
            repository.categories.observeAll(), repository.items.observeActive(), repository.items.observeFinished(),
        ) { categories, items, finished ->
            val byCategory = items.groupBy { it.categoryId }
            buildList<Row> {
                add(Row.Header(resources.getQuantityString(R.plurals.items, items.size, items.size)))
                categories.mapTo(this) { category ->
                    val inside = byCategory[category.id].orEmpty()
                    val next = inside.firstOrNull { it.daysLeft() >= 0 }
                    val count = resources.getQuantityString(R.plurals.items, inside.size, inside.size)
                    Row.Entry(
                        "c:${category.id}", Icons.forCategory(category), category.name,
                        when {
                            inside.isEmpty() -> getString(R.string.no_items)
                            next == null -> count
                            else -> getString(R.string.next_item, count, next.name)
                        },
                        next?.let { ExpiryText.short(requireContext(), it.daysLeft()) },
                        next?.let { ExpiryText.color(requireContext(), it.daysLeft()) } ?: 0,
                    ) { startActivity(ItemListActivity.category(requireContext(), category.id)) }
                }
                add(Row.Entry("add", R.drawable.ic_plus, getString(R.string.add_category), null) { addCategory(categories) })
                add(Row.Header(getString(R.string.finished_items)))
                add(
                    Row.Entry(
                        "finished", R.drawable.ic_archive, getString(R.string.finished_items),
                        getString(R.string.finished_items_text), finished.size.toString(),
                        ContextCompat.getColor(requireContext(), R.color.text_secondary),
                    ) { startActivity(ItemListActivity.finished(requireContext())) },
                )
            }
        }.collect { rows.submitList(it) }
    }

    private fun addCategory(existing: List<Category>) = showCategoryDialog(requireActivity(), null) { name, icon ->
        // "Other" sits at 1000 so it stays last.
        val position = (existing.filter { it.position < 1000 }.maxOfOrNull { it.position } ?: 0) + 1
        viewLifecycleOwner.lifecycleScope.launch {
            repository.categories.insert(Category(name = name, icon = icon, position = position))
        }
    }
}

fun showCategoryDialog(activity: Activity, category: Category?, onSave: (name: String, icon: String) -> Unit) {
    val binding = DialogCategoryBinding.inflate(LayoutInflater.from(activity))
    var selected = category?.icon?.takeIf(Icons.CATEGORY::containsKey) ?: Icons.CATEGORY.keys.first()
    val views = LinkedHashMap<String, ImageView>()
    fun refresh() = views.forEach { (key, view) ->
        val on = key == selected
        view.isSelected = on
        view.backgroundTintList = if (on) ColorStateList.valueOf(ContextCompat.getColor(activity, R.color.brand)) else null
        view.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(activity, if (on) R.color.on_brand else R.color.text_primary))
    }
    Icons.CATEGORY.forEach { (key, icon) ->
        val view = ImageView(activity).apply {
            setImageResource(icon)
            setBackgroundResource(R.drawable.bg_tile)
            val pad = dp(12)
            setPadding(pad, pad, pad, pad)
            contentDescription = key
            setOnClickListener { selected = key; refresh() }
        }
        views[key] = view
        binding.icons.addView(view, GridLayout.LayoutParams().apply {
            width = view.dp(48); height = view.dp(48)
            val m = view.dp(4)
            setMargins(m, m, m, m)
        })
    }
    refresh()
    binding.name.setText(category?.name)
    val dialog = AlertDialog.Builder(activity)
        .setTitle(if (category == null) R.string.add_category else R.string.edit_category)
        .setView(binding.root)
        .setPositiveButton(R.string.save) { _, _ -> onSave(binding.name.text.toString().trim(), selected) }
        .setNegativeButton(R.string.cancel, null)
        .show()
    val save = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
    save.isEnabled = !category?.name.isNullOrBlank()
    binding.name.doAfterTextChanged { save.isEnabled = !it.isNullOrBlank() }
}
