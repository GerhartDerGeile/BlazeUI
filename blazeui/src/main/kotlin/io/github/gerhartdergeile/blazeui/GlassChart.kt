package io.github.gerhartdergeile.blazeui

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.modifier.modifierLocalConsumer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

internal sealed interface ChartMark {
    var color: Color?

    data class Bar(override var color: Color?, val xLabel: String?, val x: Float, val y: Float, var group: String? = null) : ChartMark

    data class Line(override var color: Color?, val xLabel: String?, val x: Float, val y: Float) : ChartMark
}

/**
 * Without it the mark takes an explicit `Modifier.tint` above the chart if there is one, else Charts' first palette
 * colour.
 */
class BlazeChartMarkSpec internal constructor(internal val mark: ChartMark) {
    /** SwiftUI `.foregroundStyle(color)` on a mark. */
    fun foregroundStyle(color: Color): BlazeChartMarkSpec {
        mark.color = color
        return this
    }

    /**
     * SwiftUI `.foregroundStyle(by)` on a `BarMark`: the mark joins group [by] — its colour comes from the charts
     * palette scale in order of the group's first appearance, the groups' bars stack per category and the chart draws
     * the automatic legend.
     *
     * **Named limit:** the group colour applies to bar segments only.
     */
    fun foregroundStyle(by: String): BlazeChartMarkSpec {
        (mark as? ChartMark.Bar)?.group = by
        return this
    }
}

/**
 * What a [BlazeChart] body declares: `BarMark`/`LineMark` calls record marks. [T] is the chart's data element type
 * (unused here; the data form of [BlazeChart] passes each element to the body).
 */
class BlazeChartScope<T> {
    internal val marks = mutableListOf<ChartMark>()

    /** SwiftUI `BarMark(x:y)` over a category: a bar over [x] rising to [y]. */
    fun BarMark(x: String, y: Float): BlazeChartMarkSpec =
        record(ChartMark.Bar(null, x, 0f, y))

    /** SwiftUI `BarMark(x:y)` over a number: a bar at numeric [x] rising to [y]. */
    fun BarMark(x: Float, y: Float): BlazeChartMarkSpec =
        record(ChartMark.Bar(null, null, x, y))

    /** SwiftUI `LineMark(x:y)` over a category: a line point over [x] at [y]. */
    fun LineMark(x: String, y: Float): BlazeChartMarkSpec =
        record(ChartMark.Line(null, x, 0f, y))

    /** SwiftUI `LineMark(x:y)` over a number: a line point at numeric [x] and [y]. */
    fun LineMark(x: Float, y: Float): BlazeChartMarkSpec =
        record(ChartMark.Line(null, null, x, y))

    private fun record(mark: ChartMark): BlazeChartMarkSpec {
        val valid = when (mark) {
            is ChartMark.Bar -> mark.x.isFinite() && mark.y.isFinite()
            is ChartMark.Line -> mark.x.isFinite() && mark.y.isFinite()
        }
        if (valid) marks += mark
        return BlazeChartMarkSpec(mark)
    }
}

/**
 * SwiftUI `Chart { … }`: a bar/line diagram over the marks its body declares, with the automatic axes iOS draws by
 * default.
 *
 * ```
 * BlazeChart(Modifier.height(180.dp)) {
 *     BarMark("Mon", 3f)
 *     BarMark("Tue", 5f)
 * }
 * ```
 */
@Composable
fun BlazeChart(modifier: Modifier = Modifier, content: BlazeChartScope<Nothing>.() -> Unit) {
    val scope = BlazeChartScope<Nothing>()
    scope.content()
    GlassChartCanvas(modifier, scope.marks)
}

/**
 * SwiftUI `Chart(data) { element in … }`: the body runs once per element of [data] and declares that element's marks,
 * in order.
 *
 * ```
 * BlazeChart(data, Modifier.height(180.dp)) { point ->
 *     BarMark(point.tag, point.value)
 * }
 * ```
 */
@Composable
fun <T> BlazeChart(data: List<T>, modifier: Modifier = Modifier, content: BlazeChartScope<T>.(element: T) -> Unit) {
    val scope = BlazeChartScope<T>()
    data.forEach { scope.content(it) }
    GlassChartCanvas(modifier, scope.marks)
}

