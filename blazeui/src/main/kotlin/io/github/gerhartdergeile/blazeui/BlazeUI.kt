
package io.github.gerhartdergeile.blazeui

import android.view.WindowInsetsController
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.node.traverseAncestors
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView

/** The backdrop of the enclosing [BlazeUI] host; glass components take it when none is passed. */
val LocalGlassBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

/**
 * Appearance glass inside uses, like SwiftUI's `colorScheme` environment: `true` for dark. Set by [BlazeUI];
 * `null` (no host, or none given) follows the system setting. Read it with [isBlazeDark].
 */
val LocalBlazeDark = compositionLocalOf<Boolean?> { null }

/** Whether glass here uses the iOS dark-appearance values: [LocalBlazeDark], else the system setting. */
@Composable
@ReadOnlyComposable
fun isBlazeDark(): Boolean = LocalBlazeDark.current ?: isSystemInDarkTheme()

internal val LocalGlassManageSystemBars = staticCompositionLocalOf { true }

@Composable
internal fun GlassBackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    if (androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current != null) {
        androidx.activity.compose.BackHandler(enabled, onBack)
    }
}

/** Hosts the app with normal system-bar management, preserving the original call form. */
@Composable
fun BlazeUI(
    modifier: Modifier = Modifier,
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) = BlazeUI(modifier = modifier, dark = dark, manageSystemBars = true, content = content)

/**
 * Glass host, placed once around the app's content. SwiftUI has no counterpart: there glass sees what lies behind it
 * by itself (`GlassEffectContainer` is something else, it merges nearby glass). Everything drawn inside is what glass
 * inside sees behind it,
 * except the glass itself, as in SwiftUI, where `glassEffect` needs no backdrop. Glass components inside take
 * the backdrop from [LocalGlassBackdrop] and the appearance from [LocalBlazeDark].
 *
 * Glass inside a graphics layer of the app's own (`Modifier.graphicsLayer`, `AnimatedVisibility`) would vanish: that
 * layer keeps the drawing from the first pass. Such glass is drawn by the host on top of the content instead, at its
 * place; the layer's alpha and clip do not apply to it then.
 *
 * Text and symbols inside ([BlazeText], [BlazeLabel], [BlazeSymbolView]) take the primary label colour of the
 * appearance ([LocalBlazeContentColor]), as SwiftUI's default foreground.
 *
 * `Modifier.clickable` inside draws no Android press overlay (no ripple, no grey veil), as a tap in SwiftUI shows none
 * of its own: on [Glass.interactive] glass the glass is the feedback, as with `.buttonStyle(.plain)
 * .glassEffect(.regular.interactive)`. An explicit `indication` passed to `clickable` still applies.
 *
 * Menus, popovers and dialogs of the content ([BlazeMenu], [popover], [confirmationDialog], [alert], [contextMenu]) are
 * drawn by the host above everything inside it, as iOS presents them above the window. Scroll containers inside
 * automatically receive the iOS spring overscroll via `LocalOverscrollFactory`; for full UIKit deceleration,
 * multi-touch and edge handoff use [BlazeScrollView], [Modifier.blazeVerticalScroll], [Modifier.blazeHorizontalScroll],
 * or pair [rememberBlazeOverscrollEffect] with [rememberBlazeFlingBehavior].
 */
