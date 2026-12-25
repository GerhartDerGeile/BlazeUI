package io.github.gerhartdergeile.blazeui

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.platform.LocalView

/**
 * The haptic a view plays when a value changes, like SwiftUI's `SensoryFeedback` (iOS 17+, plus the
 * iOS 26 additions). Attach it with [Modifier.sensoryFeedback].
 *
 * Flexibility maps rigid→Rigid, solid→Medium (not Heavy), soft→Soft.
 *
 * They are kept in the API so SwiftUI code migrates unchanged; their real mapping (another code path?) is open. Playing
 * a haptic there would invent behaviour.
 *
 * Android has no 1:1 Taptic equivalents and `View.performHapticFeedback` has no amplitude, so every Android assignment
 * below is `.5 steps one level softer).
 */
sealed class BlazeSensoryFeedback {
    /** SwiftUI `.success`. */
    data object Success : BlazeSensoryFeedback()

    /** SwiftUI `.warning`.). */
    data object Warning : BlazeSensoryFeedback()

    /** SwiftUI `.error`. */
    data object Error : BlazeSensoryFeedback()

    /**
     * SwiftUI `.selection` and `.selection(.maximum/.minimum/.on/.off)` (iOS 26): the plain case is [Default] here
     * because Kotlin cannot also nest the iOS-26 cases under a same-named object; the four iOS-26 cases are silent.)
     * for [Default].
     */
    sealed class Selection : BlazeSensoryFeedback() {
        /** SwiftUI `.selection` (plain). */
        data object Default : Selection()

        /** SwiftUI `.selection(.maximum)` (iOS 26). */
        data object Maximum : Selection()

        /** SwiftUI `.selection(.minimum)` (iOS 26). */
        data object Minimum : Selection()

        /** SwiftUI `.selection(.on)` (iOS 26). */
        data object On : Selection()

        /** SwiftUI `.selection(.off)` (iOS 26). */
        data object Off : Selection()
    }

    /** SwiftUI `.increase`. */
    data object Increase : BlazeSensoryFeedback()

    /** SwiftUI `.decrease`. */
    data object Decrease : BlazeSensoryFeedback()

    /** SwiftUI `.alignment`. */
    data object Alignment : BlazeSensoryFeedback()

    /** SwiftUI `.pathComplete` (iOS 17.5). */
    data object PathComplete : BlazeSensoryFeedback()

    /** SwiftUI `.levelChange`: silent, as iOS plays nothing for it. See the class doc. */
    data object LevelChange : BlazeSensoryFeedback()

    /** SwiftUI `.start`: silent, as iOS plays nothing for it. See the class doc. */
    data object Start : BlazeSensoryFeedback()

    /** SwiftUI `.stop`: silent, as iOS plays nothing for it. See the class doc. */
    data object Stop : BlazeSensoryFeedback()

    /** Nested exactly like SwiftUI's `SensoryFeedback.press(...)`. */
    sealed class Press : BlazeSensoryFeedback() {
        /** SwiftUI `.press(.button)`. */
        data object Button : Press()

        /** SwiftUI `.press`. */
        data object ButtonIconOnly : Press()

        /** SwiftUI `.press(.slider)`. */
        data object Slider : Press()

        /** SwiftUI `.press(.toggle)`. */
        data object Toggle : Press()

        /** SwiftUI `.press(.tab)`. */
        data object Tab : Press()
    }

    /** Nested exactly like SwiftUI's `SensoryFeedback.release(...)`. */
    sealed class Release : BlazeSensoryFeedback() {
        /** SwiftUI `.release(.slider)`. */
        data object Slider : Release()
    }

    private data class ImpactCase(
        val weight: BlazeImpactWeight?,
        val flexibility: BlazeImpactFlexibility?,
        val intensity: Double,
    ) : BlazeSensoryFeedback() {
        init {
            require((weight == null) != (flexibility == null)) {
                "An impact needs exactly one of weight/flexibility"
            }
        }
    }

