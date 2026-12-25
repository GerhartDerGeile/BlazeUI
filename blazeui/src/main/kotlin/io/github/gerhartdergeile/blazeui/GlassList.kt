package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal object GlassListMetrics {
    const val CORNER = 26f
    const val MIN_ROW_HEIGHT = 52f
    const val ROW_VERTICAL = 15f
    const val ROW_LEADING = 16f
    const val COMPACT_LEADING_EXTRA = 4f
    const val ROW_TRAILING = 16f
    const val CARD_INSET = 16f
    const val EDIT_SHIFT = 40f
    const val EDIT_CONTROL_X = 15.1667f
    const val EDIT_CONTROL_SIZE = 25.6667f
    const val EDIT_CIRCLE = 21.8f
    const val EDIT_RING = 1.5f
    const val EDIT_DELETE_SHIFT = 80f
    const val EDIT_MINUS_WIDTH = 10.7f
    const val EDIT_MINUS_HEIGHT = 1.7f
    const val EDIT_HANDLE_FRAME_WIDTH = 27f
    const val EDIT_HANDLE_FRAME_HEIGHT = 44f
    const val EDIT_HANDLE_WIDTH = 20.3f
    const val EDIT_HANDLE_HEIGHT = 11.3f
    const val EDIT_HANDLE_LINE_GAP = 4.7f
    const val EDIT_HANDLE_GAP = 8.5f
    const val HEADER_VERTICAL = 10f
    const val FOOTER_TOP = 8f
    const val FOOTER_BOTTOM = 6f
    const val COMPACT_TOP_MARGIN = 35f
    const val SECTION_GAP = 17.5f
    const val SEPARATOR = 1f
    const val SEPARATOR_TRAILING = 16f
    const val CHEVRON_WIDTH = 7f
    const val CHEVRON_HEIGHT = 12f
    const val CHEVRON_TRAILING = 18.333f
    const val CHEVRON_GAP = 16f
    const val CHEVRON_STROKE = 2f

    const val ACTION_SYMBOL = 18f
    const val ACTION_SYMBOL_BOX = 24f
    const val SPRING_DURATION = 0.5f
    const val SWIPE_HYSTERESIS = 25f

    const val HIGHLIGHT_DELAY_MS = 150L
    const val HIGHLIGHT_HOLD_END_MS = 325L
    const val SELECTED_FALLBACK_MS = 1000L
}

internal object GlassListColors {
    fun background(dark: Boolean) = if (dark) Color.Black else Color(0xFFF2F2F7)
    fun cell(dark: Boolean) = if (dark) Color(0xFF1C1C1E) else Color.White
    fun plainCell(dark: Boolean) = if (dark) Color.Black else Color.White
    const val vibrantCellAmount = 0.06f
    fun separator(dark: Boolean) = if (dark) Color(0x80545458) else Color(0x1F3C3C43)
    fun secondaryLabel(dark: Boolean) = if (dark) Color(0x99EBEBF5) else Color(0x993C3C43)
    fun tertiaryLabel(dark: Boolean) = if (dark) Color(0x4CEBEBF5) else Color(0x4C3C3C43)
    fun swiped(dark: Boolean) = if (dark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA)
    fun highlighted(dark: Boolean) = if (dark) Color(0xFF3A3A3C) else Color(0xFFD1D1D6)
    fun red(dark: Boolean) = if (dark) Color(0xFFFF4245) else Color(0xFFFF383C)
    fun gray() = Color(0xFF8E8E93)
}

/**
 * How a [BlazeList] lays out its rows, like SwiftUI's list styles. [Automatic] is the iPhone's default, the inset
 * grouped cards ([InsetGrouped]); [Plain] is SwiftUI's `.plain`: rows from edge to edge on the plain background, with
 * separators.
 */
enum class BlazeListStyle { Automatic, InsetGrouped, Grouped, Plain }

/** Whether a row's separators show, like SwiftUI's `Visibility` in `.listRowSeparator(_)`. */
enum class BlazeListRowSeparatorVisibility { Automatic, Visible, Hidden }

/**
 * Per-row insets added to a list row's margins, like SwiftUI's `EdgeInsets` in `.listRowInsets(_)`: [leading] and
 * [trailing] push the row's content in from the card's edges, [top] and [bottom] add to its vertical padding.
 */
data class BlazeEdgeInsets(val top: androidx.compose.ui.unit.Dp = 0.dp, val leading: androidx.compose.ui.unit.Dp = 0.dp,
    val bottom: androidx.compose.ui.unit.Dp = 0.dp, val trailing: androidx.compose.ui.unit.Dp = 0.dp)

/**
 * The style of the [BlazeList] it sits on, like SwiftUI's `.listStyle(_)`:
 *
 * ```
 * BlazeList(Modifier.listStyle(BlazeListStyle.Plain)) { … }
 * ```
 *
 * Unlike SwiftUI it reaches only the list it is written on, not lists further inside.
 */
fun Modifier.listStyle(style: BlazeListStyle): Modifier = this then ListStyleElement(style)

private data class ListStyleElement(val style: BlazeListStyle) : androidx.compose.ui.node.ModifierNodeElement<ListStyleNode>() {
    override fun create() = ListStyleNode()
    override fun update(node: ListStyleNode) = Unit
}

internal class ListStyleNode : Modifier.Node()

private fun listStyleOf(modifier: Modifier): BlazeListStyle =
    modifier.foldIn(BlazeListStyle.Automatic) { acc, e -> (e as? ListStyleElement)?.style ?: acc }

/**
 * SwiftUI `.listRowBackground(color)` on a row's modifier: the row is drawn on [color] instead of the cell colour, for
 * example `Color.Transparent` for a picture that stands on the list's background.
 */
fun Modifier.listRowBackground(color: Color): Modifier = this then RowBackgroundElement(color)

/**
 * SwiftUI `.listRowSeparator(_)` on a row's modifier: [BlazeListRowSeparatorVisibility.Hidden] hides the separator
 * below the row, [BlazeListRowSeparatorVisibility.Visible] always shows it, [BlazeListRowSeparatorVisibility.Automatic]
 * follows the list's own rules.
 */
fun Modifier.listRowSeparator(visibility: BlazeListRowSeparatorVisibility): Modifier =
    this then RowSeparatorElement(visibility)

/**
 * SwiftUI `.listRowSeparatorTint(_)` on a row's modifier: the row's separators in [color] instead of the separator
 * colour.
 */
fun Modifier.listRowSeparatorTint(color: Color): Modifier = this then RowSeparatorTintElement(color)

/**
 * SwiftUI `.listRowInsets(_)` on a row's modifier: additional insets around the row's content, on top of the list's own
 * margins (16 pt leading/trailing, 15 pt above/below; a chevron row keeps its chevron at the trailing inset plus
 * [BlazeEdgeInsets.trailing]).
 */
fun Modifier.listRowInsets(insets: BlazeEdgeInsets): Modifier = this then RowInsetsElement(insets)

private data class RowSeparatorElement(val visibility: BlazeListRowSeparatorVisibility) :
    androidx.compose.ui.node.ModifierNodeElement<ListStyleNode>() {
    override fun create() = ListStyleNode()
    override fun update(node: ListStyleNode) = Unit
}

private data class RowSeparatorTintElement(val color: Color) :
    androidx.compose.ui.node.ModifierNodeElement<ListStyleNode>() {
    override fun create() = ListStyleNode()
    override fun update(node: ListStyleNode) = Unit
}

private data class RowInsetsElement(val insets: BlazeEdgeInsets) :
    androidx.compose.ui.node.ModifierNodeElement<ListStyleNode>() {
    override fun create() = ListStyleNode()
    override fun update(node: ListStyleNode) = Unit
}

internal class RowSeparatorSettings(val visibility: BlazeListRowSeparatorVisibility, val tint: Color?, val insets: BlazeEdgeInsets)

/**
 * SwiftUI `.badge(_)` on a row: at the row's trailing edge, as plain secondary text. A count of 0 (or an empty text)
 * shows nothing, as at the iPhone.
 *
 * ```
 * item(modifier = Modifier.badge(3)) { BlazeText("Messages") }
 * ```
 */
fun Modifier.badge(value: Int): Modifier =
    this then BadgeElement(if (value > 0) java.text.NumberFormat.getIntegerInstance().format(value) else null)

/** SwiftUI `.badge(_)` with text; an empty text shows nothing. */
fun Modifier.badge(text: String): Modifier = this then BadgeElement(text.ifEmpty { null })

private data class BadgeElement(val text: String?) :
    androidx.compose.ui.node.ModifierNodeElement<ListStyleNode>() {
    override fun create() = ListStyleNode()
    override fun update(node: ListStyleNode) = Unit
}

internal fun badgeTextOf(spec: GlassListRowSpec): String? =
    spec.modifier.foldIn(null as BadgeElement?) { acc, e -> (e as? BadgeElement) ?: acc }?.text

/**
 * SwiftUI's badge capsule on its own — the form the badge takes on a tab: white text on `systemRed`, fully rounded. In
 * a list row the badge is plain secondary text instead (see [Modifier.badge]).
 */
@Composable
fun BlazeBadge(text: String, modifier: Modifier = Modifier) {
    val dark = isBlazeDark()
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(GlassListColors.red(dark))
            .widthIn(min = BadgeMath.MIN_WIDTH.dp)
            .padding(horizontal = BadgeMath.PADDING_H.dp, vertical = BadgeMath.PADDING_V.dp),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalBlazeContentColor provides Color.White) {
            BlazeText(text, style = BlazeTextStyle.Caption2)
        }
    }
}

internal object BadgeMath {
    const val MIN_WIDTH = 18f
    const val PADDING_H = 6f
    const val PADDING_V = 2.5f
    const val GAP = 8f
}

internal fun rowSeparatorSettingsOf(spec: GlassListRowSpec): RowSeparatorSettings {
    var visibility = BlazeListRowSeparatorVisibility.Automatic
    var tint: Color? = null
    var insets = BlazeEdgeInsets()
    spec.modifier.foldIn(Unit) { _, e ->
        when (e) {
            is RowSeparatorElement -> visibility = e.visibility
            is RowSeparatorTintElement -> tint = e.color
            is RowInsetsElement -> insets = e.insets
        }
    }
    return RowSeparatorSettings(visibility, tint, insets)
}

private data class RowBackgroundElement(val color: Color) : androidx.compose.ui.node.ModifierNodeElement<ListStyleNode>() {
    override fun create() = ListStyleNode()
    override fun update(node: ListStyleNode) = Unit
}

/** SwiftUI's `EditMode`: whether a list shows its selection circles. */
enum class BlazeEditMode {
    Inactive, Active;

    /** SwiftUI `editMode.isEditing`. */
    val isEditing: Boolean get() = this == Active
}

/**
 * The edit mode of the [BlazeList] it sits on, like SwiftUI's `.environment(\.editMode, $editMode)`: with
 * [BlazeEditMode.Active] a list with a `selection` shows a circle before keyed rows and a tap selects instead of opening;
 * a list without a selection shows a red minus circle before rows with an `onDelete` and a drag handle behind rows
 * with an `onMove` (see [BlazeSectionScope.item]). Changing it animates, as with `withAnimation { editMode = … }`.
 */
fun Modifier.editMode(mode: BlazeEditMode): Modifier = this then EditModeElement(mode)

private data class EditModeElement(val mode: BlazeEditMode) : androidx.compose.ui.node.ModifierNodeElement<ListStyleNode>() {
    override fun create() = ListStyleNode()
    override fun update(node: ListStyleNode) = Unit
}

private fun editModeOf(modifier: Modifier): BlazeEditMode =
    modifier.foldIn(BlazeEditMode.Inactive) { acc, e -> (e as? EditModeElement)?.mode ?: acc }

/**
 * The edit mode to share between a list and its `EditButton`, like SwiftUI's `@State var editMode` handed to the view
 * tree with `.environment(\.editMode, $editMode)`: create it with [rememberBlazeEditMode] once, put it on the page with
 * [Modifier.editMode] (the state overload), and every `EditButton` in the page's toolbar and every list below it reads
 * and changes the same value — no arguments at the button, as in SwiftUI.
 */
@androidx.compose.runtime.Stable
class BlazeEditModeState(initial: BlazeEditMode = BlazeEditMode.Inactive) {
    /** SwiftUI `$editMode.wrappedValue`: set it, and the lists and buttons of the page follow. */
    var mode by mutableStateOf(initial)

    /** SwiftUI `editMode.isEditing`. */
    val isEditing: Boolean get() = mode.isEditing

    /** What `EditButton` does on a tap: active when inactive, inactive when active. */
    fun toggle() {
        mode = if (isEditing) BlazeEditMode.Inactive else BlazeEditMode.Active
    }
}

/** SwiftUI `@State private var editMode = EditMode.inactive`: the shared edit mode of a page. */
@Composable
fun rememberBlazeEditMode(initial: BlazeEditMode = BlazeEditMode.Inactive): BlazeEditModeState =
    remember { BlazeEditModeState(initial) }

/**
 * The edit mode of the page around the caller, like SwiftUI's `@Environment(\.editMode)`: read it with `val editMode =
 * LocalBlazeEditMode.current` inside a page of a [BlazeNavigationStack] whose content carries [Modifier.editMode] (the
 * state overload); null outside such a page. The toolbar's `EditButton` reads the same place, so a button you write
 * yourself (`Button(if (editMode.isEditing) "Done" else "Edit") { editMode.toggle }`) and the list stay in step
 * without passing the value around (the local is nullable, so own code has nothing to toggle outside a page that
 * carries one).
 */
val LocalBlazeEditMode = androidx.compose.runtime.compositionLocalOf<BlazeEditModeState?> { null }

