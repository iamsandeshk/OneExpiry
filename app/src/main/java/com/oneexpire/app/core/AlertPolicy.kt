package com.oneexpire.app.core

import com.oneexpire.app.data.AlertStyle
import com.oneexpire.app.data.CheckHabit
import com.oneexpire.app.data.Usage

object AlertPolicy {
    /** Ringing a week ahead would be a nuisance; ring items only ring this close to expiry. */
    const val RING_WITHIN_DAYS = 3

    /**
     * Things used every day are missed the most when they run out, and people who seldom open the
     * app will not see the list, so either one is enough to raise the style.
     */
    fun suggest(usage: Usage, habit: CheckHabit): AlertStyle {
        val byUsage = when (usage) {
            Usage.DAILY -> AlertStyle.RING
            Usage.WEEKLY -> AlertStyle.PRIORITY
            Usage.RARELY -> AlertStyle.STANDARD
        }
        val byHabit = when (habit) {
            CheckHabit.DAILY -> AlertStyle.STANDARD
            CheckHabit.WEEKLY -> AlertStyle.PRIORITY
            CheckHabit.RARELY -> AlertStyle.RING
        }
        return maxOf(byUsage, byHabit)
    }

    /** The style to actually use for a reminder that fires [daysLeft] days before expiry. */
    fun effective(style: AlertStyle, daysLeft: Int, ringEnabled: Boolean): AlertStyle =
        if (style == AlertStyle.RING && (!ringEnabled || daysLeft > RING_WITHIN_DAYS)) AlertStyle.PRIORITY else style
}
