package com.oneexpire.app.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.oneexpire.app.R
import com.oneexpire.app.core.AlertPolicy
import com.oneexpire.app.core.ExpiryText
import com.oneexpire.app.core.Icons
import com.oneexpire.app.data.AlertStyle
import com.oneexpire.app.data.Item
import com.oneexpire.app.data.Prefs
import com.oneexpire.app.ui.AlarmActivity
import com.oneexpire.app.ui.DetailActivity

object Notifications {
    const val CHANNEL_STANDARD = "standard"
    const val CHANNEL_PRIORITY = "priority"
    const val CHANNEL_RING = "ring"

    private const val TAG_ITEM = "item"
    private const val TAG_RING = "ring"
    private const val RING_ID = 1
    private const val RING_TIMEOUT_MS = 60_000L
    private val VIBRATION = longArrayOf(0, 600, 400, 600, 400, 600, 1000)

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val standard = NotificationChannel(
            CHANNEL_STANDARD, context.getString(R.string.channel_standard), NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = context.getString(R.string.channel_standard_desc) }
        val priority = NotificationChannel(
            CHANNEL_PRIORITY, context.getString(R.string.channel_priority), NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.channel_priority_desc)
            enableVibration(true)
        }
        val ring = NotificationChannel(
            CHANNEL_RING, context.getString(R.string.channel_ring), NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.channel_ring_desc)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            enableVibration(true)
            vibrationPattern = VIBRATION
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannels(listOf(standard, priority, ring))
    }

    fun allowed(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED)

    /** One notification per item, plus a single ringing one covering everything that should ring. */
    fun post(context: Context, items: List<Item>) {
        val ringEnabled = Prefs(context).ringEnabled
        val byStyle = items.groupBy { AlertPolicy.effective(it.alertStyle, it.daysLeft(), ringEnabled) }
        byStyle.forEach { (style, group) -> group.forEach { postItem(context, it, style) } }
        byStyle[AlertStyle.RING]?.let { ring(context, it) }
    }

    @SuppressLint("MissingPermission") // Callers check allowed().
    private fun postItem(context: Context, item: Item, style: AlertStyle) {
        val channel = if (style == AlertStyle.STANDARD) CHANNEL_STANDARD else CHANNEL_PRIORITY
        val open = PendingIntent.getActivity(
            context, item.id.toInt(), DetailActivity.intent(context, item.id).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(Icons.forItem(item, null))
            .setColor(ContextCompat.getColor(context, R.color.brand))
            .setContentTitle(item.name)
            .setContentText("${ExpiryText.sentence(context, item.daysLeft())} · ${ExpiryText.date(item.expiry)}")
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(if (style == AlertStyle.STANDARD) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH)
            // The ringing notification already makes the noise for these.
            .setSilent(style == AlertStyle.RING)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.remind_tomorrow), ReminderReceiver.snoozeTomorrow(context, longArrayOf(item.id)))
            .addAction(0, context.getString(R.string.finished_action), ReminderReceiver.finish(context, item.id))
            .build()
        NotificationManagerCompat.from(context).notify(TAG_ITEM, item.id.toInt(), notification)
    }

    @SuppressLint("MissingPermission")
    fun ring(context: Context, items: List<Item>, test: Boolean = false) {
        val soonest = items.minBy { it.expiryEpochDay }
        val ids = if (test) LongArray(0) else items.map { it.id }.toLongArray()
        val title = if (items.size == 1) soonest.name else context.getString(R.string.and_more, soonest.name, items.size - 1)
        val screen = PendingIntent.getActivity(
            context, RING_ID, AlarmActivity.intent(context, ids, title, ExpiryText.sentence(context, soonest.daysLeft())),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = ReminderReceiver.stopRinging(context)
        val builder = NotificationCompat.Builder(context, CHANNEL_RING)
            .setSmallIcon(R.drawable.ic_bell_ring)
            .setColor(ContextCompat.getColor(context, R.color.urgent))
            .setContentTitle(title)
            .setContentText(ExpiryText.sentence(context, soonest.daysLeft()))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(screen)
            .setFullScreenIntent(screen, true)
            .setDeleteIntent(stop)
            .setOngoing(true)
            // Stops by itself; the quiet per-item notification stays behind.
            .setTimeoutAfter(RING_TIMEOUT_MS)
            .addAction(0, context.getString(R.string.stop), stop)
        if (!test) builder.addAction(0, context.getString(R.string.snooze_hour), ReminderReceiver.snoozeHour(context, ids))
        // INSISTENT repeats the channel's alarm sound until the notification goes away.
        val notification = builder.build().apply { flags = flags or Notification.FLAG_INSISTENT }
        NotificationManagerCompat.from(context).notify(TAG_RING, RING_ID, notification)
    }

    fun stopRinging(context: Context) = NotificationManagerCompat.from(context).cancel(TAG_RING, RING_ID)

    fun cancelItem(context: Context, id: Long) = NotificationManagerCompat.from(context).cancel(TAG_ITEM, id.toInt())
}