@Composable
private fun GlassChartCanvas(modifier: Modifier, marks: List<ChartMark>) {
    val dark = isBlazeDark()
    var tint by remember { mutableStateOf<Color?>(null) }
    val tintModifier = Modifier.modifierLocalConsumer { tint = ModifierLocalTint.current }
    val defaultColor = tint ?: GlassChartMath.paletteColor(dark)
    val measurer = rememberTextMeasurer()
    val labelStyle: TextStyle = BlazeTextStyle.Caption2.textStyle(GlassListColors.secondaryLabel(dark), blazeBoldText())
    val spoken = remember(marks) { GlassChartMath.spokenMarks(marks) }
    Canvas(modifier.then(tintModifier).height(180.dp).fillMaxSize().semantics { contentDescription = spoken }) {
        if (marks.isEmpty()) return@Canvas
        val pt = density
        val layout = GlassChartMath.layout(marks)
        val xTextHeight = if (layout.xLabels.isEmpty()) 0f else measurer.measure("0", labelStyle).size.height.toFloat()
        val yLabelResults = layout.yTicks.map { measurer.measure(it.second, labelStyle) }
        val yLabelW = yLabelResults.maxOfOrNull { it.size.width.toFloat() } ?: 0f
        val plotLeft = 0f
        val plotTop = 0f
        val plotRight = size.width - yLabelW - GlassChartMath.Y_LABEL_GAP * pt - GlassChartMath.Y_LABEL_TRAILING * pt
        val legendGroups = GlassChartMath.groupDomain(marks)
        val legendReserve = if (legendGroups.isEmpty()) 0f else GlassChartMath.LEGEND_RESERVE * pt
        val plotBottom = size.height - (if (layout.xLabels.isEmpty()) 0f else xTextHeight + GlassChartMath.X_LABEL_GAP * pt) - legendReserve
        val plotW = (plotRight - plotLeft).coerceAtLeast(0f)
        val plotH = (plotBottom - plotTop).coerceAtLeast(0f)
        fun xPx(indexF: Float): Float = plotLeft + indexF * plotW
        fun yPx(value: Float): Float = plotTop + (1f - (value - layout.yMin) / (layout.yMax - layout.yMin)) * plotH

        val hGrid = GlassChartMath.horizontalGridColor(dark)
        for ((tick, _) in layout.yTicks) {
            val y = yPx(tick)
            drawLine(hGrid, Offset(plotLeft, y), Offset(plotRight, y), GlassChartMath.GRID_WIDTH * pt)
        }
        val vGrid = GlassChartMath.verticalGridColor(dark)
        val dash = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
            floatArrayOf(GlassChartMath.DASH * pt, GlassChartMath.DASH * pt))
        for (f in layout.vLines) {
            val x = xPx(f)
            drawLine(vGrid, Offset(x, plotTop), Offset(x, plotBottom + GlassChartMath.VLINE_OVERHANG * pt),
                GlassChartMath.GRID_WIDTH * pt, pathEffect = dash)
        }
        layout.yTicks.forEachIndexed { i, (tick, _) ->
            val result = yLabelResults[i]
            drawText(result, topLeft = Offset(size.width - GlassChartMath.Y_LABEL_TRAILING * pt - result.size.width.toFloat(),
                yPx(tick) - result.size.height / 2f))
        }
        for ((label, cx) in layout.xLabels) {
            val measured = measurer.measure(label, labelStyle)
            drawText(measured, topLeft = Offset(xPx(cx) - measured.size.width / 2f, plotBottom + GlassChartMath.X_LABEL_GAP * pt))
        }

        val barWidthPx = layout.barWidth * plotW
        for (segment in GlassChartMath.barSegments(marks)) {
            val mark = segment.mark
            val cx = xPx(layout.indexOf(mark))
            val clippedBase = segment.base.coerceIn(layout.yMin, layout.yMax)
            val clippedEnd = segment.end.coerceIn(layout.yMin, layout.yMax)
            val yBase = yPx(clippedBase)
            val yValue = yPx(clippedEnd)
            val top = minOf(yValue, yBase)
            val bottom = maxOf(yValue, yBase)
            val h = bottom - top
            if (h <= 0f) continue
            val x0 = cx - barWidthPx / 2f
            val x1 = cx + barWidthPx / 2f
            val r = (GlassChartMath.BAR_CORNER * pt).coerceAtMost(barWidthPx / 2f).coerceAtMost(h)
            val roundTop = segment.roundedFar && segment.end >= segment.base
            val roundBottom = segment.roundedFar && segment.end < segment.base
            val path = Path().apply {
                moveTo(x0, bottom)
                if (roundTop) {
                    lineTo(x0, top + r)
                    quadraticTo(x0, top, x0 + r, top)
                    lineTo(x1 - r, top)
                    quadraticTo(x1, top, x1, top + r)
                } else {
                    lineTo(x0, top)
                    lineTo(x1, top)
                }
                if (roundBottom) {
                    lineTo(x1, bottom - r)
                    quadraticTo(x1, bottom, x1 - r, bottom)
                    lineTo(x0 + r, bottom)
                    quadraticTo(x0, bottom, x0, bottom - r)
                } else {
                    lineTo(x1, bottom)
                }
                close()
            }
            drawPath(path, GlassChartMath.barColor(mark, marks, dark, defaultColor))
        }
        val linePoints = marks.filterIsInstance<ChartMark.Line>()
        if (linePoints.size > 1) {
            val segmentColors = GlassChartMath.lineSegmentColors(linePoints, defaultColor)
            for (i in 1 until linePoints.size) {
                val a = linePoints[i - 1]
                val b = linePoints[i]
                drawLine(
                    segmentColors[i - 1],
                    Offset(xPx(layout.indexOf(a)), yPx(a.y)),
                    Offset(xPx(layout.indexOf(b)), yPx(b.y)),
                    GlassChartMath.LINE_WIDTH * pt,
                    StrokeCap.Round,
                )
            }
        }
        if (legendGroups.isNotEmpty()) {
            val swatchPx = GlassChartMath.LEGEND_SWATCH * pt
            val centreY = size.height - GlassChartMath.LEGEND_BOTTOM * pt - swatchPx / 2f
            var entryX = plotLeft
            for (group in legendGroups) {
                drawCircle(
                    GlassChartMath.groupColor(marks, group, dark),
                    swatchPx / 2f,
                    Offset(entryX + swatchPx / 2f, centreY),
                )
                val text = measurer.measure(group, labelStyle)
                drawText(
                    text,
                    topLeft = Offset(
                        entryX + swatchPx + GlassChartMath.LEGEND_SWATCH_TEXT_GAP * pt,
                        centreY - text.size.height / 2f,
                    ),
                )
                entryX += swatchPx + GlassChartMath.LEGEND_SWATCH_TEXT_GAP * pt + text.size.width.toFloat() +
                    GlassChartMath.LEGEND_ENTRY_GAP * pt
            }
        }
    }
}

