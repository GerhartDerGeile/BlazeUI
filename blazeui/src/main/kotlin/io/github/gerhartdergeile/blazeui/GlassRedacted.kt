package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.composed
import androidx.compose.ui.modifier.modifierLocalConsumer
import androidx.compose.ui.modifier.modifierLocalProvider

/**
 * SwiftUI's `RedactionReasons`: the reasons content is redacted, as a set —
 * write `.redacted(reason: BlazeRedactionReasons.Placeholder + BlazeRedactionReasons.Privacy)` like SwiftUI's
 * `[.placeholder, .privacy]`.
 */
class BlazeRedactionReasons(val rawValue: Int) {
    operator fun plus(other: BlazeRedactionReasons): BlazeRedactionReasons =
        BlazeRedactionReasons(rawValue or other.rawValue)

    operator fun minus(other: BlazeRedactionReasons): BlazeRedactionReasons =
        BlazeRedactionReasons(rawValue and other.rawValue.inv())

    operator fun contains(reason: BlazeRedactionReasons): Boolean =
        rawValue and reason.rawValue == reason.rawValue && reason.rawValue != 0

    /** Whether no reason is set (SwiftUI's `unredacted` subtree). */
    val isEmpty: Boolean get() = rawValue == 0

    override fun equals(other: Any?): Boolean = other is BlazeRedactionReasons && other.rawValue == rawValue
    override fun hashCode(): Int = rawValue
    override fun toString(): String = "BlazeRedactionReasons($rawValue)"

    companion object {
        /** No reasons. */
        val Empty = BlazeRedactionReasons(0)

        /** SwiftUI `.placeholder` (iOS 14): covered content appears as generic placeholders. */
        val Placeholder = BlazeRedactionReasons(1)

        /** SwiftUI `.privacy` (iOS 15): covers only [Modifier.privacySensitive] content. */
        val Privacy = BlazeRedactionReasons(2)

        /** SwiftUI `.invalidated` (iOS 17): [Modifier.invalidatableContent] content pulses. */
        val Invalidated = BlazeRedactionReasons(4)
    }
}

/**
 * The redaction reasons supplied through composition, the counterpart of SwiftUI's `@Environment`. Set it (or use
 * [ProvideBlazeRedactionReasons]) to cover a subtree from a wrapper composable.
 *
 * Unlike SwiftUI's value, reading it does not show reasons set by [Modifier.redacted] or cleared by
 * [Modifier.unredacted]: those travel along the modifier chain and are combined with this value only when
 * [BlazeText] and [BlazeSymbolView] resolve what to draw.
 */
val LocalBlazeRedactionReasons = compositionLocalOf { BlazeRedactionReasons.Empty }

internal class RedactionProviderValue(val reasons: BlazeRedactionReasons, val resetAbove: Boolean)

internal val ModifierLocalRedactionReasons =
    androidx.compose.ui.modifier.modifierLocalOf<RedactionProviderValue?> { null }
internal val ModifierLocalPrivacySensitive =
    androidx.compose.ui.modifier.modifierLocalOf<Boolean?> { null }
internal val ModifierLocalInvalidatableContent =
    androidx.compose.ui.modifier.modifierLocalOf<Boolean?> { null }

/**
 * SwiftUI `.redacted(reason)`: adds [reason] to the reasons in force for this subtree — additive, never replacing.
 * Covered [BlazeText] and [BlazeSymbolView] content shows as generic bars/squares at its original size; without any
 * redaction nothing changes.
 *
 * Nesting unions: `.redacted(.placeholder)` outside with `.redacted(.privacy)` inside covers as placeholder, also over
 * unmarked text; [Modifier.unredacted] inside resets to empty before inner reasons add again. The union also spans both
 * mechanisms, [ProvideBlazeRedactionReasons] and `.redacted(…)`, in either nesting order (read-time union, see
 * `resolveRedactionReasons`).
 *
 * Blaze limit: inside an `.unredacted` subtree every composition-local reason is ignored, also one from a
 * [ProvideBlazeRedactionReasons] placed inside that subtree (SwiftUI would add it again). Use `.redacted(…)` to cover
 * content again there.
 *
 * Placeholder redaction marks Compose semantics with `hideFromAccessibility` without removing the underlying text.
 * This does not guarantee what a merged node exposes or what a screen reader announces.
 * Privacy redaction changes only how content is drawn and keeps the original text semantics.
 * Do not use redaction to protect confidential content.
 */
