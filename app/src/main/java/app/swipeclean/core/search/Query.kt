package app.swipeclean.core.search

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.temporal.TemporalAdjusters

/** Part of what was typed that was read as a date or an album. You can turn it back into words. */
sealed interface Filter {
    /** Exactly what was typed. */
    val label: String

    data class Dates(override val label: String, val matches: (LocalDate) -> Boolean) : Filter

    data class InAlbum(override val label: String, val bucketIds: Set<Long>) : Filter
}

data class Query(val filters: List<Filter>, val words: String)

private val MONTHS = Month.entries.associateBy { it.name.lowercase() }
private val PERIODS = listOf("today", "yesterday", "this week", "last week", "this month", "last month", "this year", "last year")
private val DATE = Regex(
    "(?<![\\p{L}\\p{N}])(?:(?:in|from|on|during) )?" +
        "(${PERIODS.joinToString("|")}|(?:${MONTHS.keys.joinToString("|")})(?: (?:19|20)\\d\\d)?|(?:19|20)\\d\\d)" +
        "(?![\\p{L}\\p{N}])",
    RegexOption.IGNORE_CASE,
)

/**
 * Reads dates and album names out of [text]; the rest is what to look for. Anything in
 * [ignored] is left as words.
 */
fun readQuery(text: String, today: LocalDate, albums: Map<Long, String>, ignored: Set<String> = emptySet()): Query {
    val filters = mutableListOf<Filter>()
    var rest = text.trim().replace(Regex("\\s+"), " ")

    // Albums first, so that an album called "Trip 2024" is not split into words and a year.
    val names = albums.entries.groupBy({ it.value.lowercase() }, { it.key })
    for ((name, ids) in names.entries.sortedByDescending { it.key.length }) {
        if (name.length < 3 || name in ignored) continue
        val found = Regex("(?<![\\p{L}\\p{N}])(?:(?:in|from) )?(${Regex.escape(name)})(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
            .find(rest) ?: continue
        filters += Filter.InAlbum(found.groupValues[1], ids.toSet())
        rest = rest.removeRange(found.range)
    }

    rest = DATE.replace(rest) { found ->
        val typed = found.groupValues[1]
        val date = typed.lowercase().takeIf { it !in ignored }?.let { dates(it, today) }
        if (date == null) {
            found.value
        } else {
            filters += Filter.Dates(typed, date)
            ""
        }
    }
    return Query(filters, rest.trim().replace(Regex("\\s+"), " "))
}

private fun dates(typed: String, today: LocalDate): ((LocalDate) -> Boolean) {
    fun between(from: LocalDate, to: LocalDate): (LocalDate) -> Boolean = { it in from..to }
    fun week(of: LocalDate) = of.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { between(it, it.plusDays(6)) }
    fun month(of: LocalDate): (LocalDate) -> Boolean = { it.year == of.year && it.month == of.month }
    return when (typed) {
        "today" -> between(today, today)
        "yesterday" -> between(today.minusDays(1), today.minusDays(1))
        "this week" -> week(today)
        "last week" -> week(today.minusWeeks(1))
        "this month" -> month(today)
        "last month" -> month(today.minusMonths(1))
        "this year" -> { date -> date.year == today.year }
        "last year" -> { date -> date.year == today.year - 1 }
        else -> {
            val parts = typed.split(" ")
            val named = MONTHS[parts[0]]
            val year = parts.last().toIntOrNull()
            // A month without a year means that month of any year. (Named, as a bare lambda here
            // would be read as an argument to the line above.)
            val matches = { date: LocalDate -> (named == null || date.month == named) && (year == null || date.year == year) }
            matches
        }
    }
}
