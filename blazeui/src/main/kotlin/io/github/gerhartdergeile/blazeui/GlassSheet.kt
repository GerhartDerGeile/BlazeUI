package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sign

/** Large: no glass, an opaque systemBackground surface ([largeColor]). */
object BlazeSheet {
    internal fun material(widthDp: Float, heightDp: Float, scale: Float, dark: Boolean,
        optics: GlassOptics = GlassOptics.sheet(dark = dark),
        captureScale: Float = GlassProfile.SHEET_CAPTURE_SCALE): Pair<GlassProfile, GlassOptics> {
        val shortSide = minOf(widthDp, heightDp) / scale
        val profile = GlassProfile.sheet(shortSide, dark, scale, captureScale)
        return profile to optics.copy(innerAmount = optics.innerAmount * scale, innerHeight = optics.innerHeight * scale)
    }

    /** Surface of the large detent. Not [elevated], as the full-screen sheet in landscape, dark is 0/0/0. */
    fun largeColor(dark: Boolean, elevated: Boolean = true): Color =
        if (dark) (if (elevated) Color(0xFF1C1C1E) else Color.Black) else Color.White

    /** Grabber colour on the glass detents. */
    fun grabberGlassColor(dark: Boolean): Color = if (dark) Color(197, 197, 200) else Color(118, 118, 121)
    /** Grabber colour on the opaque large detent. */
    fun grabberOpaqueColor(dark: Boolean): Color = if (dark) Color(101, 101, 106) else Color(195, 195, 196)

    /** Paints the opaque large surface with [alpha] over the glass, in the glass outline. */
    fun DrawScope.drawLargeSurface(rect: Rect, topRadiusPx: Float, bottomRadiusPx: Float, dark: Boolean, alpha: Float,
                                   elevated: Boolean = true, color: Color = largeColor(dark, elevated)) {
        if (alpha <= 0f) return
        val top = CornerRadius(topRadiusPx); val bottom = CornerRadius(bottomRadiusPx)
        val path = Path().apply { addRoundRect(RoundRect(rect, top, top, bottom, bottom)) }
        drawPath(path, color.copy(alpha = alpha.coerceIn(0f, 1f)))
    }
}

/**
 * State of one [BlazeSheet]: detent, height, presentation. Read in the layout and draw phases only, so a height change
 * does not recompose the sheet's content (performance).
 *
 * Without [initialDetent] the sheet opens at its smallest detent.
 */
@Stable
class BlazeSheetState(initialDetent: BlazeSheetDetent? = null, presented: Boolean = true) {
    private var selected by mutableStateOf(initialDetent)
    /** Detent the sheet rests in or is moving to; before the first layout without [initialDetent] [BlazeSheetDetent.Large]. */
    var detent: BlazeSheetDetent
        get() = selected ?: metrics?.smallest ?: BlazeSheetDetent.Large
        internal set(value) { selected = value; keyboardDetent = null }
    internal var keyboardDetent by mutableStateOf<BlazeSheetDetent?>(null)
    internal val restDetent: BlazeSheetDetent get() = keyboardDetent ?: detent
    /** Whether the sheet is shown or on its way in ([show] / [hide]). */
    var isPresented by mutableStateOf(presented)
        private set
    /** Whether anything of the sheet is on screen (false once it has slid out). */
    var isVisible by mutableStateOf(presented)
        internal set
    internal var height by mutableStateOf(Animatable(0f))
    internal var dragHeight by mutableStateOf<Float?>(null)
    internal val presentation = Animatable(0f)
    internal var opaque = Animatable(if (initialDetent?.isLarge == true) 1f else 0f)
    internal var settleFromBelow by mutableStateOf(false)
    internal var flex by mutableStateOf(GlassFlex.IDENTITY)
    internal var glow by mutableStateOf(GlassGlow.NONE)
    internal var metrics: GlassSheetMetrics? by mutableStateOf(null)
    private var attachedKey: Any? = null
    private var previousFullScreen = false
    internal var mover: ((BlazeSheetDetent) -> Unit)? = null

    /** False until the sheet has been laid out once; [heightDp] is meaningful only after that. */
    val isLaidOut: Boolean get() = metrics != null
    /** Visible height in dp (follows the finger while dragged). */
    val heightDp: Float get() = dragHeight ?: height.value
    /** True while a finger moves the sheet. */
    val isDragging: Boolean get() = dragHeight != null
    /** 0 off screen, 1 fully presented. */
    val presentationProgress: Float get() = presentation.value
    internal val slide: Boolean get() = dragHeight != null || settleFromBelow

    /** Window-relative top edge of the sheet at rest shape in dp (container coordinates), null before layout. */
    fun topDp(containerHeightDp: Float): Float? = metrics?.let { m ->
        val v = heightDp; val inset = m.inset(v, containerHeightDp)
        containerHeightDp - inset - v + (1f - presentation.value) * (v + inset)
    }

    internal fun forgetDetent() { selected = null; keyboardDetent = null }

    /** Slides the sheet in. */
    fun show() { isPresented = true }
    /** Slides the sheet out. */
    fun hide() { isPresented = false }

    internal val ownsBack: Boolean get() = isPresented || isVisible

    internal fun handleBack(interactiveDismissDisabled: Boolean) {
        if (isPresented && !interactiveDismissDisabled) hide()
    }
    /** Moves the sheet to [target] with UIKit's sheet spring. A detent the sheet does not have is ignored. */
    fun moveTo(target: BlazeSheetDetent) {
        if (metrics?.detents?.contains(target) == false) return
        mover?.invoke(target) ?: run { detent = target }
    }

    internal fun attach(m: GlassSheetMetrics, key: Any) {
        metrics = m
        if (key == attachedKey) return
        val first = attachedKey == null
        attachedKey = key
        selected?.let { s -> if (s !in m.detents) selected = m.detents.minBy { abs(m.height(it) - m.height(s)) } }
        height = Animatable(m.height(restDetent))
        if (first || m.fullScreen != previousFullScreen) opaque = Animatable(if (m.opaque(m.height(restDetent))) 1f else 0f)
        previousFullScreen = m.fullScreen
    }
}

/** [BlazeSheetState] that survives recomposition; without [initialDetent] the sheet opens at its smallest detent. */
@Composable
fun rememberBlazeSheetState(initialDetent: BlazeSheetDetent? = null, presented: Boolean = true): BlazeSheetState =
    remember { BlazeSheetState(initialDetent, presented) }

/** What a drag on the sheet's scrolling content does, as SwiftUI's `.presentationContentInteraction`. */
enum class BlazeSheetContentInteraction {
    /** Swiping up from the top of the content enlarges the sheet first (`.resizes`). */
    Resizes,
    /** Swiping only scrolls the content (`.scrolls`). */
    Scrolls,
}

/**
 * Whether touches behind a [BlazeSheet] pass through and when the background dims, as SwiftUI's
 * `.presentationBackgroundInteraction`.
 */
sealed class BlazeSheetBackgroundInteraction {
    /** SwiftUI `.automatic`: dims and intercepts touches behind the sheet; tapping behind dismisses if allowed. */
    data object Automatic : BlazeSheetBackgroundInteraction()
    /** SwiftUI `.disabled`: dims and intercepts touches behind the sheet at every detent. */
    data object Disabled : BlazeSheetBackgroundInteraction()
    /** SwiftUI `.enabled`: no dimming and touches behind the sheet always pass through. */
    data object Enabled : BlazeSheetBackgroundInteraction()
    /** SwiftUI `.enabled(upThrough)`: undimmed with pass-through up to [detent], dims and intercepts above it. */
    data class EnabledUpThrough(val detent: BlazeSheetDetent) : BlazeSheetBackgroundInteraction()
}