internal class ChartLayout(
    val yMin: Float,
    val yMax: Float,
    val yTicks: List<Pair<Float, String>>,
    val xLabels: List<Pair<String, Float>>,
    val barWidth: Float,
    val vLines: List<Float>,
    private val categories: Map<String, Float>,
    private val numericPos: (Float) -> Float,
) {
    fun indexOf(mark: ChartMark): Float = when (mark) {
        is ChartMark.Bar -> mark.xLabel?.let { categories.getValue(it) } ?: numericPos(mark.x)
        is ChartMark.Line -> mark.xLabel?.let { categories.getValue(it) } ?: numericPos(mark.x)
    }
}

internal object GlassChartMath {
    const val Y_LABEL_GAP = 4.5f
    const val Y_LABEL_TRAILING = 1.5f
    const val X_LABEL_GAP = 5f
    const val GRID_WIDTH = 0.5f
    const val DASH = 2f
    const val VLINE_OVERHANG = 13f
    const val BAR_CORNER = 2.5f
    const val LEGEND_SWATCH = 7.3f
    const val LEGEND_SWATCH_TEXT_GAP = 6.3f
    const val LEGEND_ENTRY_GAP = 10.3f
    const val LEGEND_BOTTOM = 2.3f
    const val LEGEND_RESERVE = 15f
    const val LINE_WIDTH = 2f
    const val BAR_BAND_FRACTION = 0.7f

    fun paletteColor(dark: Boolean): Color = if (dark) Color(0, 210, 224) else Color(0, 195, 208)

