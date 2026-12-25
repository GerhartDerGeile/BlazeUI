package io.github.gerhartdergeile.blazeui

import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.round
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * How a change animates, as SwiftUI's `Animation`: pass it to [withBlazeAnimation]. The presets match SwiftUI's standard
 * springs and curves:
 *
 * | Blaze | SwiftUI | spring |
 * |---|---|---|
 * | [BlazeAnimation.default] | `.default` | 0.5 s, no bounce |
 * | [BlazeAnimation.smooth] | `.smooth` | 0.5 s, bounce 0 (damping 1.0) |
 * | [BlazeAnimation.snappy] | `.snappy` | 0.5 s, bounce 0.15 (damping 0.85) |
 * | [BlazeAnimation.bouncy] | `.bouncy` | 0.5 s, bounce 0.3 (damping 0.7) |
 */
@Immutable
class BlazeAnimation private constructor(
    private val name: String,
    private val response: Double?,
    private val dampingFraction: Double,
    private val duration: Double,
    private val curve: FloatArray?,
) {
    internal fun <T> spec(): AnimationSpec<T> = if (response != null) {
        val omega = 2.0 * Math.PI / response
        spring(dampingRatio = dampingFraction.toFloat(), stiffness = (omega * omega).toFloat())
    } else {
        val c = curve!!
        tween((duration * 1000).toInt(), easing = CubicBezierEasing(c[0], c[1], c[2], c[3]))
    }

    override fun toString() = "BlazeAnimation.$name"

    companion object {
        /** SwiftUI's `.default`: a spring of 0.5 s without bounce. */
        val default = spring(0.5, 0.0, "default")

        /** SwiftUI's `.smooth`: 0.5 s, no bounce. */
        val smooth = spring(0.5, 0.0, "smooth")

        /** SwiftUI's `.snappy`: 0.5 s, a little bounce. */
        val snappy = spring(0.5, 0.15, "snappy")

        /** SwiftUI's `.bouncy`: 0.5 s, more bounce. */
        val bouncy = spring(0.5, 0.3, "bouncy")

        /** SwiftUI's `.spring`: the same as [smooth]. */
        val spring = spring(0.5, 0.0, "spring")

        /** SwiftUI's `.spring(duration:bounce)`. */
        fun spring(duration: Double = 0.5, bounce: Double = 0.0): BlazeAnimation = spring(duration, bounce, "spring($duration, $bounce)")

        /** SwiftUI's `.smooth(duration:extraBounce)`: bounce 0 plus [extraBounce]. */
        fun smooth(duration: Double = 0.5, extraBounce: Double = 0.0): BlazeAnimation = spring(duration, extraBounce, "smooth")

        /** SwiftUI's `.snappy(duration:extraBounce)`: bounce 0.15 plus [extraBounce]. */
        fun snappy(duration: Double = 0.5, extraBounce: Double = 0.0): BlazeAnimation = spring(duration, 0.15 + extraBounce, "snappy")

        /** SwiftUI's `.bouncy(duration:extraBounce)`: bounce 0.3 plus [extraBounce]. */
        fun bouncy(duration: Double = 0.5, extraBounce: Double = 0.0): BlazeAnimation = spring(duration, 0.3 + extraBounce, "bouncy")

        /** SwiftUI's `.easeInOut(duration)`, 0.35 s unless given, with control points (0.42, 0) and (0.58, 1). */
        fun easeInOut(duration: Double = 0.35): BlazeAnimation = curve(duration, 0.42f, 0f, 0.58f, 1f, "easeInOut")

        /** SwiftUI's `.easeIn(duration)`, with control points (0.42, 0) and (1, 1). */
        fun easeIn(duration: Double = 0.35): BlazeAnimation = curve(duration, 0.42f, 0f, 1f, 1f, "easeIn")

        /** SwiftUI's `.easeOut(duration)`, with control points (0, 0) and (0.58, 1). */
        fun easeOut(duration: Double = 0.35): BlazeAnimation = curve(duration, 0f, 0f, 0.58f, 1f, "easeOut")

        /** SwiftUI's `.linear(duration)`, with control points (0, 0) and (1, 1). */
        fun linear(duration: Double = 0.35): BlazeAnimation = curve(duration, 0f, 0f, 1f, 1f, "linear")

        private fun spring(duration: Double, bounce: Double, name: String) =
            BlazeAnimation(name, duration, if (bounce >= 0) 1.0 - bounce else 1.0 / (1.0 + bounce), duration, null)

        private fun curve(duration: Double, x1: Float, y1: Float, x2: Float, y2: Float, name: String) =
            BlazeAnimation(name, null, 1.0, duration, floatArrayOf(x1, y1, x2, y2))
    }
}