fun Modifier.redacted(reason: BlazeRedactionReasons): Modifier = composed {
    val accumulator = remember { RedactionAccumulator() }
    Modifier
        .modifierLocalConsumer { accumulator.parent = ModifierLocalRedactionReasons.current }
        .then(Modifier.modifierLocalProvider(ModifierLocalRedactionReasons) {
            val parent = accumulator.parent
            RedactionProviderValue((parent?.reasons ?: BlazeRedactionReasons.Empty) + reason,
                parent?.resetAbove ?: false)
        })
}

internal class RedactionAccumulator {
    var parent: RedactionProviderValue? by androidx.compose.runtime.mutableStateOf(null)
}

/**
 * SwiftUI `.unredacted`: removes every redaction reason for this subtree, so covered content shows normally again
 * inside a redacted container. Inner `.redacted(…)` adds again from empty (tree position: reset, then OR); an inner
 * [ProvideBlazeRedactionReasons] does not, see [redacted].
 *
 * Within one chain the later Compose modifier is the inner one, the reverse of SwiftUI:
 * `Modifier.redacted(…).unredacted` shows the content, `Modifier.unredacted.redacted(…)` covers it.
 */
fun Modifier.unredacted(): Modifier =
    modifierLocalProvider(ModifierLocalRedactionReasons) {
        RedactionProviderValue(BlazeRedactionReasons.Empty, resetAbove = true)
    }

/**
 * SwiftUI `.privacySensitive(_)` (iOS 15): marks this subtree as private content. It is covered only while the
 * [BlazeRedactionReasons.Privacy] reason is in force above it; `false` unmarks the subtree.
 */
fun Modifier.privacySensitive(sensitive: Boolean = true): Modifier =
    modifierLocalProvider(ModifierLocalPrivacySensitive) { sensitive }

/**
 * SwiftUI `.invalidatableContent(_)` (iOS 17): marks this subtree as content that can go stale. While
 * [BlazeRedactionReasons.Invalidated] is in force it pulses between full and ten percent opacity instead of showing
 * steadily.
 */
fun Modifier.invalidatableContent(invalidatable: Boolean = true): Modifier =
    modifierLocalProvider(ModifierLocalInvalidatableContent) { invalidatable }

/**
 * Adds [reason] to the composition-local reasons for [content] (unions with the parent value, like SwiftUI).
 * Has no effect inside a [Modifier.unredacted] subtree, see [Modifier.redacted].
 */
@Composable
fun ProvideBlazeRedactionReasons(reason: BlazeRedactionReasons, content: @Composable () -> Unit) {
    val parent = LocalBlazeRedactionReasons.current
    CompositionLocalProvider(LocalBlazeRedactionReasons provides parent + reason, content = content)
}

internal enum class RedactionMode { None, PlaceholderBars, PrivacyBars, InvalidatedPulse }

internal fun redactionMode(reasons: BlazeRedactionReasons, sensitive: Boolean, invalidatable: Boolean): RedactionMode = when {
    BlazeRedactionReasons.Privacy in reasons && sensitive -> RedactionMode.PrivacyBars
    BlazeRedactionReasons.Placeholder in reasons -> RedactionMode.PlaceholderBars
    BlazeRedactionReasons.Invalidated in reasons && invalidatable -> RedactionMode.InvalidatedPulse
    else -> RedactionMode.None
}

