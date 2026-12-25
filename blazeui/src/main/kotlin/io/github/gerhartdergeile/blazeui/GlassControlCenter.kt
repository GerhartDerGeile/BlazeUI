package io.github.gerhartdergeile.blazeui

import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.view.WindowInsetsController
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.round
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Size of a control in a [BlazeControlCenter]: one cell; two cells wide with its title; a square of two by two cells with
 * its title below; the whole width with its title, as the iPhone's connectivity page.
 */
enum class BlazeControlCenterSize(internal val columns: Int, internal val rows: Int) { Small(1, 1), Medium(2, 1), Large(2, 2), Wide(4, 1) }

internal val LocalControlCenterVisible = compositionLocalOf { true }

private val LocalControlEpoch = compositionLocalOf { 0L }

private class RetainedControlContent {
    var scope: BlazeControlCenterScope? = null
    var own: List<ControlPage> = emptyList()
    var pages: List<ControlPage> = emptyList()
    var wasShown: Boolean = false
}

/**
 * A control panel with glass controls on a grid over the blurred, darkened screen, shown while
 * [isPresented]. The controls find their places themselves, row by row in a grid of four columns; a [BlazeControlCenterScope.group]
 * opens into rows of its own on a long press, a [BlazeControlCenterScope.slider] into a large one on a tap. A tap beside the
 * controls, a swipe up or the system's back asks to close it ([onDismissRequest]). With several [BlazeControlCenterScope.page]s
 * a swipe turns them, their symbols stand at the right edge, and only a swipe from the bottom edge closes.
 *
 * Symbols move by themselves when their control is switched, as the iOS do. The line above the controls shows the
 * phone's own state (network, battery, alarm …) unless the app sets its own ([BlazeControlCenterScope.status]).
 *
 * With [onPresentRequest] a finger pulls it open from the top right edge, as on the iPhone, and the controls follow the
 * finger; without it only [isPresented] opens it.
 *
 * With a [customization] people arrange it themselves, as on the iPhone: the "+" at the top left or holding a free place
 * starts it, then controls are moved, removed and made larger or smaller, and their arrangement is kept.
 *
 * ```
 * BlazeControlCenter(isPresented = open, onDismissRequest = { open = false }) {
 *     group("Connectivity") {
 *         toggle("Wi-Fi", BlazeSymbol.Wifi, isOn = wifi, onChange = { wifi = it })
 *         …
 *     }
 *     slider("Brightness", BlazeSymbol.SunMaxFill, value = brightness, onValueChange = { brightness = it })
 *     button("Code Scanner", BlazeSymbol.QrcodeViewfinder) { scan() }
 * }
 * ```
 *
 * [BlazeControlCenterScope.button] and [BlazeControlCenterScope.toggle] follow those. It needs a [BlazeUI] host like
 * every presentation and covers it.
 */
@Composable
fun BlazeControlCenter(isPresented: Boolean, onDismissRequest: () -> Unit, onPresentRequest: (() -> Unit)? = null,
    customization: BlazeControlCenterCustomization? = null, state: BlazeControlCenterState = rememberBlazeControlCenterState(),
    content: BlazeControlCenterScope.() -> Unit) {
    val core = state.core
    val present by rememberUpdatedState(onPresentRequest)
    val dismiss by rememberUpdatedState(onDismissRequest)
    val presented by rememberUpdatedState(isPresented)
    core.Run()
    LaunchedEffect(isPresented) { core.goTo(isPresented) }
    LaunchedEffect(core) {
        while (true) {
            val open = snapshotFlow { core.decided }.filterNotNull().first()
            core.decided = null
            if (open != presented) { if (open) present?.invoke() else dismiss() }
            repeat(2) { withFrameNanos { } }
            if (core.decided == null) core.goTo(presented)
        }
    }
    val host = LocalGlassPresentationHost.current
    val pulls = onPresentRequest != null
    DisposableEffect(host, pulls, core) {
        if (pulls) host?.topPull = core
        onDispose { if (host?.topPull === core) host.topPull = null }
    }
    val countdowns = remember { ControlCountdowns() }
    LaunchedEffect(countdowns) { countdowns.run() }
    val tileShaders = remember(core) { ControlShaderPool() }
    val shown = core.shown
    var mounted by remember(core) { mutableStateOf(false) }
    var showEpoch by remember(core) { mutableLongStateOf(0L) }
    val retained = remember(core) { RetainedControlContent() }
    if (shown && !retained.wasShown) {
        showEpoch++
    }
    retained.wasShown = shown
    if (shown) mounted = true
    if (!mounted) {
        SideEffect {
            state.hasDetailHandler = null
            state.collapseHandler = null
            state.resetDetailsHandler = null
        }
        return
    }
    val editing = remember(customization) { customization?.let { ControlEditing(it) } }
    if (customization != null && !isPresented) SideEffect { customization.isEditing = false; customization.isGalleryOpen = false }
    val kept = remember { mutableListOf<KeptControls>() }
    if (shown || retained.scope == null) {
        val scope = BlazeControlCenterScope().apply(content)
        scope.identify()
        val own = scope.allPages(stringResource(R.string.blazeui_control_favourites))
        val pages = editing.arranged(own, scope.galleries).mapIndexed { i, page ->
            if (i == kept.size) kept += KeptControls()
            ControlPage(page.title, page.symbol, kept[i].update(page.items), page.id, page.places)
        }
        retained.scope = scope
        retained.own = own
        retained.pages = pages
    }
    val scope = retained.scope!!
    val own = retained.own
    val pages = retained.pages
    HostedPresentation {
        BlockHostedBackground(blocked = shown)
        RegisterPresenting(shown)
        CompositionLocalProvider(
            LocalControlCountdowns provides countdowns,
            LocalTileShaders provides tileShaders,
            LocalControlCenterVisible provides shown,
            LocalControlEpoch provides showEpoch,
        ) {
            ControlCenterScreen(state, core, scope, pages, own, editing, interactive = isPresented && shown, onDismissRequest = onDismissRequest)
        }
    }
}

@Composable
private fun ControlEditing?.arranged(pages: List<ControlPage>, galleries: List<ControlGallerySection>): List<ControlPage> {
    if (this == null) return pages
    val layout = customization.layout
    val titles = List((layout?.size ?: pages.size) + 1) { stringResource(R.string.blazeui_control_page, it + 1) }
    val arranged = if (layout == null) pages else ControlLayouts.arranged(layout, pages, galleries.flatMap { it.items }, { titles[it] to ControlPageDots.filled }, empty = active)
    if (!active) return arranged
    val id = generateSequence(1) { it + 1 }.map { "+$it" }.first { id -> arranged.none { it.id == id } && pages.none { it.id == id } }
    return arranged + ControlPage(titles[arranged.size.coerceAtMost(titles.lastIndex)], ControlPageDots.empty, emptyList(), id, emptyList())
}

/**
 * The controls of one page of a [BlazeControlCenter], in order. A [BlazeControlCenterCustomization] knows a control by its
 * title; give it an `id` if the title changes, with the language for example.
 */
open class BlazeControlPageScope internal constructor() {
    internal val items = mutableListOf<ControlItem>()
    private fun add(id: String?, item: ControlItem) { items += item.also { it.id = id.orEmpty() } }

    /**
     * A [BlazeControlCenterSize.Small] one turns white while on and shows its [symbol] in [tint]; a medium one shows
     * the symbol on a circle of [tint], its [title] and below it [value] (by default "On" or "Off"; empty for no
     * second line). [enabled] `false` is SwiftUI's `.disabled(true)`. A long press opens the [menu], if there is one,
     * or the steps of a [level], such as the flashlight's brightness; where the title shows, a tap on the text opens
     * the menu as well. [paused] see [BlazeControlGroupScope.toggle].
     */
    fun toggle(title: String, symbol: BlazeSymbol, isOn: Boolean, onChange: (Boolean) -> Unit,
        size: BlazeControlCenterSize = BlazeControlCenterSize.Small, tint: Color = ControlBlue, value: String? = null, enabled: Boolean = true,
        paused: Boolean = false, level: BlazeControlLevel? = null, countdown: Int = 0, id: String? = null,
        onLongPress: (() -> Unit)? = null, onMenuOpenChange: ((Boolean) -> Unit)? = null,
        card: (BlazeControlCardScope.() -> Unit)? = null, menu: (BlazeActionsScope.() -> Unit)? = null) {
        add(id, ControlItem.Control(title, symbol, isOn, value, tint, enabled, size, isIdle = paused && !isOn, level = level, menu = menu,
            countdown = countdown.coerceAtLeast(0), card = card?.let { BlazeControlCardScope().apply(it) },
            onLongPress = onLongPress, onMenuOpenChange = onMenuOpenChange) { onChange(!isOn) })
    }

    /** A long press opens the [menu] or the [card], if there is one, or runs [onLongPress]; see [toggle]. */
    fun button(title: String, symbol: BlazeSymbol, size: BlazeControlCenterSize = BlazeControlCenterSize.Small, value: String? = null,
        enabled: Boolean = true, id: String? = null, onLongPress: (() -> Unit)? = null, onMenuOpenChange: ((Boolean) -> Unit)? = null,
        card: (BlazeControlCardScope.() -> Unit)? = null, menu: (BlazeActionsScope.() -> Unit)? = null, action: () -> Unit) {
        add(id, ControlItem.Control(title, symbol, null, value, Color.White, enabled, size, menu = menu, card = card?.let { BlazeControlCardScope().apply(it) },
            onLongPress = onLongPress, onMenuOpenChange = onMenuOpenChange, action = action))
    }

    /**
     * An upright slider over two rows, such as brightness and volume; [value] runs from 0 to 1. It stretches when pulled
     * beyond its end, and a tap or a long press opens it large in the middle of the screen. The controls of [content] stand
     * below the open slider as round buttons, such as dark mode below the brightness. Optional [onEditingChanged] reports
     * drag start (`true`) and release (`false`), as SwiftUI's `Slider`.
     */
    fun slider(title: String, symbol: BlazeSymbol, value: Float, onValueChange: (Float) -> Unit, tint: Color = Color.White,
        id: String? = null, onEditingChanged: ((Boolean) -> Unit)? = null, content: BlazeControlGroupScope.() -> Unit = {}) {
        add(id, ControlItem.Slider(title, symbol, value.coerceIn(0f, 1f), tint, BlazeControlGroupScope().apply(content).items,
            onEditingChanged = onEditingChanged, onChange = onValueChange))
    }

    /**
     * A wide control with several choices, such as the iPhone's focus. A tap opens them as a list of glass rows; the control
     * itself shows the [title] and [symbol] of the choice that is on, or its own.
     */
    fun menu(title: String, symbol: BlazeSymbol, id: String? = null, onOpenChange: ((Boolean) -> Unit)? = null, content: BlazeControlMenuScope.() -> Unit) {
        val menu = BlazeControlMenuScope().apply(content)
        add(id, ControlItem.Menu(title, symbol, menu.choices, menu.buttons, onOpenChange))
    }

    /**
     * Several controls in one square of two by two cells, as the iPhone's connectivity controls: the first three as large
     * circles, the next three small. A long press opens the group into rows with titles; [large] shows those at once over
     * eight rows, as on the iPhone's connectivity page.
     */
    fun group(title: String, large: Boolean = false, id: String? = null, onOpenChange: ((Boolean) -> Unit)? = null, content: BlazeControlGroupScope.() -> Unit) {
        add(id, ControlItem.Group(title, BlazeControlGroupScope().apply(content).items, large, onOpenChange))
    }

    /**
     * What is playing: cover, title, artist and buttons in a square of two by two cells. A long press opens it with the
     * position in the track, the times and the volume; [large] shows that at once, as on the iPhone's music page. What the
     * buttons and sliders do is in [controls]; without a [playing] the tile is empty, as when nothing plays.
     */
    fun nowPlaying(playing: BlazeNowPlaying?, title: String = "Now Playing", large: Boolean = false, id: String? = null, controls: BlazeMediaControlsScope.() -> Unit) {
        add(id, ControlItem.Media(title, playing, large, BlazeMediaControlsScope().apply(controls)))
    }

    /** A glass tile of [columns] by [rows] cells with the app's own [content]. */
    fun module(title: String, columns: Int = 2, rows: Int = 2, id: String? = null, content: @Composable BoxScope.() -> Unit) {
        require(columns in 1..ControlGrid.COLUMNS && rows >= 1) { "a module is 1 to ${ControlGrid.COLUMNS} columns wide and at least 1 row high" }
        add(id, ControlItem.Module(title, columns, rows, content))
    }
}

/**
 * What a [BlazeControlCenter] shows. The controls written directly into it make its first page; every [page] adds one below.
 */
class BlazeControlCenterScope internal constructor() : BlazeControlPageScope() {
    internal var leading: ControlItem.Control? = null
    internal var trailing: ControlItem.Control? = null
    internal var status: (@Composable RowScope.() -> Unit)? = null
    private val added = mutableListOf<ControlPage>()

    internal fun allPages(first: String): List<ControlPage> =
        (if (items.isEmpty() && added.isNotEmpty()) emptyList() else listOf(ControlPage(first, BlazeSymbol.HeartFill, items, id = ""))) + added

    internal fun identify() {
        val seen = HashMap<String, Int>()
        for (item in items + added.flatMap { it.items } + galleries.flatMap { it.items }) {
            val name = item.id.ifEmpty { item.title }
            val n = (seen[name] ?: 0) + 1
            seen[name] = n
            item.id = if (n == 1) name else "$name ($n)"
        }
    }

    internal val galleries = mutableListOf<ControlGallerySection>()

    /**
     * Controls that stand on no page at first and only in the gallery, from which people add them while editing; needs a
     * [BlazeControlCenterCustomization]. With a [title] they stand below it and the [symbol], else at the top. The controls
     * of the pages are in the gallery by themselves.
     */
    fun gallery(title: String? = null, symbol: BlazeSymbol? = null, content: BlazeControlPageScope.() -> Unit) {
        galleries += ControlGallerySection(title, symbol, BlazeControlPageScope().apply(content).items)
    }

    /** Another page of controls below the ones before; its [symbol] stands at the right edge. A swipe or a tap on it goes there. */
    fun page(title: String, symbol: BlazeSymbol, id: String = title, content: BlazeControlPageScope.() -> Unit) {
        added += ControlPage(title, symbol, BlazeControlPageScope().apply(content).items, id)
    }

    /** The small round button at the top left, where the iPhone edits the controls. */
    fun leadingButton(title: String, symbol: BlazeSymbol, action: () -> Unit) {
        leading = ControlItem.Control(title, symbol, null, null, Color.White, true, BlazeControlCenterSize.Small, action = action)
    }

    /** The small round button at the top right, where the iPhone turns off. */
    fun trailingButton(title: String, symbol: BlazeSymbol, action: () -> Unit) {
        trailing = ControlItem.Control(title, symbol, null, null, Color.White, true, BlazeControlCenterSize.Small, action = action)
    }

    /**
     * Replaces the line above the controls; its first element stands left, its last right. Without it the line shows the
     * phone's own state, see [BlazeControlCenterStatus].
     */
    fun status(content: @Composable RowScope.() -> Unit) { status = content }
}

internal class ControlPage(val title: String, val symbol: BlazeSymbol, val items: List<ControlItem>, val id: String = title, places: List<ControlGrid.Place>? = null) {
    val places: List<ControlGrid.Place> by lazy(LazyThreadSafetyMode.NONE) { places ?: ControlGrid.place(items.map { it.cells }) }
}

/**
 * Steps a [BlazeControlCenterScope.toggle] can be set to on a long press, such as the brightness of a flashlight: [steps]
 * besides off, [value] from 0 (off) to 1.
 */
class BlazeControlLevel(val value: Float, val steps: Int = 4, val onEditingChanged: ((Boolean) -> Unit)? = null, val onValueChange: (Float) -> Unit)

/** The controls of a [BlazeControlCenterScope.group]. */
class BlazeControlGroupScope internal constructor() {
    internal val items = mutableListOf<ControlItem.Control>()

    /**
     * A switch; see [BlazeControlCenterScope.toggle]. With a [menu] the open group shows small arrows behind the [value], and
     * a tap on the text or a long press opens it over the control, such as the list of networks; the circle still switches.
     * [paused] is a switch that is off only for now, as Wi-Fi switched off in the iPhone's Control Center: white with a dark
     * symbol.
     */
    fun toggle(title: String, symbol: BlazeSymbol, isOn: Boolean, onChange: (Boolean) -> Unit, tint: Color = ControlBlue,
        value: String? = null, enabled: Boolean = true, paused: Boolean = false, onLongPress: (() -> Unit)? = null,
        onMenuOpenChange: ((Boolean) -> Unit)? = null, menu: (BlazeActionsScope.() -> Unit)? = null) {
        items += ControlItem.Control(title, symbol, isOn, value, tint, enabled, BlazeControlCenterSize.Medium, isIdle = paused && !isOn,
            menu = menu, onLongPress = onLongPress, onMenuOpenChange = onMenuOpenChange) { onChange(!isOn) }
    }

    /** A button; see [BlazeControlCenterScope.button]. */
    fun button(title: String, symbol: BlazeSymbol, value: String? = null, enabled: Boolean = true,
        onLongPress: (() -> Unit)? = null, action: () -> Unit) {
        items += ControlItem.Control(title, symbol, null, value, Color.White, enabled, BlazeControlCenterSize.Medium, onLongPress = onLongPress, action = action)
    }
}

/** The choices of a [BlazeControlCenterScope.menu]. */
class BlazeControlMenuScope internal constructor() {
    internal val choices = mutableListOf<ControlItem.Control>()
    internal val buttons = mutableListOf<ControlItem.Control>()

    /**
     * A row that turns white while [isOn], with its [symbol] in [tint]; [subtitle] explains it while it is off. The app decides
     * in [onChange] whether another choice goes off. [onOptions] adds the "…" at the end of the row.
     */
    fun choice(title: String, isOn: Boolean, onChange: (Boolean) -> Unit, symbol: BlazeSymbol? = null, subtitle: String? = null,
        tint: Color = ControlBlue, onOptions: (() -> Unit)? = null) {
        choices += ControlItem.Control(title, symbol, isOn, subtitle, tint, true, BlazeControlCenterSize.Medium, onOptions) { onChange(!isOn) }
    }