/**
 * SwiftUI's `withAnimation(_:_)`: state changed in [body] animates with [animation]; `null` changes it without
 * animation. In Blaze it moves glass: every [glassEffect] whose place changes because of the change glides from its old
 * place to the new one, and inside a [GlassEffectContainer] the glass merges and splits on the way, as in SwiftUI.
 *
 * ```
 * BlazeButton({ withBlazeAnimation(BlazeAnimation.bouncy) { spread = !spread } }) { BlazeText("Collapse") }
 * ```
 *
 * Other changes (text, colour, size of views without glass) are not animated yet.
 */
fun <R> withBlazeAnimation(animation: BlazeAnimation? = BlazeAnimation.default, body: () -> R): R {
    GlassTransaction.begin(animation)
    return body()
}

internal object GlassTransaction {
    class Pending(val animation: BlazeAnimation?)

    @Volatile var pending: Pending? = null
        private set
    private var token = 0

    fun begin(animation: BlazeAnimation?) {
        val mine = Pending(animation)
        pending = mine
        val t = ++token
        val end = Runnable {
            Choreographer.getInstance().postFrameCallback {
                Choreographer.getInstance().postFrameCallback { if (token == t) pending = null }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) end.run() else Handler(Looper.getMainLooper()).post(end)
    }
}

internal fun Modifier.glassAnimatedPlacement(): Modifier = this then GlassPlacementElement

private object GlassPlacementElement : ModifierNodeElement<GlassPlacementNode>() {
    override fun create() = GlassPlacementNode()
    override fun update(node: GlassPlacementNode) = Unit
    override fun hashCode() = 0x6c617373
    override fun equals(other: Any?) = other === this
}

private class GlassPlacementNode : Modifier.Node(), LayoutModifierNode, TraversableNode {
    override val traverseKey: Any get() = GlassPlacementElement
    private var placedAt: LayoutCoordinates? = null
    private var target: Offset? = null
    private var delta = Offset.Zero
    private var velocity = Offset.Zero
    private var frame by mutableLongStateOf(0L)
    private var job: Job? = null

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            frame
            val now = coordinates?.let { placedAt = it; place(it) }
            val old = target
            if (now != null) {
                target = now
                if (old != null && old != now) moved(old - now)
            }
            placeable.place(delta.round())
        }
    }

    private fun place(c: LayoutCoordinates): Offset {
        val outer = findNearestAncestor()
        val around = outer?.placedAt?.takeIf { it.isAttached }
        return if (outer != null && around != null) c.positionInRoot() - around.positionInRoot() - outer.delta
        else c.positionInRoot()
    }

    private fun moved(shift: Offset) {
        val animation = GlassTransaction.pending?.animation ?: return
        if (!isAttached) return
        delta += shift
        job?.cancel()
        val animate = TargetBasedAnimation(animation.spec(), Offset.VectorConverter, delta, Offset.Zero,
            Offset.VectorConverter.convertToVector(velocity))
        job = coroutineScope.launch {
            var start = -1L
            while (true) {
                val done = withFrameNanos { now ->
                    if (start < 0) start = now
                    val played = now - start
                    delta = animate.getValueFromNanos(played)
                    velocity = Offset.VectorConverter.convertFromVector(animate.getVelocityVectorFromNanos(played))
                    val finished = animate.isFinishedFromNanos(played)
                    if (finished) { delta = Offset.Zero; velocity = Offset.Zero }
                    frame++
                    finished
                }
                if (done) break
            }
        }
    }
}
