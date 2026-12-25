@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package io.github.gerhartdergeile.blazeui

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.Path
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.modifier.modifierLocalConsumer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

internal object FormFills {
    fun tertiary(dark: Boolean) = Color(118, 118, 128, if (dark) 61 else 31)

    fun system(dark: Boolean) = Color(120, 120, 128, if (dark) 92 else 51)
}

@Composable
internal fun rememberAccent(): Pair<Modifier, Color> {
    var tint by remember { mutableStateOf<Color?>(null) }
    val dark = isBlazeDark()
    val blue = if (dark) SystemColors.blue.second else SystemColors.blue.first
    return Modifier.modifierLocalConsumer { tint = ModifierLocalTint.current } to (tint ?: blue)
}

/**
 * SwiftUI `Stepper(title, value:in:step)` in a list row: [title] on the leading side, the iOS "− | +" capsule at the
 * trailing end. A tap on a half steps [value] by [step] within [bounds] as the finger lifts; held, it repeats with
 * UIKit's timing. At a bound that half is greyed and does nothing.
 *
 * ```
 * item { BlazeStepper("Count: $steps", steps, { steps = it }, bounds = 0..20) }
 * ```
 */
@Composable
fun BlazeStepper(title: String, value: Int, onValueChange: (Int) -> Unit, modifier: Modifier = Modifier,
    bounds: IntRange? = null, step: Int = 1) {
    require(step > 0) { "step must be positive" }
    val dark = isBlazeDark()
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onValueChange)
    val range by rememberUpdatedState(bounds)
    val currentStep by rememberUpdatedState(step)
    val canDown = stepperTarget(value, -1, step, bounds) != null
    val canUp = stepperTarget(value, 1, step, bounds) != null
    var pressed by remember { mutableIntStateOf(0) }
    fun stepBy(sign: Int) { stepperTarget(current, sign, currentStep, range)?.let { change(it) } }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        BlazeText(title, Modifier.weight(1f).padding(end = FormRowMeasurePolicy.GAP.dp))
        val ink = LocalBlazeContentColor.current
        val off = GlassListColors.tertiaryLabel(dark)
        Box(Modifier.size(94.dp, 32.dp).pointerInput(Unit) {
            coroutineScope {
                val scope = this
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val sign = if (down.position.x < size.width / 2f) -1 else 1
                    pressed = sign
                    var count = 0
                    val repeat = scope.launch {
                        delay(500)
                        while (true) {
                            count++
                            stepBy(sign)
                            delay(when { count <= 3 -> 500L; count <= 18 -> 100L; else -> 50L })
                        }
                    }
                    try {
                        val lifted = liftedWithoutTakeover(down.id) { pass -> awaitPointerEvent(pass).changes }
                        repeat.cancel()
                        if (lifted && count == 0) stepBy(sign)
                    } finally {
                        repeat.cancel()
                        pressed = 0
                    }
                }
            }
        }) {
            Canvas(Modifier.fillMaxSize()) {
                val pt = density
                drawRoundRect(FormFills.tertiary(dark), cornerRadius = CornerRadius(16f * pt))
                if (pressed != 0) {
                    val half = size.width / 2f
                    drawRoundRect(FormFills.system(dark), topLeft = Offset(if (pressed < 0) 0f else half, 0f),
                        size = Size(half, size.height), cornerRadius = CornerRadius(16f * pt))
                }
                val divider = if (dark) Color(101, 101, 106) else Color(185, 185, 188)
                drawRect(divider, Offset(46.67f * pt, 4f * pt), Size(1f * pt, 24f * pt))
                val cy = 16f * pt
                val stroke = 1.67f * pt
                val minusX = 23.33f * pt
                val plusX = (47.67f + 23.17f) * pt
                val half = 12.67f * pt / 2f
                drawLine(if (canDown) ink else off, Offset(minusX - half, cy), Offset(minusX + half, cy), stroke, StrokeCap.Round)
                val plus = if (canUp) ink else off
                drawLine(plus, Offset(plusX - half, cy), Offset(plusX + half, cy), stroke, StrokeCap.Round)
                drawLine(plus, Offset(plusX, cy - half), Offset(plusX, cy + half), stroke, StrokeCap.Round)
            }
            Row(Modifier.fillMaxSize()) {
                listOf(-1 to canDown, 1 to canUp).forEach { (sign, enabled) ->
                    val name = stringResource(if (sign < 0) R.string.blazeui_decrement else R.string.blazeui_increment)
                    Box(Modifier.weight(1f).fillMaxHeight().semantics {
                        contentDescription = name
                        stateDescription = title
                        role = Role.Button
                        onClick { stepBy(sign); true }
                        if (!enabled) disabled()
                    })
                }
            }
        }
    }
}