    /** A round button below the list, such as "New Focus". */
    fun button(title: String, symbol: BlazeSymbol, action: () -> Unit) {
        buttons += ControlItem.Control(title, symbol, null, null, Color.White, true, BlazeControlCenterSize.Small, action = action)
    }
}

internal val ControlBlue = Color(0xFF0091FF)

internal sealed class ControlItem(cells: Pair<Int, Int>) {
    abstract val title: String
    var id = ""
    var cells = cells
    open val sizes: List<Pair<Int, Int>> get() = listOf(cells)
    abstract fun twin(): ControlItem
    protected fun <T : ControlItem> T.like(o: ControlItem): T = also { it.id = o.id; it.cells = o.cells }

    class Control(override val title: String, val symbol: BlazeSymbol?, val isOn: Boolean?, val value: String?, val tint: Color,
        val enabled: Boolean, size: BlazeControlCenterSize, var options: (() -> Unit)? = null, val isIdle: Boolean = false,
        var level: BlazeControlLevel? = null, var menu: (BlazeActionsScope.() -> Unit)? = null, val countdown: Int = 0, var card: BlazeControlCardScope? = null,
        var onLongPress: (() -> Unit)? = null, var onMenuOpenChange: ((Boolean) -> Unit)? = null, var action: () -> Unit) : ControlItem(size.columns to size.rows) {
        private val size = size
        override val sizes get() = listOf(1 to 1, 2 to 1, 2 to 2) + if (size == BlazeControlCenterSize.Wide) listOf(4 to 1) else emptyList()
        override fun twin() = Control(title, symbol, isOn, value, tint, enabled, size, options, isIdle, level, menu, countdown, card, onLongPress, onMenuOpenChange, action)
        fun looksLike(o: Control) = title == o.title && symbol == o.symbol && isOn == o.isOn && value == o.value && tint == o.tint && countdown == o.countdown &&
            enabled == o.enabled && isIdle == o.isIdle && cells == o.cells && (options == null) == (o.options == null) &&
            (menu == null) == (o.menu == null) && (onLongPress == null) == (o.onLongPress == null) &&
            (card?.let { c -> o.card?.let(c::looksLike) == true } ?: (o.card == null)) && level?.value == o.level?.value && level?.steps == o.level?.steps
    }
    class Slider(override val title: String, val symbol: BlazeSymbol, val value: Float, val tint: Color, val buttons: List<Control>,
        val steps: Int = 0, var onEditingChanged: ((Boolean) -> Unit)? = null, var onChange: (Float) -> Unit) : ControlItem(1 to 2) {
        override fun twin() = Slider(title, symbol, value, tint, buttons, steps, onEditingChanged, onChange)
        fun with(o: Slider, buttons: List<Control>) = Slider(o.title, o.symbol, o.value, o.tint, buttons, o.steps, o.onEditingChanged, o.onChange).like(o)
    }
    class Media(override val title: String, val playing: BlazeNowPlaying?, large: Boolean, var controls: BlazeMediaControlsScope) : ControlItem(if (large) 4 to 6 else 2 to 2) {
        val large get() = cells.second >= 4
        override val sizes get() = listOf(2 to 2, 4 to 1, 4 to 2, 4 to 4, 4 to 6, 4 to 8)
        override fun twin() = Media(title, playing, large, controls).also { it.cells = cells }
    }
    class Menu(override val title: String, val symbol: BlazeSymbol, val choices: List<Control>, val buttons: List<Control>, var onOpenChange: ((Boolean) -> Unit)? = null) : ControlItem(2 to 1) {
        override val sizes get() = listOf(1 to 1, 2 to 1, 2 to 2)
        override fun twin() = Menu(title, symbol, choices, buttons, onOpenChange)
        fun with(o: Menu, choices: List<Control>, buttons: List<Control>) = Menu(o.title, o.symbol, choices, buttons, o.onOpenChange).like(o)
        val chosen get() = choices.firstOrNull { it.isOn == true }
    }
    class Group(override val title: String, val controls: List<Control>, large: Boolean = false, var onOpenChange: ((Boolean) -> Unit)? = null) : ControlItem(if (large) 4 to 8 else 2 to 2) {
        val large get() = cells.first == 4
        override val sizes get() = listOf(2 to 2, 4 to 4, 4 to 6, 4 to 8)
        override fun twin() = Group(title, controls, large, onOpenChange)
        fun with(o: Group, controls: List<Control>) = Group(o.title, controls, o.large, o.onOpenChange).like(o)
    }
    class Module(override val title: String, columns: Int, rows: Int, val content: @Composable BoxScope.() -> Unit) : ControlItem(columns to rows) {
        override fun twin() = Module(title, cells.first, cells.second, content)
    }
}

internal class KeptControls {
    private var items = emptyList<ControlItem>()

    fun update(new: List<ControlItem>): List<ControlItem> {
        val next = new.mapIndexed { i, item -> keep(items.getOrNull(i), item) }
        if (next.size != items.size || next.indices.any { next[it] !== items[it] }) items = next
        return items
    }

    private fun keep(old: ControlItem?, new: ControlItem): ControlItem = when {
        old == null || old.id != new.id || old.cells != new.cells -> new
        old is ControlItem.Control && new is ControlItem.Control && old.looksLike(new) -> old.also {
            it.action = new.action; it.options = new.options; it.menu = new.menu; it.level = new.level
            it.card = new.card; it.onLongPress = new.onLongPress; it.onMenuOpenChange = new.onMenuOpenChange
        }
        old is ControlItem.Slider && new is ControlItem.Slider && old.title == new.title && old.symbol == new.symbol &&
            old.tint == new.tint && old.buttons.size == new.buttons.size -> {
            val buttons = keep(old.buttons, new.buttons)
            if (buttons === old.buttons && old.value == new.value) old.also { it.onChange = new.onChange; it.onEditingChanged = new.onEditingChanged }
            else new.with(new, buttons)
        }
        old is ControlItem.Menu && new is ControlItem.Menu && old.title == new.title && old.symbol == new.symbol -> {
            val choices = keep(old.choices, new.choices); val buttons = keep(old.buttons, new.buttons)
            if (choices === old.choices && buttons === old.buttons) old.also { it.onOpenChange = new.onOpenChange } else new.with(new, choices, buttons)
        }
        old is ControlItem.Media && new is ControlItem.Media && old.title == new.title && old.large == new.large && old.playing == new.playing &&
            old.controls.looksLike(new.controls) -> old.also { it.controls = new.controls }
        old is ControlItem.Module && new is ControlItem.Module && old.title == new.title && old.cells == new.cells && old.content === new.content -> old
        old is ControlItem.Group && new is ControlItem.Group && old.title == new.title -> {
            val controls = keep(old.controls, new.controls)
            if (controls === old.controls) old.also { it.onOpenChange = new.onOpenChange } else new.with(new, controls)
        }
        else -> new
    }

    private fun keep(old: List<ControlItem.Control>, new: List<ControlItem.Control>): List<ControlItem.Control> {
        val next = new.mapIndexed { i, c -> keep(old.getOrNull(i), c) as ControlItem.Control }
        return if (next.size == old.size && next.indices.all { next[it] === old[it] }) old else next
    }
}

internal object ControlGrid {
    const val COLUMNS = 4
    const val CELL = 67f
    const val STEP = 82.3333f
    const val WIDTH = CELL + 3 * STEP
    const val TOP = 83f
    const val ROWS = 8

    data class Place(val column: Int, val row: Int, val columns: Int, val rows: Int)

    fun lowered(places: List<Place>): Float = places.singleOrNull()?.takeIf { it.row == 0 && it.rows in 3..<ROWS }?.let { (ROWS - it.rows) * STEP / 2f } ?: 0f

    fun shown(places: List<Place>, items: List<ControlItem>): List<Place> =
        if (items.size == 1 && (items[0] as? ControlItem.Media)?.cells == (4 to 6)) places.map { it.copy(rows = 7) } else places

    const val WIDE_COLUMNS = 8
    const val WIDE_ROWS = 4
    const val WIDE_WIDTH = CELL + 7 * STEP
    const val WIDE_HEIGHT = CELL + 3 * STEP
    const val WIDE_LOWER = 7f

    fun wide(sizes: List<Pair<Int, Int>>): List<Place> = turned(place(sizes))

    fun turned(tall: List<Place>): List<Place> {
        if (tall.size == 1 && tall[0].rows > WIDE_ROWS) return listOf(Place(0, 0, WIDE_COLUMNS, WIDE_ROWS))
        if (tall.none { it.row < WIDE_ROWS && it.row + it.rows > WIDE_ROWS } && tall.all { it.row + it.rows <= ROWS })
            return tall.map { if (it.row < WIDE_ROWS) it else it.copy(column = it.column + COLUMNS, row = it.row - WIDE_ROWS) }
        return tall.indices.map { i -> Place(if (i % 8 < WIDE_ROWS) 0 else COLUMNS, i % WIDE_ROWS + 8 * (i / 8) / 2, COLUMNS, 1) }
    }

    fun place(sizes: List<Pair<Int, Int>>): List<Place> {
        val taken = HashSet<Pair<Int, Int>>()
        return sizes.map { (w, h) ->
            var row = 0
            while (true) {
                val column = (0..COLUMNS - w).firstOrNull { c -> (0 until w).all { x -> (0 until h).all { y -> (c + x to row + y) !in taken } } }
                if (column != null) {
                    for (x in 0 until w) for (y in 0 until h) taken += column + x to row + y
                    return@map Place(column, row, w, h)
                }
                row++
            }
            @Suppress("UNREACHABLE_CODE") error("unreachable")
        }
    }

    fun frame(p: Place): Rect = Rect(Offset(p.column * STEP, p.row * STEP),
        Size(CELL + (p.columns - 1) * STEP, CELL + (p.rows - 1) * STEP))

    fun expanded(count: Int, wide: Boolean = false): List<Rect> {
        if (wide) return (0 until count).map { i -> Rect(Offset(if (i < WIDE_ROWS) 0f else COLUMNS * STEP, (i % WIDE_ROWS) * STEP), Size(WIDTH, CELL)) }
        val frames = ArrayList<Rect>(count)
        var y = 0f; var i = 0
        while (i < count) {
            if (i == 0 || i >= 5 || i == count - 1) { frames += Rect(0f, y, WIDTH, y + CELL); y += STEP; i++ }
            else {
                val side = CELL + STEP
                for (x in listOf(0f, 2 * STEP)) frames += Rect(x, y, x + side, y + side)
                y += 2 * STEP; i += 2
            }
        }
        return frames
    }

    fun group(count: Int, rows: Int): List<Rect> {
        if (rows >= 8) return expanded(count)
        fun half(i: Int, row: Int) = Rect(Offset(if (i % 2 == 0) 0f else 2 * STEP, row * STEP), Size(CELL + STEP, CELL))
        if (rows < 6) return (0 until count).map { half(it, it / 2) }
        val side = CELL + STEP
        return (0 until count).map { i -> when (i) {
            0 -> half(0, 0)
            in 1..4 -> Rect(Offset(if (i % 2 == 1) 0f else 2 * STEP, (1 + (i - 1) / 2 * 2) * STEP), Size(side, side))
            5 -> half(1, 0)
            else -> half(i, 5 + (i - 6) / 2)
        } }
    }

    fun radius(width: Float, height: Float): Float = minOf(width, height).let { if (it <= CELL * 1.5f) it / 2f else minOf(it, CELL + STEP) * 0.2f }
}

internal object GlassControlCenterMotion {
    class Spring(val damping: Double, val response: Double) {
        companion object {
            fun of(stiffness: Double, damping: Double) = Spring(damping / (2 * kotlin.math.sqrt(stiffness)), 2 * PI / kotlin.math.sqrt(stiffness))
        }
    }
    val expand = Spring.of(471.938, 36.931)
    val collapse = Spring.of(695.967, 52.762)
}

internal class ControlSpring(private val opening: GlassControlCenterMotion.Spring, private val closingSpring: GlassControlCenterMotion.Spring) {
    private val track = GlassSpringTrack(0.0)
    var closing = false
        private set
    var turnedAt = 0.0
        private set
    var openedAt = 0.0
        private set
    var atLeast = 0.0
    fun open(now: Double) { turnedAt = track.value(now); openedAt = now; closing = false; track.animate(now, 1.0, opening.damping, opening.response) }
    fun close(now: Double) { turnedAt = track.value(now); closing = true; track.animate(now, 0.0, closingSpring.damping, closingSpring.response) }
    fun value(now: Double) = track.value(now)
    fun settled(now: Double) = track.settled(now) && (closing || now - openedAt > atLeast)
}

private val BEHIND_MATRIX = floatArrayOf(
    0.391f, -0.029f, -0.003f, 0.04f, -0.008f, 0.371f, -0.003f, 0.04f, -0.009f, -0.029f, 0.397f, 0.04f)
private const val BEHIND_BLUR = 8f
private const val BEHIND_SCALE = 0.5f
private const val BEHIND_STEPS = 192
private const val ARRIVED_WEIGHT = 1f - 0.5f / BEHIND_STEPS

private val PLAIN_VEIL = Color(0.28f / 0.325f, 0.28f / 0.325f, 0.28f / 0.325f)
private const val PLAIN_ALPHA = 0.325f

internal val BUTTON_MATRIX = floatArrayOf(
    1.3937f, -0.3576f, -0.0361f, 0.12f, -0.1063f, 1.1424f, -0.0361f, 0.12f, -0.1063f, -0.3576f, 1.4639f, 0.12f)

internal val HIGHLIGHT_MATRIX = floatArrayOf(
    0.266f, -0.215f, -0.022f, 0.97f, -0.064f, 0.115f, -0.022f, 0.97f, -0.064f, -0.215f, 0.308f, 0.97f)

private const val SLIDER_FILL_ALPHA = 1f

