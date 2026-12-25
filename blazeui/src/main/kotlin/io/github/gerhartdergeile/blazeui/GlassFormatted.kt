package io.github.gerhartdergeile.blazeui

import android.icu.text.Collator
import android.icu.text.CompactDecimalFormat
import android.icu.text.RuleBasedCollator
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency
import java.util.Locale

/** How [formatted] writes a number, as SwiftUI's `.number.notation(…)`. */
enum class BlazeNumberNotation {
    /** All digits, grouped as the region writes them: 5.000 in Germany. */
    Automatic,

    /** Short, as `.compactName`: in German 1645 stays 1645 and 1,5 Mio. is shortened, in English 1,6K. */
    CompactName,
}

/**
 * A number as text, as Swift's `formatted` and SwiftUI's `Text("Zeile \(row)")`, which writes an interpolated number in
 * the user's format: in German `5000.formatted` is "5.000". With [notation] [BlazeNumberNotation.CompactName] as
 * `formatted(.number.notation(.compactName))`.
 *
 * ```
 * BlazeText("Zeile ${row.formatted()}")
 * BlazeText(row.formatted(BlazeNumberNotation.CompactName), foregroundStyle = BlazeHierarchicalShapeStyle.Secondary)
 * ```
 *
 * Android gives the same: German 1772 -> "1.772" and compact "1772", English compact 1404 -> "1.4K".
 */
fun Number.formatted(notation: BlazeNumberNotation = BlazeNumberNotation.Automatic, locale: Locale = Locale.getDefault(Locale.Category.FORMAT)): String =
    when (notation) {
        BlazeNumberNotation.Automatic -> numberFormats.get()!!.getOrPut(locale) { NumberFormat.getInstance(locale) }.format(this)
        BlazeNumberNotation.CompactName -> compactFormats.get()!!.getOrPut(locale) {
            CompactDecimalFormat.getInstance(locale, CompactDecimalFormat.CompactStyle.SHORT) }.format(this)
    }

private val numberFormats = ThreadLocal.withInitial { HashMap<Locale, NumberFormat>() }
private val compactFormats = ThreadLocal.withInitial { HashMap<Locale, CompactDecimalFormat>() }

/**
 * A number as currency text, as SwiftUI's `.formatted(.currency(code))`: the amount in [code]'s currency, grouped and
 * rounded as [locale] writes money (1234.5 in EUR: "1.234,50 €" in de_DE, "$1,234.50" for USD in en_US). Invalid codes
 * throw from [Currency.getInstance].
 *
 * ```
 * BlazeText(betrag.formattedCurrency("EUR"))
 * ```
 */
fun Number.formattedCurrency(code: String, locale: Locale = Locale.getDefault(Locale.Category.FORMAT)): String =
    NumberFormat.getCurrencyInstance(locale).apply {
        val unit = Currency.getInstance(code)
        currency = unit
        val digits = unit.defaultFractionDigits
        if (digits >= 0) {
            minimumFractionDigits = digits
            maximumFractionDigits = digits
        }
    }.format(currencyAmount())

private fun Number.currencyAmount(): Number =
    if (this is Double && isFinite() && this != 0.0) BigDecimal.valueOf(this) else this

/** SwiftUI `Date.FormatStyle`'s date component styles, abbreviated to the orders Blaze
 * writes: month name short (abbreviated), numeric medium/short, long month name, complete
 * with weekday. Other locales fall back to the platform's localized date formatter. */
enum class BlazeDateFormatStyle { Abbreviated, Medium, Short, Long, Complete }

/** SwiftUI `Date.FormatStyle`'s time component styles. */
enum class BlazeTimeFormatStyle { Short, Medium }

/**
 * A date as text, as SwiftUI's `date.formatted(date: .abbreviated, time: .omitted)`: [style] Abbreviated "12. Jan.
 * 2026" (de) / "Jan 12, 2026" (en), Long with the full month name, Complete adds the weekday, Medium/Short numeric.
 * Other regions use the platform's localized styles.
 *
 * ```
 * BlazeText(reise.start.formattedDate())                        // "12. Jan. 2026"
 * BlazeText(reise.start.formattedDate(BlazeDateFormatStyle.Long))    // "12. Januar 2026"
 * ```
 */
