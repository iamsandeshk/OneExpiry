package com.oneexpire.app

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.oneexpire.app.data.Prefs
import com.oneexpire.app.reminders.Notifications
import com.oneexpire.app.reminders.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class App : Application() {
    /** For work that must outlive the screen that started it. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        applyTheme(Prefs(this).theme)
        Notifications.createChannels(this)
        // Force-stopping an app clears its alarms, so make sure one is pending on every start.
        scope.launch { ReminderScheduler.deliverAndSchedule(this@App) }
    }

    companion object {
        fun applyTheme(value: String) = AppCompatDelegate.setDefaultNightMode(
            when (value) {
                "light" -> AppCompatDelegate.MODE_NIGHT_NO
                "dark" -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            },
        )
    }
}
