package io.github.gerhartdergeile.blazeui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.verticalScrollAxisRange
import androidx.compose.ui.text.drawText
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** How a [BlazePicker] shows its options, as SwiftUI's `PickerStyle`. */
enum class BlazePickerStyle {
    /** What SwiftUI picks: in a Form row the menu. */
    Automatic,

    /** `.menu`: the chosen option with chevrons; a tap opens the glass menu. */
    Menu,

    /** `.wheel`: UIKit's turning wheel of options. */
    Wheel,

    /** `.inline`: the options as rows of the list/form itself, the chosen one with a checkmark. In a list or form
     * write it with [BlazeSectionScope.Picker], which adds the rows; in [BlazePicker] it draws the same rows as one
     * block (for use outside a list item). */
    Inline,

    /** `.navigationLink`: the row shows the chosen option in secondaryLabel with a disclosure chevron; a tap pushes
     * the options page (title in the bar, one row per option, checkmark at the chosen one) onto the enclosing
     * [BlazeNavigationStack] and choosing pops back, as in SwiftUI. */
    NavigationLink,

    /** `.palette`: a segmented capsule track with one segment per option and the option's colour as a dot in it;
     * no title row. For colour selections ([BlazePicker] with `Color` options); other options show accent dots. */
    Palette,
}

/**
 * The style of the [BlazePicker] it sits on, as SwiftUI's `.pickerStyle(_)`:
 *
 * ```
 * BlazePicker("Rating", rating, { rating = it }, (1..5).toList(), Modifier.pickerStyle(BlazePickerStyle.Wheel)) { "★".repeat(it) }
 * ```
 */
fun Modifier.pickerStyle(style: BlazePickerStyle): Modifier = this then PickerStyleElement(style)

private data class PickerStyleElement(val style: BlazePickerStyle) : ModifierNodeElement<PickerStyleNode>() {
    override fun create() = PickerStyleNode()
    override fun update(node: PickerStyleNode) = Unit
}

private class PickerStyleNode : Modifier.Node()

internal fun pickerStyleOf(modifier: Modifier): BlazePickerStyle =
    modifier.foldIn(BlazePickerStyle.Automatic) { acc, e -> (e as? PickerStyleElement)?.style ?: acc }

internal object WheelMetrics {
    const val HEIGHT = 216f

    const val ROW = 30f
    const val SIDE = 9f
    const val TEXT_INSET = 8f

    const val BAND = 32f

    const val OUTER_ALPHA = 0.447f

    val STEP_ANGLE = acos(0.951594).toFloat()

    val RADIUS = ROW / STEP_ANGLE

    const val EYE = 900f

    const val DECELERATION = 0.998f
}

internal fun wheelSettleTarget(requested: Int, count: Int): Int? =
    if (count <= 0) null else requested.coerceIn(0, count - 1)

internal class WheelAccessibilityRequests<T> {
    private data class Delivery<T>(val from: T, val to: T, val uptimeMillis: Long)

    private var last: Delivery<T>? = null

    fun commit(requested: Int, options: List<T>, selection: T, uptimeMillis: Long, change: (T) -> Unit): Boolean {
        val index = wheelSettleTarget(requested, options.size) ?: return false
        val target = options[index]
        if (target == selection) return false
        val previous = last
        if (previous != null && previous.from == selection && previous.to == target &&
            uptimeMillis - previous.uptimeMillis in 0L until DUPLICATE_WINDOW_MS
        ) return false
        last = Delivery(selection, target, uptimeMillis)
        change(target)
        return true
    }

    private companion object {
        const val DUPLICATE_WINDOW_MS = 32L
    }
}

internal fun wheelProgressTarget(request: Float, current: Int, count: Int): Int? {
    if (!request.isFinite() || count < 2) return null
    val value = request.coerceIn(0f, (count - 1).toFloat())
    if (current !in 0 until count) return value.roundToInt()
    val target = when {
        count == 2 && value > current -> 1
        count == 2 && value < current -> 0
        else -> value.roundToInt()
    }
    return target.takeIf { it != current }
}

internal fun <T> commitWheelRow(requested: Int, options: List<T>, selection: T, change: (T) -> Unit): Boolean {
    val index = wheelSettleTarget(requested, options.size) ?: return false
    val option = options[index]
    if (option == selection) return false
    change(option)
    return true
}

internal inline fun trackFingerRelease(
    next: () -> PointerInputChange?, onSample: (PointerInputChange) -> Unit, onCancel: () -> Unit,
): Boolean {
    var released = false
    try {
        while (true) {
            val change = next() ?: return false
            if (!change.pressed && change.isConsumed) return false
            onSample(change)
            if (!change.pressed) {
                released = true
                return true
            }
        }
    } finally {
        if (!released) onCancel()
    }
}

private class WheelMotion {
    var position by mutableStateOf<Float?>(null)
    var job: Job? = null
}