/**
 * The sheet's corner radius as SwiftUI's `.presentationCornerRadius(_)`:
 *
 * ```
 * // SwiftUI                          // Blaze
 * .sheet(isPresented: $show) {        BlazeButton("Sheet", Modifier.presentationCornerRadius(16.dp)
 *     Content()                           .sheet(show, { show = false },
 *         .presentationCornerRadius(16)       detents = listOf(BlazeSheetDetent.Medium, BlazeSheetDetent.Large)) { … }
 *         .presentationDetents([...])
 * }
 * ```
 *
 * SwiftUI puts it on the sheet's content; Blaze presents through [Modifier.sheet] on the presenting view (as it already
 * does for detents and drag indicator), so the modifier sits on that presenting chain, before `.sheet(...)`. It is also
 * read from the `modifier` of [BlazeSheet] itself. [radius] null (or no modifier at all) keeps the iOS automatic
 * corners — top 38 pt in sheet units, bottom from the display corner (see [GlassSheetMetrics.radius]); an explicit
 * value replaces them as described there. [Dp.Unspecified] is treated like null; it never becomes a numerical corner
 * radius.
 *
 * Resolution, everywhere: the last `presentationCornerRadius` on the modifier chain wins (a trailing null or
 * [Dp.Unspecified] resets to automatic); with none, the iOS automatic corners stay. There is deliberately no second
 * `cornerRadius = …` argument form: the modifier is the only public spelling, exactly as SwiftUI has only
 * `.presentationCornerRadius(_)`.
 */
fun Modifier.presentationCornerRadius(radius: Dp?): Modifier =
    this then PresentationCornerRadiusElement(radius?.takeUnless { it.value.isNaN() })

private data class PresentationCornerRadiusElement(val radius: Dp?) :
    androidx.compose.ui.node.ModifierNodeElement<PresentationCornerRadiusNode>() {
    override fun create() = PresentationCornerRadiusNode()
    override fun update(node: PresentationCornerRadiusNode) = Unit
}

private class PresentationCornerRadiusNode : Modifier.Node()

internal fun presentationCornerRadiusOf(modifier: Modifier): Dp? {
    class Given(val radius: Dp?)
    return modifier.foldIn(null as Given?) { acc, e ->
        (e as? PresentationCornerRadiusElement)?.let { Given(it.radius) } ?: acc
    }?.radius
}

internal fun resolvePresentationCornerRadius(explicit: Dp?, modifier: Modifier): Dp? =
    explicit ?: presentationCornerRadiusOf(modifier)

/**
 * SwiftUI's `Material` shape styles (`.regularMaterial`, `.thinMaterial`, …) as the argument of
 * [Modifier.presentationBackground].
 *
 * Blaze has no UIBlurEffect surface, so each case is drawn with the closest existing glass profile and a face-fill tint
 * alpha (see [profileKind]/[tintAlpha]) — that drawing translation is
 */
enum class BlazeMaterial {
    /** SwiftUI `.ultraThinMaterial`. */
    UltraThin,
    /** SwiftUI `.thinMaterial`. */
    Thin,
    /** SwiftUI `.regularMaterial`. */
    Regular,
    /** SwiftUI `.thickMaterial`. */
    Thick,
    /** SwiftUI `.ultraThickMaterial`. */
    UltraThick,
    /** SwiftUI `.bar` (`Material.bar`), which SwiftUI offers on iOS and macOS only. */
    Bar,
}

internal sealed interface PresentationBackground {
    data class ReplacementColor(val color: Color) : PresentationBackground
    data class StyleColor(val color: Color) : PresentationBackground
    data class StyleBrush(val brush: Brush) : PresentationBackground
    data class StyleMaterial(val material: BlazeMaterial) : PresentationBackground
    data class Surface(val alignment: Alignment, val content: @Composable () -> Unit) : PresentationBackground
}

/**
 * The sheet's own background as SwiftUI's `.presentationBackground(_)`:
 *
 * ```
 * // SwiftUI                          // Blaze
 * .sheet(isPresented: $show) {        BlazeButton("Sheet", Modifier.presentationBackground(Color.blue)
 *     Content()                           .sheet(show, { show = false },
 *         .presentationBackground(.blue)    detents = listOf(BlazeSheetDetent.Medium, BlazeSheetDetent.Large)) { … }
 *         .presentationDetents([...])
 * }
 * ```
 *
 * SwiftUI puts it on the sheet's content; Blaze presents through [Modifier.sheet] on the presenting view (as for
 * detents, drag indicator and corner radius), so the modifier sits on that presenting chain, before `.sheet(...)`. It
 * is also read from the `modifier` of [BlazeSheet] itself. Resolution, everywhere: the last `presentationBackground` on
 * the modifier chain wins; with none, the iOS per-detent default stays (medium: the sheet's own glass; large: opaque
 * systemBackground, see [BlazeSheet.largeColor]). There is no detent argument and no nil form, exactly as SwiftUI has
 * none. The dimming behind the sheet is a different modifier ([BlazeSheetBackgroundInteraction], SwiftUI
 * `.presentationBackgroundInteraction`) and is unchanged.
 */
fun Modifier.presentationBackground(color: Color): Modifier =
    this then PresentationBackgroundElement(PresentationBackground.StyleColor(color))

/** Gradient form of [presentationBackground]. */
fun Modifier.presentationBackground(brush: Brush): Modifier =
    this then PresentationBackgroundElement(PresentationBackground.StyleBrush(brush))

/** Material form of [presentationBackground] (SwiftUI `.presentationBackground(.regularMaterial)`). */
fun Modifier.presentationBackground(material: BlazeMaterial): Modifier =
    this then PresentationBackgroundElement(PresentationBackground.StyleMaterial(material))

/**
 * View form of [presentationBackground] (SwiftUI `.presentationBackground(alignment) { … }`, alignment defaulting to
 * `.center`): [content] is laid out behind the sheet's content, aligned inside the sheet surface by [alignment] and
 * clipped to the sheet's corners like the content.
 */
fun Modifier.presentationBackground(
    alignment: Alignment = Alignment.Center,
    content: @Composable () -> Unit,
): Modifier = this then PresentationBackgroundElement(PresentationBackground.Surface(alignment, content))

private data class PresentationBackgroundElement(val background: PresentationBackground) :
    androidx.compose.ui.node.ModifierNodeElement<PresentationBackgroundNode>() {
    override fun create() = PresentationBackgroundNode()
    override fun update(node: PresentationBackgroundNode) = Unit
}

private class PresentationBackgroundNode : Modifier.Node()

internal fun presentationBackgroundOf(modifier: Modifier): PresentationBackground? =
    modifier.foldIn(null as PresentationBackground?) { acc, e ->
        (e as? PresentationBackgroundElement)?.background ?: acc
    }

internal fun resolveSheetPresentationBackground(explicitColor: Color?, modifier: Modifier): PresentationBackground? =
    if (explicitColor == null) presentationBackgroundOf(modifier) else PresentationBackground.ReplacementColor(explicitColor)

internal fun Modifier.presentationBackgroundElement(background: PresentationBackground?): Modifier =
    if (background == null) this else this then PresentationBackgroundElement(background)

internal fun BlazeMaterial.profileKind(): GlassMaterialKind = when (this) {
    BlazeMaterial.UltraThin -> GlassMaterialKind.CLEAR
    BlazeMaterial.Thin, BlazeMaterial.Regular, BlazeMaterial.Thick, BlazeMaterial.UltraThick -> GlassMaterialKind.REGULAR
    BlazeMaterial.Bar -> GlassMaterialKind.REGULAR
}

internal fun BlazeMaterial.tintAlpha(dark: Boolean): Float = when (this) {
    BlazeMaterial.UltraThin -> if (dark) 0.15f else 0.35f
    BlazeMaterial.Thin, BlazeMaterial.Regular -> if (dark) 0.29f else 0.68f
    BlazeMaterial.Thick, BlazeMaterial.UltraThick -> if (dark) 0.40f else 0.80f
    BlazeMaterial.Bar -> if (dark) 0.29f else 0.68f
}

