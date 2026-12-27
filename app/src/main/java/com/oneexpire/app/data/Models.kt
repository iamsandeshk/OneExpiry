package com.oneexpire.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.LocalDate

/** How often the owner uses the thing. Drives the suggested [AlertStyle]. */
enum class Usage { DAILY, WEEKLY, RARELY }

/** How often the owner opens the app. People who rarely look need louder alerts. */
enum class CheckHabit { DAILY, WEEKLY, RARELY }

enum class AlertStyle { STANDARD, PRIORITY, RING }

@Entity(tableName = "items")
data class Item(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val categoryId: Long,
    val expiryEpochDay: Long,
    val purchaseEpochDay: Long? = null,
    val notes: String = "",
    val usage: Usage = Usage.WEEKLY,
    val alertStyle: AlertStyle = AlertStyle.PRIORITY,
    /** File names inside the app's photo folder. */
    val photos: List<String> = emptyList(),
    /** Set once the item was used up, replaced or thrown away. */
    val finishedAt: Long? = null,
    val snoozeUntil: Long? = null,
    /** Reminders whose moment passed before this instant are never delivered. */
    val remindersFrom: Long = System.currentTimeMillis(),
) {
    val expiry: LocalDate get() = LocalDate.ofEpochDay(expiryEpochDay)
    val purchase: LocalDate? get() = purchaseEpochDay?.let(LocalDate::ofEpochDay)
    fun daysLeft(today: LocalDate = LocalDate.now()): Int = (expiryEpochDay - today.toEpochDay()).toInt()
}

@Entity(tableName = "categories")
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Key into [com.oneexpire.app.core.Icons]. */
    val icon: String,
    val position: Int = 0,
)
