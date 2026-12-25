package io.github.gerhartdergeile.blazeui

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max

/**
 * Which edge of the container a view is leaving or entering through, as SwiftUI's `ScrollTransitionPhase`.
 *
 * The user's transition closure is evaluated exactly three times with these discrete cases — there is no continuously
 * wandering phase value. What moves continuously while scrolling is the *effect*, interpolated between the edge case
 * and [.Identity] (see [ScrollTransitionMath]).
 */
enum class BlazeScrollTransitionPhase(val value: Double) {
    /** About to move into the visible area at the top edge when scrolling vertically. */
    TopLeading(-1.0),
    /** In the visible area; the steady state, which generally makes no visual change. */
    Identity(0.0),
    /** About to move into the visible area at the bottom edge when scrolling vertically. */
    BottomTrailing(1.0);

    /** True exactly in the identity phase. */
    val isIdentity: Boolean get() = this == Identity
}

/**
 * The axis a scroll transition follows, as SwiftUI's `Axis`. `null` (the default) means the axis of the innermost
 * containing scroll view, or vertical when it scrolls both ways.
 */
enum class BlazeAxis { Horizontal, Vertical }

/**
 * An effect a scroll transition can apply — Blaze's mirror of SwiftUI's `VisualEffect`. The closure receives the empty
 * effect and returns a changed copy, as in SwiftUI: `content.opacity(…).scaleEffect(…)` becomes
 * `effect.opacity(…).scaleEffect(…)`.
 *
 * Defaults are "unchanged", so [BlazeScrollTransitionPhase.Identity]'s steady state is the caller's choice, as in
 * SwiftUI.
 */
class BlazeVisualEffect internal constructor(
    val alpha: Float = 1f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    /** The point scaling is centred on. */
    val anchor: BlazeUnitPoint = BlazeUnitPoint.center,
    val offsetX: Dp = 0.dp,
    val offsetY: Dp = 0.dp,
) {
    /** SwiftUI `VisualEffect.opacity(_)`. */
    fun opacity(amount: Float): BlazeVisualEffect =
        BlazeVisualEffect(amount, scaleX, scaleY, anchor, offsetX, offsetY)

    /** SwiftUI `VisualEffect.scaleEffect(_:anchor)`. */
    fun scaleEffect(scale: Float, anchor: BlazeUnitPoint = BlazeUnitPoint.center): BlazeVisualEffect =
        BlazeVisualEffect(alpha, scale, scale, anchor, offsetX, offsetY)

    /** SwiftUI `VisualEffect.scaleEffect(x:y:anchor)`. */
    fun scaleEffect(x: Float, y: Float, anchor: BlazeUnitPoint = BlazeUnitPoint.center): BlazeVisualEffect =
        BlazeVisualEffect(alpha, x, y, anchor, offsetX, offsetY)

    /** SwiftUI `VisualEffect.offset(_)` / `offset(x:y)`. */
    fun offset(x: Dp = 0.dp, y: Dp = 0.dp): BlazeVisualEffect =
        BlazeVisualEffect(alpha, scaleX, scaleY, anchor, x, y)

    override fun toString(): String =
        "BlazeVisualEffect(alpha=$alpha, scale=$scaleX/$scaleY, anchor=$anchor, offset=$offsetX/$offsetY)"
}

/** The empty effect a scroll-transition closure starts from, as SwiftUI's `EmptyVisualEffect`. */
val BlazeEmptyVisualEffect: BlazeVisualEffect = BlazeVisualEffect()

internal fun blendVisualEffects(identity: BlazeVisualEffect, edge: BlazeVisualEffect, progress: Float): BlazeVisualEffect {
    val p = progress.coerceIn(0f, 1f)
    fun lerp(a: Float, b: Float) = a + (b - a) * p
    return BlazeVisualEffect(
        alpha = lerp(edge.alpha, identity.alpha),
        scaleX = lerp(edge.scaleX, identity.scaleX),
        scaleY = lerp(edge.scaleY, identity.scaleY),
        anchor = if (p >= 1f) identity.anchor else edge.anchor,
        offsetX = edge.offsetX + (identity.offsetX - edge.offsetX) * p,
        offsetY = edge.offsetY + (identity.offsetY - edge.offsetY) * p,
    )
}

/**
 * A unit cubic Bézier warp, as SwiftUI's `UnitCurve`: [value] maps a linear progress `0…1` through the curve. The named
 * curves carry the iOS control points.
 */
