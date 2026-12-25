package io.github.gerhartdergeile.blazeui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.BasicText
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoField
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.roundToInt

/** How a [BlazeDatePicker] shows itself, as SwiftUI's `DatePickerStyle`. */
enum class BlazeDatePickerStyle {
    /**
     * `.automatic`. iOS lets the context choose; on iPhone that is the compact capsule in a list/form row, so Blaze
     * resolves it to [Compact] everywhere — the previous behaviour, kept as the default by [datePickerStyleOf].
     */
    Automatic,

    /** `.compact`: title row with the date/time capsules; a tap opens the glass panel below. The default. */
    Compact,

    /** `.wheel`: the date/time wheels drawn directly, 320 × 216 pt by intrinsic size. */
    Wheel,

    /** `.graphical`: the month calendar drawn directly. */
    Graphical,
}

internal fun BlazeDatePickerStyle.resolved(): BlazeDatePickerStyle =
    if (this == BlazeDatePickerStyle.Automatic) BlazeDatePickerStyle.Compact else this

/**
 * The style of the [BlazeDatePicker] it sits on, as SwiftUI's `.datePickerStyle(_)`:
 *
 * ```
 * BlazeDatePicker("Event", date, { date = it }, Modifier.datePickerStyle(BlazeDatePickerStyle.Wheel))
 * BlazeDatePicker("Event", date, { date = it }, Modifier.datePickerStyle(BlazeDatePickerStyle.Graphical))
 * ```
 *
 * Without it the picker stays `.compact`, as before: no new required argument, as in SwiftUI.
 */
fun Modifier.datePickerStyle(style: BlazeDatePickerStyle): Modifier = this then DatePickerStyleElement(style)

private data class DatePickerStyleElement(val style: BlazeDatePickerStyle) :
    androidx.compose.ui.node.ModifierNodeElement<DatePickerStyleNode>() {
    override fun create() = DatePickerStyleNode()
    override fun update(node: DatePickerStyleNode) = Unit
}

private class DatePickerStyleNode : Modifier.Node()

internal fun datePickerStyleOf(modifier: Modifier): BlazeDatePickerStyle =
    modifier.foldIn(BlazeDatePickerStyle.Automatic) { acc, e -> (e as? DatePickerStyleElement)?.style ?: acc }

internal object DatePickerWheelMetrics {
    const val HEIGHT = 216f
    const val INTRINSIC_WIDTH = 320f

    const val ROW = 32f

    const val BAND = 34f
    const val BAND_TOP = 91f
    const val BAND_SIDE = 9f

    val COLUMNS_DATE_TIME_24H = listOf(130f to 140f, 196f to 49f, 260f to 50f)

    const val HALF_WINDOW_DAYS = 1095
    const val HALF_WINDOW_YEARS = 50
}

internal fun dateWheelWindow(centre: LocalDate): List<LocalDate> =
    (-DatePickerWheelMetrics.HALF_WINDOW_DAYS..DatePickerWheelMetrics.HALF_WINDOW_DAYS).map { centre.plusDays(it.toLong()) }

internal fun dateWheelYears(centreYear: Int): List<Int> =
    (centreYear - DatePickerWheelMetrics.HALF_WINDOW_YEARS..centreYear + DatePickerWheelMetrics.HALF_WINDOW_YEARS).toList()

internal fun dateWheelSegments(columnsAt320: List<Pair<Float, Float>>, width: Float): List<Pair<Float, Float>> {
    val scale = width / DatePickerWheelMetrics.INTRINSIC_WIDTH
    return columnsAt320.map { (centre, tableWidth) ->
        val w = tableWidth * scale
        (centre * scale - w / 2f to w)
    }
}

internal object GraphicalDatePickerMetrics {
    const val HEADER_Y = 16f
    const val HEADER_H = 37.6667f

    const val WEEKDAY_Y = 69.6667f

    const val GRID_Y = 85.3333f
    const val GRID_EXTRA = 2.3333f

    const val BOTTOM = 8f

    const val TIME_GAP = 4f
    const val TIME_ROW_H = 38f

    const val SELECTION_CIRCLE = 44f

    fun cell(width: Float) = width / 7f

    fun height(width: Float, weeks: Int, showTime: Boolean): Float =
        GRID_Y + weeks * cell(width) + GRID_EXTRA + BOTTOM + if (showTime) TIME_GAP + TIME_ROW_H else 0f

    fun timeRowY(width: Float, weeks: Int) = GRID_Y + weeks * cell(width) + GRID_EXTRA + TIME_GAP
}

/** Which parts a [BlazeDatePicker] shows, as SwiftUI's `DatePickerComponents`. */
enum class BlazeDatePickerComponents {
    /** `[.date, .hourAndMinute]`, SwiftUI's default. */
    DateAndTime,