    companion object {
        /** SwiftUI `.impact(weight:intensity)`; [weight] defaults to `.medium`, [intensity] to 1. */
        fun Impact(weight: BlazeImpactWeight = BlazeImpactWeight.Medium, intensity: Double = 1.0): BlazeSensoryFeedback =
            ImpactCase(weight, null, intensity.coerceIn(0.0, 1.0))

        /** SwiftUI `.impact(flexibility:intensity)`; [intensity] defaults to 1. */
        fun Impact(flexibility: BlazeImpactFlexibility, intensity: Double = 1.0): BlazeSensoryFeedback =
            ImpactCase(null, flexibility, intensity.coerceIn(0.0, 1.0))
    }

    internal val impactParts: Triple<BlazeImpactWeight?, BlazeImpactFlexibility?, Double>?
        get() = (this as? ImpactCase)?.let { Triple(it.weight, it.flexibility, it.intensity) }
}

/** SwiftUI `SensoryFeedback.Weight`. Intended order Light/Medium/Heavy (see the anomaly note on [BlazeSensoryFeedback]). */
enum class BlazeImpactWeight { Light, Medium, Heavy }

/** SwiftUI `SensoryFeedback.Flexibility`: rigid→Rigid, solid→Medium, soft→Soft. */
enum class BlazeImpactFlexibility { Rigid, Solid, Soft }

/**
 * SwiftUI `.sensoryFeedback(feedback, trigger)`: plays [feedback] whenever [trigger] changes to a different value — not
 * when the view first appears with its initial value.
 */
fun <T> Modifier.sensoryFeedback(feedback: BlazeSensoryFeedback, trigger: T): Modifier =
    sensoryFeedback(trigger) { _, _ -> feedback }

/**
 * SwiftUI `.sensoryFeedback(feedback, trigger:, condition)`: like [sensoryFeedback] above, but plays only when
 * [condition] holds for the old/new pair.
 */
fun <T> Modifier.sensoryFeedback(
    feedback: BlazeSensoryFeedback,
    trigger: T,
    condition: (old: T, new: T) -> Boolean,
): Modifier = sensoryFeedback(trigger) { old, new -> conditionalSensoryFeedback(feedback, condition, old, new) }

internal fun <T> conditionalSensoryFeedback(
    feedback: BlazeSensoryFeedback,
    condition: (old: T, new: T) -> Boolean,
    old: T,
    new: T,
): BlazeSensoryFeedback? = if (condition(old, new)) feedback else null

/**
 * SwiftUI `.sensoryFeedback(trigger) { old, new -> SensoryFeedback? }`: the closure decides per change; returning null
 * (or a silent case such as [BlazeSensoryFeedback.LevelChange]) plays nothing. Fires only on an actual change of
 * [trigger], never for its initial value.
 *
 * ```
 * var count by remember { mutableIntStateOf(0) }
 * Column(Modifier.sensoryFeedback(count) { old, new ->
 *     if (new > old) BlazeSensoryFeedback.Increase else BlazeSensoryFeedback.Decrease
 * }) { … }
 * ```
 */
fun <T> Modifier.sensoryFeedback(
    trigger: T,
    feedback: (old: T, new: T) -> BlazeSensoryFeedback?,
): Modifier = composed {
    val view = LocalView.current
    val currentFeedback by rememberUpdatedState(feedback)
    val tracker = remember { SensoryTriggerTracker(trigger) }
    LaunchedEffect(trigger) {
        tracker.advance(trigger, currentFeedback)?.let { playSensoryFeedback(view, it) }
    }
    this
}

internal class SensoryTriggerTracker<T>(initial: T) {
    var previous: T = initial
        private set

    fun advance(new: T, resolve: (old: T, new: T) -> BlazeSensoryFeedback?): BlazeSensoryFeedback? {
        if (new == previous) return null
        val old = previous
        previous = new
        return resolve(old, new)
    }
}