internal fun wheelDisplayPosition(motion: Float?, selectedIndex: Int, count: Int): Float =
    if (count <= 0) 0f else motion?.coerceIn(-0.5f, count - 0.5f)
        ?: selectedIndex.coerceIn(0, count - 1).toFloat()

@Composable
internal fun <T> GlassWheel(selection: T, onSelectionChange: (T) -> Unit, options: List<T>, label: (T) -> String,
    modifier: Modifier = Modifier, height: Float = WheelMetrics.HEIGHT, row: Float = WheelMetrics.ROW,
    fontSize: Float? = null, band: Boolean = true, accessibilityLabel: String? = null) {
    val dark = isBlazeDark()
    val ink = LocalBlazeContentColor.current
    val bold = blazeBoldText()
    val base = BlazeTextStyle.Body.textStyle(ink, bold)
    val (typeModifier, typeSize) = rememberDynamicTypeSize()
    val pointDensity = LocalDensity.current
    val textScale = when {
        fontSize != null -> minOf(pointDensity.fontScale, wheelMaxTextScale(row, fontSize))
        typeSize != null -> BlazeTextStyle.Body.pointSize(typeSize) / BlazeTextStyle.Body.size
        else -> pointDensity.fontScale
    }
    val textDensity = remember(pointDensity, textScale) {
        if (textScale == pointDensity.fontScale) pointDensity else Density(pointDensity.density, textScale)
    }
    WheelContent(selection, onSelectionChange, options, label, modifier.then(typeModifier), height,
        if (fontSize == null) wheelRowHeight(row, textScale) else row,
        if (fontSize == null) base else base.copy(fontSize = androidx.compose.ui.unit.TextUnit(fontSize, androidx.compose.ui.unit.TextUnitType.Sp),
            lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified),
        textDensity, shrinks = fontSize != null, band, accessibilityLabel, dark)
}

internal fun wheelRowHeight(row: Float, textScale: Float): Float = maxOf(row, BlazeTextStyle.Body.lineHeight * textScale)

internal fun wheelMaxTextScale(row: Float, fontSize: Float): Float = maxOf(1f, row / (fontSize * 1.21f))

internal fun wheelTextFit(width: Int, room: Float): Float = if (width <= room || width == 0) 1f else (room / width).coerceAtLeast(0f)