@Composable
fun BlazeUI(
    modifier: Modifier = Modifier,
    dark: Boolean = isSystemInDarkTheme(),
    manageSystemBars: Boolean = true,
    content: @Composable () -> Unit,
) {
    val preference = remember { GlassColorSchemePreference() }
    val dark = preference.scheme?.let { it == BlazeColorScheme.Dark } ?: dark
    val view = LocalView.current
    val barsAllowed = manageSystemBars && LocalGlassManageSystemBars.current
    val ownsSystemBars = barsAllowed && LocalGlassBackdrop.current == null && !view.isInEditMode
    if (ownsSystemBars) {
        DisposableEffect(view, dark) {
            val bars = view.windowInsetsController
            val mask = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            val before = bars?.systemBarsAppearance ?: 0
            bars?.setSystemBarsAppearance(if (dark) 0 else mask, mask)
            onDispose { bars?.setSystemBarsAppearance(before and mask, mask) }
        }
        TrackStatusBarLuma(view, dark)
    }
    val compact = isCompactHeight()
    if (ownsSystemBars) DisposableEffect(view, compact) {
        val bars = view.windowInsetsController
        if (compact) {
            bars?.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars?.hide(android.view.WindowInsets.Type.statusBars())
        }
        onDispose { if (compact) bars?.show(android.view.WindowInsets.Type.statusBars()) }
    }
    val backdrop = rememberGlassBackdrop()
    val behind = rememberGlassBackdrop()
    backdrop.behind = behind
    val presentations = remember(backdrop) { GlassPresentationHost(backdrop) }
    backdrop.presents = { presentations.isPresenting }
    val density = LocalDensity.current
    val overscrollFactory = remember(density) { IosOverscrollFactory(density) }
    val topPull = presentations.topPull
    val islandPull = presentations.islandPull
    Box(modifier.then(if (islandPull == null) Modifier else Modifier.pullsIslandOpen(islandPull) { presentations.canPull(islandPull) })
        .then(if (topPull == null) Modifier else Modifier.pullsOpen(topPull) { presentations.canPull(topPull) }),
        propagateMinConstraints = true) {
        Box(Modifier.graphicsLayer {}.glassHost(backdrop).hideCoveredContent(presentations.topBlockingIndex >= 0),
            propagateMinConstraints = true) {
            CompositionLocalProvider(
                LocalGlassBackdrop provides backdrop,
                LocalBlazeDark provides dark,
                LocalBlazeContentColor provides if (dark) Color.White else Color.Black,
                LocalGlassPresentationHost provides presentations,
                LocalOverscrollFactory provides overscrollFactory,
                LocalGlassColorSchemePreference provides preference,
                LocalGlassManageSystemBars provides barsAllowed,
                LocalIndication provides NoPressOverlay,
            ) { content() }
        }
        GlassPresentationLayer(presentations, Modifier.matchParentSize())
    }
}

private object NoPressOverlay : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = object : Modifier.Node() {}
    override fun equals(other: Any?): Boolean = other === this
    override fun hashCode(): Int = javaClass.hashCode()
}

/** SwiftUI's `ColorScheme`: the light or dark appearance, as in [Modifier.preferredColorScheme]. */
enum class BlazeColorScheme { Light, Dark }

/**
 * The appearance of the [BlazeUI] host around this view, like SwiftUI's `.preferredColorScheme(_)`:
 * [BlazeColorScheme.Dark] or [BlazeColorScheme.Light] sets it for everything in the host (its pages, bars, sheets,
 * menus and the status bar symbols), `null` hands it back to the system setting. It can sit on any view inside the
 * host, as in SwiftUI, where the preference reaches the window from any view in it:
 *
 * ```
 * BlazeUI {
 *     BlazeTabView(selectedTab, { selectedTab = it },
 *         Modifier.preferredColorScheme(model.appearance.colorScheme)) { … }
 * }
 * ```
 *
 * Outside a [BlazeUI] host it does nothing. If several views in one host set it, the one set last wins .
 */
fun Modifier.preferredColorScheme(colorScheme: BlazeColorScheme?): Modifier = this then PreferredColorSchemeElement(colorScheme)

@Stable
internal class GlassColorSchemePreference {
    private val owners = mutableStateMapOf<Any, BlazeColorScheme?>()
    private val order = mutableStateListOf<Any>()
    val scheme: BlazeColorScheme? get() = order.asReversed().firstNotNullOfOrNull { owners[it] }
    fun set(owner: Any, scheme: BlazeColorScheme?) {
        order.remove(owner); order.add(owner); owners[owner] = scheme
    }
    fun clear(owner: Any) { order.remove(owner); owners.remove(owner) }
}

internal val LocalGlassColorSchemePreference = staticCompositionLocalOf<GlassColorSchemePreference?> { null }

private data class PreferredColorSchemeElement(val scheme: BlazeColorScheme?) : ModifierNodeElement<PreferredColorSchemeNode>() {
    override fun create() = PreferredColorSchemeNode(scheme)
    override fun update(node: PreferredColorSchemeNode) = node.update(scheme)
    override fun InspectorInfo.inspectableProperties() {
        name = "preferredColorScheme"
        value = scheme
    }
}

