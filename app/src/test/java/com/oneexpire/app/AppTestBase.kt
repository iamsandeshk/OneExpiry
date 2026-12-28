package com.oneexpire.app

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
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
import java.time.Duration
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

    /** Moves the test clock, and with it every animation and fling. */
    protected fun frame(ms: Long = 16) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    /** Moves a finger by [dy] pixels in [steps] frames, then waits [rest] ms for flings and snaps. */
    protected fun swipe(activity: Activity, dy: Float, steps: Int, rest: Long) {
        val view = activity.window.decorView
        val x = view.width / 2f
        val from = if (dy < 0) view.height * 0.8f else view.height * 0.45f
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, y: Float) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            view.dispatchTouchEvent(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, from)
        for (i in 1..steps) {
            frame()
            send(MotionEvent.ACTION_MOVE, from + dy * i / steps)
        }
        frame(8)
        send(MotionEvent.ACTION_UP, from + dy)
        repeat((rest / 16).toInt()) { frame() }
    }
}