    /** `.date`. */
    Date,

    /** `.hourAndMinute`. */
    HourAndMinute,
}

/**
 * A tap on the date opens the month calendar, a tap on the time the hour and minute wheels, each on a glass panel below
 * the capsule; the open capsule's text turns to the accent colour. A tap beside the panel or the back gesture closes
 * it. With `Modifier.datePickerStyle(BlazeDatePickerStyle.Wheel)` it draws the wheels directly (title above them in the
 * form row, as SwiftUI expands it there), and with `BlazeDatePickerStyle.Graphical` the month calendar directly (no
 * title row, as on iPhone), with the time row (a tap there opens the time wheels) when [displayedComponents] includes
 * the time.
 *
 * ```
 * item { BlazeDatePicker("Event", date, { date = it }) }
 * item { BlazeDatePicker("Alarm", date, { date = it }, displayedComponents = BlazeDatePickerComponents.HourAndMinute) }
 * ```
 *
 * Calendar panel 320 × 332 pt, time panel 232.67 × 204 pt, both 8.67 pt below the capsule and at most 30 pt from the
 * screen's right edge, corners about 28 pt.
 */
@Composable
fun BlazeDatePicker(title: String, selection: LocalDateTime, onSelectionChange: (LocalDateTime) -> Unit,
    modifier: Modifier = Modifier, displayedComponents: BlazeDatePickerComponents = BlazeDatePickerComponents.DateAndTime) {
    val (accentModifier, accent) = rememberAccent()
    val style = datePickerStyleOf(modifier).resolved()
    if (style == BlazeDatePickerStyle.Wheel || (style == BlazeDatePickerStyle.Graphical &&
            displayedComponents == BlazeDatePickerComponents.HourAndMinute)) {
        WheelDatePicker(title, selection, onSelectionChange, displayedComponents, modifier.then(accentModifier))
        return
    }
    if (style == BlazeDatePickerStyle.Graphical) {
        FixedLayoutText {
            GraphicalDatePicker(selection, onSelectionChange, displayedComponents, accent, dark = isBlazeDark(),
                modifier.then(accentModifier))
        }
        return
    }
    val dark = isBlazeDark()
    var open by remember { mutableStateOf(0) }
    val dateAnchor = rememberBlazeAnchor()
    val timeAnchor = rememberBlazeAnchor()
    val locale = Locale.getDefault(Locale.Category.FORMAT)
    FormLabeledRow(title, modifier.then(accentModifier), rigidValue = true) {
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (displayedComponents != BlazeDatePickerComponents.HourAndMinute) {
                DatePill(selection.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)),
                    open == 1, accent, dark, Modifier.glassAnchorBounds(dateAnchor)) { open = 1 }
            }
            if (displayedComponents != BlazeDatePickerComponents.Date) {
                DatePill(timeText(selection), open == 2, accent, dark, Modifier.glassAnchorBounds(timeAnchor)) { open = 2 }
            }
        }
    }
    var shown by remember { mutableStateOf(0) }
    val motion = remember { DatePanelMotion() }
    androidx.compose.runtime.LaunchedEffect(open) {
        if (open != 0) { shown = open; motion.run(opening = true) }
        else if (shown != 0) { motion.run(opening = false); shown = 0 }
    }
    HostedPresentation {
        GlassBackHandler(open != 0) { open = 0 }
        if (shown != 0) {
            val panel = if (shown == 1) DatePanelSize.CALENDAR else DatePanelSize.TIME
            DatePanel(if (shown == 1) dateAnchor else timeAnchor, panel, motion, { open = 0 }) {
                androidx.compose.runtime.CompositionLocalProvider(LocalBlazeContentColor provides
                    (if (dark) Color.White else Color.Black)) {
                    if (shown == 1) FixedLayoutText { CalendarContent(selection, onSelectionChange, accent, dark) }
                    else TimeContent(selection, onSelectionChange, dark)
                }
            }
        }
    }
}

@Composable
private fun timeText(selection: LocalDateTime): String {
    val format = android.text.format.DateFormat.getTimeFormat(LocalContext.current)
    format.timeZone = java.util.TimeZone.getTimeZone("UTC")
    return format.format(java.util.Date(selection.toLocalTime().toSecondOfDay() * 1000L))
}

internal fun hourOn12HourClock(hour: Int): Int = if (hour % 12 == 0) 12 else hour % 12

internal fun hourOfDay(hour12: Int, pm: Boolean): Int = hour12 % 12 + if (pm) 12 else 0