fun LocalDate.formattedDate(style: BlazeDateFormatStyle = BlazeDateFormatStyle.Abbreviated,
    locale: Locale = Locale.getDefault(Locale.Category.FORMAT)): String {
    val german = locale.language == "de" && (locale.country.isEmpty() || locale.country == "DE")
    val american = locale.language == "en" && (locale.country.isEmpty() || locale.country == "US")
    if (!german && !american) {
        val numeric = style == BlazeDateFormatStyle.Medium
        if (numeric && (locale == Locale.UK || locale == Locale.FRANCE)) {
            return format(DateTimeFormatter.ofPattern("dd/MM/yyyy", locale))
        }
        if (locale == Locale.JAPAN) {
            if (numeric) return format(DateTimeFormatter.ofPattern("yyyy/M/d", locale))
            if (style == BlazeDateFormatStyle.Abbreviated) {
                return format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))
            }
        }
        val fs = when (style) {
            BlazeDateFormatStyle.Complete -> FormatStyle.FULL
            BlazeDateFormatStyle.Long -> FormatStyle.LONG
            BlazeDateFormatStyle.Abbreviated -> FormatStyle.MEDIUM
            BlazeDateFormatStyle.Short, BlazeDateFormatStyle.Medium -> FormatStyle.SHORT
        }
        return format(DateTimeFormatter.ofLocalizedDate(fs).withLocale(locale))
    }
    val pattern = when (style) {
        BlazeDateFormatStyle.Abbreviated -> if (german) "d. MMM yyyy" else "MMM d, yyyy"
        BlazeDateFormatStyle.Long -> if (german) "d. MMMM yyyy" else "MMMM d, yyyy"
        BlazeDateFormatStyle.Complete -> if (german) "EEEE, d. MMMM yyyy" else "EEEE, MMMM d, yyyy"
        BlazeDateFormatStyle.Medium -> if (german) "d.M.yyyy" else "M/d/yyyy"
        BlazeDateFormatStyle.Short -> if (german) "dd.MM.yy" else "M/d/yy"
    }
    return format(DateTimeFormatter.ofPattern(pattern, locale))
}

/**
 * A date-time as text, as SwiftUI's `date.formatted(date:time)`: the [dateStyle] date and the [timeStyle] time (Short
 * "14:30", Medium with seconds) with the local clock and date separator.
 *
 * ```
 * BlazeText(termin.formattedDateTime())   // "12. Jan. 2026, 14:30"
 * ```
 */
fun LocalDateTime.formattedDateTime(dateStyle: BlazeDateFormatStyle = BlazeDateFormatStyle.Abbreviated,
    timeStyle: BlazeTimeFormatStyle = BlazeTimeFormatStyle.Short,
    locale: Locale = Locale.getDefault(Locale.Category.FORMAT)): String {
    val time = if (timeStyle == BlazeTimeFormatStyle.Medium) FormatStyle.MEDIUM else FormatStyle.SHORT
    val dateText = toLocalDate().formattedDate(dateStyle, locale)
    val timeText = format(DateTimeFormatter.ofLocalizedTime(time).withLocale(locale))
    val numeric = dateStyle == BlazeDateFormatStyle.Short || dateStyle == BlazeDateFormatStyle.Medium
    val separator = when (locale.language) {
        "de" -> if (numeric || dateStyle == BlazeDateFormatStyle.Abbreviated) ", " else " um "
        "en" -> if (numeric) ", " else " at "
        "fr" -> if (numeric) " " else " à "
        else -> " "
    }
    return dateText + separator + timeText
}

@Volatile private var standardCollation: Pair<Locale, Collator>? = null

private fun standardCollator(locale: Locale): Collator {
    standardCollation?.let { if (it.first == locale) return it.second }
    val collator = Collator.getInstance(locale) as RuleBasedCollator
    collator.setNumericCollation(true)
    collator.freeze()
    standardCollation = locale to collator
    return collator
}

/**
 * Compares titles using the locale's alphabet and numeric order, like Foundation's
 * `localizedStandardCompare`. Use `titles.sortedWith { a, b -> a.localizedStandardCompare(b) }`.
 * The result is negative, zero or positive. Alphabetic order depends on the system ICU version.
 */
fun String.localizedStandardCompare(other: String, locale: Locale = Locale.getDefault()): Int {
    if (this == other) return 0
    val order = standardCollator(locale).compare(this, other)
    return if (order != 0) order else compareDigitRunLengths(this, other)
}

private val digitRuns = Regex("""\p{Nd}+""")
internal fun compareDigitRunLengths(left: String, right: String): Int {
    val pairs = digitRuns.findAll(left).zip(digitRuns.findAll(right))
    for ((a, b) in pairs) {
        val x = a.value
        val y = b.value
        val order = x.codePointCount(0, x.length).compareTo(y.codePointCount(0, y.length))
        if (order != 0) return order
    }
    return 0
}