internal fun stepperTarget(value: Int, sign: Int, step: Int, bounds: IntRange?): Int? {
    val next = value.toLong() + sign.toLong() * step
    if (bounds == null) return next.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
    if (bounds.isEmpty()) return null
    val low = bounds.first.toLong(); val high = bounds.last.toLong()
    return when {
        value > high -> if (sign < 0) next.coerceIn(low, high).toInt() else null
        value < low -> if (sign > 0) next.coerceIn(low, high).toInt() else null
        else -> next.takeIf { it in low..high }?.toInt()
    }
}

internal inline fun liftedWithoutTakeover(id: PointerId, next: (PointerEventPass) -> List<PointerInputChange>): Boolean {
    while (true) {
        val change = next(PointerEventPass.Main).firstOrNull { it.id == id } ?: return false
        if (change.isConsumed) return false
        if (!change.pressed) return true
        if (next(PointerEventPass.Final).any { it.id == id && it.isConsumed }) return false
    }
}

/**
 * SwiftUI `Gauge(value:in) { Text(label) } currentValueLabel: { Text(…) }` in its iPhone style: the label centred above
 * a 16 pt capsule filled to [value] in the accent colour, the current value centred below.
 *
 * ```
 * item { BlazeGauge(progress, "Storage", currentValueLabel = progress.formattedPercent()) }
 * ```
 */
@Composable
fun BlazeGauge(value: Float, label: String, modifier: Modifier = Modifier, currentValueLabel: String? = null,
    bounds: ClosedFloatingPointRange<Float> = 0f..1f) {
    val (accentModifier, accent) = rememberAccent()
    val (scaleModifier, k) = rememberControlScale()
    val dark = isBlazeDark()
    val fraction = sliderFraction(value, bounds)
    Column(modifier.fillMaxWidth().then(accentModifier).then(scaleModifier), horizontalAlignment = Alignment.CenterHorizontally) {
        BlazeText(label)
        Spacer(Modifier.height((10.83f * k).dp))
        Canvas(Modifier.fillMaxWidth().height((16f * k).dp)) {
            val r = CornerRadius(size.height / 2f)
            drawRoundRect(FormFills.tertiary(dark), cornerRadius = r)
            if (fraction > 0f) drawRoundRect(accent, size = Size(maxOf(size.width * fraction, size.height), size.height), cornerRadius = r)
        }
        if (currentValueLabel != null) {
            Spacer(Modifier.height((6.83f * k).dp))
            BlazeText(currentValueLabel)
        }
    }
}

/**
 * SwiftUI `ProgressView(value:total)`: a bar 4 pt high over the width it is offered, its track in systemFill and the
 * done part in the accent colour.
 */
@Composable
fun BlazeProgressView(value: Float, modifier: Modifier = Modifier, total: Float = 1f) {
    val (accentModifier, accent) = rememberAccent()
    val dark = isBlazeDark()
    val fraction = if (total > 0f) (value / total).coerceIn(0f, 1f) else 0f
    Canvas(modifier.fillMaxWidth().height(4.dp).then(accentModifier)) {
        val r = CornerRadius(size.height / 2f)
        drawRoundRect(FormFills.system(dark), cornerRadius = r)
        if (fraction > 0f) drawRoundRect(accent, size = Size(size.width * fraction, size.height), cornerRadius = r)
    }
}