@Composable
private fun <T> DateWheelColumn(segment: Pair<Float, Float>, selection: T, onSelectionChange: (T) -> Unit,
    options: List<T>, label: (T) -> String, fontSize: Float, field: ChronoField) {
    Box(Modifier.offset(segment.first.dp, 0.dp).width(segment.second.dp)) {
        GlassWheel(selection, onSelectionChange, options, label, height = DatePickerWheelMetrics.HEIGHT,
            row = DatePickerWheelMetrics.ROW, fontSize = fontSize, band = false, accessibilityLabel = fieldName(field))
    }
}

private fun fieldName(field: ChronoField): String = field.getDisplayName(Locale.getDefault(Locale.Category.DISPLAY))

@Composable
private fun WheelDatePicker(title: String, selection: LocalDateTime, onSelectionChange: (LocalDateTime) -> Unit,
    displayedComponents: BlazeDatePickerComponents, modifier: Modifier) {
    val dark = isBlazeDark()
    val locale = Locale.getDefault(Locale.Category.FORMAT)
    val is24Hour = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val todayLabel = stringResource(R.string.blazeui_date_today)
    val fontSize = 23.5f
    val dateWindow = remember(selection.toLocalDate()) { dateWheelWindow(selection.toLocalDate()) }
    val years = remember(selection.year) { dateWheelYears(selection.year) }
    val columns = when (displayedComponents) {
        BlazeDatePickerComponents.DateAndTime ->
            if (is24Hour) DatePickerWheelMetrics.COLUMNS_DATE_TIME_24H
            else listOf(130f to 140f, 196f to 49f, 260f to 50f, 300f to 34f)
        BlazeDatePickerComponents.Date -> listOf(56f to 54f, 149.5f to 133f, 253.5f to 75f)
        BlazeDatePickerComponents.HourAndMinute ->
            if (is24Hour) listOf(136f to 59f, 200f to 50f)
            else listOf(120f to 59f, 184f to 50f, 248f to 34f)
    }
    val dateFormatter = remember(locale) {
        DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEMMMd"), locale)
    }
    fun withDate(date: LocalDate) = selection.with(date)
    fun withClamped(newMonth: java.time.Month? = null, newYear: Int? = null): LocalDateTime {
        val ym = YearMonth.of(newYear ?: selection.year, (newMonth ?: selection.month).value)
        return selection.with(ym.atDay(minOf(selection.dayOfMonth, ym.lengthOfMonth())))
    }
    androidx.compose.foundation.layout.Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height((106f - GlassListMetrics.ROW_VERTICAL).dp)) {
            BlazeText(title, Modifier.offset(0.dp, 13.dp))
        }
    BoxWithConstraints(Modifier.fillMaxWidth().height(DatePickerWheelMetrics.HEIGHT.dp)) {
        val segments = dateWheelSegments(columns, maxWidth.value)
        Canvas(Modifier.fillMaxSize()) {
            val pt = density
            val half = DatePickerWheelMetrics.BAND / 2f * pt
            drawRoundRect(wheelBandColor(dark),
                Offset(DatePickerWheelMetrics.BAND_SIDE * pt, DatePickerWheelMetrics.BAND_TOP * pt),
                androidx.compose.ui.geometry.Size(size.width - 2f * DatePickerWheelMetrics.BAND_SIDE * pt, 2f * half),
                androidx.compose.ui.geometry.CornerRadius(half))
        }
        when (displayedComponents) {
            BlazeDatePickerComponents.DateAndTime -> {
                DateWheelColumn(segments[0], selection.toLocalDate(), { onSelectionChange(withDate(it)) }, dateWindow,
                    { if (it == LocalDate.now()) todayLabel else it.format(dateFormatter) }, 20f, ChronoField.DAY_OF_MONTH)
                TimeWheelColumns(segments.drop(1), selection, onSelectionChange, is24Hour, locale, fontSize)
            }
            BlazeDatePickerComponents.Date -> {
                val length = YearMonth.from(selection).lengthOfMonth()
                DateWheelColumn(segments[0], selection.dayOfMonth,
                    { onSelectionChange(selection.withDayOfMonth(minOf(it, length))) },
                    (1..length).toList(), { if (locale.language == "de") "$it." else "$it" }, fontSize, ChronoField.DAY_OF_MONTH)
                DateWheelColumn(segments[1], selection.monthValue,
                    { onSelectionChange(withClamped(newMonth = java.time.Month.of(it))) },
                    (1..12).toList(), { java.time.Month.of(it).getDisplayName(TextStyle.FULL, locale) }, fontSize,
                    ChronoField.MONTH_OF_YEAR)
                DateWheelColumn(segments[2], selection.year,
                    { onSelectionChange(withClamped(newYear = it)) }, years, { "$it" }, fontSize, ChronoField.YEAR)
            }
            BlazeDatePickerComponents.HourAndMinute ->
                TimeWheelColumns(segments, selection, onSelectionChange, is24Hour, locale, fontSize)
        }
    }
    }
}