/**
 * SwiftUI `.sheet(isPresented:onDismiss)`: presents a glass sheet over the enclosing [BlazeUI] host, regardless
 * of where this modifier sits in the tree (e.g. on a button, a list or a [BlazeNavigationStack]). Without a [state]
 * every presentation opens at the smallest detent, as SwiftUI builds a new sheet each time.
 *
 * ```
 * BlazeNavigationStack(path) { … }
 *     // or on the button that opens it:
 *     Modifier.sheet(isAddingNote, { isAddingNote = false },
 *         detents = listOf(BlazeSheetDetent.Medium, BlazeSheetDetent.Large)) {
 *         NewNoteForm()
 *     }
 * ```
 */
fun Modifier.sheet(
    isPresented: Boolean,
    onDismiss: (() -> Unit)? = null,
    detents: List<BlazeSheetDetent> = listOf(BlazeSheetDetent.Large),
    state: BlazeSheetState? = null,
    dragIndicator: Boolean = detents.size > 1,
    backgroundInteraction: BlazeSheetBackgroundInteraction = BlazeSheetBackgroundInteraction.Automatic,
    contentInteraction: BlazeSheetContentInteraction = BlazeSheetContentInteraction.Resizes,
    interactiveDismissDisabled: Boolean = false,
    scrollState: ScrollState? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    navigationTransition: BlazeNavigationTransition = BlazeNavigationTransition.Automatic,
    header: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
): Modifier {
    val radius = presentationCornerRadiusOf(this)
    val background = presentationBackgroundOf(this)
    return composed {
        BlazeSheet(
            isPresented = isPresented,
            modifier = Modifier.presentationCornerRadius(radius).presentationBackgroundElement(background),
            onDismiss = onDismiss,
            detents = detents,
            state = state,
            dragIndicator = dragIndicator,
            backgroundInteraction = backgroundInteraction,
            contentInteraction = contentInteraction,
            interactiveDismissDisabled = interactiveDismissDisabled,
            scrollState = scrollState ?: rememberScrollState(),
            contentPadding = contentPadding,
            navigationTransition = navigationTransition,
            header = header,
            content = content,
        )
        this
    }
}

/**
 * Glass sheet as SwiftUI's `.sheet(isPresented:onDismiss)`, shown while [isPresented] is true. [onDismiss] runs
 * once the sheet has slid out (either programmatically or by swiping down when [interactiveDismissDisabled] is false).
 * Inside a [BlazeUI] host the sheet is presented above all of the host's content, regardless of where it is called.
 * Without a [state] every presentation opens at the smallest detent, as SwiftUI builds a new sheet each time; pass a
 * [state] to keep the detent between presentations, as with `.presentationDetents(_:selection)`.
 */
@Composable
fun BlazeSheet(
    isPresented: Boolean,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
    detents: List<BlazeSheetDetent> = listOf(BlazeSheetDetent.Large),
    state: BlazeSheetState? = null,
    dragIndicator: Boolean = detents.size > 1,
    backgroundInteraction: BlazeSheetBackgroundInteraction = BlazeSheetBackgroundInteraction.Automatic,
    contentInteraction: BlazeSheetContentInteraction = BlazeSheetContentInteraction.Resizes,
    interactiveDismissDisabled: Boolean = false,
    scrollState: ScrollState = rememberScrollState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onTopChanged: ((Float) -> Unit)? = null,
    navigationTransition: BlazeNavigationTransition = BlazeNavigationTransition.Automatic,
    presentationBackground: Color? = null,
    header: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val ownState = rememberBlazeSheetState(presented = isPresented)
    val state = state ?: ownState
    val forgets = state === ownState
    LaunchedEffect(isPresented) { if (isPresented) state.show() else state.hide() }
    val dismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(state) {
        var wasVisible = state.isVisible
        snapshotFlow { state.isVisible }.collect { visible ->
            if (wasVisible && !visible) { if (forgets) state.forgetDetent(); dismiss?.invoke() }
            wasVisible = visible
        }
    }
    BlazeSheet(state, modifier, detents, dragIndicator, backgroundInteraction, contentInteraction,
        interactiveDismissDisabled, scrollState, contentPadding, onTopChanged, navigationTransition, presentationBackground, header, content)
}

/**
 * Glass sheet as SwiftUI's `.sheet { … }` with `.presentationDetents(detents, selection)`,
 * `.presentationDragIndicator`, `.presentationBackgroundInteraction`, `.presentationContentInteraction` and
 * `.interactiveDismissDisabled`: floating glass detents that scale with the height, an opaque large detent, the iOS
 * drag (10 pt hysteresis, rubber band, release physics, springs), deformation and glow under the finger, dimming behind
 * and a grabber that cycles the detents on tap.
 */
