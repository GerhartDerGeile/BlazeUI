package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.text.Bidi
import java.text.BreakIterator
import java.util.Locale

/**
 * SwiftUI's `ContentTransition`: how a view's content changes inside an animation. Only [NumericText] stands today.
 *
 * ```
 * BlazeText("$count", Modifier.monospacedDigit().contentTransition(BlazeContentTransition.NumericText()))
 * ```
 */
sealed class BlazeContentTransition {
    /**
     * [countsDown] fixes the roll direction for every change: counting up the old digit leaves at the top and the new
     * one arrives from below, counting down reverses it. Give one of them; if both stand, [value] decides the
     * direction.
     */
    data class NumericText(val countsDown: Boolean = false, val value: Double? = null) : BlazeContentTransition()
}

internal class ContentTransitionElement(val transition: BlazeContentTransition) : Modifier.Element

/**
 * SwiftUI `.contentTransition(_)`: the transition the view uses when its content changes inside an animation. Without a
 * transaction the text switches at once, as in SwiftUI.
 *
 * In a right-to-left layout no text rolls, not even "123": the number switches at once, with its digits in the right
 * order. Other non-digit characters crossfade in place instead of rolling. `.monospacedDigit` beside it keeps the
 * columns' widths fixed, as iOS recommends for rolling numbers.
 */
fun Modifier.contentTransition(transition: BlazeContentTransition): Modifier =
    this then ContentTransitionElement(transition)

internal fun Modifier.contentTransitionNumericText(): BlazeContentTransition.NumericText? =
    foldIn(null as BlazeContentTransition.NumericText?) { acc, e ->
        (e as? ContentTransitionElement)?.transition as? BlazeContentTransition.NumericText ?: acc
    }

internal data class NumericColumn(val oldChar: Char?, val newChar: Char?)

internal enum class NumericColumnKind { Same, DigitRoll, Crossfade, Appearing, Disappearing }

internal fun supportsNumericRollColumns(text: String): Boolean {
    if (text.all { it in ' '..'~' }) return true
    if (text.any { Character.isSurrogate(it) }) return false
    if (Bidi.requiresBidi(text.toCharArray(), 0, text.length)) return false
    val clusters = BreakIterator.getCharacterInstance(Locale.ROOT)
    clusters.setText(text)
    var start = clusters.first()
    while (true) {
        val end = clusters.next()
        if (end == BreakIterator.DONE) return true
        if (end - start != 1) return false
        start = end
    }
}

internal fun numericColumns(old: String, new: String): List<NumericColumn> {
    var lead = 0
    while (lead < old.length && lead < new.length && old[lead] == new[lead] && !old[lead].isDigit()) lead++
    val n = maxOf(old.length, new.length) - lead
    return old.take(lead).map { NumericColumn(it, it) } + (0 until n).map { i ->
        val fromRight = n - i
        NumericColumn(
            oldChar = (old.length - fromRight).takeIf { it >= lead }?.let { old[it] },
            newChar = (new.length - fromRight).takeIf { it >= lead }?.let { new[it] },
        )
    }
}

internal fun numericColumnKind(column: NumericColumn): NumericColumnKind = when {
    column.oldChar == column.newChar -> NumericColumnKind.Same
    column.oldChar == null -> NumericColumnKind.Appearing
    column.newChar == null -> NumericColumnKind.Disappearing
    column.oldChar.isDigit() && column.newChar.isDigit() -> NumericColumnKind.DigitRoll
    else -> NumericColumnKind.Crossfade
}

internal fun numericRollUp(countsDown: Boolean, oldValue: Double?, newValue: Double?): Boolean =
    if (oldValue != null && newValue != null && oldValue != newValue) newValue > oldValue
    else !countsDown

internal fun numericRollOffsets(progress: Float, up: Boolean, travelPx: Float): Pair<Float, Float> {
    val p = progress.coerceIn(0f, 1f)
    val dir = if (up) 1f else -1f
    val oldDy = -dir * p * travelPx
    val newDy = dir * (1f - p) * travelPx
    return (if (oldDy == 0f) 0f else oldDy) to (if (newDy == 0f) 0f else newDy)
}

internal fun numericCrossfadeAlphas(progress: Float): Pair<Float, Float> {
    val p = progress.coerceIn(0f, 1f)
    return (1f - p) to p
}

internal fun numericColumnWidthPx(oldWidthPx: Float, newWidthPx: Float, progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return oldWidthPx + (newWidthPx - oldWidthPx) * p
}

internal const val NUMERIC_OFFSET_FRACTION = 0.59375f

internal const val NUMERIC_BLUR_MAX_DP = 8f

internal const val NUMERIC_STAGGER_FRACTION = 0.3f

internal fun numericColumnProgress(progress: Float, columnIndex: Int, columnCount: Int): Float {
    val p = progress.coerceIn(0f, 1f)
    if (columnCount <= 1) return p
    val span = 1f + (columnCount - 1) * NUMERIC_STAGGER_FRACTION
    return (p * span - columnIndex * NUMERIC_STAGGER_FRACTION).coerceIn(0f, 1f)
}