@Composable
private fun TimeWheelColumns(segments: List<Pair<Float, Float>>, selection: LocalDateTime,
    onSelectionChange: (LocalDateTime) -> Unit, is24Hour: Boolean, locale: Locale, fontSize: Float) {
    if (is24Hour) {
        DateWheelColumn(segments[0], selection.hour, { onSelectionChange(selection.withHour(it)) },
            (0..23).toList(), { "%02d".format(it) }, fontSize, ChronoField.HOUR_OF_DAY)
    } else {
        DateWheelColumn(segments[0], hourOn12HourClock(selection.hour),
            { onSelectionChange(selection.withHour(hourOfDay(it, pm = selection.hour >= 12))) },
            (1..12).toList(), { "$it" }, fontSize, ChronoField.HOUR_OF_DAY)
    }
    DateWheelColumn(segments[1], selection.minute, { onSelectionChange(selection.withMinute(it)) },
        (0..59).toList(), { "%02d".format(it) }, fontSize, ChronoField.MINUTE_OF_HOUR)
    if (!is24Hour) {
        val symbols = remember(locale) { java.text.DateFormatSymbols(locale) }
        DateWheelColumn(segments[2], selection.hour >= 12,
            { onSelectionChange(selection.withHour(hourOfDay(hourOn12HourClock(selection.hour), pm = it))) },
            listOf(false, true), { symbols.amPmStrings[if (it) 1 else 0] }, fontSize,
            ChronoField.AMPM_OF_DAY)
    }
}

@androidx.compose.runtime.Stable
internal class GraphicalTimePanelState {
    val anchor = BlazeAnchor()
    val motion = DatePanelMotion()
    var open by mutableStateOf(false)
    var shown by mutableStateOf(false)
}

@Composable
internal fun rememberGraphicalTimePanel(displayedComponents: BlazeDatePickerComponents): GraphicalTimePanelState? =
    if (displayedComponents == BlazeDatePickerComponents.DateAndTime) remember { GraphicalTimePanelState() } else null

@Composable
internal fun GraphicalTimePanelPresentation(
    panel: GraphicalTimePanelState?,
    content: @Composable (GraphicalTimePanelState) -> Unit,
) {
    if (panel == null) return
    androidx.compose.runtime.LaunchedEffect(panel.open) {
        if (panel.open) { panel.shown = true; panel.motion.run(opening = true) }
        else if (panel.shown) { panel.motion.run(opening = false); panel.shown = false }
    }
    HostedPresentation { content(panel) }
}

