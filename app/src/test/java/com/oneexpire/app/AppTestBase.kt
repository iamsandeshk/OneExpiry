package com.oneexpire.app

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.oneexpire.app.data.AlertStyle
import com.oneexpire.app.data.AppDatabase
import com.oneexpire.app.data.Item
import com.oneexpire.app.data.Prefs
import com.oneexpire.app.data.Repository
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w392dp-h851dp-xhdpi")
abstract class AppTestBase {
    protected val app: Application get() = ApplicationProvider.getApplicationContext()
    protected val repository by lazy { Repository(app) }
    protected val prefs by lazy { Prefs(app) }
    protected val notifications: NotificationManager get() = app.getSystemService(NotificationManager::class.java)
    protected val alarms: AlarmManager get() = app.getSystemService(AlarmManager::class.java)

    @Before fun allowEverything() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        // The delivery the app runs on every start would otherwise race with the test.
        runBlocking { (app as App).scope.coroutineContext.job.children.forEach { it.join() } }
    }

    /** The database is a process-wide singleton, but every test gets a fresh app. */
    @After fun closeDatabase() {
        settle(200)
        val field = AppDatabase::class.java.getDeclaredField("instance").apply { isAccessible = true }
        (field.get(null) as AppDatabase?)?.close()
        field.set(null, null)
    }

    protected fun item(name: String, days: Long, category: Long = AppDatabase.CAT_GROCERIES, style: AlertStyle = AlertStyle.PRIORITY) =
        Item(name = name, categoryId = category, expiryEpochDay = LocalDate.now().plusDays(days).toEpochDay(), alertStyle = style)

    /** Lets background work and the main thread take turns. */
    protected fun settle(ms: Long = 600) {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }
}
