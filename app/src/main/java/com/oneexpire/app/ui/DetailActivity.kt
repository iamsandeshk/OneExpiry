package com.oneexpire.app.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.snackbar.Snackbar
import com.oneexpire.app.R
import com.oneexpire.app.core.ExpiryText
import com.oneexpire.app.core.Icons
import com.oneexpire.app.data.AlertStyle
import com.oneexpire.app.data.Category
import com.oneexpire.app.data.Item
import com.oneexpire.app.data.Usage
import com.oneexpire.app.databinding.ActivityDetailBinding
import com.oneexpire.app.reminders.ReminderScheduler
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

class DetailActivity : BaseActivity() {
    private lateinit var binding: ActivityDetailBinding
    private var item: Item? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setUpBar(binding.bar, "")
        binding.root.onInsets {
            binding.root.updatePadding(left = it.left, top = it.top, right = it.right, bottom = it.bottom)
            binding.scroll.updatePadding(top = binding.scroll.dp(8), bottom = binding.scroll.dp(96))
        }
        val id = intent.getLongExtra(EXTRA_ID, 0L)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(repository.items.observe(id), repository.categories.observeAll()) { item, categories ->
                    item to categories.firstOrNull { it.id == item?.categoryId }
                }.collect { (item, category) ->
                    // Deleted here or from a notification.
                    if (item == null) finish() else render(item, category)
                }
            }
        }
        binding.finish.setOnClickListener { toggleFinished() }
        binding.renew.setOnClickListener { renew() }
    }

    private fun render(item: Item, category: Category?) = with(binding) {
        this@DetailActivity.item = item
        icon.setImageResource(Icons.forItem(item, category))
        name.text = item.name
        days.text = ExpiryText.sentence(this@DetailActivity, item.daysLeft())
        days.setTextColor(
            if (item.daysLeft() > ExpiryText.SOON_DAYS) getColor(R.color.text_primary)
            else ExpiryText.color(this@DetailActivity, item.daysLeft()),
        )
        this.category.text = category?.name
        expiry.text = ExpiryText.date(item.expiry)
        purchaseRow.isVisible = item.purchase != null
        purchase.text = item.purchase?.let(ExpiryText::date)
        usage.setText(
            when (item.usage) {
                Usage.DAILY -> R.string.usage_daily
                Usage.WEEKLY -> R.string.usage_weekly
                Usage.RARELY -> R.string.usage_rarely
            },
        )
        alert.setText(
            when (item.alertStyle) {
                AlertStyle.STANDARD -> R.string.alert_standard
                AlertStyle.PRIORITY -> R.string.alert_priority
                AlertStyle.RING -> R.string.alert_ring
            },
        )
        val next = ReminderScheduler.planner(prefs).upcoming(item, System.currentTimeMillis()).firstOrNull()
        reminderRow.isVisible = item.finishedAt == null
        reminder.text = next?.atZone(ZoneId.systemDefault())
            ?.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
            ?: getString(R.string.no_reminder)
        photosSection.isVisible = item.photos.isNotEmpty()
        photos.showPhotos(item.photos, null) { openPhoto(it) }
        notesSection.isVisible = item.notes.isNotBlank()
        notes.text = item.notes
        finish.setText(if (item.finishedAt == null) R.string.mark_finished else R.string.restore)
        renew.visibility = if (item.finishedAt == null) View.VISIBLE else View.GONE
    }

    private fun toggleFinished() {
        val current = item ?: return
        val finishing = current.finishedAt == null
        lifecycleScope.launch {
            repository.setFinished(current, finishing)
            if (finishing) Snackbar.make(binding.root, R.string.moved_finished, Snackbar.LENGTH_LONG)
                .setAnchorView(binding.bottom)
                .setAction(R.string.undo) { lifecycleScope.launch { repository.setFinished(current, false) } }
                .show()
        }
    }

    private fun renew() {
        val current = item ?: return
        // Renewing early extends the current term; renewing late starts from today.
        val from = maxOf(LocalDate.now(), current.expiry)
        val periods = listOf(
            R.string.renew_month to Period.ofMonths(1), R.string.renew_6_months to Period.ofMonths(6),
            R.string.renew_year to Period.ofYears(1),
        )
        val labels = periods.map { getString(it.first) } + getString(R.string.renew_pick)
        AlertDialog.Builder(this)
            .setTitle(R.string.renew_title)
            .setItems(labels.toTypedArray()) { _, which ->
                val period = periods.getOrNull(which)?.second
                if (period != null) renewTo(current, from.plus(period))
                else showDatePicker(this, from.plusYears(1)) { renewTo(current, it) }
            }
            .show()
    }

    private fun renewTo(current: Item, date: LocalDate) {
        lifecycleScope.launch {
            repository.save(current.copy(expiryEpochDay = date.toEpochDay()))
            Snackbar.make(binding.root, getString(R.string.renewed, ExpiryText.date(date)), Snackbar.LENGTH_LONG)
                .setAnchorView(binding.bottom).show()
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.detail, menu)
        return true
    }

    override fun onOptionsItemSelected(menuItem: MenuItem): Boolean {
        val current = item ?: return super.onOptionsItemSelected(menuItem)
        when (menuItem.itemId) {
            R.id.action_edit -> startActivity(EditItemActivity.intent(this, current.id))
            R.id.action_delete -> AlertDialog.Builder(this)
                .setTitle(getString(R.string.delete_item_title, current.name))
                .setMessage(R.string.delete_item_text)
                .setPositiveButton(R.string.delete) { _, _ -> lifecycleScope.launch { repository.delete(current) } }
                .setNegativeButton(R.string.cancel, null)
                .show()
            else -> return super.onOptionsItemSelected(menuItem)
        }
        return true
    }

    companion object {
        private const val EXTRA_ID = "id"
        fun intent(context: Context, id: Long): Intent =
            Intent(context, DetailActivity::class.java).putExtra(EXTRA_ID, id)
    }
}