private fun androidMatrix(m: FloatArray, weight: Float = 1f) = FloatArray(20) { i ->
    val row = i / 5; val column = i % 5
    val identity = if (row == column) 1f else 0f
    if (row == 3) identity else {
        val target = when (column) { 3 -> 0f; 4 -> m[row * 4 + 3] * 255f; else -> m[row * 4 + column] }
        identity + (target - identity) * weight
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ControlCenterScreen(controller: BlazeControlCenterState, state: ControlCenterState, scope: BlazeControlCenterScope, pages: List<ControlPage>, own: List<ControlPage>, editing: ControlEditing?, interactive: Boolean,
    onDismissRequest: () -> Unit) {
    val host = requireGlassBackdrop(LocalGlassBackdrop.current)
    val visible = LocalControlCenterVisible.current
    val showEpoch = LocalControlEpoch.current
    val behind = rememberGlassBackdrop().keptAsPicture()
    val halfBehind = rememberGraphicsLayer()
    val halfWay = rememberGraphicsLayer()
    val density = LocalDensity.current
    var open by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var shown by remember { mutableStateOf<Pair<Int, String>?>(null) }
    val item = shown?.let { (page, title) -> pages.getOrNull(page)?.items?.firstOrNull { it.id == title } }
    val menus = remember { ControlMenus() }
    LaunchedEffect(visible) {
        if (!visible) {
            menus.expanded = false
            open = null
            shown = null
            editing?.gallery = false
            editing?.customization?.isEditing = false
        }
    }
    val expansion = remember { ControlSpring(GlassControlCenterMotion.expand, GlassControlCenterMotion.collapse) }
    val clock = rememberPresentationClock(visible && open != null, expansion::open, expansion::close, warmUp = true, settled = expansion::settled)
    expansion.atLeast = if (item is ControlItem.Menu) MENU_SECONDS else 0.0
    val expanded: () -> Float = { if (clock.shown) expansion.value(clock.now).toFloat() else 0f }
    val view = LocalView.current
    val page = if (clock.shown) rememberGlassBackdrop().keptAsPicture() else null
    val all = if (menus.onScreen) rememberGlassBackdrop().keptAsPicture() else null
    val currentOpenItem by rememberUpdatedState(open?.let { (p, id) -> pages.getOrNull(p)?.items?.firstOrNull { it.id == id } })
    DisposableEffect(open) {
        val opened = currentOpenItem
        when (opened) {
            is ControlItem.Group -> opened.onOpenChange?.invoke(true)
            is ControlItem.Menu -> opened.onOpenChange?.invoke(true)
            is ControlItem.Control -> opened.card?.openChange?.invoke(true)
            else -> Unit
        }
        onDispose {
            when (opened) {
                is ControlItem.Group -> opened.onOpenChange?.invoke(false)
                is ControlItem.Menu -> opened.onOpenChange?.invoke(false)
                is ControlItem.Control -> opened.card?.openChange?.invoke(false)
                else -> Unit
            }
        }
    }
    SideEffect {
        controller.hasDetailHandler = { visible && (menus.expanded || open != null || editing?.gallery == true || editing?.active == true) }
        controller.collapseHandler = {
            when {
                !visible -> false
                menus.expanded -> { menus.expanded = false; true }
                open != null -> { open = null; true }
                editing?.gallery == true -> { editing.gallery = false; true }
                editing?.active == true -> { editing.customization.isEditing = false; true }
                else -> false
            }
        }
        controller.resetDetailsHandler = {
            menus.expanded = false
            open = null
            shown = null
            editing?.gallery = false
            editing?.customization?.isEditing = false
        }
    }
    val closeOneLevel by rememberUpdatedState { if (interactive && !controller.collapseDetail()) onDismissRequest() }
    GlassBackHandler(visible) { closeOneLevel() }
    if (LocalGlassManageSystemBars.current && visible) {
        val covers by remember { derivedStateOf { state.frame.weight > 0.5f } }
        AdaptSystemBars(dark = covers)
    }

    val homeGesture by rememberUpdatedState(WindowInsets.mandatorySystemGestures.getBottom(density).toFloat())
    val canPan by rememberUpdatedState(visible && interactive && !clock.shown && editing?.busy != true)
    val canSwipeEdge by rememberUpdatedState(visible && interactive && editing?.busy != true && editing?.gallery != true)
    val inactiveSurface = if (interactive || !visible) Modifier else Modifier.hideCoveredContent(true).pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .then(if (!visible) Modifier.drawWithContent {}.clearAndSetSemantics {} else Modifier)
            .then(inactiveSurface)
            .then(if (visible && editing?.active == true) Modifier.pointerInput(editing) {
                awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); editing.touch() } }
            } else Modifier)
            .then(if (visible) Modifier.pointerInput(state) {
                controlEdgeSwipe({ homeGesture }, { canSwipeEdge }) { closeOneLevel() }
            }.pointerInput(state) {
                controlCenterPan(state, header = { it.y < state.headerEnd * this.density }) { canPan }
            } else Modifier)
    ) {
        val screenHeight = maxHeight.value; val screenWidth = maxWidth.value
        val wide = maxWidth > maxHeight && maxWidth.value >= ControlGrid.WIDE_WIDTH + 2 * 47f
        val gridWidth = if (wide) ControlGrid.WIDE_WIDTH else ControlGrid.WIDTH
        val left = (maxWidth.value - gridWidth) / 2f
        val floor = screenHeight - with(density) { (WindowInsets.navigationBarsIgnoringVisibility.getBottom(this).toDp().value - 34f).coerceAtLeast(0f) }
        val inset = with(density) { WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.displayCutout).getTop(this).toDp().value }
        val gridTop = if (wide) (screenHeight - ControlGrid.WIDE_HEIGHT) / 2f + ControlGrid.WIDE_LOWER else inset + ControlGrid.TOP
        val sideInset = with(density) { WindowInsets.navigationBarsIgnoringVisibility.union(WindowInsets.displayCutout).getRight(this, LocalLayoutDirection.current).toDp().value }
        val edge = if (wide) maxWidth.value - maxOf(sideInset, 47f) else maxWidth.value
        SideEffect {
            state.symbols = if (pages.size > 1) ControlScrub.zone(pages.size, left + gridWidth, screenWidth, screenHeight) else null
            state.headerEnd = controlHeaderEnd(inset, gridTop); state.pages(pages.size, screenHeight); state.pull.reach = if (wide) ControlCenterPull.WIDE_RUBBER else ControlCenterPull.RUBBER
        }
        val upright = pages.map { it.places }
        val edits = editing?.active == true
        val places = remember(pages, upright, wide, edits) { if (wide) upright.map(ControlGrid::turned) else if (edits) upright else upright.mapIndexed { i, p -> ControlGrid.shown(p, pages[i].items) } }
        val frames = remember(places, edits) { places.map { page -> (if (wide || edits) 0f else ControlGrid.lowered(page)).let { y -> page.map { ControlGrid.frame(it).translate(0f, y) } } } }
        state.editing = edits
        if (editing != null) { state.editable = true; state.plain = { editing.plain } }
        val canEdit = editing != null && interactive && !wide
        if (edits && wide) LaunchedEffect(Unit) { editing.customization.isEditing = false }
        val editTop = inset + ControlEditMotion.TOP
        if (editing != null) {
            editing.Run(state)
            SideEffect { editing.pages = pages; editing.origin = Offset(left, editTop); editing.height = floor }
        }
        val rise: () -> Float = { if (editing == null) 0f else editing.rise * (editTop - gridTop) }
        state.rise = rise
        val startEditing = { view.performHapticFeedback(LIGHT_IMPACT); editing!!.customization.isEditing = true }
        val arriving = Modifier.fillMaxSize().graphicsLayer {
            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            val f = state.frame
            alpha = f.opacity
            scaleX = f.pageScaleX; scaleY = f.pageScaleY
            translationY = f.offset * f.pageScaleY * this.density
        }
        val halfBlurEffects = remember(density.density) { arrayOfNulls<androidx.compose.ui.graphics.RenderEffect>(BEHIND_STEPS + 1) }
        fun buildEffect(w: Float, d: Float, scale: Float, cache: Array<androidx.compose.ui.graphics.RenderEffect?>): androidx.compose.ui.graphics.RenderEffect {
            val step = (w.coerceIn(0f, 1f) * BEHIND_STEPS).roundToInt().coerceIn(0, BEHIND_STEPS)
            return cache[step] ?: run {
                val frac = step / BEHIND_STEPS.toFloat()
                val colors = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(androidMatrix(BEHIND_MATRIX, frac)))
                val r = (BEHIND_BLUR * frac * d * scale - 0.5f) / 0.57735026f
                (if (r <= 0f) colors else RenderEffect.createChainEffect(colors,
                    RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP))).asComposeRenderEffect().also { cache[step] = it }
            }
        }
        val halfBehindKey = remember { LayerKey() }
        val halfWayKey = remember { LayerKey() }
        fun drawWeighted(scope: DrawScope, w: Float, epoch: Long, halfLayer: GraphicsLayer, halfKey: LayerKey) = with(scope) {
            if (size.width <= 0f || size.height <= 0f) return@with
            val step = (w.coerceIn(0f, 1f) * BEHIND_STEPS).roundToInt().coerceIn(0, BEHIND_STEPS)
            if (step == 0) { drawHostWithGlass(host); return@with }
            val moved = host.hosted.moved.intValue
            val glasses = host.hosted.glass.size
            val hw = kotlin.math.ceil(size.width * BEHIND_SCALE).toInt().coerceAtLeast(1)
            val hh = kotlin.math.ceil(size.height * BEHIND_SCALE).toInt().coerceAtLeast(1)
            if (halfKey.changes(step, IntSize(hw, hh), moved, glasses, epoch)) {
                halfLayer.renderEffect = buildEffect(w, this.density, BEHIND_SCALE, halfBlurEffects)
                halfLayer.record(Density(this.density, fontScale), layoutDirection, IntSize(hw, hh)) {
                    scale(BEHIND_SCALE, BEHIND_SCALE, Offset.Zero) { drawHostWithGlass(host) }
                }
            }
            scale(size.width / hw.toFloat(), size.height / hh.toFloat(), Offset.Zero) { drawLayer(halfLayer) }
        }
        val currentEpoch by rememberUpdatedState(showEpoch)
        val screenBehind = remember(host, halfBlurEffects, halfBehind) {
            Modifier.fillMaxSize().drawBehind {
                drawWeighted(this, 1f, currentEpoch, halfBehind, halfBehindKey)
            }
        }
        val screenOnTheWay = remember(host, halfBlurEffects, halfWay) {
            Modifier.fillMaxSize().drawBehind {
                drawWeighted(this, state.frame.weight, currentEpoch, halfWay, halfWayKey)
            }
        }
        val arrived by remember { derivedStateOf { state.frame.weight >= ARRIVED_WEIGHT } }
        val behindHost = remember(behind) { Modifier.fillMaxSize().graphicsLayer {}.recordedOnce(behind, { arrived }, { currentEpoch }) }
        val pageHost = remember(page) { page?.let { Modifier.recordedOnce(it) } ?: Modifier }
        val allHost = remember(all) { all?.let { Modifier.recordedOnce(it) } ?: Modifier }
        CompositionLocalProvider(LocalBlazeDark provides true, LocalBlazeContentColor provides Color.White) {
            Box(Modifier.fillMaxSize().then(if (menus.onScreen && all != null) allHost else Modifier)) {
            Box(Modifier.fillMaxSize().then(if (clock.shown && page != null) pageHost else Modifier)) {
                if (visible && !arrived) Box(screenOnTheWay)
                val behindTouch = if (visible) Modifier.pointerInput(interactive, canEdit) {
                    detectTapGestures(onLongPress = if (canEdit) { _ -> startEditing() } else null) { if (interactive) onDismissRequest() }
                } else Modifier
                Box(behindHost.then(behindTouch)) { Box(screenBehind) }
                CompositionLocalProvider(LocalGlassBackdrop provides behind, LocalControlMenus provides menus, LocalControlBadges provides if (editing != null) rememberControlBadges() else null) {
                    val away by remember { derivedStateOf { menus.onScreen && expanded() >= 1f } }
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = (1f - expanded()).coerceIn(0f, 1f) }.drawWithContent { if (!away) drawContent() }) {
                        Box(arriving) {
                            pages.forEachIndexed { p, page ->
                                var prepared by remember(p) { mutableStateOf(false) }
                                val inSight by remember(p, screenHeight) {
                                    derivedStateOf { kotlin.math.abs(state.frame.page - p * screenHeight) < screenHeight }
                                }
                                if (!prepared && visible) LaunchedEffect(p, state, visible) {
                                    snapshotFlow {
                                        visible && controller.isSettledOpen && kotlin.math.abs(state.currentPage - p) == 1
                                    }.first { it }
                                    prepared = true
                                }
                                if (prepared || edits || inSight) key(p) {
                                    if (!prepared) SideEffect { prepared = true }
                                    ControlPageView(page, p, state, places[p], frames[p], screenHeight, Offset(left, gridTop), editing, rise,
                                        hidden = shown?.takeIf { it.first == p && clock.shown }?.second) { title -> shown = p to title; open = p to title }
                                }
                            }
                        }
                        ControlCenterHeader(scope, state, left, gridWidth, inset, wide, editing, if (canEdit) startEditing else null)
                        if (editing != null && edits) {
                            val touches = androidx.compose.runtime.rememberCoroutineScope()
                            Box(Modifier.fillMaxSize().pointerInput(editing, state) { with(editing) { touches(state, touches) { view.performHapticFeedback(LIGHT_IMPACT) } } })
                            ControlAddButton(Offset(screenWidth / 2f, minOf(editTop + 690.3f, floor - 20f)), { editing.rise * state.frame.opacity }) { editing.gallery = true }
                        }
                        if (pages.size > 1) ControlPageIndicator(pages, state, screenHeight, x = (left + gridWidth + edge) / 2f, start = left + gridWidth)
                        editing?.held?.let { held -> pages.firstNotNullOfOrNull { p -> p.items.firstOrNull { it.id == held.key } }?.let { HeldControl(it, held, editing, state) } }
                    }
                }
            }
            val (on, at) = shown?.let { (p, title) -> p to (pages.getOrNull(p)?.items?.indexOfFirst { it.id == title } ?: -1) } ?: (0 to -1)
            if (clock.shown && at >= 0 && page != null) CompositionLocalProvider(LocalGlassBackdrop provides page, LocalControlMenus provides menus) {
                Box(arriving) {
                    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { open = null } })
                    val f = frames[on][at]
                    val from = f.translate(Offset(left, gridTop))
                    val openSlider = if (wide) WIDE_SLIDER else OPEN_SLIDER
                    val slider = Rect(Offset(left + (gridWidth - openSlider.width) / 2f, (screenHeight - openSlider.height) / 2f), openSlider)
                    val whole = Rect(Offset(left, (screenHeight - ControlGrid.WIDE_HEIGHT) / 2f), Size(gridWidth, ControlGrid.WIDE_HEIGHT))
                    when (item) {
                        is ControlItem.Group -> ExpandedGroup(item, from,
                            to = if (wide) whole else Rect(left, inset + 53f, left + ControlGrid.WIDTH, maxOf(screenHeight - inset - 53f, inset + 53f + f.height)),
                            progress = expanded, spring = expansion, wide = wide)
                        is ControlItem.Slider -> ExpandedSlider(item, from, slider, progress = expanded, room = screenHeight, floor = floor, wide = wide)
                        is ControlItem.Control -> item.card?.let { card ->
                            val beside = card.text != null || card.toggles.isNotEmpty()
                            val room = if (wide) ControlGrid.WIDE_HEIGHT else screenHeight - 2 * (inset + 53f)
                            val count = if (card.choices.isEmpty() && card.loadingText != null) 1 else card.choices.size
                            val size = Size(ControlCardLayout.WIDTH, ControlCardLayout.height(count, beside, card.footer != null, room))
                            ExpandedCard(item, card, state.press, from, Rect(Offset(left + (gridWidth - size.width) / 2f, (screenHeight - size.height) / 2f), size),
                                ControlCardLayout.list(count, beside, card.footer != null, room), inset, Size(screenWidth, screenHeight), floor, wide, expanded, expansion)
                        } ?: item.level?.let { level ->
                            ExpandedSlider(ControlItem.Slider(item.title, item.symbol ?: BlazeSymbol.FlashlightOffFill, if (item.isOn == false) 0f else level.value, item.tint, emptyList(),
                                level.steps, level.onEditingChanged) { v -> level.onValueChange(v) }, from, slider, progress = expanded, room = screenHeight, floor = floor, wide = wide)
                        }
                        is ControlItem.Menu -> ExpandedMenu(item, from, left, gridWidth, screenHeight, floor, inset, wide, expanded, expansion) { clock.now }
                        is ControlItem.Media -> ExpandedMedia(item, from, if (wide) whole else Rect(Offset(left, (screenHeight - MEDIA_HEIGHT) / 2f), Size(ControlGrid.WIDTH, MEDIA_HEIGHT)), expanded)
                        else -> Unit
                    }
                }
            }
            }
            if (all != null) menus.Shown(all)
            if (editing != null && (edits || editing.gallery)) ControlGallery(editing.gallery, { editing.gallery = false }, own, scope.galleries, editing.shown()) { editing.add(it, state) }
        }
    }
}

internal class ControlMenu(val anchor: BlazeAnchor, val side: GlassMenuSide, val content: () -> (BlazeActionsScope.() -> Unit)?, val onOpenChange: () -> ((Boolean) -> Unit)?, val tile: ControlMenuTile?, val face: @Composable () -> Unit)

@Composable
internal fun ReportsOpen(what: Any, isOpen: Boolean, onOpenChange: () -> ((Boolean) -> Unit)?) {
    val change by rememberUpdatedState(onOpenChange)
    DisposableEffect(what, isOpen) {
        if (isOpen) change()?.invoke(true)
        onDispose { if (isOpen) change()?.invoke(false) }
    }
}

@Stable
internal class ControlMenus {
    var expanded by mutableStateOf(false)
    private var shown by mutableStateOf<ControlMenu?>(null)
    val onScreen get() = expanded || shown?.anchor?.hidden == true
    fun open(menu: ControlMenu) { shown = menu; expanded = true }

    @Composable
    fun Shown(backdrop: GlassBackdrop) {
        val menu = shown ?: return
        ReportsOpen(menu, expanded) { menu.onOpenChange() }
        key(menu) {
            val upwards = menu.anchor.boundsIn(backdrop.coordinates)?.let { it.center.y > backdrop.size.height / 2f } == true
            val rows = controlMenuRows(actionsOf(menu.content() ?: {}), upwards)
            CompositionLocalProvider(LocalMenuActions provides { rows.getOrNull(it) }) {
                BlazeMenu(expanded, { expanded = false }, menu.anchor, rows.map { it.title }, { rows[it].onClick() }, menu.side, Modifier, backdrop, dark = true,
                    itemModifier = { rows[it].modifier }, itemRole = { rows[it].role }, itemSymbol = { rows[it].symbol }, label = menu.face)
            }
        }
    }
}

internal fun controlMenuRows(rows: List<BlazeAlertAction>, upwards: Boolean): List<BlazeAlertAction> {
    if (!upwards) return rows
    val divided = rows.map { it.divided }
    return rows.onEachIndexed { i, row -> row.divided = divided.getOrElse(i + 1) { false } }.reversed()
}

private val LIGHT_IMPACT: Int get() = if (android.os.Build.VERSION.SDK_INT >= 34) android.view.HapticFeedbackConstants.TOGGLE_ON else android.view.HapticFeedbackConstants.CONTEXT_CLICK

private val LocalControlMenus = staticCompositionLocalOf<ControlMenus?> { null }

@Composable
private fun ControlPageView(page: ControlPage, index: Int, state: ControlCenterState, places: List<ControlGrid.Place>, frames: List<Rect>, height: Float,
    origin: Offset, editing: ControlEditing?, rise: () -> Float, hidden: String?, onExpand: (String) -> Unit) {
    val space = remember { mutableStateOf<LayoutCoordinates?>(null) }
    val shift = remember(index, height) { derivedStateOf { (index * height - state.frame.page).let { way ->
        if (kotlin.math.abs(way) >= height) ControlPageMove.NONE else state.frame.scrub.let { ControlPageMove(way + rise() + it.shift * it.scale, it.scale, ControlPullMove.of(state.frame)) }
    } } }
    val seen by remember(index, height) { derivedStateOf { kotlin.math.abs(index * height - state.frame.page) < height } }
    val sights = remember { PageSights() }
    val pageEpoch = sights.epoch(LocalControlEpoch.current, seen)
    Box(Modifier.fillMaxSize().graphicsLayer {
        val way = index * height - state.frame.page
        val scrub = state.frame.scrub
        translationY = (way + rise() + scrub.shift * scrub.scale) * this.density
        scaleX = scrub.scale; scaleY = scrub.scale
        alpha = if (kotlin.math.abs(way) >= height) 0f else scrub.alpha
    }.drawWithContent { if (kotlin.math.abs(index * height - state.frame.page) < height) drawContent() }) {
        CompositionLocalProvider(LocalControlSpace provides space, LocalControlShift provides shift, LocalControlEpoch provides pageEpoch) {
            Box(Modifier.fillMaxSize().onGloballyPositioned { space.value = it }) {
                val inSight by remember(index, height) { derivedStateOf { kotlin.math.abs(index * height - state.frame.page) < height } }
                val active = editing?.active == true
                var taken by remember { mutableStateOf(active) }
                LaunchedEffect(active, inSight) { if (!inSight) delay(700L + 100L * index); taken = active }
                val current = inSight || taken == active
                val kept = remember { arrayOf(frames) }
                if (current) kept[0] = frames
                var soon by remember { mutableStateOf(false) }
                val moving = editing?.moving == true
                LaunchedEffect(moving) { if (moving) repeat(2) { withFrameNanos { } }; soon = moving }
                val marked = moving && soon && (inSight || taken)
                val plain: () -> Float = remember(editing) { { if (editing == null) 0f else if (inSight) editing.plain else if (taken) 1f else 0f } }
                CompositionLocalProvider(LocalControlPlain provides plain) {
                if (editing != null && marked) ControlEmptyCells(page, editing, origin)
                page.items.forEachIndexed { i, item ->
                    if (item.id != hidden) key(item.id) {
                        val f = kept[0].getOrElse(i) { frames[i] }
                        if (editing != null) EditableControl(item, page, i, state, places[i].row, f.translate(origin), editing, marked) { onExpand(item.id) }
                        else Box(Modifier.offset((origin.x + f.left).dp, (origin.y + f.top).dp).size(f.width.dp, f.height.dp)) {
                            ControlOfSize(item, state, places[i].row, f.size, null) { onExpand(item.id) }
                        }
                    }
                }
                }
            }
        }
    }
}