private class PreferredColorSchemeNode(private var scheme: BlazeColorScheme?) :
    Modifier.Node(), CompositionLocalConsumerModifierNode, ObserverModifierNode {
    private var preference: GlassColorSchemePreference? = null
    private fun bind() {
        val next = currentValueOf(LocalGlassColorSchemePreference)
        if (next !== preference) {
            preference?.clear(this)
            preference = next
        }
        preference?.set(this, scheme)
    }
    override fun onAttach() = observeReads { bind() }
    override fun onObservedReadsChanged() = observeReads { bind() }
    fun update(scheme: BlazeColorScheme?) {
        if (scheme == this.scheme) return
        this.scheme = scheme
        preference?.set(this, scheme)
    }
    override fun onDetach() {
        preference?.clear(this)
        preference = null
    }
}

internal class HostedGlass {
    val glass = mutableListOf<ExcludedFromBackdropNode>()
    val moved = mutableIntStateOf(0)
}

internal fun DrawScope.drawHiddenGlass(backdrop: GlassBackdrop) {
    backdrop.hosted.moved.intValue
    val host = backdrop.coordinates ?: return
    for (node in backdrop.hosted.glass) {
        if (!node.hidden) continue
        val at = node.coordinates?.takeIf { it.isAttached } ?: continue
        val layer = node.layer ?: continue
        val m = Matrix(); host.transformFrom(at, m)
        withTransform({ transform(m) }) { drawLayer(layer) }
    }
}

internal fun DrawScope.drawHostWithGlass(backdrop: GlassBackdrop) {
    backdrop.hosted.moved.intValue
    drawLayer(backdrop.layer)
    val host = backdrop.coordinates?.takeIf { it.isAttached } ?: return
    for (node in backdrop.hosted.glass) {
        val at = node.coordinates?.takeIf { it.isAttached } ?: continue
        val layer = node.layer ?: continue
        if (layer.size == androidx.compose.ui.unit.IntSize.Zero) continue
        val m = Matrix(); host.transformFrom(at, m)
        withTransform({ transform(m) }) { drawLayer(layer) }
    }
}

internal fun Modifier.glassHost(backdrop: GlassBackdrop): Modifier = this
    .then(GlassHostElement(backdrop))
    .onGloballyPositioned { backdrop.coordinates = it; backdrop.size = it.size
        backdrop.behind?.let { b -> b.coordinates = it; b.size = it.size }
        for (bar in backdrop.bottomBars) {
            bar.coordinates = it
            bar.size = it.size
        }
    }
    .drawWithContent {
        backdrop.recording = true
        backdrop.layer.compositingStrategy = if (backdrop.repeatsPageBuffer) CompositingStrategy.Auto else CompositingStrategy.Offscreen
        try {
            recordContent(backdrop.layer)
            backdrop.bottomBars.singleOrNull()?.let { bar ->
                bar.recording = true
                try { recordContent(bar.layer) } finally { bar.recording = false }
                clipRect(0f, 0f, 0f, 0f) { drawLayer(bar.layer) }
            }
        } finally { backdrop.recording = false }
        clipRect(0f, 0f, 0f, 0f) { drawLayer(backdrop.layer) }
        backdrop.drawingContent = true
        try { drawContent() } finally { backdrop.drawingContent = false }
        drawHiddenGlass(backdrop)
        val behind = backdrop.behind
        if (behind != null && backdrop.behindUsers.intValue > 0) {
            backdrop.recordingBehind = true
            try { recordContent(behind.layer) } finally { backdrop.recordingBehind = false }
            clipRect(0f, 0f, 0f, 0f) { drawLayer(behind.layer) }
        }
    }

private class GlassHostElement(val backdrop: GlassBackdrop) : ModifierNodeElement<GlassHostNode>() {
    override fun create() = GlassHostNode(backdrop)
    override fun update(node: GlassHostNode) { node.backdrop = backdrop }
    override fun equals(other: Any?) = other is GlassHostElement && other.backdrop === backdrop
    override fun hashCode() = System.identityHashCode(backdrop)
}

internal fun Modifier.marksGlassHost(backdrop: GlassBackdrop): Modifier = this then GlassHostElement(backdrop)

