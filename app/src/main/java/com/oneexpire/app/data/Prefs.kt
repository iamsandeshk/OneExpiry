package com.oneexpire.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import java.time.LocalTime
import androidx.core.content.edit

/** Typed access to the same SharedPreferences the settings screen writes to. */
class Prefs(context: Context) {
    val shared: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)

    var onboardingDone: Boolean
        get() = shared.getBoolean("onboarding_done", false)
        set(v) = shared.edit { putBoolean("onboarding_done", v) }

    /** Minutes after midnight. */
    var reminderMinutes: Int
        get() = shared.getInt(KEY_TIME, 9 * 60)
        set(v) = shared.edit { putInt(KEY_TIME, v) }

    val reminderTime: LocalTime get() = LocalTime.of(reminderMinutes / 60, reminderMinutes % 60)

    /** Days before expiry on which to remind. A week, 3 days and 1 day unless changed. */
    val leadDays: Set<Int>
        get() = LEAD_DAYS.filter { (days, on) -> shared.getBoolean(leadKey(days), on) }.keys

    var checkHabit: CheckHabit
        get() = enumOr(KEY_HABIT, CheckHabit.WEEKLY)
        set(v) = shared.edit { putString(KEY_HABIT, v.name) }

    val ringEnabled: Boolean get() = shared.getBoolean(KEY_RING, true)

    /** "auto", "dmy" or "mdy". */
    val dateOrder: String get() = shared.getString(KEY_DATE_ORDER, "auto") ?: "auto"

    val theme: String get() = shared.getString(KEY_THEME, "system") ?: "system"

    /** Everything due up to this instant has been delivered. */
    var lastDelivery: Long
        get() = shared.getLong("last_delivery", 0L)
        set(v) = shared.edit { putLong("last_delivery", v) }

    private inline fun <reified T : Enum<T>> enumOr(key: String, default: T): T =
        shared.getString(key, null)?.let { v -> enumValues<T>().firstOrNull { it.name == v } } ?: default

    companion object {
        const val KEY_TIME = "reminder_minutes"
        const val KEY_HABIT = "check_habit"
        const val KEY_RING = "ring_enabled"
        const val KEY_DATE_ORDER = "date_order"
        const val KEY_THEME = "theme"

        /** Available lead times and whether each is on by default. */
        val LEAD_DAYS = linkedMapOf(30 to false, 7 to true, 3 to true, 1 to true, 0 to false)
        fun leadKey(days: Int) = "lead_$days"
    }
}
