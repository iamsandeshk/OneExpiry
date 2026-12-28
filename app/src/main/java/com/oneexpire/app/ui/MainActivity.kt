package com.oneexpire.app.ui

import android.animation.LayoutTransition
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.activity.addCallback
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.oneexpire.app.R
import com.oneexpire.app.databinding.ActivityMainBinding
import com.oneexpire.app.reminders.ReminderScheduler
import kotlinx.coroutines.launch
import com.google.android.material.R as MaterialR

class MainActivity : BaseActivity() {
    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!prefs.onboardingDone) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val basePadding = binding.bottom.paddingBottom
        val side = binding.bottom.paddingLeft
        binding.bottom.onInsets {
            binding.bottom.updatePadding(left = side + it.left, right = side + it.right, bottom = basePadding / 2 + it.bottom)
        }
        binding.nav.setOnItemSelectedListener { show(it.itemId); true }
        binding.nav.setOnItemReselectedListener {
            supportFragmentManager.fragments.filter { it.isVisible }.forEach { (it as? Tab)?.scrollToTop() }
        }
        // The bar glides to the centre as the add button leaves.
        binding.bottom.layoutTransition = LayoutTransition().apply {
            setDuration(200)
            listOf(LayoutTransition.APPEARING, LayoutTransition.CHANGE_DISAPPEARING).forEach { setStartDelay(it, 0) }
        }
        binding.add.setOnClickListener { startActivity(EditItemActivity.intent(this)) }
        show(savedInstanceState?.getInt(STATE_TAB) ?: R.id.tab_home)

        onBackPressedDispatcher.addCallback(this) {
            if (binding.nav.selectedItemId != R.id.tab_home) {
                binding.nav.selectedItemId = R.id.tab_home
            } else {
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
                isEnabled = true
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Picks up permissions granted in system settings.
        if (prefs.onboardingDone) lifecycleScope.launch { ReminderScheduler.deliverAndSchedule(applicationContext) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::binding.isInitialized) outState.putInt(STATE_TAB, binding.nav.selectedItemId)
    }

    private fun show(tab: Int) {
        val manager = supportFragmentManager
        val transaction = manager.beginTransaction().setReorderingAllowed(true)
        if (manager.fragments.isNotEmpty()) transaction.setCustomAnimations(R.anim.tab_enter, R.anim.tab_exit)
        val tag = if (tab == R.id.tab_categories) "categories" else if (tab == R.id.tab_settings) "settings" else "home"
        manager.fragments.forEach { if (it.tag != tag) transaction.hide(it) }
        val existing = manager.findFragmentByTag(tag)
        if (existing != null) transaction.show(existing) else transaction.add(R.id.container, create(tab), tag)
        transaction.commitNow()
        binding.add.isVisible = tab == R.id.tab_home
        boldLabel(tab)
    }

    /** SESL shows the same label whether or not a tab is selected, so its weight is set here. */
    private fun boldLabel(selected: Int) {
        for (tab in listOf(R.id.tab_home, R.id.tab_categories, R.id.tab_settings)) {
            val item = binding.nav.findViewById<View>(tab) ?: continue
            item.findViewById<TextView>(MaterialR.id.navigation_bar_item_small_label_view)?.typeface =
                Typeface.create("sec", if (tab == selected) Typeface.BOLD else Typeface.NORMAL)
            // The second label sits on top of the first and is never hidden again.
            item.findViewById<View>(MaterialR.id.navigation_bar_item_large_label_view)?.alpha = 0f
        }
    }

    private fun create(tab: Int): Fragment = when (tab) {
        R.id.tab_categories -> CategoriesFragment()
        R.id.tab_settings -> SettingsTabFragment()
        else -> HomeFragment()
    }

    private companion object {
        const val STATE_TAB = "tab"
    }
}