class BlazeUnitCurve private constructor(
    private val x1: Double, private val y1: Double,
    private val x2: Double, private val y2: Double,
) {
    /** The curve's output at progress [at] (clamped to `0…1`), inverting `x(u) = at`. */
    fun value(at: Double): Double {
        val t = at.coerceIn(0.0, 1.0)
        if (t == 0.0 || t == 1.0) return t
        var lo = 0.0
        var hi = 1.0
        var u = t
        repeat(32) {
            val x = bezier(u, x1, x2) - t
            if (abs(x) < 1e-9) return bezier(u, y1, y2)
            if (x < 0) lo = u else hi = u
            val slope = 3.0 * (1 - u) * (1 - u) * x1 + 6.0 * (1 - u) * u * (x2 - x1) + 3.0 * u * u * (1 - x2)
            val next = if (slope > 1e-9) u - x / slope else (lo + hi) / 2
            u = if (next > lo && next < hi) next else (lo + hi) / 2
        }
        return bezier(u, y1, y2)
    }

    private fun bezier(u: Double, c1: Double, c2: Double): Double {
        val v = 1 - u
        return 3 * v * v * u * c1 + 3 * v * u * u * c2 + u * u * u
    }

    companion object {
        val EaseInOut = BlazeUnitCurve(0.42, 0.0, 0.58, 1.0)
        val EaseIn = BlazeUnitCurve(0.42, 0.0, 1.0, 1.0)
        val EaseOut = BlazeUnitCurve(0.0, 0.0, 0.58, 1.0)
        val Linear = BlazeUnitCurve(0.0, 0.0, 1.0, 1.0)

        fun bezier(startControlPoint: Offset, endControlPoint: Offset): BlazeUnitCurve =
            BlazeUnitCurve(startControlPoint.x.toDouble(), startControlPoint.y.toDouble(),
                endControlPoint.x.toDouble(), endControlPoint.y.toDouble())
    }
}

/**
 * When a row counts as fully visible, as SwiftUI's `ScrollTransitionConfiguration.Threshold`. Written like SwiftUI:
 * `Visible(0.5)` for `.visible(0.5)`, `Visible` for the static `.visible`, `Hidden` for `.hidden`, `Centered` for
 * `.centered`, and `.inset(by)` / `.interpolated(towards:amount)` as instance methods on a base threshold, as in
 * SwiftUI.
 *
 * The numbers behind the cases: the static `.visible` is `.visible(1.0)` and `.hidden` is `.visible(0.0)`; each case
 * resolves to the centre distance `R` at which the threshold is just reached — see [ScrollTransitionMath.resolve].
 */
sealed class BlazeScrollTransitionThreshold {
    /** `.visible(amount)`: fully visible once fraction [amount] of the row shows. */
    class Visible(val amount: Double = 1.0) : BlazeScrollTransitionThreshold()

    /** `.hidden`: `.visible(0.0)`. */
    data object Hidden : BlazeScrollTransitionThreshold()

    /** `.centered`: the row's centre reaches the container's centre. */
    data object Centered : BlazeScrollTransitionThreshold()

    /** `.inset(by)`: the base threshold resolved `distance` closer to the centre. */
    class Inset internal constructor(val base: BlazeScrollTransitionThreshold, val distance: Dp) :
        BlazeScrollTransitionThreshold()

    /** `.interpolated(towards:amount)`: [amount] 0 is this threshold, 1.0 is [other]. */
    class Interpolated internal constructor(
        val first: BlazeScrollTransitionThreshold, val other: BlazeScrollTransitionThreshold, val amount: Double,
    ) : BlazeScrollTransitionThreshold()

    /**
     * SwiftUI `Threshold.inset(by)`: resolved against the base, then moved [by] toward the centre (negative moves it
     * away).
     */
    fun inset(by: Dp): BlazeScrollTransitionThreshold = Inset(this, by)

    /** SwiftUI `Threshold.interpolated(towards:amount)`. */
    fun interpolated(towards: BlazeScrollTransitionThreshold, amount: Double): BlazeScrollTransitionThreshold =
        Interpolated(this, towards, amount)
}

/**
 * How a scroll transition follows the scroll, as SwiftUI's `ScrollTransitionConfiguration`. Written like SwiftUI:
 * `BlazeScrollTransitionConfiguration.Interactive` (the default of [Modifier.scrollTransition]), `.Animated`,
 * `.Identity`, and `.threshold(…)` / `.animation(…)` copy-modifiers.
 *
 * `.animated` carries `.visible(0.5)` and `Animation.default`. With `.interactive`, an [animation] makes the effect lag
 * behind the scroll position; Blaze runs the progress onto that animation, as SwiftUI runs it on the progress value.
 */
sealed class BlazeScrollTransitionConfiguration {
    /** The threshold at which the row counts as arrived (read per kind; see the class KDoc). */
    abstract val threshold: BlazeScrollTransitionThreshold

