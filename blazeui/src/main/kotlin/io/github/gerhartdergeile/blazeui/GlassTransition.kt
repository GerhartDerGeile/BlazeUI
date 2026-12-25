package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import kotlin.math.PI

/**
 * Navigation and presentation transition style, like SwiftUI's `NavigationTransition`.
 * Pass [zoom] to [BlazeSheet] or [BlazeNavigationStack] so the sheet or page grows directly out of the view or
 * toolbar button marked with [matchedTransitionSource] (using the same `sourceID` and [BlazeNamespace]), and shrinks
 * back into it on dismiss.
 */
sealed class BlazeNavigationTransition {
    /** SwiftUI `.automatic`: default slide push/pop (or bottom slide for a sheet). */
    data object Automatic : BlazeNavigationTransition()

    /**
     * SwiftUI `.zoom(sourceID:in)`: grows out of the source registered with [matchedTransitionSource] under [sourceID]
     * in [namespace] and morphs back into it on dismiss.
     */
    data class Zoom(val sourceID: Any, val namespace: BlazeNamespace) : BlazeNavigationTransition()

    companion object {
        /** SwiftUI `.automatic`. */
        val automatic: BlazeNavigationTransition = Automatic

        /** SwiftUI `.zoom(sourceID:in)`. */
        fun zoom(sourceID: Any, namespace: BlazeNamespace): BlazeNavigationTransition = Zoom(sourceID, namespace)
    }
}

internal val LocalMatchedSourceCornerRadius = compositionLocalOf<Float?> { null }

@Stable
internal class MatchedTransitionSourceEntry(val id: Any) {
    var coordinates by mutableStateOf<LayoutCoordinates?>(null)
    var cornerRadiusDp by mutableStateOf<Float?>(null)
    var iconDrawer by mutableStateOf<(@Composable () -> Unit)?>(null)
    var hidden by mutableStateOf(false)
    var visibilityAlpha by mutableStateOf(1f)
    var lastWindowRect: Rect? = null

    fun boundsIn(space: LayoutCoordinates?): Rect? {
        if (space == null || !space.isAttached) return null
        val own = coordinates
        if (own != null && own.isAttached) {
            val r = Rect(space.localPositionOf(own, Offset.Zero), Size(own.size.width.toFloat(), own.size.height.toFloat()))
            lastWindowRect = own.boundsInWindow()
            return r
        }
        val win = lastWindowRect ?: return null
        val origin = space.boundsInWindow().topLeft
        return win.translate(-origin.x, -origin.y)
    }
}

/**
 * Marks this element as the origin of a [BlazeNavigationTransition.zoom] transition, like SwiftUI's
 * `.matchedTransitionSource(id:in)`. A [BlazeSheet] or [BlazeNavigationStack] destination with
 * `BlazeNavigationTransition.zoom(id, namespace)` grows out of this view's bounds and shrinks back into it on dismiss,
 * hiding the resting view while the morphed glass or card takes its place.
 *
 * Inside a [BlazeList] row, the row's 26 pt corner radius is picked up automatically; pass [cornerRadius] only for
 * custom shapes whose corner differs from a capsule.
 */
fun Modifier.matchedTransitionSource(
    id: Any,
    namespace: BlazeNamespace,
    cornerRadius: Dp? = null,
): Modifier = composed {
    val inheritedCorner = LocalMatchedSourceCornerRadius.current
    val entry = remember(namespace, id) {
        namespace.transitionSources.getOrPut(id) { MatchedTransitionSourceEntry(id) }
    }
    entry.cornerRadiusDp = cornerRadius?.value ?: inheritedCorner
    DisposableEffect(namespace, id, entry) {
        namespace.transitionSources[id] = entry
        onDispose {
            entry.coordinates = null
            if (!entry.hidden && namespace.transitionSources[id] === entry) {
                namespace.transitionSources.remove(id)
            }
        }
    }
    Modifier
        .onGloballyPositioned { coords ->
            entry.coordinates = coords
            entry.lastWindowRect = coords.boundsInWindow()
        }
        .graphicsLayer { alpha = if (entry.hidden) 0f else entry.visibilityAlpha.coerceIn(0f, 1f) }
}

internal object GlassTransitionSpecs {
    private fun responseSpring(dampingRatio: Float, response: Float, threshold: Float = 0.001f): SpringSpec<Float> =
        spring(
            dampingRatio = dampingRatio,
            stiffness = (2.0 * PI / response).let { (it * it).toFloat() },
            visibilityThreshold = threshold,
        )

    const val ZOOM_DIMMING_OPACITY = 0.15f
    const val ZOOM_SHADOW_OPACITY = 0.4f
    const val ZOOM_SHADOW_RADIUS_DP = 40f
    const val ZOOM_SHADOW_Y_OFFSET_DP = 10f
    const val RECEDED_BG_SCALE_DOWN_DP = 34.666667f
    const val RECEDED_BG_MIN_SCALE = 0.8f
    const val FALLBACK_SOURCE_WIDTH_DP = 44f

    val zoomInSpring = responseSpring(1.0f, 0.34f)
    val zoomOutSpring = responseSpring(0.92f, 0.34f)
    val zoomOutInteractiveSpring = responseSpring(0.80f, 0.42f)
    val zoomOutInteractivePositionSpring = responseSpring(0.82f, 0.45f)
    val zoomCancelSpring = responseSpring(1.0f, 0.25f)
    val zoomTrackingSpring = responseSpring(0.86f, 0.15f)