@Composable
private fun GraphicalDatePicker(selection: LocalDateTime, onSelectionChange: (LocalDateTime) -> Unit,
    displayedComponents: BlazeDatePickerComponents, accent: Color, dark: Boolean, modifier: Modifier) {
    val locale = Locale.getDefault(Locale.Category.FORMAT)
    val ink = LocalBlazeContentColor.current
    val bold = blazeBoldText()
    var month by remember { mutableStateOf(YearMonth.from(selection)) }
    androidx.compose.runtime.LaunchedEffect(selection.toLocalDate()) { month = YearMonth.from(selection) }
    val timePanel = rememberGraphicalTimePanel(displayedComponents)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val widthPt = maxWidth.value
        val cell = GraphicalDatePickerMetrics.cell(widthPt)
        val firstDay = WeekFields.of(locale).firstDayOfWeek
        val start = month.atDay(1)
        val lead = ((start.dayOfWeek.value - firstDay.value) + 7) % 7
        val weeks = (lead + month.lengthOfMonth() + 6) / 7
        val total = GraphicalDatePickerMetrics.height(widthPt, weeks, showTime = timePanel != null)
        Box(Modifier.fillMaxWidth().height(total.dp)) {
            val titleStyle = BlazeTextStyle.Title3.textStyle(ink, bold).copy(fontWeight = FontWeight.SemiBold)
            MonthHeader(month, titleStyle, accent, widthPt, locale) { month = it }
            WeekdayStrip(firstDay, cell, dark, bold, locale)
            val dayStyleBase = BlazeTextStyle.Title3.textStyle(ink, bold).copy(textAlign = TextAlign.Center)
            val today = LocalDate.now()
            for (day in 1..month.lengthOfMonth()) {
                val cellIndex = lead + day - 1
                val date = month.atDay(day)
                val chosen = date == selection.toLocalDate()
                Box(Modifier.offset(((cellIndex % 7) * cell).dp,
                    (GraphicalDatePickerMetrics.GRID_Y + (cellIndex / 7) * cell).dp).size(cell.dp, cell.dp)
                    .calendarDay(date, chosen, locale) { onSelectionChange(selection.with(date)) },
                    contentAlignment = Alignment.Center) {
                    if (chosen) Canvas(Modifier.size(GraphicalDatePickerMetrics.SELECTION_CIRCLE.dp)) {
                        drawCircle(accent, radius = size.minDimension / 2f)
                    }
                    val color = when { chosen -> Color.White; date == today -> accent; else -> ink }
                    BasicText("$day", style = dayStyleBase.copy(color = color,
                        fontWeight = if (chosen) FontWeight.SemiBold else dayStyleBase.fontWeight))
                }
            }
            if (timePanel != null) {
                val ty = GraphicalDatePickerMetrics.timeRowY(widthPt, weeks)
                Box(Modifier.offset(8.dp, ty.dp).height(GraphicalDatePickerMetrics.TIME_ROW_H.dp),
                    contentAlignment = Alignment.CenterStart) {
                    BasicText(stringResource(R.string.blazeui_date_time_label),
                        style = BlazeTextStyle.Body.textStyle(ink, bold))
                }
                Box(Modifier.offset(0.dp, (ty + 1f).dp).fillMaxWidth().padding(end = 8.dp), contentAlignment = Alignment.TopEnd) {
                    DatePill(timeText(selection), timePanel.open, accent, dark,
                        Modifier.glassAnchorBounds(timePanel.anchor).widthIn(min = 70.dp)) { timePanel.open = true }
                }
            }
        }
    }
    GraphicalTimePanelPresentation(timePanel) { panel ->
        BackHandler(panel.open) { panel.open = false }
        if (panel.shown) {
            DatePanel(panel.anchor, DatePanelSize.TIME, panel.motion, { panel.open = false }) {
                androidx.compose.runtime.CompositionLocalProvider(LocalBlazeContentColor provides
                    (if (dark) Color.White else Color.Black)) {
                    TimeContent(selection, onSelectionChange, dark)
                }
            }
        }
    }
}

private fun Modifier.calendarDay(date: LocalDate, chosen: Boolean, locale: Locale, onClick: () -> Unit): Modifier = this
    .semantics { contentDescription = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)) }
    .selectable(selected = chosen, interactionSource = null, indication = null, onClick = onClick)

@Composable
private fun MonthHeader(month: YearMonth, titleStyle: androidx.compose.ui.text.TextStyle, accent: Color, widthPt: Float,
    locale: Locale, onMonth: (YearMonth) -> Unit) {
    Row(Modifier.offset(8.dp, GraphicalDatePickerMetrics.HEADER_Y.dp).width((widthPt - 80.6667f - 8f).coerceAtLeast(0f).dp)
        .height(GraphicalDatePickerMetrics.HEADER_H.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText(month.atDay(1).format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)), Modifier.weight(1f, fill = false),
            style = titleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Canvas(Modifier.padding(start = 8.dp).size(10.3333.dp, 14.dp)) { chevron(accent, forward = true) }
    }
    listOf(false to widthPt - 80.6667f, true to widthPt - 37.3333f).forEach { (forward, x) ->
        Box(Modifier.offset(x.dp, GraphicalDatePickerMetrics.HEADER_Y.dp)
            .size(43.3333f.dp, GraphicalDatePickerMetrics.HEADER_H.dp)
            .monthButton(forward) { onMonth(if (forward) month.plusMonths(1) else month.minusMonths(1)) },
            contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(15.3333f.dp, 21.dp)) { chevron(accent, forward) }
        }
    }
}

@Composable
private fun Modifier.monthButton(forward: Boolean, onClick: () -> Unit): Modifier {
    val name = stringResource(if (forward) R.string.blazeui_date_next_month else R.string.blazeui_date_previous_month)
    return this.semantics { contentDescription = name }.clickable(null, null, role = Role.Button, onClick = onClick)
}

@Composable
private fun WeekdayStrip(firstDay: java.time.DayOfWeek, cell: Float, dark: Boolean, bold: Boolean, locale: Locale) {
    val style = BlazeTextStyle.Footnote.textStyle(GlassListColors.secondaryLabel(dark), bold)
        .copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    for (i in 0 until 7) {
        val name = firstDay.plus(i.toLong()).getDisplayName(TextStyle.SHORT, locale).trimEnd('.').take(2).uppercase(locale)
        BasicText(name, Modifier.offset((cell * i).dp, GraphicalDatePickerMetrics.WEEKDAY_Y.dp).width(cell.dp),
            style = style, maxLines = 1)
    }
}