private class PageSights {
    private var seen = false
    private var count = 0L
    fun epoch(outer: Long, seen: Boolean): Long {
        if (seen && !this.seen) count++
        this.seen = seen
        return outer * 4096L + count
    }
}

@Composable
private fun EditableControl(item: ControlItem, page: ControlPage, index: Int, state: ControlCenterState, row: Int, frame: Rect, editing: ControlEditing, marked: Boolean, onExpand: () -> Unit) {
    val held = editing.held?.takeIf { it.key == item.id }
    val at = remember { ControlTileFrame(frame) }
    at.Run(frame, editing, item.id, still = held != null)
    if (marked) editing.marks(item.id).Run(editing, item.id, index)
    val size = at.size
    val goneAlpha: () -> Float = if (editing.moving) {
        val gone = animateFloatAsState(if (editing.removing == item.id) 1f else 0f, tween(ControlEditMotion.REMOVE_MS, easing = ControlEditMotion.ease), label = "remove")
        ({ gone.value })
    } else ({ 0f })
    Box(Modifier.zIndex(if (editing.stretched?.key == item.id) 1f else 0f).offset { at.topLeft.let { androidx.compose.ui.unit.IntOffset((it.x * density).roundToInt(), (it.y * density).roundToInt()) } }.size(size.width.dp, size.height.dp)
        .graphicsLayer { val g = goneAlpha(); if (g > 0f) { val s = 1f - 0.999f * g; scaleX = s; scaleY = s; alpha = 1f - g } }) {
        if (held == null) Box(Modifier.fillMaxSize().then(if (editing.active) Modifier.clearAndSetSemantics {} else Modifier)) {
            ControlOfSize(item, state, row, size, editing, onExpand)
        }
        if (marked && (held == null || held.landing)) ControlEditBadges(item, page, editing, size, at.border)
    }
}

@Composable
private fun HeldControl(item: ControlItem, held: ControlEditing.Held, editing: ControlEditing, state: ControlCenterState) {
    val space = remember { mutableStateOf<LayoutCoordinates?>(null) }
    val still = remember { mutableStateOf(ControlPageMove.NONE) }
    CompositionLocalProvider(LocalControlSpace provides space, LocalControlShift provides still) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { space.value = it }) {
            Box(Modifier.offset { androidx.compose.ui.unit.IntOffset((held.at.x * density).roundToInt(), (held.at.y * density).roundToInt()) }.size(held.size.width.dp, held.size.height.dp)
                .graphicsLayer { scaleX = held.scale.value; scaleY = held.scale.value }) {
                Box(Modifier.fillMaxSize().clearAndSetSemantics {}) { ControlOfSize(item, state, 0, held.size, editing) {} }
                if (!held.landing) ControlEditBadges(item, null, editing, held.size, held.size)
            }
        }
    }
}

@Composable
private fun ControlOfSize(item: ControlItem, state: ControlCenterState, row: Int, size: Size, editing: ControlEditing?, onExpand: () -> Unit) {
    val moving = editing?.moving == true
    val form = if (moving) ControlGrid.frame(ControlGrid.Place(0, 0, item.cells.first, item.cells.second)).size else size
    val resizing = editing?.stretched?.let { it.key == item.id && it.pulled } == true
    if (item !is ControlItem.Group) { ControlTile(item, state, row, size, Modifier.fillMaxSize(), form, resizing, onExpand); return }
    val change = rememberFormChange(item.large)
    if (change.shows(false)) Box(Modifier.fillMaxSize().graphicsLayer { alpha = change.weight(false) }) {
        ControlTile(item, state, row, size, Modifier.fillMaxSize(), form, false, onExpand)
    }
    if (change.shows(true)) Box(Modifier.fillMaxSize().graphicsLayer {
        alpha = change.weight(true)
        if (editing?.stretched?.key == item.id) { clip = true; shape = RoundedCornerShape(ControlGrid.radius(size.width, size.height) * density) }
    }) { GroupTiles(item, state, row, size, moving, small = change.before == false) }
}

@Composable
private fun GroupTiles(group: ControlItem.Group, state: ControlCenterState, row: Int, size: Size, moving: Boolean, small: Boolean) {
    val wide = size.width > ControlGrid.WIDTH * 1.5f
    val frames = remember(group.controls.size, group.cells, wide) { if (wide) ControlGrid.expanded(group.controls.size, wide = true) else ControlGrid.group(group.controls.size, group.cells.second) }
    group.controls.forEachIndexed { i, control ->
        key(control.title) {
            val f = frames[i]
            val at = remember { Animatable(if (small) Rect(f.left * 0.5f, f.top * 0.5f, f.right * 0.5f, f.bottom * 0.5f) else f, Rect.VectorConverter) }
            LaunchedEffect(f) { if (moving) at.animateTo(f, ControlEditMotion.move()) else at.snapTo(f) }
            val now = if (moving) at.value else f
            ControlTile(control, state, row + (f.top / ControlGrid.STEP).roundToInt(), now.size, Modifier.offset(now.left.dp, now.top.dp).size(now.width.dp, now.height.dp), f.size) {}
        }
    }
}

@Stable
private class FormChange<T>(first: T) {
    var now by mutableStateOf(first)
    var before by mutableStateOf<T?>(null)
    private var anim: Animatable<Float, *>? = null
    suspend fun animateToNew(target: T) {
        val a = anim ?: Animatable(0f).also { anim = it }
        a.snapTo(0f)
        before = now
        now = target
        a.animateTo(1f, tween(ControlEditMotion.FORM_MS, easing = ControlEditMotion.ease))
        before = null
    }
    fun shows(form: T) = form == now || form == before
    fun weight(form: T): Float {
        if (before == null) return 1f
        val p = anim?.value ?: 1f
        return if (form == now) p else 1f - p
    }
    fun modifier(form: T): Modifier = Modifier.graphicsLayer {
        val w = weight(form); alpha = w
        val r = if (form == now) (1f - w) * 4f * density else 0f
        renderEffect = if (r < 0.1f) null else androidx.compose.ui.graphics.BlurEffect(r, r, androidx.compose.ui.graphics.TileMode.Decal)
    }
}

@Composable
private fun <T> rememberFormChange(form: T): FormChange<T> {
    val change = remember { FormChange(form) }
    if (form != change.now || change.before != null) {
        LaunchedEffect(form) {
            if (form != change.now) change.animateToNew(form)
        }
    }
    return change
}

@Composable
private fun ControlPageIndicator(pages: List<ControlPage>, state: ControlCenterState, height: Float, x: Float, start: Float) {
    val current by remember(height) { derivedStateOf { (state.frame.page / height).roundToInt() } }
    val view = LocalView.current
    val zone = ControlScrub.zone(pages.size, start, start, height)
    val top = zone.top; val bottom = zone.bottom
    SideEffect { state.onSymbolTurn = { view.performHapticFeedback(SELECTION_TICK) } }
    Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha; alpha = state.frame.opacity }) {
        Box(Modifier.offset(start.dp, top.dp).fillMaxWidth().height((bottom - top).dp).pointerInput(pages.size, height) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                fun at(c: androidx.compose.ui.input.pointer.PointerInputChange) = (top + c.position.y / density).toDouble()
                state.touchSymbols(at(down))
                var moved = false
                var shown = current
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    c.consume()
                    if (!c.pressed) { state.releaseSymbols(at(c), tap = !moved); return@awaitEachGesture }
                    if ((c.position - down.position).getDistance() > CONTROL_PAN_SLOP * density) moved = true
                    state.moveOnSymbols(at(c))
                    val page = ControlScrub.pageAt(at(c), pages.size, height.toDouble())
                    if (moved && page != shown) { shown = page; view.performHapticFeedback(SELECTION_TICK) }
                }
                state.releaseSymbols(0.0, tap = false)
            }
        })
        pages.forEachIndexed { i, page ->
            val on by rememberControlFade(i == current)
            val y = ControlScrub.symbolY(i, pages.size, height.toDouble()).toFloat()
            Box(Modifier.offset((x - 19f).dp, (y - 24f).dp).size(38.dp, 48.dp).graphicsLayer {
                val s = state.frame.scrub.symbol(i)
                scaleX = s; scaleY = s; translationX = ControlScrub.symbolX(s) * this.density
            }.semantics { contentDescription = page.title; selected = i == current; role = Role.Tab; onClickAction { state.turnTo(i) } },
                contentAlignment = Alignment.Center) {
                ControlSymbol(page.symbol, 1f, Color.White, Modifier.graphicsLayer { alpha = 0.4f + 0.6f * on })
            }
        }
    }
}

private val OPEN_SLIDER = Size(140f, 370f)
private val WIDE_SLIDER = Size(140f, 330f)

private fun GlassBackdrop.keptAsPicture() = apply { layer.compositingStrategy = CompositingStrategy.Offscreen }

private fun Modifier.recordedOnce(backdrop: GlassBackdrop, visible: () -> Boolean = { true }, epoch: () -> Long = { 0L }): Modifier = this
    .onGloballyPositioned { backdrop.coordinates = it; backdrop.size = it.size }
    .drawWithContent {
        drawContent()
        if (visible()) drawLayer(backdrop.layer) else clipRect(0f, 0f, 0f, 0f) { drawLayer(backdrop.layer) }
    }
    .graphicsLayer {}
    .drawWithContent {
        epoch()
        recordContent(backdrop.layer)
    }

private class LayerKey {
    private var step = -1
    private var size = IntSize.Zero
    private var moved = -1
    private var glasses = -1
    private var epoch = Long.MIN_VALUE
    fun changes(step: Int, size: IntSize, moved: Int, glasses: Int, epoch: Long): Boolean {
        if (step == this.step && size == this.size && moved == this.moved && glasses == this.glasses && epoch == this.epoch) return false
        this.step = step; this.size = size; this.moved = moved; this.glasses = glasses; this.epoch = epoch
        return true
    }
}

@Composable
private fun AdaptSystemBars(dark: Boolean) {
    if (!LocalGlassManageSystemBars.current) return
    val view = LocalView.current
    val compact = isCompactHeight()
    if (view.isInEditMode) return
    if (dark) DisposableEffect(view) {
        val bars = view.windowInsetsController
        val mask = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        val before = bars?.systemBarsAppearance ?: 0
        bars?.setSystemBarsAppearance(0, mask)
        onDispose { bars?.setSystemBarsAppearance(before and mask, mask) }
    }
    if (!compact) DisposableEffect(view) {
        val bars = view.windowInsetsController
        bars?.hide(android.view.WindowInsets.Type.statusBars())
        onDispose { bars?.show(android.view.WindowInsets.Type.statusBars()) }
    }
}

@Composable
private fun ControlItem.Control.stateText(): String? =
    value ?: isOn?.let { stringResource(if (it) R.string.blazeui_control_on else R.string.blazeui_control_off) }

@Composable
private fun ControlCenterHeader(scope: BlazeControlCenterScope, state: ControlCenterState, left: Float, width: Float, inset: Float,
    wide: Boolean, editing: ControlEditing?, onEdit: (() -> Unit)?) {
    val lineTop = if (wide) 11f else inset + 35f
    Box(Modifier.fillMaxSize().graphicsLayer {
        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
        alpha = state.frame.opacity * state.frame.scrub.header * (editing?.header ?: 1f)
    }) {
        val edit = stringResource(R.string.blazeui_control_edit)
        val leading = scope.leading ?: if (onEdit == null) null else ControlItem.Control(edit, BlazeSymbol.Plus, null, null, Color.White, true, BlazeControlCenterSize.Small, action = onEdit)
        if (!wide && editing?.active != true) listOf(leading to left, scope.trailing to left + width - 29f).forEach { (control, x) ->
            if (control != null) Box(Modifier.offset(x.dp, (inset - 24f).coerceAtLeast(4f).dp).size(29.dp)
                .background(Color.White.copy(alpha = 0.2f), CircleShape)
                .clickable(role = Role.Button) { control.action() }.semantics { contentDescription = control.title },
                contentAlignment = Alignment.Center) { control.symbol?.let { ControlSymbol(it, 0.92f) } }
        }
        fun Modifier.riding() = graphicsLayer { translationY = state.frame.offset * this.density; scaleX = 1f + state.frame.kick; scaleY = scaleX }
        (scope.status ?: { BlazeControlCenterStatus() }).let { status ->
            CompositionLocalProvider(LocalGlassLineLimit provides 1) {
                Row(Modifier.offset((left + 8f).dp, lineTop.dp).width((width - 16f).dp).height(20.dp).riding(),
                    Arrangement.SpaceBetween, Alignment.CenterVertically, status)
            }
        }
    }
}

internal class ControlTileGlass(val renderer: GlassRenderer, val backdrop: GlassBackdrop,
    private val picture: GraphicsLayer,
    private val space: State<LayoutCoordinates?>?,
    private val shift: State<ControlPageMove>?) {
    private var pictured = Rect.Zero
    var epoch by mutableLongStateOf(0L)
    private var drawnEpoch = -1L
    var mixed: GraphicsLayer? = null
    private var ground by mutableStateOf(picture)
    private var fades = false
    var own: LayoutCoordinates? by mutableStateOf(null)
    var at by mutableStateOf(Rect.Zero)
    var radius: (Float, Float) -> Float = ControlGrid::radius
    private var side = 0f
    var clear = false
    var plain: () -> Float = { 0f }
    var rise: () -> Float = { 0f }
    var row = 0
    private val plainShape = ControlShape()
    var filled by mutableStateOf(false)
    var reserve: Size? = null
    private var pictureSize = IntSize.Zero
    private var inner: LayoutCoordinates? = null
    val placed: Modifier = Modifier
        .onGloballyPositioned {
            own = it
            val page = space?.value
            at = if (page != null && page.isAttached) page.localBoundingBoxOf(it, clipBounds = false) else it.boundsInWindow()
        }
    val drawn: Modifier = Modifier
        .onGloballyPositioned { inner = it }
        .drawBehind {
            val reach = reachPx(this)
            pictureSize = IntSize(maxOf(pictureSize.width, (maxOf(size.width, reserve?.width ?: 0f) + 2 * reach).toInt()),
                maxOf(pictureSize.height, (maxOf(size.height, reserve?.height ?: 0f) + 2 * reach).toInt()))
            val spot = spot(this)
            val flat = plain().coerceIn(0f, 1f)
            val mixed = mixed
            if (flat > 0f && mixed != null && spot != null) {
                fades = true
                val rest = spot.place.translate(0f, -rise() * density)
                if (flat < 1f && !near(pictured, rest)) {
                    picture.record(Density(density, fontScale), layoutDirection, pictureSize) { translate(reach - rest.left, reach - rest.top) { lens(this, rest, spot) } }
                    pictured = rest
                }
                if (filled) {
                    mixed.record(Density(density, fontScale), layoutDirection, pictureSize) { translate(reach, reach) { fading(this, spot, flat) } }
                    ground = mixed
                    show(this)
                } else fading(this, spot, flat)
                return@drawBehind
            }
            picture.alpha = 1f
            if (!fades || spot == null || !near(pictured, spot.place) || drawnEpoch != epoch) {
                picture.record(Density(density, fontScale), layoutDirection, pictureSize) { translate(reach, reach) { draw(this) } }
                pictured = spot?.place ?: Rect.Zero
                drawnEpoch = epoch
            }
            fades = false
            ground = picture
            show(this)
        }

    private fun near(a: Rect, b: Rect) = (a.topLeft - b.topLeft).getDistance() <= 1f && abs(a.width - b.width) < 0.5f && abs(a.height - b.height) < 0.5f

    private fun reachPx(scope: DrawScope) = (4f * scope.density).roundToInt().toFloat()

    fun still(scope: DrawScope) = show(scope)

    private fun show(scope: DrawScope) = with(scope) { val r = reachPx(this); translate(-r, -r) { drawLayer(ground) } }

    fun moves() { at; shift?.value }

    fun show(scope: DrawScope, from: LayoutCoordinates?) = with(scope) {
        at; shift?.value
        val self = inner ?: return@with
        if (from == null || !self.isAttached || !from.isAttached) return@with
        val o = self.localPositionOf(from, Offset.Zero)
        translate(-o.x, -o.y) { show(this) }
    }

    private var corners: Pair<Path, Path>? = null
    private fun plainCorners(outline: Path, size: Size): Path = corners?.takeIf { it.first === outline }?.second ?: Path().also {
        it.fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
        it.addRect(Rect(Offset.Zero, size).inflate(1f)); it.addPath(outline); corners = outline to it
    }

    private class Spot(val place: Rect, val size: Size, val corner: Float, val scale: Float, val pullX: Float, val pullY: Float) {
        val scaleX = scale * pullX
        val scaleY = scale * pullY
    }

    private fun spot(scope: DrawScope): Spot? = with(scope) {
        at
        val source = (if (space == null) backdrop.coordinates else space.value) ?: return null
        val self = own ?: return null
        if (!source.isAttached || !self.isAttached || backdrop.size == IntSize.Zero) return null
        val w = self.size.width.toFloat(); val h = self.size.height.toFloat()
        val move = shift?.value ?: ControlPageMove.NONE
        val s = move.scale
        val centre = Offset(source.size.width / 2f, source.size.height / 2f)
        fun moved(p: Offset) = centre + (p - centre) * s + Offset(0f, move.down * density)
        val pull = move.pull
        val at = Rect(source.localPositionOf(self, Offset.Zero), Size(w, h))
        val place = if (pull == null) Rect(moved(at.topLeft), at.size * s) else {
            val tile = pull.tile(at, row, density)
            pull.page(Rect(moved(tile.topLeft), tile.size * s), centre, density)
        }
        Spot(place, at.size, radius(w / density, h / density) * density, s, pull?.scaleX ?: 1f, pull?.scaleY ?: 1f)
    }

    private fun draw(scope: DrawScope) = with(scope) {
        val spot = spot(this) ?: return@with
        scale(1f / spot.scaleX, 1f / spot.scaleY, Offset.Zero) { translate(-spot.place.left, -spot.place.top) { lens(this, spot.place, spot) } }
    }

    private fun lens(scope: DrawScope, place: Rect, spot: Spot) = with(scope) {
        val size = spot.size
        val short = size.minDimension / density
        if (short < 1f) return@with
        if (short != side) {
            side = short
            if (clear) renderer.setMaterial(GlassProfile.clear(short), GlassOptics.clear(short))
            else renderer.setMaterial(GlassProfile.controlCenter(short), GlassOptics.controlCenter(short))
        }
        renderer.draw(this, backdrop.layer, place, spot.corner * spot.scale,
            backdropVersion = epoch,
            viewport = Size(backdrop.size.width.toFloat(), backdrop.size.height.toFloat()), shapeScaleX = spot.pullX, shapeScaleY = spot.pullY,
            reserve = reserve ?: if (spot.pullX != 1f || spot.pullY != 1f) size * 1.17f else if (spot.scale == 1f) null else size)
    }

    private fun fading(scope: DrawScope, spot: Spot, flat: Float) = with(scope) {
        val reach = reachPx(this)
        val place = spot.place
        scale(1f / spot.scaleX, 1f / spot.scaleY, Offset.Zero) { translate(-place.left, -place.top) {
            if (filled) clipRect(place.left, place.top, place.right, place.bottom) { drawLayer(backdrop.layer) }
            picture.alpha = maxOf(1f - flat, 0.002f)
            translate(place.left - reach, place.top - reach) { drawLayer(picture) }
        } }
        val outline = plainShape.of(spot.size, Size(spot.corner, 1f), density) { continuousRectPath(spot.size, spot.corner, spot.corner) }
        drawPath(outline, PLAIN_VEIL, alpha = PLAIN_ALPHA * flat)
        if (filled) drawPath(plainCorners(outline, spot.size), Color.Black, alpha = flat, blendMode = androidx.compose.ui.graphics.BlendMode.DstOut)
    }
}