internal const val REDACTION_BAR_HEIGHT_RATIO = 12f / 17f
internal const val REDACTION_BAR_RADIUS_RATIO = 2f / 17f

internal fun privacyBarWidthPx(charCount: Int, fontSizePx: Float): Float =
    charCount * 0.464f * fontSizePx

internal fun redactionBarColor(dark: Boolean): Color =
    (if (dark) Color.White else Color.Black).copy(alpha = 0.16f)

internal const val REDACTION_PULSE_FULL = 1f
internal const val REDACTION_PULSE_DIM = 0.1f

private const val REDACTION_PULSE_HALF_PERIOD_MS = 400
private const val REDACTION_PULSE_DELAY_MS = 300
private val redactionPulseEasing = CubicBezierEasing(0.33f, 0f, 0.67f, 1f)

internal val redactionPulseSpec = infiniteRepeatable<Float>(
    animation = keyframes {
        durationMillis = 2 * REDACTION_PULSE_HALF_PERIOD_MS
        REDACTION_PULSE_FULL at 0 using redactionPulseEasing
        REDACTION_PULSE_DIM at REDACTION_PULSE_HALF_PERIOD_MS using redactionPulseEasing
    },
    repeatMode = RepeatMode.Restart,
    initialStartOffset = StartOffset(REDACTION_PULSE_DELAY_MS),
)

@Composable
internal fun redactionPulseAlpha(pulsing: Boolean): Float {
    if (!pulsing) return 1f
    val transition = rememberInfiniteTransition(label = "redactedPulse")
    val alpha by transition.animateFloat(
        initialValue = REDACTION_PULSE_FULL, targetValue = REDACTION_PULSE_FULL,
        animationSpec = redactionPulseSpec,
        label = "redactedPulseAlpha",
    )
    return alpha
}

internal class RedactionRead {
    var reasons: RedactionProviderValue? by androidx.compose.runtime.mutableStateOf(null)
    var sensitive: Boolean? by androidx.compose.runtime.mutableStateOf(null)
    var invalidatable: Boolean? by androidx.compose.runtime.mutableStateOf(null)

    var drawReasons: RedactionProviderValue? = null
    var drawSensitive: Boolean? = null
    var drawInvalidatable: Boolean? = null

    var drawResolved: Boolean = false
    var fallbackReasons: BlazeRedactionReasons = BlazeRedactionReasons.Empty

    val consumer: Modifier = Modifier.modifierLocalConsumer {
        reasons = ModifierLocalRedactionReasons.current
        sensitive = ModifierLocalPrivacySensitive.current
        invalidatable = ModifierLocalInvalidatableContent.current
        drawReasons = reasons
        drawSensitive = sensitive
        drawInvalidatable = invalidatable
        drawResolved = true
    }

    fun modeAtDraw(): RedactionMode =
        redactionModeAtDraw(drawResolved, drawReasons, fallbackReasons, drawSensitive, drawInvalidatable)
}

internal fun resolveRedactionReasons(provider: RedactionProviderValue?, local: BlazeRedactionReasons): BlazeRedactionReasons = when {
    provider == null -> local
    provider.resetAbove -> provider.reasons
    else -> provider.reasons + local
}

internal fun redactionModeAtDraw(
    resolved: Boolean,
    provider: RedactionProviderValue?,
    fallback: BlazeRedactionReasons,
    sensitive: Boolean?,
    invalidatable: Boolean?,
): RedactionMode =
    if (!resolved) RedactionMode.PlaceholderBars
    else redactionMode(resolveRedactionReasons(provider, fallback), sensitive ?: false, invalidatable ?: false)

@Composable
@ReadOnlyComposable
internal fun currentRedactionMode(read: RedactionRead): RedactionMode {
    val local = LocalBlazeRedactionReasons.current
    read.fallbackReasons = local
    val reasons = resolveRedactionReasons(read.reasons, local)
    return redactionMode(reasons, read.sensitive ?: false, read.invalidatable ?: false)
}
