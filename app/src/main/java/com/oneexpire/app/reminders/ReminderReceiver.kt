package com.oneexpire.app.reminders

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.oneexpire.app.App
import com.oneexpire.app.data.AppDatabase
import com.oneexpire.app.data.Prefs
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** Alarm, notification actions, and system events (boot, clock change, app update). */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        (context.applicationContext as App).scope.launch {
            try {
                handle(context.applicationContext, intent)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handle(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_STOP -> Notifications.stopRinging(context)
            ACTION_SNOOZE_HOUR -> snooze(context, intent.ids(), System.currentTimeMillis() + HOUR_MS)
            ACTION_SNOOZE_TOMORROW -> snooze(context, intent.ids(), tomorrow(context))
            ACTION_FINISH -> {
                val dao = AppDatabase.get(context).items()
                intent.ids().forEach {
                    dao.setFinished(it, System.currentTimeMillis())
                    Notifications.cancelItem(context, it)
                }
                ReminderScheduler.deliverAndSchedule(context)
            }
            else -> ReminderScheduler.deliverAndSchedule(context)
        }
    }

    companion object {
        private const val ACTION_FIRE = "com.oneexpire.app.FIRE"
        private const val ACTION_STOP = "com.oneexpire.app.STOP"
        private const val ACTION_SNOOZE_HOUR = "com.oneexpire.app.SNOOZE_HOUR"
        private const val ACTION_SNOOZE_TOMORROW = "com.oneexpire.app.SNOOZE_TOMORROW"
        private const val ACTION_FINISH = "com.oneexpire.app.FINISH"
        private const val EXTRA_IDS = "ids"
        const val HOUR_MS = 3_600_000L

        private fun Intent.ids(): LongArray = getLongArrayExtra(EXTRA_IDS) ?: LongArray(0)

        private fun tomorrow(context: Context): Long =
            LocalDate.now().plusDays(1).atTime(Prefs(context).reminderTime).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

        suspend fun snooze(context: Context, ids: LongArray, until: Long) {
            Notifications.stopRinging(context)
            val dao = AppDatabase.get(context).items()
            ids.forEach {
                dao.setSnooze(it, until)
                Notifications.cancelItem(context, it)
            }
            ReminderScheduler.deliverAndSchedule(context)
        }

        private fun pending(context: Context, action: String, code: Int, ids: LongArray = LongArray(0)) =
            PendingIntent.getBroadcast(
                context, code,
                Intent(context, ReminderReceiver::class.java).setAction(action).putExtra(EXTRA_IDS, ids),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        fun fire(context: Context) = pending(context, ACTION_FIRE, 0)
        fun stopRinging(context: Context) = pending(context, ACTION_STOP, 0)
        fun snoozeHour(context: Context, ids: LongArray) = pending(context, ACTION_SNOOZE_HOUR, 0, ids)
        fun snoozeTomorrow(context: Context, ids: LongArray) = pending(context, ACTION_SNOOZE_TOMORROW, ids.first().toInt(), ids)
        fun finish(context: Context, id: Long) = pending(context, ACTION_FINISH, id.toInt(), longArrayOf(id))
    }
}
