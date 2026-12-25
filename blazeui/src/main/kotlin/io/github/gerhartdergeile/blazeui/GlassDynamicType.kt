package io.github.gerhartdergeile.blazeui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.modifier.modifierLocalConsumer
import androidx.compose.ui.modifier.modifierLocalOf
import androidx.compose.ui.modifier.modifierLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset

/** The text size of the views inside, as SwiftUI's `DynamicTypeSize`; [Large] is the iPhone's default. */
enum class BlazeDynamicTypeSize { XSmall, Small, Medium, Large, XLarge, XXLarge, XXXLarge,
    Accessibility1, Accessibility2, Accessibility3, Accessibility4, Accessibility5 }

internal val ModifierLocalDynamicTypeSize = modifierLocalOf<BlazeDynamicTypeSize?> { null }

/**
 * SwiftUI `.dynamicTypeSize(_)`: the [BlazeText] inside uses the iOS point sizes for [size] instead of the system's
 * text size, as SwiftUI overrides the user's setting there.
 */
fun Modifier.dynamicTypeSize(size: BlazeDynamicTypeSize): Modifier = modifierLocalProvider(ModifierLocalDynamicTypeSize) { size }

internal fun BlazeTextStyle.pointSize(size: BlazeDynamicTypeSize): Float = DYNAMIC_TYPE[ordinal][size.ordinal]

private val DYNAMIC_TYPE: Array<FloatArray> = arrayOf(
    floatArrayOf(31f, 32f, 33f, 34f, 36f, 38f, 40f, 44f, 48f, 52f, 56f, 60f),
    floatArrayOf(25f, 26f, 27f, 28f, 30f, 32f, 34f, 38f, 43f, 48f, 53f, 58f),
    floatArrayOf(19f, 20f, 21f, 22f, 24f, 26f, 28f, 34f, 39f, 44f, 50f, 56f),
    floatArrayOf(17f, 18f, 19f, 20f, 22f, 24f, 26f, 31f, 37f, 43f, 49f, 55f),
    floatArrayOf(14f, 15f, 16f, 17f, 19f, 21f, 23f, 28f, 33f, 40f, 47f, 53f),
    floatArrayOf(14f, 15f, 16f, 17f, 19f, 21f, 23f, 28f, 33f, 40f, 47f, 53f),
    floatArrayOf(13f, 14f, 15f, 16f, 18f, 20f, 22f, 26f, 32f, 38f, 44f, 51f),
    floatArrayOf(12f, 13f, 14f, 15f, 17f, 19f, 21f, 25f, 30f, 36f, 42f, 49f),
    floatArrayOf(12f, 12f, 12f, 13f, 15f, 17f, 19f, 23f, 27f, 33f, 38f, 44f),
    floatArrayOf(11f, 11f, 11f, 12f, 14f, 16f, 18f, 22f, 26f, 32f, 37f, 43f),
    floatArrayOf(11f, 11f, 11f, 11f, 13f, 15f, 17f, 20f, 24f, 29f, 34f, 40f),
)

@Composable
internal fun rememberDynamicTypeSize(): Pair<Modifier, BlazeDynamicTypeSize?> {
    var size by remember { mutableStateOf<BlazeDynamicTypeSize?>(null) }
    return Modifier.modifierLocalConsumer { size = ModifierLocalDynamicTypeSize.current } to size
}

internal val BlazeDynamicTypeSize?.isAccessibility: Boolean get() = this != null && this >= BlazeDynamicTypeSize.Accessibility1

@Composable
internal fun FormLabeledRow(title: String, modifier: Modifier, rigidValue: Boolean = false, value: @Composable () -> Unit) {
    val (typeModifier, typeSize) = rememberDynamicTypeSize()
    if (stacksFormRow(typeSize, LocalDensity.current.fontScale)) {
        Column(modifier.then(typeModifier).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            BlazeText(title)
            value()
        }
    } else {
        Layout({
            BlazeText(title)
            Box { value() }
        }, modifier.then(typeModifier).fillMaxWidth(), FormRowMeasurePolicy(rigidValue))
    }
}

internal fun stacksFormRow(typeSize: BlazeDynamicTypeSize?, fontScale: Float): Boolean =
    if (typeSize != null) typeSize.isAccessibility else fontScale >= 1.5f

internal fun formRowValueWidth(available: Int, title: Int, titleMin: Int, value: Int, gap: Int, rigid: Boolean): Int {
    val room = (available - gap).coerceAtLeast(0)
    return when {
        title + value <= room -> value
        rigid -> value.coerceAtMost(room - titleMin.coerceAtMost(room / 2))
        title <= room / 2 -> room - title
        value <= room / 2 -> value
        else -> room / 2
    }
}

internal data class FormRowMeasurePolicy(val rigidValue: Boolean) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val (title, value) = measurables
        val gap = GAP.dp.roundToPx()
        val titleIdeal = title.maxIntrinsicWidth(constraints.maxHeight)
        val valueIdeal = value.maxIntrinsicWidth(constraints.maxHeight)
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth
            else constraints.constrainWidth(titleIdeal + gap + valueIdeal)
        val titleMin = if (rigidValue) title.minIntrinsicWidth(constraints.maxHeight) else 0
        val valueWidth = formRowValueWidth(width, titleIdeal, titleMin, valueIdeal, gap, rigidValue)
        val v = value.measure(Constraints(maxWidth = valueWidth, maxHeight = constraints.maxHeight))
        val t = title.measure(Constraints(maxWidth = (width - gap - valueWidth).coerceAtLeast(0), maxHeight = constraints.maxHeight))
        val height = constraints.constrainHeight(maxOf(t.height, v.height))
        return layout(width, height) {
            t.placeRelative(0, Alignment.CenterVertically.align(t.height, height))
            v.placeRelative(width - v.width, Alignment.CenterVertically.align(v.height, height))
        }
    }

    companion object {
        const val GAP = 8f
    }
}

@Composable
internal fun ValueWithAccessory(gap: Float, accessory: @Composable () -> Unit, value: @Composable () -> Unit) {
    Layout({
        Box { value() }
        Box { accessory() }
    }, measurePolicy = ValueAccessoryMeasurePolicy(gap))
}

internal data class ValueAccessoryMeasurePolicy(val gap: Float) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val (value, accessory) = measurables
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val a = accessory.measure(loose)
        val taken = gap.dp.roundToPx() + a.width
        val v = value.measure(loose.offset(horizontal = -taken))
        val width = constraints.constrainWidth(v.width + taken)
        val height = constraints.constrainHeight(maxOf(v.height, a.height))
        return layout(width, height) {
            v.placeRelative(0, Alignment.CenterVertically.align(v.height, height))
            a.placeRelative(width - a.width, Alignment.CenterVertically.align(a.height, height))
        }
    }
}

@Composable
internal fun FixedLayoutText(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val capped = remember(density) {
        if (density.fontScale <= FIXED_LAYOUT_FONT_SCALE) density else Density(density.density, FIXED_LAYOUT_FONT_SCALE)
    }
    CompositionLocalProvider(LocalDensity provides capped, content = content)
}

internal const val FIXED_LAYOUT_FONT_SCALE = 1.35f

@Composable
internal fun rememberControlScale(): Pair<Modifier, Float> {
    val (typeModifier, typeSize) = rememberDynamicTypeSize()
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    return typeModifier to (typeSize?.let { BlazeTextStyle.Title3.pointSize(it) / 20f } ?: fontScale)
}
