package com.oneexpire.app.core

import com.oneexpire.app.data.Item
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * Decides which items need a reminder and when the next one is.
 *
 * Only one system alarm is ever pending (for [nextFire]). When it goes off, everything in the
 * window since the last delivery is collected with [due], so reminders missed while the phone was
 * off are caught up on the next boot instead of being lost.
 */
class ReminderPlanner(
    private val leadDays: Set<Int>,
    private val time: LocalTime,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    private fun moments(item: Item): Sequence<Long> = sequence {
        for (days in leadDays) {
            val at = item.expiry.minusDays(days.toLong()).atTime(time).atZone(zone).toInstant().toEpochMilli()
            if (at > item.remindersFrom) yield(at)
        }
        item.snoozeUntil?.let { yield(it) }
    }

    /** Items with at least one reminder in the window (after, upTo]; each item appears once. */
    fun due(items: List<Item>, after: Long, upTo: Long): List<Item> =
        items.filter { item -> item.finishedAt == null && moments(item).any { it in (after + 1)..upTo } }

    fun nextFire(items: List<Item>, after: Long): Long? =
        items.asSequence().filter { it.finishedAt == null }.flatMap(::moments).filter { it > after }.minOrNull()

    /** All upcoming moments for one item, for display. */
    fun upcoming(item: Item, now: Long): List<Instant> =
        moments(item).filter { it > now }.sorted().map(Instant::ofEpochMilli).toList()
}
