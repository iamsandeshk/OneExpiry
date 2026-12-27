package com.oneexpire.app

import com.oneexpire.app.core.AlertPolicy
import com.oneexpire.app.core.DateParser
import com.oneexpire.app.core.LabelReader
import com.oneexpire.app.core.ReminderPlanner
import com.oneexpire.app.core.TextLine
import com.oneexpire.app.data.AlertStyle
import com.oneexpire.app.data.AppDatabase
import com.oneexpire.app.data.CheckHabit
import com.oneexpire.app.data.Item
import com.oneexpire.app.data.Usage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class CoreTest {
    private val today = LocalDate.of(2026, 12, 27)
    private fun parse(text: String, monthFirst: Boolean = false) = DateParser(monthFirst, today).findExpiry(text)
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    @Test fun numericDates() {
        assertEquals(d(2027, 3, 12), parse("EXP 12/03/2027"))
        assertEquals(d(2027, 12, 3), parse("EXP 12/03/2027", monthFirst = true))
        assertEquals(d(2027, 3, 25), parse("EXP 03/25/2027"))
        assertEquals(d(2027, 3, 12), parse("best before 12.03.27"))
        assertEquals(d(2027, 3, 12), parse("2027-03-12"))
        assertEquals(d(2027, 3, 12), parse("USE BY 12 03 27"))
        assertEquals(d(2027, 3, 12), parse("EXP12/03/27"))
    }

    @Test fun monthNamesAndMonthOnly() {
        assertEquals(d(2027, 3, 12), parse("BB 12 MAR 2027"))
        assertEquals(d(2027, 3, 12), parse("Exp: 12MAR27"))
        assertEquals(d(2027, 3, 12), parse("Best by March 12, 2027"))
        assertEquals(d(2027, 2, 28), parse("EXP FEB 2027"))
        assertEquals(d(2028, 2, 29), parse("EXP. 02/2028"))
        assertEquals(d(2028, 2, 29), parse("Expiry 02/28"))
    }

    @Test fun manufactureDateIsNotTheExpiry() {
        assertEquals(d(2027, 6, 1), parse("MFG 01/12/2026\nEXP 01/06/2027"))
        assertEquals(d(2027, 6, 1), parse("EXP 01/06/2027\nMFG 01/12/2026"))
        assertEquals(d(2027, 6, 1), parse("MFG DATE\nEXP DATE\n01/12/2026\n01/06/2027"))
        assertEquals(d(2027, 6, 1), parse("01/12/2026 01/06/2027"))
        assertNull(parse("MFG 01/12/2026"))
        assertNull(parse("PKD 05/11/2026 MRP 45.00"))
    }

    @Test fun passportSkipsBirthAndIssueDates() {
        assertEquals(d(2032, 8, 13), parse("Date of birth 04/05/1990 Date of issue 14/08/2022 Date of expiry 13/08/2032"))
    }

    @Test fun relativeShelfLife() {
        assertEquals(d(2027, 6, 1), parse("PKD 01/12/2026. Best before 6 months from packaging"))
        assertEquals(d(2027, 12, 20), parse("Invoice date 20/12/2026 warranty 1 year"))
    }

    @Test fun ocrMistakesAndNoise() {
        assertEquals(d(2027, 10, 10), parse("EXP 1O/1O/2027"))
        assertNull(parse("Batch 4471 Net 500 ml MRP 45.50"))
        assertNull(parse("EXP 45/13/2027"))
        assertNull(parse(""))
    }

    @Test fun expiredLabelStillReported() = assertEquals(d(2026, 11, 1), parse("EXP 01/11/2026"))

    @Test fun labelReaderSuggestsNameAndCategory() {
        val r = LabelReader(DateParser(false, today)).read(
            listOf(TextLine("NET WT 500 ML", 80), TextLine("FRESH MILK", 60), TextLine("EXP 02/01/2027", 20)),
        )
        assertEquals("Fresh Milk", r.name)
        assertEquals(AppDatabase.CAT_GROCERIES, r.categoryId)
        assertEquals(d(2027, 1, 2), r.expiry)
    }

    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(date: LocalDate, h: Int, m: Int = 0) = LocalDateTime.of(date, LocalTime.of(h, m)).atZone(zone).toInstant().toEpochMilli()
    private fun item(expiry: LocalDate, from: Long = 0, snooze: Long? = null, finished: Long? = null) =
        Item(1, "Milk", 1, expiry.toEpochDay(), remindersFrom = from, snoozeUntil = snooze, finishedAt = finished)

    private val planner = ReminderPlanner(setOf(7, 3, 1), LocalTime.of(9, 0), zone)

    @Test fun remindsAWeekThreeDaysAndOneDayBefore() {
        val item = item(d(2027, 1, 10))
        val times = planner.upcoming(item, at(d(2026, 12, 27), 0)).map { it.atZone(zone).toLocalDateTime() }
        assertEquals(listOf(3, 7, 9).map { LocalDateTime.of(2027, 1, it, 9, 0) }, times)
    }

    @Test fun dueWindowDeliversOnceAndCatchesUp() {
        val items = listOf(item(d(2027, 1, 10)))
        val fire = at(d(2027, 1, 3), 9)
        assertEquals(fire, planner.nextFire(items, at(d(2027, 1, 1), 0)))
        assertEquals(1, planner.due(items, fire - 1, fire).size)
        assertEquals(0, planner.due(items, fire, fire + 60_000).size)
        // Phone off for a week: two reminders missed, one notification.
        assertEquals(1, planner.due(items, at(d(2027, 1, 2), 0), at(d(2027, 1, 8), 12)).size)
        assertNull(planner.nextFire(items, at(d(2027, 1, 9), 9)))
    }

    @Test fun reminderMomentsBeforeTheItemWasAddedAreSkipped() {
        val added = at(d(2027, 1, 8), 12)
        val items = listOf(item(d(2027, 1, 10), from = added))
        assertEquals(0, planner.due(items, 0, added).size)
        assertEquals(at(d(2027, 1, 9), 9), planner.nextFire(items, added))
    }

    @Test fun snoozeFiresAndFinishedItemsAreSilent() {
        val snooze = at(d(2027, 1, 9), 14)
        assertEquals(snooze, planner.nextFire(listOf(item(d(2027, 1, 10), snooze = snooze)), at(d(2027, 1, 9), 10)))
        assertNull(planner.nextFire(listOf(item(d(2027, 1, 10), finished = 1)), 0))
    }

    @Test fun alertStyleFollowsUsageAndHabit() {
        assertEquals(AlertStyle.RING, AlertPolicy.suggest(Usage.DAILY, CheckHabit.DAILY))
        assertEquals(AlertStyle.RING, AlertPolicy.suggest(Usage.RARELY, CheckHabit.RARELY))
        assertEquals(AlertStyle.STANDARD, AlertPolicy.suggest(Usage.RARELY, CheckHabit.DAILY))
        assertEquals(AlertStyle.PRIORITY, AlertPolicy.effective(AlertStyle.RING, 7, true))
        assertEquals(AlertStyle.RING, AlertPolicy.effective(AlertStyle.RING, 3, true))
        assertEquals(AlertStyle.PRIORITY, AlertPolicy.effective(AlertStyle.RING, 1, false))
    }
}