internal class GlassHostNode(var backdrop: GlassBackdrop) : Modifier.Node(), TraversableNode {
    override val traverseKey: Any get() = GlassHostNode
    companion object
}

internal fun Modifier.leftOutBehind(backdrop: GlassBackdrop): Modifier = this.drawWithContent {
    if (!backdrop.recordingBehind) drawContent()
}

internal fun Modifier.excludedFromBackdrop(backdrop: GlassBackdrop): Modifier =
    this then ExcludedFromBackdropElement(backdrop.recordingHost ?: backdrop) then Modifier.graphicsLayer()

private class ExcludedFromBackdropElement(val backdrop: GlassBackdrop) : ModifierNodeElement<ExcludedFromBackdropNode>() {
    override fun create() = ExcludedFromBackdropNode(backdrop)
    override fun update(node: ExcludedFromBackdropNode) {
        if (node.backdrop === backdrop) return
        if (node.nested) { node.backdrop = backdrop; return }
        node.backdrop.hosted.glass -= node; node.backdrop = backdrop; backdrop.hosted.glass += node
    }
    override fun equals(other: Any?) = other is ExcludedFromBackdropElement && other.backdrop === backdrop
    override fun hashCode() = System.identityHashCode(backdrop)
}

internal class ExcludedFromBackdropNode(var backdrop: GlassBackdrop) :
    Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode, TraversableNode {
    var layer: GraphicsLayer? = null
    var hidden = false
    var coordinates: LayoutCoordinates? = null
    internal var nested = false
    private var inContent = false

    override val traverseKey: Any get() = ExcludedFromBackdropNode

    override fun onAttach() {
        nested = (findNearestAncestor(ExcludedFromBackdropNode) as? ExcludedFromBackdropNode)?.backdrop === backdrop
        if (nested) return
        traverseAncestors(GlassHostNode) { host -> if ((host as GlassHostNode).backdrop === backdrop) inContent = true; !inContent }
        layer = requireGraphicsContext().createGraphicsLayer()
        backdrop.hosted.glass += this
    }

    override fun onDetach() {
        if (nested) return
        backdrop.hosted.glass -= this
        layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        layer = null
        if (hidden) backdrop.hosted.moved.intValue++
        hidden = false
    }

    override fun ContentDrawScope.draw() {
        if (backdrop.recordingBehind) return
        if (nested) { drawContent(); return }
        coordinates = requireLayoutCoordinates()
        if (backdrop.recording) {
            layer?.let { recordContent(it) }
            hidden = true
            inContent = true
        } else if (inContent && !backdrop.drawingContent) {
            layer?.let { recordContent(it) }
            if (!hidden) { hidden = true; backdrop.hosted.moved.intValue++ }
        } else {
            hidden = false
            drawContent()
        }
    }

    private var placedInHost: androidx.compose.ui.geometry.Rect? = null

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (nested) return
        this.coordinates = coordinates
        if (!hidden) { placedInHost = null; return }
        val host = backdrop.coordinates?.takeIf { it.isAttached && coordinates.isAttached }
        val at = host?.localBoundingBoxOf(coordinates, clipBounds = false)
        if (at != null && at == placedInHost) return
        placedInHost = at
        backdrop.hosted.moved.intValue++
    }

    companion object
}

internal fun requireGlassBackdrop(backdrop: GlassBackdrop?): GlassBackdrop = backdrop
    ?: error("BlazeUI: glass needs a BlazeUI { … } host around the content it lies on. Put one around the app's " +
        "content once, e.g. setContent { BlazeUI { App() } }; it records what glass inside sees behind it.")

internal const val COMPACT_SAFE_AREA_SIDE = 47f
internal const val COMPACT_BAR_MARGIN = 38f

@Composable
@ReadOnlyComposable
internal fun horizontalSafeArea(): Float = if (isCompactHeight()) COMPACT_SAFE_AREA_SIDE else 0f

@Composable
@ReadOnlyComposable
internal fun isCompactHeight(): Boolean {
    val c = androidx.compose.ui.platform.LocalConfiguration.current
    return c.screenHeightDp < 480 && c.screenWidthDp > c.screenHeightDp
}
