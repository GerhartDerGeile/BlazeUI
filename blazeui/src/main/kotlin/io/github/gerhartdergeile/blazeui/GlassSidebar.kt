package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalView
import android.view.RoundedCorner
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Which columns of a [BlazeNavigationSplitView] show, as SwiftUI's `NavigationSplitViewVisibility`.
 * [Automatic] lets the split view decide by the width; [All] shows the sidebar, [DetailOnly] hides it.
 */
enum class BlazeNavigationSplitViewVisibility { Automatic, All, DetailOnly }

/**
 * Sidebar and detail, as SwiftUI's `NavigationSplitView(columnVisibility) { sidebar } detail: { detail }`.
 *
 * Wide windows (iPad, a large iPhone in landscape) get the iOS sidebar: a glass column over the full height at the
 * leading edge, 320 dp plus the leading safe area wide, that slides in and out with the toggle button in the bar.
 * Narrow windows collapse it into a stack, as on the iPhone in portrait: the detail with a back button, which shows the
 * sidebar as a page of its own; choosing a [BlazeSidebarRow] there returns to the detail.
 *
 * [detail] gets the padding its content keeps free: the bar at the top and the sidebar (or the safe area) at the start.
 * The titles stand for `.navigationTitle` of the two columns. Backdrop and appearance come from the enclosing
 * [BlazeUI] host unless given.
 *
 * A page (sidebar or detail) can carry an inspector with [Modifier.inspector]: in a wide window the split view
 * tiles a trailing column beside the detail (280 dp by default, settable inside the inspector content with
 * [Modifier.inspectorColumnWidth]); in a narrow window the same content is presented as a large sheet.
 *
 * With `.automatic` the sidebar starts collapsed there.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlazeNavigationSplitView(
    sidebar: @Composable () -> Unit,
    detail: @Composable (contentPadding: PaddingValues) -> Unit,
    modifier: Modifier = Modifier,
    columnVisibility: MutableState<BlazeNavigationSplitViewVisibility> = remember { mutableStateOf(BlazeNavigationSplitViewVisibility.Automatic) },
    sidebarTitle: String = "",
    detailTitle: String = "",
    windowInsets: WindowInsets = WindowInsets.displayCutout,
    backdrop: GlassBackdrop? = null,
    dark: Boolean = isBlazeDark(),
    accent: Color = if (dark) Color(0, 145, 255) else Color(0, 136, 255),
) {
    val backdrop = requireGlassBackdrop(backdrop ?: LocalGlassBackdrop.current)
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val bold = blazeBoldText()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val width = maxWidth.value
        val safeStart = windowInsets.getLeft(density, direction) / density.density
        val safeEnd = windowInsets.getRight(density, direction) / density.density
        val systemTop = WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.displayCutout).getTop(density) / density.density
        val ink = if (dark) Color.White else Color.Black
        val layout = SplitLayout(width, safeStart, safeEnd, ink, bold, backdrop, dark, accent)
        val inspector = remember { SplitInspectorState() }
        CompositionLocalProvider(LocalSplitInspector provides inspector) {
            if (width < REGULAR_WIDTH) CompactSplit(layout, systemTop, sidebar, detail, sidebarTitle, detailTitle, inspector)
            else RegularSplit(layout, columnVisibility, sidebar, detail, sidebarTitle, detailTitle, inspector)
        }
    }
}

private class SplitLayout(val width: Float, val safeStart: Float, val safeEnd: Float, val ink: Color, val bold: Boolean,
    val backdrop: GlassBackdrop, val dark: Boolean, val accent: Color)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompactSplit(l: SplitLayout, top: Float, sidebar: @Composable () -> Unit,
    detail: @Composable (PaddingValues) -> Unit, sidebarTitle: String, detailTitle: String,
    inspector: SplitInspectorState) {
    val width = l.width
    var showSidebar by rememberSaveable { mutableStateOf(false) }
    val offset = remember { Animatable(if (showSidebar) width else 0f) }
    val scope = rememberCoroutineScope()
    var tracking by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(width) { if (tracking == null && !offset.isRunning) offset.snapTo(if (showSidebar) width else 0f) }
    fun settle(toSidebar: Boolean, velocity: Float, interactive: Boolean) {
        showSidebar = toSidebar
        scope.launch {
            offset.animateTo(if (toSidebar) width else 0f, spring(
                if (interactive) POP_SPRING_DAMPING_RATIO else PUSH_SPRING_DAMPING_RATIO, POP_SPRING_STIFFNESS), velocity)
        }
    }
    val swipe = Modifier.pointerInput(width) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (showSidebar) return@awaitEachGesture
            val d = density
            val startX = down.position.x; val startY = down.position.y
            val hysteresis = (if (startX / d < SWIPE_EDGE_ZONE) SWIPE_EDGE_HYSTERESIS else SWIPE_CONTENT_HYSTERESIS) * d
            val velocity = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
            var origin = 0f
            var target = 0f
            var cardVelocity = 0f
            var recognized = false
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                velocity.addPosition(change.uptimeMillis, change.position)
                GlassLensTrace.sink?.invoke("SIDEBAR_TOUCH ${change.uptimeMillis} ${change.position.x / d} ${change.pressed}")
                val dx = change.position.x - startX; val dy = change.position.y - startY
                if (!recognized) {
                    if (!change.pressed || change.isConsumed) break
                    if (abs(dy) > viewConfiguration.touchSlop && abs(dy) > abs(dx)) break
                    if (dx < hysteresis || dx < abs(dy)) continue
                    origin = change.position.x - offset.value * d
                    target = offset.value
                    recognized = true
                    tracking?.cancel()
                    tracking = scope.launch {
                        offset.stop()
                        var pos = offset.value
                        var last = withFrameNanos { it }
                        while (true) {
                            val now = withFrameNanos { it }
                            val dt = (now - last) / 1e9f; last = now
                            val next = popTrackingStep(pos, target, dt)
                            if (dt > 0f) cardVelocity = (next - pos) / dt
                            pos = next
                            offset.snapTo(pos)
                        }
                    }
                }
                change.consume()
                if (!change.pressed) {
                    tracking?.cancel(); tracking = null
                    val fingerVelocity = velocity.calculateVelocity().x / d
                    val pop = popSwipeCompletes(target, fingerVelocity, width)
                    GlassLensTrace.sink?.invoke("SIDEBAR_DECIDE $target $fingerVelocity $pop")
                    settle(pop, cardVelocity, interactive = true)
                    break
                }
                target = popRubberBand((change.position.x - origin) / d / width) * width
            }
            if (recognized && tracking != null) { tracking?.cancel(); tracking = null; settle(false, cardVelocity, true) }
        }
    }
    LaunchedEffect(Unit) {
        val sink = GlassLensTrace.sink ?: return@LaunchedEffect
        while (true) withFrameNanos { now -> sink("SIDEBAR $now ${offset.value}") }
    }
    val view = LocalView.current
    val cornerOverride = LocalDisplayCornerRadius.current
    fun DrawScope.cardCorner(): Float = cornerOverride?.let { it * density }
        ?: view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() ?: 0f
    Box(Modifier.fillMaxSize().then(swipe)) {
        val x = { offset.value }
        val shownSidebar = x() > 0.01f
        val shownDetail = x() < width - 0.01f
        if (shownSidebar) {
            Box(Modifier.fillMaxSize().drawWithContent {
                val edge = x() * density
                val r = cardCorner()
                val moving = x() < width
                val visible = Path().apply { addRect(Rect(0f, 0f, edge, size.height)) }
                if (r > 0f && moving) visible.op(Path().apply { addRect(Rect(Offset.Zero, size)) },
                    Path().apply { addRoundRect(RoundRect(Rect(edge, 0f, edge + size.width, size.height), CornerRadius(r))) },
                    PathOperation.Difference)
                val p = (x() / width).coerceIn(0f, 1f)
                val shadow = if (moving) POP_SHADOW_OPACITY else 0f
                val dim = 1f - (1f - POP_DIMMING_ALPHA * (1f - p)) * (1f - shadow)
                clipPath(visible) {
                    this@drawWithContent.drawContent()
                    drawRect(Color.Black.copy(alpha = dim))
                }
                drawPopShadow(edge)
            }) {
                Box(Modifier.fillMaxSize().offset { IntOffset((-POP_PARALLAX * (width - x()) * density).roundToInt(), 0) }) {
                    CompositionLocalProvider(LocalSidebarChoice provides { settle(false, 0f, interactive = false) }) {
                        Column(Modifier.fillMaxSize().padding(top = (top + BLAZE_NAVIGATION_BAR_HEIGHT).dp,
                            start = l.safeStart.dp, end = l.safeEnd.dp)) { sidebar() }
                    }
                    BarTitle(sidebarTitle, l.safeStart, width - l.safeEnd, top, l.ink, l.bold)
                }
            }
        }
        if (shownDetail || !showSidebar) {
            Box(Modifier.fillMaxSize().offset { IntOffset((x() * density).roundToInt(), 0) }.drawWithContent {
                val r = cardCorner()
                val at = x()
                if (r > 0f && at > 0f && at < width) {
                    clipPath(Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(r))) }) {
                        this@drawWithContent.drawContent()
                    }
                } else drawContent()
            }) {
                detail(PaddingValues(start = l.safeStart.dp, top = (top + BLAZE_NAVIGATION_BAR_HEIGHT).dp, end = l.safeEnd.dp))
                BarTitle(detailTitle, l.safeStart, width - l.safeEnd, top, l.ink, l.bold)
                BarButton(BlazeBarItem(stringResource(R.string.blazeui_back), GlassBarSymbol.CHEVRON_BACKWARD) { settle(true, 0f, interactive = false) },
                    l.backdrop, l.dark, l.accent, Offset(BAR_MARGIN, top), enabled = !showSidebar)
            }
        }
        val inspectorContent = inspector.content
        if (inspectorContent != null) {
            Box(Modifier.fillMaxSize()
                .sheet(inspector.effective, { inspector.dismiss() },
                    detents = listOf(BlazeSheetDetent.Large), dragIndicator = false) {
                    CompositionLocalProvider(LocalInInspectorContent provides true) { inspectorContent() }
                })
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPopShadow(edgePx: Float) {
    val sigma = POP_SHADOW_RADIUS / 2f * density
    val reach = 3f * sigma
    if (edgePx <= 0f) return
    val stops = (0..6).map { i ->
        val dist = reach * (1f - i / 6f)
        i / 6f to Color.Black.copy(alpha = POP_SHADOW_OPACITY * 0.5f * erfc(dist / (sigma * 1.41421356f)))
    }.toTypedArray()
    drawRect(Brush.horizontalGradient(*stops, startX = edgePx - reach, endX = edgePx),
        topLeft = Offset(edgePx - reach, 0f), size = Size(reach, size.height))
}

private fun erfc(x: Float): Float {
    val z = abs(x.toDouble()); val t = 1.0 / (1.0 + 0.3275911 * z)
    val y = t * (0.254829592 + t * (-0.284496736 + t * (1.421413741 + t * (-1.453152027 + t * 1.061405429)))) * kotlin.math.exp(-z * z)
    return (if (x >= 0f) y else 2.0 - y).toFloat()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RegularSplit(l: SplitLayout, columnVisibility: MutableState<BlazeNavigationSplitViewVisibility>,
    sidebar: @Composable () -> Unit, detail: @Composable (PaddingValues) -> Unit, sidebarTitle: String, detailTitle: String,
    inspector: SplitInspectorState) {
    val screen = LocalDensity.current
    val width = l.width
    val safeStart = l.safeStart
    val visibility by columnVisibility
    val open = when (visibility) {
        BlazeNavigationSplitViewVisibility.All -> true
        BlazeNavigationSplitViewVisibility.DetailOnly -> false
        BlazeNavigationSplitViewVisibility.Automatic -> width >= AUTOMATIC_OPEN_WIDTH
    }
    val progress = remember { Animatable(if (open) 1f else 0f) }
    var overlay by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(open) { if (!overlay) progress.animateTo(if (open) 1f else 0f, SIDEBAR_SPRING) }
    val column = BLAZE_SIDEBAR_CONTENT_WIDTH + safeStart
    fun closeOverlay() = scope.launch {
        progress.animateTo(0f, SIDEBAR_SPRING)
        overlay = false
    }
    val statusTop = WindowInsets.statusBars.getTop(screen) / screen.density
    val top = maxOf(statusTop, REGULAR_BAR_TOP)
    val p = { progress.value }
    val tile = { if (overlay) 0f else progress.value }
    val inspectorProgress = remember { Animatable(if (inspector.effective) 1f else 0f) }
    LaunchedEffect(inspector.effective) {
        inspectorProgress.animateTo(if (inspector.effective) 1f else 0f, INSPECTOR_SPRING)
    }
    val inspectorWidth = { resolveInspectorColumnWidth(inspector.widthSpec, (width - column * tile()).coerceAtLeast(0f)) }
    val inspectorShownWidth = { inspectorWidth() * inspectorProgress.value }
    Box(Modifier.fillMaxSize()) {
        detail(PaddingValues(start = (safeStart + BLAZE_SIDEBAR_CONTENT_WIDTH * tile()).dp,
            top = (top + BLAZE_NAVIGATION_BAR_HEIGHT).dp, end = (l.safeEnd + inspectorShownWidth()).dp))
    }
    BarTitle(detailTitle, safeStart + (column + TITLE_EDGE_INSET - safeStart) * tile(),
        width - l.safeEnd - inspectorShownWidth(), top, l.ink, l.bold)
    Box(Modifier.graphicsLayer { alpha = 1f - p() }) {
        BarButton(BlazeBarItem(stringResource(R.string.blazeui_show_sidebar), GlassBarSymbol.SIDEBAR_LEFT) { columnVisibility.value = BlazeNavigationSplitViewVisibility.All },
            l.backdrop, l.dark, l.accent, Offset(safeStart + CLOSED_TOGGLE_SHIFT, top), enabled = !open && !overlay)
    }
    if (overlay) {
        val dim = sidebarDimmingAlpha(l.dark)
        Box(Modifier.fillMaxSize()
            .drawBehind { drawRect(Color.Black.copy(alpha = dim * p().coerceIn(0f, 1f))) }
            .pointerInput(Unit) { detectTapGestures { if (!dragging) closeOverlay() } })
    }
    if ((!open && !overlay) || dragging) {
        Box(Modifier.width(SWIPE_EDGE_ZONE.dp).fillMaxHeight().systemGestureExclusion().pointerInput(column) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val d = density
                val startX = down.position.x; val startY = down.position.y
                val velocity = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
                var origin = Float.NaN
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    velocity.addPosition(change.uptimeMillis, change.position)
                    GlassLensTrace.sink?.invoke("SIDEBAR_TOUCH ${change.uptimeMillis} ${change.position.x / d} ${change.pressed}")
                    val dx = change.position.x - startX; val dy = change.position.y - startY
                    if (origin.isNaN()) {
                        if (!change.pressed) break
                        if (abs(dy) > viewConfiguration.touchSlop && abs(dy) > abs(dx)) break
                        if (dx < SWIPE_EDGE_HYSTERESIS * d || dx < abs(dy)) continue
                        origin = change.position.x
                        overlay = true; dragging = true
                    }
                    change.consume()
                    val fraction = (change.position.x - origin) / d / column
                    if (!change.pressed || fraction >= 1f || fraction < 0f) {
                        dragging = false
                        if (change.pressed) {
                            scope.launch { progress.snapTo(if (fraction >= 1f) 1f else 0f); if (fraction < 0f) overlay = false }
                            break
                        }
                        val v = velocity.calculateVelocity().x / d
                        val opens = sidebarSwipeOpens(fraction, v)
                        val remaining = if (opens) 1f - fraction else fraction
                        val v0 = sidebarReleaseVelocity(v, column, remaining)
                        scope.launch {
                            progress.animateTo(if (opens) 1f else 0f, spring(1f, uikitCriticalSpringStiffness(v0)),
                                (if (opens) 1f else -1f) * v0 * remaining)
                            if (!opens) overlay = false
                        }
                        break
                    }
                    scope.launch { progress.snapTo(fraction) }
                }
                if (dragging) { dragging = false; closeOverlay() }
            }
        })
    }
    val columnBackdrop = rememberGlassBackdrop()
    LaunchedEffect(Unit) {
        val sink = GlassLensTrace.sink ?: return@LaunchedEffect
        while (true) withFrameNanos { now -> sink("SIDEBAR $now ${progress.value * column}") }
    }
    Box(Modifier
        .graphicsLayer { translationX = -(1f - p()) * column * screen.density; alpha = if (p() > 0f) 1f else 0f }
        .excludedFromBackdrop(l.backdrop)) {
        Box(Modifier.glassBackdropSource(columnBackdrop)) { SidebarGlass(column, l.dark, l.accent, l.backdrop, p) }
        Column(Modifier.offset(safeStart.dp, (top + BLAZE_NAVIGATION_BAR_HEIGHT).dp).width(BLAZE_SIDEBAR_CONTENT_WIDTH.dp)) {
            CompositionLocalProvider(LocalSidebarChoice provides { if (overlay) closeOverlay() }) { sidebar() }
        }
        BarTitle(sidebarTitle, safeStart, column - TITLE_EDGE_INSET, top, l.ink, l.bold)
        BarButton(BlazeBarItem(stringResource(R.string.blazeui_hide_sidebar), GlassBarSymbol.SIDEBAR_LEFT) {
                if (overlay) closeOverlay() else columnVisibility.value = BlazeNavigationSplitViewVisibility.DetailOnly
            },
            columnBackdrop, l.dark, l.accent, Offset(column - OPEN_TOGGLE_INSET - BAR_PLATTER_HEIGHT, top), enabled = open || overlay)
    }
    val inspectorContent = inspector.content
    if (inspectorContent != null && inspectorProgress.value > 0f) {
        val shown = inspectorShownWidth()
        Box(Modifier.offset(x = (width - shown).dp).width(shown.dp).fillMaxHeight()
            .background(inspectorColumnColor(l.dark))) {
            CompositionLocalProvider(LocalInInspectorContent provides true) { inspectorContent() }
        }
    }
}

/**
 * One row of a sidebar list, as `Label(title, systemImage)` in SwiftUI's `List(selection)`: [icon] in the accent
 * colour, [label] in the label colour, [selected] on a capsule. In a collapsed [BlazeNavigationSplitView] a click also
 * returns to the detail. SF Symbols may not be used on Android; pass an [ImageVector] of the size the symbol has.
 */
