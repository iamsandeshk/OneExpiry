package com.oneexpire.app

import android.app.Notification
import android.content.Intent
import com.oneexpire.app.data.AlertStyle
import com.oneexpire.app.data.AppDatabase
import com.oneexpire.app.data.Backup
import com.oneexpire.app.data.Category
import com.oneexpire.app.reminders.Notifications
import com.oneexpire.app.reminders.ReminderReceiver
import com.oneexpire.app.reminders.ReminderScheduler
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class ReminderFlowTest : AppTestBase() {
    private val dayMs = 86_400_000L

    /** Stores an item as if it had been added long ago, with the last delivery [ago] in the past. */
    private fun store(days: Long, style: AlertStyle, ago: Long = 2 * dayMs): Long = runBlocking {
        val id = repository.items.insert(item("Milk", days, style = style).copy(remindersFrom = 1))
        prefs.lastDelivery = System.currentTimeMillis() - ago
        id
    }

    private fun deliver() = runBlocking { ReminderScheduler.deliverAndSchedule(app) }
    private fun posted() = notifications.activeNotifications.map { it.notification }

    @Test fun savingAnItemArmsAnAlarmForAWeekBefore() {
        runBlocking { repository.save(item("Milk", 20)) }
        val expected = LocalDate.now().plusDays(13).atTime(LocalTime.of(9, 0)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals(expected, shadowOf(alarms).scheduledAlarms.single().triggerAtMs)
        assertTrue(posted().isEmpty())
    }

    @Test fun missedReminderIsDeliveredOnceAfterReboot() {
        store(days = 2, style = AlertStyle.PRIORITY)
        ReminderReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        settle()
        val n = posted().single()
        assertEquals("Milk", n.extras.getString(Notification.EXTRA_TITLE))
        assertTrue(n.extras.getString(Notification.EXTRA_TEXT)!!.startsWith("Expires in 2 days"))
        assertEquals(Notifications.CHANNEL_PRIORITY, n.channelId)
        notifications.cancelAll()
        deliver()
        assertTrue(posted().isEmpty())
        assertEquals(1, shadowOf(alarms).scheduledAlarms.size)
    }

    @Test fun ringItemsRingLikeAnAlarmAndLeaveANotificationBehind() {
        store(days = 2, style = AlertStyle.RING)
        deliver()
        val ring = posted().single { it.channelId == Notifications.CHANNEL_RING }
        assertTrue(ring.flags and Notification.FLAG_INSISTENT != 0)
        assertNotNull(ring.fullScreenIntent)
        assertEquals(2, posted().size)
        ring.actions.first { it.title == app.getString(R.string.stop) }.actionIntent.send()
        settle()
        assertEquals(1, posted().size)
    }

    @Test fun ringingCanBeTurnedOff() {
        prefs.shared.edit().putBoolean("ring_enabled", false).commit()
        store(days = 2, style = AlertStyle.RING)
        deliver()
        assertEquals(Notifications.CHANNEL_PRIORITY, posted().single().channelId)
    }

    @Test fun snoozeSchedulesAnotherReminder() {
        val id = store(days = 2, style = AlertStyle.RING)
        deliver()
        posted().first { it.channelId == Notifications.CHANNEL_RING }.actions
            .first { it.title == app.getString(R.string.snooze_hour) }.actionIntent.send()
        settle()
        assertTrue(posted().isEmpty())
        val snoozed = runBlocking { repository.items.get(id)!!.snoozeUntil!! }
        assertTrue(snoozed > System.currentTimeMillis() + 3_500_000)
        assertTrue(shadowOf(alarms).scheduledAlarms.single().triggerAtMs <= snoozed)
    }

    @Test fun finishingFromTheNotificationStopsReminders() {
        val id = store(days = 2, style = AlertStyle.STANDARD)
        deliver()
        posted().single().actions.first { it.title == app.getString(R.string.finished_action) }.actionIntent.send()
        settle()
        assertTrue(posted().isEmpty())
        assertNotNull(runBlocking { repository.items.get(id)!!.finishedAt })
        assertTrue(shadowOf(alarms).scheduledAlarms.isEmpty())
    }

    @Test fun remindersWaitUntilNotificationsAreAllowed() {
        shadowOf(app).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        store(days = 2, style = AlertStyle.PRIORITY)
        deliver()
        assertTrue(posted().isEmpty())
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        deliver()
        assertEquals(1, posted().size)
    }

    @Test fun backupRoundTripAndRestoreIntoAnotherCategorySet() {
        val milk = item("Milk", 3).copy(id = 4, notes = "Line 1\nLine 2", photos = listOf("a.jpg"), purchaseEpochDay = 20000)
        val categories = AppDatabase.DEFAULTS + Category(20, "Pets", "paw", 9)
        val (items, restored) = Backup.decode(Backup.encode(listOf(milk), categories))
        assertEquals(milk.copy(remindersFrom = 0), items.single().copy(remindersFrom = 0))
        assertEquals(categories, restored)
        // A category missing from the file, and a photo name trying to leave the folder.
        val odd = Backup.decode(Backup.encode(listOf(milk.copy(categoryId = 99, photos = listOf("../../x.jpg"))), emptyList())).first.single()
        assertEquals(AppDatabase.CAT_OTHER, odd.categoryId)
        assertEquals(listOf("x.jpg"), odd.photos)
    }

    @Test fun deletingACategoryKeepsItsItems() = runBlocking {
        val id = repository.categories.insert(Category(name = "Pets", icon = "paw", position = 9))
        val itemId = repository.save(item("Dog food", 30, id))
        repository.deleteCategory(repository.categories.all().first { it.id == id })
        assertEquals(AppDatabase.CAT_OTHER, repository.items.get(itemId)!!.categoryId)
        assertNull(repository.categories.all().firstOrNull { it.id == id })
    }
}
