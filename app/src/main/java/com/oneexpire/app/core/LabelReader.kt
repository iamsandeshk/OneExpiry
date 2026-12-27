package com.oneexpire.app.core

import com.oneexpire.app.data.AppDatabase
import java.time.LocalDate

/** One recognised line and how tall it was printed. */
data class TextLine(val text: String, val height: Int)

data class LabelResult(val expiry: LocalDate?, val name: String?, val categoryId: Long?)

/** Turns recognised text into a suggestion for the add screen. */
class LabelReader(private val dates: DateParser) {

    fun read(lines: List<TextLine>): LabelResult {
        val text = lines.joinToString("\n") { it.text }
        return LabelResult(dates.findExpiry(text), guessName(lines), Icons.categoryFor(text))
    }

    /** The product name is nearly always the largest wordy line on the package. */
    private fun guessName(lines: List<TextLine>): String? = lines
        .filter { line ->
            val t = line.text.trim()
            val letters = t.count(Char::isLetter)
            t.length in 3..40 && letters >= 3 && letters * 10 >= t.length * 6 && !NOISE.containsMatchIn(t.uppercase())
        }
        .maxByOrNull { it.height }
        ?.text?.trim()?.lowercase()?.split(Regex("\\s+"))
        ?.joinToString(" ") { w -> w.replaceFirstChar(Char::uppercase) }

    private companion object {
        val NOISE = Regex(
            "EXP|BEST BEFORE|USE BY|MFG|MFD|BATCH|\\bLOT\\b|\\bMRP\\b|NET W|INGREDIENT|NUTRITION|WWW|HTTP|MANUFACTUR|STORE IN|" +
                "KEEP |DATE|PRICE|\\bTAX|TOTAL|\\bB\\.? ?NO|INCL",
        )
    }
}