/**
 * SwiftUI `ProgressView` / `ProgressView(title)`: the iOS spinner in the accent colour, with [title] below it in
 * secondaryLabel. Like the gauge it grows with the text size ([rememberControlScale]).
 *
 * Title box 6.5 pt below the spinner.) aus derselben Regel
 */
@Composable
fun BlazeProgressView(title: String? = null, modifier: Modifier = Modifier) {
    val (accentModifier, accent) = rememberAccent()
    val (scaleModifier, k) = rememberControlScale()
    Column(modifier.then(accentModifier).then(scaleModifier), horizontalAlignment = Alignment.CenterHorizontally) {
        GlassSpinner(accent, k)
        if (title != null) {
            Spacer(Modifier.height((6.5f * k).dp))
            BlazeText(title, foregroundStyle = BlazeHierarchicalShapeStyle.Secondary)
        }
    }
}

@Composable
internal fun GlassSpinner(color: Color, k: Float, modifier: Modifier = Modifier) {
    var frame by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        var start = -1L
        while (true) withFrameNanos { now ->
            if (start < 0) start = now
            frame = (floor((now - start) / 50_000_000.0).toLong() % 16).toInt()
        }
    }
    Canvas(modifier.size((20f * k).dp)) { drawSpinner(color, frame / 2f, k) }
}

private fun DrawScope.drawSpinner(color: Color, head: Float, scale: Float = 1f) {
    val pt = density * scale
    val c = Offset(size.width / 2f, size.height / 2f)
    val width = 2.5f * pt
    val inner = 3.4f * pt + width / 2f
    val outer = 10.1f * pt - width / 2f
    for (k in 0 until 8) {
        val behind = ((head - k) % 8f + 8f) % 8f
        val alpha = maxOf(0.27f, 0.78f - 0.145f * behind)
        val a = k * PI.toFloat() / 4f
        val dir = Offset(cos(a), sin(a))
        drawLine(color.copy(alpha = color.alpha * alpha), c + dir * inner, c + dir * outer, width, StrokeCap.Round)
    }
}

/**
 * SwiftUI `LabeledContent(title, value)` in a list row: [title] on the leading side, [value] at the trailing end in
 * secondaryLabel.
 */
@Composable
fun BlazeLabeledContent(title: String, value: String, modifier: Modifier = Modifier) {
    FormLabeledRow(title, modifier.semantics(mergeDescendants = true) {}) {
        BlazeText(value, foregroundStyle = BlazeHierarchicalShapeStyle.Secondary)
    }
}

/**
 * SwiftUI `Picker(title, selection) { ForEach(options) { Text(…) } }` in a `Form` row (the `.menu` style SwiftUI picks
 * there): [title] on the leading side, the chosen option at the trailing end in the accent colour with the iOS
 * "chevron.up.chevron.down"; a tap opens the glass menu with a checkmark at the chosen option.
 *
 * ```
 * item { BlazePicker("Flavor", flavor, { flavor = it }, listOf("Vanilla", "Chocolate")) }
 * ```
 *
 * With `Modifier.pickerStyle(BlazePickerStyle.Wheel)` it is UIKit's wheel instead (see [BlazePickerStyle]).
 */