@Composable
fun BlazeSheet(
    state: BlazeSheetState,
    modifier: Modifier = Modifier,
    detents: List<BlazeSheetDetent> = listOf(BlazeSheetDetent.Large),
    dragIndicator: Boolean = detents.size > 1,
    backgroundInteraction: BlazeSheetBackgroundInteraction = BlazeSheetBackgroundInteraction.Automatic,
    contentInteraction: BlazeSheetContentInteraction = BlazeSheetContentInteraction.Resizes,
    interactiveDismissDisabled: Boolean = false,
    scrollState: ScrollState = rememberScrollState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onTopChanged: ((Float) -> Unit)? = null,
    navigationTransition: BlazeNavigationTransition = BlazeNavigationTransition.Automatic,
    presentationBackground: Color? = null,
    header: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val host = LocalGlassPresentationHost.current
    val sheet: @Composable () -> Unit = {
        val dark = isBlazeDark()
        val dismiss = remember(state) { BlazeDismissAction { state.hide() } }
        val hostBackdrop = host?.backdrop ?: requireGlassBackdrop(LocalGlassBackdrop.current)
        GlassBackHandler(state.ownsBack) { state.handleBack(interactiveDismissDisabled) }
        BlazeSheet(state, backdrop = hostBackdrop, optics = GlassOptics.sheet(dark = dark), modifier = modifier, dark = dark, detents = detents,
            dragIndicator = dragIndicator, backgroundInteraction = backgroundInteraction,
            expandsOnScroll = contentInteraction == BlazeSheetContentInteraction.Resizes,
            interactiveDismissDisabled = interactiveDismissDisabled,
            scrollState = scrollState, contentPadding = contentPadding, onTopChanged = onTopChanged,
            navigationTransition = navigationTransition, presentationBackground = presentationBackground,
            cornerRadius = presentationCornerRadiusOf(modifier),
            header = { val column = this; CompositionLocalProvider(LocalBlazeDismissAction provides dismiss, LocalGlassNavigationItem provides null,
                LocalGlassContentPadding provides null, LocalScrollDetents provides null, LocalTabBarBottomClearance provides 0f) { column.header() } },
            content = { val column = this; CompositionLocalProvider(LocalBlazeDismissAction provides dismiss, LocalGlassNavigationItem provides null,
                LocalGlassContentPadding provides null, LocalScrollDetents provides null, LocalTabBarBottomClearance provides 0f) { column.content() } })
    }
    if (host != null) HostedPresentation(sheet) else sheet()
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun BlazeSheet(
    state: BlazeSheetState,
    backdrop: GlassBackdrop = requireGlassBackdrop(LocalGlassBackdrop.current),
    optics: GlassOptics,
    modifier: Modifier = Modifier,
    dark: Boolean = isBlazeDark(),
    detents: List<BlazeSheetDetent> = listOf(BlazeSheetDetent.Large),
    dragIndicator: Boolean = detents.size > 1,
    backgroundInteraction: BlazeSheetBackgroundInteraction = BlazeSheetBackgroundInteraction.EnabledUpThrough(BlazeSheetDetent.Medium),
    expandsOnScroll: Boolean = true,
    interactiveDismissDisabled: Boolean = true,
    scrollState: ScrollState = rememberScrollState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    captureScale: Float = GlassProfile.SHEET_CAPTURE_SCALE,
    diagnostic: Int = 0,
    transparent: Boolean = false,
    onTopChanged: ((Float) -> Unit)? = null,
    trace: ((event: String, details: String) -> Unit)? = null,
    navigationTransition: BlazeNavigationTransition = BlazeNavigationTransition.Automatic,
    presentationBackground: Color? = null,
    cornerRadius: Dp? = null,
    header: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current.density
    val container = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Box(Modifier.excludedFromBackdrop(backdrop).then(modifier).fillMaxSize().onSizeChanged { size = it }.onGloballyPositioned { container[0] = it }) {
        val heightDp = size.height / density; val widthDp = size.width / density
        if (heightDp <= 47f) return@Box
        val fullScreen = isCompactHeight()
        val resolvedCornerRadius = resolvePresentationCornerRadius(cornerRadius, modifier)
        val resolvedBackground = resolveSheetPresentationBackground(presentationBackground, modifier)
        val key = listOf(heightDp, widthDp, detents, fullScreen, resolvedCornerRadius)
        val metrics = remember(key) {
            GlassSheetMetrics(heightDp, widthDp, detents, fullScreen, resolvedCornerRadius?.value)
        }
        remember(state, metrics) { state.attach(metrics, key); metrics }
        SheetBody(state, backdrop, metrics, heightDp, widthDp, container, dark, dragIndicator && !fullScreen, backgroundInteraction,
            expandsOnScroll, interactiveDismissDisabled, scrollState,
            contentPadding, optics, captureScale, diagnostic, transparent, onTopChanged, trace, navigationTransition, resolvedBackground, header, content)
    }
}

private const val FULL_SCREEN_ZOOM_END_MS = 820L

private data class SheetMorphFrame(
    val rect: Rect,
    val topRadiusPx: Float,
    val bottomRadiusPx: Float,
    val dstRect: Rect,
    val p: Float,
)

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class)
@Composable
private fun SheetBody(
    state: BlazeSheetState, backdrop: GlassBackdrop, metrics: GlassSheetMetrics,
    containerHeightDp: Float, containerWidthDp: Float, container: Array<LayoutCoordinates?>, dark: Boolean,
    dragIndicator: Boolean, backgroundInteraction: BlazeSheetBackgroundInteraction,
    expandsOnScroll: Boolean, interactiveDismissDisabled: Boolean, scrollState: ScrollState, contentPadding: PaddingValues,
    optics: GlassOptics, captureScale: Float, diagnostic: Int, transparent: Boolean,
    onTopChanged: ((Float) -> Unit)?, trace: ((String, String) -> Unit)?,
    navigationTransition: BlazeNavigationTransition,
    presentationBackground: PresentationBackground?,
    header: @Composable ColumnScope.() -> Unit, content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current.density
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val zoom = navigationTransition as? BlazeNavigationTransition.Zoom
    val zoomSource = zoom?.let { it.namespace.transitionSources[it.sourceID] }
    var morphSourceRect by remember(zoom) { mutableStateOf<Rect?>(null) }
    var dismissFromRect by remember(zoom) { mutableStateOf<Rect?>(null) }
    var dismissTopRadiusPx by remember(zoom) { mutableFloatStateOf(0f) }
    var dismissBottomRadiusPx by remember(zoom) { mutableFloatStateOf(0f) }
    DisposableEffect(zoomSource) { onDispose { zoomSource?.hidden = false } }
    var fullScreenCornerHold by remember(zoom) { mutableStateOf(false) }
    fun morphTargetRadiusPx(atRest: Float) = if (metrics.fullScreen) DISPLAY_CORNER_RADIUS * density else atRest

    fun currentVisualRectPx(): Rect {
        val v = state.heightDp
        val base = metrics.rect(containerWidthDp * density, density, v, state.slide)
        val f = state.flex; val cs = metrics.contentScale(v, containerHeightDp)
        val c = base.center + Offset((f.driftX * cs).toFloat() * density, (f.driftY * cs).toFloat() * density)
        val hw = base.width * f.scaleX.toFloat() / 2f; val hh = base.height * f.scaleY.toFloat() / 2f
        return Rect(c.x - hw, c.y - hh, c.x + hw, c.y + hh)
    }

    fun morphFrame(): SheetMorphFrame? {
        if (zoom == null) return null
        val pRaw = state.presentation.value
        val active = dismissFromRect != null || !state.isPresented || pRaw < 0.999f || pRaw > 1.001f || fullScreenCornerHold
        if (!active) return null
        val src = zoomSource?.boundsIn(container[0]) ?: morphSourceRect ?: return null
        val v = state.heightDp
        val dst = dismissFromRect ?: metrics.rect(containerWidthDp * density, density, v, state.slide)
        val dstTop = if (dismissFromRect != null) dismissTopRadiusPx else morphTargetRadiusPx(metrics.radius(v, containerHeightDp) * density)
        val dstBot = if (dismissFromRect != null) dismissBottomRadiusPx else morphTargetRadiusPx(metrics.bottomRadius(v, containerHeightDp) * density)
        val srcCorner = zoomSource?.cornerRadiusDp?.times(density) ?: (minOf(src.width, src.height) / 2f)
        val pc = pRaw.coerceIn(0f, 1f)
        val tw = (pRaw * (0.68f + 0.32f * pc)).coerceAtLeast(0f)
        val th = pRaw.coerceAtLeast(0f)
        val sinArc = kotlin.math.sin(pc * Math.PI.toFloat())
        val yArc = if (abs(dst.center.y - src.center.y) > 80f * density) 0.08f * sinArc else 0f
        val ty = pRaw + yArc
        val w = (src.width + (dst.width - src.width) * tw).coerceAtLeast(1f)
        val h = (src.height + (dst.height - src.height) * th).coerceAtLeast(1f)
        val cx = src.center.x + (dst.center.x - src.center.x) * pRaw
        val cy = src.center.y + (dst.center.y - src.center.y) * ty
        val rect = Rect(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
        val maxR = minOf(w, h) / 2f
        val topR = (srcCorner + (dstTop - srcCorner) * pc).coerceIn(0f, maxR)
        val botR = (srcCorner + (dstBot - srcCorner) * pc).coerceIn(0f, maxR)
        return SheetMorphFrame(rect, topR, botR, dst, pc)
    }

    var contentFocused by remember(state) { mutableStateOf(false) }
    fun endEditing() {
        focusManager.clearFocus()
        keyboardController?.hide()
    }
    var presentationJob by remember { mutableStateOf<Job?>(null) }
    fun present(open: Boolean) {
        presentationJob?.cancel()
        if (open) {
            val fresh = !state.isVisible
            if (zoom != null) {
                zoomSource?.hidden = true
                morphSourceRect = zoomSource?.boundsIn(container[0])
                dismissFromRect = null
            }
            state.isVisible = true
            presentationJob = scope.launch {
                if (fresh) {
                    val restH = metrics.height(state.detent, containerHeightDp)
                    state.height.snapTo(restH)
                    state.dragHeight = null
                    state.opaque.snapTo(if (metrics.opaque(restH, containerHeightDp)) 1f else 0f)
                }
                val spec = if (zoom != null) GlassTransitionSpecs.sheetMorphOpenSpring
                    else spring(dampingRatio = 1f, stiffness = metrics.springStiffness)
                val start = System.nanoTime()
                fullScreenCornerHold = zoom != null && metrics.fullScreen
                try {
                    state.presentation.animateTo(1f, spec)
                    if (fullScreenCornerHold) delay((FULL_SCREEN_ZOOM_END_MS - (System.nanoTime() - start) / 1_000_000).coerceAtLeast(0))
                } finally { fullScreenCornerHold = false }
            }
        } else {
            if (contentFocused) endEditing()
            if (zoom != null && state.isVisible) {
                dismissFromRect = currentVisualRectPx()
                dismissTopRadiusPx = morphTargetRadiusPx(metrics.radius(state.heightDp, containerHeightDp) * density)
                dismissBottomRadiusPx = morphTargetRadiusPx(metrics.bottomRadius(state.heightDp, containerHeightDp) * density)
                morphSourceRect = zoomSource?.boundsIn(container[0]) ?: morphSourceRect
            }
            presentationJob = scope.launch {
                val spec = if (zoom != null) GlassTransitionSpecs.sheetMorphCloseSpring
                    else spring(dampingRatio = 1f, stiffness = metrics.springStiffness)
                state.presentation.animateTo(0f, spec)
                if (!state.isPresented) {
                    zoomSource?.hidden = false
                    dismissFromRect = null
                    state.isVisible = false
                }
            }
        }
    }
    LaunchedEffect(state, state.isPresented) { present(state.isPresented) }
    var lastSettleByKeyboard by remember(state) { mutableStateOf(false) }
    LaunchedEffect(state, containerHeightDp, metrics) {
        snapshotFlow { metrics.opaque(if (state.dragHeight != null) state.heightDp else metrics.height(state.restDetent, containerHeightDp), containerHeightDp) }.collectLatest { opaque ->
            val k = if (state.dragHeight == null && lastSettleByKeyboard) SHEET_KEYBOARD_STIFFNESS else SHEET_OPAQUE_STIFFNESS
            state.opaque.animateTo(if (opaque) 1f else 0f, spring(dampingRatio = 1f, stiffness = k))
        }
    }
    var motionJob by remember { mutableStateOf<Job?>(null) }
    var scrollGestureStartPx by remember { mutableIntStateOf(0) }
    fun settle(target: BlazeSheetDetent, velocity: Float = 0f, keyboard: Boolean = false, useKeyboardSpring: Boolean = keyboard) {
        val from = state.heightDp
        motionJob?.cancel()
        lastSettleByKeyboard = useKeyboardSpring
        if (keyboard) state.keyboardDetent = target else state.detent = target
        state.settleFromBelow = from < metrics.height(metrics.smallest, containerHeightDp) - 0.01f
        motionJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            state.height.snapTo(from)
            state.dragHeight = null
            val damping = if (useKeyboardSpring) 1f else if (metrics.highSpeed(velocity)) IosSheetSpring.dampingRatioHighSpeed else IosSheetSpring.dampingRatioNormal
            val stiffness = if (useKeyboardSpring) SHEET_KEYBOARD_STIFFNESS else metrics.springStiffness
            state.height.animateTo(metrics.height(target, containerHeightDp),
                spring(dampingRatio = damping, stiffness = stiffness),
                initialVelocity = velocity * metrics.contentScale(from, containerHeightDp))
        }
    }
    SideEffect { state.mover = { settle(it) } }
    val imeTarget = WindowInsets.imeAnimationTarget
    val imeDensity = LocalDensity.current
    val keyboardUp by remember(state, imeTarget) { derivedStateOf { imeTarget.getBottom(imeDensity) > 0 } }
    LaunchedEffect(state, metrics, keyboardUp && contentFocused) {
        if (keyboardUp && contentFocused) {
            if (state.restDetent != metrics.largest) settle(metrics.largest, keyboard = true)
        } else if (state.keyboardDetent != null) {
            state.keyboardDetent = null
            settle(state.detent, useKeyboardSpring = true)
        }
    }
    DisposableEffect(state) { onDispose { state.mover = null } }
    fun releaseGesture(source: String, sheetHeight: Float, velocity: Float) {
        if (!interactiveDismissDisabled && metrics.shouldDismissOnRelease(sheetHeight, velocity, containerHeightDp)) {
            trace?.invoke("SHEET_RELEASE", "source=$source heightDp=$sheetHeight velocityDpSec=$velocity target=DISMISS")
            if (shouldEndEditingOnSheetRelease(contentFocused, state.restDetent, targetDetent = null)) endEditing()
            val from = state.heightDp
            motionJob?.cancel()
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                state.height.snapTo(from)
                state.dragHeight = null
            }
            state.hide()
            return
        }
        val decision = metrics.release(sheetHeight, velocity, containerHeightDp)
        val target = metrics.detents[decision.targetIndex]
        trace?.invoke("SHEET_RELEASE", "source=$source " +
            "heightDp=${decision.unconstrainedHeightDp} velocityDpSec=${decision.velocityDpSec} " +
            "effectiveDpSec=${decision.effectiveVelocityDpSec} projectedDp=${decision.projectedHeightDp} " +
            "target=$target reason=${decision.reason}")
        if (shouldEndEditingOnSheetRelease(contentFocused, state.restDetent, target)) endEditing()
        settle(target, velocity)
    }
    fun cycleDetent() {
        if (contentFocused) {
            endEditing()
            return
        }
        settle(metrics.detents[(metrics.detents.indexOf(state.detent) + 1) % metrics.detents.size])
    }
    fun beginDrag() {
        val current = metrics.visibleHeight(state.heightDp, state.presentation.value)
        presentationJob?.cancel()
        scope.launch(start = CoroutineStart.UNDISPATCHED) { state.presentation.snapTo(1f) }
        motionJob?.cancel()
        state.dragHeight = current
    }
    var sheetDragging by remember(state) { mutableStateOf(false) }
    val scrollConnection = remember(state, scrollState, containerHeightDp, density, expandsOnScroll, interactiveDismissDisabled, metrics) {
        object : NestedScrollConnection {
            var rawSheet = 0f
            var startSheet = 0f
            fun maxSheet() = if (expandsOnScroll) metrics.sheetDetent(metrics.largest, containerHeightDp) else startSheet
            fun move(deltaPx: Float): Offset {
                if (!sheetDragging) {
                    beginDrag()
                    sheetDragging = true
                    startSheet = metrics.sheetHeight(state.heightDp, containerHeightDp)
                    rawSheet = startSheet
                }
                val cap = maxSheet()
                val nextRaw = rawSheet - deltaPx / density
                if (nextRaw > cap) {
                    val consumedDp = (cap - rawSheet).coerceAtLeast(0f)
                    rawSheet = cap
                    state.dragHeight = metrics.visibleFromSheet(metrics.resistedSheet(rawSheet, !interactiveDismissDisabled, containerHeightDp), containerHeightDp)
                    return Offset(0f, -consumedDp * density)
                }
                rawSheet = nextRaw
                state.dragHeight = metrics.visibleFromSheet(metrics.resistedSheet(rawSheet, !interactiveDismissDisabled, containerHeightDp), containerHeightDp)
                return Offset(0f, deltaPx)
            }
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y >= 0f) return Offset.Zero
                return if (sheetDragging) {
                    if (rawSheet < maxSheet()) move(available.y) else Offset.Zero
                } else if (scrollGestureStartPx == 0 && expandsOnScroll && state.heightDp < metrics.height(metrics.largest, containerHeightDp)) {
                    move(available.y)
                } else Offset.Zero
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                if (source == NestedScrollSource.UserInput && (sheetDragging || (scrollGestureStartPx == 0 && scrollState.value == 0)) && available.y > 0f)
                    move(available.y) else Offset.Zero
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!sheetDragging) return Velocity.Zero
                sheetDragging = false
                val atCap = rawSheet >= maxSheet() - 0.5f
                if (atCap && available.y < 0f) {
                    if (expandsOnScroll) settle(metrics.largest) else settle(state.detent)
                    return Velocity.Zero
                }
                val velocity = -available.y / density
                releaseGesture("scroll", rawSheet, velocity)
                return available
            }
            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = Velocity.Zero
        }
    }
    var inputTracker by remember { mutableStateOf<android.view.VelocityTracker?>(null) }
    var downRawY by remember { mutableFloatStateOf(0f) }
    var downSheet by remember { mutableFloatStateOf(0f) }
    var panning by remember { mutableStateOf(false) }
    var headerActive by remember { mutableStateOf(false) }
    var rawSheet by remember { mutableFloatStateOf(0f) }
    DisposableEffect(state) { onDispose { inputTracker?.recycle(); inputTracker = null } }
    val headerDrag = Modifier.pointerInteropFilter { event ->
        fun sample() {
            val copy = android.view.MotionEvent.obtain(event)
            copy.offsetLocation(event.rawX - event.x, event.rawY - event.y)
            inputTracker?.addMovement(copy); copy.recycle()
        }
        fun travel() = (downRawY - event.rawY) / density
        fun follow() {
            val t = travel()
            if (!panning && abs(t) >= SHEET_PAN_HYSTERESIS) panning = true
            if (panning) {
                rawSheet = downSheet + t - SHEET_PAN_HYSTERESIS * sign(t)
                state.dragHeight = metrics.visibleFromSheet(metrics.resistedSheet(rawSheet, !interactiveDismissDisabled, containerHeightDp), containerHeightDp)
            }
        }
        when (event.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                beginDrag(); inputTracker?.recycle(); inputTracker = android.view.VelocityTracker.obtain()
                downRawY = event.rawY; downSheet = metrics.sheetHeight(state.heightDp, containerHeightDp); rawSheet = downSheet
                panning = false; headerActive = true; sample(); true
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                if (inputTracker == null) false else { sample(); follow(); true }
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                if (inputTracker == null) false else {
                    sample(); follow()
                    inputTracker!!.computeCurrentVelocity(1000)
                    val velocity = if (event.actionMasked == android.view.MotionEvent.ACTION_UP) -inputTracker!!.yVelocity / density else 0f
                    inputTracker?.recycle(); inputTracker = null; headerActive = false
                    if (!panning && dragIndicator && event.actionMasked == android.view.MotionEvent.ACTION_UP) cycleDetent()
                    else releaseGesture("header-screen", rawSheet, velocity)
                    true
                }
            }
            else -> inputTracker != null
        }
    }
    val sheetFlex = remember(state) { GlassSheetFlex() }
    val sheetGlow = remember(state) { GlassSheetGlow() }
    val glowEffect = remember { GlassGlowEffect() }
    val finger = remember(state) { FloatArray(6) }
    fun sheetTop() = containerHeightDp - metrics.inset(state.heightDp, containerHeightDp) - state.heightDp
    fun attached() = metrics.inset(state.heightDp, containerHeightDp) <= 0f
    fun sheetRectDp(): Rect {
        val v = state.heightDp; val inset = metrics.inset(v, containerHeightDp); val cs = metrics.contentScale(v, containerHeightDp)
        val shown = metrics.shown(v, containerHeightDp, state.slide)
        val presDrop = (1f - state.presentation.value) * (shown + inset)
        val gLeft = inset; val gTop = containerHeightDp - inset - v + presDrop
        val gWidth = containerWidthDp - 2f * inset
        val f = state.flex
        val cx = gLeft + gWidth / 2f + (f.driftX * cs).toFloat()
        val cy = gTop + shown / 2f + (f.driftY * cs).toFloat()
        val hw = gWidth * f.scaleX.toFloat() / 2f; val hh = shown * f.scaleY.toFloat() / 2f
        return Rect(cx - hw, cy - hh, cx + hw, cy + hh)
    }
    fun toSheetPt(xDp: Float, yDp: Float): Pair<Double, Double> {
        val cs = metrics.contentScale(state.heightDp, containerHeightDp).toDouble()
        val f = state.flex; val r = sheetRectDp()
        return ((xDp - r.left) / (cs * f.scaleX)) to ((yDp - r.top) / (cs * f.scaleY))
    }
    fun unscaledSheetHeight(): Double {
        val cs = metrics.contentScale(state.heightDp, containerHeightDp).toDouble()
        return metrics.shown(state.heightDp, containerHeightDp, state.slide).toDouble() / cs
    }
    fun flexAt(nanos: Long) {
        val cs = metrics.contentScale(state.heightDp, containerHeightDp)
        val top = sheetTop()
        val bottom = top + metrics.shown(state.heightDp, containerHeightDp, state.slide)
        val travel = if (finger[3] > 0f) (finger[1] - finger[0]) / cs else 0f
        val inside = if (finger[3] > 0f) travel - (top - finger[2]) / cs else 0f
        val f = sheetFlex.step(nanos, containerWidthDp.toDouble(), metrics.sheetHeight(state.heightDp, containerHeightDp).toDouble(),
            containerWidthDp / 2.0, (top + bottom) / 2.0, 0.0, travel.toDouble(), 0.0, inside.toDouble(), attached())
        if (f != state.flex) {
            state.flex = f
            trace?.invoke("SHEET_FLEX", "sx=${f.scaleX} sy=${f.scaleY} dx=${f.driftX} dy=${f.driftY} vy=${sheetFlex.velocityY} ay=${sheetFlex.accelerationY} cy=${(top + bottom) / 2.0} travel=$travel t=$nanos")
        }
    }
    LaunchedEffect(state, containerHeightDp, containerWidthDp, metrics) {
        while (true) withFrameNanos { now ->
            flexAt(now)
            val att = attached()
            if (finger[3] > 0f) {
                val (lx, ly) = toSheetPt(finger[5], finger[1])
                sheetGlow.touchMove(lx, ly, containerWidthDp.toDouble(), unscaledSheetHeight(), att)
            }
            val g = sheetGlow.step(now, att)
            if (g != state.glow) {
                state.glow = g
                trace?.invoke("SHEET_GLOW", "vis=${g.visibility} lit=${g.littleFactor} sc=${g.littleScale} cx=${g.centerX} cy=${g.centerY} t=$now")
            }
        }
    }
    val sheetNode = remember { arrayOfNulls<LayoutCoordinates>(1) }
    fun toContainerDp(p: Offset): Offset? {
        val c = container[0]; val s = sheetNode[0]
        if (c == null || s == null || !c.isAttached || !s.isAttached) return null
        return c.localPositionOf(s, p) / density
    }
    val fingerWatch = Modifier.pointerInput(state, containerHeightDp, containerWidthDp, metrics) {
        awaitEachGesture {
            val d = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!state.isPresented) {
                d.consume()
                return@awaitEachGesture
            }
            val p = toContainerDp(d.position) ?: return@awaitEachGesture
            val x = p.x; val y = p.y
            val r = sheetRectDp()
            if (!state.isVisible || y < r.top || y > r.bottom || x < r.left || x > r.right) return@awaitEachGesture
            finger[0] = y; finger[1] = y; finger[2] = sheetTop(); finger[3] = 1f; finger[4] = x; finger[5] = x
            val att = attached()
            sheetFlex.touchDown(att)
            flexAt(d.uptimeMillis * 1_000_000L)
            val (lx0, ly0) = toSheetPt(x, y)
            state.glow = sheetGlow.touchDown(lx0, ly0, containerWidthDp.toDouble(), unscaledSheetHeight(), att)
            var last = d.uptimeMillis
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                e.changes.firstOrNull { it.id == d.id }?.let { c ->
                    last = c.uptimeMillis
                    if (c.pressed) toContainerDp(c.position)?.let { q ->
                        finger[5] = q.x; finger[1] = q.y
                        flexAt(last * 1_000_000L)
                        val (lx, ly) = toSheetPt(q.x, q.y)
                        sheetGlow.touchMove(lx, ly, containerWidthDp.toDouble(), unscaledSheetHeight(), attached())
                    }
                }
                if (e.changes.none { it.pressed }) break
            }
            finger[3] = 0f
            sheetFlex.touchUp()
            sheetGlow.touchUp()
            flexAt(last * 1_000_000L)
        }
    }
    val sheetDim = remember(state, metrics, containerHeightDp, backgroundInteraction, dark) { derivedStateOf {
        metrics.dimming(state.heightDp, backgroundInteraction, containerHeightDp, dark) * state.presentation.value.coerceIn(0f, 1f)
    } }
    val occludes = backgroundInteraction == BlazeSheetBackgroundInteraction.Automatic ||
        backgroundInteraction == BlazeSheetBackgroundInteraction.Disabled
    RegisterSheetOcclusion(occludes && state.isPresented)
    RegisterTintDimming(occludes && state.isVisible) { state.presentation.value.coerceIn(0f, 1f) }
    val blocksBehind = remember(state, metrics, containerHeightDp, backgroundInteraction) { derivedStateOf {
        state.isVisible && when (backgroundInteraction) {
            BlazeSheetBackgroundInteraction.Enabled -> false
            BlazeSheetBackgroundInteraction.Automatic, BlazeSheetBackgroundInteraction.Disabled -> true
            is BlazeSheetBackgroundInteraction.EnabledUpThrough ->
                metrics.sheetHeight(state.heightDp, containerHeightDp) > metrics.sheetDetent(backgroundInteraction.detent, containerHeightDp) + 0.5f
        }
    } }
    BlockHostedBackground(blocksBehind.value)
    RegisterPresenting(state.isVisible)
    val medium = BlazeSheet.material(374f, 442.4f, 374f / 390f, dark, optics, captureScale)
    val renderer = rememberGlassRenderer(medium.first, medium.second, diagnostic, null)
    val sheetBackdrop = rememberGlassBackdrop()
    val drawSheetGlass: DrawScope.() -> Unit = {
        if (!transparent && state.isVisible) {
            val morph = morphFrame()
            val m = metrics
            val v = state.heightDp
            val opaque = state.opaque.value
            val cs = m.contentScale(v)
            val r: Rect; val top: Float; val bottom: Float; val effOpaque: Float
            if (morph != null) {
                r = morph.rect; top = morph.topRadiusPx; bottom = morph.bottomRadiusPx
                effOpaque = opaque * morph.p
            } else {
                val base = m.rect(size.width, density, v, state.slide).let { it.translate(0f, (1f - state.presentation.value) * (it.height + m.inset(v) * density)) }
                val f = state.flex
                val c = base.center + Offset((f.driftX * cs).toFloat() * density, (f.driftY * cs).toFloat() * density)
                r = Rect(c.x - base.width * f.scaleX.toFloat() / 2f, c.y - base.height * f.scaleY.toFloat() / 2f,
                    c.x + base.width * f.scaleX.toFloat() / 2f, c.y + base.height * f.scaleY.toFloat() / 2f)
                val fr = ((f.scaleX + f.scaleY) / 2).toFloat()
                top = m.radius(v) * density * fr; bottom = m.bottomRadius(v) * density * fr
                effOpaque = if (presentationBackground is PresentationBackground.ReplacementColor) 1f else opaque
            }
            fun drawDefaultSurface(color: Color = BlazeSheet.largeColor(dark, !m.fullScreen)) {
                renderer.setMaterial(BlazeSheet.material((r.width / density).coerceAtLeast(16f), (r.height / density).coerceAtLeast(16f),
                    cs, dark, optics, captureScale))
                if (effOpaque < 1f) drawSheetGlassLayer(backdrop, container[0], renderer, r, top, bottom, if (state.isVisible) sheetDim.value else 0f)
                else renderer.forgetTiles()
                with(BlazeSheet) { drawLargeSurface(r, top, bottom, dark, effOpaque, elevated = !m.fullScreen, color = color) }
            }
            when (val custom = presentationBackground) {
                null -> drawDefaultSurface()
                is PresentationBackground.ReplacementColor -> drawDefaultSurface(custom.color)
                is PresentationBackground.StyleColor, is PresentationBackground.StyleBrush -> {
                    drawDefaultSurface()
                    val path = Path().apply { addRoundRect(RoundRect(r, CornerRadius(top), CornerRadius(top), CornerRadius(bottom), CornerRadius(bottom))) }
                    when (custom) {
                        is PresentationBackground.StyleColor -> drawPath(path, custom.color)
                        is PresentationBackground.StyleBrush -> drawPath(path, custom.brush)
                    }
                }
                is PresentationBackground.StyleMaterial -> {
                    val kind = custom.material.profileKind()
                    val shortSide = (minOf(r.width, r.height) / density / cs).coerceAtLeast(16f)
                    val base = GlassProfile.of(kind, shortSide, dark)
                    val profile = base.copy(faceFill = base.faceFill.take(3) + custom.material.tintAlpha(dark))
                    val matOptics = GlassOptics().forAppearance(kind, dark)
                    renderer.setMaterial(profile to matOptics.copy(innerAmount = matOptics.innerAmount * cs,
                        innerHeight = matOptics.innerHeight * cs))
                    drawSheetGlassLayer(backdrop, container[0], renderer, r, top, bottom, if (state.isVisible) sheetDim.value else 0f)
                }
                is PresentationBackground.Surface -> {
                    drawDefaultSurface()
                }
            }
        }
    }
    Box(Modifier.fillMaxSize().graphicsLayer().drawBehind {
        val dim = if (state.isVisible) sheetDim.value else 0f
        if (dim > 0f) drawRect(Color.Black.copy(alpha = dim))
    }.then(if (blocksBehind.value) Modifier.pointerInput(interactiveDismissDisabled) {
        detectTapGestures {
            if (!interactiveDismissDisabled) state.hide()
        }
    } else Modifier))
    if (state.isVisible) Box(Modifier.fillMaxSize()
        .graphicsLayer {
            val g = state.glow
            renderEffect = if (!g.visible || transparent) null else {
                val v = state.heightDp; val cs = metrics.contentScale(v, containerHeightDp)
                val f = state.flex; val rDp = sheetRectDp()
                val rPx = Rect(rDp.left * density, rDp.top * density, rDp.right * density, rDp.bottom * density)
                val uw = containerWidthDp.toDouble(); val uh = unscaledSheetHeight()
                val press = GlassPressProfile.forSize(uw, uh)
                glowEffect.effect(g, press, minOf(uw, uh), rPx, metrics.radius(v, containerHeightDp) * density,
                    rPx.left to rPx.top, (density * cs * f.scaleX.toFloat()) to (density * cs * f.scaleY.toFloat()),
                    f.scaleX.toFloat() to f.scaleY.toFloat(),
                    bottomRadiusPx = metrics.bottomRadius(v, containerHeightDp) * density,
                    littleGain = GlassGlowSpec.littleGain(dark))
            }
        }
        .glassHost(sheetBackdrop)
        .drawBehind { drawSheetGlass() }
    ) {
        val clipPath = remember { Path() }
        Box(Modifier.fillMaxSize().drawWithContent {
            val morph = morphFrame()
            if (morph != null) {
                clipPath.rewind()
                clipPath.addRoundRect(RoundRect(morph.rect, CornerRadius(morph.topRadiusPx), CornerRadius(morph.topRadiusPx),
                    CornerRadius(morph.bottomRadiusPx), CornerRadius(morph.bottomRadiusPx)))
                clipPath(clipPath) { this@drawWithContent.drawContent() }
            } else this@drawWithContent.drawContent()
        }) {
      val vibrancy = remember(state, transparent, presentationBackground) {
          { if (transparent || presentationBackground != null) 0f else 1f - state.opaque.value }
      }
      CompositionLocalProvider(LocalGlassBackdrop provides sheetBackdrop, LocalGlassVibrancy provides vibrancy,
          LocalPresentationActions provides remember(state) { PresentationActions { state.isPresented } }) {
        Box(Modifier.layout { measurable, constraints ->
            val v = state.heightDp
            val insetPx = metrics.inset(v, containerHeightDp).dp.roundToPx()
            val widthPx = containerWidthDp.dp.roundToPx()
            val heightPx = max(1f, metrics.shown(v, containerHeightDp, state.slide) / metrics.contentScale(v)).dp.roundToPx()
                .coerceAtMost(max(0, constraints.maxHeight - insetPx))
            val placeable = measurable.measure(Constraints.fixed(widthPx, heightPx))
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeable.place(insetPx + (constraints.maxWidth - 2 * insetPx - widthPx) / 2, constraints.maxHeight - insetPx - heightPx)
            }
        }
        .graphicsLayer {
            val contentScale = metrics.contentScale(state.heightDp)
            val inset = metrics.inset(state.heightDp, containerHeightDp)
            val morph = morphFrame()
            if (morph != null) {
                val ratio = (morph.rect.width / morph.dstRect.width.coerceAtLeast(1f)).coerceIn(0.35f, 1.15f)
                val s = contentScale * ratio
                scaleX = s; scaleY = s
                transformOrigin = TransformOrigin(.5f, 1f)
                val restBottom = containerHeightDp * density - inset * density
                val restCenterX = containerWidthDp * density / 2f
                translationX = morph.rect.center.x - restCenterX
                translationY = morph.rect.bottom - restBottom
                alpha = ((morph.p - 0.14f) / 0.42f).coerceIn(0f, 1f)
                val blur = (1f - ((morph.p - 0.14f) / 0.50f).coerceIn(0f, 1f)) * GlassTransitionSpecs.MORPH_BLUR_RADIUS_DP * density
                renderEffect = if (blur > 0.25f) BlurEffect(blur, blur, TileMode.Decal) else null
            } else {
                val f = state.flex; val shown = metrics.shown(state.heightDp, containerHeightDp, state.slide)
                scaleX = contentScale * f.scaleX.toFloat(); scaleY = contentScale * f.scaleY.toFloat(); transformOrigin = TransformOrigin(.5f, 1f)
                translationX = (f.driftX * contentScale).toFloat() * density
                translationY = ((1f - state.presentation.value) * (state.heightDp + inset) + metrics.drop(state.heightDp, containerHeightDp, state.slide)
                    + (f.scaleY.toFloat() - 1f) * shown / 2f + (f.driftY * contentScale).toFloat()) * density
                alpha = 1f
                renderEffect = null
            }
        }
        .onGloballyPositioned { sheetNode[0] = it; onTopChanged?.invoke(it.boundsInWindow().top) }
        .then(fingerWatch)
        .then(if (state.isPresented) Modifier else Modifier.clearAndSetSemantics { })
        .graphicsLayer {
            val v = state.heightDp; val cs = metrics.contentScale(v)
            val top = (metrics.radius(v, containerHeightDp) / cs).dp; val bottom = (metrics.bottomRadius(v, containerHeightDp) / cs).dp
            shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom); clip = true
        }
        .nestedScroll(scrollConnection)
        .glassScrollProbeBarrier()) {
            (presentationBackground as? PresentationBackground.Surface)?.let { surface ->
                Box(Modifier.fillMaxSize(), contentAlignment = surface.alignment) { surface.content() }
            }
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.fillMaxWidth().zIndex(1f), horizontalAlignment = Alignment.CenterHorizontally, content = header)
                val listOverscroll = rememberBlazeOverscrollEffect(scrollState = scrollState, reportScroll = false) { delta ->
                    scrollState.maxValue > 0 && !sheetDragging && !(scrollGestureStartPx == 0 && delta.y > 0f)
                }
                val listFling = rememberBlazeFlingBehavior(listOverscroll)
                val viewport = remember { GlassSheetViewport() }
                Column(Modifier.weight(1f).fillMaxWidth().pointerInput(scrollState) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        scrollGestureStartPx = scrollState.value
                        trace?.invoke("SHEET_GESTURE", "startScrollPx=$scrollGestureStartPx")
                        while (true) {
                            if (awaitPointerEvent(PointerEventPass.Initial).changes.none { it.pressed }) break
                        }
                    }
                }.onFocusChanged { contentFocused = it.hasFocus }
                    .then(if (contentFocused) Modifier.windowInsetsPadding(WindowInsets.ime) else Modifier)
                    .glassScrollIndicator(remember(scrollState, listOverscroll) { ScrollStateSource(scrollState, listOverscroll) })
                    .layout { measurable, constraints ->
                        val padding = contentPadding.calculateTopPadding().roundToPx() + contentPadding.calculateBottomPadding().roundToPx()
                        viewport.heightPx = if (constraints.hasBoundedHeight) (constraints.maxHeight - padding).coerceAtLeast(0) else 0
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    }
                    .then(if (viewport.scrollingChildren > 0) Modifier
                        else Modifier.verticalScroll(scrollState, enabled = !headerActive, flingBehavior = listFling, overscrollEffect = listOverscroll))
                    .padding(contentPadding)
                    .padding(horizontal = if (metrics.fullScreen) horizontalSafeArea().dp else 0.dp)) {
                    CompositionLocalProvider(LocalGlassSheetViewport provides viewport) { content() }
                }
            }
            Box(headerDrag.align(Alignment.TopCenter).width(96.dp).height(24.dp), contentAlignment = Alignment.TopCenter) {
                if (dragIndicator) Box(Modifier.padding(top = 6.dp).size(60.dp, 4.dp).drawBehind {
                    drawOutline(CircleShape.createOutline(size, layoutDirection, this),
                        lerp(BlazeSheet.grabberGlassColor(dark), BlazeSheet.grabberOpaqueColor(dark),
                            if (presentationBackground != null) 1f else state.opaque.value))
                })
            }
        }
      }
        }
        val iconDrawer = zoomSource?.iconDrawer
        if (iconDrawer != null) {
            Box(Modifier.graphicsLayer {
                val morph = morphFrame()
                if (morph == null || morph.p >= 0.45f) {
                    alpha = 0f; renderEffect = null
                } else {
                    val t = (morph.p / 0.35f).coerceIn(0f, 1f)
                    alpha = 1f - t
                    translationX = morph.rect.center.x - size.width / 2f
                    translationY = morph.rect.center.y - size.height / 2f
                    val blur = t * 8f * density
                    renderEffect = if (blur > 0.25f) BlurEffect(blur, blur, TileMode.Decal) else null
                }
            }) { iconDrawer() }
        }
    }
}