    val sheetMorphOpenSpring = responseSpring(0.80f, 0.30f)
    val sheetMorphCloseSpring = responseSpring(0.90f, 0.30f)
    const val MORPH_J_HEIGHT_RATIO = 0.8f
    const val MORPH_MAX_J_HEIGHT_DP = 200f
    const val MORPH_BLUR_RADIUS_DP = 10f

    const val TOOLBAR_SPRING_DURATION = 0.416f
    const val TOOLBAR_SPRING_DAMPING = 0.75f
    val toolbarMorphSpring = responseSpring(TOOLBAR_SPRING_DAMPING, TOOLBAR_SPRING_DURATION)
    const val TOOLBAR_MATCHED_SCALE = 0.2f
    const val TOOLBAR_MATERIALIZE_SCALE = 1.2f
    const val TOOLBAR_BLUR_RADIUS_DP = 10f
    const val TOOLBAR_MIN_DELAY_MS = 83L

    const val TOOLBAR_SPRING_BOUNCE = 0.25f
    const val TOOLBAR_PULSE_UP_DURATION = 0.292f
    const val TOOLBAR_PULSE_UP_BOUNCE = 0.5f
    const val TOOLBAR_PULSE_DOWN_H_DELAY = 0.113f
    const val TOOLBAR_PULSE_DOWN_H_DURATION = 0.416f
    const val TOOLBAR_PULSE_DOWN_H_BOUNCE = 0.416f
    const val TOOLBAR_PULSE_DOWN_W_DELAY = 0.142f
    const val TOOLBAR_PULSE_DOWN_W_DURATION = 0.416f
    const val TOOLBAR_PULSE_DOWN_W_BOUNCE = 0.5f
    const val TOOLBAR_PULSE_MAX_POINTS = 16f
    const val TOOLBAR_ABSORB_DURATION = 0.5f
    const val TOOLBAR_ABSORB_BOUNCE = 0.3f
    const val TOOLBAR_SETTLE_S = 1.0f

    fun toolbarProgress(t: Float): Float = springStep(t, TOOLBAR_SPRING_DURATION, TOOLBAR_SPRING_BOUNCE)

    fun toolbarAbsorbProgress(t: Float): Float =
        springStep(t - TOOLBAR_MIN_DELAY_MS / 1000f, TOOLBAR_ABSORB_DURATION, TOOLBAR_ABSORB_BOUNCE)

    fun toolbarScalePulse(t: Float, width: Boolean, maxScale: Float = TOOLBAR_MATERIALIZE_SCALE): Float {
        if (t <= 0f) return 1f
        val delay = if (width) TOOLBAR_PULSE_DOWN_W_DELAY else TOOLBAR_PULSE_DOWN_H_DELAY
        val (x1, v1) = springState(minOf(t, delay), 1f, 0f, maxScale, TOOLBAR_PULSE_UP_DURATION, TOOLBAR_PULSE_UP_BOUNCE)
        if (t <= delay) return x1
        return if (width) springState(t - delay, x1, v1, 1f, TOOLBAR_PULSE_DOWN_W_DURATION, TOOLBAR_PULSE_DOWN_W_BOUNCE).first
        else springState(t - delay, x1, v1, 1f, TOOLBAR_PULSE_DOWN_H_DURATION, TOOLBAR_PULSE_DOWN_H_BOUNCE).first
    }

    fun toolbarPulseMaxScale(sizeDp: Float): Float =
        if (sizeDp <= 0f) TOOLBAR_MATERIALIZE_SCALE
        else minOf(TOOLBAR_MATERIALIZE_SCALE, 1f + TOOLBAR_PULSE_MAX_POINTS / sizeDp)

    fun springStep(t: Float, duration: Float, bounce: Float): Float =
        if (t <= 0f) 0f else springState(t, 0f, 0f, 1f, duration, bounce).first

    fun springState(t: Float, x0: Float, v0: Float, target: Float, duration: Float, bounce: Float): Pair<Float, Float> {
        val w0 = 2.0 * PI / duration
        val zeta = (1.0 - bounce).coerceAtMost(1.0)
        val a = (x0 - target).toDouble()
        val tt = t.toDouble()
        return if (zeta < 1.0) {
            val wd = w0 * kotlin.math.sqrt(1.0 - zeta * zeta)
            val b = (v0 + zeta * w0 * a) / wd
            val e = kotlin.math.exp(-zeta * w0 * tt)
            val c = kotlin.math.cos(wd * tt)
            val s = kotlin.math.sin(wd * tt)
            val x = target + e * (a * c + b * s)
            val v = e * ((-zeta * w0 * a + wd * b) * c + (-zeta * w0 * b - wd * a) * s)
            x.toFloat() to v.toFloat()
        } else {
            val b = v0 + w0 * a
            val e = kotlin.math.exp(-w0 * tt)
            val x = target + (a + b * tt) * e
            val v = (b - w0 * (a + b * tt)) * e
            x.toFloat() to v.toFloat()
        }
    }

    fun recededBackgroundScale(widthDp: Float): Float =
        if (widthDp <= 0f) 1f else ((widthDp - RECEDED_BG_SCALE_DOWN_DP) / widthDp).coerceIn(RECEDED_BG_MIN_SCALE, 1f)
}