@Composable
fun <T> BlazePicker(title: String, selection: T, onSelectionChange: (T) -> Unit, options: List<T>,
    modifier: Modifier = Modifier, label: (T) -> String = { it.toString() }) {
    if (pickerStyleOf(modifier) == BlazePickerStyle.Wheel) {
        GlassWheel(selection, onSelectionChange, options, label, modifier, accessibilityLabel = title)
        return
    }
    if (pickerStyleOf(modifier) == BlazePickerStyle.Inline) {
        InlinePickerBlock(title, selection, onSelectionChange, options, label, modifier)
        return
    }
    if (pickerStyleOf(modifier) == BlazePickerStyle.Palette) {
        PalettePickerRow(selection, onSelectionChange, options, modifier, label)
        return
    }
    if (pickerStyleOf(modifier) == BlazePickerStyle.NavigationLink) {
        val pushPicker = LocalPickerPagePush.current
        val (accentModifier, accent) = rememberAccent()
        val dark = isBlazeDark()
        val selectionNow = rememberUpdatedState(selection)
        val optionsNow = rememberUpdatedState(options)
        val labelNow = rememberUpdatedState(label)
        val changeNow = rememberUpdatedState(onSelectionChange)
        val rowModifier = modifier.then(accentModifier)
            .then(if (pushPicker != null) Modifier.clickable(role = Role.Button) {
                pushPicker(livePickerPageRequest(title, { selectionNow.value }, { optionsNow.value },
                    { labelNow.value(it) }, accent) { changeNow.value(it) })
            } else Modifier)
        FormLabeledRow(title, rowModifier) {
            ValueWithAccessory(PickerMath.VALUE_CHEVRON_GAP, { Chevron(GlassListColors.tertiaryLabel(dark)) }) {
                androidx.compose.runtime.CompositionLocalProvider(LocalBlazeContentColor provides GlassListColors.secondaryLabel(dark)) {
                    BlazeText(label(selection), lineLimit = 1)
                }
            }
        }
        return
    }
    val (accentModifier, accent) = rememberAccent()
    FormLabeledRow(title, modifier.then(accentModifier).semantics(mergeDescendants = true) {}) {
        BlazeMenu(label = {
            ValueWithAccessory(7f, { Canvas(Modifier.size(8.33.dp, 12.33.dp)) { drawUpDownChevrons(accent) } }) {
                androidx.compose.runtime.CompositionLocalProvider(LocalBlazeContentColor provides accent) {
                    BlazeText(label(selection), lineLimit = 1)
                }
            }
        }) {
            Picker(title, selection, onSelectionChange, options, label = label)
        }
    }
}

internal object PickerMath {
    const val VALUE_CHEVRON_GAP = 12.6f
}

@Composable
internal fun <T> InlinePickerBlock(title: String, selection: T, onSelectionChange: (T) -> Unit, options: List<T>,
    label: (T) -> String, modifier: Modifier = Modifier) {
    val (accentModifier, accent) = rememberAccent()
    val dark = isBlazeDark()
    Column(modifier.then(accentModifier)) {
        InlinePickerTitleRow(title)
        options.forEach { option ->
            InlinePickerSeparator(dark)
            InlinePickerOptionRow(label(option), option == selection, accent, accentModifier) {
                onSelectionChange(option)
            }
        }
    }
}

@Composable
internal fun InlinePickerTitleRow(title: String) {
    BlazeText(title)
}