    private val GROUP_PALETTE_LIGHT = listOf(Color(0, 136, 255), Color(52, 199, 89), Color(255, 141, 40), Color(203, 48, 224))
    private val GROUP_PALETTE_DARK = listOf(Color(0, 145, 255), Color(48, 209, 88), Color(255, 146, 48), Color(219, 52, 242))

    fun groupPaletteColor(dark: Boolean, index: Int): Color {
        val palette = if (dark) GROUP_PALETTE_DARK else GROUP_PALETTE_LIGHT
        return palette[((index % palette.size) + palette.size) % palette.size]
    }

    fun groupDomain(marks: List<ChartMark>): List<String> =
        marks.filterIsInstance<ChartMark.Bar>().mapNotNull { it.group }.distinct()

    fun groupColor(marks: List<ChartMark>, group: String, dark: Boolean): Color {
        val explicit = marks.filterIsInstance<ChartMark.Bar>().firstOrNull { it.group == group && it.color != null }?.color
        if (explicit != null) return explicit
        return groupPaletteColor(dark, groupDomain(marks).indexOf(group).coerceAtLeast(0))
    }

    fun barColor(bar: ChartMark.Bar, marks: List<ChartMark>, dark: Boolean, default: Color): Color =
        bar.color ?: bar.group?.let { groupColor(marks, it, dark) } ?: default

    fun spokenMarks(marks: List<ChartMark>): String = marks.joinToString(", ") { mark ->
        when (mark) {
            is ChartMark.Bar -> listOfNotNull(mark.xLabel ?: spokenNumber(mark.x), mark.group).joinToString(" ") + ": " + spokenNumber(mark.y)
            is ChartMark.Line -> (mark.xLabel ?: spokenNumber(mark.x)) + ": " + spokenNumber(mark.y)
        }
    }

    private fun spokenNumber(value: Float): String = java.text.NumberFormat.getNumberInstance().format(value)

    internal data class BarSegment(val mark: ChartMark.Bar, val base: Float, val end: Float, val roundedFar: Boolean)

    fun barSegments(marks: List<ChartMark>): List<BarSegment> {
        val bars = marks.filterIsInstance<ChartMark.Bar>()
        val groups = groupDomain(marks)
        val resolved = mutableMapOf<Int, BarSegment>()
        for ((index, bar) in bars.withIndex()) {
            if (bar.group == null) resolved[index] = BarSegment(bar, 0f, bar.y, roundedFar = true)
        }
        val posEdge = mutableMapOf<Any, Float>()
        val negEdge = mutableMapOf<Any, Float>()
        fun categoryKey(bar: ChartMark.Bar): Any = bar.xLabel ?: bar.x
        for (group in groups) {
            for ((index, bar) in bars.withIndex()) {
                if (bar.group != group) continue
                val key = categoryKey(bar)
                if (bar.y >= 0f) {
                    val base = posEdge[key] ?: 0f
                    resolved[index] = BarSegment(bar, base, base + bar.y, roundedFar = false)
                    posEdge[key] = base + bar.y
                } else {
                    val base = negEdge[key] ?: 0f
                    resolved[index] = BarSegment(bar, base, base + bar.y, roundedFar = false)
                    negEdge[key] = base + bar.y
                }
            }
        }
        val lastPos = mutableMapOf<Any, Int>()
        val lastNeg = mutableMapOf<Any, Int>()
        for (group in groups) {
            for ((index, bar) in bars.withIndex()) {
                if (bar.group != group) continue
                if (bar.y >= 0f) lastPos[categoryKey(bar)] = index else lastNeg[categoryKey(bar)] = index
            }
        }
        for (index in lastPos.values) resolved[index]?.let { resolved[index] = it.copy(roundedFar = true) }
        for (index in lastNeg.values) resolved[index]?.let { resolved[index] = it.copy(roundedFar = true) }
        return bars.indices.map { resolved.getValue(it) }
    }

    fun horizontalGridColor(dark: Boolean): Color = if (dark) Color(75, 75, 78) else Color(211, 211, 213)

    fun verticalGridColor(dark: Boolean): Color = if (dark) Color(90, 90, 94) else Color(197, 197, 199)

