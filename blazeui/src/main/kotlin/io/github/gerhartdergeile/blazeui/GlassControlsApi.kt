@file:OptIn(ExperimentalComposeUiApi::class)

package io.github.gerhartdergeile.blazeui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.modifier.modifierLocalConsumer
import androidx.compose.ui.modifier.modifierLocalOf
import androidx.compose.ui.modifier.modifierLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** Current thumb visibility for [BlazeSlider]s in the composition, as SwiftUI's `.sliderThumbVisibility(_)`. */
val LocalBlazeSliderThumbVisibility = compositionLocalOf { BlazeVisibility.Automatic }

private val ModifierLocalSliderThumbVisibility = modifierLocalOf<BlazeVisibility?> { null }

/**
 * Sets [LocalBlazeSliderThumbVisibility] for all [BlazeSlider]s inside [content], as SwiftUI's container-level
 * `.sliderThumbVisibility(_)`.
 */
@Composable
fun ProvideBlazeSliderThumbVisibility(visibility: BlazeVisibility, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBlazeSliderThumbVisibility provides visibility, content = content)
}

/**
 * Sets the resting thumb visibility for this [BlazeSlider] or any [BlazeSlider]s inside this subtree, as SwiftUI's
 * `View.sliderThumbVisibility(_)`. Under [BlazeVisibility.Hidden], the opaque resting thumb pill and its resting shadow
 * are hidden while pressing/dragging still lifts the translucent glass lens.
 */
fun Modifier.sliderThumbVisibility(visibility: BlazeVisibility): Modifier =
    modifierLocalProvider(ModifierLocalSliderThumbVisibility) { visibility }

internal fun sliderFraction(value: Float, bounds: ClosedFloatingPointRange<Float>): Float {
    val span = bounds.endInclusive - bounds.start
    return if (span > 0f) ((value - bounds.start) / span).coerceIn(0f, 1f) else 0f
}

internal fun sliderValue(fraction: Float, bounds: ClosedFloatingPointRange<Float>, step: Float?): Float {
    val span = bounds.endInclusive - bounds.start
    val raw = bounds.start + fraction.coerceIn(0f, 1f) * span
    if (step == null) return raw
    val stepped = bounds.start + kotlin.math.round((raw - bounds.start) / step) * step
    return if (stepped <= bounds.endInclusive) stepped
        else if (stepped - bounds.endInclusive < step * 1e-3f) bounds.endInclusive else stepped - step
}

internal fun sliderInnerSteps(bounds: ClosedFloatingPointRange<Float>, step: Float?): Int =
    if (step == null) 0 else (kotlin.math.floor((bounds.endInclusive - bounds.start) / step + 1e-3f).toInt() - 1).coerceAtLeast(0)

internal fun sliderAccessibilityTarget(request: Float, value: Float, bounds: ClosedFloatingPointRange<Float>, step: Float?): Float? {
    if (!request.isFinite() || bounds.endInclusive <= bounds.start) return null
    return sliderValue(sliderFraction(request, bounds), bounds, step).takeIf { it != value }
}

internal fun sliderSemanticsBounds(
    value: Float, bounds: ClosedFloatingPointRange<Float>, step: Float?,
): ClosedFloatingPointRange<Float> {
    if (step == null) return bounds
    val last = sliderValue(1f, bounds, step)
    return bounds.start..maxOf(last, value.coerceIn(bounds))
}

internal fun sliderSemantics(value: Float, bounds: ClosedFloatingPointRange<Float>, step: Float?, name: String? = null,
    enabled: Boolean = true, canChange: () -> Boolean = { enabled },
    change: (Float) -> Unit): Modifier =
    if (bounds.endInclusive <= bounds.start && enabled) Modifier else Modifier.semantics {
        if (name != null) contentDescription = name
        if (!enabled) disabled()
        if (bounds.endInclusive > bounds.start) {
            progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(bounds), sliderSemanticsBounds(value, bounds, step),
                sliderInnerSteps(bounds, step))
            if (enabled) setProgress { request ->
                if (!canChange()) return@setProgress false
                val target = sliderAccessibilityTarget(request, value, bounds, step) ?: return@setProgress false
                change(target)
                true
            }
        }
    }

internal fun resolveSliderThumbVisibility(
    explicit: BlazeVisibility?,
    fromModifier: BlazeVisibility?,
    fromLocal: BlazeVisibility,
): BlazeVisibility = explicit ?: fromModifier ?: fromLocal

