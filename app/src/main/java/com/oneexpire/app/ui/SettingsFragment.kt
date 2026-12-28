package com.oneexpire.app.ui

import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.picker.app.SeslTimePickerDialog
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.oneui.floatingactioncontainer.FloatingToolbarLayout
import com.oneexpire.app.App
import com.oneexpire.app.BuildConfig
import com.oneexpire.app.R
import com.oneexpire.app.data.AppDatabase
import com.oneexpire.app.data.Backup
import com.oneexpire.app.data.Item
import com.oneexpire.app.data.Prefs
import com.oneexpire.app.databinding.FragmentSettingsBinding
import com.oneexpire.app.reminders.Notifications
import com.oneexpire.app.reminders.ReminderScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Calendar

class SettingsTabFragment : Fragment(), Tab {
    override fun scrollToTop() {
        childFragmentManager.fragments.filterIsInstance<SettingsFragment>().forEach { it.listView.smoothScrollToPosition(0) }
        view?.findViewById<AppBarLayout>(R.id.bar)?.setExpanded(true, true)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val binding = FragmentSettingsBinding.inflate(inflater, container, false)
        binding.bar.collapsing.title = getString(R.string.tab_settings)
        binding.tools.toolbar.title = getString(R.string.tab_settings)
        binding.root.onInsets { binding.root.updatePadding(left = it.left, top = it.top, right = it.right) }
        return binding.root
    }
}

class SettingsFragment : PreferenceFragmentCompat(), SharedPreferences.OnSharedPreferenceChangeListener {
    private val prefs by lazy { Prefs(requireContext()) }

    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) requested?.let { if (!shouldShowRequestPermissionRationale(it.runtime!!)) it.openSettings(requireContext()) }
        refresh()
    }
    private var requested: AppPermission? = null

    private val export = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) launchCatching(R.string.export_failed) {
            Backup.export(requireContext().applicationContext, uri)
            toast(getString(R.string.export_done))
        }
    }
    private val import = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) AlertDialog.Builder(requireContext())
            .setTitle(R.string.import_title)
            .setMessage(R.string.import_text)
            .setPositiveButton(R.string.import_action) { _, _ ->
                launchCatching(R.string.import_failed) {
                    val count = Backup.import(requireContext().applicationContext, uri)
                    toast(resources.getQuantityString(R.plurals.import_done, count, count))
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.settings, rootKey)
        click(Prefs.KEY_TIME) { pickTime() }
        click("sound") {
            startActivity(
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, Notifications.CHANNEL_RING),
            )
        }
        click("test") { testRing() }
        click("export") { export.launch("OneExpire-${LocalDate.now()}.zip") }
        click("import") { import.launch(arrayOf("application/zip", "application/octet-stream")) }
        click("licenses") {
            val text = resources.openRawResource(R.raw.licenses).bufferedReader().use { it.readText() }
            AlertDialog.Builder(requireContext()).setTitle(R.string.pref_licenses).setMessage(text)
                .setPositiveButton(R.string.close, null).show()
        }
        AppPermission.entries.forEach { permission ->
            findPreference<Preference>(permission.key)?.isVisible = permission.applies
            click(permission.key) { onPermission(permission) }
        }
        findPreference<Preference>("version")?.summary = BuildConfig.VERSION_NAME
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        listView.clipToPadding = false
        val space = resources.getDimensionPixelSize(R.dimen.bottom_bar_space)
        listView.setUpScrolling(underTabs = true)
        requireParentFragment().view?.findViewById<FloatingToolbarLayout>(R.id.tools)?.setRecyclerView(listView)
        // Not on the list itself: its edge fade listens for insets there.
        view.onInsets { listView.keepAbove(it.bottom + space) }
    }

    override fun onResume() {
        super.onResume()
        prefs.shared.registerOnSharedPreferenceChangeListener(this)
        refresh()
    }

    override fun onPause() {
        prefs.shared.unregisterOnSharedPreferenceChangeListener(this)
        super.onPause()
    }

    override fun onSharedPreferenceChanged(shared: SharedPreferences, key: String?) {
        if (key == null) return
        if (key == Prefs.KEY_THEME) App.applyTheme(prefs.theme)
        if (key == Prefs.KEY_TIME || key.startsWith("lead_")) {
            val app = requireContext().applicationContext as App
            app.scope.launch { ReminderScheduler.rescheduleAfterSettingsChange(app) }
        }
        if (key == Prefs.KEY_TIME) refresh()
    }

    private fun refresh() {
        val context = requireContext()
        val time = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, prefs.reminderTime.hour)
            set(Calendar.MINUTE, prefs.reminderTime.minute)
        }
        findPreference<Preference>(Prefs.KEY_TIME)?.summary = DateFormat.getTimeFormat(context).format(time.time)
        AppPermission.entries.forEach {
            findPreference<Preference>(it.key)?.setSummary(if (it.granted(context)) R.string.allowed else R.string.tap_to_allow)
        }
    }

    private fun pickTime() = SeslTimePickerDialog(
        requireContext(), { _, hour, minute -> prefs.reminderMinutes = hour * 60 + minute },
        prefs.reminderTime.hour, prefs.reminderTime.minute, DateFormat.is24HourFormat(requireContext()),
    ).show()

    private fun testRing() {
        if (!Notifications.allowed(requireContext())) return onPermission(AppPermission.NOTIFICATIONS)
        val sample = Item(
            name = getString(R.string.test_name), categoryId = AppDatabase.CAT_OTHER,
            expiryEpochDay = LocalDate.now().plusDays(1).toEpochDay(),
        )
        Notifications.ring(requireContext(), listOf(sample), test = true)
    }

    private fun onPermission(permission: AppPermission) {
        val runtime = permission.runtime
        val prompt = runtime != null && !permission.granted(requireContext()) &&
            !(permission == AppPermission.NOTIFICATIONS && Build.VERSION.SDK_INT < 33)
        if (prompt) {
            requested = permission
            ask.launch(runtime)
        } else permission.openSettings(requireContext())
    }

    private fun click(key: String, action: () -> Unit) {
        findPreference<Preference>(key)?.setOnPreferenceClickListener { action(); true }
    }

    private fun launchCatching(error: Int, block: suspend () -> Unit) {
        lifecycleScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                toast(getString(error))
            }
        }
    }

    private fun toast(text: String) = Toast.makeText(requireContext(), text, Toast.LENGTH_LONG).show()
}