@Composable
private fun <T> WheelContent(selection: T, onSelectionChange: (T) -> Unit, options: List<T>, label: (T) -> String,
    modifier: Modifier, height: Float, row: Float, style: androidx.compose.ui.text.TextStyle, textDensity: Density,
    shrinks: Boolean, band: Boolean, accessibilityLabel: String?, dark: Boolean) {
    val measurer = rememberTextMeasurer()
    val stepAngle = WheelMetrics.STEP_ANGLE
    val radius = row / stepAngle
    val index = options.indexOf(selection)
    val currentIndex by rememberUpdatedState(index)
    val currentSelection by rememberUpdatedState(selection)
    val scope = rememberCoroutineScope()
    val currentOptions by rememberUpdatedState(options)
    val change by rememberUpdatedState(onSelectionChange)
    val motion = remember(selection, options.isEmpty()) { WheelMotion() }
    val accessibilityRequests = remember(selection, options) { WheelAccessibilityRequests<T>() }
    DisposableEffect(motion) { onDispose { motion.job?.cancel() } }

    fun currentPosition() = wheelDisplayPosition(motion.position, currentIndex, currentOptions.size)

    fun settle(requested: Int) {
        motion.job?.cancel()
        val target = wheelSettleTarget(requested, currentOptions.size) ?: return
        val start = currentPosition()
        val distance = target - start
        if (abs(distance) < 1e-4f) {
            motion.position = null
            commitWheelRow(target, currentOptions, currentSelection, change)
            return
        }
        motion.job = scope.launch {
            val k = -ln(WheelMetrics.DECELERATION) * 1000f
            val v = distance * k
            val duration = ln(maxOf(abs(v) / 0.05f, 1.0001f)) / k
            var began = -1L
            while (true) {
                val done = withFrameNanos { now ->
                    if (began < 0) began = now
                    val t = (now - began) / 1e9f
                    if (t >= duration) true
                    else { motion.position = start + distance * (1f - WheelMetrics.DECELERATION.toDouble().pow(t * 1000.0).toFloat()); false }
                }
                if (done) break
            }
            motion.position = null
            commitWheelRow(target, currentOptions, currentSelection, change)
        }
    }

    fun selectRow(target: Int): Boolean =
        accessibilityRequests.commit(target, currentOptions, currentSelection, SystemClock.uptimeMillis()) { value ->
            motion.job?.cancel()
            motion.position = null
            change(value)
        }

    val accessibility = if (accessibilityLabel == null) Modifier else Modifier.semantics {
        contentDescription = accessibilityLabel
        if (index >= 0) stateDescription = label(options[index])
        if (options.size > 1) {
            if (index >= 0) {
                progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..options.lastIndex.toFloat(), options.size - 2)
            } else {
                verticalScrollAxisRange = ScrollAxisRange(value = { 1f }, maxValue = { 2f })
                scrollBy { _, dy ->
                    if (dy == 0f) false else selectRow(if (dy > 0) 1 else 0)
                }
            }
            setProgress { requested ->
                val target = wheelProgressTarget(requested, currentIndex, currentOptions.size) ?: return@setProgress false
                selectRow(target)
            }
        } else if (options.isEmpty()) {
            disabled()
        } else if (index < 0) {
            onClick(label = label(options.first())) { selectRow(0) }
        }
    }
    Canvas(modifier.fillMaxWidth().height(height.dp).then(accessibility).pointerInput(motion, row) {
        if (currentOptions.isEmpty()) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown()
            motion.job?.cancel()
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            val rowPx = row * density
            var last = down.position.y
            var moved = 0f
            val released = trackFingerRelease(
                next = { awaitPointerEvent().changes.firstOrNull { it.id == down.id } },
                onSample = { c ->
                    tracker.addPosition(c.uptimeMillis, c.position)
                    if (c.pressed) {
                        val dy = c.position.y - last
                        last = c.position.y
                        moved += abs(dy)
                        if (moved > 4f * density) c.consume()
                        motion.position = (currentPosition() - dy / rowPx).coerceIn(-0.5f, currentOptions.size - 0.5f)
                    }
                },
                onCancel = { motion.position = null },
            )
            if (!released) return@awaitEachGesture
            if (moved <= 4f * density) {
                val fromCentre = (down.position.y - size.height / 2f) / density
                val rows = wheelRowsAt(fromCentre, radius)
                settle((currentPosition() + rows).roundToInt())
            } else {
                val v = -tracker.calculateVelocity().y / rowPx
                val projected = currentPosition() + v * WheelMetrics.DECELERATION / (1f - WheelMetrics.DECELERATION) / 1000f
                settle(projected.roundToInt())
            }
        }
    }) {
        val position = currentPosition()
        val pt = density
        val cy = size.height / 2f
        val bandHalf = maxOf(WheelMetrics.BAND, row) / 2f * pt
        val rowWidth = size.width - 2f * WheelMetrics.SIDE * pt
        if (band) drawRoundRect(wheelBandColor(dark), Offset(WheelMetrics.SIDE * pt, cy - bandHalf), Size(rowWidth, 2f * bandHalf),
            CornerRadius(bandHalf))
        val optionWidth = (rowWidth - 2f * WheelMetrics.TEXT_INSET * pt).toInt().coerceAtLeast(0)
        val first = (position - 6).toInt().coerceAtLeast(0)
        val last = (position + 6).toInt().coerceAtMost(currentOptions.size - 1)
        for (i in first..last) {
            val phi = (i - position) * stepAngle
            if (abs(phi) >= Math.PI.toFloat() / 2f) continue
            val text = measurer.measure(label(currentOptions[i]), style, overflow = TextOverflow.Ellipsis, maxLines = 1,
                constraints = if (shrinks) Constraints() else Constraints(maxWidth = optionWidth), density = textDensity)
            val fit = if (shrinks) wheelTextFit(text.size.width, size.width) else 1f
            val r = radius * pt
            val z = r * (cos(phi) - 1f)
            for (inBand in listOf(true, false)) {
                val w = if (inBand) 1f else 1f - z / (WheelMetrics.EYE * pt)
                val y = cy + r * sin(phi) / w
                val sy = fit * cos(phi) / w
                val sx = fit / w
                val clipTop = if (inBand) cy - bandHalf else 0f
                val clipBottom = if (inBand) cy + bandHalf else size.height
                clipRect(0f, clipTop, size.width, clipBottom) {
                    if (!inBand) {
                        clipRect(0f, cy - bandHalf, size.width, cy + bandHalf, androidx.compose.ui.graphics.ClipOp.Difference) {
                            drawRow(text, y, sx, sy, WheelMetrics.OUTER_ALPHA)
                        }
                    } else drawRow(text, y, sx, sy, 1f)
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawRow(text: androidx.compose.ui.text.TextLayoutResult,
    y: Float, sx: Float, sy: Float, alpha: Float) {
    val cx = size.width / 2f
    scale(sx, sy, pivot = Offset(cx, y)) {
        translate(cx - text.size.width / 2f, y - text.size.height / 2f) { drawText(text, alpha = alpha) }
    }
}

private fun wheelRowsAt(fromCentrePt: Float, radius: Float): Float {
    val s = (fromCentrePt / radius).coerceIn(-0.999f, 0.999f)
    return kotlin.math.asin(s) / WheelMetrics.STEP_ANGLE
}

internal fun wheelBandColor(dark: Boolean) = Color(116, 116, 128, if (dark) 46 else 20)
