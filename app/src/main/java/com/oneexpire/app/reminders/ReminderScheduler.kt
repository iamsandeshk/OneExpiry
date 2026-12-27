package com.oneexpire.app.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import com.oneexpire.app.core.ReminderPlanner
import com.oneexpire.app.data.AppDatabase
import com.oneexpire.app.data.Item
import com.oneexpire.app.data.Prefs
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object ReminderScheduler {
    private val mutex = Mutex()

    fun planner(prefs: Prefs) = ReminderPlanner(prefs.leadDays, prefs.reminderTime)

    /** Delivers everything that came due since last time, then arms the next alarm. */
    suspend fun deliverAndSchedule(context: Context) = mutex.withLock {
        val prefs = Prefs(context)
        val items = AppDatabase.get(context).items().active()
        val now = System.currentTimeMillis()
        // First run, or the clock was moved back.
        val last = prefs.lastDelivery.takeIf { it in 1..now } ?: now
        // Without permission the window is left open, so nothing is lost if it is granted later.
        if (Notifications.allowed(context)) {
            val due = planner(prefs).due(items, last, now)
            if (due.isNotEmpty()) Notifications.post(context, due)
            prefs.lastDelivery = now
        } else {
            prefs.lastDelivery = last
        }
        arm(context, planner(prefs), items, now)
    }

    /** After a schedule setting changed: earlier moments under the new setting must not fire late. */
    suspend fun rescheduleAfterSettingsChange(context: Context) = mutex.withLock {
        val prefs = Prefs(context)
        val now = System.currentTimeMillis()
        prefs.lastDelivery = now
        arm(context, planner(prefs), AppDatabase.get(context).items().active(), now)
    }

    fun canScheduleExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    private fun arm(context: Context, planner: ReminderPlanner, items: List<Item>, now: Long) {
        val manager = context.getSystemService(AlarmManager::class.java)
        val fire: PendingIntent = ReminderReceiver.fire(context)
        val at = planner.nextFire(items, now)
        if (at == null) {
            manager.cancel(fire)
        } else if (canScheduleExact(context)) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire)
        } else {
            // May arrive some minutes late, but still arrives.
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire)
        }
    }
}