@Composable
fun BlazeSidebarRow(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier,
    icon: ImageVector? = null, symbol: BlazeSymbol? = null, dark: Boolean = isBlazeDark(),
    accent: Color = if (dark) Color(0, 145, 255) else Color(0, 136, 255)) {
    val choose = LocalSidebarChoice.current
    val bold = blazeBoldText()
    val interaction = remember { MutableInteractionSource() }
    Box(modifier.fillMaxWidth().height(ROW_HEIGHT.dp).padding(horizontal = ROW_INSET.dp)
        .semantics { this.selected = selected }
        .clickable(interaction, indication = null, role = Role.Tab) { onClick(); choose() }
        .drawBehind {
            if (selected) drawVibrantRoundRect(Rect(Offset.Zero, size), size.height / 2f, SELECTION_VIBRANCY, dark)
        }) {
        if (symbol != null) {
            Box(Modifier.align(Alignment.CenterStart).offset((ICON_CENTER - 11f).dp).size(22.dp), contentAlignment = Alignment.Center) {
                CompositionLocalProvider(LocalBlazeContentColor provides accent) {
                    BlazeSymbolView(symbol, style = BlazeTextStyle.Body)
                }
            }
        } else if (icon != null) {
            val painter = rememberVectorPainter(icon)
            Image(painter, null, Modifier.align(Alignment.CenterStart)
                .offset((ICON_CENTER - icon.defaultWidth.value / 2f).dp).size(icon.defaultWidth, icon.defaultHeight),
                colorFilter = ColorFilter.tint(accent))
        }
        BasicText(label, Modifier.align(Alignment.CenterStart).offset(LABEL_START.dp).wrapContentHeight(unbounded = true),
            style = BlazeTextStyle.Body.textStyle(if (dark) Color.White else Color.Black, bold), maxLines = 1)
    }
}

