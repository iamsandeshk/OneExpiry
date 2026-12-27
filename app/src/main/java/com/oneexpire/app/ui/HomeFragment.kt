package com.oneexpire.app.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.SearchView
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.oneexpire.app.R
import com.oneexpire.app.data.Category
import com.oneexpire.app.data.Item
import com.oneexpire.app.data.Repository
import com.oneexpire.app.databinding.ScreenListBinding
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Shared set-up for the tabs that are a header over a list. */
abstract class ListFragment : Fragment() {
    protected var binding: ScreenListBinding? = null
    protected val rows = RowAdapter()
    protected val repository by lazy { Repository(requireContext()) }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        ScreenListBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = checkNotNull(binding)
        b.list.setUpRows(rows)
        val space = resources.getDimensionPixelSize(R.dimen.bottom_bar_space)
        b.root.onInsets {
            b.root.updatePadding(left = it.left, top = it.top, right = it.right)
            b.list.updatePadding(bottom = it.bottom + space)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            // Restarts on every return to the screen, which also refreshes "days left".
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { observe(b) }
        }
    }

    protected abstract suspend fun observe(binding: ScreenListBinding)

    override fun onDestroyView() {
        binding?.list?.adapter = null
        binding = null
        super.onDestroyView()
    }
}

class HomeFragment : ListFragment() {
    private val query = MutableStateFlow("")

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val bar = checkNotNull(binding).bar
        bar.collapsing.title = getString(R.string.app_name)
        bar.toolbar.title = getString(R.string.app_name)
        bar.toolbar.inflateMenu(R.menu.home)
        val search = bar.toolbar.menu.findItem(R.id.action_search).actionView as SearchView
        search.queryHint = getString(R.string.search)
        search.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(q: String) = false.also { search.clearFocus() }
            override fun onQueryTextChange(q: String) = true.also { query.value = q.trim() }
        })
    }

    override suspend fun observe(binding: ScreenListBinding) {
        combine(repository.items.observeActive(), repository.categories.observeAll(), query) { items, categories, q ->
            binding.bar.collapsing.seslSetSubtitle(headline(items))
            build(items, categories.associateBy { it.id }, q)
        }.collect { rows.submitList(it) }
    }

    private fun headline(items: List<Item>): String {
        val week = items.count { it.daysLeft() in 0..7 }
        return when {
            items.isEmpty() -> ""
            week == 0 -> getString(R.string.home_nothing_soon)
            else -> resources.getQuantityString(R.plurals.home_this_week, week, week)
        }
    }

    private fun build(items: List<Item>, categories: Map<Long, Category>, q: String): List<Row> {
        val root = requireView()
        if (items.isEmpty()) {
            return listOf(
                Row.Empty(
                    R.drawable.ic_milk, getString(R.string.empty_home_title), getString(R.string.empty_home_text),
                    getString(R.string.add_first),
                ) { startActivity(EditItemActivity.intent(requireContext())) },
            )
        }
        val shown = items.filter { item ->
            q.isEmpty() || item.name.contains(q, true) || item.notes.contains(q, true) ||
                categories[item.categoryId]?.name?.contains(q, true) == true
        }
        if (shown.isEmpty()) {
            return listOf(Row.Empty(R.drawable.ic_search, getString(R.string.empty_search_title), getString(R.string.empty_search_text)))
        }
        val (expired, upcoming) = shown.partition { it.daysLeft() < 0 }
        fun MutableList<Row>.section(title: Int, list: List<Item>) {
            if (list.isEmpty()) return
            add(Row.Header(getString(title)))
            list.mapTo(this) { itemRow(root, it, categories[it.categoryId], ::open) }
        }
        return buildList {
            section(R.string.section_expired, expired)
            section(R.string.section_upcoming, upcoming)
        }
    }

    private fun open(item: Item) = startActivity(DetailActivity.intent(requireContext(), item.id))
}