internal data class ControlPageMove(val down: Float, val scale: Float, val pull: ControlPullMove? = null) { companion object { val NONE = ControlPageMove(0f, 1f) } }

internal data class ControlPullMove(private val down: Float, private val pageX: Float, private val pageY: Float,
    private val tileX: Float, private val tileY: Float, private val share: Float) {
    val scaleX get() = pageX * tileX
    val scaleY get() = pageY * tileY

    fun tile(at: Rect, row: Int, density: Float): Rect {
        val size = Size(at.width * tileX, at.height * tileY)
        return Rect(at.center - Offset(size.width / 2f, size.height / 2f), size).translate(0f, ControlPullFrame.spread(share, row) * density)
    }

    fun page(at: Rect, centre: Offset, density: Float) = Rect(
        Offset(centre.x + (at.left - centre.x) * pageX, centre.y + (at.top - centre.y + down * density) * pageY),
        Size(at.width * pageX, at.height * pageY))

    companion object {
        private const val SOFT = 8f

        fun of(f: ControlPullFrame): ControlPullMove? {
            if (!f.beyond || f.offset <= 0f) return null
            val part = (f.offset / SOFT).coerceAtMost(1f)
            fun soft(scale: Float) = 1f + (scale - 1f) * part
            return ControlPullMove(f.offset, soft(f.pageScaleX), soft(f.pageScaleY), soft(f.tileScaleX), soft(f.tileScaleY), f.share * part)
        }
    }
}

private val LocalControlPlain = staticCompositionLocalOf<(() -> Float)?> { null }
private val LocalControlSpace = staticCompositionLocalOf<State<LayoutCoordinates?>?> { null }
private val LocalControlShift = staticCompositionLocalOf<State<ControlPageMove>?> { null }
internal val LocalControlTile = staticCompositionLocalOf<ControlTileGlass?> { null }

internal class ControlShaderPool {
    private val free = mutableListOf<Pair<GlassShaderParts, android.graphics.RuntimeShader>>()
    fun take(key: GlassShaderParts): android.graphics.RuntimeShader? {
        val index = free.indexOfLast { it.first == key }
        return if (index < 0) null else free.removeAt(index).second
    }
    fun recycle(key: GlassShaderParts, shader: android.graphics.RuntimeShader) {
        if (free.size < 32) free.add(key to shader)
    }
}

private val LocalTileShaders = staticCompositionLocalOf<ControlShaderPool?> { null }

@Composable
internal fun rememberControlTileGlass(): ControlTileGlass {
    val backdrop = requireGlassBackdrop(LocalGlassBackdrop.current)
    val profile = remember { GlassProfile.controlCenter(ControlGrid.CELL) }
    val optics = remember { GlassOptics.controlCenter(ControlGrid.CELL) }
    val renderer = rememberGlassRenderer(profile, optics, 0, null)
    val pool = LocalTileShaders.current
    DisposableEffect(renderer, pool) {
        renderer.tileShaders = pool
        onDispose { renderer.releaseTileShaders() }
    }
    val space = LocalControlSpace.current
    val shift = LocalControlShift.current
    val picture = rememberGraphicsLayer()
    val epoch = LocalControlEpoch.current
    val glass = remember(renderer, backdrop, space, shift, picture) {
        picture.compositingStrategy = CompositingStrategy.Offscreen
        ControlTileGlass(renderer, backdrop, picture, space, shift)
    }
    SideEffect { glass.epoch = epoch }
    return glass
}

internal fun Modifier.controlGlass(tile: ControlTileGlass): Modifier = this.then(tile.placed).then(tile.drawn)

private fun filterPaint(matrix: FloatArray, alpha: Float = 1f) =
    Paint().also { it.alpha = alpha; it.asFrameworkPaint().colorFilter = ColorMatrixColorFilter(androidMatrix(matrix)) }

private fun DrawScope.drawFiltered(path: Path, paint: Paint, glass: DrawScope.() -> Unit) {
    if (path.isEmpty) return
    clipPath(path) { drawIntoCanvas { it.saveLayer(path.getBounds(), paint); glass(); it.restore() } }
}

internal fun Modifier.controlFill(matrix: FloatArray, alpha: Float = 1f, shape: DrawScope.() -> Path): Modifier = composed {
    val tile = LocalControlTile.current ?: return@composed this
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val filter = remember(matrix) { ColorFilter.colorMatrix(ColorMatrix(androidMatrix(matrix))) }
    val path by rememberUpdatedState(shape)
    androidx.compose.runtime.SideEffect { tile.filled = true }
    this then remember(tile, filter, alpha) {
        Modifier.onGloballyPositioned { own = it }.drawWithCache {
            val layer = obtainGraphicsLayer().apply {
                compositingStrategy = CompositingStrategy.Offscreen
                colorFilter = filter
                this.alpha = alpha
            }
            onDrawBehind {
                tile.moves()
                val outline = path()
                if (outline.isEmpty) return@onDrawBehind
                layer.record(Density(density, fontScale), layoutDirection, IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))) {
                    clipPath(outline) { tile.show(this, own) }
                }
                drawLayer(layer)
            }
        }
    }
}

private fun DrawScope.capsule(part: Float = 1f): Path {
    val top = size.height * (1f - part.coerceIn(0f, 1f))
    if (top >= size.height) return Path()
    val whole = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(size.minDimension / 2f))) }
    return if (top <= 0f) whole else Path.combine(PathOperation.Intersect, whole, Path().apply { addRect(Rect(0f, top, size.width, size.height)) })
}

@Composable
private fun ControlTile(item: ControlItem, state: ControlCenterState, row: Int, size: Size, modifier: Modifier, form: Size, resizing: Boolean = false, onExpand: () -> Unit) {
    val glass = rememberControlTileGlass()
    LocalControlPlain.current.let { glass.plain = it ?: state.plain }; glass.rise = state.rise; glass.row = row
    var everEdited by remember { mutableStateOf(false) }
    if (state.editing) everEdited = true
    if (everEdited) rememberGraphicsLayer().let { layer -> SideEffect { layer.compositingStrategy = CompositingStrategy.Offscreen; glass.mixed = layer } }
    val slider = (item as? ControlItem.Slider)?.let { rememberControlSliderPull(it, size.height, expanded = false) }
    val w = size.width.toDouble(); val h = size.height.toDouble()
    val press = remember(size) { GlassPressProfile.forSize(w, h) }
    var touch by remember { mutableStateOf<GlassTouch?>(null) }
    val lifts = slider == null && (item as? ControlItem.Control)?.enabled != false
    val control = item as? ControlItem.Control
    val shape = ControlForm(form)
    val round = shape.round; val flat = shape.flat
    val menu = rememberControlMenu(control, GlassMenuSide.Control.takeIf { round } ?: GlassMenuSide.Tile, size, glass) {
        if (round) control?.symbol?.let { ControlSymbol(it, tileSymbolScale(it)) } else control?.let { ControlFace(it, wide = flat, { 1f }, Modifier.fillMaxSize(), narrow = shape.narrow) }
    }
    val finger = touch?.takeIf { lifts && !state.dragging && menu?.anchor?.hidden != true }?.let { GlassFinger(Offset(it.sx.toFloat(), it.sy.toFloat()), Offset((it.sx + it.tx).toFloat(), (it.sy + it.ty).toFloat())) }
    var everTouched by remember { mutableStateOf(false) }
    if (finger != null) everTouched = true
    val flex = rememberGlassFlex(press, finger?.let { press.flexTargetForFinger(w, h, true, it.down.x.toDouble(), it.down.y.toDouble(),
        it.now.x.toDouble(), it.now.y.toDouble()) } ?: GlassFlex.IDENTITY, tracking = finger != null, enabled = everTouched)
    val currentFinger by rememberUpdatedState(finger)
    val glow = rememberGlassGlow(press, enabled = everTouched) { currentFinger?.let { press.glowInput(w, h, it) } }
    val glowEffect = remember { GlassGlowEffect() }
    val moved = Modifier.graphicsLayer {
        val f = state.frame; val x = flex.value; val g = glow.value; val k = this.density
        scaleX = f.tileScaleX * x.scaleX.toFloat(); scaleY = f.tileScaleY * x.scaleY.toFloat()
        translationX = x.driftX.toFloat() * k; translationY = (f.spread(row) + x.driftY.toFloat()) * k
        val m = (CONTROL_MARGIN * k).roundToInt().toFloat()
        renderEffect = if (!g.visible) null else glowEffect.effect(g, press, minOf(w, h), Rect(Offset(m, m), size * k),
            ControlGrid.radius(size.width, size.height) * k, m to m, k to k, littleGain = GlassGlowSpec.LITTLE_GAIN_DARK)
    }
    if (menu != null) SideEffect { menu.tile?.press = ControlPress(flex, glow, press, size); menu.anchor.lift = { flex.value.scaleX.toFloat() } }
    val expand = { state.press = if (lifts) ControlPress(flex, glow, press, size) else null; onExpand() }
    val base = modifier.then(if (menu != null) Modifier.blazeAnchor(menu.anchor) else Modifier).then(if (slider != null) Modifier.stretched(slider) else Modifier).then(glass.placed)
        .glassTouch(lifts) { touch = it }.roomForRim().then(moved).withoutRoomForRim().then(glass.drawn)
    CompositionLocalProvider(LocalControlTile provides glass) {
        when (item) {
            is ControlItem.Control -> Box(base.controlAction(item, menu, expand, circle = !round)) {
                val change = rememberFormChange(shape)
                val small = { listOfNotNull(change.now, change.before).filter { it.round }.sumOf { change.weight(it).toDouble() }.toFloat() }
                if (change.now.round || change.before?.round == true) Box(Modifier.fillMaxSize().graphicsLayer { alpha = small() }, contentAlignment = Alignment.Center) {
                    val on by rememberControlFade(item.isOn == true)
                    if (item.isOn != null) Box(Modifier.fillMaxSize().graphicsLayer { alpha = on }.controlFill(HIGHLIGHT_MATRIX) { capsule() })
                    item.symbol?.let { ControlSymbol(it, tileSymbolScale(it), SymbolState(it, item.isOn == true, countdownLevel(item)), Modifier.graphicsLayer { alpha = if (item.enabled) 1f else DISABLED }) { mixed(Color.White, item.tint, on) } }
                }
                if (!change.now.round || change.before?.round == false) Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - small() }) {
                    if (item.isOn != true) Box(Modifier.fillMaxSize().controlFill(BUTTON_MATRIX, if (item.enabled) 1f else DISABLED) {
                        Path().apply { addOval(faceCircle(Offset.Zero, density)) }
                    })
                    ControlFace(item, wide = true, { 1f }, Modifier.fillMaxSize(), text = false)
                }
                for (f in listOfNotNull(change.before, change.now)) if (!f.round) key(f) {
                    ControlFace(item, wide = f.flat, { 1f }, Modifier.fillMaxSize().then(change.modifier(f)), narrow = f.narrow, circle = false)
                }
            }
            is ControlItem.Slider -> {
                glass.reserve = with(LocalDensity.current) { Size(size.width.dp.toPx(), (size.height + SLIDER_REACH).dp.toPx()) }
                ControlSlider(item, slider!!, base.expandsOnLongPress(null, onTap = true, onExpand))
            }
            is ControlItem.Menu -> Box(base.expandsOnLongPress(item.title, onTap = true, onExpand)) {
                val change = rememberFormChange(form)
                for (f in listOfNotNull(change.before, change.now)) key(f) { MenuFace(item, Modifier.fillMaxSize().then(change.modifier(f)), size = f) }
            }
            is ControlItem.Group -> CompactGroup(item, base.expandsOnLongPress(item.title, onTap = false, onExpand), onExpand)
            is ControlItem.Media -> {
                glass.reserve = with(LocalDensity.current) { Size(size.width.dp.toPx(), size.height.dp.toPx()) }
                val touch = if (item.large) base.semantics { contentDescription = item.title } else base.expandsOnLongPress(item.title, onTap = true, onExpand)
                Box(touch) {
                    MediaTileFace(item, size, MediaForm.of(item.cells, size, wide = form.width > ControlGrid.WIDTH * 1.5f), resizing, Modifier.fillMaxSize())
                }
            }
            is ControlItem.Module -> Box(base.semantics { contentDescription = item.title }, content = item.content)
        }
    }
}

@Composable
internal fun Modifier.controlLift(size: Size): Modifier {
    val w = size.width.toDouble(); val h = size.height.toDouble()
    val press = remember(size) { GlassPressProfile.forSize(w, h) }
    var finger by remember { mutableStateOf<GlassFinger?>(null) }
    val flex = rememberGlassFlex(press, finger?.let { press.flexTargetForFinger(w, h, true, it.down.x.toDouble(), it.down.y.toDouble(),
        it.now.x.toDouble(), it.now.y.toDouble()) } ?: GlassFlex.IDENTITY, tracking = finger != null)
    val glow = rememberGlassGlow(press) { finger?.let { press.glowInput(w, h, it) } }
    val effect = remember { GlassGlowEffect() }
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            finger = GlassFinger(down.position / density, down.position / density)
            try {
                while (true) {
                    val c = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed || c.position != c.previousPosition && c.isConsumed) break
                    finger = GlassFinger(down.position / density, c.position / density)
                }
            } finally { finger = null }
        }
    }.roomForRim().graphicsLayer {
        val x = flex.value; val g = glow.value; val k = this.density
        scaleX = x.scaleX.toFloat(); scaleY = x.scaleY.toFloat(); translationX = x.driftX.toFloat() * k; translationY = x.driftY.toFloat() * k
        val m = (CONTROL_MARGIN * k).roundToInt().toFloat()
        renderEffect = if (!g.visible) null else effect.effect(g, press, minOf(w, h), Rect(Offset(m, m), size * k),
            ControlGrid.radius(size.width, size.height) * k, m to m, k to k, littleGain = GlassGlowSpec.LITTLE_GAIN_PICTURE)
    }.withoutRoomForRim()
}

private data class ControlForm(val round: Boolean, val flat: Boolean, val narrow: Boolean) {
    constructor(size: Size) : this(size.width < ControlGrid.CELL * 1.5f, size.height < ControlGrid.CELL * 1.5f, size.height < ControlGrid.CELL * 1.5f && size.width < ControlGrid.CELL * 3f)
}

internal fun Modifier.roomForRim(): Modifier = this.layout { m, c ->
    val e = (CONTROL_MARGIN * density).roundToInt()
    val p = m.measure(Constraints.fixed(c.maxWidth + 2 * e, c.maxHeight + 2 * e))
    layout(c.maxWidth, c.maxHeight) { p.place(-e, -e) }
}
internal fun Modifier.withoutRoomForRim(): Modifier = this.layout { m, c ->
    val e = (CONTROL_MARGIN * density).roundToInt()
    val p = m.measure(Constraints.fixed(c.maxWidth - 2 * e, c.maxHeight - 2 * e))
    layout(c.maxWidth, c.maxHeight) { p.place(e, e) }
}

private const val DISABLED = 0.5f
private const val DISABLED_SMALL = 0.2f

