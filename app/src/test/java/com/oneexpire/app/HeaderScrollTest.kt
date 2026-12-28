package com.oneexpire.app

import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.oneexpire.app.data.AppDatabase
import com.oneexpire.app.ui.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.annotation.GraphicsMode

/** Swipes with real touches: the big header must always come back when a page is pulled down at its top. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HeaderScrollTest : AppTestBase() {
    private fun check(items: Int, tab: Int) {
        prefs.onboardingDone = true
        runBlocking { repeat(items) { repository.save(item("Item $it", 30L + it, AppDatabase.CAT_OTHER)) } }
        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        settle()
        main.findViewById<BottomNavigationView>(R.id.nav).selectedItemId = tab
        frame(500)
        val bar = main.findViewById<AppBarLayout>(R.id.bar)
        val list = main.findViewById<RecyclerView>(if (tab == R.id.tab_settings) androidx.preference.R.id.recycler_view else R.id.list)
        val stuck = ArrayList<String>()
        for (up in listOf(3, 8, 25)) for (down in listOf(3, 8, 25)) for (rest in listOf(32L, 160L, 900L)) for (size in listOf(300f, 700f)) {
            bar.setExpanded(true, false)
            list.scrollToPosition(0)
            frame(500)
            swipe(main, -size, up, rest)
            var pulls = 0
            // Get back to the top of the page, then pull once more: that must open the header.
            while (pulls < 12 && list.canScrollVertically(-1)) { swipe(main, 350f, down, 900); pulls++ }
            swipe(main, 350f, down, 900)
            if (bar.top != 0) stuck += "up$up down$down rest$rest size$size: top=${bar.top}/${bar.height} pulls=$pulls"
        }
        assertEquals(emptyList<String>(), stuck)
    }

    @Test fun longList() = check(30, R.id.tab_home)
    @Test fun shortList() = check(5, R.id.tab_home)
    @Test fun categories() = check(5, R.id.tab_categories)
    @Test fun settings() = check(5, R.id.tab_settings)
}
