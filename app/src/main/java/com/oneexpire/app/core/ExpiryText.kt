package com.oneexpire.app.core

import android.content.Context
import androidx.annotation.ColorInt
import androidx.core.content.ContextCompat
import com.oneexpire.app.R
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

object ExpiryText {
    const val SOON_DAYS = 14

    /** Short form for lists: "Tomorrow", "12 days". */
    fun short(context: Context, daysLeft: Int): String = when {
        daysLeft < -1 -> context.resources.getQuantityString(R.plurals.days_ago, -daysLeft, -daysLeft)
        daysLeft == -1 -> context.getString(R.string.yesterday)
        daysLeft == 0 -> context.getString(R.string.today)
        daysLeft == 1 -> context.getString(R.string.tomorrow)
        else -> context.resources.getQuantityString(R.plurals.days, daysLeft, daysLeft)
    }

    /** Sentence form for notifications: "Expires in 3 days". */
    fun sentence(context: Context, daysLeft: Int): String = when {
        daysLeft < -1 -> context.resources.getQuantityString(R.plurals.expired_days_ago, -daysLeft, -daysLeft)
        daysLeft == -1 -> context.getString(R.string.expired_yesterday)
        daysLeft == 0 -> context.getString(R.string.expires_today)
        daysLeft == 1 -> context.getString(R.string.expires_tomorrow)
        else -> context.resources.getQuantityString(R.plurals.expires_in_days, daysLeft, daysLeft)
    }

    @ColorInt
    fun color(context: Context, daysLeft: Int): Int = ContextCompat.getColor(
        context,
        when {
            daysLeft <= 1 -> R.color.urgent
            daysLeft <= SOON_DAYS -> R.color.soon
            else -> R.color.text_secondary
        },
    )

    fun date(date: LocalDate): String = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
}