/**
 * Glass switch, as SwiftUI's `Toggle(isOn)` (iOS 26+ look, with the iOS liquid lens while dragged). Backdrop and
 * light/dark come from the enclosing [BlazeUI] host.
 *
 * ```
 * BlazeUI { BlazeSwitch(checked = on, onCheckedChange = { on = it }) }
 * ```
 */
@Composable
fun BlazeSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) =
    BlazeSwitch(checked, enabled = true, onCheckedChange = onCheckedChange, modifier = modifier)

/** A switch with an explicit disabled state; neither touches nor accessibility actions change its value when disabled. */
@Composable
fun BlazeSwitch(checked: Boolean, enabled: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val backdrop = requireGlassBackdrop(LocalGlassBackdrop.current)
    GlassSwitchCore(checked, onCheckedChange, backdrop, Modifier.excludedFromBackdrop(backdrop).then(modifier),
        isBlazeDark(), enabled = enabled)
}

/**
 * SwiftUI `Toggle(title, isOn)` in its iPhone style: the title on the leading side and a [BlazeSwitch] at the trailing
 * end, over the width it is offered, as in a `Form` row.
 */
@Composable
fun BlazeToggle(title: String, isOn: Boolean, onIsOnChange: (Boolean) -> Unit, modifier: Modifier = Modifier) =
    BlazeToggle(title, isOn, enabled = true, onIsOnChange = onIsOnChange, modifier = modifier)

/** A named toggle with an explicit disabled state; the label stays visible and does not act as a second switch. */
@Composable
fun BlazeToggle(title: String, isOn: Boolean, enabled: Boolean, onIsOnChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        BlazeText(title, Modifier.weight(1f).padding(end = FormRowMeasurePolicy.GAP.dp))
        BlazeSwitch(isOn, enabled, onIsOnChange)
    }
}

/**
 * Glass slider, as SwiftUI's `Slider(value:in:step)`: [value] lies in [bounds] (0..1 when left out, as
 * `Slider(value)`), and with a [step] the slider only gives values `bounds.start + n × step`. Like SwiftUI it takes the
 * width it is offered (`Modifier.width(…)`, `fillMaxWidth`); backdrop and light/dark come from the enclosing [BlazeUI]
 * host. [thumbVisibility] overrides [Modifier.sliderThumbVisibility] and [LocalBlazeSliderThumbVisibility]. The track
 * and drag direction follow the layout direction. Accessibility remains numeric. The filled part of the track takes the
 * colour of [Modifier.tint] (systemBlue without one), as SwiftUI's `.tint(_)`.
 *
 * ```
 * BlazeSlider(count, { count = it }, Modifier.weight(1f), bounds = 1f..60f, step = 1f)
 * ```
 *
 * With a step the knob and the fill stand on the steps while the finger moves, as on the iPhone.
 */
@Composable
fun BlazeSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    bounds: ClosedFloatingPointRange<Float> = 0f..1f,
    step: Float? = null,
    thumbVisibility: BlazeVisibility? = null,
) = BlazeSliderImpl(value, onValueChange, modifier, bounds, step, thumbVisibility, null)

/**
 * Adds a drag lifecycle. [onEditingChanged] receives true when
 * an accepted drag starts and false on release, cancellation or removal from composition.
 * Taps without a drag, accessibility progress actions and external value changes do not edit.
 * A continuous slider starts editing after horizontal travel, not a solely vertical drag. At a resting
 * limit, dragging such a slider only outward neither edits nor writes the value.
 * After a flick the slider glides on: [onValueChange] still receives values after the false, and the last of them
 * is the final value. Save from [onValueChange], not from the value at the end of the drag.
 * Each notification goes to the latest callback. If recomposition replaces the callback during a drag,
 * the new callback receives the end. Keep editing state shared across those callbacks if both events
 * must update the same state.
 */
@Composable
fun BlazeSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onEditingChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    bounds: ClosedFloatingPointRange<Float> = 0f..1f,
    step: Float? = null,
    thumbVisibility: BlazeVisibility? = null,
) = BlazeSliderImpl(value, onValueChange, modifier, bounds, step, thumbVisibility, onEditingChanged)

/**
 * A slider with an explicit [enabled] state. Disabling rejects touch and accessibility changes and ends
 * an accepted drag once. The controlled [value] remains readable and can still be updated by the caller.
 * Reenabling does not resume the previous drag. [onEditingChanged] is optional.
 */
@Composable
fun BlazeSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    bounds: ClosedFloatingPointRange<Float> = 0f..1f,
    step: Float? = null,
    thumbVisibility: BlazeVisibility? = null,
    onEditingChanged: ((Boolean) -> Unit)? = null,
) = BlazeSliderImpl(value, onValueChange, modifier, bounds, step, thumbVisibility, onEditingChanged, enabled)