private fun Modifier.controlAction(control: ControlItem.Control, menu: ControlMenu? = null, onExpand: () -> Unit = {}, circle: Boolean = false, touch: Boolean = true): Modifier = composed {
    val state = control.stateText()
    val menus = LocalControlMenus.current
    val haptics = LocalHapticFeedback.current
    val more = stringResource(R.string.blazeui_control_expand)
    val countdowns = LocalControlCountdowns.current
    if (countdowns != null && control.countdown > 0) SideEffect { countdowns.update(control) }
    val counting by remember(countdowns, control.title, control.countdown) {
        derivedStateOf { if (control.countdown > 0) countdowns?.get(control.title)?.remaining(countdowns.now) else null }
    }
    val act = { if (countdowns?.tap(control, System.nanoTime() / 1e9) != true) control.action() }
    val expands = menu != null || control.level != null || control.card != null || control.onLongPress != null
    val open by rememberUpdatedState {
        when {
            menu != null -> menus?.open(menu)
            control.level != null || control.card != null -> onExpand()
            else -> control.onLongPress?.invoke()
        }
    }
    val switch by rememberUpdatedState(act)
    val toTouch = if (!expands) Modifier.clickable(enabled = control.enabled, role = if (control.isOn == null) Role.Button else Role.Switch, onClick = act)
        else Modifier.pointerInput(control.enabled, menu, control.onLongPress != null) {
            if (control.enabled) awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var at = down.position
                val tapped = withTimeoutOrNull(if (menu != null) MENU_AFTER_MS else EXPAND_AFTER_MS) {
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                        at = c.position
                        if (c.isConsumed || (at - down.position).getDistance() > CONTROL_PAN_SLOP * density) return@withTimeoutOrNull false
                        if (!c.pressed) { c.consume(); return@withTimeoutOrNull true }
                    }
                    @Suppress("UNREACHABLE_CODE") false
                }
                when (tapped) {
                    true -> if (circle && menu != null && (down.position - faceCircle(Offset.Zero, density).center).getDistance() > CIRCLE_TOUCH * density) open() else switch()
                    false -> Unit
                    null -> {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        open()
                        if (menu != null) followHeldFinger(menu.anchor, down.id, at, lights = true)
                        else do { val e = awaitPointerEvent(PointerEventPass.Initial); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed })
                    }
                }
            }
        }
    this.then(if (touch) toTouch else Modifier).clearAndSetSemantics {
        contentDescription = control.title
        role = if (control.isOn == null) Role.Button else Role.Switch
        counting.let { if (it != null) stateDescription = it.toString() else if (state != null) stateDescription = state }
        if (control.countdown > 0) liveRegion = LiveRegionMode.Polite
        if (control.enabled) onClickAction { act() }
        if (expands) customActions = listOf(CustomAccessibilityAction(more) { open(); true })
    }
}

private const val CIRCLE_TOUCH = 26f

internal class ControlMenuTile(val glass: ControlTileGlass) {
    var press: ControlPress? = null
    private val effect = GlassGlowEffect()
    val drawn = Modifier.graphicsLayer {
        val p = press; val g = p?.glow?.value ?: GlassGlow.NONE
        renderEffect = if (p == null || !g.visible) null else effect.effect(g, p.profile, minOf(p.size.width, p.size.height).toDouble(), Rect(Offset.Zero, size),
            ControlGrid.radius(p.size.width, p.size.height) * density, 0f to 0f, density to density, littleGain = GlassGlowSpec.LITTLE_GAIN_DARK)
    }.drawBehind { if (press?.glow?.value?.visible == true) glass.still(this) }
}

@Composable
private fun rememberControlMenu(control: ControlItem.Control?, side: GlassMenuSide, size: Size, glass: ControlTileGlass? = null, face: @Composable () -> Unit): ControlMenu? {
    val has = control?.menu != null
    val current by rememberUpdatedState(control)
    val shown by rememberUpdatedState(face)
    return remember(has, side, size, glass) {
        val tile = glass?.let { ControlMenuTile(it) }
        val short = size.minDimension
        val own = GlassMenuButtonGlass(GlassProfile.controlCenter(short), GlassOptics.controlCenter(short), ControlGrid.radius(size.width, size.height).toDouble())
        if (!has) null else ControlMenu(BlazeAnchor().also { it.glass = { own } }, side, { current?.menu }, { current?.onMenuOpenChange }, tile) {
            Box(Modifier.requiredSize(size.width.dp, size.height.dp).then(tile?.drawn ?: Modifier), contentAlignment = Alignment.Center) { shown() }
        }
    }
}

private fun androidx.compose.ui.semantics.SemanticsPropertyReceiver.onClickAction(action: () -> Unit) =
    this.set(androidx.compose.ui.semantics.SemanticsActions.OnClick, androidx.compose.ui.semantics.AccessibilityAction(null) { action(); true })

private fun Modifier.expandsOnLongPress(title: String?, onTap: Boolean, onExpand: () -> Unit): Modifier = composed {
    val expand by rememberUpdatedState(onExpand)
    val haptics = LocalHapticFeedback.current
    val label = stringResource(R.string.blazeui_control_expand)
    this.semantics { if (title != null) contentDescription = title; customActions = listOf(CustomAccessibilityAction(label) { expand(); true }) }
        .pointerInput(onTap) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var tapped = false
                try {
                    withTimeout(EXPAND_AFTER_MS) {
                        while (true) {
                            val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                            if ((c.position - down.position).getDistance() > CONTROL_PAN_SLOP * density) break
                            if (!c.pressed) { tapped = !onTap || awaitPointerEvent(PointerEventPass.Main).changes.none { it.id == down.id && it.isConsumed }; break }
                        }
                    }
                    if (tapped && onTap) expand()
                } catch (_: PointerEventTimeoutCancellationException) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    expand()
                    do { val e = awaitPointerEvent(PointerEventPass.Initial); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed })
                }
            }
        }
}

private const val EXPAND_AFTER_MS = 375L
private const val MENU_AFTER_MS = 600L

@Composable
private fun CompactGroup(group: ControlItem.Group, modifier: Modifier, onOpen: () -> Unit) {
    val shown = group.controls.take(7)
    Box(modifier) {
        Box(Modifier.fillMaxSize().controlFill(BUTTON_MATRIX) {
            Path().apply { shown.forEachIndexed { i, c -> if (c.isOn != true) addOval(compactCircle(i).let { Rect(it.topLeft * density, it.size * density) }) } }
        })
        shown.forEachIndexed { i, control ->
            val large = i < 3
            val f = compactCircle(i)
            ControlCircle(control, if (large) 1.22f else 0.7f,
                Modifier.offset(f.left.dp, f.top.dp).size(f.width.dp).controlAction(control, touch = large), symbolDisabled = if (large) DISABLED else DISABLED_SMALL)
        }
        if (shown.size > 3) Box(Modifier.offset(69.67f.dp, 69.67f.dp).size(79.67f.dp).pointerInput(Unit) { detectTapGestures { onOpen() } })
    }
}

@Composable
internal fun GroupPicture(group: ControlItem.Group) = Box(Modifier.fillMaxSize()) {
    group.controls.take(7).forEachIndexed { i, control ->
        val f = compactCircle(i)
        Box(Modifier.offset(f.left.dp, f.top.dp).size(f.width.dp).background(if (control.isOn == true) control.tint else Color.White.copy(alpha = 0.17f), CircleShape), contentAlignment = Alignment.Center) {
            control.symbol?.let { ControlSymbol(it, if (i < 3) 1.22f else 0.7f, Color.White, Modifier.wrapContentSize(unbounded = true)) }
        }
    }
}

private fun compactCircle(i: Int): Rect = when (i) {
    0 -> Rect(Offset(13.67f, 13.67f), Size(54f, 54f)); 1 -> Rect(Offset(13.67f, 81.33f), Size(54f, 54f))
    2 -> Rect(Offset(81.33f, 13.67f), Size(54f, 54f)); 3 -> Rect(Offset(81.33f, 81.33f), Size(24.33f, 24.33f))
    4 -> Rect(Offset(111f, 81.33f), Size(24.33f, 24.33f)); 5 -> Rect(Offset(81.33f, 111f), Size(24.33f, 24.33f))
    else -> Rect(Offset(111f, 111f), Size(24.33f, 24.33f))
}

@Composable
private fun ControlCircle(control: ControlItem.Control, symbolScale: Float, modifier: Modifier, symbolDisabled: Float) {
    val symbol = control.symbol ?: return
    val on by rememberControlFade(control.isOn == true)
    val idle by rememberControlFade(control.isIdle)
    Box(modifier.drawBehind { if (idle > 0f) drawOval(Color.White, alpha = idle); if (on > 0f) drawOval(control.tint, alpha = on) }, contentAlignment = Alignment.Center) {
        ControlSymbol(symbol, symbolScale, SymbolState(symbol, control.isOn == true), Modifier.wrapContentSize(unbounded = true)
            .graphicsLayer { alpha = if (control.enabled) 1f else symbolDisabled }) { mixed(Color.White, IDLE_INK, idle * (1f - on)) }
    }
}

private val IDLE_INK = Color(0xFF505050)

@Composable
internal fun rememberControlFade(on: Boolean): androidx.compose.runtime.State<Float> =
    animateFloatAsState(if (on) 1f else 0f, tween(250, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)), label = "control")

private fun faceCircle(origin: Offset, k: Float) = Rect(origin + Offset(13.67f, 13.67f) * k, Size(39.67f, 39.67f) * k)

@Composable
private fun ControlFace(control: ControlItem.Control, wide: Boolean, scale: () -> Float, modifier: Modifier, narrow: Boolean = false, circle: Boolean = true, text: Boolean = true) {
    val value = (control.value ?: control.isOn?.let { stringResource(if (it) R.string.blazeui_control_on else R.string.blazeui_control_off) })
        ?.takeIf { it.isNotEmpty() }
    val dim = Modifier.graphicsLayer { alpha = if (control.enabled) 1f else DISABLED }
    Box(modifier) {
        if (circle) ControlCircle(control, 1.2f, Modifier.place(scale) { Rect(Offset(13.67f, 13.67f), Size(39.67f, 39.67f)) }.then(dim), symbolDisabled = 1f)
        if (!text) return@Box
        val line = 16.67f
        val titleStyle = controlTextStyle(Color.White, FontWeight.Medium, 14f, TextAlign.Start, null, line, hyphens = narrow)
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        val density = LocalDensity.current.density
        val bounds = Constraints(maxWidth = (80f * density).toInt())
        fun fits(text: String, size: Float, lines: Int, room: Constraints = bounds) = !measurer.measure(text, titleStyle.copy(fontSize = titleStyle.fontSize * (size / 14f)), maxLines = lines, softWrap = lines > 1, constraints = room).hasVisualOverflow
        fun size(text: String, lines: Int) = generateSequence(14f) { it - 0.5f }.first { it <= 10f || fits(text, it, lines) }
        val titleSize = if (!narrow) 14f else remember(control.title, titleStyle, density) { size(control.title, 2) }
        val titleLines = if (!narrow) 1 else remember(control.title, titleStyle, density) {
            measurer.measure(control.title, titleStyle.copy(fontSize = titleStyle.fontSize * (titleSize / 14f)), maxLines = 2, constraints = bounds).lineCount }
        fun text(index: Int): (Float, Float) -> Rect = { w, h ->
            val count = if (value == null) 1 else 2
            if (wide) Rect(Offset(61.33f, h / 2f - (count + titleLines - 1) * line / 2f + (if (index == 0) 0 else titleLines) * line), Size(w - 69.33f, if (index == 0) titleLines * line else line)).let { if (titleLines > 1 && index == 0) Rect(it.left, it.top - 2f, it.right, it.bottom + 2f) else it }
            else Rect(Offset(17.67f, h - 17.67f - (count - index) * line), Size(w - 29.33f, line))
        }
        ControlText(control.title, Color.White, FontWeight.Medium, Modifier.place(scale, text(0)).clipToBounds().then(dim).centredAtFullSize(scale), size = titleSize, lines = titleLines, line = if (narrow) line else null, hyphens = narrow)
        if (value != null) {
            var end by remember { mutableFloatStateOf(0f) }
            val change = rememberTextChange(value)
            val arrows = control.menu != null && (!narrow || remember(change.shown, titleStyle, density) { fits(change.shown, 14f, 1, Constraints(maxWidth = ((80f - ARROWS) * density).toInt())) })
            val valueSize = if (!narrow || arrows) 14f else remember(change.shown, titleStyle, density) { size(change.shown, 1) }
            ControlText(change.shown, GlassListColors.secondaryLabel(true), FontWeight.Normal, Modifier.place(scale) { w, h -> text(1)(w, h).let { if (arrows) Rect(it.topLeft, Size(w - it.left - ARROWS - 2f, it.height)) else it } }
                .then(change.modifier).clipToBounds().then(dim).centredAtFullSize(scale), size = valueSize, onLayout = { end = it.getLineRight(0) })
            if (arrows) Canvas(Modifier.place(scale) { w, h -> text(1)(w, h).let { Rect(it.topLeft, Size(w - it.left, it.height)) } }.then(change.modifier).clipToBounds().then(dim)) {
                val s = scale().coerceIn(1e-3f, 1f)
                val room = size.width / s - (ARROWS + 2f) * density
                translate(end - room * (1f - s) / 2f) { drawArrows(this) }
            }
        }
    }
}

private class TextChange(text: String) {
    var shown by mutableStateOf(text)
    val clear = Animatable(1f)
    val modifier = Modifier.graphicsLayer {
        val c = clear.value; alpha = c
        val r = (1f - c) * 3f * density
        renderEffect = if (r < 0.1f) null else androidx.compose.ui.graphics.BlurEffect(r, r, androidx.compose.ui.graphics.TileMode.Decal)
    }
}

@Composable
private fun rememberTextChange(text: String): TextChange {
    val change = remember { TextChange(text) }
    LaunchedEffect(text) {
        if (text != change.shown) { change.clear.animateTo(0.15f, tween(100)); change.shown = text }
        change.clear.animateTo(1f, tween(270))
    }
    return change
}

private const val ARROWS = 14f