/**
 * The shared edit mode of the page this sits on, like SwiftUI's `.environment(\.editMode, $editMode)`: the page's
 * toolbar `EditButton` toggles it with no arguments, the page's lists read it (here or through [LocalBlazeEditMode]),
 * and the page's own code reads the same [state]. Put it on the page's outermost view, as `.environment` goes on the
 * navigation stack's content in SwiftUI (a list further down the page then needs no edit-mode argument of its own;
 * outside a navigation stack only the list's value overload, [editMode] with an [BlazeEditMode], steers a list):
 *
 * ```
 * val editMode = rememberBlazeEditMode()
 * BlazeNavigationStack {
 *     Box(Modifier.navigationTitle("Notes").editMode(editMode)
 *         .toolbar { ToolbarItem(BlazeToolbarItemPlacement.TopBarLeading) { EditButton() } }) {
 *         BlazeList { /* rows with onDelete/onMove show the minus circles and drag handles while editing */ }
 *     }
 * }
 * ```
 */
fun Modifier.editMode(state: BlazeEditModeState): Modifier = this then EditModeStateElement(state)

private data class EditModeStateElement(val state: BlazeEditModeState) :
    ModifierNodeElement<EditModeStateNode>() {
    override fun create() = EditModeStateNode(state)
    override fun update(node: EditModeStateNode) = node.update(state)
    override fun InspectorInfo.inspectableProperties() {
        name = "editMode"
        properties["state"] = state
    }
}

private class EditModeStateNode(private var state: BlazeEditModeState) :
    Modifier.Node(), CompositionLocalConsumerModifierNode, ObserverModifierNode {
    private var item: GlassNavigationItem? = null

    private fun bind() {
        val next = currentValueOf(LocalGlassNavigationItem)
        if (next !== item) {
            item?.clear(this, NavigationItemField.EditMode)
            item = next
        }
        item?.set(this, NavigationItemField.EditMode, state, null)
    }

    override fun onAttach() = observeReads { bind() }
    override fun onObservedReadsChanged() = observeReads { bind() }

    fun update(state: BlazeEditModeState) {
        this.state = state
        item?.set(this, NavigationItemField.EditMode, state, null)
    }

    override fun onDetach() {
        item?.clear(this, NavigationItemField.EditMode)
        item = null
    }
}

private fun editModeStateOf(modifier: Modifier): BlazeEditModeState? =
    modifier.foldIn(null as BlazeEditModeState?) { acc, e -> (e as? EditModeStateElement)?.state ?: acc }

@Composable
private fun editModeInComposition(modifier: Modifier): BlazeEditMode {
    val state = editModeStateOf(modifier) ?: LocalBlazeEditMode.current
    return state?.mode ?: editModeOf(modifier)
}

internal object RefreshControlMath {
    const val HEIGHT_PT = 60f
    const val HIDE_HEIGHT_PT = 5f
    const val SNAP_FRACTION = 0.5f
    const val MAX_EXTRA_PT = 100f
    const val MAX_FACTOR = 1.125f
    const val SCALE_FLOOR_PT = 372f
    const val SCALE_FULL_PT = 568f
    const val VELOCITY_FACTOR = 48.333333f
    const val MIN_STIFFNESS = 5f
    const val MAX_STIFFNESS = 150f

    fun snappingHeight(viewportHeightPt: Float): Float {
        if (viewportHeightPt <= 0f) return HEIGHT_PT
        val raw = (viewportHeightPt * SNAP_FRACTION).roundToInt().toFloat()
        val scaling = maxOf(viewportHeightPt, SCALE_FLOOR_PT) / SCALE_FULL_PT
        val maximum = MAX_EXTRA_PT * MAX_FACTOR * scaling
        return min(raw, maximum)
    }

    fun triggerShownPt(viewportHeightPt: Float): Float =
        if (viewportHeightPt > 0f) snappingHeight(viewportHeightPt) else Float.POSITIVE_INFINITY

    fun spinnerCenterPt(barBottomPt: Float): Float = barBottomPt + HEIGHT_PT / 2f

    fun stiffnessForVelocity(velocityPtPerMs: Float): Float =
        (abs(velocityPtPerMs) * VELOCITY_FACTOR).coerceIn(MIN_STIFFNESS, MAX_STIFFNESS)
}

internal class RefreshDrag(private val running: () -> Boolean) {
    private var tracking: DragInteraction.Start? = null
    private var armed = false

    private var eligible = false

    fun pointerDown() {
        eligible = !running()
        armed = false
    }

    fun start(event: DragInteraction.Start) {
        tracking = event
    }

    fun observe(shownPt: Float, viewportPt: Float) {
        if (eligible && scrollRefreshShouldTrigger(shownPt, RefreshControlMath.triggerShownPt(viewportPt), running())) {
            armed = true
        }
    }

    fun finish(start: DragInteraction.Start, cancelled: Boolean): Boolean {
        if (start !== tracking) return false
        tracking = null
        eligible = false
        return armed && !cancelled
    }
}

@Composable
internal fun refreshOnRelease(
    action: (suspend () -> Unit)?,
    hold: Animatable<Float, AnimationVector1D>,
    source: androidx.compose.foundation.interaction.InteractionSource,
    overscroll: BlazeOverscrollEffect?,
    scrolledAway: () -> Boolean,
    compensate: suspend (Float) -> Unit,
): Boolean {
    var running by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val drag = remember(source, overscroll, action != null) { RefreshDrag { running } }
    androidx.compose.runtime.DisposableEffect(drag) {
        if (action != null) overscroll?.refreshDrag = drag
        onDispose {
            if (overscroll?.refreshDrag === drag) overscroll.refreshDrag = null
        }
    }
    val onRelease = rememberUpdatedState {
        if (action != null && !running) {
            running = true
            scope.launch {
                try {
                    runRefreshControl(hold, action, scrolledAway, compensate)
                } finally {
                    running = false
                }
            }
        }
        Unit
    }
    LaunchedEffect(drag) {
        if (action != null) source.interactions.collect { event ->
            when (event) {
                is DragInteraction.Start -> drag.start(event)
                is DragInteraction.Cancel -> drag.finish(event.start, cancelled = true)
                is DragInteraction.Stop -> {
                    if (drag.finish(event.start, cancelled = false)) onRelease.value()
                }
            }
        }
    }
    return running
}

internal suspend fun runRefreshControl(
    hold: Animatable<Float, AnimationVector1D>,
    action: suspend () -> Unit,
    scrolledAway: () -> Boolean,
    compensate: suspend (removedPt: Float) -> Unit,
    animateHold: suspend (targetPt: Float, spec: AnimationSpec<Float>, onValue: () -> Unit) -> Unit =
        { targetPt, spec, onValue -> hold.animateTo(targetPt, spec) { onValue() } },
) {
    val snap = spring<Float>(dampingRatio = 1f, stiffness = RefreshControlMath.MAX_STIFFNESS)
    var failure: Throwable? = null
    try {
        animateHold(RefreshControlMath.HEIGHT_PT, snap) {}
        action()
    } catch (e: CancellationException) {
        failure = e
    } catch (e: Throwable) {
        failure = e
    } finally {
        withContext(NonCancellable) {
            kotlinx.coroutines.coroutineScope {
                val deltas = kotlinx.coroutines.channels.Channel<Float>(kotlinx.coroutines.channels.Channel.UNLIMITED)
                val compensation = launch {
                    for (d in deltas) if (d != 0f) compensate(d)
                }
                var prevHold = hold.value
                animateHold(0f, snap) {
                    val removedPt = prevHold - hold.value
                    prevHold = hold.value
                    if (removedPt != 0f && scrolledAway()) deltas.trySend(removedPt)
                }
                deltas.close()
                compensation.join()
            }
        }
    }
    failure?.let { throw it }
}

/**
 * SwiftUI `.refreshable { … }` on a [BlazeList], [BlazeForm] or [BlazeScrollView]: pulling down past the top shows the
 * iOS refresh spinner; letting go after reaching the trigger height runs the suspend [action] while the list stays
 * snapped in by the control's height, and the list springs back when the action ends.
 *
 * Pulling less than the trigger height just bounces back, as on the iPhone. With a short list the pull
 * rubber-bands like any overscroll (UIKit's `alwaysBounce`); the trigger is the same shown distance.
 * Works on a [BlazeList], [BlazeForm] or [BlazeScrollView]; a bare [blazeVerticalScroll] column
 * without a BlazeScrollView does not pick it up.
 */
fun Modifier.refreshable(action: suspend () -> Unit): Modifier = this then RefreshableElement(action)

internal data class RefreshableElement(val action: suspend () -> Unit) :
    androidx.compose.ui.node.ModifierNodeElement<ListStyleNode>() {
    override fun create() = ListStyleNode()
    override fun update(node: ListStyleNode) = Unit
}

internal fun refreshableActionOf(modifier: Modifier): (suspend () -> Unit)? =
    modifier.foldIn(null as (suspend () -> Unit)?) { acc, e -> (e as? RefreshableElement)?.action ?: acc }

/**
 * The two-way binding of SwiftUI `.scrollPosition(id:anchor)`: as the list scrolls, [id] follows the row at the anchor,
 * and writing [id] scrolls there.
 *
 * ```
 * val pos = rememberBlazeScrollPositionState<Int>()
 * BlazeList(Modifier.scrollPosition(pos, BlazeUnitPoint.top)) {
 *     rows.forEach { row -> item(key = row) { BlazeText("Row $row") } }
 * }
 * withBlazeAnimation { pos.id = 42 }   // glides there
 * pos.id                          // the row at the anchor while scrolling
 * ```
 *
 * No `scrollTargetLayout` is needed in Blaze: the lazy list is its own target layout.
 *
 * The [anchor] works both ways: it chooses which row's identity updates [id] while scrolling, and the alignment a
 * written [id] scrolls to; without one the top-most row is read and written rows are scrolled to with the minimal
 * movement that shows them. The read starts with the first scroll: a binding that starts at `null` stays `null` at
 * rest. Only rows with an explicit `key` (or a `NavigationLink(value)`) can appear in [id] — a keyless row has no
 * identity to report, so the binding keeps its last value there instead of leaking an internal key The lazy stacks and
 * grids take it the same way ([BlazeLazyVStack], [BlazeLazyHStack], [BlazeLazyVGrid], [BlazeLazyHGrid]): horizontally
 * with the anchor's `x`, in a grid with the first keyed cell of the row (or column). The object form
 * `.scrollPosition($position, anchor)` is not part of this form either — its own later step.
 */
@Stable
class BlazeScrollPositionState<ID>(initial: ID? = null) {
    private var current by mutableStateOf(initial)

    /** The row at the anchor while scrolling; writing it scrolls there. See the class KDoc of
     *  [Modifier.scrollPosition] for the anchor, animation and key rules. */
    var id: ID?
        get() = current
        set(value) {
            val waiting = pendingRequest
            if (current == value && (waiting == null || waiting.id == value)) return
            pendingRequest = ScrollPositionRequest(value, GlassTransaction.pending?.animation)
            current = value
            externalSeq++
        }

    internal var externalSeq by mutableStateOf(0L)
        private set

    private var pendingRequest: ScrollPositionRequest<ID>? = null

    internal fun writeFromScroll(value: ID?) {
        if (current != value) current = value
    }

    internal fun takePendingRequest(): ScrollPositionRequest<ID>? = pendingRequest.also { pendingRequest = null }
}

internal data class ScrollPositionRequest<ID>(val id: ID?, val animation: BlazeAnimation?)

@Composable
fun <ID> rememberBlazeScrollPositionState(initial: ID? = null): BlazeScrollPositionState<ID> =
    remember { BlazeScrollPositionState(initial) }

/**
 * SwiftUI `.scrollPosition(id:anchor)` on a [BlazeList], [BlazeForm], lazy stack or grid; see
 * [BlazeScrollPositionState].
 */
fun <ID> Modifier.scrollPosition(state: BlazeScrollPositionState<ID>, anchor: BlazeUnitPoint? = null): Modifier =
    this then ScrollPositionElement(state, anchor)

private class ScrollPositionNode : Modifier.Node()

private data class ScrollPositionElement(val state: BlazeScrollPositionState<*>, val anchor: BlazeUnitPoint?) :
    ModifierNodeElement<ScrollPositionNode>() {
    override fun create() = ScrollPositionNode()
    override fun update(node: ScrollPositionNode) = Unit
}

internal data class ScrollPositionBinding(val state: BlazeScrollPositionState<*>, val anchor: BlazeUnitPoint?)

internal fun scrollPositionOf(modifier: Modifier): ScrollPositionBinding? =
    modifier.foldIn(null as ScrollPositionBinding?) { acc, e ->
        (e as? ScrollPositionElement)?.let { ScrollPositionBinding(it.state, it.anchor) } ?: acc
    }

internal data class ScrollPositionSlot(val key: Any?, val isRow: Boolean)

internal data class ScrollPositionSectionInput(
    val hasHeader: Boolean,
    val hasFooter: Boolean,
    val rowKeys: List<Any?>,
    val ghostAt: Int = -1,
    val ghostKey: Any? = null,
)

internal object ScrollPositionMath {
    fun slots(sections: List<ScrollPositionSectionInput>, plain: Boolean): List<ScrollPositionSlot> {
        val out = mutableListOf(ScrollPositionSlot(null, isRow = false))
        sections.forEachIndexed { s, section ->
            if (s > 0 && !plain) out += ScrollPositionSlot(null, isRow = false)
            if (section.hasHeader) out += ScrollPositionSlot(null, isRow = false)
            section.rowKeys.forEachIndexed { r, key ->
                if (r == section.ghostAt) out += ScrollPositionSlot(section.ghostKey, isRow = true)
                out += ScrollPositionSlot(key, isRow = true)
            }
            if (section.ghostAt >= section.rowKeys.size && section.ghostAt >= 0) {
                out += ScrollPositionSlot(section.ghostKey, isRow = true)
            }
            if (section.hasFooter) out += ScrollPositionSlot(null, isRow = false)
        }
        return out
    }

    fun indexOf(slots: List<ScrollPositionSlot>, id: Any): Int? =
        slots.indexOfFirst { it.isRow && it.key == id }.takeIf { it >= 0 }

    fun rowAt(slots: List<ScrollPositionSlot>, indices: List<Int>, tops: List<Float>, sizes: List<Float>,
        anchorY: Float?, visibleHeight: Float): Int {
        if (indices.isEmpty() || visibleHeight <= 0f) return -1
        val line = (anchorY ?: 0f).coerceIn(0f, 1f) * visibleHeight
        var containing = -1
        for (i in indices.indices) {
            if (line >= tops[i] - 1f && line < tops[i] + sizes[i]) containing = i
        }
        if (containing >= 0) {
            val slot = slots.getOrNull(indices[containing])
            if (slot?.key != null) return indices[containing]
            if (slot?.isRow == true) return -1
        }
        for (i in indices.indices) {
            if (tops[i] > line && slots.getOrNull(indices[i])?.key != null) return indices[i]
        }
        if (containing < 0) {
            for (i in indices.indices.reversed()) {
                if (slots.getOrNull(indices[i])?.key != null) return indices[i]
            }
        }
        return -1
    }
}

@Composable
internal fun androidx.compose.foundation.layout.BoxScope.RefreshIndicator(
    shownPt: Float, viewportPt: Float, holdPt: Float, refreshing: Boolean, dark: Boolean,
) {
    if (!scrollRefreshVisible(shownPt, holdPt)) return
    val bars = LocalScrollIndicatorBars.current
    val top = if (LocalGlassScrollObserver.current != null) bars?.top?.invoke() ?: 0f else 0f
    val centerYPx = RefreshControlMath.spinnerCenterPt(top) * LocalDensity.current.density
    val fraction = scrollRefreshFraction(shownPt, viewportPt, refreshing || holdPt > 0f)
    var frame by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        var start = -1L
        while (true) androidx.compose.runtime.withFrameNanos { now ->
            if (start < 0) start = now
            frame = (kotlin.math.floor((now - start) / 50_000_000.0).toLong() % 16).toInt()
        }
    }
    val color = if (dark) Color.White else Color.Black
    Canvas(
        Modifier.align(Alignment.TopCenter)
            .offset { IntOffset(0, (centerYPx - (15f * density)).roundToInt()) }
            .graphicsLayer { alpha = fraction.coerceIn(0f, 1f) }
            .size(30.dp),
    ) { drawRefreshSpokes(color, frame / 2f) }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawRefreshSpokes(color: Color, head: Float) {
    val pt = density
    val c = Offset(size.width / 2f, size.height / 2f)
    val width = 3.5f * pt
    val inner = 4.5f * pt + width / 2f
    val outer = 14.5f * pt - width / 2f
    for (k in 0 until 8) {
        val behind = ((head - k) % 8f + 8f) % 8f
        val alpha = maxOf(0.2f, 0.6f - 0.11f * behind)
        val a = k * Math.PI.toFloat() / 4f
        val dir = Offset(cos(a), sin(a))
        drawLine(color.copy(alpha = color.alpha * alpha), c + dir * inner, c + dir * outer, width, StrokeCap.Round)
    }
}

internal data class ListEditing(val progress: (() -> Float)?, val active: Boolean, val hasSelection: Boolean,
    private val containsSelection: (Any) -> Boolean, private val toggleSelection: (Any) -> Unit) {
    fun isSelected(key: Any?): Boolean = hasSelection && key != null && containsSelection(key)

    fun toggle(key: Any?) {
        if (hasSelection && key != null) toggleSelection(key)
    }

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun <T> selection(active: Boolean, current: () -> Set<T>, change: (Set<T>) -> Unit): ListEditing =
            ListEditing(null, active, hasSelection = true,
                { key -> (key as? T)?.let { it in current() } == true },
                { key ->
                    (key as? T)?.let { value ->
                        val selected = current()
                        change(if (value in selected) selected - value else selected + value)
                    }
                })
    }
}

internal val LocalListEditing = staticCompositionLocalOf<ListEditing?> { null }

/**
 * SwiftUI `List(selection: $selection) { … }`: in [BlazeEditMode.Active] ([editMode]) a keyed row shows the iOS
 * selection circle and a tap adds its key to [selection] or takes it out. Use keys of the selection's type; by default
 * a [BlazeSectionScope.NavigationLink] with a value uses that value as its key. A row without a key has no selection
 * value. Outside edit mode the rows open and swipe as usual.
 *
 * ```
 * var editMode by remember { mutableStateOf(BlazeEditMode.Inactive) }
 * var selection by remember { mutableStateOf(setOf<Int>()) }
 * BlazeList(Modifier.editMode(editMode), selection = selection, onSelectionChange = { selection = it }) {
 *     chats.forEach { chat -> NavigationLink(value = chat.id) { BlazeText(chat.name) } }
 * }
 * ```
 */
@Composable
fun <T> BlazeList(modifier: Modifier = Modifier, selection: Set<T>, onSelectionChange: (Set<T>) -> Unit,
    contentPadding: PaddingValues? = null, content: BlazeListScope.() -> Unit) {
    val active = editModeInComposition(modifier).isEditing
    val current = rememberUpdatedState(selection)
    val change = rememberUpdatedState(onSelectionChange)
    val editing = ListEditing.selection(active, { current.value }) { change.value(it) }
    CompositionLocalProvider(LocalListEditing provides editing) { BlazeList(modifier, contentPadding, content) }
}

/** Keeps the list's builder functions out of a row's content, as Compose's own list scopes do. */
@DslMarker
annotation class BlazeListDsl

/** Receiver of a list row's content: inside it, the list's builder functions are out of reach, as in Compose's lists. */
@BlazeListDsl
object BlazeListRowScope

/** One button of a row's swipe actions, as SwiftUI's `Button(title, systemImage:, role) { }.tint(color)`. */
class BlazeSwipeAction internal constructor(
    val title: String,
    val symbol: BlazeSymbol?,
    val role: BlazeActionRole,
    val tint: Color?,
    val onClick: () -> Unit,
)

/**
 * The buttons of [BlazeSectionScope.item]'s `swipeActions`, written as in SwiftUI's `.swipeActions { }`.
 *
 * The system colors are pre-resolved properties here (light/dark as the list was built): the swipe block is a plain
 * lambda, where SwiftUI's `@Composable` `Color.orange` cannot be read — `tint = orange` reads the scope's value
 * instead, one line, no hoist.
 */
@BlazeListDsl
class BlazeSwipeActionsScope internal constructor(dark: Boolean) {
    internal val actions = mutableListOf<BlazeSwipeAction>()

    /** SwiftUI `Color.red` for this list's appearance (see the class note). */
    val red: Color = if (dark) SystemColors.red.second else SystemColors.red.first
    /** SwiftUI `Color.orange` for this list's appearance. */
    val orange: Color = if (dark) SystemColors.orange.second else SystemColors.orange.first
    /** SwiftUI `Color.yellow` for this list's appearance. */
    val yellow: Color = if (dark) SystemColors.yellow.second else SystemColors.yellow.first
    /** SwiftUI `Color.green` for this list's appearance. */
    val green: Color = if (dark) SystemColors.green.second else SystemColors.green.first
    /** SwiftUI `Color.mint` for this list's appearance. */
    val mint: Color = if (dark) SystemColors.mint.second else SystemColors.mint.first
    /** SwiftUI `Color.teal` for this list's appearance. */
    val teal: Color = if (dark) SystemColors.teal.second else SystemColors.teal.first
    /** SwiftUI `Color.cyan` for this list's appearance. */
    val cyan: Color = if (dark) SystemColors.cyan.second else SystemColors.cyan.first
    /** SwiftUI `Color.blue` for this list's appearance. */
    val blue: Color = if (dark) SystemColors.blue.second else SystemColors.blue.first
    /** SwiftUI `Color.indigo` for this list's appearance. */
    val indigo: Color = if (dark) SystemColors.indigo.second else SystemColors.indigo.first
    /** SwiftUI `Color.purple` for this list's appearance. */
    val purple: Color = if (dark) SystemColors.purple.second else SystemColors.purple.first
    /** SwiftUI `Color.pink` for this list's appearance. */
    val pink: Color = if (dark) SystemColors.pink.second else SystemColors.pink.first
    /** SwiftUI `Color.brown` for this list's appearance. */
    val brown: Color = if (dark) SystemColors.brown.second else SystemColors.brown.first
    /** SwiftUI `Color.gray` for this list's appearance. */
    val gray: Color = if (dark) SystemColors.gray.second else SystemColors.gray.first
    /** SwiftUI `Color.primary` for this list's appearance. */
    val primary: Color = if (dark) Color.White else Color.Black

    /** SwiftUI `Button(title, systemImage:, role) { action }.tint(tint)`; destructive buttons are system red. */
    @Suppress("FunctionName")
    fun Button(title: String, symbol: BlazeSymbol? = null, role: BlazeActionRole = BlazeActionRole.Default,
        tint: Color? = null, onClick: () -> Unit) {
        actions += BlazeSwipeAction(title, symbol, role, tint, onClick)
    }
}

internal enum class DisclosureRowFade { None, In, Out }

internal class GlassListRowSpec(
    val key: Any?,
    val modifier: Modifier,
    val onClick: (() -> Unit)?,
    val link: Boolean,
    val trailing: List<BlazeSwipeAction>,
    val leading: List<BlazeSwipeAction>,
    val allowsFullSwipe: Boolean,
    val content: @Composable BlazeListRowScope.() -> Unit,
    val linkValue: Any? = null,
    val hasLinkValue: Boolean = false,
    val onDelete: (() -> Unit)? = null,
    val onMove: ((Int) -> Unit)? = null,
    val disclosureFade: DisclosureRowFade = DisclosureRowFade.None,
    val disclosureGroupKey: String? = null,
    val selectionKey: Any? = key,
) {
    fun copyWith(modifier: Modifier = this.modifier, key: Any? = this.key) = GlassListRowSpec(
        key, modifier, onClick, link, trailing, leading, allowsFullSwipe, content, linkValue, hasLinkValue,
        onDelete, onMove, disclosureFade, disclosureGroupKey, selectionKey)

    fun withEditing(trailing: List<BlazeSwipeAction>, onDelete: (() -> Unit)?, onMove: ((Int) -> Unit)?, key: Any? = this.key) =
        GlassListRowSpec(key, modifier, onClick, link, trailing, leading, allowsFullSwipe, content, linkValue, hasLinkValue,
            onDelete, onMove, disclosureFade, disclosureGroupKey, if (selectionKey == null) key else selectionKey)

    fun withDisclosureFade(fade: DisclosureRowFade, groupKey: String) = GlassListRowSpec(
        key, modifier, onClick, link, trailing, leading, allowsFullSwipe, content, linkValue, hasLinkValue,
        onDelete, onMove, fade, groupKey, selectionKey)
}

internal class GlassListSectionSpec(val header: String?, val footer: String?, val implicit: Boolean) {
    val rows = mutableListOf<GlassListRowSpec>()
}

/**
 * Rows of a [BlazeList] section. Each `item` or `NavigationLink` is one row, as each view in a SwiftUI `List` (Compose's
 * lists name it `item`); repeat them with Kotlin's `forEach`, or with [ForEach] where the list deletes and moves rows
 * as SwiftUI's `ForEach { … }.onDelete/.onMove` does.
 */
@BlazeListDsl
open class BlazeSectionScope internal constructor(
    internal val disclosureStates: MutableMap<Any, MutableState<Boolean>>? = null,
    internal val disclosureCounts: MutableMap<String, Int> = mutableMapOf(),
    internal val disclosureClosingRows: MutableMap<String, List<GlassListRowSpec>>? = null,
    internal val disclosureWasExpanded: MutableMap<String, Boolean> = mutableMapOf(),
    internal val disclosureGroupCounts: MutableMap<String, Int> = mutableMapOf(),
    internal val placementMotionTick: androidx.compose.runtime.MutableIntState? = null,
    internal val placementMotion: MutableState<Boolean>? = null,
    internal val disclosureSeenRows: MutableMap<String, MutableSet<String>>? = null,
    internal val swipeDark: Boolean = false,
    internal val deleteTitle: String,
) {
    internal fun pulsePlacementMotion() {
        placementMotion?.value = true
        placementMotionTick?.let { it.intValue++ }
    }
    internal open fun add(row: GlassListRowSpec) { rows += row }
    internal open fun nextRowIndex(): Int = rows.size
    internal val rows = mutableListOf<GlassListRowSpec>()

    /**
     * A row with [content], laid out as a SwiftUI list row (16 pt in from the card's edges, 15 pt above and below, at
     * least 52 pt high). [onClick] makes the whole row a button. [swipeActions] (trailing edge) and
     * [leadingSwipeActions] are SwiftUI's `.swipeActions(edge)`; with [allowsFullSwipe] a swipe across the row runs the
     * first button. [key] identifies the row across changes, like `ForEach`'s id. [onMove] is SwiftUI's `ForEach { …
     * }.onMove` per row: in edit mode the row shows the iOS drag handle, and dragging it calls [onMove] with the new
     * index within the section once on drop. Cancelling leaves the data alone. The app moves its own data as
     * `move(fromOffsets:toOffset)` would in SwiftUI. Provide a stable [key] to preserve row state after dropping. For a
     * whole list of data, [ForEach] hands over SwiftUI's offsets instead, so the rows need no callback of their own.
     */
    fun item(
        key: Any? = null,
        modifier: Modifier = Modifier,
        onClick: (() -> Unit)? = null,
        swipeActions: (BlazeSwipeActionsScope.() -> Unit)? = null,
        leadingSwipeActions: (BlazeSwipeActionsScope.() -> Unit)? = null,
        allowsFullSwipe: Boolean = true,
        onDelete: (() -> Unit)? = null,
        onMove: ((Int) -> Unit)? = null,
        content: @Composable BlazeListRowScope.() -> Unit,
    ) = add(GlassListRowSpec(key, modifier, onClick, link = false, swipeOf(swipeActions) + deleteOf(onDelete), swipeOf(leadingSwipeActions),
        allowsFullSwipe, content, onDelete = onDelete, onMove = onMove))

    /**
     * SwiftUI `NavigationLink(value) { content }` in a list: a row with the disclosure chevron that pushes [value] onto
     * the enclosing multi-page [BlazeNavigationStack], whose `destination` shows the page for it. [key] identifies the
     * row across changes and defaults to [value], as `ForEach` identifies the row by its data.
     */
    @Suppress("FunctionName")
    fun NavigationLink(
        value: Any?,
        key: Any? = value,
        modifier: Modifier = Modifier,
        swipeActions: (BlazeSwipeActionsScope.() -> Unit)? = null,
        leadingSwipeActions: (BlazeSwipeActionsScope.() -> Unit)? = null,
        allowsFullSwipe: Boolean = true,
        onDelete: (() -> Unit)? = null,
        onMove: ((Int) -> Unit)? = null,
        content: @Composable BlazeListRowScope.() -> Unit,
    ) = add(GlassListRowSpec(key, modifier, onClick = null, link = true, swipeOf(swipeActions) + deleteOf(onDelete), swipeOf(leadingSwipeActions),
        allowsFullSwipe, content, linkValue = value, hasLinkValue = true, onDelete = onDelete, onMove = onMove))

    /**
     * A row with the disclosure chevron like SwiftUI's `NavigationLink` whose [onClick] goes to the destination itself
     * (for example `path.append(id)` on a [rememberBlazeNavigationPath]), for a destination outside a navigation stack.
     */
    @Suppress("FunctionName")
    fun NavigationLink(
        onClick: () -> Unit,
        key: Any? = null,
        modifier: Modifier = Modifier,
        swipeActions: (BlazeSwipeActionsScope.() -> Unit)? = null,
        leadingSwipeActions: (BlazeSwipeActionsScope.() -> Unit)? = null,
        allowsFullSwipe: Boolean = true,
        onDelete: (() -> Unit)? = null,
        onMove: ((Int) -> Unit)? = null,
        content: @Composable BlazeListRowScope.() -> Unit,
    ) = add(GlassListRowSpec(key, modifier, onClick, link = true, swipeOf(swipeActions) + deleteOf(onDelete), swipeOf(leadingSwipeActions),
        allowsFullSwipe, content, onDelete = onDelete, onMove = onMove))

    /**
     * SwiftUI `Button(title, role) { action }` in a `List` or `Form`: a row whose title stands in the accent colour
     * (`Modifier.tint`, else systemBlue), in systemRed for [BlazeActionRole.Destructive]; a tap runs [action].
     */
    @Suppress("FunctionName")
    fun Button(title: String, role: BlazeActionRole? = null, key: Any? = null, action: () -> Unit) =
        item(key = key, onClick = action) { FormButtonLabel(title, role) }

    /**
     * SwiftUI `Button(title, role) { action }.disabled(!enabled)` in a `List` or `Form`: the row keeps its title, its
     * size and its [key]. While not [enabled] it has no action and no press highlight and is read out as a disabled
     * button.
     */
    @Suppress("FunctionName")
    fun Button(title: String, enabled: Boolean, role: BlazeActionRole? = null, key: Any? = null, action: () -> Unit) {
        if (enabled) {
            Button(title, role, key, action)
        } else {
            item(key = key, modifier = Modifier.semantics(mergeDescendants = true) {
                this.role = Role.Button
                disabled()
            }) { FormButtonLabel(title, role, enabled = false) }
        }
    }

    /**
     * SwiftUI `ForEach(data) { … }.onDelete { offsets in … }.onMove { offsets, newOffset in … }` in a list: [content]
     * adds the rows for each element of [data], and the list's editing hands the app SwiftUI's offsets of [data]
     * instead of a callback per row. [onDelete] gets the offsets of the rows to delete; [onMove] gets the offsets of
     * the moved rows and the offset in [data] before which they go, as `move(fromOffsets:toOffset)` reads them, once on
     * drop, and only within this `ForEach`. `removeAt(offsets)` and `move(fromOffsets, toOffset)` on a `MutableList`
     * apply them as Swift's `remove` and `move(fromOffsets:toOffset)` do. [id] identifies a row across changes like
     * `ForEach(_:id)` where the row itself names no key (a `NavigationLink(value)` row uses its value).
     *
     * ```
     * ForEach(notes, onDelete = { notes.removeAt(it) }, onMove = { from, to -> notes.move(from, to) }) { note ->
     *     NavigationLink(value = note.id) { BlazeText(note.title) }
     * }
     * ```
     *
     * A row's own `onDelete`/`onMove` stays in charge of that row. Each element should add one row, as in SwiftUI;
     * with several, the offsets still name elements of [data].
     */
    @Suppress("FunctionName")
    fun <T> ForEach(
        data: List<T>,
        id: ((T) -> Any?)? = null,
        onDelete: ((Set<Int>) -> Unit)? = null,
        onMove: ((Set<Int>, Int) -> Unit)? = null,
        content: BlazeSectionScope.(T) -> Unit,
    ) {
        val start = nextRowIndex()
        val sub = BlazeSectionScope(disclosureStates, disclosureCounts, disclosureClosingRows,
            disclosureWasExpanded, disclosureGroupCounts, placementMotionTick, placementMotion, disclosureSeenRows, swipeDark, deleteTitle)
        val elementOfRow = mutableListOf<Int>()
        data.forEachIndexed { index, element ->
            val before = sub.rows.size
            sub.content(element)
            repeat(sub.rows.size - before) { elementOfRow += index }
        }
        val rowCount = sub.rows.size
        sub.rows.forEachIndexed { row, spec ->
            val element = elementOfRow[row]
            val key = spec.key ?: id?.invoke(data[element])
            val delete = spec.onDelete ?: onDelete?.let { handler -> { handler(setOf(element)) } }
            val move: ((Int) -> Unit)? = spec.onMove ?: onMove?.let { handler ->
                { target: Int ->
                    val to = forEachMove(element, elementOfRow[(target - start).coerceIn(0, rowCount - 1)])
                    if (to != null) handler(setOf(element), to)
                }
            }
            val trailing = if (spec.onDelete == null) spec.trailing + deleteOf(delete) else spec.trailing
            add(spec.withEditing(trailing, delete, move, key))
        }
    }

    /**
     * SwiftUI `Picker(title, selection) { … }.pickerStyle(.inline)` in a list or form: adds the title row and one row
     * per option to this section, as SwiftUI expands the inline picker into rows of the list itself; the chosen option
     * carries the checkmark in the tint colour and a tap on a row chooses it. (As one block outside a list item,
     * [BlazePicker] with `BlazePickerStyle.Inline` draws the same rows.)
     *
     * ```
     * Picker("Order", order, { order = it }, listOf("Date", "Title"))
     * ```
     */
    @Suppress("FunctionName")
    fun <T> Picker(
        title: String,
        selection: T,
        onSelectionChange: (T) -> Unit,
        options: List<T>,
        label: (T) -> String = { it.toString() },
    ) {
        item { InlinePickerTitleRow(title) }
        options.forEach { option ->
            item(key = option, onClick = { onSelectionChange(option) }) {
                val (accentModifier, accent) = rememberAccent()
                InlinePickerOptionRow(label(option), option == selection, accent, accentModifier)
            }
        }
    }

    /**
     * SwiftUI `DisclosureGroup(title, isExpanded) { … }` in a list or form: a header row with [title] and a disclosure
     * chevron that turns downward when expanded, then the content's rows indented 20.8 pt from the row leading. A tap
     * on the header toggles.
     *
     * Opening and closing move like the iOS: the content rows fade in and out on the spring of [ReorderMotion], the
     * rows after the group glide with it, and on closing the content rows fade out before they leave the list. On the
     * iPhone's first composition an already expanded group simply stands open, without the fade.
     */
    @Suppress("FunctionName")
    fun DisclosureGroup(
        title: String,
        isExpanded: Boolean,
        onExpandChange: (Boolean) -> Unit,
        content: BlazeSectionScope.() -> Unit,
    ) {
        val occurrence = disclosureGroupCounts.merge(title, 1, Int::plus) ?: 1
        item(key = "disclosure-$title#$occurrence", onClick = { onExpandChange(!isExpanded) }) {
            val rotation = androidx.compose.animation.core.animateFloatAsState(
                if (isExpanded) 90f else 0f,
                spring(dampingRatio = 1f, stiffness = (2f * Math.PI.toFloat() / 0.5f).let { it * it }),
                label = "disclosureChevron").value
            Row(verticalAlignment = Alignment.CenterVertically) {
                BlazeText(title, Modifier.weight(1f))
                Box(Modifier.graphicsLayer { rotationZ = rotation }) {
                    Chevron(GlassListColors.tertiaryLabel(isBlazeDark()))
                }
            }
        }
        val sub = BlazeSectionScope(disclosureStates, disclosureCounts, disclosureClosingRows,
            disclosureWasExpanded, disclosureGroupCounts, placementMotionTick, placementMotion, disclosureSeenRows, swipeDark, deleteTitle).apply(content)
        val indented = sub.rows.map { spec ->
            val insets = rowSeparatorSettingsOf(spec).insets.copy(leading = 20.8.dp)
            spec.copyWith(spec.modifier.listRowInsets(insets))
        }
        val closing = disclosureClosingRows
        if (closing == null) {
            if (isExpanded) indented.forEach { spec ->
                if (this is BlazeListScope) add(spec) else rows += spec
            }
            return
        }
        val groupKey = "disclosure-$title#$occurrence"
        val was = disclosureWasExpanded[groupKey]
        val active: List<GlassListRowSpec> = when {
            was == null -> {
                disclosureWasExpanded[groupKey] = isExpanded
                if (isExpanded) indented.map { it.withDisclosureFade(DisclosureRowFade.None, groupKey) }
                else emptyList()
            }
            isExpanded && !was -> {
                disclosureWasExpanded[groupKey] = true
                closing.remove(groupKey)
                pulsePlacementMotion()
                indented.map { it.withDisclosureFade(DisclosureRowFade.In, groupKey) }
            }
            isExpanded -> indented.map { it.withDisclosureFade(DisclosureRowFade.In, groupKey) }
            was -> {
                disclosureWasExpanded[groupKey] = false
                disclosureSeenRows?.remove(groupKey)
                pulsePlacementMotion()
                val fadingOut = indented.map { it.withDisclosureFade(DisclosureRowFade.Out, groupKey) }
                closing[groupKey] = fadingOut
                fadingOut
            }
            else -> closing[groupKey] ?: emptyList()
        }
        active.forEach { spec -> if (this is BlazeListScope) add(spec) else rows += spec }
    }

    /**
     * SwiftUI's `DisclosureGroup(title) { … }` without an expanded state of your own: the group keeps its expanded
     * state itself (collapsed at first, as in SwiftUI), keyed by [title] inside this list — two groups with one
     * title keep separate states. Outside a list (no remembered states) it stays collapsed.
     */
    @Suppress("FunctionName")
    fun DisclosureGroup(title: String, content: BlazeSectionScope.() -> Unit) {
        val occurrence = disclosureCounts.merge(title, 1, Int::plus) ?: 1
        val state = disclosureStates?.getOrPut("disclosure-$title#$occurrence") { mutableStateOf(false) }
        DisclosureGroup(title, state?.value == true, { expanded -> state?.value = expanded }, content)
    }

    /**
     * SwiftUI `ControlGroup { … }` in a list or form: each control becomes its own row, 52 pt high, with the usual
     * separators between them. Outside a list, [BlazeControlGroup] draws the same stack.
     *
     * ```
     * ControlGroup {
     *     item { BlazeButton({}) { BlazeText("Left") } }
     * }
     * ```
     */
    @Suppress("FunctionName")
    fun ControlGroup(content: BlazeSectionScope.() -> Unit) {
        val sub = BlazeSectionScope(disclosureStates, disclosureCounts, disclosureClosingRows,
            disclosureWasExpanded, disclosureGroupCounts, placementMotionTick, placementMotion, disclosureSeenRows, swipeDark, deleteTitle).apply(content)
        sub.rows.forEach { spec ->
            if (this is BlazeListScope) add(spec) else rows += spec
        }
    }

    private fun swipeOf(block: (BlazeSwipeActionsScope.() -> Unit)?): List<BlazeSwipeAction> =
        block?.let { BlazeSwipeActionsScope(swipeDark).apply(it).actions } ?: emptyList()

    private fun deleteOf(onDelete: (() -> Unit)?): List<BlazeSwipeAction> =
        onDelete?.let { listOf(BlazeSwipeAction(deleteTitle, BlazeSymbol.Trash, BlazeActionRole.Destructive, null, it)) } ?: emptyList()
}

/** Content of a [BlazeList] or [BlazeForm]: rows and [Section]s, as in SwiftUI. */
class BlazeListScope internal constructor(
    disclosureStates: MutableMap<Any, MutableState<Boolean>>? = null,
    disclosureClosingRows: MutableMap<String, List<GlassListRowSpec>>? = null,
    disclosureWasExpanded: MutableMap<String, Boolean> = mutableMapOf(),
    placementMotionTick: androidx.compose.runtime.MutableIntState? = null,
    placementMotion: MutableState<Boolean>? = null,
    disclosureSeenRows: MutableMap<String, MutableSet<String>>? = null,
    swipeDark: Boolean = false,
    deleteTitle: String,
) : BlazeSectionScope(disclosureStates, disclosureClosingRows = disclosureClosingRows,
    disclosureWasExpanded = disclosureWasExpanded, placementMotionTick = placementMotionTick,
    placementMotion = placementMotion, disclosureSeenRows = disclosureSeenRows, swipeDark = swipeDark, deleteTitle = deleteTitle) {
    internal val sections = mutableListOf<GlassListSectionSpec>()

    internal override fun nextRowIndex(): Int = sections.lastOrNull()?.takeIf { it.implicit }?.rows?.size ?: 0

    override fun add(row: GlassListRowSpec) {
        val last = sections.lastOrNull()
        val section = if (last != null && last.implicit) last else GlassListSectionSpec(null, null, true).also { sections += it }
        section.rows += row
    }

    /**
     * A section of built-in control rows with one shared activation condition, as in
     * SwiftUI's `Section { Toggle(…); Button(…) }.disabled(…)`. Controls keep their
     * values, row identity and accessibility labels when disabled. A child can further
     * disable itself, but cannot override a disabled parent. Use [Section] for arbitrary content.
     */
    @Suppress("FunctionName")
    fun ControlSection(header: String? = null, enabled: Boolean = true, footer: String? = null,
        content: BlazeControlSectionScope.() -> Unit) {
        Section(header, footer) { BlazeControlSectionScope(this, enabled).content() }
    }

    /** SwiftUI `Section(header) { rows } footer: { Text(footer) }`: one card, the header above it, the footer below. */
    @Suppress("FunctionName")
    fun Section(header: String? = null, footer: String? = null, content: BlazeSectionScope.() -> Unit) {
        val section = GlassListSectionSpec(header, footer, implicit = false)
        section.rows += BlazeSectionScope(disclosureStates, disclosureCounts, disclosureClosingRows,
            disclosureWasExpanded, disclosureGroupCounts, placementMotionTick, placementMotion, disclosureSeenRows, swipeDark, deleteTitle).apply(content).rows
        sections += section
    }
}

/** Controls in a [BlazeListScope.ControlSection]. Each declaration adds one real list row. */
@BlazeListDsl
class BlazeControlSectionScope internal constructor(private val rows: BlazeSectionScope, private val sectionEnabled: Boolean) {
    /** A titled, accessible switch backed by app-owned state. */
    @Suppress("FunctionName")
    fun Toggle(title: String, isOn: Boolean, enabled: Boolean = true, key: Any? = null, onIsOnChange: (Boolean) -> Unit) {
        val effectiveEnabled = sectionEnabled && enabled
        rows.item(key = key) { BlazeToggle(title, isOn, effectiveEnabled, onIsOnChange) }
    }

    /** A form action with the existing role, tint and disabled accessibility behavior. */
    @Suppress("FunctionName")
    fun Button(title: String, enabled: Boolean = true, role: BlazeActionRole? = null, key: Any? = null, action: () -> Unit) {
        rows.Button(title, sectionEnabled && enabled, role, key, action)
    }
}

/**
 * SwiftUI `List { … }` on the iPhone: inset grouped cards with the iOS continuous 26 pt corners on the grouped gray
 * background, separators aligned with the rows' text, section headers and footers, the disclosure chevron of
 * [BlazeSectionScope.NavigationLink] and swipe actions. It scrolls with UIKit's physics and tells an enclosing
 * [BlazeNavigationStack] and [BlazeTabView] where it is, so large titles collapse and the tab bar minimizes. Inside a
 * [BlazeNavigationStack] it keeps clear of the bars by itself; [contentPadding] overrides that. With
 * `Modifier.listStyle(BlazeListStyle.Plain)` ([listStyle]) the rows run from edge to edge on the plain background
 * instead.
 *
 * Only the rows on screen are composed, as UIKit's list reuses its cells: a list of thousands of rows starts and scrolls
 * like a short one. Needs a [BlazeUI] host.
 */
@Composable
fun BlazeList(modifier: Modifier = Modifier, contentPadding: PaddingValues? = null,
    content: BlazeListScope.() -> Unit) {
    val provided = LocalListEditing.current?.takeIf { it.progress == null }
    val active = editModeInComposition(modifier).isEditing
    val progress = androidx.compose.animation.core.animateFloatAsState(if (active) 1f else 0f,
        spring(dampingRatio = 1f, stiffness = (2f * Math.PI.toFloat() / 0.5f).let { it * it }), label = "editMode")
    val editing = provided?.copy(progress = { progress.value })
        ?: ListEditing({ progress.value }, active, hasSelection = false, { false }, {})
    CompositionLocalProvider(LocalListEditing provides editing) { GlassListImpl(modifier, contentPadding, content) }
}

internal val DisclosureStatesSaver: Saver<MutableMap<Any, MutableState<Boolean>>, Any> = listSaver(
    save = { states -> saveDisclosureStates(states) },
    restore = { saved -> restoreDisclosureStates(saved) },
)

internal fun saveDisclosureStates(states: Map<Any, MutableState<Boolean>>): List<Any> =
    states.entries.flatMap { entry -> listOf(entry.key.toString(), entry.value.value as Any) }

internal fun restoreDisclosureStates(saved: List<Any>): MutableMap<Any, MutableState<Boolean>> {
    val states = mutableMapOf<Any, MutableState<Boolean>>()
    for (i in saved.indices step 2) {
        val key = saved[i] as? String ?: continue
        val expanded = saved.getOrNull(i + 1) as? Boolean ?: continue
        states[key] = mutableStateOf(expanded)
    }
    return states
}

@Composable
private fun GlassListImpl(modifier: Modifier = Modifier, contentPadding: PaddingValues? = null,
    content: BlazeListScope.() -> Unit) {
    val padding = contentPadding ?: LocalGlassContentPadding.current ?: PaddingValues()
    val dark = isBlazeDark()
    val plain = listStyleOf(modifier) == BlazeListStyle.Plain
    val disclosureStates = rememberSaveable(saver = DisclosureStatesSaver) { mutableMapOf<Any, MutableState<Boolean>>() }
    val disclosureClosingRows = remember { androidx.compose.runtime.mutableStateMapOf<String, List<GlassListRowSpec>>() }
    val disclosureWasExpanded = remember { mutableMapOf<String, Boolean>() }
    val disclosureSeenRows = remember { mutableMapOf<String, MutableSet<String>>() }
    val placementMotionTick = remember { mutableIntStateOf(0) }
    val placementMotion = remember { mutableStateOf(false) }
    val preview = remember { mutableStateOf<ListMovePreview?>(null) }
    LaunchedEffect(placementMotionTick.intValue) {
        if (placementMotionTick.intValue > 0) {
            delay(ReorderMotion.PLACEMENT_WINDOW_MS)
            placementMotion.value = false
        }
    }
    fun pulsePlacementMotion() {
        placementMotion.value = true
        placementMotionTick.intValue++
    }
    val sections = BlazeListScope(disclosureStates, disclosureClosingRows, disclosureWasExpanded,
        placementMotionTick, placementMotion, disclosureSeenRows, swipeDark = dark,
        deleteTitle = androidx.compose.ui.res.stringResource(R.string.blazeui_delete)).apply(content).sections
    preview.value?.let { move ->
        val rows = sections.getOrNull(move.section)?.rows
        if (rows == null || !move.arrangeRows(rows)) {
            androidx.compose.runtime.SideEffect { if (preview.value === move) preview.value = null }
        }
    }
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    val overscroll = rememberBlazeOverscrollEffect(state)
    val scrollBehavior = resolveScrollTargetBehavior(modifier)
    val fling = rememberBlazeFlingBehavior(overscroll,
        if (scrollBehavior != null) BlazeScrollDecelerationRate.Fast else BlazeScrollDecelerationRate.Normal)
    val indicatorSource = checkNotNull(overscroll.lazySource)
    val refreshAction = refreshableActionOf(modifier)
    val refreshHold = remember { Animatable(0f) }
    var listHeightPx by remember { mutableIntStateOf(0) }
    val open = remember { mutableStateOf<Any?>(null) }
    val highlighted = remember { mutableStateOf<Any?>(null) }
    LaunchedEffect(state) { snapshotFlow { state.isScrollInProgress }.collect { if (it) open.value = null } }
    LaunchedEffect(state) {
        snapshotFlow { Triple(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, state.isScrollInProgress) }
            .collect { (idx, off, scrolling) -> if (idx == 1 && off == 0 && !scrolling) state.scrollToItem(0, 0) }
    }
    val clearance = LocalTabBarBottomClearance.current
    val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
    val inset = if (plain) 0.dp else GlassListMetrics.CARD_INSET.dp
    val topSearchProgress = LocalTopSearchProgress.current
    val topMargin = if (!plain && contentPadding == null && LocalGlassContentPadding.current != null &&
        sections.firstOrNull()?.header == null) {
        if (isCompactHeight()) GlassListMetrics.COMPACT_TOP_MARGIN
        else GlassListMetrics.COMPACT_TOP_MARGIN * topSearchProgress
    } else 0f
    val contentMargins = scrollContentMarginsOf(modifier)
    val lazyPadding = PaddingValues(
        start = padding.calculateStartPadding(direction) + inset + contentMargins.leading,
        top = padding.calculateTopPadding() + topMargin.dp + refreshHold.value.dp + contentMargins.top,
        end = padding.calculateEndPadding(direction) + inset + contentMargins.trailing,
        bottom = padding.calculateBottomPadding() + contentMargins.bottom +
            ((if (plain) 0f else GlassListMetrics.SECTION_GAP) + clearance).dp,
    )
    val density = LocalDensity.current.density
    overscroll.scrollTargetProvider = scrollBehavior?.let { scrollTargetProviderForLazy(it, indicatorSource, density) }
    val shownPt = if (refreshAction != null) overscroll.overscrollYPt else 0f
    val viewportPt = if (listHeightPx > 0) listHeightPx / density else 0f
    val refreshing = refreshOnRelease(refreshAction, refreshHold, state.interactionSource,
        overscroll, scrolledAway = { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0 },
        compensate = { removedPt -> state.scroll { scrollBy(removedPt * density) } })
    val visibleStart = rememberVisibleStart(indicatorSource, contentMargins.top)
    LazyScrollViewTarget(indicatorSource, visibleStart, fun(id: Any): Int? {
        var index = 1
        sections.forEachIndexed { s, section ->
            if (s > 0 && !plain) index++
            if (section.header != null) index++
            section.rows.forEach { row -> if (row.key == id) return index; index++ }
            if (section.footer != null) index++
        }
        return null
    })
    val swipeContainer = remember { SwipeContainer() }
    val deleting = remember { mutableStateOf<DeletingRow?>(null) }
    val liveKeys = sections.flatMapIndexed { s, section -> section.rows.mapIndexed { r, row -> row.key ?: "s$s-r$r" } }.toSet()
    val currentKeys = rememberUpdatedState(liveKeys)
    val viewportHeightPx = rememberUpdatedState(listHeightPx)
    val ghost = deleting.value?.takeIf { it.key !in liveKeys }
    val scrollPosBinding = scrollPositionOf(modifier)
    if (scrollPosBinding != null) {
        val scrollPosSlots = remember(sections, plain, ghost?.section, ghost?.after, ghost?.key) {
            ScrollPositionMath.slots(sections.mapIndexed { s, section ->
                val g = ghost?.takeIf { it.section == s }
                val ghostAt = when {
                    g == null -> -1
                    g.after == null -> 0
                    else -> section.rows.mapIndexed { r, row -> row.key ?: "s$s-r$r" }.indexOf(g.after)
                        .let { if (it < 0) 0 else it + 1 }
                }
                ScrollPositionSectionInput(section.header != null, section.footer != null,
                    section.rows.map { it.key }, ghostAt, g?.spec?.key)
            }, plain)
        }
        LazyScrollPosition(scrollPosBinding, indicatorSource, scrollPosSlots, visibleStart) {
            ScrollPositionMath.indexOf(scrollPosSlots, it)
        }
    }
    val sheetOpaque = LocalGlassSheetViewport.current != null && !plain && (LocalGlassVibrancy.current?.invoke() ?: 0f) <= 0f
    val listBackground = when {
        sheetOpaque -> if (dark) Color(0xFF1C1C1E) else Color(0xFFF2F2F7)
        LocalGlassSheetViewport.current != null -> Color.Transparent
        plain || sections.all { it.rows.isEmpty() && it.header == null && it.footer == null } ->
            if (dark) Color.Black else Color.White
        else -> GlassListColors.background(dark)
    }
    CompositionLocalProvider(LocalSwipeContainer provides swipeContainer) {
    Box(Modifier.fillSheetViewport().then(modifier).shieldFromScrollHost().fillMaxSize()) {
    androidx.compose.foundation.lazy.LazyColumn(
        Modifier.fillMaxSize().background(listBackground).onGloballyPositioned { swipeContainer.coordinates = it }
            .onSizeChanged { listHeightPx = it.height }
            .glassScrollIndicator(indicatorSource),
        state = state, contentPadding = lazyPadding, flingBehavior = fling, overscrollEffect = overscroll,
    ) {
        item(key = "glass-list-top-anchor", contentType = "anchor") { Spacer(Modifier.height(0.dp)) }
        sections.forEachIndexed { s, section ->
            if (s > 0 && !plain) item(key = "gap-$s", contentType = "gap") { Spacer(Modifier.height(GlassListMetrics.SECTION_GAP.dp)) }
            section.header?.let { text ->
                if (plain) stickyHeader(key = "header-$s", contentType = "header") {
                    ListHeader(text, dark, Modifier.fillMaxWidth().background(listBackground))
                } else item(key = "header-$s", contentType = "header") { ListHeader(text, dark) }
            }
            val ids = section.rows.mapIndexed { r, row -> row.key ?: "s$s-r$r" }
            val ghostAt = if (ghost?.section != s) -1 else if (ghost.after == null) 0
                else ids.indexOf(ghost.after).let { if (it < 0) 0 else it + 1 }
            section.rows.forEachIndexed { r, row ->
                if (r == ghostAt) ghostRow(ghost!!, dark, open, highlighted, deleting, currentKeys, plain, preview, placementMotion,
                    state, viewportHeightPx, { disclosureClosingRows.remove(it) }, { pulsePlacementMotion() }, disclosureSeenRows)
                val id = ids[r]
                rowItem(row, id, ids.getOrNull(r + 1), first = r == 0, last = r == section.rows.lastIndex, dark,
                    open, highlighted, RowPlace(s, ids.getOrNull(r - 1), r, section.rows.size), deleting, currentKeys,
                    plain = if (!plain) null else PlainRow(top = s == 0 && r == 0 && section.header == null),
                    preview = preview, placementMotion = placementMotion, listState = state,
                    viewportHeightPx = viewportHeightPx, onDisclosureClosed = { disclosureClosingRows.remove(it) },
                    onPlacementPulse = { pulsePlacementMotion() }, disclosureSeenRows = disclosureSeenRows,
                    nextSelectionKey = section.rows.getOrNull(r + 1)?.selectionKey)
            }
            if (ghostAt >= section.rows.size) ghostRow(ghost!!, dark, open, highlighted, deleting, currentKeys, plain, preview, placementMotion,
                    state, viewportHeightPx, { disclosureClosingRows.remove(it) }, { pulsePlacementMotion() }, disclosureSeenRows)
            section.footer?.let { text -> item(key = "footer-$s", contentType = "footer") { ListFooter(text, dark) } }
        }
    }
    if (refreshAction != null) RefreshIndicator(shownPt, viewportPt, refreshHold.value, refreshing, dark)
    }
    }
}

internal class DeletingRow(val key: Any, val spec: GlassListRowSpec, val section: Int, val after: Any?)

internal data class ListMovePreview(
    val key: Any,
    val section: Int,
    val origin: Int,
    val count: Int,
    val target: Int = origin,
    val displacement: Float = 0f,
) {
    fun arrangeRows(rows: MutableList<GlassListRowSpec>): Boolean {
        rows.forEachIndexed { index, row ->
            if (row.key == null) rows[index] = row.copyWith(key = "s$section-r$index")
        }
        return arrange(rows) { it.key }
    }

    fun <T> arrange(rows: MutableList<T>, keyOf: (T) -> Any?): Boolean {
        if (count != rows.size || target !in rows.indices || origin !in rows.indices) return false
        if (keyOf(rows[origin]) != key) return false
        if (origin != target) rows.add(target, rows.removeAt(origin))
        return true
    }

    fun dropTarget(cancelled: Boolean): Int? = target.takeUnless { cancelled || it == origin }
}

internal class RowPlace(val section: Int, val previous: Any?, val index: Int = -1, val count: Int = 0) {
    fun moveActions(up: String, down: String, move: (Int) -> Boolean): List<CustomAccessibilityAction> = buildList {
        if (index !in 0 until count) return@buildList
        if (index > 0) add(CustomAccessibilityAction(up) { move(index - 1) })
        if (index < count - 1) add(CustomAccessibilityAction(down) { move(index + 1) })
    }
}

internal object EditMoveMath {
    fun swapTarget(current: Int, sinceSwapPx: Float, rowHeightPx: Float, count: Int): Int {
        if (rowHeightPx <= 0f || count <= 0) return current
        return when {
            sinceSwapPx > rowHeightPx / 2f && current < count - 1 -> current + 1
            sinceSwapPx < -rowHeightPx / 2f && current > 0 -> current - 1
            else -> current
        }
    }

    data class Move(val target: Int, val displacement: Float)

    fun move(current: Int, sinceSwapPx: Float, count: Int, sizeAt: (Int) -> Float): Move {
        val direction = if (sinceSwapPx > 0) 1 else -1
        var at = current
        var displacement = 0f
        while (at + direction in 0 until count) {
            val size = sizeAt(at + direction)
            val next = swapTarget(at, sinceSwapPx - displacement, size, count)
            if (next != at + direction) break
            displacement += direction * size
            at = next
        }
        return Move(at, displacement)
    }
}

internal object ReorderMotion {
    const val MASS = 1f
    const val STIFFNESS = 438.649f
    const val DAMPING = 41.888f
    const val RESPONSE_S = 0.30f
    const val DAMPING_RATIO = 1f
    const val PLACEMENT_WINDOW_MS = 550L
    const val AUTO_SCROLL_ZONE_PT = 60f
    const val AUTO_SCROLL_DELAY_MS = 750L
    const val AUTO_SCROLL_SPEED_PT_PER_S = 360f

    fun <T> springSpec(): androidx.compose.animation.core.SpringSpec<T> =
        spring(dampingRatio = DAMPING_RATIO, stiffness = STIFFNESS / MASS)

    fun autoScrollDirection(fingerYPt: Float, viewportHeightPt: Float): Int {
        if (viewportHeightPt <= 0f || fingerYPt.isNaN()) return 0
        return when {
            fingerYPt < AUTO_SCROLL_ZONE_PT -> -1
            fingerYPt > viewportHeightPt - AUTO_SCROLL_ZONE_PT -> 1
            else -> 0
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.ghostRow(ghost: DeletingRow, dark: Boolean,
    open: MutableState<Any?>, highlighted: MutableState<Any?>, deleting: MutableState<DeletingRow?>,
    keys: androidx.compose.runtime.State<Set<Any>>, plain: Boolean,
    preview: MutableState<ListMovePreview?>, placementMotion: MutableState<Boolean>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    viewportHeightPx: androidx.compose.runtime.State<Int>,
    onDisclosureClosed: (String) -> Unit, onPlacementPulse: () -> Unit,
    disclosureSeenRows: MutableMap<String, MutableSet<String>>) =
    rowItem(ghost.spec, ghost.key, null, first = ghost.after == null, last = false, dark, open, highlighted,
        RowPlace(ghost.section, ghost.after), deleting, keys, collapsing = true,
        plain = if (plain) PlainRow(top = false) else null,
        preview = preview, placementMotion = placementMotion, listState = listState,
        viewportHeightPx = viewportHeightPx, onDisclosureClosed = onDisclosureClosed,
        onPlacementPulse = onPlacementPulse, disclosureSeenRows = disclosureSeenRows)

private fun androidx.compose.foundation.lazy.LazyListScope.rowItem(spec: GlassListRowSpec, key: Any, nextKey: Any?,
    first: Boolean, last: Boolean, dark: Boolean, open: MutableState<Any?>, highlighted: MutableState<Any?>,
    place: RowPlace, deleting: MutableState<DeletingRow?>, keys: androidx.compose.runtime.State<Set<Any>>,
    collapsing: Boolean = false, plain: PlainRow? = null,
    preview: MutableState<ListMovePreview?>, placementMotion: MutableState<Boolean>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    viewportHeightPx: androidx.compose.runtime.State<Int>,
    onDisclosureClosed: (String) -> Unit, onPlacementPulse: () -> Unit,
    disclosureSeenRows: MutableMap<String, MutableSet<String>>, nextSelectionKey: Any? = null) {
    item(key = lazyKey(key), contentType = "row") {
        val glides = !collapsing && preview.value?.key != key &&
            (placementMotion.value || preview.value != null)
        GlassListRow(spec, key, nextKey, nextSelectionKey, first, last, dark, open, highlighted, place, deleting, keys,
            collapsing, plain, preview, listState, viewportHeightPx, onDisclosureClosed, onPlacementPulse,
            disclosureSeenRows,
            itemModifier = if (glides) Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null,
                placementSpec = ReorderMotion.springSpec()) else Modifier)
    }
}

internal class PlainRow(val top: Boolean)

internal fun lazyKey(key: Any): String = "k:${key::class.qualifiedName}:$key"

/** SwiftUI `Form { … }`: on the iPhone the same inset grouped list as [BlazeList]. */
@Composable
fun BlazeForm(modifier: Modifier = Modifier, contentPadding: PaddingValues? = null,
    content: BlazeListScope.() -> Unit) {
    CompositionLocalProvider(LocalBlazeFormSubmit provides null, LocalBlazeFormOtherSubmit provides null) { BlazeList(modifier, contentPadding, content) }
}

/**
 * Keyboard actions a form may handle for its single-line fields. Labels without an Android key of their own
 * (Automatic, Continue, Join, Return and Route) arrive as [Done].
 */
enum class BlazeFormSubmitAction { Next, Done }

internal val LocalBlazeFormSubmit = staticCompositionLocalOf<((BlazeFormSubmitAction) -> Unit)?> { null }

/**
 * Opts a form into sharing a keyboard submit handler with its single-line fields. Each accepted submit runs
 * the form handler before the original field's own handler, even if the form handler synchronously dismisses
 * the sheet. Later queued actions are rejected when that sheet's presentation state is closed. A nested form
 * owns its own actions.
 * The [onSubmit] handler takes responsibility for where focus goes on Next or Done; it does not move or clear
 * focus by itself. Pass null to turn off the shared handler and keep standard field behavior.
 * Other keyboard actions and multiline fields keep their existing behavior.
 */
@Composable
fun BlazeForm(onSubmit: ((BlazeFormSubmitAction) -> Unit)?, modifier: Modifier = Modifier,
    contentPadding: PaddingValues? = null, content: BlazeListScope.() -> Unit) {
    CompositionLocalProvider(LocalBlazeFormSubmit provides onSubmit, LocalBlazeFormOtherSubmit provides null) { BlazeList(modifier, contentPadding, content) }
}

internal val LocalBlazeFormOtherSubmit = staticCompositionLocalOf<((BlazeSubmitLabel) -> Unit)?> { null }

/**
 * Shares Go, Search and Send keyboard actions of this form's single-line fields via [onOtherSubmit].
 * Each accepted action calls that handler before the field's own handler; it receives the actual
 * dispatched keyboard action as a [BlazeSubmitLabel]. This overload leaves [BlazeFormSubmitAction]
 * unchanged. [onSubmit] handles Next and Done as in the existing overload; leave it null to retain
 * their default behavior. Pass null to [onOtherSubmit] to disable the additional handler. Neither
 * handler changes focus automatically. A nested form owns its own handlers; multiline Return is unchanged.
 */
@Composable
fun BlazeForm(onSubmit: ((BlazeFormSubmitAction) -> Unit)? = null,
    onOtherSubmit: ((BlazeSubmitLabel) -> Unit)?,
    modifier: Modifier = Modifier, contentPadding: PaddingValues? = null,
    content: BlazeListScope.() -> Unit) {
    CompositionLocalProvider(LocalBlazeFormSubmit provides onSubmit,
        LocalBlazeFormOtherSubmit provides onOtherSubmit) { BlazeList(modifier, contentPadding, content) }
}

@Composable
@androidx.compose.runtime.ReadOnlyComposable
private fun rowLeading(): Float = GlassListMetrics.ROW_LEADING + if (isCompactHeight()) GlassListMetrics.COMPACT_LEADING_EXTRA else 0f

@Composable
private fun ListHeader(text: String, dark: Boolean, modifier: Modifier = Modifier) {
    CompositionLocalProvider(LocalBlazeContentColor provides GlassListColors.secondaryLabel(dark)) {
        BlazeText(text, modifier.padding(start = rowLeading().dp, end = GlassListMetrics.ROW_TRAILING.dp,
            top = GlassListMetrics.HEADER_VERTICAL.dp, bottom = GlassListMetrics.HEADER_VERTICAL.dp),
            style = BlazeTextStyle.Headline)
    }
}

@Composable
private fun ListFooter(text: String, dark: Boolean) {
    CompositionLocalProvider(LocalBlazeContentColor provides GlassListColors.secondaryLabel(dark)) {
        BlazeText(text, Modifier.padding(start = GlassListMetrics.ROW_LEADING.dp, end = GlassListMetrics.ROW_TRAILING.dp,
            top = GlassListMetrics.FOOTER_TOP.dp, bottom = GlassListMetrics.FOOTER_BOTTOM.dp),
            style = BlazeTextStyle.Footnote)
    }
}

internal class ListRowTextStart {
    var origin: LayoutCoordinates? = null
    var x by mutableFloatStateOf(Float.NaN)
    fun report(text: LayoutCoordinates) {
        val o = origin ?: return
        if (!o.isAttached || !text.isAttached) return
        val at = o.localPositionOf(text, Offset.Zero).x
        if (x.isNaN() || at < x) x = at
    }
}

internal val LocalListRowTextStart = staticCompositionLocalOf<ListRowTextStart?> { null }

/**
 * SwiftUI `.overlay(alignment) { content }`, written as the last child of a `Box`: [content] lies over the box, as
 * large as the box and placed by [alignment], without changing its size. As in SwiftUI an overlay's text is not the
 * row's text in a [BlazeList] (a `Box` with a text inside is SwiftUI's `ZStack`, whose text is):
 *
 * ```
 * Box(Modifier.size(48.dp).background(color, CircleShape)) {
 *     BlazeOverlay { BlazeText("A") }
 * }
 * ```
 */
@Composable
fun androidx.compose.foundation.layout.BoxScope.BlazeOverlay(alignment: Alignment = Alignment.Center,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    Box(Modifier.matchParentSize(), contentAlignment = alignment) {
        CompositionLocalProvider(LocalListRowTextStart provides null) { content() }
    }
}

internal val LocalGlassContentPadding = androidx.compose.runtime.compositionLocalOf<PaddingValues?> { null }

@Composable
private fun GlassListRow(spec: GlassListRowSpec, key: Any, nextKey: Any?, nextSelectionKey: Any?,
    first: Boolean, last: Boolean, dark: Boolean,
    open: MutableState<Any?>, highlighted: MutableState<Any?>, place: RowPlace, deleting: MutableState<DeletingRow?>,
    keys: androidx.compose.runtime.State<Set<Any>>, collapsing: Boolean = false, plain: PlainRow? = null,
    preview: MutableState<ListMovePreview?>, listState: androidx.compose.foundation.lazy.LazyListState,
    viewportHeightPx: androidx.compose.runtime.State<Int>,
    onDisclosureClosed: (String) -> Unit, onPlacementPulse: () -> Unit,
    disclosureSeenRows: MutableMap<String, MutableSet<String>>,
    itemModifier: Modifier = Modifier) {
    val push = LocalGlassNavigationPush.current
    val onClick = spec.onClick ?: if (spec.hasLinkValue && push != null) ({ push(spec.linkValue) }) else null
    val editing = LocalListEditing.current
    val editP = editing?.progress?.invoke() ?: 0f
    val editActive = editing?.active == true
    val hasSelection = editing?.hasSelection == true
    val selectionKey = spec.selectionKey
    val selectable = hasSelection && selectionKey != null
    val isSelected = editActive && editing.isSelected(selectionKey)
    val nextSelected = editActive && editing.isSelected(nextSelectionKey)
    val showMinus = editActive && !hasSelection && spec.onDelete != null
    val shiftP = if (selectable || (!hasSelection && spec.onDelete != null)) editP else 0f
    val showHandle = editActive && spec.onMove != null && editP > 0f
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val stBinding = scrollTransitionOf(spec.modifier)?.takeUnless { it.axis == BlazeAxis.Horizontal }
    val stCurrentBinding = rememberUpdatedState(stBinding)
    val stEffects = stBinding?.let { evaluateScrollTransitionEffects(it.transition) }
    val stProgress = remember { Animatable(1f) }
    var stPhase by remember { mutableStateOf(BlazeScrollTransitionPhase.BottomTrailing) }
    if (stBinding != null) LaunchedEffect(listState, key) {
        snapshotFlow {
            val binding = stCurrentBinding.value ?: return@snapshotFlow null
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == lazyKey(key) } ?: return@snapshotFlow null
            val container = info.viewportSize.height.toDouble()
            val signed = info.beforeContentPadding + item.offset + item.size / 2.0 - container / 2
            val phase = ScrollTransitionMath.phaseOf(signed)
            val config = ScrollTransitionMath.configurationFor(binding, phase)
            val progress = ScrollTransitionMath.progress(
                config, container, item.size.toDouble(), abs(signed), density.toDouble())
            ScrollTransitionTarget(phase, progress.toFloat(), config.animation)
        }.collect { target ->
            if (target == null) return@collect
            stPhase = target.phase
            val animation = target.animation
            if (animation == null) {
                stProgress.snapTo(target.progress)
            } else {
                scope.launch { stProgress.animateTo(target.progress, animation.spec()) }
            }
        }
    }
    val stModifier = if (stEffects != null) Modifier.graphicsLayer {
        val effect = stEffects.effectFor(stPhase, stProgress.value)
        alpha = effect.alpha
        scaleX = effect.scaleX
        scaleY = effect.scaleY
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(effect.anchor.x, effect.anchor.y)
        translationX = effect.offsetX.toPx()
        translationY = effect.offsetY.toPx()
    } else Modifier
    val offset = remember { Animatable(0f) }
    var width by remember { mutableIntStateOf(0) }
    var height by remember { mutableIntStateOf(0) }
    val textStart = remember { ListRowTextStart() }
    val spring = remember(density) {
        val omega = 2f * Math.PI.toFloat() / GlassListMetrics.SPRING_DURATION
        spring<Float>(dampingRatio = 1f, stiffness = omega * omega)
    }
    val measurer = rememberTextMeasurer()
    val bold = blazeBoldText()
    fun sizeOf(actions: List<BlazeSwipeAction>): SwipeButtonSize {
        val style = BlazeTextStyle.Footnote.textStyle(Color.Black, bold)
        return IosSwipeActions.buttonSize(height / density,
            actions.map { measurer.measure(it.title, style, maxLines = 1).size.width / density },
            actions.map { if (it.symbol != null) INLINE_SYMBOL_BOX else 0f })
    }
    val trailingSize by remember(spec.trailing, bold, density, measurer) { androidx.compose.runtime.derivedStateOf { sizeOf(spec.trailing) } }
    val leadingSize by remember(spec.leading, bold, density, measurer) { androidx.compose.runtime.derivedStateOf { sizeOf(spec.leading) } }
    val deleteAction = if (spec.onDelete == null) null else spec.trailing.last()
    val deleteSize = deleteAction?.let { action ->
        remember(height, bold, action.title) { sizeOf(listOf(action)) }
    }
    fun openWidth(trailing: Boolean): Float = if (trailing) IosSwipeActions.openWidth(spec.trailing.size, trailingSize.width)
        else IosSwipeActions.openWidth(spec.leading.size, leadingSize.width)
    fun settleTo(target: Float) { scope.launch { offset.animateTo(target, spring) } }
    val swiped = remember { Animatable(0f) }
    val morphSpring = remember {
        spring<Float>(dampingRatio = IosSwipeActions.MORPH_DAMPING /
            (2f * kotlin.math.sqrt(IosSwipeActions.MORPH_STIFFNESS * IosSwipeActions.MORPH_MASS)),
            stiffness = IosSwipeActions.MORPH_STIFFNESS / IosSwipeActions.MORPH_MASS)
    }
    fun morph(to: Float) { scope.launch { swiped.animateTo(to, morphSpring) } }
    val collapseSpring = remember(density) { spring(1f, IosSwipeActions.COLLAPSE_STIFFNESS, 0.5f) }
    val expand = remember { Animatable(0f) }
    var deleteExpanded by remember { mutableStateOf(false) }
    fun closeExpand() {
        if (!deleteExpanded) return
        deleteExpanded = false
        morph(0f)
        scope.launch { expand.animateTo(0f, spring) }
    }
    fun toggleExpand() {
        if (deleteExpanded) closeExpand() else {
            deleteExpanded = true
            open.value = key
            morph(1f)
            scope.launch { expand.animateTo(-GlassListMetrics.EDIT_DELETE_SHIFT * density, spring) }
        }
    }
    fun runEditDelete() {
        val del = spec.onDelete ?: return
        deleting.value = DeletingRow(key, spec, place.section, place.previous)
        scope.launch { expand.animateTo(-width.toFloat(), collapseSpring) }
        del()
        scope.launch {
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            if (key in keys.value) {
                if (deleting.value?.key == key) deleting.value = null
            }
            deleteExpanded = false
        }
    }
    var dragging by remember { mutableStateOf(false) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var dragSinceSwap by remember { mutableFloatStateOf(0f) }
    val moveRow = rememberUpdatedState(spec.onMove)
    val dragPlace = rememberUpdatedState(place)
    val dropSettle = remember { Animatable(0f) }
    var settleOffsetY by remember { mutableFloatStateOf(0f) }
    var handleCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var fingerViewportYPx by remember { mutableFloatStateOf(Float.NaN) }
    val currentContainer = rememberUpdatedState(LocalSwipeContainer.current)
    fun updateFingerY(position: Offset) {
        val handle = handleCoordinates
        val list = currentContainer.value?.coordinates
        fingerViewportYPx = if (handle != null && handle.isAttached && list?.isAttached == true)
            list.localPositionOf(handle, position).y else Float.NaN
    }
    fun finishDrag(cancelled: Boolean) {
        if (!dragging) return
        val move = preview.value?.takeIf { it.key == key }
        val destination = move?.dropTarget(cancelled)
        val settleFrom = dragOffsetY + if (cancelled) move?.displacement ?: 0f else 0f
        settleOffsetY = settleFrom
        dragging = false
        if (move != null) preview.value = null
        if (destination != null) moveRow.value?.invoke(destination)
        dragOffsetY = 0f
        dragSinceSwap = 0f
        scope.launch {
            dropSettle.snapTo(settleFrom)
            dropSettle.animateTo(0f, ReorderMotion.springSpec()) { settleOffsetY = dropSettle.value }
            settleOffsetY = dropSettle.value
        }
    }
    fun applyDragSwaps() {
        val active = preview.value?.takeIf { it.key == key } ?: return
        val dragIndex = active.target
        if (dragPlace.value.index != dragIndex) return
        val visible = listState.layoutInfo.visibleItemsInfo
        val slot = visible.firstOrNull { it.key == lazyKey(key) } ?: return
        val move = EditMoveMath.move(dragIndex, dragSinceSwap, dragPlace.value.count) { index ->
            val neighbour = visible.firstOrNull { it.index == slot.index + index - dragIndex }
            if (neighbour?.contentType == "row") neighbour.size.toFloat() else 0f
        }
        if (move.target == dragIndex) return
        preview.value = active.copy(target = move.target, displacement = active.displacement + move.displacement)
        dragSinceSwap -= move.displacement
        dragOffsetY -= move.displacement
        onPlacementPulse()
    }
    LaunchedEffect(dragging) {
        if (!dragging) return@LaunchedEffect
        var zoneSinceNanos: Long? = null
        var previousNanos: Long? = null
        while (true) {
            val frameNanos = androidx.compose.runtime.withFrameNanos { it }
            val dtSeconds = previousNanos?.let { (frameNanos - it) / 1_000_000_000f } ?: (1f / 60f)
            previousNanos = frameNanos
            if (preview.value?.key != key) {
                finishDrag(cancelled = true)
                break
            }
            applyDragSwaps()
            val fingerYPx = fingerViewportYPx
            val viewportPx = viewportHeightPx.value
            if (fingerYPx.isNaN() || viewportPx <= 0) { zoneSinceNanos = null; continue }
            val direction = ReorderMotion.autoScrollDirection(fingerYPx / density, viewportPx / density)
            if (direction == 0) { zoneSinceNanos = null; continue }
            if (zoneSinceNanos == null) zoneSinceNanos = frameNanos
            if (frameNanos - zoneSinceNanos!! < ReorderMotion.AUTO_SCROLL_DELAY_MS * 1_000_000L) continue
            val wantedPx = direction * ReorderMotion.AUTO_SCROLL_SPEED_PT_PER_S *
                dtSeconds.coerceIn(0f, 0.05f) * density
            val scrolledPx = listState.scrollBy(wantedPx)
            if (scrolledPx != 0f) {
                dragOffsetY += scrolledPx
                dragSinceSwap += scrolledPx
                applyDragSwaps()
            }
        }
    }
    val disclosureSeenId = spec.disclosureGroupKey?.let { "$it/$key" }
    val fadesInNow = spec.disclosureFade == DisclosureRowFade.In && disclosureSeenId != null &&
        disclosureSeenId !in (disclosureSeenRows[spec.disclosureGroupKey] ?: emptySet())
    val fadeOpacity = remember { Animatable(if (fadesInNow) 0f else 1f) }
    androidx.compose.runtime.SideEffect {
        if (spec.disclosureFade == DisclosureRowFade.In && disclosureSeenId != null) {
            disclosureSeenRows.getOrPut(spec.disclosureGroupKey) { mutableSetOf() }.add(disclosureSeenId)
        }
    }
    LaunchedEffect(spec.disclosureFade, spec.disclosureGroupKey) {
        when (spec.disclosureFade) {
            DisclosureRowFade.In -> fadeOpacity.animateTo(1f, ReorderMotion.springSpec())
            DisclosureRowFade.Out -> {
                fadeOpacity.animateTo(0f, ReorderMotion.springSpec())
                spec.disclosureGroupKey?.let(onDisclosureClosed)
            }
            DisclosureRowFade.None -> Unit
        }
    }
    val collapse = remember { Animatable(0f) }
    LaunchedEffect(collapsing) {
        if (!collapsing) return@LaunchedEffect
        collapse.animateTo(1f, spring(1f, IosSwipeActions.COLLAPSE_STIFFNESS, 0.001f))
        if (deleting.value?.key == key) deleting.value = null
        if (open.value == key) open.value = null
    }
    fun close() { if (open.value == key) open.value = null; morph(0f); settleTo(0f) }
    fun run(action: BlazeSwipeAction) { close(); action.onClick() }

    LaunchedEffect(open.value) {
        if (open.value != key && deleteExpanded) closeExpand()
        if (open.value != key && (offset.value != 0f || swiped.value != 0f)) {
            launch { swiped.animateTo(0f, morphSpring) }
            offset.animateTo(0f, spring)
        }
    }

    val swipeable = (spec.trailing.isNotEmpty() || spec.leading.isNotEmpty()) && !editActive
    LaunchedEffect(editActive) {
        if (!editActive) closeExpand()
        if (editActive && (offset.value != 0f || swiped.value != 0f)) close()
    }
    var pressed by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(false) }
    val lit = pressed || selected
    LaunchedEffect(lit) { if (lit) highlighted.value = key else if (highlighted.value == key) highlighted.value = null }
    LaunchedEffect(selected) { if (selected) { delay(GlassListMetrics.SELECTED_FALLBACK_MS); selected = false } }
    val track = remember { SwipeTrack() }
    val view = androidx.compose.ui.platform.LocalView.current
    val container = LocalSwipeContainer.current
    fun trackMove(dxPx: Float, fingerXPx: Float, velocityPx: Float) {
        val trailing = track.side < 0
        val actions = if (trailing) spec.trailing else spec.leading
        track.translation += dxPx / density
        var raw = track.start + track.translation + track.adjust
        val openSigned = track.side * openWidth(trailing)
        val full = spec.allowsFullSwipe && actions.isNotEmpty()
        var jump = false
        if (full) {
            val destructive = actions.first().role == BlazeActionRole.Destructive
            val confirm = track.side * IosSwipeActions.confirmDistance(width / density, abs(openSigned), destructive, trailing)
            val containerWidth = (container?.width ?: width) / density
            val wasConfirmed = track.confirmed
            track.confirmed = when {
                raw * track.side >= abs(confirm) -> true
                destructive && IosSwipeActions.confirmsAtEdge(raw, confirm, velocityPx / density, fingerXPx / density,
                    containerWidth, trailing) -> {
                    if (track.adjust == 0f) { track.adjust = confirm - raw; raw += track.adjust; jump = true }
                    true
                }
                else -> false
            }
            raw = IosSwipeActions.rubberBand(raw, confirm)
            if (track.confirmed != wasConfirmed) swipeHaptic(view, track.confirmed)
        } else {
            track.confirmed = false
            raw = IosSwipeActions.rubberBand(raw, openSigned)
        }
        val target = raw * density
        if (jump || track.jump?.isActive == true) track.jump = scope.launch { offset.animateTo(target, spring) }
        else scope.launch { offset.snapTo(target) }
    }
    fun trackEnd(velocityPx: Float) {
        val trailing = track.side < 0
        val actions = if (trailing) spec.trailing else spec.leading
        if (track.confirmed && actions.isNotEmpty()) {
            val first = actions.first()
            if (first.role != BlazeActionRole.Destructive) track.confirmed = false
            if (first.role == BlazeActionRole.Destructive) {
                deleting.value = DeletingRow(key, spec, place.section, place.previous)
                scope.launch { offset.animateTo(track.side * width.toFloat(), collapseSpring, velocityPx) }
                first.onClick()
                scope.launch {
                    androidx.compose.runtime.withFrameNanos { }
                    androidx.compose.runtime.withFrameNanos { }
                    if (key in keys.value) {
                        track.confirmed = false
                        if (deleting.value?.key == key) deleting.value = null
                        close()
                    }
                }
            } else run(first)
            return
        }
        val openSigned = track.side * openWidth(trailing)
        if (IosSwipeActions.opensOnRelease(track.start + track.translation, velocityPx / density, openSigned)) {
            settleTo(openSigned * density)
        } else close()
    }
    val currentSpec = rememberUpdatedState(spec)
    val onMove = rememberUpdatedState<(Float, Float, Float) -> Unit> { dx, x, v -> trackMove(dx, x, v) }
    val onEnd = rememberUpdatedState<(Float) -> Unit> { v -> trackEnd(v) }
    val onCancel = rememberUpdatedState<() -> Unit> {
        track.jump?.cancel()
        track.jump = null
        track.confirmed = false
        close()
    }
    val link = rememberScrollContainerLink()
    val ownBackground = spec.modifier.foldIn(null as Color?) { acc, e -> (e as? RowBackgroundElement)?.color ?: acc }
    val sepSettings = rowSeparatorSettingsOf(spec)
    val badge = badgeTextOf(spec)
    val sepHidden = sepSettings.visibility == BlazeListRowSeparatorVisibility.Hidden
    val sepForced = sepSettings.visibility == BlazeListRowSeparatorVisibility.Visible
    val cell = ownBackground ?: when {
        plain != null -> GlassListColors.plainCell(dark)
        LocalGlassSheetViewport.current != null && dark -> Color(0xFF2C2C2E)
        else -> GlassListColors.cell(dark)
    }
    val roundTop = first && plain == null
    val roundBottom = last && plain == null
    val vibrancy = LocalGlassVibrancy.current
    val cardShape = remember(roundTop, roundBottom) {
        GlassContinuousShape(if (roundTop) GlassListMetrics.CORNER else 0f, if (roundBottom) GlassListMetrics.CORNER else 0f)
    }

    Box(
        Modifier.then(itemModifier).then(stModifier)
            .then(if (collapsing) Modifier.clipToBounds().layout { measurable, constraints ->
                val p = measurable.measure(constraints)
                layout(p.width, (p.height * (1f - collapse.value)).roundToInt().coerceAtLeast(0)) { p.place(0, 0) }
            } else Modifier)
            .fillMaxWidth().onSizeChanged { width = it.width; height = it.height }
            .clipToBounds()
            .drawWithCache {
                val outline = cardShape.createOutline(size, layoutDirection, this)
                val sep = GlassListColors.separator(dark)
                val litColor = GlassListColors.highlighted(dark)
                onDrawBehind {
                    if (abs(offset.value) < 0.5f && swiped.value == 0f) {
                        val v = if (highlighted.value == key || isSelected || ownBackground != null) 0f else vibrancy?.invoke()?.coerceIn(0f, 1f) ?: 0f
                        if (v > 0f) {
                            val (color, mode) = vibrantPaint(GlassListColors.vibrantCellAmount * v, dark)
                            drawOutline(outline, color, blendMode = mode)
                        }
                        if (v < 1f) {
                            val plain = if (highlighted.value == key || isSelected) litColor else cell
                            drawOutline(outline, plain.copy(alpha = plain.alpha * (1f - v)))
                        }
                    }
                    val start = textStart.x.takeIf { !it.isNaN() } ?: (GlassListMetrics.ROW_LEADING * density)
                    val h = GlassListMetrics.SEPARATOR * density
                    val sepWidth = size.width - GlassListMetrics.SEPARATOR_TRAILING * density - start
                    val still = abs(offset.value) < 0.5f && swiped.value == 0f && highlighted.value != key
                    val sepColor = sepSettings.tint ?: sep
                    val automaticOk = open.value != nextKey && highlighted.value != nextKey && isSelected == nextSelected
                    val bottomOk = if (sepForced) still else still && automaticOk && !sepHidden
                    if ((!last || plain != null) && bottomOk) {
                        drawRect(sepColor, Offset(start, size.height - h), Size(sepWidth, h))
                    }
                    if (plain?.top == true && still && (sepForced || (!sepHidden && !isSelected))) {
                        drawRect(sepColor, Offset(start, 0f), Size(sepWidth, h))
                    }
                }
            },
    ) {
        if (swipeable) SwipeActionButtons(spec, offset, { width }, { height }, { trailingSize }, { leadingSize }, track.confirmed, dark, ::run)
        if (deleteAction != null && deleteSize != null && expand.value < -0.5f) EditDeleteButton(deleteSize, dark, deleteAction.title) { runEditDelete() }
        val settling by remember { androidx.compose.runtime.derivedStateOf { settleOffsetY != 0f } }
        val movesItself = showHandle || dragging || settling || spec.disclosureFade != DisclosureRowFade.None
        val interaction = remember { MutableInteractionSource() }
        CompositionLocalProvider(LocalMatchedSourceCornerRadius provides if (plain != null) 0f else GlassListMetrics.CORNER) {
        Box(
            Modifier.fillMaxWidth()
                .zIndex(if (dragging) 1f else 0f)
                .layout { measurable, constraints ->
                    val child = measurable.measure(constraints)
                    layout(child.width, child.height) {
                        child.placeRelative((offset.value + expand.value).roundToInt(), 0)
                    }
                }
                .then(if (movesItself) Modifier.graphicsLayer {
                    translationY = if (dragging) dragOffsetY else settleOffsetY
                    alpha = fadeOpacity.value
                } else Modifier)
                .drawBehind {
                    val m = swiped.value.coerceIn(0f, 1f)
                    if (m > 0f || abs(offset.value) >= 0.5f) {
                        val c = GlassListMetrics.CORNER
                        val top = (if (roundTop) c else 0f) + ((c - (if (roundTop) c else 0f)) * m)
                        val bottom = (if (roundBottom) c else 0f) + ((c - (if (roundBottom) c else 0f)) * m)
                        val base = if (highlighted.value == key) GlassListColors.highlighted(dark) else cell
                        drawOutline(GlassContinuousShape(top, bottom).createOutline(size, layoutDirection, this),
                            androidx.compose.ui.graphics.lerp(base, GlassListColors.swiped(dark), m))
                    }
                }
                .then(if (swipeable) Modifier.scrollContainerLink(link).pointerInput(spec.leading.isEmpty(), spec.trailing.isEmpty()) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val tracker = VelocityTracker().apply { addPointerInputChange(down) }
                        var c0x = down.position.x
                        while (true) {
                            val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                            if (!c.pressed || c.isConsumed || link.container()?.isPanning == true) return@awaitEachGesture
                            tracker.addPointerInputChange(c)
                            if ((c.position - down.position).getDistance() < GlassListMetrics.SWIPE_HYSTERESIS * density) continue
                            val v0 = tracker.calculateVelocity().x
                            val right = v0 > 0f || (v0 == 0f && c.position.x >= down.position.x)
                            val actions = currentSpec.value
                            if (abs(offset.value) < 0.5f && (if (right) actions.leading.isEmpty() else actions.trailing.isEmpty())) {
                                return@awaitEachGesture
                            }
                            c.consume()
                            c0x = c.position.x
                            break
                        }
                        val startVelocity = tracker.calculateVelocity().x
                        track.side = if (abs(offset.value) >= 0.5f) (if (offset.value > 0f) 1 else -1)
                            else if (startVelocity > 0f || (startVelocity == 0f && c0x >= down.position.x)) 1 else -1
                        track.start = offset.value / density
                        track.translation = 0f
                        track.adjust = 0f
                        track.confirmed = false
                        open.value = key
                        morph(1f)
                        var velocity = tracker.calculateVelocity().x
                        val released = trackFingerRelease(
                            next = { awaitPointerEvent().changes.firstOrNull { it.id == down.id } },
                            onSample = { c ->
                                tracker.addPointerInputChange(c)
                                val dx = c.position.x - c.previousPosition.x
                                c.consume()
                                if (dx != 0f) {
                                    val dt = (c.uptimeMillis - c.previousUptimeMillis).coerceAtLeast(1L)
                                    velocity = tracker.calculateVelocity().x.takeIf { it != 0f } ?: (dx * 1000f / dt)
                                }
                                if (c.pressed) {
                                    val node = textStart.origin
                                    val fingerX = container?.coordinates?.takeIf { it.isAttached && node?.isAttached == true }
                                        ?.localPositionOf(node!!, c.position)?.x ?: c.position.x
                                    onMove.value(dx, fingerX, velocity)
                                }
                            },
                            onCancel = { onCancel.value() },
                        )
                        if (released) onEnd.value(velocity)
                    }
                } else Modifier)
                .then(spec.modifier)
                .then(if (onClick != null && !editActive) Modifier.pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val light = scope.launch {
                            delay(GlassListMetrics.HIGHLIGHT_DELAY_MS)
                            if (abs(offset.value) < 0.5f) pressed = true
                            delay(GlassListMetrics.HIGHLIGHT_HOLD_END_MS - GlassListMetrics.HIGHLIGHT_DELAY_MS)
                            pressed = false
                        }
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) break
                            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                        }
                        light.cancel()
                        pressed = false
                    }
                } else Modifier)
                .then(if (editActive && !hasSelection && deleteExpanded) Modifier.pointerInput(deleteExpanded) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var tap = true
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                            if (change == null) break
                            if (!change.pressed) break
                            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) { tap = false; break }
                        }
                        val inCircle = down.position.x < (GlassListMetrics.EDIT_CONTROL_X + GlassListMetrics.EDIT_CONTROL_SIZE) * density
                        val inButton = down.position.x > width - (IosSwipeActions.PADDING + (deleteSize?.width ?: 0f) + 10f) * density
                        if (tap && !inCircle && !inButton) closeExpand()
                    }
                } else Modifier)
                .then(if (editActive && selectable) Modifier.toggleable(
                    value = isSelected, interactionSource = interaction, indication = null, role = Role.Checkbox,
                    onValueChange = { editing.toggle(selectionKey) },
                )
                else if (editActive) Modifier
                else if (onClick != null || swipeable) Modifier.clickable(interaction, indication = null) {
                    if (abs(offset.value) >= 0.5f) close() else {
                        if (spec.link) selected = true
                        onClick?.invoke()
                    }
                } else Modifier)
                .onGloballyPositioned { textStart.origin = it },
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = GlassListMetrics.MIN_ROW_HEIGHT.dp)
                    .padding(start = (rowLeading() + GlassListMetrics.EDIT_SHIFT * shiftP + sepSettings.insets.leading.value).dp,
                        end = ((if (spec.link) GlassListMetrics.CHEVRON_TRAILING else GlassListMetrics.ROW_TRAILING) +
                            sepSettings.insets.trailing.value).dp,
                        top = (GlassListMetrics.ROW_VERTICAL + sepSettings.insets.top.value).dp,
                        bottom = (GlassListMetrics.ROW_VERTICAL + sepSettings.insets.bottom.value).dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    CompositionLocalProvider(LocalListRowTextStart provides textStart) { spec.content(BlazeListRowScope) }
                }
                if (badge != null) {
                    Spacer(Modifier.width(BadgeMath.GAP.dp))
                    BlazeText(badge, foregroundStyle = BlazeHierarchicalShapeStyle.Secondary)
                }
                if (spec.link && !showHandle) {
                    Spacer(Modifier.width(GlassListMetrics.CHEVRON_GAP.dp))
                    Chevron(GlassListColors.tertiaryLabel(dark))
                }
                if (showHandle) {
                    androidx.compose.runtime.DisposableEffect(preview, key) {
                        onDispose {
                            if (preview.value?.key == key) {
                                preview.value = null
                                dragging = false
                                dragOffsetY = 0f
                                dragSinceSwap = 0f
                            }
                        }
                    }
                    if (!spec.link) Spacer(Modifier.width((GlassListMetrics.EDIT_HANDLE_GAP * editP).dp))
                    val reorder = stringResource(R.string.blazeui_reorder)
                    val up = stringResource(R.string.blazeui_move_up)
                    val down = stringResource(R.string.blazeui_move_down)
                    EditDragHandle(dark, editP, Modifier.semantics {
                        contentDescription = reorder
                        customActions = place.moveActions(up, down) { target ->
                            val move = moveRow.value
                            if (move == null || preview.value != null || dragPlace.value !== place) false
                            else {
                                move(target)
                                onPlacementPulse()
                                true
                            }
                        }
                    }.pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { startOffset ->
                                if (preview.value != null) return@detectVerticalDragGestures
                                val start = dragPlace.value
                                dragOffsetY = settleOffsetY
                                scope.launch { dropSettle.snapTo(0f) }
                                dragSinceSwap = 0f
                                dragging = true
                                preview.value = ListMovePreview(key, start.section, start.index, start.count)
                                updateFingerY(startOffset)
                            },
                            onDragEnd = { finishDrag(cancelled = false) },
                            onDragCancel = { finishDrag(cancelled = true) },
                            onVerticalDrag = { change, dragAmount ->
                                if (!dragging) return@detectVerticalDragGestures
                                change.consume()
                                updateFingerY(change.position)
                                dragOffsetY += dragAmount
                                dragSinceSwap += dragAmount
                                applyDragSwaps()
                            },
                        )
                    }.onGloballyPositioned { handleCoordinates = it })
                }
            }
            if (editing != null && editP > 0f) {
                val circleModifier = Modifier.align(Alignment.CenterStart)
                    .offset { IntOffset(((GlassListMetrics.EDIT_CONTROL_X - GlassListMetrics.EDIT_SHIFT * (1f - editP)) * density).roundToInt(), 0) }
                if (selectable) SelectionCircle(isSelected, dark, circleModifier)
                else if (showMinus) {
                    val label = stringResource(if (deleteExpanded) android.R.string.cancel else R.string.blazeui_delete)
                    MinusCircle(dark, circleModifier.semantics { contentDescription = label }
                        .clickable(interaction, indication = null, role = Role.Button) { toggleExpand() })
                }
            }
        }
        }
    }
}

@Composable
private fun SelectionCircle(selected: Boolean, dark: Boolean, modifier: Modifier) {
    val blue = if (dark) Color(0, 145, 255) else Color(0, 136, 255)
    val ring = GlassListColors.tertiaryLabel(dark)
    Canvas(modifier.size(GlassListMetrics.EDIT_CONTROL_SIZE.dp)) {
        val r = GlassListMetrics.EDIT_CIRCLE * density / 2f
        if (selected) {
            drawCircle(blue, r, center)
            val d = 2f * r
            val check = Path().apply {
                moveTo(center.x - 0.22f * d, center.y + 0.01f * d)
                lineTo(center.x - 0.06f * d, center.y + 0.17f * d)
                lineTo(center.x + 0.23f * d, center.y - 0.16f * d)
            }
            drawPath(check, Color.White, style = Stroke(0.09f * d, cap = StrokeCap.Round, join = StrokeJoin.Round))
        } else {
            val w = GlassListMetrics.EDIT_RING * density
            drawCircle(ring, r - w / 2f, center, style = Stroke(w))
        }
    }
}

@Composable
private fun MinusCircle(dark: Boolean, modifier: Modifier) {
    Canvas(modifier.size(GlassListMetrics.EDIT_CONTROL_SIZE.dp)) {
        val r = GlassListMetrics.EDIT_CIRCLE * density / 2f
        drawCircle(GlassListColors.red(dark), r, center)
        val w = GlassListMetrics.EDIT_MINUS_WIDTH * density
        val h = GlassListMetrics.EDIT_MINUS_HEIGHT * density
        drawRoundRect(Color.White, topLeft = Offset(center.x - w / 2f, center.y - h / 2f), size = Size(w, h),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2f))
    }
}

@Composable
private fun EditDragHandle(dark: Boolean, progress: Float, modifier: Modifier = Modifier) {
    Canvas(modifier.width((GlassListMetrics.EDIT_HANDLE_FRAME_WIDTH * progress).dp)
        .height(GlassListMetrics.EDIT_HANDLE_FRAME_HEIGHT.dp)) {
        val line = GlassListMetrics.EDIT_HANDLE_WIDTH * density
        val right = size.width - 3.5f * density
        val stroke = GlassListMetrics.EDIT_MINUS_HEIGHT * density
        val ys = listOf(-GlassListMetrics.EDIT_HANDLE_LINE_GAP, 0f, GlassListMetrics.EDIT_HANDLE_LINE_GAP)
        for (dy in ys) {
            val y = center.y + dy * density
            drawLine(GlassListColors.tertiaryLabel(dark), Offset(right - line, y), Offset(right, y), stroke,
                cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.EditDeleteButton(buttonSize: SwipeButtonSize, dark: Boolean, deleteTitle: String, onClick: () -> Unit) {
    val red = GlassListColors.red(dark)
    val symbol = BlazeSymbol.Trash.filled.vector
    Column(
        Modifier.align(Alignment.CenterEnd).padding(end = IosSwipeActions.PADDING.dp).width(buttonSize.width.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.width(buttonSize.width.dp).height(buttonSize.capsuleHeight.dp)
                .drawBehind { drawRoundRect(red, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)) }
                .then(if (buttonSize.kind != SwipeButtonKind.Inline) Modifier.semantics {
                    contentDescription = deleteTitle
                } else Modifier)
                .clickable(role = Role.Button) { onClick() },
            contentAlignment = Alignment.Center,
        ) {
            if (buttonSize.kind == SwipeButtonKind.Inline) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (symbol != null) {
                        Canvas(Modifier.size(INLINE_SYMBOL_BOX.dp)) { drawImageSymbol(symbol, center, size.minDimension, Color.White) }
                        Spacer(Modifier.width(IosSwipeActions.INLINE_IMAGE_PADDING.dp))
                    }
                    CompositionLocalProvider(LocalBlazeContentColor provides Color.White) {
                        BlazeText(deleteTitle, style = BlazeTextStyle.Footnote, lineLimit = 1)
                    }
                }
            } else if (symbol != null) {
                Canvas(Modifier.size(GlassListMetrics.ACTION_SYMBOL_BOX.dp).offset(y = (-1).dp)) {
                    drawImageSymbol(symbol, center, size.minDimension, Color.White)
                }
            }
        }
        if (buttonSize.kind != SwipeButtonKind.Inline) {
            Spacer(Modifier.height(IosSwipeActions.TITLE_GAP.dp))
            CompositionLocalProvider(LocalBlazeContentColor provides GlassListColors.secondaryLabel(dark)) {
                BlazeText(deleteTitle, style = BlazeTextStyle.Footnote, lineLimit = 1)
            }
        }
    }
}

@Composable
internal fun Chevron(color: Color) {
    Canvas(Modifier.size(GlassListMetrics.CHEVRON_WIDTH.dp, GlassListMetrics.CHEVRON_HEIGHT.dp)) {
        val s = GlassListMetrics.CHEVRON_STROKE * density
        val h = s / 2f
        val path = Path().apply {
            moveTo(h, h); lineTo(size.width - h, size.height / 2f); lineTo(h, size.height - h)
        }
        drawPath(path, color, style = Stroke(s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

internal class SwipeTrack {
    var side = 0
    var start = 0f
    var translation = 0f
    var adjust = 0f
    var confirmed by mutableStateOf(false)
    var jump: kotlinx.coroutines.Job? = null
}

internal class SwipeContainer {
    var coordinates: LayoutCoordinates? = null
    val width: Int? get() = coordinates?.takeIf { it.isAttached }?.size?.width
}

internal val LocalSwipeContainer = staticCompositionLocalOf<SwipeContainer?> { null }

private fun swipeHaptic(view: android.view.View, confirm: Boolean) {
    val type = if (android.os.Build.VERSION.SDK_INT >= 34) {
        if (confirm) android.view.HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
        else android.view.HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE
    } else if (confirm) android.view.HapticFeedbackConstants.CONTEXT_CLICK else android.view.HapticFeedbackConstants.CLOCK_TICK
    view.performHapticFeedback(type)
}

private const val CONFIRMED_SYMBOL_INSET = 16f

private const val INLINE_SYMBOL_BOX = GlassListMetrics.ACTION_SYMBOL_BOX * IosSwipeActions.INLINE_SYMBOL / GlassListMetrics.ACTION_SYMBOL

@Composable
private fun SwipeActionButtons(spec: GlassListRowSpec, offset: Animatable<Float, *>, width: () -> Int, height: () -> Int,
    trailingSize: () -> SwipeButtonSize, leadingSize: () -> SwipeButtonSize, confirmed: Boolean, dark: Boolean,
    run: (BlazeSwipeAction) -> Unit) {
    val density = LocalDensity.current.density
    val o = offset.value
    if (abs(o) < 0.5f) return
    val widthPx = width()
    val heightPx = height()
    if (widthPx == 0) return
    val trailing = o < 0f
    val actions = if (trailing) spec.trailing else spec.leading
    if (actions.isEmpty()) return
    val buttons = if (trailing) trailingSize() else leadingSize()
    val rowWidth = widthPx / density
    val rowHeight = heightPx / density
    val shown = abs(o) / density
    actions.forEachIndexed { i, action ->
        val place = IosSwipeActions.place(i, actions.size, buttons.width, shown, spec.allowsFullSwipe)
        if (place.scale <= 0f) return@forEachIndexed
        val mid = if (trailing) rowWidth - place.centerFromEdge else place.centerFromEdge
        val tint = action.tint ?: if (action.role == BlazeActionRole.Destructive) GlassListColors.red(dark) else GlassListColors.gray()
        val symbol = action.symbol?.filled?.vector
        Column(
            Modifier.offset((mid - place.width / 2f).dp, 0.dp).width(place.width.dp).height(rowHeight.dp)
                .graphicsLayer { scaleX = place.scale; scaleY = place.scale; alpha = place.alpha },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val armed = confirmed && i == 0 && action.role == BlazeActionRole.Destructive
            Box(
                Modifier.width(place.width.dp).height(buttons.capsuleHeight.dp)
                    .drawBehind { drawRoundRect(tint, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)) }
                    .clickable { run(action) }
                    .then(if (armed) Modifier.padding(horizontal = CONFIRMED_SYMBOL_INSET.dp) else Modifier),
                contentAlignment = if (!armed) Alignment.Center else if (trailing) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                if (buttons.kind == SwipeButtonKind.Inline) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (symbol != null) {
                            Canvas(Modifier.size(INLINE_SYMBOL_BOX.dp)) { drawImageSymbol(symbol, center, size.minDimension, Color.White) }
                            Spacer(Modifier.width(IosSwipeActions.INLINE_IMAGE_PADDING.dp))
                        }
                        CompositionLocalProvider(LocalBlazeContentColor provides Color.White) {
                            BlazeText(action.title, style = BlazeTextStyle.Footnote, lineLimit = 1)
                        }
                    }
                } else if (symbol != null) {
                    Canvas(Modifier.size(GlassListMetrics.ACTION_SYMBOL_BOX.dp).offset(y = (-1).dp)) {
                        drawImageSymbol(symbol, center, size.minDimension, Color.White)
                    }
                }
            }
            if (buttons.kind != SwipeButtonKind.Inline) {
                Spacer(Modifier.height(IosSwipeActions.TITLE_GAP.dp))
                CompositionLocalProvider(LocalBlazeContentColor provides
                    if (armed) Color.Transparent else GlassListColors.secondaryLabel(dark)) {
                    BlazeText(action.title, style = BlazeTextStyle.Footnote, lineLimit = 1)
                }
            }
        }
    }
}

internal class GlassContinuousShape(private val top: Float, private val bottom: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(continuousRectPath(size, top * density.density, bottom * density.density))
}

private const val SUPER = 1.5286649465560913

internal fun supercircleDistance(ax: Double, ay: Double, hx: Double, hy: Double, r: Double, avgRy: Double): Double {
    fun sat(x: Double) = x.coerceIn(0.0, 1.0)
    fun mix(a: Double, b: Double, t: Double) = a + (b - a) * t
    val mixX = sat((SUPER - hx / r) * 1.891557216644287)
    val mixY = sat((SUPER - hy / avgRy) * 1.891557216644287)
    val bigR = r * SUPER
    val rEff = mix(bigR, r, max(mixX, mixY))
    val qx = ax - hx + rEff; val qy = ay - hy + rEff
    val ux = max((ax - hx + bigR) / bigR, 0.0); val uy = max((ay - hy + bigR) / bigR, 0.0)
    val len = hypot(ux, uy)
    val umax = max(ux, uy)
    val t = if (umax > 0.0) sat(min(ux, uy) / umax) else 0.0
    val poly = (((-0.9260540009 * t + 3.1560099125) * t - 3.6412200928) * t + 1.2680300474) * t + 0.2685309947
    val sc = len + 1.0 - 1.0 / (1.0 - t * t * sat(len) * poly)
    val circ = hypot(max(ux * SUPER - 0.5286650062, 0.0), max(uy * SUPER - 0.5286650062, 0.0)) * 0.6541655660 + 0.3458344340
    val mx = mix(sc, circ, mixX); val my = mix(sc, circ, mixY)
    val sDir = if (uy > ux) 1.0 else -1.0
    val wDir = sat(0.5 - sDir + sDir * t)
    return min(max(qx, qy), 0.0) + bigR * (mix(mx, my, wDir) - 1.0)
}

internal fun continuousCorner(size: Size, r: Float, topR: Float, bottomR: Float): List<Pair<Double, Double>> {
    val hx = size.width / 2.0; val hy = size.height / 2.0
    if (r <= 0f) return listOf(hx to hy)
    val avg = max((topR + bottomR) / 2.0, 0.0001)
    val steps = 16
    val reach = min(r * SUPER, min(hx, hy))
    val ox = hx - reach; val oy = hy - reach
    return (0..steps).map { i ->
        val a = Math.PI / 2.0 * i / steps
        val dx = cos(a); val dy = sin(a)
        var lo = 0.0; var hi = reach * 2.0
        repeat(28) {
            val mid = (lo + hi) / 2.0
            if (supercircleDistance(ox + dx * mid, oy + dy * mid, hx, hy, r.toDouble(), avg) < 0.0) lo = mid else hi = mid
        }
        (ox + dx * lo) to (oy + dy * lo)
    }
}

internal fun continuousRectPath(size: Size, topR: Float, bottomR: Float): Path {
    val hx = size.width / 2.0; val hy = size.height / 2.0
    val cx = hx.toFloat(); val cy = hy.toFloat()
    val top = continuousCorner(size, topR, topR, bottomR); val bot = continuousCorner(size, bottomR, topR, bottomR)
    return Path().apply {
        top.asReversed().forEachIndexed { i, (x, y) -> val px = cx + x.toFloat(); val py = cy - y.toFloat()
            if (i == 0) moveTo(px, py) else lineTo(px, py) }
        bot.forEach { (x, y) -> lineTo(cx + x.toFloat(), cy + y.toFloat()) }
        bot.asReversed().forEach { (x, y) -> lineTo(cx - x.toFloat(), cy + y.toFloat()) }
        top.forEach { (x, y) -> lineTo(cx - x.toFloat(), cy - y.toFloat()) }
        close()
    }
}

/**
 * Swift's `remove`: removes the elements at [offsets], as a [BlazeSectionScope.ForEach]'s `onDelete` hands them over.
 * Named `removeAt` beside Kotlin's `removeAt(index)`, as Kotlin's own `remove(element)` would take the call for a list
 * whose elements are themselves sets.
 */
fun <T> MutableList<T>.removeAt(offsets: Set<Int>) {
    offsets.sortedDescending().forEach { removeAt(it) }
}

/**
 * Swift's `move(fromOffsets:toOffset)`: moves the elements at [fromOffsets], in their order, to stand before the
 * element that was at [toOffset] (the end for [size]), as a [BlazeSectionScope.ForEach]'s `onMove` hands them over.
 */
fun <T> MutableList<T>.move(fromOffsets: Set<Int>, toOffset: Int) {
    val sorted = fromOffsets.sorted()
    val moving = sorted.map { this[it] }
    val insertAt = toOffset - sorted.count { it < toOffset }
    sorted.asReversed().forEach { removeAt(it) }
    addAll(insertAt.coerceIn(0, size), moving)
}

internal fun forEachMove(from: Int, to: Int): Int? = when {
    to == from -> null
    to > from -> to + 1
    else -> to
}