internal fun toggleMultiDate(selection: Set<LocalDate>, tap: LocalDate): Set<LocalDate> =
    if (tap in selection) selection - tap else selection + tap

internal fun multiPickerInitialMonth(selection: Set<LocalDate>, today: LocalDate): YearMonth =
    YearMonth.from(selection.minOrNull() ?: today)

/**
 * [selection] therefore carries [LocalDate]s — the date-only counterpart of the [BlazeDatePicker]'s `LocalDateTime` —
 * and each tap toggles one day in it (see [toggleMultiDate]).
 *
 * ```
 * BlazeMultiDatePicker("Range", period, { period = it })
 * ```
 *
 * Month paging switches at once — Dark mode mirrors the ink circle (white circle, dark number)
 */
@Composable
fun BlazeMultiDatePicker(title: String, selection: Set<LocalDate>,
    onSelectionChange: (Set<LocalDate>) -> Unit, modifier: Modifier = Modifier) {
    FixedLayoutText { MultiDateCalendar(selection, onSelectionChange, modifier) }
}

@Composable
private fun MultiDateCalendar(selection: Set<LocalDate>, onSelectionChange: (Set<LocalDate>) -> Unit, modifier: Modifier) {
    val (accentModifier, accent) = rememberAccent()
    val dark = isBlazeDark()
    val ink = LocalBlazeContentColor.current
    val bold = blazeBoldText()
    val locale = Locale.getDefault(Locale.Category.FORMAT)
    var month by remember { mutableStateOf(multiPickerInitialMonth(selection, LocalDate.now())) }
    BoxWithConstraints(modifier.then(accentModifier).fillMaxWidth()) {
        val widthPt = maxWidth.value
        val cell = GraphicalDatePickerMetrics.cell(widthPt)
        val firstDay = WeekFields.of(locale).firstDayOfWeek
        val start = month.atDay(1)
        val lead = ((start.dayOfWeek.value - firstDay.value) + 7) % 7
        val weeks = (lead + month.lengthOfMonth() + 6) / 7
        val total = GraphicalDatePickerMetrics.height(widthPt, weeks, showTime = false)
        Box(Modifier.fillMaxWidth().height(total.dp)) {
            val titleStyle = BlazeTextStyle.Title3.textStyle(ink, bold).copy(fontWeight = FontWeight.SemiBold)
            MonthHeader(month, titleStyle, accent, widthPt, locale) { month = it }
            WeekdayStrip(firstDay, cell, dark, bold, locale)
            val dayStyleBase = BlazeTextStyle.Title3.textStyle(ink, bold).copy(textAlign = TextAlign.Center)
            val today = LocalDate.now()
            val chosenText = if (dark) Color.Black else Color.White
            for (day in 1..month.lengthOfMonth()) {
                val cellIndex = lead + day - 1
                val date = month.atDay(day)
                val chosen = date in selection
                Box(Modifier.offset(((cellIndex % 7) * cell).dp,
                    (GraphicalDatePickerMetrics.GRID_Y + (cellIndex / 7) * cell).dp).size(cell.dp, cell.dp)
                    .semantics { contentDescription = date.toString() }
                    .toggleable(value = chosen, interactionSource = null, indication = null, role = Role.Checkbox) {
                        onSelectionChange(toggleMultiDate(selection, date))
                    },
                    contentAlignment = Alignment.Center) {
                    if (chosen) Canvas(Modifier.size(GraphicalDatePickerMetrics.SELECTION_CIRCLE.dp)) {
                        drawCircle(ink, radius = size.minDimension / 2f)
                    }
                    val color = when { chosen -> chosenText; date == today -> accent; else -> ink }
                    BasicText("$day", style = dayStyleBase.copy(color = color,
                        fontWeight = if (chosen) FontWeight.SemiBold else dayStyleBase.fontWeight))
                }
            }
        }
    }
}

@Composable
private fun DatePill(text: String, open: Boolean, accent: Color, dark: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.heightIn(min = 36.dp)
        .background(FormFills.tertiary(dark), RoundedCornerShape(percent = 50))
        .clickable(null, null, role = Role.Button, onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        androidx.compose.runtime.CompositionLocalProvider(LocalBlazeContentColor provides
            (if (open) accent else LocalBlazeContentColor.current)) {
            BlazeText(text, lineLimit = 1)
        }
    }
}

internal enum class DatePanelSize(val w: Float, val h: Float) { CALENDAR(320f, 332f), TIME(232.67f, 204f) }

internal fun datePanelTop(anchorTop: Float, anchorBottom: Float, height: Float, top: Float, bottom: Float): Pair<Float, Boolean> {
    val below = anchorBottom + DATE_PANEL_GAP
    val above = anchorTop - DATE_PANEL_GAP - height
    return when {
        below + height <= bottom -> below to false
        above >= top -> above to true
        else -> (bottom - height).coerceAtLeast(top) to false
    }
}