private fun drawArrows(scope: DrawScope) = with(scope) {
    val c = Offset(8.7.dp.toPx(), size.height / 2f); val w = 2.9.dp.toPx()
    for (d in listOf(-1f, 1f)) drawPath(Path().apply {
        moveTo(c.x - w, c.y + d * 1.9.dp.toPx()); lineTo(c.x, c.y + d * 4.6.dp.toPx()); lineTo(c.x + w, c.y + d * 1.9.dp.toPx())
    }, GlassListColors.secondaryLabel(true), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
}

private fun Modifier.place(scale: () -> Float, frame: (Float, Float) -> Rect = { _, _ -> Rect.Zero }): Modifier = this.layout { m, c ->
    val s = scale().coerceAtLeast(1e-3f)
    val f = frame(c.maxWidth / density / s, c.maxHeight / density / s)
    val p = m.measure(Constraints.fixed((f.width * s * density).roundToInt().coerceAtLeast(0), (f.height * s * density).roundToInt().coerceAtLeast(0)))
    layout(p.width, p.height) { p.place((f.left * s * density).roundToInt(), (f.top * s * density).roundToInt()) }
}

private fun Modifier.place(scale: () -> Float, frame: () -> Rect): Modifier = place(scale) { _, _ -> frame() }

private fun Modifier.centredAtFullSize(scale: () -> Float): Modifier = this.layout { m, c ->
    val s = scale().coerceAtLeast(1e-3f)
    val p = m.measure(if (s >= 1f) c else Constraints.fixed((c.maxWidth / s).roundToInt(), (c.maxHeight / s).roundToInt()))
    layout(c.maxWidth, c.maxHeight) { p.place((c.maxWidth - p.width) / 2, (c.maxHeight - p.height) / 2) }
}

@Composable
internal fun ControlText(text: String, color: Color, regular: FontWeight, modifier: Modifier, size: Float = 14f, lines: Int = 1, line: Float? = null,
    align: TextAlign = TextAlign.Start, end: Boolean = false, overflow: TextOverflow = TextOverflow.Ellipsis, figures: String? = null,
    hyphens: Boolean = false, onLayout: ((androidx.compose.ui.text.TextLayoutResult) -> Unit)? = null) {
    BasicText(text, modifier.wrapContentSize(if (align == TextAlign.Center) Alignment.Center else if (end) Alignment.CenterEnd else Alignment.CenterStart, unbounded = false),
        controlTextStyle(color, regular, size, align, figures, line, hyphens), onTextLayout = onLayout, overflow = overflow, maxLines = lines, softWrap = lines > 1)
}

@Composable
internal fun controlTextStyle(color: Color, regular: FontWeight, size: Float, align: TextAlign, figures: String?, line: Float?, hyphens: Boolean): TextStyle {
    val density = LocalDensity.current
    val weight = if (blazeBoldText()) FontWeight(regular.weight + BOLD_TEXT_STEP) else regular
    return TextStyle(color = color, fontSize = (size / density.fontScale).sp, fontFamily = interFamily(weight.weight, size), fontWeight = weight, textAlign = align, fontFeatureSettings = figures,
        lineHeight = line?.let { (it / density.fontScale).sp } ?: androidx.compose.ui.unit.TextUnit.Unspecified,
        hyphens = if (hyphens) androidx.compose.ui.text.style.Hyphens.Auto else androidx.compose.ui.text.style.Hyphens.Unspecified,
        lineBreak = if (hyphens) androidx.compose.ui.text.style.LineBreak.Paragraph else androidx.compose.ui.text.style.LineBreak.Unspecified)
}

@Composable
internal fun ControlSymbol(symbol: BlazeSymbol, scale: Float, color: Color = Color.White, modifier: Modifier = Modifier) =
    ControlSymbol(symbol, scale, SymbolState(symbol, isOn = false), modifier) { color }

@Composable
internal fun ControlSymbol(symbol: BlazeSymbol, scale: Float, state: SymbolState, modifier: Modifier = Modifier, color: () -> Color) {
    val moving = remember(symbol) { movingSymbol(symbol) }
    if (moving != null) { MovingControlSymbol(moving, state, scale, color, modifier); return }
    val ios = symbol.iosDrawingMetrics
    val vector = symbol.vector
    when {
        ios != null -> Canvas(modifier.requiredSize((ios.width * scale).dp, (ios.height * scale).dp)) { drawInIosInk(symbol.drawing!!, ios, scale, color()) }
        vector != null -> Canvas(modifier.requiredSize((20f * scale).dp)) { drawImageSymbol(vector, center, size.minDimension, color()) }
        else -> CompositionLocalProvider(LocalBlazeContentColor provides color()) {
            BlazeSymbolView(symbol, modifier.graphicsLayer { scaleX = scale; scaleY = scale })
        }
    }
}

internal fun tileSymbolScale(symbol: BlazeSymbol): Float =
    if (symbol.systemName?.startsWith("flashlight.") == true) FLASHLIGHT_SCALE
    else symbol.iosDrawingMetrics?.let { minOf(1.9f, 37.7f / (it.inkRight - it.inkLeft)) } ?: 1.9f

private const val FLASHLIGHT_SCALE = 1.48f

@Stable
internal class ControlSliderPull(length: Float, private val expanded: Boolean) {
    var length by mutableFloatStateOf(length)
    var room by mutableFloatStateOf(0f)
    private val beyond = GlassSpringTrack(0.0)
    private var raw by mutableFloatStateOf(0f)
    private var left by mutableIntStateOf(0)
    private var value = 0f

    private val reach: Float get() = min(round(0.775f * if (expanded) (room - length).coerceAtLeast(0f) / 2f else ControlGrid.STEP - ControlGrid.CELL), round(0.1f * length))

    fun grab(value: Float) { this.value = value; beyond.snap(0.0); raw = 0f }
    fun drag(dy: Float): Float {
        value -= dy / length
        raw = (value - value.coerceIn(0f, 1f)) * length
        return value.coerceIn(0f, 1f)
    }
    fun release() { left++ }

    @Composable
    fun Run() {
        LaunchedEffect(left) {
            if (raw == 0f) return@LaunchedEffect
            val start = withFrameNanos { it } / 1e9
            beyond.snap(raw.toDouble())
            beyond.animate(start, 0.0, 1.0, 0.4)
            do { val t = withFrameNanos { it } / 1e9; raw = beyond.value(t).toFloat() } while (!beyond.settled(t, 0.01))
            raw = 0f
        }
    }

    fun frame(rest: Rect): Rect {
        if (raw == 0f || reach <= 0f) return rest
        val o = ControlCenterPull.rubber(kotlin.math.abs(raw).toDouble(), reach.toDouble()).toFloat()
        val width = rest.width + (min(rest.width * SQUISH, rest.width - MIN_SQUISH) - rest.width) * o / reach
        val height = rest.height + (1f - DRIFT) * o
        val y = rest.center.y - (DRIFT + 0.5f) * (if (raw > 0f) o else -o)
        return Rect(Offset(rest.center.x - width / 2f, y - height / 2f), Size(width, height))
    }
    private companion object {
        const val DRIFT = 0.27f
        const val SQUISH = 0.92f
        const val MIN_SQUISH = 4f
    }
}

private const val SLIDER_REACH = 9f

@Composable
private fun rememberControlSliderPull(item: ControlItem.Slider, length: Float, expanded: Boolean): ControlSliderPull {
    val pull = remember(item.title, expanded) { ControlSliderPull(length, expanded) }
    pull.Run()
    return pull
}

private fun Modifier.stretched(pull: ControlSliderPull): Modifier = this.layout { m, c ->
    val f = pull.frame(Rect(Offset.Zero, Size(c.maxWidth / density, c.maxHeight / density)))
    val p = m.measure(Constraints.fixed((f.width * density).roundToInt(), (f.height * density).roundToInt()))
    layout(c.maxWidth, c.maxHeight) { p.place((f.left * density).roundToInt(), (f.top * density).roundToInt()) }
}

private fun Modifier.dragsSlider(item: () -> ControlItem.Slider, pull: ControlSliderPull): Modifier = composed {
    val view = LocalView.current
    this.semantics {
        contentDescription = item().title
        progressBarRangeInfo = ProgressBarRangeInfo(item().value, 0f..1f)
        setProgress { item().onChange(it.coerceIn(0f, 1f)); true }
    }
    .pointerInput(pull) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var last = down.position
            var held = false
            try {
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed || c.isConsumed) break
                    if (!held) {
                        if ((c.position - down.position).getDistance() < CONTROL_PAN_SLOP * density) continue
                        held = true
                        pull.grab(item().value)
                        item().onEditingChanged?.invoke(true)
                    } else {
                        val v = pull.drag((c.position.y - last.y) / density); val steps = item().steps
                        if (steps == 0) item().onChange(v) else {
                            val step = (v * steps).roundToInt() / steps.toFloat()
                            if (step != item().value) { view.performHapticFeedback(SELECTION_TICK); item().onChange(step) }
                        }
                    }
                    last = c.position
                    c.consume()
                }
            } finally { if (held) { pull.release(); item().onEditingChanged?.invoke(false) } }
        }
    }
}

@Composable
internal fun SliderSymbol(item: ControlItem.Slider, scale: Float, onFill: Boolean) {
    val v = item.value
    if (item.steps > 0) {
        ControlSymbol(item.symbol, if (onFill) tileSymbolScale(item.symbol) else scale * 1.1f, SymbolState(item.symbol, v > 0f)) { if (onFill && v > 0f) item.tint else Color.White }
        return
    }
    val level = if (movingSymbol(item.symbol) == SpeakerSymbol) when { v <= 0f -> SpeakerSymbol.MUTE; v < 1f / 3 -> SpeakerSymbol.LOW; v < 2f / 3 -> SpeakerSymbol.HALF; v < 1f -> SpeakerSymbol.FULL; else -> SpeakerSymbol.MAX }
        else when { v < 0.15f -> SunSymbol.MIN; v < 0.35f -> SunSymbol.MID; v < 1f -> SunSymbol.FULL; else -> SunSymbol.MAX }
    val covered by rememberControlFade(onFill && v >= 0.15f)
    ControlSymbol(item.symbol, scale, SymbolState(item.symbol, isOn = true, level)) { mixed(Color.White, item.tint, covered) }
}

@Composable
private fun ControlSlider(item: ControlItem.Slider, pull: ControlSliderPull, modifier: Modifier) {
    val current by rememberUpdatedState(item)
    Box(modifier.dragsSlider({ current }, pull)) {
        Box(Modifier.fillMaxSize().controlFill(HIGHLIGHT_MATRIX, SLIDER_FILL_ALPHA) { capsule(current.value) })
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            SliderSymbol(item, 1.41f, onFill = true)
        }
    }
}

@Composable
private fun ExpandedSlider(item: ControlItem.Slider, from: Rect, to: Rect, progress: () -> Float, room: Float, floor: Float, wide: Boolean) {
    val density = LocalDensity.current.density
    val pull = rememberControlSliderPull(item, to.height, expanded = true)
    pull.room = room
    fun frame(): Rect { val p = progress(); return Rect(lerp(from.left, to.left, p), lerp(from.top, to.top, p), lerp(from.right, to.right, p), lerp(from.bottom, to.bottom, p)) }
    val glass = rememberControlTileGlass()
    glass.radius = { w, h -> minOf(w, h) / 2f }
    glass.reserve = Size(to.width * density * 1.05f, to.height * density * 1.1f)
    val current by rememberUpdatedState(item)
    CompositionLocalProvider(LocalControlTile provides glass) {
        val steps = item.steps
        Box(Modifier.framed(density) { pull.frame(frame()) }.controlGlass(glass).dragsSlider({ current }, pull)) {
            if (steps == 0) Box(Modifier.fillMaxSize().controlFill(HIGHLIGHT_MATRIX, SLIDER_FILL_ALPHA) { capsule(current.value) })
            else {
                val lit by animateFloatAsState((1f + (item.value * steps).roundToInt()) / (steps + 1), androidx.compose.animation.core.spring(1f, 400f))
                val on by rememberControlFade(item.value > 0f)
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = (progress() * (1f - on)).coerceIn(0f, 1f) }.controlFill(BUTTON_MATRIX) { capsule(1f / (steps + 1)) })
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = on }.controlFill(HIGHLIGHT_MATRIX) { capsule(lit) })
                Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = progress().coerceIn(0f, 1f) }) {
                    for (i in 1..steps) { val y = size.height * i / (steps + 1); drawLine(Color.White.copy(alpha = 0.35f), Offset(0f, y), Offset(size.width, y), 0.67f * this.density) }
                }
            }
        }
    }
    val symbol = Size(60f, 60f)
    fun around(center: Offset) = Rect(center - Offset(symbol.width / 2f, symbol.height / 2f), symbol)
    Box(Modifier.framed(density) { val f = pull.frame(frame()); around(Offset(f.center.x, f.bottom - f.width / 2f)) }
        .graphicsLayer { alpha = (1f - progress()).coerceIn(0f, 1f) }, contentAlignment = Alignment.Center) { SliderSymbol(item, 1.41f, onFill = true) }
    Box(Modifier.framed(density) { around(if (wide) Offset(to.left - 168f, to.center.y) else Offset(to.center.x, to.top - SYMBOL_ABOVE)) }
        .graphicsLayer { alpha = progress().coerceIn(0f, 1f) }, contentAlignment = Alignment.Center) { SliderSymbol(item, OPEN_SYMBOL, onFill = false) }
    item.buttons.forEachIndexed { i, control ->
        val width = if (wide) 320f else ControlGrid.WIDTH / item.buttons.size
        val center = if (wide) to.right + 176f else to.center.x + (i - (item.buttons.size - 1) / 2f) * width
        val top = if (wide) to.center.y - (item.buttons.size * 118f - 118f + LABELED_BUTTON) / 2f + i * 118f
            else minOf(to.bottom + (floor - to.bottom - LABELED_BUTTON) / 2f, floor - LABELED_BUTTON)
        key(control.title) { LabeledRoundButton(control, 56f, ink = 26f, width, FontWeight.SemiBold, { Offset(center, top) }) { progress() } }
    }
}

internal const val LABELED_BUTTON = 92.67f

@Composable
internal fun LabeledRoundButton(control: ControlItem.Control, size: Float, ink: Float, width: Float, weight: FontWeight, at: () -> Offset, filled: Boolean = false, alpha: () -> Float) {
    val density = LocalDensity.current.density
    val glass = rememberControlTileGlass()
    glass.clear = true
    glass.radius = { w, h -> minOf(w, h) / 2f }
    glass.reserve = Size(size * density, size * density)
    var touch by remember { mutableStateOf<GlassTouch?>(null) }
    val pressed by animateFloatAsState(if (touch != null) 0.75f else 1f, tween(250, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)))
    CompositionLocalProvider(LocalControlTile provides glass) {
        Box(Modifier.framed(density) { Rect(at() - Offset(size / 2f, 0f), Size(size, size)) }.graphicsLayer { this.alpha = alpha().coerceIn(0f, 1f) * pressed }
            .controlGlass(glass).glassTouch(control.enabled) { touch = it }.controlAction(control), contentAlignment = Alignment.Center) {
            if (control.isOn == true) Box(if (filled) Modifier.fillMaxSize().background(control.tint, CircleShape) else Modifier.fillMaxSize().controlFill(HIGHLIGHT_MATRIX) { capsule() })
            control.symbol?.let { ControlSymbol(it, minOf(1.9f, ink / (it.iosDrawingMetrics?.let { m -> m.inkRight - m.inkLeft } ?: 18f)),
                if (control.isOn == true && !filled) control.tint else Color.White) }
        }
    }
    listOfNotNull(control.title, control.stateText()?.takeIf { it.isNotEmpty() }).forEachIndexed { i, text ->
        Box(Modifier.framed(density) { Rect(at() + Offset(-width / 2f, size + 8f + 16f * i), Size(width, 14.33f)) }.graphicsLayer { this.alpha = alpha().coerceIn(0f, 1f) }
            .clearAndSetSemantics {}, contentAlignment = Alignment.Center) { ControlText(text, Color.White, if (i == 0) weight else FontWeight.Medium, Modifier, 12f) }
    }
}

private const val SYMBOL_ABOVE = 101.67f
private const val OPEN_SYMBOL = 2.155f

@Composable
private fun ExpandedGroup(group: ControlItem.Group, from: Rect, to: Rect, progress: () -> Float, spring: ControlSpring, wide: Boolean) {
    val density = LocalDensity.current.density
    fun frame(): Rect { val p = progress(); return Rect(lerp(from.left, to.left, p), lerp(from.top, to.top, p), lerp(from.right, to.right, p), lerp(from.bottom, to.bottom, p)) }
    val glass = rememberControlTileGlass()
    glass.radius = { w, h -> lerp(ControlGrid.radius(from.width, from.height), 40f, progress()).coerceAtMost(minOf(w, h) / 2f) }
    glass.reserve = Size(to.width * density, to.height * density)
    CompositionLocalProvider(LocalControlTile provides glass) {
        Box(Modifier.framed(density) { frame() }.graphicsLayer { alpha = (1f - progress()).coerceIn(0f, 1f) }.controlGlass(glass)) {
            CompactGroup(group, Modifier.requiredTopStart(from.width, from.height)) {}
        }
    }
    val scale: () -> Float = {
        val p = progress(); val turned = spring.turnedAt.toFloat()
        when {
            p < STILL -> 1f
            !spring.closing && turned <= 0f -> p.coerceAtLeast(0f)
            !spring.closing -> { val s = grown(turned); s + (1f - s) * ((p - turned) / (1f - turned).coerceAtLeast(1e-3f)) }
            else -> grown(turned)
        }
    }
    val frames = remember(group.controls.size, wide) { ControlGrid.expanded(group.controls.size, wide) }
    val anchors = remember(group.controls.size) { arrayOfNulls<BlazeAnchor>(group.controls.size) }
    val press = rememberRowPress { frames.getOrNull(it)?.size }
    fun rowFrame(i: Int): Rect { val s = scale(); val f = frames[i]; return Rect(Offset(CONTROL_MARGIN + f.left * s, CONTROL_MARGIN + f.top * s), Size(f.width * s, f.height * s)) }
    fun pressedFrame(i: Int): Rect = press.lifted(i, rowFrame(i))
    val total = frames.maxOf { it.bottom }
    val across = frames.maxOf { it.right }
    val rows = Modifier.framed(density) { val o = frame().topLeft; val s = scale()
        Rect(Offset(o.x - CONTROL_MARGIN, o.y - CONTROL_MARGIN), Size(across * s + 2 * CONTROL_MARGIN, total * s + 2 * CONTROL_MARGIN)) }.graphicsLayer {
        val p = progress()
        alpha = if (p < STILL) UNSEEN else if (spring.closing || spring.turnedAt > 0.0) p.coerceIn(0f, 1f) else if (p < ROWS_FROM) 0f else 1f
        renderEffect = if (press.row in frames.indices) press.light(rowFrame(press.row), ControlGrid.radius(frames[press.row].width, frames[press.row].height), this.density) else null
    }
    val backdrop = requireGlassBackdrop(LocalGlassBackdrop.current)
    val sets = remember(frames) { frames.indices.groupBy { i -> when { wide -> i / ControlGrid.WIDE_ROWS; frames[i].width > frames[i].height -> minOf(i, 5); else -> -1 } }.values.toList() }
    val renderers = sets.map { set -> key(set[0]) {
        val short = frames[set[0]].minDimension
        rememberGlassRenderer(remember(short) { GlassProfile.controlCenter(short) }, remember(short) { GlassOptics.controlCenter(short) }, 0, null)
    } }
    val paints = remember { listOf(filterPaint(BUTTON_MATRIX), filterPaint(BUTTON_MATRIX, DISABLED)) }
    val picture = rememberGraphicsLayer()
    picture.compositingStrategy = CompositingStrategy.Offscreen
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(rows) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { own = it }.drawBehind {
            val k = this.density
            val px = frames.indices.map { pressedFrame(it).let { f -> Rect(f.topLeft * k, f.size * k) } }
            val glassOfRows: DrawScope.() -> Unit = {
                sets.forEachIndexed { n, set ->
                    val f = frames[set[0]]
                    val there = set.filter { anchors[it]?.hidden != true }
                    if (there.isNotEmpty()) drawRowsGlass(backdrop, own, renderers[n], there.map { px[it] }, ControlGrid.radius(f.width, f.height) * scale() * k,
                        Size(set.maxOf { frames[it].right } - set.minOf { frames[it].left }, set.maxOf { frames[it].bottom } - set.minOf { frames[it].top }) * k)
                }
            }
            picture.record(Density(k, fontScale), layoutDirection,
                IntSize(((across * 1.03f + 2 * CONTROL_MARGIN) * k).toInt(), ((total * 1.03f + 2 * CONTROL_MARGIN) * k).toInt())) { glassOfRows() }
            val shown: DrawScope.() -> Unit = { drawLayer(picture) }
            shown()
            for ((paint, enabled) in paints.zip(listOf(true, false))) drawFiltered(Path().apply {
                group.controls.forEachIndexed { i, c -> if (c.isOn != true && c.enabled == enabled && anchors[i]?.hidden != true) addOval(faceCircle(px[i].topLeft, px[i].width / frames[i].width)) }
            }, paint, shown)
        })
        group.controls.forEachIndexed { i, control ->
            key(control.title) {
                val wide = frames[i].width > frames[i].height
                val menu = rememberControlMenu(control, GlassMenuSide.Tile, frames[i].size) { ControlFace(control, wide, { 1f }, Modifier.fillMaxSize()) }
                anchors[i] = menu?.anchor
                LaunchedEffect(menu) { snapshotFlow { menu?.anchor?.hidden == true }.collect { if (it) press.touched(i, null) } }
                ControlFace(control, wide, scale, Modifier.framed(density) { rowFrame(i) }.then(if (menu != null) Modifier.blazeAnchor(menu.anchor) else Modifier)
                    .glassTouch(control.enabled) { press.touched(i, it) }.graphicsLayer { press.move(i, this) }.controlAction(control, menu, circle = true))
            }
        }
    }
}

private const val ROWS_FROM = 0.05f
private const val STILL = 1e-4f
private const val UNSEEN = 1f / 255f

