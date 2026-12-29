package dev.zenmobile.browser.pages

import org.mozilla.geckoview.GeckoSession.PromptDelegate.DateTimePrompt.Type
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** Values of form fields, as HTML writes them. Dates and times come in the five [Type]s. */
internal object FieldValues {
    /** The first day a field's value covers; null when it has none. */
    fun date(
        type: Int,
        text: String?,
    ): LocalDate? =
        parsed(text) {
            when (type) {
                Type.DATE -> LocalDate.parse(it)
                Type.MONTH -> YearMonth.parse(it).atDay(1)
                Type.WEEK -> LocalDate.parse("$it-1", DateTimeFormatter.ISO_WEEK_DATE)
                Type.DATETIME_LOCAL -> LocalDateTime.parse(it).toLocalDate()
                else -> null
            }
        }

    fun time(
        type: Int,
        text: String?,
    ): LocalTime? =
        parsed(text) {
            when (type) {
                Type.TIME -> LocalTime.parse(it)
                Type.DATETIME_LOCAL -> LocalDateTime.parse(it).toLocalTime()
                else -> null
            }
        }

    private fun <T> parsed(
        text: String?,
        parse: (String) -> T?,
    ): T? =
        try {
            if (text.isNullOrEmpty()) null else parse(text)
        } catch (_: DateTimeParseException) {
            null
        }

    fun format(
        type: Int,
        date: LocalDate,
        time: LocalTime,
    ): String =
        when (type) {
            Type.DATE -> date.toString()
            Type.MONTH -> YearMonth.from(date).toString()
            Type.WEEK -> "%04d-W%02d".format(Locale.ROOT, date.get(IsoFields.WEEK_BASED_YEAR), date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))
            Type.TIME -> time.toString()
            else -> "${date}T$time"
        }

    /** Whether the day, or the month or week it stands for, is within the field's limits. */
    fun allows(
        type: Int,
        day: LocalDate,
        min: LocalDate?,
        max: LocalDate?,
    ): Boolean {
        val first =
            when (type) {
                Type.MONTH -> day.withDayOfMonth(1)
                Type.WEEK -> day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                else -> day
            }
        return (min == null || first >= min) && (max == null || first <= max)
    }

    /** `#rrggbb` as a number; black when it is anything else. */
    fun color(text: String?): Int = text?.removePrefix("#")?.takeIf { it.length == 6 }?.toIntOrNull(16) ?: 0

    fun hex(rgb: Int): String = "#%06x".format(Locale.ROOT, rgb and 0xffffff)

    /** What a file field accepts, as types Android knows. Extensions come as `.pdf`. */
    fun mimeTypes(
        accept: List<String>,
        byExtension: (String) -> String?,
    ): List<String> {
        val types =
            accept.map(String::trim).filter(String::isNotEmpty).map {
                if (it.startsWith(".")) byExtension(it.drop(1).lowercase()) else it.takeIf { type -> '/' in type }
            }
        // With one unknown type the picker would hide files the page wants.
        return if (types.isEmpty() || null in types) listOf("*/*") else types.filterNotNull().distinct()
    }
}