private const val DATE_PANEL_GAP = 8.67f
private const val DATE_PANEL_MARGIN = 8f

@Composable
private fun DatePanel(anchor: BlazeAnchor, size: DatePanelSize, motion: DatePanelMotion, onDismiss: () -> Unit,
    content: @Composable () -> Unit) {
    RegisterPresenting(true)
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val d = LocalDensity.current.density
    val safeTop = WindowInsets.safeDrawing.getTop(LocalDensity.current) / d
    val safeBottom = WindowInsets.safeDrawing.getBottom(LocalDensity.current) / d
    Box(Modifier.fillMaxSize().onGloballyPositioned { own = it }.pointerInput(Unit) {
        awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.changes.any { !it.pressed && !it.isConsumed }) onDismiss() } }
    }) {
        val bounds = anchor.boundsIn(own) ?: return@Box
        val screenW = (own?.size?.width ?: 0) / d
        val w = size.w; val h = size.h
        val x = (bounds.center.x / d - w / 2f).coerceAtMost(screenW - 30f - w).coerceAtLeast(30f)
        val (y, above) = datePanelTop(bounds.top / d, bounds.bottom / d, h, top = safeTop + DATE_PANEL_MARGIN,
            bottom = (own?.size?.height ?: 0) / d - safeBottom - DATE_PANEL_MARGIN)
        val origin = androidx.compose.ui.graphics.TransformOrigin(((bounds.center.x / d - x) / w).coerceIn(0f, 1f),
            if (above) 1f - 6.3f / h else 6.3f / h)
        Box(Modifier.offset { IntOffset((x * d).roundToInt(), (y * d).roundToInt()) }.size(w.dp, h.dp)
            .panelMotion(motion, origin)
            .glassEffect(Glass.regular, RoundedCornerShape(28.dp))
            .pointerInput(Unit) { awaitPointerEventScope { while (true) { awaitPointerEvent().changes.forEach { it.consume() } } } }) {
            content()
        }
    }
}

@Composable
private fun CalendarContent(selection: LocalDateTime, onSelectionChange: (LocalDateTime) -> Unit, accent: Color, dark: Boolean) {
    val locale = Locale.getDefault(Locale.Category.FORMAT)
    var month by remember { mutableStateOf(YearMonth.from(selection)) }
    val ink = LocalBlazeContentColor.current
    val bold = blazeBoldText()
    val headline = BlazeTextStyle.Headline.textStyle(ink, bold)
    val title = month.atDay(1).format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.offset(21.67.dp, (34.7f - 16f).dp).size((229.5f - 21.67f).dp, 32.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(title, Modifier.weight(1f, fill = false), style = headline, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Canvas(Modifier.padding(start = 8.dp).size(6.67.dp, 11.33.dp)) { chevron(accent, forward = true) }
        }
        listOf(251.5f to false, 297.3f to true).forEach { (cx, forward) ->
            Box(Modifier.offset((cx - 22f).dp, (34.7f - 22f).dp).size(44.dp)
                .monthButton(forward) { month = if (forward) month.plusMonths(1) else month.minusMonths(1) },
                contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(9.67.dp, 17.dp)) { chevron(ink, forward) }
            }
        }
        val firstDay = WeekFields.of(locale).firstDayOfWeek
        val secondary = GlassListColors.secondaryLabel(dark)
        val weekdayStyle = BlazeTextStyle.Footnote.textStyle(secondary, bold).copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        val dayStyle = BlazeTextStyle.Title3.textStyle(ink, bold).copy(textAlign = TextAlign.Center)
        for (i in 0 until 7) {
            val dow = firstDay.plus(i.toLong())
            val name = dow.getDisplayName(TextStyle.SHORT, locale).trimEnd('.').take(2).uppercase(locale)
            BasicText(name, Modifier.offset((28.8f + 43.7f * i - 22f).dp, (77.2f - 9f).dp).width(44.dp), style = weekdayStyle)
        }
        val start = month.atDay(1)
        val lead = ((start.dayOfWeek.value - firstDay.value) + 7) % 7
        val weeks = (lead + month.lengthOfMonth() + 6) / 7
        val rowH = 228.5f / weeks
        val today = LocalDate.now()
        for (day in 1..month.lengthOfMonth()) {
            val cell = lead + day - 1
            val cx = 28.8f + 43.7f * (cell % 7)
            val cy = 86f + rowH * (cell / 7 + 0.5f)
            val date = month.atDay(day)
            val chosen = date == selection.toLocalDate()
            Box(Modifier.offset((cx - 22f).dp, (cy - 22f).dp).size(44.dp)
                .calendarDay(date, chosen, locale) { onSelectionChange(selection.with(date)) },
                contentAlignment = Alignment.Center) {
                if (chosen) Canvas(Modifier.size(44.dp)) { drawCircle(accent) }
                val color = when { chosen -> Color.White; date == today -> accent; else -> ink }
                BasicText("$day", style = dayStyle.copy(color = color, fontWeight = if (chosen) FontWeight.SemiBold else dayStyle.fontWeight))
            }
        }
    }
}

