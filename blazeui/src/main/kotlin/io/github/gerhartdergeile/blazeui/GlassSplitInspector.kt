package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal data class InspectorColumnWidthSpec(val minDp: Float?, val idealDp: Float, val maxDp: Float?)

internal const val INSPECTOR_DEFAULT_WIDTH_DP = 280f

internal fun resolveInspectorColumnWidth(spec: InspectorColumnWidthSpec?, availableDp: Float): Float {
    val available = if (availableDp.isFinite()) availableDp.coerceAtLeast(0f) else 0f
    if (spec == null) return minOf(INSPECTOR_DEFAULT_WIDTH_DP, available)
    var width = spec.idealDp
    spec.minDp?.let { width = maxOf(width, it) }
    spec.maxDp?.let { width = minOf(width, it) }
    return width.coerceIn(0f, available)
}

internal fun inspectorColumnColor(dark: Boolean): Color =
    if (dark) Color(24, 30, 33) else Color(223, 227, 232)

internal val INSPECTOR_SPRING = spring<Float>(dampingRatio = 1f, stiffness = 341.024f)

@Stable
internal class SplitInspectorState {
    var requested by mutableStateOf(false)
        private set
    var userDismissed by mutableStateOf(false)
        private set
    var content by mutableStateOf<(@Composable () -> Unit)?>(null)
        private set
    var widthSpec by mutableStateOf<InspectorColumnWidthSpec?>(null)
        private set
    private var onDismiss: (() -> Unit)? = null
    private var inspectorOwner: Any? = null
    private var widthOwner: Any? = null

    val effective: Boolean get() = requested && !userDismissed

    fun setInspector(owner: Any, presented: Boolean, onDismiss: (() -> Unit)?, content: @Composable () -> Unit) {
        if (presented && !requested) userDismissed = false
        inspectorOwner = owner
        requested = presented
        this.onDismiss = onDismiss
        this.content = content
    }

    fun clearInspector(owner: Any) {
        if (inspectorOwner !== owner) return
        inspectorOwner = null
        requested = false
        userDismissed = false
        content = null
        onDismiss = null
    }

    fun setWidth(owner: Any, spec: InspectorColumnWidthSpec) {
        widthOwner = owner
        widthSpec = spec
    }

    fun clearWidth(owner: Any) {
        if (widthOwner !== owner) return
        widthOwner = null
        widthSpec = null
    }

    fun dismiss() {
        if (!effective) return
        userDismissed = true
        onDismiss?.invoke()
    }
}

internal val LocalSplitInspector = compositionLocalOf<SplitInspectorState?> { null }

internal val LocalInInspectorContent = compositionLocalOf { false }

/**
 * SwiftUI `.inspector(isPresented:content)`: while [isPresented] is true, [content] stands as a trailing column beside
 * the page it is attached to; SwiftUI provides no show/hide button of its own, the caller sets [isPresented] (for
 * example from a toolbar button). On a page of a [BlazeNavigationSplitView] in a wide window the column tiles: the rest
 * of the split view makes room for it. In a narrow window (compact width class) the same content is a large sheet over
 * everything — Blaze runs that through the existing [sheet] machinery (detent Large, no drag indicator); swiping it
 * down hides the inspector and runs [onDismiss]. Put it on the outermost view of a split-view page:
 *
 * [onDismiss] is Blaze's presentation spelling (as in [sheet] / [fullScreenCover]); it is optional and runs only when
 * the compact sheet is swiped away. Outside a [BlazeNavigationSplitView] the modifier has no host and does nothing. The
 * column's width is set inside [content] with [inspectorColumnWidth] (see there for the placement iOS honours).
 */
fun Modifier.inspector(
    isPresented: Boolean,
    onDismiss: (() -> Unit)? = null,
    content: @Composable () -> Unit,
): Modifier = this then InspectorElement(isPresented, onDismiss, content)

