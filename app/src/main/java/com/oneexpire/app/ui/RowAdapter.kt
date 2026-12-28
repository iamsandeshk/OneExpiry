package com.oneexpire.app.ui

import android.graphics.Canvas
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.oneexpire.app.R
import com.oneexpire.app.core.ExpiryText
import com.oneexpire.app.core.Icons
import com.oneexpire.app.data.Category
import com.oneexpire.app.data.Item
import com.oneexpire.app.databinding.RowEmptyBinding
import com.oneexpire.app.databinding.RowHeaderBinding
import com.oneexpire.app.databinding.RowItemBinding

sealed interface Row {
    val key: String

    data class Header(val text: String) : Row {
        override val key get() = "h:$text"
    }

    data class Entry(
        override val key: String,
        @DrawableRes val icon: Int,
        val title: String,
        val subtitle: String?,
        val end: String? = null,
        val endColor: Int = 0,
        /** Not part of the content comparison below; identity is [key]. */
        val onClick: () -> Unit,
    ) : Row {
        fun sameContent(o: Entry) =
            icon == o.icon && title == o.title && subtitle == o.subtitle && end == o.end && endColor == o.endColor
    }

    data class Empty(
        @DrawableRes val icon: Int, val title: String, val text: String,
        val action: String? = null, val onClick: () -> Unit = {},
    ) : Row {
        override val key get() = "e:$title"
    }
}

/** Rounded One UI list: consecutive [Row.Entry] rows form one card. */
class RowAdapter : ListAdapter<Row, RecyclerView.ViewHolder>(Diff) {

    class Holder<B : Any>(val binding: B, view: View) : RecyclerView.ViewHolder(view)

    override fun getItemViewType(position: Int) = when (getItem(position)) {
        is Row.Header -> 0
        is Row.Entry -> 1
        is Row.Empty -> 2
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            0 -> RowHeaderBinding.inflate(inflater, parent, false).let { Holder(it, it.root) }
            1 -> RowItemBinding.inflate(inflater, parent, false).let { Holder(it, it.root) }
            else -> RowEmptyBinding.inflate(inflater, parent, false).let { Holder(it, it.root) }
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val binding = (holder as Holder<*>).binding
        when (val row = getItem(position)) {
            is Row.Header -> (binding as RowHeaderBinding).title.text = row.text
            is Row.Entry -> with(binding as RowItemBinding) {
                icon.setImageResource(row.icon)
                title.text = row.title
                subtitle.text = row.subtitle
                subtitle.isVisible = !row.subtitle.isNullOrEmpty()
                end.text = row.end
                end.isVisible = row.end != null
                if (row.endColor != 0) end.setTextColor(row.endColor)
                root.setOnClickListener { row.onClick() }
                root.setBackgroundResource(background(position))
            }
            is Row.Empty -> with(binding as RowEmptyBinding) {
                icon.setImageResource(row.icon)
                title.text = row.title
                subtitle.text = row.text
                action.isVisible = row.action != null
                action.text = row.action
                action.setOnClickListener { row.onClick() }
            }
        }
    }

    private fun isEntry(position: Int) = position in 0 until itemCount && getItem(position) is Row.Entry

    fun hasDivider(position: Int) = isEntry(position) && isEntry(position + 1)

    private fun background(position: Int): Int {
        val above = isEntry(position - 1)
        val below = isEntry(position + 1)
        return when {
            above && below -> R.drawable.bg_row_middle
            above -> R.drawable.bg_row_bottom
            below -> R.drawable.bg_row_top
            else -> R.drawable.bg_row_single
        }
    }

    // Corners depend on neighbours, which DiffUtil does not know about.
    override fun onCurrentListChanged(previousList: List<Row>, currentList: List<Row>) =
        notifyItemRangeChanged(0, itemCount, Unit)

    private object Diff : DiffUtil.ItemCallback<Row>() {
        override fun areItemsTheSame(a: Row, b: Row) = a.javaClass == b.javaClass && a.key == b.key
        override fun areContentsTheSame(a: Row, b: Row) =
            if (a is Row.Entry && b is Row.Entry) a.sameContent(b) else a == b
    }
}

/** Hairlines between rows of the same card, starting after the icon. */
private class RowDivider(private val adapter: RowAdapter, list: RecyclerView) : RecyclerView.ItemDecoration() {
    private val line = checkNotNull(ContextCompat.getDrawable(list.context, R.drawable.divider_row))
    private val start = list.dp(76)
    private val end = list.dp(18)

    override fun onDrawOver(c: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val rtl = parent.layoutDirection == View.LAYOUT_DIRECTION_RTL
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            if (!adapter.hasDivider(parent.getChildAdapterPosition(child))) continue
            val y = child.bottom + child.translationY.toInt()
            line.setBounds(child.left + if (rtl) end else start, y - line.intrinsicHeight, child.right - if (rtl) start else end, y)
            line.draw(c)
        }
    }
}

fun RecyclerView.setUpRows(adapter: RowAdapter) {
    layoutManager = LinearLayoutManager(context)
    this.adapter = adapter
    itemAnimator = null
    addItemDecoration(RowDivider(adapter, this))
}

/** Ends the list, and floats its back-to-top button, above whatever covers the bottom [space] pixels. */
fun RecyclerView.keepAbove(space: Int) {
    updatePadding(bottom = space)
    seslSetGoToTopBottomPadding(space)
}

/** One UI scrolling: content fades out at the edges, and a button jumps back to the top. */
fun RecyclerView.setUpScrolling(underTabs: Boolean = false) {
    seslSetFadingEdgeEnabled(true, underTabs)
    // Lists start below the header, where SESL skips the top fade unless told otherwise.
    seslSetAllowTopFadingEdgeWithoutEdgeToEdge(true)
    seslSetGoToTopEnabled(true)
}

fun itemRow(view: View, item: Item, category: Category?, onClick: (Item) -> Unit): Row.Entry {
    val context = view.context
    val finished = item.finishedAt
    if (finished != null) {
        val date = java.time.Instant.ofEpochMilli(finished).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        return Row.Entry(
            "i:${item.id}", Icons.forItem(item, category), item.name,
            context.getString(R.string.finished_on, ExpiryText.date(date)),
        ) { onClick(item) }
    }
    val days = item.daysLeft()
    return Row.Entry(
        "i:${item.id}", Icons.forItem(item, category), item.name, category?.name,
        ExpiryText.short(context, days), ExpiryText.color(context, days),
    ) { onClick(item) }
}