internal enum class SensoryHapticKind { Confirm, Reject, KeyboardTap, SegmentTick, FrequentTick, VirtualKey, GestureActivate, ContextClick, ClockTick }

internal fun sensoryHapticKind(feedback: BlazeSensoryFeedback, api34: Boolean): SensoryHapticKind? {
    val frequent = if (api34) SensoryHapticKind.FrequentTick else SensoryHapticKind.ClockTick
    val segment = if (api34) SensoryHapticKind.SegmentTick else SensoryHapticKind.ContextClick
    return when (feedback) {
        BlazeSensoryFeedback.Success -> SensoryHapticKind.Confirm
        BlazeSensoryFeedback.Warning -> if (api34) SensoryHapticKind.KeyboardTap else SensoryHapticKind.ContextClick
        BlazeSensoryFeedback.Error -> SensoryHapticKind.Reject
        BlazeSensoryFeedback.Selection.Default,
        BlazeSensoryFeedback.Increase,
        BlazeSensoryFeedback.Decrease -> frequent
        BlazeSensoryFeedback.Alignment,
        BlazeSensoryFeedback.PathComplete -> if (api34) SensoryHapticKind.GestureActivate else SensoryHapticKind.ContextClick
        BlazeSensoryFeedback.LevelChange,
        BlazeSensoryFeedback.Start,
        BlazeSensoryFeedback.Stop,
        BlazeSensoryFeedback.Selection.Maximum,
        BlazeSensoryFeedback.Selection.Minimum,
        BlazeSensoryFeedback.Selection.On,
        BlazeSensoryFeedback.Selection.Off,
        BlazeSensoryFeedback.Press.Button,
        BlazeSensoryFeedback.Press.ButtonIconOnly,
        BlazeSensoryFeedback.Press.Slider,
        BlazeSensoryFeedback.Press.Toggle,
        BlazeSensoryFeedback.Press.Tab,
        BlazeSensoryFeedback.Release.Slider -> null
        else -> {
            val (weight, flexibility, _) = feedback.impactParts ?: return null
            val nominal = when (weight) {
                BlazeImpactWeight.Light -> frequent
                BlazeImpactWeight.Medium -> segment
                BlazeImpactWeight.Heavy -> SensoryHapticKind.VirtualKey
                null -> when (flexibility) {
                    BlazeImpactFlexibility.Rigid -> SensoryHapticKind.VirtualKey
                    BlazeImpactFlexibility.Solid -> segment
                    BlazeImpactFlexibility.Soft -> frequent
                    null -> return null
                }
            }
            if (feedback.impactParts!!.third < 0.5) {
                when (nominal) {
                    SensoryHapticKind.VirtualKey -> segment
                    SensoryHapticKind.SegmentTick, SensoryHapticKind.ContextClick -> frequent
                    else -> nominal
                }
            } else nominal
        }
    }
}

private fun playSensoryFeedback(view: View, feedback: BlazeSensoryFeedback) {
    val kind = sensoryHapticKind(feedback, android.os.Build.VERSION.SDK_INT >= 34) ?: return
    val constant = when (kind) {
        SensoryHapticKind.Confirm -> HapticFeedbackConstants.CONFIRM
        SensoryHapticKind.Reject -> HapticFeedbackConstants.REJECT
        SensoryHapticKind.KeyboardTap -> HapticFeedbackConstants.KEYBOARD_TAP
        SensoryHapticKind.SegmentTick -> HapticFeedbackConstants.SEGMENT_TICK
        SensoryHapticKind.FrequentTick -> HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        SensoryHapticKind.VirtualKey -> HapticFeedbackConstants.VIRTUAL_KEY
        SensoryHapticKind.GestureActivate -> HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
        SensoryHapticKind.ContextClick -> HapticFeedbackConstants.CONTEXT_CLICK
        SensoryHapticKind.ClockTick -> HapticFeedbackConstants.CLOCK_TICK
    }
    view.performHapticFeedback(constant)
}