private val LocalSidebarChoice = staticCompositionLocalOf<() -> Unit> { {} }

internal val LocalDisplayCornerRadius = staticCompositionLocalOf<Float?> { null }

internal val LocalSidebarReferenceValues = staticCompositionLocalOf { false }

@Composable
private fun SidebarGlass(widthDp: Float, dark: Boolean, accent: Color, backdrop: GlassBackdrop, progress: () -> Float) {
    val reference = LocalSidebarReferenceValues.current
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var heightDp by remember { mutableStateOf(0f) }
    val density = LocalDensity.current.density
    val short = if (heightDp > 0f) minOf(widthDp, heightDp) else widthDp
    val profile = remember(short, dark, reference) { sidebarGlass(short, dark, reference) }
    val optics = remember(dark) { GlassOptics.sheet(1f, dark) }
    val renderer = rememberGlassRenderer(profile, optics, 0, null)
    Box(Modifier.width(widthDp.dp).fillMaxHeight()
        .onGloballyPositioned { own = it; heightDp = it.size.height / density }
        .drawBehind {
            progress()
            drawPresentedGlass(backdrop, own, renderer, Rect(Offset.Zero, size), 0f)
            drawRect(accent, alpha = SIDEBAR_TINT_OPACITY)
        })
}

@Composable
private fun BarTitle(title: String, startDp: Float, endDp: Float, top: Float, ink: Color, bold: Boolean) {
    if (title.isEmpty() || endDp <= startDp) return
    Box(Modifier.offset(startDp.dp, top.dp).size((endDp - startDp).dp, BAR_PLATTER_HEIGHT.dp), contentAlignment = Alignment.Center) {
        BasicText(title, Modifier.wrapContentHeight(unbounded = true), style = BlazeTextStyle.Headline.textStyle(ink, bold), maxLines = 1)
    }
}