internal class GlassSheetViewport {
    var heightPx by mutableIntStateOf(0)
    var scrollingChildren by mutableIntStateOf(0)
}

internal val LocalGlassSheetViewport = staticCompositionLocalOf<GlassSheetViewport?> { null }

internal fun Modifier.fillSheetViewport(): Modifier = composed {
    val viewport = LocalGlassSheetViewport.current
    if (viewport != null) DisposableEffect(viewport) {
        viewport.scrollingChildren++
        onDispose { viewport.scrollingChildren-- }
    }
    if (viewport == null) Modifier else Modifier.layout { measurable, constraints ->
        val height = viewport.heightPx
        val c = if (constraints.hasBoundedHeight || height <= 0) constraints
            else constraints.copy(minHeight = height, maxHeight = height)
        val placeable = measurable.measure(c)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
}

internal fun shouldEndEditingOnSheetRelease(
    hasFocus: Boolean,
    currentRestDetent: BlazeSheetDetent,
    targetDetent: BlazeSheetDetent?,
): Boolean = hasFocus && (targetDetent == null || targetDetent != currentRestDetent)

private fun DrawScope.drawSheetGlassLayer(backdrop: GlassBackdrop, own: LayoutCoordinates?, renderer: GlassRenderer,
    rect: Rect, topRadiusPx: Float, bottomRadiusPx: Float, dim: Float) {
    val source = backdrop.coordinates ?: return
    val self = own ?: return
    if (!source.isAttached || !self.isAttached || backdrop.size == IntSize.Zero) return
    val o = source.localPositionOf(self, Offset.Zero)
    translate(-o.x, -o.y) {
        renderer.draw(this, backdrop.layer, rect.translate(o), topRadiusPx, bottomRadiusPx,
            viewport = Size(backdrop.size.width.toFloat(), backdrop.size.height.toFloat()), backdropDim = dim)
    }
}