    /** The animation the progress runs on, or null for "follow the scroll at once". */
    abstract val animation: BlazeAnimation?

    /** `.interactive(timingCurve)`: the effect is interpolated as the view is scrolled. */
    class Interactive(
        val timingCurve: BlazeUnitCurve = BlazeUnitCurve.EaseInOut,
        override val threshold: BlazeScrollTransitionThreshold = BlazeScrollTransitionThreshold.Visible(1.0),
        override val animation: BlazeAnimation? = null,
    ) : BlazeScrollTransitionConfiguration() {
        override fun threshold(threshold: BlazeScrollTransitionThreshold): Interactive =
            Interactive(timingCurve, threshold, animation)
        override fun animation(animation: BlazeAnimation): Interactive =
            Interactive(timingCurve, threshold, animation)
    }

    /** `.animated(animation)`: the phase flips discretely at the threshold and the animation runs the change. */
    class Animated(
        override val animation: BlazeAnimation? = BlazeAnimation.default,
        override val threshold: BlazeScrollTransitionThreshold = BlazeScrollTransitionThreshold.Visible(0.5),
    ) : BlazeScrollTransitionConfiguration() {
        override fun threshold(threshold: BlazeScrollTransitionThreshold): Animated =
            Animated(animation, threshold)
        override fun animation(animation: BlazeAnimation): Animated =
            Animated(animation, threshold)
    }

    /** `.identity`: does not change the appearance of the view. */
    data object Identity : BlazeScrollTransitionConfiguration() {
        override val threshold: BlazeScrollTransitionThreshold = BlazeScrollTransitionThreshold.Visible(1.0)
        override val animation: BlazeAnimation? = null
        override fun threshold(threshold: BlazeScrollTransitionThreshold): BlazeScrollTransitionConfiguration = this
        override fun animation(animation: BlazeAnimation): BlazeScrollTransitionConfiguration = this
    }

    /** SwiftUI `threshold(_)`: a copy with this threshold. */
    abstract fun threshold(threshold: BlazeScrollTransitionThreshold): BlazeScrollTransitionConfiguration

    /** SwiftUI `animation(_)`: a copy whose progress runs on this animation. */
    abstract fun animation(animation: BlazeAnimation): BlazeScrollTransitionConfiguration
}

/**
 * SwiftUI `.scrollTransition(_:axis:transition)` on a [BlazeList]/[BlazeForm] row: as the row scrolls through the
 * list's visible area, the [transition] effect is applied per row — the closure sees the empty effect and the discrete
 * [BlazeScrollTransitionPhase], and the row's shown effect is blended between the edge phase and the identity phase by
 * the scroll progress (see [ScrollTransitionMath]).
 *
 * ```
 * item(key = row, modifier = Modifier.scrollTransition { effect, phase ->
 *     val k = abs(phase.value).toFloat()
 *     effect.opacity(1f - 0.5f * k).scaleEffect(1f - 0.2f * k)
 * }) { … }
 * ```
 *
 * The single [configuration] applies symmetrically at both edges; [axis] `null` takes the list's (vertical) axis.
 */
fun Modifier.scrollTransition(
    configuration: BlazeScrollTransitionConfiguration = BlazeScrollTransitionConfiguration.Interactive(),
    axis: BlazeAxis? = null,
    transition: (BlazeVisualEffect, BlazeScrollTransitionPhase) -> BlazeVisualEffect,
): Modifier = this then ScrollTransitionElement(configuration, configuration, axis, transition)

/**
 * SwiftUI `.scrollTransition(topLeading:bottomTrailing:axis:transition)`: separate configurations for the leading (top)
 * and trailing (bottom) edge. The edge a row is currently entering or leaving through picks its configuration, as in
 * SwiftUI.
 */
fun Modifier.scrollTransition(
    topLeading: BlazeScrollTransitionConfiguration,
    bottomTrailing: BlazeScrollTransitionConfiguration,
    axis: BlazeAxis? = null,
    transition: (BlazeVisualEffect, BlazeScrollTransitionPhase) -> BlazeVisualEffect,
): Modifier = this then ScrollTransitionElement(topLeading, bottomTrailing, axis, transition)

private class ScrollTransitionNode : Modifier.Node()

private data class ScrollTransitionElement(
    val topLeading: BlazeScrollTransitionConfiguration,
    val bottomTrailing: BlazeScrollTransitionConfiguration,
    val axis: BlazeAxis?,
    val transition: (BlazeVisualEffect, BlazeScrollTransitionPhase) -> BlazeVisualEffect,
) : ModifierNodeElement<ScrollTransitionNode>() {
    override fun create() = ScrollTransitionNode()
    override fun update(node: ScrollTransitionNode) = Unit
}