    fun niceStep(range: Float, target: Int = 3): Float {
        if (range <= 0f || !range.isFinite()) return 1f
        val raw = range / target
        val mag = 10f.pow(floor(log10(raw)))
        val norm = raw / mag
        val nice = when {
            norm < 1.5f -> 1f
            norm < 3.5f -> 2f
            norm < 7.5f -> 5f
            else -> 10f
        }
        return nice * mag
    }

    fun barEnds(value: Float, lo: Float, hi: Float): Pair<Float, Float> =
        value.coerceIn(lo, hi) to 0f.coerceIn(lo, hi)

    fun lineSegmentColors(points: List<ChartMark.Line>, default: Color): List<Color> =
        points.drop(1).map { it.color ?: default }

    fun tickLabel(value: Float): String {
        val locale = java.util.Locale.getDefault(java.util.Locale.Category.FORMAT)
        val r = value.roundToInt().toFloat()
        if (abs(value - r) < 1e-4f) return "%d".format(locale, r.roundToInt())
        val symbols = java.text.DecimalFormatSymbols.getInstance(locale)
        return "%.2f".format(locale, value).trimEnd(symbols.zeroDigit).trimEnd(symbols.decimalSeparator)
    }

    fun layout(marks: List<ChartMark>): ChartLayout {
        val ys = barSegments(marks).flatMap { listOf(it.base, it.end) } +
            marks.filterIsInstance<ChartMark.Line>().map { it.y }
        var lo = ys.min()
        var hi = ys.max()
        if (lo > 0f) lo = 0f
        if (hi < 0f) hi = 0f
        if (hi == lo) { hi = lo + 1f }
        val step = niceStep(hi - lo)
        val yMin = floor(lo / step) * step
        var yMax = kotlin.math.ceil(hi / step) * step
        if (yMax == yMin) yMax += step
        val ticks = mutableListOf<Pair<Float, String>>()
        var t = yMin
        var guard = 0
        while (t <= yMax + step * 0.01f && guard++ < 100) {
            ticks += t to tickLabel(t)
            t += step
        }

        val cats = marks.mapNotNull { when (it) { is ChartMark.Bar -> it.xLabel; is ChartMark.Line -> it.xLabel } }
        val distinct = cats.distinct()
        val categories = distinct.mapIndexed { i, c -> c to (i + 0.5f) / distinct.size }.toMap()
        val numericXs: List<Float> = marks.mapNotNull { mark ->
            when (mark) {
                is ChartMark.Bar -> if (mark.xLabel == null) mark.x else null
                is ChartMark.Line -> if (mark.xLabel == null) mark.x else null
            }
        }
        val xLabels: List<Pair<String, Float>>
        val vLines: List<Float>
        val numericPos: (Float) -> Float
        if (distinct.isNotEmpty()) {
            xLabels = distinct.map { it to categories.getValue(it) }
            vLines = (0..distinct.size).map { it.toFloat() / distinct.size }
            numericPos = { it }
        } else if (numericXs.isNotEmpty()) {
            var xLo = numericXs.min(); var xHi = numericXs.max()
            if (xHi == xLo) { xHi += 1f }
            val xStep = niceStep(xHi - xLo)
            val xMin = floor(xLo / xStep) * xStep
            val xMax = kotlin.math.ceil(xHi / xStep) * xStep
            val span = (xMax - xMin).takeIf { it > 0f } ?: 1f
            numericPos = { value -> (value - xMin) / span }
            val labels = mutableListOf<Pair<String, Float>>()
            var xt = xMin; var g = 0
            while (xt <= xMax + xStep * 0.01f && g++ < 100) {
                labels += tickLabel(xt) to ((xt - xMin) / span)
                xt += xStep
            }
            xLabels = labels
            vLines = labels.map { it.second }
        } else {
            xLabels = emptyList()
            vLines = emptyList()
            numericPos = { it }
        }
        val barWidth = if (distinct.isNotEmpty()) {
            BAR_BAND_FRACTION / distinct.size
        } else {
            val positions = numericXs.map(numericPos).sorted()
            var nearest = Float.POSITIVE_INFINITY
            for (i in 1 until positions.size) {
                val gap = positions[i] - positions[i - 1]
                if (gap > 0f) nearest = minOf(nearest, gap)
            }
            if (nearest.isFinite()) BAR_BAND_FRACTION * nearest else 0.25f
        }
        return ChartLayout(yMin, yMax, ticks, xLabels, barWidth, vLines, categories, numericPos)
    }
}
