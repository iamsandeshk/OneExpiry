package com.oneexpire.app.ui

import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.SearchView
import androidx.core.content.ContextCompat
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

/** A bottom tab. Tapping it again while it is open goes back to the top. */
interface Tab {
    fun scrollToTop()
}

/** Shared set-up for the tabs that are a header over a list. */
abstract class ListFragment : Fragment(), Tab {
    protected var binding: ScreenListBinding? = null
    protected val rows = RowAdapter()
    protected val repository by lazy { Repository(requireContext()) }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        ScreenListBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = checkNotNull(binding)
        b.list.setUpRows(rows)
        b.tools.root.setRecyclerView(b.list)
        b.list.setUpScrolling(underTabs = true)
        val space = resources.getDimensionPixelSize(R.dimen.bottom_bar_space)
        b.root.onInsets {
            b.root.updatePadding(left = it.left, top = it.top, right = it.right)
            b.list.keepAbove(it.bottom + space)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            // Restarts on every return to the screen, which also refreshes "days left".
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { observe(b) }
        }
    }

    override fun scrollToTop() {
        val b = binding ?: return
        b.list.smoothScrollToPosition(0)
        b.bar.appBar.setExpanded(true, true)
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
    private val canNotify = MutableStateFlow(true)
    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        canNotify.value = granted
        // Android stops showing the prompt after two refusals; settings is the only way then.
        if (!granted && !shouldShowRequestPermissionRationale(checkNotNull(AppPermission.NOTIFICATIONS.runtime))) {
            AppPermission.NOTIFICATIONS.openSettings(requireContext())
        }
    }

    override fun onResume() {
        super.onResume()
        canNotify.value = AppPermission.NOTIFICATIONS.granted(requireContext())
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val bar = checkNotNull(binding).bar
        bar.collapsing.title = getString(R.string.app_name)
        val toolbar = checkNotNull(binding).tools.toolbar
        toolbar.title = getString(R.string.app_name)
        toolbar.inflateMenu(R.menu.home)
        val item = toolbar.menu.findItem(R.id.action_search)
        item.setOnActionExpandListener(object : MenuItem.OnActionExpandListener {
            // The search field needs the solid header behind it, so the header stays while searching.
            override fun onMenuItemActionExpand(item: MenuItem) = true.also {
                bar.appBar.seslSetAllowStateToHide(false, true)
                bar.appBar.setExpanded(false, true)
            }

            override fun onMenuItemActionCollapse(item: MenuItem) = true.also {
                bar.appBar.seslSetAllowStateToHide(true, false)
            }
        })
        val search = item.actionView as SearchView
        search.queryHint = getString(R.string.search)
        search.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(q: String) = false.also { search.clearFocus() }
            override fun onQueryTextChange(q: String) = true.also { query.value = q.trim() }
        })
    }

    override suspend fun observe(binding: ScreenListBinding) {
        combine(repository.items.observeActive(), repository.categories.observeAll(), query, canNotify) { items, categories, q, notify ->
            binding.bar.collapsing.seslSetSubtitle(headline(items))
            (if (notify) emptyList() else listOf(notificationTip())) + build(items, categories.associateBy { it.id }, q)
        }.collect { rows.submitList(it) }
    }

    private fun notificationTip() = Row.Entry(
        "tip", R.drawable.ic_bell, getString(R.string.tip_notifications), getString(R.string.tip_notifications_text),
        getString(R.string.allow), ContextCompat.getColor(requireContext(), R.color.brand),
    ) {
        val runtime = AppPermission.NOTIFICATIONS.runtime
        // Before Android 13 notifications have no prompt, only a settings switch.
        if (runtime != null && Build.VERSION.SDK_INT >= 33) ask.launch(runtime)
        else AppPermission.NOTIFICATIONS.openSettings(requireContext())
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
        val (expired, ahead) = shown.partition { it.daysLeft() < 0 }
        val (week, later) = ahead.partition { it.daysLeft() <= 7 }
        fun MutableList<Row>.section(title: Int, list: List<Item>) {
            if (list.isEmpty()) return
            add(Row.Header(getString(title)))
            list.mapTo(this) { itemRow(root, it, categories[it.categoryId], ::open) }
        }
        return buildList {
            section(R.string.section_expired, expired)
            section(R.string.section_week, week)
            section(R.string.section_upcoming, later)
        }
    }

    private fun open(item: Item) = startActivity(DetailActivity.intent(requireContext(), item.id))
}