@Composable
private fun BarButton(item: BlazeBarItem, backdrop: GlassBackdrop, dark: Boolean, accent: Color, at: Offset, enabled: Boolean = true) {
    Box(Modifier.offset(at.x.dp, at.y.dp).excludedFromBackdrop(backdrop)) {
        GlassBarGroups(listOf(BlazeBarGroup(listOf(item))), backdrop, dark, accent, Modifier, enabled)
    }
}

internal fun sidebarGlass(shortSideDp: Float, dark: Boolean, reference: Boolean = false): GlassProfile {
    require(shortSideDp.isFinite() && shortSideDp > 0f)
    val capture = if (reference) 0.25f else GlassProfile.SHEET_CAPTURE_SCALE
    val blurRadius = 4f
    val fillRadius = 8f
    val fill = if (reference) 0.9f else 0.675f
    return GlassProfile(
        kind = GlassMaterialKind.SHEET,
        refractionThreshold0 = -1f, refractionThreshold1 = 0f, refractionOpacity = 0f,
        blurRadius = blurRadius,
        blurDistances = listOf(-shortSideDp / 2f, -1f, 0f, 0f),
        blurOpacities = listOf(1f, 0.5f, 0.5f, 1f),
        fillBlurRadius = fillRadius,
        fillLightenOpacity = if (dark) 0f else fill,
        fillDarkenOpacity = if (dark) fill else 0f,
        fillNormalOpacity = if (reference) 0.5f else 0f,
        faceBlack = if (dark) 0.1f else 0.4f, faceWhite = if (dark) 0.5f else 1.03f,
        faceSaturation = if (dark) 0.6f else 1.2f,
        faceFill = if (dark) listOf(0f, 0f, 0f, 0f) else listOf(1f, 1f, 1f, if (reference) 0.2f else 0f),
        faceMaxLuma = if (dark) 1f else 0.85f,
        clampLimit = 1f + (if (reference) 9999f else 1.2f),
        postFilter = false,
        atlasSigmasDp = listOf(GlassProfile.mipSigmaDp(blurRadius / 2f, capture), GlassProfile.mipSigmaDp(blurRadius, capture),
            GlassProfile.mipSigmaDp(fillRadius, capture)).map { it / 0.57735026f },
        atlasLevels = listOf(blurRadius / 2f, blurRadius),
        lowLevelSharp = false,
        rimLight = 0f,
        rimKeySpread = (Math.PI / 2).toFloat(),
    )
}

/** Default sidebar content width in dp (320 pt). */
const val BLAZE_SIDEBAR_CONTENT_WIDTH = 320f
private const val REGULAR_WIDTH = 900f
private const val AUTOMATIC_OPEN_WIDTH = 1024f
private const val REGULAR_BAR_TOP = 24f
private const val TITLE_EDGE_INSET = 19.33f
private const val CLOSED_TOGGLE_SHIFT = -9f
private const val OPEN_TOGGLE_INSET = 10f
private const val ROW_HEIGHT = 52f
private const val ROW_INSET = 16f
private const val ICON_CENTER = 28f
private const val LABEL_START = 50f
private const val SELECTION_VIBRANCY = 0.08f
private const val SIDEBAR_TINT_OPACITY = 0.03f
private val SIDEBAR_SPRING = spring<Float>(dampingRatio = 1f, stiffness = 341.024f)