internal data class ScrollTransitionBinding(
    val topLeading: BlazeScrollTransitionConfiguration,
    val bottomTrailing: BlazeScrollTransitionConfiguration,
    val axis: BlazeAxis?,
    val transition: (BlazeVisualEffect, BlazeScrollTransitionPhase) -> BlazeVisualEffect,
)

internal fun scrollTransitionOf(modifier: Modifier): ScrollTransitionBinding? =
    modifier.foldIn(null as ScrollTransitionBinding?) { acc, e ->
        (e as? ScrollTransitionElement)?.let {
            ScrollTransitionBinding(it.topLeading, it.bottomTrailing, it.axis, it.transition)
        } ?: acc
    }

internal data class ScrollTransitionTarget(
    val phase: BlazeScrollTransitionPhase,
    val progress: Float,
    val animation: BlazeAnimation?,
)

internal class ScrollTransitionEffects(
    val topLeading: BlazeVisualEffect,
    val identity: BlazeVisualEffect,
    val bottomTrailing: BlazeVisualEffect,
) {
    fun effectFor(phase: BlazeScrollTransitionPhase, progress: Float): BlazeVisualEffect {
        if (progress >= 1f) return identity
        val edge = when (phase) {
            BlazeScrollTransitionPhase.TopLeading -> topLeading
            BlazeScrollTransitionPhase.BottomTrailing -> bottomTrailing
            BlazeScrollTransitionPhase.Identity -> identity
        }
        if (edge === identity) return identity
        return blendVisualEffects(identity, edge, progress)
    }
}

internal fun evaluateScrollTransitionEffects(
    transition: (BlazeVisualEffect, BlazeScrollTransitionPhase) -> BlazeVisualEffect,
): ScrollTransitionEffects = ScrollTransitionEffects(
    transition(BlazeEmptyVisualEffect, BlazeScrollTransitionPhase.TopLeading),
    transition(BlazeEmptyVisualEffect, BlazeScrollTransitionPhase.Identity),
    transition(BlazeEmptyVisualEffect, BlazeScrollTransitionPhase.BottomTrailing),
)

internal object ScrollTransitionMath {
    fun resolve(threshold: BlazeScrollTransitionThreshold, containerLength: Double, targetLength: Double,
        density: Double): Double {
        val halfSum = (containerLength + targetLength) / 2
        return when (threshold) {
            is BlazeScrollTransitionThreshold.Visible -> halfSum - threshold.amount * targetLength
            BlazeScrollTransitionThreshold.Hidden -> halfSum
            BlazeScrollTransitionThreshold.Centered -> 0.0
            is BlazeScrollTransitionThreshold.Inset -> max(
                0.0, resolve(threshold.base, containerLength, targetLength, density) -
                    threshold.distance.value.toDouble() * density)
            is BlazeScrollTransitionThreshold.Interpolated -> {
                val r1 = resolve(threshold.first, containerLength, targetLength, density)
                val r2 = resolve(threshold.other, containerLength, targetLength, density)
                r1 + threshold.amount * (r2 - r1)
            }
        }
    }

    fun progress(configuration: BlazeScrollTransitionConfiguration, containerLength: Double,
        targetLength: Double, centerDistance: Double, density: Double): Double {
        if (containerLength <= 0 || targetLength <= 0) return 1.0
        if (configuration is BlazeScrollTransitionConfiguration.Identity) return 1.0
        val halfSum = (containerLength + targetLength) / 2
        val r = resolve(configuration.threshold, containerLength, targetLength, density)
        val raw = if (halfSum - r <= 0) {
            if (centerDistance < halfSum) 1.0 else 0.0
        } else {
            ((halfSum - centerDistance) / (halfSum - r)).coerceIn(0.0, 1.0)
        }
        return when (configuration) {
            is BlazeScrollTransitionConfiguration.Interactive -> configuration.timingCurve.value(at = raw)
            is BlazeScrollTransitionConfiguration.Animated -> if (centerDistance <= r) 1.0 else 0.0
            BlazeScrollTransitionConfiguration.Identity -> 1.0
        }
    }

    fun phaseOf(signedCenterDistance: Double): BlazeScrollTransitionPhase =
        if (signedCenterDistance >= 0) BlazeScrollTransitionPhase.BottomTrailing else BlazeScrollTransitionPhase.TopLeading

    fun configurationFor(binding: ScrollTransitionBinding, phase: BlazeScrollTransitionPhase): BlazeScrollTransitionConfiguration =
        if (phase == BlazeScrollTransitionPhase.TopLeading) binding.topLeading else binding.bottomTrailing
}