internal fun numericBlurRadiusDp(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return NUMERIC_BLUR_MAX_DP * kotlin.math.sin(Math.PI.toFloat() * p)
}

internal class NumericRollState {
    var announced = false
    private var seenText: String? = null
    private var seenValue: Double? = null
    var fromText: String? = null
        private set
    var up: Boolean = true
        private set
    var animation: BlazeAnimation? = null
        private set

    fun observe(text: String, transition: BlazeContentTransition.NumericText, pending: GlassTransaction.Pending?): Boolean {
        val previous = seenText
        val previousValue = seenValue
        seenText = text
        seenValue = transition.value
        if (previous == null || previous == text) return false
        fromText = previous
        up = numericRollUp(transition.countsDown, previousValue, transition.value)
        animation = pending?.animation
        announced = true
        return true
    }
}

@Composable
internal fun NumericRollText(
    oldText: String,
    newText: String,
    style: TextStyle,
    progress: Float,
    up: Boolean,
    travelPx: Float,
    heightPx: Float,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val columns = remember(oldText, newText) { numericColumns(oldText, newText) }
    val p = progress.coerceIn(0f, 1f)
    Row(
        modifier.clearAndSetSemantics { text = AnnotatedString(newText) },
        verticalAlignment = Alignment.Top,
    ) {
        columns.forEachIndexed { index, column ->
            val kind = numericColumnKind(column)
            val lp = numericColumnProgress(p, index, columns.size)
            val (oldDy, newDy) = numericRollOffsets(lp, up, travelPx)
            val (fadeOld, fadeNew) = numericCrossfadeAlphas(lp)
            val blurDp = if (kind == NumericColumnKind.DigitRoll || kind == NumericColumnKind.Appearing ||
                kind == NumericColumnKind.Disappearing) numericBlurRadiusDp(lp) else 0f
            val oldWidthPx = column.oldChar?.let {
                measurer.measure(AnnotatedString(it.toString()), style).size.width.toFloat()
            } ?: 0f
            val newWidthPx = column.newChar?.let {
                measurer.measure(AnnotatedString(it.toString()), style).size.width.toFloat()
            } ?: 0f
            val widthPx = numericColumnWidthPx(oldWidthPx, newWidthPx, lp)
            Box(
                Modifier
                    .width(with(density) { widthPx.toDp() })
                    .height(with(density) { heightPx.toDp() })
                    .clipToBounds(),
            ) {
                if (column.oldChar != null && kind != NumericColumnKind.Same) {
                    val dy = if (kind == NumericColumnKind.Crossfade) 0f else oldDy
                    BasicText(
                        column.oldChar.toString(),
                        Modifier.graphicsLayer { translationY = dy; alpha = fadeOld }
                            .then(if (blurDp > 0.3f) Modifier.blur(blurDp.dp) else Modifier),
                        style,
                        maxLines = 1,
                    )
                }
                if (column.newChar != null) {
                    val dy = if (kind == NumericColumnKind.Same || kind == NumericColumnKind.Crossfade) 0f else newDy
                    BasicText(
                        column.newChar.toString(),
                        Modifier.graphicsLayer { translationY = dy; alpha = if (kind == NumericColumnKind.Same) 1f else fadeNew }
                            .then(if (blurDp > 0.3f) Modifier.blur(blurDp.dp) else Modifier),
                        style,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
internal fun numericRoll(
    text: String,
    transition: BlazeContentTransition.NumericText?,
    eligible: Boolean,
    pending: GlassTransaction.Pending? = GlassTransaction.pending,
): Triple<String, Float, Boolean>? =
    if (transition != null && eligible && LocalLayoutDirection.current == LayoutDirection.Ltr &&
        remember(text) { supportsNumericRollColumns(text) }) {
        rememberNumericRoll(text, transition, pending)
    } else null

@Composable
private fun rememberNumericRoll(
    text: String,
    transition: BlazeContentTransition.NumericText,
    pending: GlassTransaction.Pending?,
): Triple<String, Float, Boolean>? {
    val state = remember { NumericRollState() }
    var trigger by remember { mutableIntStateOf(0) }
    var fromText by remember { mutableStateOf<String?>(null) }
    val progress = remember { Animatable(1f) }
    if (state.observe(text, transition, pending)) trigger++
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        val from = state.fromText
        val animation = state.animation
        state.announced = false
        if (from == null || animation == null) {
            fromText = null
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        progress.snapTo(0f)
        fromText = from
        progress.animateTo(1f, animation.spec<Float>())
        if (state.fromText == from) fromText = null
    }
    val rollingFrom = fromText
    if (state.announced) return state.fromText?.takeIf { state.animation != null }?.let { Triple(it, 0f, state.up) }
    return if (rollingFrom != null && rollingFrom != text) Triple(rollingFrom, progress.value, state.up) else null
}