@Composable
internal fun InlinePickerOptionRow(text: String, selected: Boolean, accent: Color, accentModifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.selectable(selected, role = Role.RadioButton) { onClick() }
            else Modifier.semantics { this.selected = selected }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BlazeText(text, Modifier.weight(1f))
        if (selected) {
            Canvas(Modifier.then(accentModifier).size(InlinePickerMath.CHECK_SIZE.dp)) {
                val d = size.minDimension
                val p = Path().apply {
                    moveTo(0.10f * d, 0.54f * d)
                    lineTo(0.38f * d, 0.82f * d)
                    lineTo(0.90f * d, 0.16f * d)
                }
                drawPath(p, accent, style = androidx.compose.ui.graphics.drawscope.Stroke(
                    1.8f * density, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            }
            Spacer(Modifier.width(InlinePickerMath.CHECK_TRAILING_END.dp))
        }
    }
}

@Composable
private fun InlinePickerSeparator(dark: Boolean) {
    Box(Modifier.fillMaxWidth().padding(start = GlassListMetrics.ROW_LEADING.dp, end = GlassListMetrics.ROW_TRAILING.dp)
        .height(GlassListMetrics.SEPARATOR.dp)
        .background(GlassListColors.separator(dark)))
}

internal object InlinePickerMath {
    const val CHECK_SIZE = 17f
    const val CHECK_TRAILING_END = 4.7f
}

@Composable
internal fun <T> PalettePickerRow(selection: T, onSelectionChange: (T) -> Unit, options: List<T>,
    modifier: Modifier = Modifier, label: (T) -> String = { it.toString() }) {
    val (accentModifier, accent) = rememberAccent()
    val dark = isBlazeDark()
    val track = if (dark) Color(49, 49, 54) else Color(238, 238, 239)
    val segment = if (dark) Color(105, 105, 111) else Color.White
    Box(modifier.then(accentModifier).fillMaxWidth().layout { measurable, constraints ->
        val extra = (10 * density).roundToInt()
        val grown = if (constraints.maxHeight == Int.MAX_VALUE) constraints
            else constraints.copy(maxHeight = constraints.maxHeight + extra)
        val p = measurable.measure(grown)
        layout(p.width, (p.height - extra).coerceAtLeast(0)) { p.place(0, -extra / 2) }
    }) {
        Row(
            Modifier.fillMaxWidth().height(PaletteMath.TRACK_HEIGHT.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(PaletteMath.TRACK_HEIGHT.dp / 2))
                .background(track),
        ) {
            options.forEach { option ->
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .selectable(option == selection, role = Role.RadioButton) { onSelectionChange(option) }
                        .semantics { contentDescription = label(option) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (option == selection) {
                        Box(
                            Modifier.fillMaxSize().padding(PaletteMath.SEGMENT_INSET.dp)
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(
                                    (PaletteMath.TRACK_HEIGHT - 2 * PaletteMath.SEGMENT_INSET).dp / 2))
                                .background(segment),
                        )
                    }
                    Box(
                        Modifier.size(PaletteMath.DOT.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background((option as? Color) ?: accent),
                    )
                }
            }
        }
    }
}

internal object PaletteMath {
    const val TRACK_HEIGHT = 32f
    const val SEGMENT_INSET = 2f
    const val DOT = 24f
}

/**
 * In a form row it fills the row's width between the row insets, as on the iPhone.
 *
 * ```
 * item { BlazeGroupBox("Storage") { BlazeGauge(progress, "Storage") } }
 * ```
 */
@Composable
fun BlazeGroupBox(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    GroupBoxShell(title, modifier, content)
}

/**
 * ```
 * item { BlazeGroupBox { BlazeGauge(progress, "Storage") } }
 * ```
 */
@Composable
fun BlazeGroupBox(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    GroupBoxShell(null, modifier, content)
}

@Composable
private fun GroupBoxShell(title: String?, modifier: Modifier, content: @Composable () -> Unit) {
    val dark = isBlazeDark()
    Column(
        modifier.fillMaxWidth()
            .clip(GlassContinuousShape(GroupBoxMath.CORNER, GroupBoxMath.CORNER))
            .background(GlassListColors.background(dark)),
    ) {
        Column(Modifier.padding(GroupBoxMath.PADDING.dp), verticalArrangement = Arrangement.spacedBy(GroupBoxMath.LABEL_GAP.dp)) {
            if (title != null) BlazeText(title, style = BlazeTextStyle.Headline)
            content()
        }
    }
}

internal object GroupBoxMath {
    const val CORNER = 12f
    const val PADDING = 16f
    const val LABEL_GAP = 2f
}

/**
 * SwiftUI `ControlGroup { … }` outside a list or form: a vertical stack of controls, one per row, on the card fill,
 * with a hairline between the rows. Inside a section, [BlazeSectionScope.ControlGroup] writes the same rows. The card
 * fill and its 26 pt corners are the list card's; the standalone look outside a card is
 *
 * ```
 * BlazeControlGroup {
 *     BlazeButton({}) { BlazeText("Left") }
 *     BlazeButton({}) { BlazeText("Center") }
 * }
 * ```
 */
@Composable
fun BlazeControlGroup(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val dark = isBlazeDark()
    SubcomposeLayout(
        modifier
            .clip(GlassContinuousShape(ControlGroupMath.CORNER, ControlGroupMath.CORNER))
            .background(GlassListColors.cell(dark)),
    ) { constraints ->
        val children = subcompose("children") { content() }
        val widthPx = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val rowMinPx = (ControlGroupMath.ROW_HEIGHT.dp.toPx()).roundToInt()
        val measured = children.map { child ->
            child.measure(
                Constraints(
                    minWidth = if (widthPx == Int.MAX_VALUE) 0 else widthPx,
                    maxWidth = widthPx,
                    minHeight = rowMinPx,
                ),
            )
        }
        val width = measured.maxOfOrNull { it.width } ?: 0
        val dividerMeasurables = if (measured.size > 1) {
            subcompose("dividers") {
                repeat(measured.size - 1) {
                    Box(
                        Modifier
                            .padding(start = ControlGroupMath.DIVIDER_LEADING.dp, end = ControlGroupMath.DIVIDER_TRAILING.dp)
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(GlassListColors.separator(dark)),
                    )
                }
            }.map { it.measure(Constraints(maxWidth = width)) }
        } else emptyList()
        var height = measured.sumOf { it.height } + dividerMeasurables.sumOf { it.height }
        layout(width, height) {
            var y = 0
            measured.forEachIndexed { index, placeable ->
                placeable.placeRelative(0, y)
                y += placeable.height
                if (index < dividerMeasurables.size) {
                    val divider = dividerMeasurables[index]
                    divider.placeRelative(0, y)
                    y += divider.height
                }
            }
        }
    }
}

internal object ControlGroupMath {
    const val ROW_HEIGHT = 52f
    const val DIVIDER_LEADING = 56f
    const val DIVIDER_TRAILING = 16f
    const val CORNER = 26f
}

private fun DrawScope.drawUpDownChevrons(color: Color) {
    val pt = density
    val w = size.width
    val stroke = 1.5f * pt
    val h = 3.6f * pt
    val inset = stroke / 2f
    drawLine(color, Offset(inset, h + inset), Offset(w / 2f, inset), stroke, StrokeCap.Round)
    drawLine(color, Offset(w / 2f, inset), Offset(w - inset, h + inset), stroke, StrokeCap.Round)
    val b = size.height - inset
    drawLine(color, Offset(inset, b - h), Offset(w / 2f, b), stroke, StrokeCap.Round)
    drawLine(color, Offset(w / 2f, b), Offset(w - inset, b - h), stroke, StrokeCap.Round)
}

/**
 * A fraction as a percentage, as Swift's `formatted(.percent.precision(.fractionLength(n)))`: in German 0.4 is "40 %".
 */
fun Number.formattedPercent(fractionLength: Int = 0, locale: Locale = Locale.getDefault(Locale.Category.FORMAT)): String =
    NumberFormat.getPercentInstance(locale).apply {
        minimumFractionDigits = fractionLength
        maximumFractionDigits = fractionLength
    }.format(this)

internal fun disabledFormButtonInk(dark: Boolean): Color =
    (if (dark) Color.White else Color.Black).copy(alpha = 0.25f)

@Composable
internal fun FormButtonLabel(title: String, role: BlazeActionRole?) = FormButtonLabel(title, role, enabled = true)

@Composable
internal fun FormButtonLabel(title: String, role: BlazeActionRole?, enabled: Boolean) {
    val (accentModifier, accent) = rememberAccent()
    val dark = isBlazeDark()
    val color = when {
        !enabled -> disabledFormButtonInk(dark)
        role == BlazeActionRole.Destructive -> if (dark) SystemColors.red.second else SystemColors.red.first
        else -> accent
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalBlazeContentColor provides color) {
        BlazeText(title, accentModifier)
    }
}