@Stable
private class RowPress {
    var row by mutableIntStateOf(-1)
        private set
    var touch by mutableStateOf<GlassTouch?>(null)
        private set
    var profile = GlassPressProfile.forSize(67.0, 67.0)
    var size = Size(67f, 67f)
    lateinit var flex: GlassFlexState
    lateinit var glow: GlassGlowState
    private val effect = GlassGlowEffect()

    fun touched(i: Int, t: GlassTouch?) { if (t != null) { row = i; touch = t } else if (row == i) touch = null }
    fun lifted(i: Int, f: Rect): Rect {
        if (i != row) return f
        val x = flex.value; val c = f.center + Offset(x.driftX.toFloat(), x.driftY.toFloat()); val w = f.width * x.scaleX.toFloat(); val h = f.height * x.scaleY.toFloat()
        return Rect(c - Offset(w / 2f, h / 2f), Size(w, h))
    }
    fun move(i: Int, layer: androidx.compose.ui.graphics.GraphicsLayerScope) = with(layer) {
        if (i == row) { val x = flex.value; scaleX = x.scaleX.toFloat(); scaleY = x.scaleY.toFloat(); translationX = x.driftX.toFloat() * density; translationY = x.driftY.toFloat() * density }
    }
    fun light(rest: Rect, radius: Float, k: Float): androidx.compose.ui.graphics.RenderEffect? {
        val g = glow.value; val x = flex.value
        if (!g.visible) return null
        val f = lifted(row, rest).let { Rect(it.topLeft * k, it.size * k) }
        return effect.effect(g, profile, minOf(size.width, size.height).toDouble(), f, radius * k, f.left to f.top,
            k * x.scaleX.toFloat() to k * x.scaleY.toFloat(), x.scaleX.toFloat() to x.scaleY.toFloat(), littleGain = GlassGlowSpec.LITTLE_GAIN_DARK)
    }
}

@Composable
private fun rememberRowPress(size: (Int) -> Size?): RowPress {
    val press = remember { RowPress() }
    val s = size(press.row) ?: Size(67f, 67f)
    val w = s.width.toDouble(); val h = s.height.toDouble()
    val profile = remember(s) { GlassPressProfile.forSize(w, h) }
    press.profile = profile; press.size = s
    fun GlassTouch.finger() = GlassFinger(Offset(sx.toFloat(), sy.toFloat()), Offset((sx + tx).toFloat(), (sy + ty).toFloat()))
    val finger = press.touch?.finger()
    press.flex = rememberGlassFlex(profile, finger?.let { profile.flexTargetForFinger(w, h, true, it.down.x.toDouble(), it.down.y.toDouble(), it.now.x.toDouble(), it.now.y.toDouble()) }
        ?: GlassFlex.IDENTITY, tracking = finger != null)
    press.glow = rememberGlassGlow(profile) { press.touch?.let { profile.glowInput(w, h, it.finger()) } }
    return press
}

@Composable
private fun MenuFace(menu: ControlItem.Menu, modifier: Modifier, fills: Boolean = true, size: Size? = null) {
    val chosen = menu.chosen
    if (size != null && (size.width < ControlGrid.CELL * 1.5f || size.height > ControlGrid.CELL * 1.5f)) return MenuFaceOfSize(menu, size, modifier)
    Box(modifier) {
        if (fills) Box(Modifier.fillMaxSize().controlFill(if (chosen != null) HIGHLIGHT_MATRIX else BUTTON_MATRIX) { Path().apply { addOval(faceCircle(Offset.Zero, density)) } })
        Box(Modifier.offset(13.67.dp, 13.67.dp).size(39.67.dp), contentAlignment = Alignment.Center) {
            val on by rememberControlFade(chosen != null)
            val symbol = chosen?.symbol ?: menu.symbol
            var tint by remember { mutableStateOf(Color.White) }
            if (chosen != null) tint = chosen.tint
            ControlSymbol(symbol, 1.2f, SymbolState(symbol, chosen != null), Modifier.wrapContentSize(unbounded = true)) { mixed(Color.White, tint, on) }
        }
        Box(Modifier.offset(61.33.dp).width(80.dp).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
            var end by remember { mutableFloatStateOf(0f) }
            ControlText(chosen?.title ?: menu.title, Color.White, FontWeight.Medium, Modifier.width(66.dp), lines = 2, line = 16.67f,
                onLayout = { t -> end = (0 until t.lineCount).maxOf { t.getLineRight(it) } })
            Canvas(Modifier.graphicsLayer { translationX = end }.width(ARROWS.dp).height(16.67.dp)) { drawArrows(this) }
        }
    }
}

@Composable
private fun MenuFaceOfSize(menu: ControlItem.Menu, size: Size, modifier: Modifier) {
    val chosen = menu.chosen
    val on by rememberControlFade(chosen != null)
    val symbol = chosen?.symbol ?: menu.symbol
    var tint by remember { mutableStateOf(Color.White) }
    if (chosen != null) tint = chosen.tint
    if (size.width < ControlGrid.CELL * 1.5f) Box(modifier, contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = on }.controlFill(HIGHLIGHT_MATRIX) { capsule() })
        ControlSymbol(symbol, tileSymbolScale(symbol), SymbolState(symbol, chosen != null)) { mixed(Color.White, tint, on) }
    } else Box(modifier) {
        Box(Modifier.fillMaxSize().controlFill(if (chosen != null) HIGHLIGHT_MATRIX else BUTTON_MATRIX) { Path().apply { addOval(faceCircle(Offset.Zero, density)) } })
        Box(Modifier.offset(13.67.dp, 13.67.dp).size(39.67.dp), contentAlignment = Alignment.Center) {
            ControlSymbol(symbol, 1.2f, SymbolState(symbol, chosen != null), Modifier.wrapContentSize(unbounded = true)) { mixed(Color.White, tint, on) }
        }
        Box(Modifier.align(Alignment.BottomStart).offset(17.67.dp, (-17.67).dp).width(120.dp)) {
            var end by remember { mutableFloatStateOf(0f) }
            ControlText(chosen?.title ?: menu.title, Color.White, FontWeight.Medium, Modifier.width(106.dp), lines = 2, line = 16.67f,
                onLayout = { t -> end = (0 until t.lineCount).maxOf { t.getLineRight(it) } })
            Canvas(Modifier.align(Alignment.CenterStart).graphicsLayer { translationX = end }.width(ARROWS.dp).height(16.67.dp)) { drawArrows(this) }
        }
    }
}

private val MENU_ROW = Size(302f, 74f)
private const val WIDE_MENU_TOP = 12f
private const val MENU_STEP = 86f

internal object ControlMenuMotion {
    private val fan = GlassSpringTrack(0.0).apply { animate(0.0, 1.0, 0.76, 0.53) }
    private val text = GlassSpringTrack(0.0).apply { animate(0.0, 1.0, 0.80, 0.49) }
    fun row(i: Int, t: Double) = fan.value(t - 0.1 - 0.025 * (i - 1)).toFloat()
    fun text(i: Int, t: Double) = text.value(t - 0.15 - 0.025 * i).toFloat()
}
private const val MENU_SECONDS = 1.2

@Composable
private fun ExpandedMenu(menu: ControlItem.Menu, from: Rect, left: Float, gridWidth: Float, screenHeight: Float, floor: Float, inset: Float, wide: Boolean, progress: () -> Float, spring: ControlSpring, now: () -> Double) {
    val density = LocalDensity.current.density
    val n = menu.choices.size
    val total = n * MENU_STEP - (MENU_STEP - MENU_ROW.height)
    val room = if (menu.buttons.isEmpty()) inset else LABELED_BUTTON + inset
    var scrolled by remember { mutableFloatStateOf(0f) }
    val overflow = (if (wide) total + WIDE_MENU_TOP * 2 - screenHeight else total - (screenHeight - inset - 24f - room)).coerceAtLeast(0f)
    val limit by rememberUpdatedState(overflow)
    val scroll = rememberScrollableState { d -> val old = scrolled; scrolled = (old - d / density).coerceIn(0f, limit); (old - scrolled) * density }
    val scrolls = Modifier.scrollable(scroll, Orientation.Vertical, enabled = overflow > 0f)
    val top = if (wide) WIDE_MENU_TOP else if (overflow > 0f) inset + 24f else minOf((screenHeight - total) / 2f, screenHeight - room - total)
    val x = left + (gridWidth - MENU_ROW.width) / 2f
    fun way(i: Int): Float { val p = progress(); val f = if (i == 0) 1f else ControlMenuMotion.row(i, now() - spring.openedAt); return if (spring.closing) p * minOf(f, 1f) else if (i == 0) p else f }
    fun shown(i: Int): Float { val p = progress(); val f = ControlMenuMotion.text(i, now() - spring.openedAt).coerceIn(0f, 1f); return if (spring.closing) p.coerceIn(0f, 1f) * f else f }
    val presses = List(n) { remember(it) { mutableStateOf(false) } }
    val sizes = presses.map { pressed -> animateFloatAsState(if (pressed.value) 0.93f else 1f, spring(1f, 150f)) }
    fun rowFrame(i: Int): Rect {
        val p = progress(); val f = way(i)
        val o = Offset(lerp(from.left, x, p), lerp(from.top, top, p) + i * MENU_STEP * f - scrolled * p)
        return Rect(o, Size(lerp(from.width, MENU_ROW.width, f), lerp(from.height, MENU_ROW.height, f)))
    }
    fun pressedFrame(i: Int): Rect { val f = rowFrame(i); val s = sizes[i].value; return Rect(f.center - Offset(f.width * s / 2f, f.height * s / 2f), f.size * s) }
    val backdrop = requireGlassBackdrop(LocalGlassBackdrop.current)
    val renderer = rememberGlassRenderer(remember { GlassProfile.controlCenter(MENU_ROW.height) }, remember { GlassOptics.controlCenter(MENU_ROW.height) }, 0, null)
    val highlight = remember { filterPaint(HIGHLIGHT_MATRIX) }
    val button = remember { filterPaint(BUTTON_MATRIX) }
    val fade = remember { Paint() }
    val fadeOn = remember { Paint() }
    val picture = rememberGraphicsLayer()
    picture.compositingStrategy = CompositingStrategy.Offscreen
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { own = it }.drawBehind {
        val k = this.density
        val px = (0 until n).map { pressedFrame(it).let { f -> Rect(f.topLeft * k, f.size * k) } }
        if (px.isEmpty()) return@drawBehind
        picture.record(Density(k, fontScale), layoutDirection, IntSize(size.width.toInt(), size.height.toInt())) {
            val source = backdrop.coordinates; val self = own
            if (source == null || self == null || !source.isAttached || !self.isAttached || backdrop.size == IntSize.Zero) return@record
            renderer.setMaterial(GlassProfile.controlCenter(px[0].height / k), GlassOptics.controlCenter(px[0].height / k))
            val o = source.localPositionOf(self, Offset.Zero)
            val others = px.drop(1).reversed().map { GlassShapeUnion(it.translate(o), it.height / 2f, smoothnessDp = 0.01f) }
            translate(-o.x, -o.y) {
                renderer.draw(this, backdrop.layer, px[0].translate(o), px[0].height / 2f, viewport = Size(backdrop.size.width.toFloat(), backdrop.size.height.toFloat()),
                    union = others.firstOrNull(), more = others.drop(1), reserve = Size(MENU_ROW.width * 1.03f * k, (total + 2 * MENU_STEP) * k))
            }
        }
        val glass: DrawScope.() -> Unit = { drawLayer(picture) }
        fun outline(i: Int) = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(px[i], CornerRadius(px[i].height / 2f))) }
        val rows: DrawScope.() -> Unit = {
            glass()
            menu.choices.forEachIndexed { i, c -> if (c.isOn == true) {
                fadeOn.alpha = shown(i)
                drawIntoCanvas { it.saveLayer(px[i].inflate(k), fadeOn) }; drawFiltered(outline(i), highlight, glass); drawIntoCanvas { it.restore() }
            } }
        }
        val alphas = (0 until n).map { if (it == 0) 1f else shown(it) }
        if (alphas.all { it >= 1f }) rows()
        else for (i in n - 1 downTo 0) if (alphas[i] > 0f) {
            fade.alpha = alphas[i]
            drawIntoCanvas { it.saveLayer(px[i].inflate(2f * k), fade) }
            clipPath(Path().apply { val f = px[i].inflate(k); addRoundRect(androidx.compose.ui.geometry.RoundRect(f, CornerRadius(f.height / 2f))) }) { rows() }
            drawIntoCanvas { it.restore() }
        }
        val closed = 1f - progress()
        if (closed > 0.001f) {
            fade.alpha = closed.coerceIn(0f, 1f)
            val circle = faceCircle(px[0].topLeft, k)
            drawIntoCanvas { it.saveLayer(circle, fade) }
            drawFiltered(Path().apply { addOval(circle) }, if (menu.chosen != null) highlight else button, glass)
            drawIntoCanvas { it.restore() }
        }
    })
    Box(Modifier.framed(density) { Rect(rowFrame(0).topLeft, from.size) }.graphicsLayer { alpha = (1f - progress()).coerceIn(0f, 1f) }) { MenuFace(menu, Modifier.fillMaxSize(), fills = false) }
    menu.choices.forEachIndexed { i, choice -> key(choice.title) {
        val on = choice.isOn == true
        Box(Modifier.framed(density) { rowFrame(i) }.then(scrolls).pressesRow(presses[i]).controlAction(choice).graphicsLayer { alpha = shown(i); scaleX = sizes[i].value; scaleY = scaleX }) {
            Box(Modifier.requiredTopStart(MENU_ROW.width, MENU_ROW.height)) {
                choice.symbol?.let { Box(Modifier.offset(16.dp, 17.dp).size(40.dp), contentAlignment = Alignment.Center) { ControlSymbol(it, 1.22f, if (on) choice.tint else Color.White) } }
                val second = if (on) stringResource(R.string.blazeui_control_on) else choice.value
                Column(Modifier.offset(68.dp).width(166.dp).fillMaxHeight(), Arrangement.Center, Alignment.CenterHorizontally) {
                    ControlText(choice.title, if (on) Color.Black else Color.White, FontWeight.Medium, Modifier.height(20.dp), 15f)
                    if (!second.isNullOrEmpty()) ControlText(second, GlassListColors.secondaryLabel(!on), FontWeight.Normal, Modifier, 11f, lines = 2, line = 13f, align = TextAlign.Center)
                }
            }
        }
        choice.options?.let { options ->
            val label = stringResource(R.string.blazeui_control_expand)
            Box(Modifier.framed(density) { val f = rowFrame(i); Rect(Offset(f.right - 52f, f.center.y - 16f), Size(32f, 32f)) }.graphicsLayer { alpha = shown(i) }
                .clickable(role = Role.Button) { options() }.semantics { contentDescription = "${choice.title}: $label" }, contentAlignment = Alignment.Center) {
                ControlSymbol(BlazeSymbol.Ellipsis, 1.2f, if (on) GlassListColors.secondaryLabel(false) else Color.White)
            }
        }
    } }
    menu.buttons.forEachIndexed { i, control ->
        val width = if (wide) (gridWidth - MENU_ROW.width) / 2f else ControlGrid.WIDTH / menu.buttons.size
        val center = if (wide) x + MENU_ROW.width + width / 2f else left + ControlGrid.WIDTH / 2f + (i - (menu.buttons.size - 1) / 2f) * width
        val at = { val f = way(1); val o = rowFrame(0)
            val down = if (wide) screenHeight / 2f - LABELED_BUTTON / 2f + i * 118f - top else floor - 120.33f - top
            Offset(lerp(from.center.x, center, f), o.top + scrolled * progress() + down * f) }
        key(control.title) { LabeledRoundButton(control, 50f, ink = 13.67f, width, FontWeight.Normal, at) { shown(1) } }
    }
}

private fun Modifier.pressesRow(pressed: androidx.compose.runtime.MutableState<Boolean>): Modifier = composed {
    var touch by remember { mutableStateOf<GlassTouch?>(null) }
    val down = touch != null
    LaunchedEffect(down) { if (down) { delay(190); pressed.value = true } else pressed.value = false }
    glassTouch(true) { touch = it }
}

private fun DrawScope.drawRowsGlass(backdrop: GlassBackdrop, own: LayoutCoordinates?, renderer: GlassRenderer, rects: List<Rect>, radius: Float, reserve: Size) {
    val source = backdrop.coordinates ?: return
    val self = own ?: return
    val short = rects[0].minDimension / density
    if (!source.isAttached || !self.isAttached || backdrop.size == IntSize.Zero || short < 1f) return
    renderer.setMaterial(GlassProfile.controlCenter(short), GlassOptics.controlCenter(short))
    val o = source.localPositionOf(self, Offset.Zero)
    val others = rects.drop(1).map { GlassShapeUnion(it.translate(o), radius, smoothnessDp = 0.01f) }
    translate(-o.x, -o.y) {
        renderer.draw(this, backdrop.layer, rects[0].translate(o), radius, viewport = Size(backdrop.size.width.toFloat(), backdrop.size.height.toFloat()),
            union = others.firstOrNull(), more = others.drop(1), reserve = reserve)
    }
}

internal const val CONTROL_MARGIN = 4f

private fun grown(progress: Float): Float = progress.coerceIn(0f, 1f).let { if (it > 0.98f) 1f else it }

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

internal fun Modifier.framed(density: Float, frame: () -> Rect): Modifier = this.layout { m, c ->
    val f = frame()
    val p = m.measure(Constraints.fixed((f.width * density).roundToInt().coerceAtLeast(0), (f.height * density).roundToInt().coerceAtLeast(0)))
    layout(c.maxWidth, c.maxHeight) { p.place((f.left * density).roundToInt(), (f.top * density).roundToInt()) }
}

private fun Modifier.requiredTopStart(width: Float, height: Float): Modifier = this.layout { m, _ ->
    val p = m.measure(Constraints.fixed((width * density).roundToInt(), (height * density).roundToInt()))
    layout(p.width, p.height) { p.place(0, 0) }
}
