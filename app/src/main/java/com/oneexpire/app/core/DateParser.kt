package com.oneexpire.app.core

import java.time.DateTimeException
import java.time.LocalDate
import java.time.YearMonth

/**
 * Finds the expiry date in text recognised from a package, receipt or document.
 *
 * Handles numeric (12/03/2027, 2027-03-12, 12.03.27, 03/2027), month-name (12 MAR 2027,
 * MAR 12 2027, MAR 2027) and relative ("best before 6 months from manufacture") forms.
 */
class DateParser(
    private val monthFirst: Boolean,
    private val today: LocalDate = LocalDate.now(),
) {
    enum class Hint { EXPIRY, NONE, OTHER }

    data class Found(val date: LocalDate, val hint: Hint, val start: Int, val end: Int)

    fun findExpiry(raw: String): LocalDate? {
        val text = normalise(raw)
        val found = findAll(text)

        found.filter { it.hint == Hint.EXPIRY }.maxByOrNull { it.date }?.let { return it.date }

        // "Best before 9 months from manufacture" plus a manufacture date.
        RELATIVE.find(text)?.let { m ->
            val amount = m.groupValues[1].toLong()
            val made = found.filter { it.hint == Hint.OTHER }.minByOrNull { it.date }
                ?: found.filter { it.hint == Hint.NONE && !it.date.isAfter(today) }.maxByOrNull { it.date }
            if (made != null && amount in 1..600) {
                val unit = m.groupValues[2]
                return when {
                    unit.startsWith("D") -> made.date.plusDays(amount)
                    unit.startsWith("W") -> made.date.plusWeeks(amount)
                    unit.startsWith("M") -> made.date.plusMonths(amount)
                    else -> made.date.plusYears(amount)
                }
            }
        }

        // No label: packages print the manufacture date first, so the latest date is the expiry.
        // A lone past date is more likely a manufacture or print date, so it is not guessed.
        return found.filter { it.hint == Hint.NONE }.maxByOrNull { it.date }?.date?.takeIf { !it.isBefore(today) }
    }

    fun findAll(text: String): List<Found> {
        val spans = mutableListOf<Triple<LocalDate, Int, Int>>()
        fun add(range: IntRange, date: LocalDate?) {
            if (date == null || date.year !in today.year - 15..today.year + 50) return
            if (spans.any { range.first < it.third && it.second <= range.last }) return
            spans += Triple(date, range.first, range.last + 1)
        }

        // Most specific patterns first; later ones skip text that was already consumed.
        YMD.findAll(text).forEach { m -> add(m.range, date(m.int(1), m.int(2), m.int(3))) }
        DAY_MONTHNAME.findAll(text).forEach { m -> add(m.range, date(year(m.groupValues[3]), month(m.groupValues[2]), m.int(1))) }
        MONTHNAME_DAY.findAll(text).forEach { m -> add(m.range, date(year(m.groupValues[3]), month(m.groupValues[1]), m.int(2))) }
        NUMERIC.findAll(text).forEach { m -> add(m.range, numeric(m.int(1), m.int(2), year(m.groupValues[3]))) }
        MONTHNAME_YEAR.findAll(text).forEach { m -> add(m.range, endOfMonth(year(m.groupValues[2]), month(m.groupValues[1]))) }
        MONTH_YEAR.findAll(text).forEach { m -> add(m.range, endOfMonth(year(m.groupValues[2]), m.int(1))) }

        val ordered = spans.sortedBy { it.second }
        val hints = ordered.mapIndexed { i, (_, start, _) ->
            // Only look at text between the previous date and this one.
            val from = maxOf(if (i == 0) 0 else ordered[i - 1].third, start - 60)
            hintFor(text.substring(from, start))
        }
        return resolveColumns(text, ordered, hints)
    }

    /**
     * Labels are often printed as a block ("MFG / EXP") followed by the dates in the same order.
     * The nearest label then belongs to a later date, so pair them up by position instead.
     */
    private fun resolveColumns(
        text: String, spans: List<Triple<LocalDate, Int, Int>>, hints: List<Hint>,
    ): List<Found> {
        val result = hints.toMutableList()
        if (spans.size >= 2 && hints.drop(1).all { it == Hint.NONE }) {
            val head = text.substring(0, spans[0].second)
            val labels = (EXPIRY_WORDS.findAll(head).map { it.range.first to Hint.EXPIRY } +
                OTHER_WORDS.findAll(head).map { it.range.first to Hint.OTHER }).sortedBy { it.first }.map { it.second }.toList()
            if (labels.size == spans.size) labels.forEachIndexed { i, h -> result[i] = h }
        }
        return spans.mapIndexed { i, (date, start, end) -> Found(date, result[i], start, end) }
    }

    private fun hintFor(before: String): Hint {
        val exp = EXPIRY_WORDS.findAll(before).lastOrNull()?.range?.first ?: -1
        val other = OTHER_WORDS.findAll(before).lastOrNull()?.range?.first ?: -1
        return when {
            exp < 0 && other < 0 -> Hint.NONE
            exp > other -> Hint.EXPIRY
            else -> Hint.OTHER
        }
    }

    private fun numeric(a: Int, b: Int, year: Int): LocalDate? = when {
        a > 12 -> date(year, b, a)
        b > 12 -> date(year, a, b)
        monthFirst -> date(year, a, b)
        else -> date(year, b, a)
    }

    private fun date(year: Int, month: Int, day: Int): LocalDate? =
        try { LocalDate.of(year, month, day) } catch (_: DateTimeException) { null }

    /** Labels that only name a month are good through its last day. */
    private fun endOfMonth(year: Int, month: Int): LocalDate? =
        if (month in 1..12) YearMonth.of(year, month).atEndOfMonth() else null

    private fun year(s: String): Int = s.toInt().let { if (it < 100) 2000 + it else it }
    private fun month(s: String): Int = MONTHS.indexOf(s.take(3)) + 1
    private fun MatchResult.int(i: Int) = groupValues[i].toInt()

    companion object {
        private val MONTHS = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")
        private const val MON = "(JAN(?:UARY)?|FEB(?:RUARY)?|MAR(?:CH)?|APR(?:IL)?|MAY|JUNE?|JULY?|AUG(?:UST)?|SEPT?(?:EMBER)?|OCT(?:OBER)?|NOV(?:EMBER)?|DEC(?:EMBER)?)"
        private const val SEP = "\\s?[/.\\-]\\s?"
        private const val GAP = "[\\s/.,\\-]{0,3}"

        private val YMD = Regex("(?<!\\d)(20\\d{2})$SEP(\\d{1,2})$SEP(\\d{1,2})(?!\\d)")
        private val NUMERIC = Regex("(?<!\\d)(\\d{1,2})(?:$SEP|\\s)(\\d{1,2})(?:$SEP|\\s)(20\\d{2}|\\d{2})(?!\\d)")
        private val MONTH_YEAR = Regex("(?<![\\d/.\\-])(\\d{1,2})$SEP(20\\d{2}|\\d{2})(?![\\d/.\\-]|\\s?%)")
        private val DAY_MONTHNAME = Regex("(?<!\\d)(\\d{1,2})(?:ST|ND|RD|TH)?$GAP$MON$GAP(20\\d{2}|\\d{2})(?!\\d)")
        private val MONTHNAME_DAY = Regex("(?<![A-Z])$MON$GAP(\\d{1,2})(?:ST|ND|RD|TH)?[\\s/.,\\-]{1,3}(20\\d{2}|\\d{2})(?!\\d)")
        private val MONTHNAME_YEAR = Regex("(?<![A-Z])$MON$GAP(20\\d{2}|\\d{2})(?!\\d)")

        private val EXPIRY_WORDS = Regex(
            "\\bEXP(?:IRY|IRES|IRATION|IRE|\\.|D)?(?:\\b|(?=\\d))|\\bBEST\\s*(?:BEFORE|BY)|\\bUSE\\s*(?:BY|BEFORE)|\\bBBE?\\b|\\bB\\.B\\.|" +
                "\\bSELL\\s*BY|\\bVALID\\s*(?:TILL|UNTIL|THRU|THROUGH|UPTO|UP TO|TO)|\\bGOOD\\s*THRU|\\bDATE OF EXPIRY|\\bCONSUME\\s*(?:BY|BEFORE)|" +
                "\\bWARRANTY\\s*(?:TILL|UNTIL|ENDS)|\\bRENEW(?:AL)?\\b|\\bDUE\\b",
        )
        private val OTHER_WORDS = Regex(
            "\\bMFG|\\bMFD|\\bMANUFACTUR|\\bPKD|\\bPACKED|\\bPACK(?:ING)?\\s*DATE|\\bPROD(?:UCTION|UCED)?\\b|\\bMADE ON|" +
                "\\bISSUED?\\b|\\bDATE OF (?:ISSUE|BIRTH)|\\bDOB\\b|\\bBIRTH|\\bVALID\\s*FROM|\\bBORN|\\bINVOICE|\\bPURCHASE|\\bORDER\\s*DATE|\\bBILL",
        )
        private val RELATIVE = Regex(
            "(?:BEST BEFORE|USE (?:BY|WITHIN|BEFORE)|EXPIR\\w*|SHELF LIFE|WARRANTY|VALID FOR|WITHIN)\\D{0,20}?(\\d{1,3})\\s*(DAY|WEEK|MONTH|YEAR)S?",
        )

        fun normalise(raw: String): String {
            var t = raw.uppercase().replace('\n', ' ').replace(Regex("\\s+"), " ")
            // OCR regularly confuses these inside numbers.
            t = t.replace(Regex("(?<=\\d)[OQ](?=[\\d/.\\- ]|$)"), "0").replace(Regex("(?<=[\\d/.\\-])[OQ](?=\\d)"), "0")
            t = t.replace(Regex("(?<=\\d)[IL|](?=\\d)"), "1").replace(Regex("(?<=[/.\\-])[IL|](?=\\d)"), "1")
            return t
        }
    }
}
