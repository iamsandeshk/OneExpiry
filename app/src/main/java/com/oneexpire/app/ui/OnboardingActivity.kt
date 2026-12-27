package com.oneexpire.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.oneexpire.app.R
import com.oneexpire.app.core.ExpiryText
import com.oneexpire.app.data.CheckHabit
import com.oneexpire.app.databinding.ActivityOnboardingBinding
import com.oneexpire.app.databinding.PageOnboardingBinding
import com.oneexpire.app.databinding.RowItemBinding

class OnboardingActivity : BaseActivity() {
    private lateinit var binding: ActivityOnboardingBinding
    private val pages = Pages()
    private var requested: AppPermission? = null

    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // The prompt no longer appears after two refusals; settings is the only way then.
        val permission = requested
        if (!granted && permission?.runtime != null && !shouldShowRequestPermissionRationale(permission.runtime)) {
            permission.openSettings(this)
        }
        pages.notifyItemChanged(PERMISSIONS)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOnboardingBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.padForBars(bottom = true)
        binding.pager.adapter = pages
        repeat(PAGES) {
            val dot = View(this).apply { setBackgroundResource(R.drawable.bg_button_primary) }
            binding.dots.addView(dot, LinearLayout.LayoutParams(dot.dp(8), dot.dp(8)).apply { marginEnd = dot.dp(4); marginStart = dot.dp(4) })
        }
        binding.pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) = showPosition(position)
        })
        showPosition(0)
        binding.next.setOnClickListener {
            if (binding.pager.currentItem < PAGES - 1) binding.pager.currentItem++ else done()
        }
        onBackPressedDispatcher.addCallback(this) {
            if (binding.pager.currentItem > 0) binding.pager.currentItem-- else finish()
        }
    }

    override fun onResume() {
        super.onResume()
        pages.notifyItemChanged(PERMISSIONS)
    }

    private fun showPosition(position: Int) {
        for (i in 0 until PAGES) binding.dots.getChildAt(i).alpha = if (i == position) 1f else 0.25f
        binding.next.setText(if (position == PAGES - 1) R.string.start else R.string.next)
    }

    private fun done() {
        prefs.onboardingDone = true
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private inner class Pages : RecyclerView.Adapter<Pages.Holder>() {
        inner class Holder(val page: PageOnboardingBinding) : RecyclerView.ViewHolder(page.root)

        override fun getItemCount() = PAGES
        override fun getItemViewType(position: Int) = position

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(PageOnboardingBinding.inflate(layoutInflater, parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val page = holder.page
            page.content.removeAllViews()
            when (position) {
                0 -> page.fill(R.string.ob1_title, R.string.ob1_text) {
                    demo(R.drawable.ic_milk, R.string.demo_milk, R.string.cat_groceries, 1)
                    demo(R.drawable.ic_pill, R.string.demo_medicine, R.string.cat_health, 12)
                    demo(R.drawable.ic_bike, R.string.demo_bike, R.string.cat_vehicle, 24)
                    demo(R.drawable.ic_passport, R.string.demo_passport, R.string.cat_documents, 320)
                }
                1 -> page.fill(R.string.ob2_title, R.string.ob2_text) {
                    row(R.drawable.ic_scan, getString(R.string.ob2_scan), getString(R.string.ob2_scan_text))
                    row(R.drawable.ic_receipt, getString(R.string.ob2_receipt), getString(R.string.ob2_receipt_text))
                    row(R.drawable.ic_bell_ring, getString(R.string.ob2_remind), getString(R.string.ob2_remind_text))
                }
                HABIT -> page.fill(R.string.ob3_title, R.string.ob3_text) {
                    HABITS.forEach { (habit, title, text) ->
                        val row = row(HABIT_ICONS.getValue(habit), getString(title), getString(text))
                        val on = prefs.checkHabit == habit
                        row.end.isVisible = false
                        row.root.isSelected = on
                        if (on) row.root.setCheckMark()
                        row.root.setOnClickListener {
                            prefs.checkHabit = habit
                            page.root.post { notifyItemChanged(HABIT) }
                        }
                    }
                }
                PERMISSIONS -> page.fill(R.string.ob4_title, R.string.ob4_text) {
                    AppPermission.entries.filter { it.applies && it != AppPermission.BATTERY }.forEach { permission ->
                        val granted = permission.granted(this@OnboardingActivity)
                        val row = row(
                            permission.icon, getString(permission.title), getString(permission.text),
                            getString(if (granted) R.string.allowed else R.string.allow),
                        )
                        row.end.setTextColor(getColor(if (granted) R.color.text_secondary else R.color.brand))
                        if (!granted) row.root.setOnClickListener { request(permission) }
                    }
                }
            }
        }

        private fun View.setCheckMark() {
            val check = ContextCompat.getDrawable(context, R.drawable.ic_check_circle)?.mutate() ?: return
            check.setTint(context.getColor(R.color.brand))
            val end = findViewById<android.widget.TextView>(R.id.end)
            end.isVisible = true
            end.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, check, null)
            contentDescription = null
        }

        private fun PageOnboardingBinding.fill(title: Int, text: Int, rows: LinearLayout.() -> Unit) {
            this.title.setText(title)
            subtitle.setText(text)
            content.rows()
            content.getChildAt(0).setBackgroundResource(R.drawable.bg_row_top)
            content.getChildAt(content.childCount - 1).setBackgroundResource(R.drawable.bg_row_bottom)
        }

        private fun LinearLayout.demo(@DrawableRes icon: Int, title: Int, category: Int, days: Int) {
            row(icon, getString(title), getString(category), ExpiryText.short(context, days))
                .end.setTextColor(ExpiryText.color(context, days))
        }

        private fun LinearLayout.row(@DrawableRes icon: Int, title: String, text: String, end: String? = null): RowItemBinding {
            val row = RowItemBinding.inflate(LayoutInflater.from(context), this, false)
            row.root.setBackgroundResource(R.drawable.bg_row_middle)
            row.icon.setImageResource(icon)
            row.title.text = title
            row.subtitle.text = text
            row.subtitle.maxLines = 2
            row.end.text = end
            row.end.isVisible = end != null
            addView(row.root)
            return row
        }
    }

    private fun request(permission: AppPermission) {
        requested = permission
        val runtime = permission.runtime
        // Before Android 13 notifications have no prompt, only a settings switch.
        if (runtime != null && !(permission == AppPermission.NOTIFICATIONS && android.os.Build.VERSION.SDK_INT < 33)) ask.launch(runtime)
        else permission.openSettings(this)
    }

    companion object {
        private const val HABIT = 2
        private const val PERMISSIONS = 3
        private const val PAGES = 4

        val HABITS = listOf(
            Triple(CheckHabit.DAILY, R.string.habit_daily, R.string.habit_daily_text),
            Triple(CheckHabit.WEEKLY, R.string.habit_weekly, R.string.habit_weekly_text),
            Triple(CheckHabit.RARELY, R.string.habit_rarely, R.string.habit_rarely_text),
        )
        private val HABIT_ICONS = mapOf(
            CheckHabit.DAILY to R.drawable.ic_check, CheckHabit.WEEKLY to R.drawable.ic_bell, CheckHabit.RARELY to R.drawable.ic_bell_ring,
        )
    }
}