private fun DrawScope.chevron(color: Color, forward: Boolean) {
    val s = 2f * density
    val l = if (forward) s / 2 else size.width - s / 2
    val r = if (forward) size.width - s / 2 else s / 2
    drawLine(color, Offset(l, s / 2), Offset(r, size.height / 2), s, StrokeCap.Round)
    drawLine(color, Offset(r, size.height / 2), Offset(l, size.height - s / 2), s, StrokeCap.Round)
}

@Composable
private fun TimeContent(selection: LocalDateTime, onSelectionChange: (LocalDateTime) -> Unit, dark: Boolean) {
    val h = DatePanelSize.TIME.h
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val pt = density
            val half = 16f * pt
            drawRoundRect(wheelBandColor(dark), Offset(16.67f * pt, size.height / 2f - half),
                androidx.compose.ui.geometry.Size(size.width - 2f * 16.67f * pt, 2f * half), androidx.compose.ui.geometry.CornerRadius(half))
        }
        val column = 60f
        @Composable
        fun <T> WheelAt(centre: Float,value: T, options: List<T>, label: (T) -> String, field: ChronoField, change: (T) -> Unit) {
            Box(Modifier.offset((centre - column / 2f).dp, 0.dp).width(column.dp)) {
                GlassWheel(value, change, options, label, height = h, row = 32f, fontSize = 23.5f, band = false,
                    accessibilityLabel = fieldName(field))
            }
        }
        val is24Hour = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
        val twoDigits: (Int) -> String = { "%02d".format(it) }
        if (is24Hour) {
            WheelAt(73.6f, selection.hour, (0..23).toList(), twoDigits, ChronoField.HOUR_OF_DAY) { onSelectionChange(selection.withHour(it)) }
            WheelAt(149f, selection.minute,(0..59).toList(), twoDigits, ChronoField.MINUTE_OF_HOUR) { onSelectionChange(selection.withMinute(it)) }
        } else {
            val middle = DatePanelSize.TIME.w / 2f
            val symbols = java.text.DateFormatSymbols(Locale.getDefault(Locale.Category.FORMAT))
            WheelAt(middle - 60f,hourOn12HourClock(selection.hour), (1..12).toList(), { "$it" }, ChronoField.HOUR_OF_DAY) {
                onSelectionChange(selection.withHour(hourOfDay(it, pm = selection.hour >= 12)))
            }
            WheelAt(middle,selection.minute, (0..59).toList(), twoDigits, ChronoField.MINUTE_OF_HOUR) { onSelectionChange(selection.withMinute(it)) }
            WheelAt(middle + 60f,selection.hour >= 12, listOf(false, true), { symbols.amPmStrings[if (it) 1 else 0] }, ChronoField.AMPM_OF_DAY) {
                onSelectionChange(selection.withHour(hourOfDay(hourOn12HourClock(selection.hour), pm = it)))
            }
        }
    }
}

private fun Modifier.panelMotion(motion: DatePanelMotion, origin: androidx.compose.ui.graphics.TransformOrigin) =
    this.then(Modifier.graphicsLayer {
        scaleX = motion.scale; scaleY = motion.scale; alpha = motion.alpha; transformOrigin = origin
    })

@androidx.compose.runtime.Stable
internal class DatePanelMotion {
    var scale by androidx.compose.runtime.mutableFloatStateOf(1f)
    var alpha by androidx.compose.runtime.mutableFloatStateOf(1f)

    suspend fun run(opening: Boolean) {
        var start = -1L
        while (true) {
            val done = androidx.compose.runtime.withFrameNanos { now ->
                if (start < 0) start = now
                val t = (now - start) / 1e9f
                if (opening) {
                    scale = 1f - 0.28f * kotlin.math.exp(-t / 0.036f)
                    alpha = 1f - kotlin.math.exp(-t / 0.009f)
                    if (t >= 0.2f) { scale = 1f; alpha = 1f; true } else false
                } else {
                    val p = (t / 0.04f).coerceAtMost(1f)
                    scale = 1f - 0.17f * p
                    alpha = 1f - p
                    p >= 1f
                }
            }
            if (done) break
        }
    }
}
