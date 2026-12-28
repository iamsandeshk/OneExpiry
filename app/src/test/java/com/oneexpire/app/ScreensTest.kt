package com.oneexpire.app

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.oneui.floatingactioncontainer.FloatingToolbarLayout
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.oneexpire.app.data.AlertStyle
import com.oneexpire.app.data.AppDatabase
import com.oneexpire.app.ui.AlarmActivity
import com.oneexpire.app.ui.DetailActivity
import com.oneexpire.app.ui.EditItemActivity
import com.oneexpire.app.ui.ItemListActivity
import com.oneexpire.app.ui.MainActivity
import com.oneexpire.app.ui.OnboardingActivity
import com.oneexpire.app.ui.ScanActivity
import kotlinx.coroutines.runBlocking
import com.google.android.material.R as MaterialR
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import kotlin.math.abs

/** Opens every screen for real and saves a picture of each to build/screens. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreensTest : AppTestBase() {
    private var suffix = "light"

    /** Renders on the (emulated) GPU, because edge fades and shadows are not drawn on a plain canvas. */
    private fun shoot(activity: Activity, name: String): Bitmap {
        settle()
        val view = activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        var result = -1
        PixelCopy.request(activity.window, bitmap, { result = it }, Handler(Looper.getMainLooper()))
        settle(200)
        assertEquals(PixelCopy.SUCCESS, result)
        val dir = File("build/screens").apply { mkdirs() }
        File(dir, "$name-$suffix.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    private inline fun <reified A : Activity> open(intent: Intent = Intent(app, A::class.java)): A =
        Robolectric.buildActivity(A::class.java, intent).setup().get().also { settle() }

    private fun sample() = runBlocking {
        repository.save(item("Milk", 1, style = AlertStyle.RING))
        repository.save(item("Medicines", 12, AppDatabase.CAT_HEALTH))
        repository.save(item("Bike insurance", 24, AppDatabase.CAT_VEHICLE).copy(
            notes = "Policy 4471, renew online", purchaseEpochDay = LocalDate.now().minusDays(341).toEpochDay()))
        repository.save(item("Phone warranty", 86, AppDatabase.CAT_ELECTRONICS))
        repository.save(item("Passport", 320, AppDatabase.CAT_DOCUMENTS))
        repository.save(item("Greek yogurt", -2))
    }

    private fun tour() {
        prefs.onboardingDone = true
        shoot(open<MainActivity>(), "home-empty")
        sample()
        val main = open<MainActivity>()
        shoot(main, "home")
        val nav = main.findViewById<BottomNavigationView>(R.id.nav)
        listOf(R.id.tab_home, R.id.tab_categories, R.id.tab_settings).forEach { assertTrue(nav.findViewById<View>(it).isShown) }
        val extra = (1..6).map { item("Item $it", 30L + it, AppDatabase.CAT_OTHER) }
        runBlocking { extra.forEach { repository.save(it) } }
        settle()
        val list = main.findViewById<RecyclerView>(R.id.list)
        main.findViewById<AppBarLayout>(R.id.bar).setExpanded(false, false)
        settle(100)
        list.scrollBy(0, 90)
        val shot = shoot(main, "home-scrolled")
        val at = IntArray(2).also(list::getLocationInWindow)
        // A card is cut by the header here: it must melt into the page, not end in a hard line.
        val page = main.getColor(R.color.window_bg)
        val edge = shot.getPixel(shot.width / 2, at[1] + 1)
        assertTrue("no fade at the top", abs(Color.blue(edge) - Color.blue(page)) <= 3)
        swipe(main, -700f, 12, 900)
        shoot(main, "home-floating")
        val tools = main.findViewById<FloatingToolbarLayout>(R.id.tools)
        assertEquals("pills show once the header is gone", 1f, tools.projectionView.alpha)
        repeat(6) { swipe(main, -700f, 8, 900) }
        shoot(main, "home-end")
        assertEquals(app.resources.getDimensionPixelSize(R.dimen.bottom_bar_space), list.seslGetGoToTopBottomPadding())
        assertEndIsReachable(main, list)
        repeat(8) { swipe(main, 350f, 8, 900) }
        assertEquals("no pills at the top", 0f, tools.projectionView.alpha)
        val search = tools.toolbar!!.menu.findItem(R.id.action_search)
        swipe(main, -700f, 12, 900)
        search.expandActionView()
        frame(900)
        shoot(main, "home-search")
        search.collapseActionView()
        frame(900)
        runBlocking { repository.items.all().filter { it.name.startsWith("Item ") }.forEach { repository.delete(it) } }
        nav.selectedItemId = R.id.tab_categories
        shoot(main, "categories")
        nav.selectedItemId = R.id.tab_settings
        shoot(main, "settings")
        swipe(main, -700f, 12, 900)
        shoot(main, "settings-floating")
        val bold = listOf(R.id.tab_home, R.id.tab_categories, R.id.tab_settings).filter {
            nav.findViewById<View>(it).findViewById<TextView>(MaterialR.id.navigation_bar_item_small_label_view).typeface.isBold
        }
        assertEquals(listOf(R.id.tab_settings), bold)
        val bike = runBlocking { repository.items.all().first { it.name.startsWith("Bike") } }
        val detail = open<DetailActivity>(DetailActivity.intent(app, bike.id))
        shoot(detail, "detail")
        swipe(detail, -300f, 12, 900)
        shoot(detail, "detail-floating")
        shoot(open<EditItemActivity>(EditItemActivity.intent(app)), "add")
        val edit = open<EditItemActivity>(EditItemActivity.intent(app, bike.id))
        shoot(edit, "edit")
        swipe(edit, -500f, 12, 900)
        shoot(edit, "edit-floating")
        shoot(open<ItemListActivity>(ItemListActivity.category(app, AppDatabase.CAT_GROCERIES)), "category")
        shoot(open<ItemListActivity>(ItemListActivity.finished(app)), "finished")
        shoot(open<ScanActivity>(), "scan")
        shoot(open<AlarmActivity>(AlarmActivity.intent(app, longArrayOf(1), "Milk", "Expires tomorrow")), "alarm")
        val onboarding = open<OnboardingActivity>()
        for (page in 0..3) {
            onboarding.findViewById<ViewPager2>(R.id.pager).setCurrentItem(page, false)
            shoot(onboarding, "onboarding-${page + 1}")
        }
    }

    /** The last row must come to rest above the floating tabs. */
    private fun assertEndIsReachable(main: Activity, list: RecyclerView) {
        val row = IntArray(2).also(list.getChildAt(list.childCount - 1)::getLocationInWindow)
        val tabs = IntArray(2).also(main.findViewById<View>(R.id.nav)::getLocationInWindow)
        assertEquals(list.adapter!!.itemCount - 1, list.getChildAdapterPosition(list.getChildAt(list.childCount - 1)))
        assertTrue("last row ends at ${row[1]}+${list.getChildAt(list.childCount - 1).height}, tabs at ${tabs[1]}",
            row[1] + list.getChildAt(list.childCount - 1).height <= tabs[1])
    }

    @Test fun everyScreenLight() = tour()

    @Test @Config(qualifiers = "+night")
    fun everyScreenDark() {
        suffix = "dark"
        tour()
    }

    @Test fun firstLaunchShowsOnboardingAndFinishingItOpensTheApp() {
        val main = open<MainActivity>()
        assertEquals(OnboardingActivity::class.java.name, shadowOf(main).nextStartedActivity.component!!.className)
        assertTrue(main.isFinishing)
        val onboarding = open<OnboardingActivity>()
        repeat(4) { onboarding.findViewById<View>(R.id.next).performClick(); settle(400) }
        assertTrue(prefs.onboardingDone)
        assertEquals(MainActivity::class.java.name, shadowOf(onboarding).nextStartedActivity.component!!.className)
    }

    @Test fun homeSaysWhenNotificationsAreOff() {
        prefs.onboardingDone = true
        shadowOf(app).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        sample()
        val main = open<MainActivity>()
        val found = ArrayList<View>()
        main.window.decorView.findViewsWithText(found, app.getString(R.string.tip_notifications), View.FIND_VIEWS_WITH_TEXT)
        assertEquals(1, found.size)
        shoot(main, "home-tip")
    }

    @Test fun addingAnItemByHand() {
        val edit = open<EditItemActivity>(EditItemActivity.intent(app))
        edit.findViewById<View>(R.id.save).performClick()
        settle()
        assertTrue(runBlocking { repository.items.all() }.isEmpty())
        val more = edit.findViewById<View>(R.id.more_section)
        assertFalse(more.isShown)
        edit.findViewById<View>(R.id.more).performClick()
        assertTrue(more.isShown)
        edit.findViewById<EditText>(R.id.name).setText("Paracetamol tablets")
        assertEquals("Healthcare", edit.findViewById<TextView>(R.id.category_value).text)
        edit.findViewById<View>(R.id.save).performClick()
        assertEquals(app.getString(R.string.error_date), edit.findViewById<TextView>(R.id.expiry_value).text)
        edit.findViewById<android.view.ViewGroup>(R.id.quick).getChildAt(1).performClick()
        edit.findViewById<android.view.ViewGroup>(R.id.usage).getChildAt(0).performClick()
        edit.findViewById<View>(R.id.save).performClick()
        settle()
        val saved = runBlocking { repository.items.all() }.single()
        assertEquals(LocalDate.now().plusMonths(1), saved.expiry)
        assertEquals(AlertStyle.RING, saved.alertStyle)
        assertEquals(AppDatabase.CAT_HEALTH, saved.categoryId)
        assertTrue(edit.isFinishing)
        assertTrue(shadowOf(alarms).scheduledAlarms.isNotEmpty())
    }

    @Test fun halfFilledFormSurvivesRecreation() {
        val controller = Robolectric.buildActivity(EditItemActivity::class.java, EditItemActivity.intent(app)).setup()
        settle()
        controller.get().findViewById<EditText>(R.id.name).setText("Milk")
        controller.get().findViewById<android.view.ViewGroup>(R.id.quick).getChildAt(0).performClick()
        val before = controller.get().findViewById<TextView>(R.id.expiry_value).text.toString()
        controller.recreate()
        settle()
        assertEquals("Milk", controller.get().findViewById<EditText>(R.id.name).text.toString())
        assertEquals(before, controller.get().findViewById<TextView>(R.id.expiry_value).text.toString())
    }
}