@Composable
private fun BlazeSliderImpl(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier,
    bounds: ClosedFloatingPointRange<Float>,
    step: Float?,
    thumbVisibility: BlazeVisibility?,
    onEditingChanged: ((Boolean) -> Unit)?,
    enabled: Boolean = true,
) {
    require(step == null || step > 0f) { "step must be positive" }
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentEnabled by rememberUpdatedState(enabled)
    val fraction = sliderFraction(value, bounds)
    val onFraction: (Float) -> Unit = remember(bounds, step) {
        { f -> if (currentEnabled) currentOnChange(sliderValue(f, bounds, step)) }
    }
    val backdrop = requireGlassBackdrop(LocalGlassBackdrop.current)
    val dark = isBlazeDark()
    val localVisibility = LocalBlazeSliderThumbVisibility.current
    var modifierVisibility by remember { mutableStateOf<BlazeVisibility?>(null) }
    var tint by remember { mutableStateOf<Color?>(null) }
    BoxWithConstraints(
        Modifier
            .excludedFromBackdrop(backdrop)
            .then(modifier)
            .then(sliderSemantics(value, bounds, step, enabled = enabled, canChange = { currentEnabled }) { currentOnChange(it) })
            .modifierLocalConsumer {
                modifierVisibility = ModifierLocalSliderThumbVisibility.current
                tint = ModifierLocalTint.current
            }
    ) {
        val resolvedVisibility = resolveSliderThumbVisibility(thumbVisibility, modifierVisibility, localVisibility)
        val reversed = LocalLayoutDirection.current == LayoutDirection.Rtl
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            GlassSliderCore(
                fraction,
                onFraction,
                backdrop,
                offeredWidth(maxWidth, constraints.maxWidth, LocalDensity.current),
                dark = dark,
                thumbVisibility = resolvedVisibility,
                tint = tint,
                onEditingChanged = onEditingChanged,
                requireHorizontalIntent = onEditingChanged != null && step == null,
                reversed = reversed,
                enabled = enabled,
            )
        }
    }
}

/**
 * Glass segmented control, as SwiftUI's `Picker(…).pickerStyle(.segmented)`: equal segments over the width it is
 * offered, the iOS lens on the selection. Backdrop and light/dark come from the enclosing [BlazeUI] host.
 * [segmentModifier] adds e.g. test tags to single segments.
 */
@Composable
fun BlazeSegmentedControl(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    segmentModifier: (Int) -> Modifier = { Modifier },
) {
    val items = labels.toList()
    SegmentedControlLayout(items, items, selected, onSelect, modifier, segmentModifier)
}

@Composable
private fun SegmentedControlLayout(
    labels: List<String>, optionKeys: List<*>, selected: Int, onSelect: (Int) -> Unit,
    modifier: Modifier, segmentModifier: (Int) -> Modifier = { Modifier },
) {
    val backdrop = requireGlassBackdrop(LocalGlassBackdrop.current)
    val dark = isBlazeDark()
    BoxWithConstraints(Modifier.excludedFromBackdrop(backdrop).then(modifier)) {
        GlassSegmentedControlCore(labels, optionKeys, selected, onSelect, backdrop, offeredWidth(maxWidth, constraints.maxWidth, LocalDensity.current), dark = dark,
            segmentModifier = segmentModifier)
    }
}

/**
 * SwiftUI `Picker(title, selection) { ForEach(options) { Text(…) } }.pickerStyle(.segmented)`: one segment per option,
 * written with [label], the segment of [selection] chosen; choosing one calls [onSelectionChange] with its option.
 * [title] is read out by TalkBack as the picker's name, as SwiftUI's title is by VoiceOver; it is not shown.
 *
 * ```
 * BlazeSegmentedControl("Color", color, { color = it }, NoteColor.entries, Modifier.fillMaxWidth()) { it.title }
 * ```
 */
@Composable
fun <T> BlazeSegmentedControl(
    title: String,
    selection: T,
    onSelectionChange: (T) -> Unit,
    options: List<T>,
    modifier: Modifier = Modifier,
    label: (T) -> String = { it.toString() },
) {
    val items = options.toList()
    SegmentedControlLayout(items.map(label), items, items.indexOf(selection), { onSelectionChange(items[it]) },
        modifier.semantics { contentDescription = title })
}

private fun offeredWidth(max: Dp, maxPx: Int, density: Density): Dp {
    if (max == Dp.Infinity) return 300.dp
    val whole = kotlin.math.round(max.value).dp
    return if (with(density) { whole.roundToPx() } == maxPx) whole else max
}