private data class InspectorElement(
    val presented: Boolean,
    val onDismiss: (() -> Unit)?,
    val content: @Composable () -> Unit,
) : ModifierNodeElement<InspectorNode>() {
    override fun create() = InspectorNode(presented, onDismiss, content)
    override fun update(node: InspectorNode) = node.update(presented, onDismiss, content)
    override fun InspectorInfo.inspectableProperties() {
        name = "inspector"
        properties["isPresented"] = presented
    }
}

private class InspectorNode(
    private var presented: Boolean,
    private var onDismiss: (() -> Unit)?,
    private var content: @Composable () -> Unit,
) : Modifier.Node(), CompositionLocalConsumerModifierNode, ObserverModifierNode {
    private var state: SplitInspectorState? = null

    private fun bind() {
        val next = currentValueOf(LocalSplitInspector)
        if (next !== state) {
            state?.clearInspector(this)
            state = next
        }
        state?.setInspector(this, presented, onDismiss, content)
    }

    override fun onAttach() = observeReads { bind() }
    override fun onObservedReadsChanged() = observeReads { bind() }

    fun update(presented: Boolean, onDismiss: (() -> Unit)?, content: @Composable () -> Unit) {
        this.presented = presented
        this.onDismiss = onDismiss
        this.content = content
        state?.setInspector(this, presented, onDismiss, content)
    }

    override fun onDetach() {
        state?.clearInspector(this)
        state = null
    }
}

/**
 * SwiftUI `.inspectorColumnWidth(min:ideal:max)`: the width the inspector column takes beside the page. Without it the
 * column is 280 pt wide.
 *
 * Placement: put it on the inspector's own content, inside [Modifier.inspector]'s content block. Applied behind
 * `.inspector(...)` on the page (or on the whole stack) the same call left all three properties at automatic and the
 * column at 280 pt — in this runtime the modifier only reaches the inspector's host from inside its content. In the
 * compact (sheet) form the width does not apply, as at iOS.
 *
 * ```
 * Modifier.inspector(show) {
 *     Column(Modifier.inspectorColumnWidth(min = 250.dp, ideal = 340.dp, max = 420.dp)) { … }
 * }
 * ```
 */
fun Modifier.inspectorColumnWidth(min: Dp? = null, ideal: Dp, max: Dp? = null): Modifier {
    requireWidth(min); requireWidth(ideal); requireWidth(max)
    return this then InspectorWidthElement(
        InspectorColumnWidthSpec(min?.value, ideal.value, max?.value))
}

/** SwiftUI `.inspectorColumnWidth(_)` fixed form: preferred, minimum and maximum all [width]. */
fun Modifier.inspectorColumnWidth(width: Dp): Modifier =
    inspectorColumnWidth(min = width, ideal = width, max = width)

private fun requireWidth(width: Dp?) {
    if (width != null) require(width.value > 0f && width.value.isFinite()) {
        "inspectorColumnWidth must be positive, was $width"
    }
}

private data class InspectorWidthElement(val spec: InspectorColumnWidthSpec) :
    ModifierNodeElement<InspectorWidthNode>() {
    override fun create() = InspectorWidthNode(spec)
    override fun update(node: InspectorWidthNode) = node.update(spec)
    override fun InspectorInfo.inspectableProperties() {
        name = "inspectorColumnWidth"
        properties["ideal"] = spec.idealDp.dp
    }
}

private class InspectorWidthNode(private var spec: InspectorColumnWidthSpec) :
    Modifier.Node(), CompositionLocalConsumerModifierNode, ObserverModifierNode {
    private var state: SplitInspectorState? = null

    private fun bind() {
        val next = if (currentValueOf(LocalInInspectorContent)) currentValueOf(LocalSplitInspector) else null
        if (next !== state) {
            state?.clearWidth(this)
            state = next
        }
        state?.setWidth(this, spec)
    }

    override fun onAttach() = observeReads { bind() }
    override fun onObservedReadsChanged() = observeReads { bind() }

    fun update(spec: InspectorColumnWidthSpec) {
        this.spec = spec
        state?.setWidth(this, spec)
    }

    override fun onDetach() {
        state?.clearWidth(this)
        state = null
    }
}
