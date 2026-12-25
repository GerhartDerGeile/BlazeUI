package io.github.gerhartdergeile.blazeui

import androidx.compose.runtime.derivedStateOf
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

internal enum class GlassTabSymbol { LIST_BULLET, SQUARE_FILL, INFO_CIRCLE_FILL, MAGNIFYINGGLASS, CIRCLE_GRID_3X3_FILL, LIST_NUMBER,
    SLIDER_HORIZONTAL_3 }

/**
 * One tab, as SwiftUI's `Tab(title, systemImage:, role)`: [symbol] above [title]; [badge] is its `.badge(…)`
 * count/label.
 */
@Immutable
data class BlazeTab(val title: String, val symbol: BlazeSymbol, val role: BlazeTabRole = BlazeTabRole.Default,
    val badge: String? = null)

/**
 * Floating tab bar as `UITabBar` draws it with glass (SwiftUI `TabView`).
 *
 * At rest.
 *
 * In use. The lifted lens refracts the page behind the bar, not the platter and titles under it.
 *
 * Minimizing on scroll: see [TabBarMinimize].
 */
@Composable
fun BlazeTabBar(
    tabs: List<BlazeTab>,
    selected: Int,
    onSelect: (Int) -> Unit,
    backdrop: GlassBackdrop = requireGlassBackdrop(LocalGlassBackdrop.current),
    modifier: Modifier = Modifier,
    dark: Boolean = isBlazeDark(),
    tabModifier: (Int) -> Modifier = { Modifier },
    scrollOffset: Float = 0f,
    minimizeOnScroll: Boolean = false,
    scrollTracking: Boolean = true,
    accessory: (@Composable () -> Unit)? = null,
    minimizeBehavior: BlazeTabBarMinimizeBehavior = if (minimizeOnScroll) BlazeTabBarMinimizeBehavior.OnScrollDown else BlazeTabBarMinimizeBehavior.Automatic,
) {
    val n = tabs.size
    require(n >= 1)
    val screenWidth = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.toFloat()
    val bold = blazeBoldText()
    val titleMeasurer = rememberTextMeasurer()
    val widestTitle = remember(tabs, bold) {
        tabs.maxOf { titleMeasurer.measure(it.title, tabTitleStyle(TITLE_WEIGHT, bold), density = androidx.compose.ui.unit.Density(1f)).size.width.toFloat() }
    }
    val button = tabButtonWidth(widestTitle)
    val width = if (accessory != null) screenWidth - 2f * ACCESSORY_MARGIN
        else minOf(2f * TAB_INSET + n * button - (n - 1) * TAB_BUTTON_OVERLAP, screenWidth - 2f * ACCESSORY_MARGIN)
    val layout = remember(width, n, accessory != null) { TabLayout(width, n, fixedOverlap = if (accessory != null) null else TAB_BUTTON_OVERLAP) }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val titleDensity = androidx.compose.ui.platform.LocalDensity.current
    val (titles, selectedTitles) = remember(tabs.map { it.title }, bold, titleDensity, layout, titleMeasurer) {
        fun fitted(weight: Int) = tabs.map {
            titleMeasurer.measureTabTitle(it.title, tabTitleStyle(weight, bold), titleDensity, layout.titleWidth * titleDensity.density)
        }
        fitted(TITLE_WEIGHT) to fitted(TITLE_WEIGHT_SELECTED)
    }
    var touch by remember { mutableStateOf<TabTouch?>(null) }
    var shown by remember { mutableIntStateOf(selected) }
    LaunchedEffect(selected) { shown = selected }
    val currentSelect by rememberUpdatedState(onSelect)
    val moved = touch?.let { kotlin.math.abs(it.now.x - it.down.x) > 0.5f } == true
    val baseLens = rememberGlassLens(touch != null, Size(layout.button, TAB_BUTTON_HEIGHT),
        Size(layout.button + LENS_GROWTH, TAB_BUTTON_HEIGHT + LENS_GROWTH), GlassLensStyle.LARGE)
    val lens = remember(baseLens) {
        GlassLensState(baseLens.progress, androidx.compose.animation.core.Animatable(layout.button),
            androidx.compose.animation.core.Animatable(TAB_BUTTON_HEIGHT))
    }
    val first = layout.centerX(0); val last = layout.centerX(n - 1)
    val home = layout.centerX(shown)
    val target = touch?.let { t -> segmentDragCenter(layout.centerX(nearestTab(layout, t.down.x, n)) + t.now.x - t.down.x, first, last) } ?: home
    val cx = rememberSpringFollower(home, target, LENS_DAMPING, if (moved) LENS_DRAG_RESPONSE else LENS_RESPONSE)
    val setTouch = { pt: TabTouch? ->
        val end = touch
        if (pt == null && end != null) {
            val i = nearestTab(layout, segmentDragCenter(layout.centerX(nearestTab(layout, end.down.x, n)) + end.now.x - end.down.x, first, last), n)
            if (i != shown) { shown = i; currentSelect(i) }
            else if (nearestTab(layout, end.down.x, n) == i) currentSelect(i)
        }
        touch = pt
    }
    val currentSetTouch by rememberUpdatedState(setTouch)
    val press = remember(width) { GlassPressProfile.forSize(width.toDouble(), BLAZE_TAB_BAR_HEIGHT.toDouble()) }
    val pressTouch = touch?.takeIf { !it.fromCircle }
    val flexTarget = pressTouch?.let { t ->
        press.flexTargetForFinger(width.toDouble(), BLAZE_TAB_BAR_HEIGHT.toDouble(), true, t.down.x.toDouble(), t.down.y.toDouble(),
            t.now.x.toDouble(), t.now.y.toDouble())
    } ?: GlassFlex.IDENTITY
    val pressFlexState = rememberGlassFlex(press, flexTarget, tracking = pressTouch != null)
    val minimize = rememberTabBarMinimize(scrollOffset, minimizeBehavior, scrollTracking)
    var barLeftPt by remember { mutableStateOf(0f) }
    val platterFlexState = remember(pressFlexState, minimize) {
        object { val value: GlassFlex get() { val f = pressFlexState.value; val t = minimize.trackingScale()
            val e = (-minimize.morph.value).coerceAtLeast(0f)
            if (e == 0f) return GlassFlex(f.scaleX * t, f.scaleY * t, f.driftX, f.driftY)
            val circleX = MINI_LEFT + MINI_SIZE / 2f - barLeftPt
            return GlassFlex(f.scaleX * t * (1f + e * (width - MINI_SIZE) / width), f.scaleY * t * (1f + e * (BLAZE_TAB_BAR_HEIGHT - MINI_SIZE) / BLAZE_TAB_BAR_HEIGHT),
                f.driftX + e * (width / 2f - circleX), f.driftY) } }
    }
    val flex = { platterFlexState.value }
    val lensRect = {
        val m = flexRect(Rect(cx.value, BLAZE_TAB_BAR_HEIGHT / 2f, cx.value, BLAZE_TAB_BAR_HEIGHT / 2f), platterFlexState.value, width).center
        val c = lens.visibleCenter(m); val sz = lens.visibleSize()
        Rect(c.x - sz.width / 2f, c.y - sz.height / 2f, c.x + sz.width / 2f, c.y + sz.height / 2f)
    }
    val restAlpha = { 1f - lens.progress.value }
    LaunchedEffect(lens) {
        while (true) {
            androidx.compose.runtime.withFrameNanos { }
            val f = platterFlexState.value
            lens.width.snapTo(baseLens.width.value * f.scaleX.toFloat())
            lens.height.snapTo(baseLens.height.value * f.scaleY.toFloat())
        }
    }
    val traceSink = GlassLensTrace.sink
    if (traceSink != null) {
        LaunchedEffect(traceSink) {
            while (true) {
                androidx.compose.runtime.withFrameNanos { now ->
                    val r = lensRect(); val f = platterFlexState.value
                    traceSink("TAB $now ${r.left} ${r.top} ${r.width} ${r.height} ${width * f.scaleX} ${BLAZE_TAB_BAR_HEIGHT * f.scaleY} ${minimize.morph.value}")
                }
            }
        }
    }
    Box(Modifier.excludedFromBackdrop(backdrop).then(modifier).size(width.dp, BLAZE_TAB_BAR_HEIGHT.dp)
        .onGloballyPositioned { barLeftPt = it.boundsInRoot().left / density }) {
    if (accessory != null) {
        val p = minimize.morph.value.coerceIn(0f, 1f)
        val inlineLeft = MINI_LEFT + MINI_SIZE + ACCESSORY_INLINE_GAP - barLeftPt
        val inlineWidth = (screenWidth - 2f * MINI_LEFT - MINI_SIZE - ACCESSORY_INLINE_GAP).coerceAtLeast(120f)
        val accX = inlineLeft * p
        val accY = (-ACCESSORY_GAP - ACCESSORY_HEIGHT) * (1f - p) + ((BLAZE_TAB_BAR_HEIGHT - ACCESSORY_HEIGHT) / 2f) * p
        val accW = width * (1f - p) + inlineWidth * p
        val accessoryPlacement = tabViewBottomAccessoryPlacement(minimize.minimized)
        Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)
            .offset(accX.dp, accY.dp).requiredSize(accW.dp, ACCESSORY_HEIGHT.dp)) {
            GlassButtonSurface({}, backdrop, accW.dp, ACCESSORY_HEIGHT.dp, dark = dark) {
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalBlazeTabViewBottomAccessoryPlacement provides accessoryPlacement,
                ) { accessory() }
            }
        }
    }
    val miniInk = inkOverGlass(if (dark) NORMAL_INK_DARK else NORMAL_INK_LIGHT, dark)
    val miniPill = inkOverGlass(if (dark) SELECTION_DARK else SELECTION_LIGHT, dark)
    val miniSelectedInk = inkOverGrey(if (dark) SELECTED_INK_DARK else SELECTED_INK_LIGHT, miniPill.red)
    val miniTouch = remember { MinimizedTouch() }
    val searchIndex = tabs.indexOfFirst { it.role == BlazeTabRole.Search }
    var lastNonSearch by remember(tabs.size, searchIndex) {
        mutableIntStateOf(if (shown != searchIndex) shown else tabs.indices.firstOrNull { it != searchIndex } ?: 0)
    }
    LaunchedEffect(shown, searchIndex) { if (shown != searchIndex) lastNonSearch = shown }
    val (leftCircleIndex, rightSearchIndex) = minimizedTabCircles(shown, searchIndex, lastNonSearch, tabs.size)
    val searchMorphs = rightSearchIndex != null && accessory == null
    val onSearchTab = searchMorphs && shown == searchIndex
    val selectedCircleInk = remember(dark) { circleInk(dark) }
    val searchCircleX = screenWidth - MINI_LEFT - MINI_SIZE / 2f
    if (searchMorphs) {
        if (minimize.settled) Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)
            .offset((searchCircleX - MINI_SIZE / 2f - barLeftPt).dp, ((BLAZE_TAB_BAR_HEIGHT - MINI_SIZE) / 2f).dp)
            .requiredSize(MINI_SIZE.dp)) {
            GlassButtonSurface(
                {
                    if (!onSearchTab) { shown = searchIndex; currentSelect(searchIndex) }
                    minimize.expand()
                },
                backdrop,
                MINI_SIZE.dp,
                MINI_SIZE.dp,
                modifier = Modifier.semantics {
                    contentDescription = tabs[searchIndex].title
                    tabs[searchIndex].badge?.let { stateDescription = it }
                },
                dark = dark,
            ) {
                Canvas(Modifier.requiredSize(MINI_SIZE.dp)) {
                    if (onSearchTab) drawVibrantSymbol(tabs[searchIndex].symbol, center, selectedCircleInk, 1f)
                    else drawSymbolInTab(tabs[searchIndex].symbol, center, miniInk)
                }
            }
        }
    }
    MinimizedBar(minimize, backdrop, width, dark, home = { Offset(layout.centerX(leftCircleIndex), SYMBOL_CENTER_Y) },
        symbol = tabs[leftCircleIndex].symbol, symbolSelected = !onSearchTab, normalInk = miniInk,
        platter = { Rect(0f, 0f, width, BLAZE_TAB_BAR_HEIGHT) }, glassScale = { minimize.scale.value },
        search = remember(searchMorphs, onSearchTab, searchIndex, layout, tabs, miniInk, selectedCircleInk, miniSelectedInk, titles, selectedTitles, searchCircleX) { if (!searchMorphs) null else SearchMorph(
            from = { Rect(layout.centerX(searchIndex) - layout.button / 2f, (BLAZE_TAB_BAR_HEIGHT - TAB_BUTTON_HEIGHT) / 2f,
                layout.centerX(searchIndex) + layout.button / 2f, (BLAZE_TAB_BAR_HEIGHT + TAB_BUTTON_HEIGHT) / 2f) },
            centerX = { searchCircleX - barLeftPt },
            tab = { c, withSymbol -> translate(c.x - layout.centerX(searchIndex) * density, c.y - BLAZE_TAB_BAR_HEIGHT / 2f * density) {
                drawTab(layout, tabs[searchIndex], searchIndex,
                    if (onSearchTab) selectedTitles[searchIndex] else titles[searchIndex],
                    if (onSearchTab) miniSelectedInk else miniInk,
                    symbol = withSymbol) } },
            symbol = { c, alpha ->
                if (onSearchTab) drawVibrantSymbol(tabs[searchIndex].symbol, c, selectedCircleInk, alpha)
                else drawSymbolInTab(tabs[searchIndex].symbol, c, miniInk.copy(alpha = miniInk.alpha * alpha))
            }) },
        circleCenterX = { MINI_LEFT + MINI_SIZE / 2f - barLeftPt },
        pill = { Rect(layout.centerX(shown) - layout.button / 2f, (BLAZE_TAB_BAR_HEIGHT - TAB_BUTTON_HEIGHT) / 2f,
            layout.centerX(shown) + layout.button / 2f, (BLAZE_TAB_BAR_HEIGHT + TAB_BUTTON_HEIGHT) / 2f) }, pillAlpha = restAlpha,
        touch = miniTouch,
        content = { expanding ->
            tabs.forEachIndexed { i, tab ->
                if (searchMorphs && i == searchIndex) return@forEachIndexed
                val sel = expanding && i == shown
                val hideSymbol = sel || (expanding && onSearchTab && i == leftCircleIndex)
                drawTab(layout, tab, i, if (sel) selectedTitles[i] else titles[i],
                    if (sel) miniSelectedInk else miniInk, symbol = !hideSymbol)
            }
        })
    val barAlpha = { if (minimize.morph.value > MORPH_START) 0f else 1f }
    val lensAlpha = { val p = minimize.morph.value
        if (minimize.minimized) (if (p > MORPH_START) 0f else 1f) else ((LENS_IN_FROM - p) / (LENS_IN_FROM - LENS_IN_TO)).coerceIn(0f, 1f) }
    var platterGlow by remember { mutableStateOf(GlassGlow()) }
    val platterGlass = rememberGraphicsLayer()
    Box(Modifier.fillMaxSize()) {
      Box(Modifier.fillMaxSize().graphicsLayer { alpha = barAlpha() }.drawWithContent { if (barAlpha() > 0f) drawContent() }) {
        GlassButtonSurface({}, backdrop, width.dp, BLAZE_TAB_BAR_HEIGHT.dp, enabled = false, dark = dark, flexOverride = flex,
            externalTouch = pressTouch?.let { GlassFinger(it.down, it.now) }, onGlow = { platterGlow = it },
            handlesClick = !minimize.minimized, glassLayer = platterGlass) {}
        Box(Modifier.fillMaxSize().drawWithContent { if (lens.progress.value > 0f) drawContent() }) {
            RestingSelection(platterGlass, width, dark, lensRect, restAlpha)
        }
      }
        val lensCenterPt = {
            val f = platterFlexState.value
            val c = flexRect(Rect(cx.value, BLAZE_TAB_BAR_HEIGHT / 2f, cx.value, BLAZE_TAB_BAR_HEIGHT / 2f), f, width).center
            Offset(c.x + LENS_PAD, c.y + LENS_PAD)
        }
        val lensBackdrop = rememberGlassBackdrop()
        val la = rememberGraphicsLayer(); val ll = rememberGraphicsLayer(); val lh = rememberGraphicsLayer(); val lf = rememberGraphicsLayer()
        val glowLayer = rememberGraphicsLayer()
        val warpLayer = rememberGraphicsLayer()
        val backdropWarp = remember { LensBackdropWarp() }
        val glowEffect = remember { GlassGlowEffect() }
        val platterRenderer = remember(la, ll, lh, lf, dark) {
            GlassRenderer(la, ll, lh, lf, 0, GlassOptics.regular(BLAZE_TAB_BAR_HEIGHT, button = true, dark = dark),
                profile = GlassProfile.regular(BLAZE_TAB_BAR_HEIGHT, button = true, dark = dark))
        }
        val aa = rememberGraphicsLayer(); val al = rememberGraphicsLayer(); val ah = rememberGraphicsLayer(); val af = rememberGraphicsLayer()
        val accessoryLayer = rememberGraphicsLayer()
        val accessoryRenderer = remember(aa, al, ah, af, dark, accessory != null) {
            if (accessory == null) null else GlassRenderer(aa, al, ah, af, 0,
                GlassOptics.regular(ACCESSORY_HEIGHT, button = true, dark = dark),
                profile = GlassProfile.regular(ACCESSORY_HEIGHT, button = true, dark = dark))
        }
        Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).offset((-LENS_PAD).dp, (-LENS_PAD).dp)
            .requiredSize((width + 2 * LENS_PAD).dp, (BLAZE_TAB_BAR_HEIGHT + 2 * LENS_PAD).dp)
            .onGloballyPositioned { lensBackdrop.coordinates = it; lensBackdrop.size = it.size }
            .drawBehind {
                if (lens.progress.value <= 0f) return@drawBehind
                val page = backdrop.coordinates; val self = lensBackdrop.coordinates
                if (page == null || self == null || !page.isAttached || !self.isAttached || backdrop.size.width == 0) return@drawBehind
                val origin = page.localPositionOf(self, Offset.Zero)
                val f = platterFlexState.value
                val d = density
                val rest = Rect(LENS_PAD * d, LENS_PAD * d, (LENS_PAD + width) * d, (LENS_PAD + BLAZE_TAB_BAR_HEIGHT) * d)
                val sx = f.scaleX.toFloat(); val sy = f.scaleY.toFloat()
                val c = rest.center + Offset(f.driftX.toFloat() * d, f.driftY.toFloat() * d)
                val glass = Rect(c.x - rest.width * sx / 2f, c.y - rest.height * sy / 2f, c.x + rest.width * sx / 2f, c.y + rest.height * sy / 2f)
                val boxSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())
                val dens = androidx.compose.ui.unit.Density(d, fontScale)
                glowLayer.record(dens, layoutDirection, boxSize) {
                    translate(-origin.x, -origin.y) {
                        platterRenderer.draw(this, backdrop.layer, glass.translate(origin), rest.height / 2f, rest.height / 2f,
                            viewport = Size(backdrop.size.width.toFloat(), backdrop.size.height.toFloat()), shapeScaleX = sx, shapeScaleY = sy)
                    }
                }
                val g = platterGlow
                glowLayer.renderEffect = if (!g.visible) null else glowEffect.effect(g, press, minOf(width, BLAZE_TAB_BAR_HEIGHT).toDouble(),
                    glass, rest.height / 2f, glass.left to glass.top, (d * sx) to (d * sy), sx to sy,
                    littleGain = GlassGlowSpec.littleGain(dark))
                if (accessoryRenderer != null) {
                    val top = (LENS_PAD - ACCESSORY_GAP - ACCESSORY_HEIGHT) * d
                    val acc = Rect(LENS_PAD * d, top, (LENS_PAD + width) * d, top + ACCESSORY_HEIGHT * d)
                    accessoryLayer.record(dens, layoutDirection, boxSize) {
                        translate(-origin.x, -origin.y) {
                            accessoryRenderer.draw(this, backdrop.layer, acc.translate(origin), acc.height / 2f, acc.height / 2f,
                                viewport = Size(backdrop.size.width.toFloat(), backdrop.size.height.toFloat()))
                        }
                    }
                }
                warpLayer.record(dens, layoutDirection, boxSize) {
                    translate(-origin.x, -origin.y) { drawLayer(backdrop.layer) }
                    if (accessoryRenderer != null) drawLayer(accessoryLayer)
                    drawLayer(glowLayer)
                }
                val lift = ((baseLens.width.value - layout.button) / LENS_GROWTH).coerceIn(0f, 1f)
                val lc = lens.visibleCenter(lensCenterPt())
                warpLayer.renderEffect = backdropWarp.effect(Offset(lc.x * d, lc.y * d), lens.visibleSize() * d,
                    LensBackdropWarp.amount(lift, GlassLensStyle.LARGE), LensBackdropWarp.blur(lift, GlassLensStyle.LARGE), d)
                lensBackdrop.layer.record(dens, layoutDirection, boxSize) { drawLayer(warpLayer) }
            })
        Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).offset((-LENS_PAD).dp, (-LENS_PAD).dp)
            .requiredSize((width + 2 * LENS_PAD).dp, (BLAZE_TAB_BAR_HEIGHT + 2 * LENS_PAD).dp).graphicsLayer { alpha = lensAlpha() }) {
            val liftedInk = remember(dark) { circleInk(dark) }
            val lensCenter = lensCenterPt
            GlassLens(lens, lensCenter, lensBackdrop,
                (width + 2 * LENS_PAD).dp, (BLAZE_TAB_BAR_HEIGHT + 2 * LENS_PAD).dp, TAB_BUTTON_HEIGHT + LENS_GROWTH,
                GlassLensStyle.LARGE, Color.Transparent, dark = dark, fringeAspectSwap = true,
                liftedContentVibrant = liftedInk.mul to liftedInk.add, liftedContent = {
                    val f = platterFlexState.value
                    translate(LENS_PAD * density, LENS_PAD * density) {
                        tabs.forEachIndexed { i, tab ->
                            val title = selectedTitles[i]
                            val placement = liftedTabPlacement(
                                layout = layout,
                                index = i,
                                flex = f,
                                lensWidthPt = lens.width.value,
                                lensHeightPt = lens.height.value,
                                titleWidthPt = title.size.width / density,
                            )
                            drawLiftedTab(tab, title, placement, Color.White)
                        }
                    }
                })
        }
      val presentationHost = LocalGlassPresentationHost.current
      Box(Modifier.fillMaxSize().drawWithContent { if (barAlpha() > 0f) drawContent() }) {
        TabBarCopies(platterGlass, width, dark, flex, lensRect, restAlpha, selectionBelow = { lens.progress.value <= 0f },
            dimProgress = { presentationHost?.tintDimProgress() ?: 0f },
            key = listOf(tabs, bold, titleDensity.fontScale), normal = {
                tabs.forEachIndexed { i, tab -> drawTab(layout, tab, i, titles[i]) }
            }, selected = {
                tabs.forEachIndexed { i, tab -> drawTab(layout, tab, i, selectedTitles[i]) }
            })
      }
        val badgeAlpha = { (1f - minimize.morph.value.coerceIn(0f, 1f)) * barAlpha() }
        val showsBadges by remember(minimize) { derivedStateOf { badgeAlpha() > 0f } }
        if (tabs.any { it.badge != null } && showsBadges) Box(Modifier.fillMaxSize().graphicsLayer {
            val f = flex()
            scaleX = f.scaleX.toFloat(); scaleY = f.scaleY.toFloat()
            translationX = f.driftX.toFloat() * density; translationY = f.driftY.toFloat() * density
            alpha = badgeAlpha()
        }) {
            tabs.forEachIndexed { i, tab ->
                tab.badge?.let { text ->
                    BlazeBadge(text, Modifier.clearAndSetSemantics {}.offset(x = (layout.centerX(i) + BADGE_CENTER_DX).dp,
                        y = (SYMBOL_CENTER_Y + BADGE_CENTER_DY).dp)
                        .graphicsLayer { translationX = -size.width / 2f; translationY = -size.height / 2f })
                }
            }
        }
    }
        Box(Modifier.fillMaxSize().then(if (minimize.minimized) Modifier else SharedTouchElement { p ->
            val pt = p?.let { now -> Offset(now.first / density, now.second / density) }?.let { now -> TabTouch(touch?.down ?: now, now) }
            setTouch(pt)
        }))
        if (!minimize.minimized) tabs.forEachIndexed { i, tab ->
            val left = if (i == 0) 0f else (layout.centerX(i - 1) + layout.centerX(i)) / 2f
            val right = if (i == n - 1) width else (layout.centerX(i) + layout.centerX(i + 1)) / 2f
            Box(Modifier.offset(left.dp, 0.dp).size((right - left).dp, BLAZE_TAB_BAR_HEIGHT.dp).then(tabModifier(i)).semantics {
                role = Role.Tab; this.selected = i == selected; contentDescription = tab.title
                tab.badge?.let { stateDescription = it }
                onClick { shown = i; currentSelect(i); true }
            })
        }
        MinimizedCircleTouch(minimize, miniTouch, circleCenterX = { MINI_LEFT + MINI_SIZE / 2f - barLeftPt },
            tab = tabs[leftCircleIndex],
            onTap = {
                if (onSearchTab) { shown = leftCircleIndex; currentSelect(leftCircleIndex) }
                minimize.expand()
            },
            onDrag = { p -> currentSetTouch(p?.let { TabTouch(Offset(layout.centerX(shown), BLAZE_TAB_BAR_HEIGHT / 2f), it, fromCircle = true) }) })
    }
}

internal enum class TabBarMinimizeAction { None, Collapse, Expand, Retarget }

internal data class TabBarMinimizeStep(
    val action: TabBarMinimizeAction,
    val scaleTarget: Float = 1f,
    val response: Float = TRACKING_RESPONSE,
)

internal class TabBarMinimizeLogic {
    enum class Phase { Accumulating, Engaged, Locked }

    var minimized: Boolean = false
        private set
    var phase: Phase = Phase.Locked
        private set
    var progress: Float = 0f
        private set
    private var engagedAt = 0f
    private var lastOffset = Float.NaN
    private var wasTracking = false
    private var wasDecelerating = false
    private var lastBehavior: BlazeTabBarMinimizeBehavior? = null

    fun update(
        contentOffset: Float,
        behavior: BlazeTabBarMinimizeBehavior,
        tracking: Boolean,
        decelerating: Boolean = false,
        maxOffset: Float = Float.POSITIVE_INFINITY,
        targetOffset: Float = Float.NaN,
    ): TabBarMinimizeStep {
        val offset = if (decelerating && !tracking && !targetOffset.isNaN()) targetOffset else contentOffset
        val began = tracking && !wasTracking
        val ended = (wasTracking || wasDecelerating) && !tracking && !decelerating
        val releasedIntoDeceleration = wasTracking && !tracking && decelerating
        wasTracking = tracking
        wasDecelerating = decelerating
        if (lastBehavior != behavior) {
            lastBehavior = behavior
            phase = Phase.Locked
        }
        val active = behavior == BlazeTabBarMinimizeBehavior.OnScrollDown || behavior == BlazeTabBarMinimizeBehavior.OnScrollUp
        if (!active) {
            lastOffset = offset
            phase = Phase.Locked
            progress = 0f
            if (minimized) {
                minimized = false
                return TabBarMinimizeStep(TabBarMinimizeAction.Expand, 1f, TRACKING_RESPONSE)
            }
            return TabBarMinimizeStep(TabBarMinimizeAction.Retarget, 1f, TRACKING_RESPONSE)
        }
        if (began) phase = Phase.Accumulating
        if (!tracking && !decelerating) {
            lastOffset = offset
            if (!ended || phase == Phase.Locked) return TabBarMinimizeStep(TabBarMinimizeAction.None)
            phase = Phase.Locked
            val rounded = kotlin.math.floor(progress)
            return if (rounded == progress) TabBarMinimizeStep(TabBarMinimizeAction.None) else setProgress(rounded, tracking = false)
        }
        val last = if (lastOffset.isNaN()) offset else lastOffset
        lastOffset = offset
        val down = behavior == BlazeTabBarMinimizeBehavior.OnScrollDown
        val atRelease = if (releasedIntoDeceleration) scrolled(last, 0f, down, maxOffset, tracking) else null
        val moved = if (offset != last) scrolled(offset, offset - last, down, maxOffset, tracking) else null
        return moved?.takeIf { it.action != TabBarMinimizeAction.None } ?: atRelease ?: moved
            ?: TabBarMinimizeStep(TabBarMinimizeAction.None)
    }

    private fun scrolled(cur: Float, delta: Float, down: Boolean, max: Float, tracking: Boolean): TabBarMinimizeStep {
        val min = 0f
        if (phase == Phase.Locked) return TabBarMinimizeStep(TabBarMinimizeAction.None)
        val inside = when {
            cur < min -> minOf(delta, 0f)
            cur > max -> maxOf(delta, 0f)
            else -> delta
        }
        var change = if (down) inside else -inside
        if (phase == Phase.Accumulating) {
            val farEnd = if (down) cur >= max else cur <= min
            if (farEnd && change > 0f && progress != 0f) return lock(0f)
            if (change < SCROLL_AWAY_THRESHOLD || max - min < 1.5f * (SCROLL_AWAY_THRESHOLD + SCROLL_AWAY_DISTANCE)) {
                return TabBarMinimizeStep(TabBarMinimizeAction.None)
            }
            phase = Phase.Engaged
            engagedAt = progress
            change = maxOf(change - SCROLL_AWAY_THRESHOLD, 0f)
        }
        val nearEnd = if (down) cur <= min else cur >= max
        if (nearEnd && change < 0f && engagedAt != 0f) return lock(0f)
        if (progress == 1f) return TabBarMinimizeStep(TabBarMinimizeAction.None)
        val next = (progress + change / SCROLL_AWAY_DISTANCE).coerceIn(PROGRESS_MIN, 1f)
        if (next == progress) return TabBarMinimizeStep(TabBarMinimizeAction.None)
        if (next == 1f) return lock(1f)
        return setProgress(next, tracking)
    }

    private fun lock(to: Float): TabBarMinimizeStep {
        phase = Phase.Locked
        return if (progress == to) TabBarMinimizeStep(TabBarMinimizeAction.None) else setProgress(to, tracking = false)
    }

    private fun setProgress(to: Float, tracking: Boolean): TabBarMinimizeStep {
        progress = to
        if (to >= 1f) {
            if (minimized) return TabBarMinimizeStep(TabBarMinimizeAction.None)
            minimized = true
            return TabBarMinimizeStep(TabBarMinimizeAction.Collapse, 1f, HINT_RESET_RESPONSE)
        }
        if (minimized) {
            minimized = false
            return TabBarMinimizeStep(TabBarMinimizeAction.Expand, 1f, TRACKING_RESPONSE)
        }
        val scale = if (to <= 0f) 1f else 1f - SCROLL_AWAY_MULTIPLIER * to
        return TabBarMinimizeStep(TabBarMinimizeAction.Retarget, scale, if (tracking) TRACKING_RESPONSE else PROGRESS_RESPONSE)
    }

    fun expand(): Boolean {
        if (!minimized) return false
        minimized = false
        progress = 0f
        phase = Phase.Locked
        return true
    }
}

@androidx.compose.runtime.Stable
internal class TabBarMinimize(private val scope: kotlinx.coroutines.CoroutineScope) {
    private val logic = TabBarMinimizeLogic()
    var minimized by mutableStateOf(false); private set
    var enabled by mutableStateOf(false)
    val morph = androidx.compose.animation.core.Animatable(0f)
    val spread = androidx.compose.animation.core.Animatable(0f)
    private var handing by mutableStateOf(false)
    private var handoff: kotlinx.coroutines.Job? = null
    val settled: Boolean get() = minimized && !handing && !morph.isRunning && morph.value >= 1f
    val scale = androidx.compose.animation.core.Animatable(1f)
    private var target = 1f
    fun trackingScale(): Float = scale.value
    fun update(newOffset: Float, behavior: BlazeTabBarMinimizeBehavior, tracking: Boolean, phase: TabBarScrollPhase) {
        enabled = behavior == BlazeTabBarMinimizeBehavior.OnScrollDown || behavior == BlazeTabBarMinimizeBehavior.OnScrollUp
        val step = logic.update(newOffset, behavior, tracking, phase.decelerating, phase.maxOffset, phase.targetOffset)
        when (step.action) {
            TabBarMinimizeAction.None -> Unit
            TabBarMinimizeAction.Retarget -> retarget(step.scaleTarget, step.response)
            TabBarMinimizeAction.Collapse -> {
                minimized = true
                retarget(step.scaleTarget, step.response)
                scope.launch {
                    morph.snapTo(MORPH_START); spread.snapTo(MORPH_START)
                    handing = true; handoff?.cancel()
                    handoff = launch { kotlinx.coroutines.delay((MORPH_HANDOFF * 1000).toLong()); handing = false }
                    repeat(2) { androidx.compose.runtime.withFrameNanos { } }
                    launch { spread.animateTo(1f, iosSpring(SPREAD_DAMPING, MORPH_RESPONSE, MORPH_THRESHOLD), MORPH_VELOCITY) }
                    morph.animateTo(1f, iosSpring(MORPH_DAMPING, MORPH_RESPONSE, MORPH_THRESHOLD), MORPH_VELOCITY)
                }
            }
            TabBarMinimizeAction.Expand -> {
                minimized = false
                retarget(step.scaleTarget, step.response)
                runExpand()
            }
        }
    }
    private fun retarget(to: Float, response: Float) {
        if (to == target && !scale.isRunning && scale.value == to) return
        target = to
        scope.launch { scale.animateTo(to, iosSpring(SCROLL_AWAY_DAMPING, response, 0.0005f)) }
    }
    fun expand() {
        if (!logic.expand()) return
        minimized = false
        runExpand()
    }
    private fun runExpand() {
        handoff?.cancel(); handing = false
        scope.launch { spread.animateTo(0f, iosSpring(MORPH_DAMPING, MORPH_RESPONSE, MORPH_THRESHOLD), -MORPH_VELOCITY) }
        scope.launch { morph.animateTo(0f, iosSpring(MORPH_DAMPING, MORPH_RESPONSE, MORPH_THRESHOLD), -MORPH_VELOCITY) }
    }
}

private fun iosSpring(damping: Float, response: Float, threshold: Float = 0.01f) =
    androidx.compose.animation.core.spring(dampingRatio = damping, stiffness = (2.0 * Math.PI / response).let { it * it }.toFloat(),
        visibilityThreshold = threshold)

@Composable
internal fun rememberTabBarMinimize(offset: Float, behavior: BlazeTabBarMinimizeBehavior, tracking: Boolean): TabBarMinimize {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val m = remember { TabBarMinimize(scope) }
    val phase = LocalTabBarScrollPhase.current
    androidx.compose.runtime.SideEffect { m.update(offset, behavior, tracking, phase) }
    return m
}

internal data class TabBarScrollPhase(
    val decelerating: Boolean = false,
    val maxOffset: Float = Float.POSITIVE_INFINITY,
    val targetOffset: Float = Float.NaN,
)

internal val LocalTabBarScrollPhase = androidx.compose.runtime.compositionLocalOf { TabBarScrollPhase() }

private class SearchMorph(val from: () -> Rect, val centerX: () -> Float, val tab: DrawScope.(Offset, Boolean) -> Unit,
    val symbol: DrawScope.(Offset, Float) -> Unit)

@Composable
private fun MinimizedBar(m: TabBarMinimize, backdrop: GlassBackdrop, width: Float, dark: Boolean, home: () -> Offset,
    symbol: BlazeSymbol, symbolSelected: Boolean = true, normalInk: Color = Color.Black, platter: () -> Rect, glassScale: () -> Float, circleCenterX: () -> Float, pill: () -> Rect, pillAlpha: () -> Float,
    touch: MinimizedTouch, search: SearchMorph?, content: DrawScope.(expanding: Boolean) -> Unit) {
    val contentLayer = rememberGraphicsLayer()
    val searchOld = rememberGraphicsLayer(); val searchNew = rememberGraphicsLayer()
    val morphLayer = rememberGraphicsLayer()
    val press = remember { GlassPressProfile.forSize(MINI_SIZE.toDouble(), MINI_SIZE.toDouble()) }
    val side = MINI_SIZE.toDouble()
    val circleFlex = rememberGlassFlex(press, touch.finger?.let { press.flexTargetForFinger(side, side, true, it.down.x.toDouble(),
        it.down.y.toDouble(), it.now.x.toDouble(), it.now.y.toDouble()) } ?: GlassFlex.IDENTITY, tracking = touch.finger != null)
    val glow = rememberGlassGlow(press) { touch.finger?.let { press.glowInput(side, side, it) } }
    val p1 = rememberGraphicsLayer(); val p2 = rememberGraphicsLayer(); val p3 = rememberGraphicsLayer(); val p4 = rememberGraphicsLayer()
    val pillGlass = remember(p1, p2, p3, p4, dark) { GlassRenderer(p1, p2, p3, p4, 0, GlassOptics.regular(BLAZE_TAB_BAR_HEIGHT,
        button = true, dark = dark), profile = GlassProfile.regular(BLAZE_TAB_BAR_HEIGHT, button = true, dark = dark)) }
    val pillLayer = rememberGraphicsLayer(); val pillMask = rememberGraphicsLayer()
    val glowEffect = remember { GlassGlowEffect() }
    val a = rememberGraphicsLayer(); val l = rememberGraphicsLayer(); val h = rememberGraphicsLayer(); val f = rememberGraphicsLayer()
    val wide = remember(a, l, h, f, dark) { GlassRenderer(a, l, h, f, 0, GlassOptics.regular(BLAZE_TAB_BAR_HEIGHT, button = true,
        dark = dark), profile = GlassProfile.regular(BLAZE_TAB_BAR_HEIGHT, button = true, dark = dark)) }
    val a2 = rememberGraphicsLayer(); val l2 = rememberGraphicsLayer(); val h2 = rememberGraphicsLayer(); val f2 = rememberGraphicsLayer()
    val round = remember(a2, l2, h2, f2, dark) { GlassRenderer(a2, l2, h2, f2, 0, GlassOptics.regular(MINI_SIZE, button = true,
        dark = dark), profile = GlassProfile.regular(MINI_SIZE, button = true, dark = dark)) }
    var own by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    val ink = remember(dark) { circleInk(dark) }
    val heldFlex = remember { arrayOf(GlassFlex.IDENTITY) }
    Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).offset((-MINI_PAD).dp, (-MINI_PAD).dp)
        .requiredSize((width + 2 * MINI_PAD).dp, (BLAZE_TAB_BAR_HEIGHT + 2 * MINI_PAD).dp)
        .onGloballyPositioned { own = it }
        .drawBehind {
            val p = m.morph.value
            if (p <= 0f || (!m.minimized && p < MORPH_START)) return@drawBehind
            val source = backdrop.coordinates ?: return@drawBehind
            val self = own ?: return@drawBehind
            if (!source.isAttached || !self.isAttached || backdrop.size.width == 0) return@drawBehind
            val d = density
            val from = platter()
            val r = MINI_SIZE / 2f
            val fx = if (m.minimized) circleFlex.value.also { heldFlex[0] = it } else heldFlex[0]
            val fsx = fx.scaleX.toFloat(); val fsy = fx.scaleY.toFloat()
            val cx0 = circleCenterX(); val cy = BLAZE_TAB_BAR_HEIGHT / 2f
            val cx = cx0 + fx.driftX.toFloat(); val ccy = cy + fx.driftY.toFloat()
            fun lerp(x: Float, y: Float) = x + (y - x) * p
            val g = glassScale(); val bx = width / 2f
            val shapeX = 1f + (fsx - 1f) * p.coerceIn(0f, 1f); val shapeY = 1f + (fsy - 1f) * p.coerceIn(0f, 1f)
            val sFrom = search?.takeIf { !m.settled }?.from?.invoke(); val sc = search?.centerX?.invoke() ?: 0f
            val mainCx: Float; val searchCx: Float
            if (sFrom != null) {
                val mid = lerp((bx + sFrom.center.x) / 2f, (cx + sc) / 2f)
                val h0 = (sFrom.center.x - bx) / 2f; val half = h0 + ((sc - cx) / 2f - h0) * m.spread.value
                mainCx = mid - half; searchCx = mid + half
            } else { mainCx = lerp(bx, cx); searchCx = 0f }
            val mw = lerp(from.width, MINI_SIZE) * g * shapeX / 2f; val mh = lerp(from.height, MINI_SIZE) * g * shapeY / 2f
            val mcy = lerp(from.center.y, ccy)
            val rect = Rect(mainCx - mw, mcy - mh, mainCx + mw, mcy + mh)
            val px = Rect((rect.left + MINI_PAD) * d, (rect.top + MINI_PAD) * d, (rect.right + MINI_PAD) * d, (rect.bottom + MINI_PAD) * d)
            val sPx = sFrom?.let { f ->
                val sw = lerp(f.width, MINI_SIZE) * g / 2f; val sh = lerp(f.height, MINI_SIZE) * g / 2f; val scy = lerp(f.center.y, cy)
                Rect((searchCx - sw + MINI_PAD) * d, (scy - sh + MINI_PAD) * d, (searchCx + sw + MINI_PAD) * d, (scy + sh + MINI_PAD) * d) }
            GlassLensTrace.sink?.invoke("MORPH ${System.nanoTime()} $p ${px.left / d - MINI_PAD} ${px.top / d - MINI_PAD} ${px.width / d} ${px.height / d}" +
                (sPx?.let { " ${it.left / d - MINI_PAD} ${it.top / d - MINI_PAD} ${it.width / d} ${it.height / d}" } ?: "") +
                " | s ${g * shapeX} $g ${m.spread.value}")
            val origin = source.localPositionOf(self, Offset.Zero)
            val boxSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())
            val c0 = home()
            val c = Offset((mainCx + (c0.x - bx) * (1f - p) * g + MINI_PAD) * d, (mcy + (c0.y - cy) * (1f - p) * g + MINI_PAD) * d)
            if (p < 1f) {
                val k = rect.height / from.height
                contentLayer.record(Density(d, fontScale), layoutDirection, boxSize) {
                    translate(c.x, c.y) { scale(k, k, pivot = Offset.Zero) { translate(-c0.x * d, -c0.y * d) { content(!m.minimized) } } }
                }
                val sigma = MORPH_CONTENT_BLUR * p * d
                contentLayer.renderEffect = if (sigma < 0.1f) null else
                    androidx.compose.ui.graphics.BlurEffect(sigma / 0.57735026f, sigma / 0.57735026f, androidx.compose.ui.graphics.TileMode.Decal)
                contentLayer.alpha = (1f - p).coerceIn(0f, 1f)
                GlassLensTrace.sink?.invoke("MCF ${System.nanoTime()} bar $p ${contentLayer.alpha} ${MORPH_CONTENT_BLUR * p} ${k / (g * shapeY)}")
            }
            val sel: Rect? = if (m.minimized) {
                if (m.settled) null else {
                    val sr = MINI_SIZE / 2f * g; val scx = bx + (cx - bx) * g; val scy = SELECTION_PIVOT_Y + (ccy - SELECTION_PIVOT_Y) * g
                    Rect(scx - sr, scy - sr, scx + sr, scy + sr)
                }
            } else pill()
            if (sel != null) {
                pillLayer.record(Density(d, fontScale), layoutDirection, boxSize) {
                    translate(-origin.x, -origin.y) {
                        pillGlass.draw(this, backdrop.layer, px.translate(origin), px.height / 2f / shapeY, px.height / 2f / shapeY,
                            viewport = Size(backdrop.size.width.toFloat(), backdrop.size.height.toFloat()), shapeScaleX = shapeX, shapeScaleY = shapeY)
                    }
                }
                pillLayer.renderEffect = selectionEffect(dark, d)
                val o = Rect((sel.left + MINI_PAD) * d, (sel.top + MINI_PAD) * d, (sel.right + MINI_PAD) * d, (sel.bottom + MINI_PAD) * d)
                pillMask.record(Density(d, fontScale), layoutDirection, boxSize) {
                    clipPath(Path().apply { addRoundRect(RoundRect(o, CornerRadius(o.height / 2f))) }) { drawLayer(pillLayer) }
                }
                pillMask.alpha = pillAlpha().coerceIn(0f, 1f)
                GlassLensTrace.sink?.invoke("MSEL ${System.nanoTime()} ${sel.left} ${sel.top} ${sel.width} ${sel.height}")
            }
            morphLayer.record(Density(d, fontScale), layoutDirection, boxSize) {
            translate(-origin.x, -origin.y) {
                (if (p < 0.5f) wide else round).draw(this, backdrop.layer, px.translate(origin), px.height / 2f / shapeY, px.height / 2f / shapeY,
                    viewport = Size(backdrop.size.width.toFloat(), backdrop.size.height.toFloat()), shapeScaleX = shapeX, shapeScaleY = shapeY,
                    union = sPx?.let { GlassShapeUnion(it.translate(origin), it.height / 2f, it.height / 2f, smoothnessDp = 0f, scaleX = 1f, scaleY = 1f) })
            }
            if (p < 1f || sel != null) {
                val clip = Path().apply { addRoundRect(RoundRect(px, CornerRadius(px.height / 2f))) }
                clipPath(clip) { if (sel != null) drawLayer(pillMask); if (p < 1f) drawLayer(contentLayer) }
            }
            if (sPx != null) {
                val q = p.coerceIn(0f, 1f); val sc = sPx.center
                fun blur(sigmaPt: Float) = if (sigmaPt * d < 0.1f) null else
                    androidx.compose.ui.graphics.BlurEffect(sigmaPt * d / 0.57735026f, sigmaPt * d / 0.57735026f, androidx.compose.ui.graphics.TileMode.Decal)
                if (q < 1f) {
                    searchOld.record(Density(d, fontScale), layoutDirection, boxSize) {
                        scale(1f - SEARCH_OLD_SHRINK * q, pivot = sc) { search.tab(this, sc, m.minimized) } }
                    searchOld.renderEffect = blur(MORPH_CONTENT_BLUR * q); searchOld.alpha = 1f - q
                    GlassLensTrace.sink?.invoke("MCF ${System.nanoTime()} search $q ${searchOld.alpha} ${MORPH_CONTENT_BLUR * q} ${1f - SEARCH_OLD_SHRINK * q}")
                }
                if (q > 0f && m.minimized) {
                    searchNew.record(Density(d, fontScale), layoutDirection, boxSize) { scale(1f + SEARCH_NEW_GROW * (1f - q), pivot = sc) { search.symbol(this, sc, 1f) } }
                    searchNew.renderEffect = blur(MORPH_CONTENT_BLUR * (1f - q)); searchNew.alpha = q
                }
                clipPath(Path().apply { addRoundRect(RoundRect(sPx, CornerRadius(sPx.height / 2f))) }) {
                    if (q < 1f) drawLayer(searchOld); if (q > 0f && m.minimized) drawLayer(searchNew)
                    if (!m.minimized) {
                        val f = search.from()
                        val tx = f.center.x; val cxs = search.centerX()
                        val at = Offset((tx + (cxs - tx) * q + MINI_PAD) * d, (SYMBOL_CENTER_Y + (cy - SYMBOL_CENTER_Y) * q + MINI_PAD) * d)
                        search.symbol(this, at, matchedAlpha(q)); search.symbol(this, at, matchedAlpha(1f - q))
                        GlassLensTrace.sink?.invoke("MSYM ${System.nanoTime()} search ${at.x / d - MINI_PAD} ${at.y / d - MINI_PAD} ${matchedAlpha(q)} ${matchedAlpha(1f - q)}")
                    }
                }
            }
            val qs = p.coerceIn(0f, 1f)
            scale(g * shapeX, g * shapeY, pivot = c) {
                if (symbolSelected) {
                    drawVibrantSymbol(symbol, c, ink, matchedAlpha(qs))
                    drawVibrantSymbol(symbol, c, ink, matchedAlpha(1f - qs))
                } else {
                    drawSymbolInTab(symbol, c, normalInk.copy(alpha = normalInk.alpha * matchedAlpha(qs)))
                    drawSymbolInTab(symbol, c, normalInk.copy(alpha = normalInk.alpha * matchedAlpha(1f - qs)))
                }
            }
            GlassLensTrace.sink?.invoke("MSYM ${System.nanoTime()} bar ${c.x / d - MINI_PAD} ${c.y / d - MINI_PAD} ${matchedAlpha(qs)} ${matchedAlpha(1f - qs)}")
            }
            val gl = glow.value
            val w = p.coerceIn(0f, 1f)
            val shift = Offset(rect.left - (cx - r * fsx), rect.center.y - ccy)
            val circle = Rect((cx - r * fsx + shift.x + MINI_PAD) * d, (ccy - r * fsy + shift.y + MINI_PAD) * d,
                (cx + r * fsx + shift.x + MINI_PAD) * d, (ccy + r * fsy + shift.y + MINI_PAD) * d)
            morphLayer.renderEffect = if (!gl.visible) null else glowEffect.effect(gl, press, side, circle, r * d,
                circle.left to circle.top, (d * fsx) to (d * fsy), fsx to fsy, littleGain = GlassGlowSpec.littleGain(dark),
                strength = if (m.minimized) 1f else w, softnessPx = 0.5f + (if (m.minimized) 0f else MORPH_CONTENT_BLUR * (1f - w) * d))
            drawLayer(morphLayer)
        })
}

@androidx.compose.runtime.Stable
private class MinimizedTouch {
    var finger by mutableStateOf<GlassFinger?>(null)
    var dragging by mutableStateOf(false)
}

@Composable
private fun MinimizedCircleTouch(
    m: TabBarMinimize,
    touch: MinimizedTouch,
    circleCenterX: () -> Float,
    tab: BlazeTab,
    onTap: () -> Unit,
    onDrag: (Offset?) -> Unit,
) {
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnDrag by rememberUpdatedState(onDrag)
    if (m.minimized || touch.dragging || touch.finger != null) Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)
        .offset((circleCenterX() - MINI_SIZE / 2f).dp, (BLAZE_TAB_BAR_HEIGHT / 2f - MINI_SIZE / 2f).dp)
        .requiredSize(MINI_SIZE.dp).semantics {
            contentDescription = tab.title
            tab.badge?.let { stateDescription = it }
            onClick { currentOnTap(); true }
        }.pointerInput(Unit) {
                awaitEachGesture {
                    val first = awaitFirstDown()
                    if (!m.minimized) return@awaitEachGesture
                    first.consume()
                    val down = first.position / density
                    val left = circleCenterX() - MINI_SIZE / 2f; val top = BLAZE_TAB_BAR_HEIGHT / 2f - MINI_SIZE / 2f
                    touch.finger = GlassFinger(down, down)
                    try {
                        while (true) {
                            val ch = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
                            ch.consume()
                            val now = ch.position / density
                            if (!ch.pressed) { currentOnTap(); break }
                            if (!touch.dragging && (now - down).getDistance() > MINI_DRAG_SLOP) { touch.dragging = true; m.expand() }
                            if (touch.dragging) { touch.finger = null; currentOnDrag(Offset(left + now.x, top + now.y)) }
                            else touch.finger = GlassFinger(down, now)
                        }
                    } finally {
                        touch.finger = null
                        if (touch.dragging) { touch.dragging = false; currentOnDrag(null) }
                    }
                }
            })
}

internal fun minimizedTabCircles(selected: Int, searchIndex: Int, lastNonSearch: Int, count: Int): Pair<Int, Int?> {
    if (searchIndex < 0 || count <= 1) return selected to null
    return if (selected == searchIndex) {
        val fallback = if (lastNonSearch in 0 until count && lastNonSearch != searchIndex) lastNonSearch
        else (0 until count).first { it != searchIndex }
        fallback to searchIndex
    } else {
        selected to searchIndex
    }
}

private class CircleInk(val mul: Color, val add: Color)

private fun circleInk(dark: Boolean): CircleInk {
    val m = if (dark) SELECTED_INK_DARK else SELECTED_INK_LIGHT
    val a = FloatArray(3); val b = FloatArray(3)
    for (row in 0 until 3) {
        val slope = m[row * 5] + m[row * 5 + 1] + m[row * 5 + 2]; val offset = m[row * 5 + 4]
        if (slope + offset <= 0f) continue
        check(slope >= 0f && offset >= 0f) { "vibrant matrix not expressible as multiply + add" }
        a[row] = slope.coerceAtMost(1f); b[row] = offset.coerceAtMost(1f)
    }
    return CircleInk(Color(a[0], a[1], a[2]), Color(b[0], b[1], b[2]))
}

private fun DrawScope.drawVibrantSymbol(symbol: BlazeSymbol, c: Offset, ink: CircleInk, alpha: Float = 1f) {
    if (alpha <= 0f) return
    val r = SYMBOL_BOX * density
    val bounds = Rect(c.x - r, c.y - r, c.x + r, c.y + r)
    for ((color, mode) in listOf(ink.mul to BlendMode.Multiply, ink.add to BlendMode.Plus)) {
        drawIntoCanvas { it.saveLayer(bounds, androidx.compose.ui.graphics.Paint().apply { blendMode = mode; this.alpha = alpha.coerceAtMost(1f) }) }
        drawSymbolInTab(symbol, c, color)
        drawIntoCanvas { it.restore() }
    }
}

private const val SYMBOL_BOX = 16f

private fun inkOverGlass(m: FloatArray, dark: Boolean): Color = inkOverGrey(m, (if (dark) 134f else 180f) / 255f)

private fun inkOverGrey(m: FloatArray, u: Float): Color {
    fun ch(row: Int) = (m[row * 5] * u + m[row * 5 + 1] * u + m[row * 5 + 2] * u + m[row * 5 + 4]).coerceIn(0f, 1f)
    return Color(ch(0), ch(1), ch(2))
}

private const val SCROLL_AWAY_DISTANCE = 64f
private const val SCROLL_AWAY_THRESHOLD = 0f
private const val PROGRESS_MIN = 0.01f
private const val SCROLL_AWAY_MULTIPLIER = 0.05f
private const val SCROLL_AWAY_DAMPING = 0.8f
private const val TRACKING_RESPONSE = 0.1f
private const val PROGRESS_RESPONSE = 0.5f
private const val HINT_RESET_RESPONSE = 0.3f
private const val MORPH_DAMPING = 0.8f
private const val MORPH_RESPONSE = 0.3f
private const val MORPH_VELOCITY = 7.05f
private const val SPREAD_DAMPING = 0.9f
private const val MORPH_HANDOFF = 0.8f
private const val SELECTION_PIVOT_Y = 45f
private const val SEARCH_OLD_SHRINK = 1f - 48f / 54f
private const val SEARCH_NEW_GROW = 54f / 48f - 1f
private const val MORPH_THRESHOLD = 0.0005f
private const val MORPH_START = 0.001f
private const val MORPH_CONTENT_BLUR = 4f
private const val MATCHED_FADE = 0.65f
private fun matchedAlpha(way: Float) = (way / MATCHED_FADE).coerceIn(0f, 1f)
private const val MINI_DRAG_SLOP = 2f
private const val LENS_IN_FROM = 0.25f
private const val LENS_IN_TO = 0.08f
private const val MINI_SIZE = 48f
private const val MINI_LEFT = 28f
private const val ACCESSORY_MARGIN = 21f
private const val ACCESSORY_HEIGHT = 48f
private const val ACCESSORY_GAP = 8f
private const val ACCESSORY_INLINE_GAP = 14f
private const val MINI_PAD = 120f

private data class TabTouch(val down: Offset, val now: Offset, val fromCircle: Boolean = false)

private fun nearestTab(layout: TabLayout, x: Float, n: Int) = (0 until n).minBy { kotlin.math.abs(layout.centerX(it) - x) }

private fun flexRect(r: Rect, f: GlassFlex, width: Float): Rect {
    val cx = width / 2f; val cy = BLAZE_TAB_BAR_HEIGHT / 2f
    val sx = f.scaleX.toFloat(); val sy = f.scaleY.toFloat()
    val dx = f.driftX.toFloat(); val dy = f.driftY.toFloat()
    return Rect(cx + (r.left - cx) * sx + dx, cy + (r.top - cy) * sy + dy, cx + (r.right - cx) * sx + dx, cy + (r.bottom - cy) * sy + dy)
}

private fun platterGlassMargin(width: Float) = maxOf(width, BLAZE_TAB_BAR_HEIGHT) * GLOW_MARGIN

@Composable
private fun PlatterCopy(glass: GraphicsLayer, width: Float) {
    val m = platterGlassMargin(width)
    Box(Modifier.size(width.dp, BLAZE_TAB_BAR_HEIGHT.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.requiredSize((width + 2 * m).dp, (BLAZE_TAB_BAR_HEIGHT + 2 * m).dp).drawBehind { drawLayer(glass) })
    }
}

@Composable
private fun RestingSelection(glass: GraphicsLayer, width: Float, dark: Boolean, lens: () -> Rect, alpha: () -> Float) {
    Box(Modifier.fillMaxSize().graphicsLayer { clip = true; shape = RoundRectShape(lens); this.alpha = alpha() }) {
        Box(Modifier.fillMaxSize().graphicsLayer { renderEffect = selectionEffect(dark, density) }) { PlatterCopy(glass, width) }
    }
}

@Composable
private fun TabBarCopies(glass: GraphicsLayer, width: Float, dark: Boolean, flex: () -> GlassFlex, lens: () -> Rect,
    restAlpha: () -> Float, selectionBelow: () -> Boolean, dimProgress: () -> Float, key: Any,
    normal: DrawScope.() -> Unit, selected: DrawScope.() -> Unit) {
    val dens = androidx.compose.ui.platform.LocalDensity.current
    fun inkMask(ink: DrawScope.() -> Unit): androidx.compose.ui.graphics.ImageBitmap {
        val w = (width * dens.density).toInt(); val h = (BLAZE_TAB_BAR_HEIGHT * dens.density).toInt()
        return androidx.compose.ui.graphics.ImageBitmap(w, h).also { bitmap ->
            androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(dens, LayoutDirection.Ltr,
                androidx.compose.ui.graphics.Canvas(bitmap), Size(w.toFloat(), h.toFloat())) { ink() }
        }
    }
    val normalMask = remember(key, dens.density, width) { inkMask(normal) }
    val selectedMask = remember(key, dens.density, width) { inkMask(selected) }
    val lensMask = remember { android.graphics.RuntimeShader(LENS_MASK_AGSL) }
    val normalMaskShader = remember { android.graphics.RuntimeShader(INK_MASK_AGSL) }
    val selectedMaskShader = remember { android.graphics.RuntimeShader(INK_MASK_AGSL) }
    Box(Modifier.fillMaxSize().graphicsLayer {
        val d = density
        val l = lens().px(d)
        fun lensCoverage(a: Float, clip: Boolean): RenderEffect {
            if (clip) lensMask.setFloatUniform("box", Math.round(l.left).toFloat(), Math.round(l.top).toFloat(),
                Math.round(l.right).toFloat(), Math.round(l.bottom).toFloat())
            else lensMask.setFloatUniform("box", l.left, l.top, l.right, l.bottom)
            lensMask.setFloatUniform("radius", l.height / 2f)
            lensMask.setFloatUniform("alpha", a)
            return RenderEffect.createShaderEffect(lensMask)
        }
        val rest = restAlpha()
        val r = SELECTION_BLUR * d / 0.57735026f
        val selection = RenderEffect.createBlendModeEffect(
            RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(androidMatrix(if (dark) SELECTION_DARK else SELECTION_LIGHT)),
                RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP)),
            lensCoverage(rest, clip = true), android.graphics.BlendMode.DST_IN)
        val under = RenderEffect.createBlendModeEffect(RenderEffect.createOffsetEffect(0f, 0f), selection, android.graphics.BlendMode.SRC_OVER)
        val f = flex()
        fun ink(m: FloatArray, mask: androidx.compose.ui.graphics.ImageBitmap, shader: android.graphics.RuntimeShader, inside: Boolean,
            a: Float): RenderEffect {
            shader.setInputShader("ink", inkMaskShader(mask, f, width, d))
            if (inside) shader.setFloatUniform("box", Math.round(l.left).toFloat(), Math.round(l.top).toFloat(),
                Math.round(l.right).toFloat(), Math.round(l.bottom).toFloat())
            else shader.setFloatUniform("box", l.left, l.top, l.right, l.bottom)
            shader.setFloatUniform("radius", l.height / 2f)
            shader.setFloatUniform("alpha", a)
            shader.setFloatUniform("inside", if (inside) 1f else 0f)
            return RenderEffect.createBlendModeEffect(RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(androidMatrix(m)), under),
                RenderEffect.createShaderEffect(shader), android.graphics.BlendMode.DST_IN)
        }
        val dim = dimProgress()
        val normalInk = ink(
            lerpColorMatrix(if (dark) NORMAL_INK_DARK else NORMAL_INK_LIGHT, if (dark) NORMAL_INK_DIMMED_DARK else NORMAL_INK_DIMMED_LIGHT, dim),
            normalMask, normalMaskShader, inside = false, 1f,
        )
        val selectedInk = ink(
            lerpColorMatrix(if (dark) SELECTED_INK_DARK else SELECTED_INK_LIGHT, if (dark) SELECTED_INK_DIMMED_DARK else SELECTED_INK_DIMMED_LIGHT, dim),
            selectedMask, selectedMaskShader, inside = true, rest,
        )
        val inks = RenderEffect.createBlendModeEffect(normalInk, selectedInk, android.graphics.BlendMode.SRC_OVER)
        renderEffect = (if (selectionBelow()) RenderEffect.createBlendModeEffect(selection, inks, android.graphics.BlendMode.SRC_OVER)
            else inks).asComposeRenderEffect()
    }) { PlatterCopy(glass, width) }
}

private const val LENS_MASK_AGSL = """
uniform float4 box;
uniform float radius;
uniform float alpha;
half4 main(float2 p) {
    float2 c = (box.xy + box.zw) * 0.5;
    float2 h = (box.zw - box.xy) * 0.5;
    float r = min(radius, min(h.x, h.y));
    float2 q = abs(p - c) - h + r;
    float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
    return half4(clamp(0.5 - d, 0.0, 1.0) * alpha);
}
"""

private const val INK_MASK_AGSL = """
uniform shader ink;
uniform float4 box;
uniform float radius;
uniform float alpha;
uniform float inside;
half4 main(float2 p) {
    float2 c = (box.xy + box.zw) * 0.5;
    float2 h = (box.zw - box.xy) * 0.5;
    float r = min(radius, min(h.x, h.y));
    float2 q = abs(p - c) - h + r;
    float cov = clamp(0.5 - (length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r), 0.0, 1.0);
    return half4(float(ink.eval(p).a) * (inside > 0.5 ? cov * alpha : 1.0 - cov));
}
"""

private class SharedTouchElement(val onTouch: (Pair<Float, Float>?) -> Unit) :
    androidx.compose.ui.node.ModifierNodeElement<SharedTouchNode>() {
    override fun create() = SharedTouchNode(onTouch)
    override fun update(node: SharedTouchNode) { node.onTouch = onTouch }
    override fun equals(other: Any?) = other is SharedTouchElement && other.onTouch === onTouch
    override fun hashCode() = onTouch.hashCode()
}

private class SharedTouchNode(var onTouch: (Pair<Float, Float>?) -> Unit) : Modifier.Node(),
    androidx.compose.ui.node.PointerInputModifierNode {
    private var id: androidx.compose.ui.input.pointer.PointerId? = null
    override fun onPointerEvent(pointerEvent: androidx.compose.ui.input.pointer.PointerEvent,
        pass: androidx.compose.ui.input.pointer.PointerEventPass, bounds: androidx.compose.ui.unit.IntSize) {
        if (pass != androidx.compose.ui.input.pointer.PointerEventPass.Initial) return
        val c = pointerEvent.changes.firstOrNull { id == null || it.id == id } ?: return
        if (id == null) { if (!c.pressed) return; id = c.id }
        if (c.pressed) onTouch(c.position.x to c.position.y) else { id = null; onTouch(null) }
    }
    override fun onCancelPointerInput() { if (id != null) { id = null; onTouch(null) } }
    override fun sharePointerInputWithSiblings() = true
}

private const val LENS_GROWTH = 16f
private const val LENS_DAMPING = 0.85f
private const val LENS_RESPONSE = 0.4f
private const val LENS_DRAG_RESPONSE = 0.2f
private const val LENS_PAD = 48f

internal fun tabBarWidth(n: Int): Float = 2f * TAB_INSET + TAB_BUTTON_WIDTH + TAB_BUTTON_STEP * (n - 1)

/** Platter height. */
const val BLAZE_TAB_BAR_HEIGHT = 62f

/** Gap between the platter's bottom and the screen's bottom edge. */
const val BLAZE_TAB_BAR_BOTTOM_GAP = 21f

private const val TAB_INSET = 4f
private const val TAB_BUTTON_WIDTH = 94f
private const val TAB_BUTTON_HEIGHT = 54f
private const val TAB_BUTTON_STEP = 86f
private const val SYMBOL_CENTER_Y = 24f
private const val TITLE_LINE_TOP = 39f
private const val TITLE_LINE_HEIGHT = 12f
private const val TITLE_SIZE = 10f
private const val TITLE_WEIGHT = 500
private const val TITLE_WEIGHT_SELECTED = 600

internal class TabLayout(val width: Float, val n: Int, fixedOverlap: Float? = null) {
    private val overlap = fixedOverlap ?: (width * TAB_OVERLAP_PER_WIDTH)
    val button = (width - 2f * TAB_INSET + overlap * (n - 1)) / n
    val step = button - overlap
    val titleWidth = (if (n == 1) button else step - 2f).coerceAtLeast(1f)
    fun centerX(i: Int) = TAB_INSET + step * i + button / 2f
}

internal data class LiftedTabPlacement(
    val center: Offset,
    val symbolScale: Float,
    val titleCenterY: Float,
    val titleScale: Float,
) {
    fun titleLeftPt(titleWidthPt: Float): Float = center.x - titleWidthPt * titleScale / 2f
    fun titleRightPt(titleWidthPt: Float): Float = center.x + titleWidthPt * titleScale / 2f
}

internal fun liftedTabPlacement(
    layout: TabLayout,
    index: Int,
    flex: GlassFlex,
    lensWidthPt: Float,
    lensHeightPt: Float,
    titleWidthPt: Float,
): LiftedTabPlacement {
    val restCenter = layout.centerX(index)
    val center = flexRect(
        Rect(restCenter, BLAZE_TAB_BAR_HEIGHT / 2f, restCenter, BLAZE_TAB_BAR_HEIGHT / 2f),
        flex,
        layout.width,
    ).center
    val symbolScale = minOf(lensWidthPt / layout.button, lensHeightPt / TAB_BUTTON_HEIGHT)
    val titleScale = if (layout.n <= 1 || titleWidthPt <= 0f) {
        symbolScale
    } else {
        val maxTitleWidth = layout.titleWidth * flex.scaleX.toFloat().coerceAtLeast(0f)
        minOf(symbolScale, maxTitleWidth / titleWidthPt)
    }
    val titleCenterY = center.y + (TITLE_LINE_TOP + TITLE_LINE_HEIGHT / 2f - BLAZE_TAB_BAR_HEIGHT / 2f) * symbolScale
    return LiftedTabPlacement(center, symbolScale, titleCenterY, titleScale)
}

private const val TAB_OVERLAP_PER_WIDTH = 8f / 274f
private const val TAB_BUTTON_OVERLAP = 8f

internal fun tabButtonWidth(interTitleWidth: Float): Float = maxOf(TAB_BUTTON_WIDTH, interTitleWidth * 1.043f + 37.67f)

private fun Rect.px(d: Float) = Rect(left * d, top * d, right * d, bottom * d)

private class RoundRectShape(private val rectPt: () -> Rect) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = rectPt().px(density.density)
        return Outline.Rounded(RoundRect(r, CornerRadius(r.height / 2f)))
    }
}

internal val SELECTION_LIGHT = floatArrayOf(
    1.1851f, -0.0502f, -0.005f, 0f, -0.2f,
    -0.0149f, 1.1499f, -0.0051f, 0f, -0.2f,
    -0.0149f, -0.05f, 1.1949f, 0f, -0.2f,
    0f, 0f, 0f, 1f, 0f)
internal val SELECTION_DARK = floatArrayOf(
    1.1298f, -0.2361f, -0.0237f, 0f, -0.07f,
    -0.0701f, 0.964f, -0.0238f, 0f, -0.07f,
    -0.0702f, -0.236f, 1.1762f, 0f, -0.07f,
    0f, 0f, 0f, 1f, 0f)

internal val NORMAL_INK_LIGHT = floatArrayOf(
    0.3125f, 0f, 0f, 0f, -0.25f, 0f, 0.3125f, 0f, 0f, -0.25f, 0f, 0f, 0.3125f, 0f, -0.25f, 0f, 0f, 0f, 1f, 0f)
internal val NORMAL_INK_DARK = floatArrayOf(
    0.3125f, 0f, 0f, 0f, 0.9375f, 0f, 0.3125f, 0f, 0f, 0.9375f, 0f, 0f, 0.3125f, 0f, 0.9375f, 0f, 0f, 0f, 1f, 0f)
internal val SELECTED_INK_LIGHT = floatArrayOf(
    0.1232f, 0.0575f, 0f, 0f, -0.1807f,
    0.1889f, 0.0881f, 0f, 0f, 0.2563f,
    0.2464f, 0.1150f, 0f, 0f, 0.6387f,
    0f, 0f, 0f, 1f, 0f)
internal val SELECTED_INK_DARK = floatArrayOf(
    0f, 0.2148f, 0.3778f, 0f, 0f,
    0f, 0.2148f, 0.3778f, 0f, 0.5686f,
    0f, 0.2148f, 0.3778f, 0f, 1f,
    0f, 0f, 0f, 1f, 0f)

internal val NORMAL_INK_DIMMED_LIGHT = NORMAL_INK_LIGHT.copyOf().also { it[18] = 0.8f }
internal val NORMAL_INK_DIMMED_DARK = NORMAL_INK_DARK.copyOf().also { it[18] = 0.8f }
internal val SELECTED_INK_DIMMED_LIGHT = floatArrayOf(
    0.3087f, 0f, 0f, 0f, 0.3679f,
    0f, 0.3087f, 0f, 0f, 0.3679f,
    0f, 0f, 0.3087f, 0f, 0.3679f,
    0f, 0f, 0f, 0.8f, 0f)
internal val SELECTED_INK_DIMMED_DARK = floatArrayOf(
    0.3087f, 0f, 0f, 0f, 0.3986f,
    0f, 0.3087f, 0f, 0f, 0.3986f,
    0f, 0f, 0.3087f, 0f, 0.3986f,
    0f, 0f, 0f, 0.8f, 0f)

internal fun lerpColorMatrix(a: FloatArray, b: FloatArray, t: Float): FloatArray {
    if (t <= 0f) return a
    if (t >= 1f) return b
    return FloatArray(20) { i -> a[i] + (b[i] - a[i]) * t }
}

private fun androidMatrix(m: FloatArray) = m.copyOf().also { for (row in 0 until 4) it[row * 5 + 4] *= 255f }

private fun inkMaskShader(mask: androidx.compose.ui.graphics.ImageBitmap, f: GlassFlex, width: Float, density: Float): Shader {
    val shader = android.graphics.BitmapShader(mask.asAndroidBitmap(), Shader.TileMode.DECAL, Shader.TileMode.DECAL)
    shader.setLocalMatrix(android.graphics.Matrix().apply {
        postScale(f.scaleX.toFloat(), f.scaleY.toFloat(), width * density / 2f, BLAZE_TAB_BAR_HEIGHT * density / 2f)
        postTranslate(f.driftX.toFloat() * density, f.driftY.toFloat() * density)
    })
    return shader
}

private const val SELECTION_BLUR = 2f

private fun selectionEffect(dark: Boolean, density: Float): androidx.compose.ui.graphics.RenderEffect {
    val color = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(androidMatrix(if (dark) SELECTION_DARK else SELECTION_LIGHT)))
    val r = SELECTION_BLUR * density / 0.57735026f
    val blur = RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP)
    return RenderEffect.createChainEffect(color, blur).asComposeRenderEffect()
}

private fun tabTitleStyle(weight: Int, bold: Boolean): TextStyle {
    val w = if (bold) (weight + 200).coerceAtMost(1000) else weight
    return TextStyle(color = Color.Black, fontSize = TITLE_SIZE.sp, fontFamily = interFamily(w, TITLE_SIZE), fontWeight = FontWeight(w))
}

private fun androidx.compose.ui.text.TextMeasurer.measureTabTitle(
    title: String, style: TextStyle, density: Density, maxWidthPx: Float,
): androidx.compose.ui.text.TextLayoutResult {
    val maxWidth = maxWidthPx.toInt().coerceAtLeast(1)
    val requested = measure(title, style, density = density, maxLines = 1, softWrap = false)
    if (requested.size.width <= maxWidth) return requested

    var low = minOf(1f, density.fontScale)
    var high = density.fontScale
    val minimum = Density(density.density, low)
    var best = measure(title, style, density = minimum, maxLines = 1, softWrap = false)
    if (best.size.width > maxWidth) {
        return measure(title, style, density = minimum, maxLines = 1, softWrap = false,
            overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = maxWidth))
    }
    repeat(6) {
        val middle = (low + high) / 2f
        val candidate = measure(title, style, density = Density(density.density, middle),
            maxLines = 1, softWrap = false)
        if (candidate.size.width <= maxWidth) {
            best = candidate
            low = middle
        } else {
            high = middle
        }
    }
    return best
}

private fun DrawScope.drawTab(layout: TabLayout, tab: BlazeTab, i: Int, title: androidx.compose.ui.text.TextLayoutResult,
    color: Color = Color.Black, symbol: Boolean = true) {
    val d = density
    val cx = layout.centerX(i)
    if (symbol) drawSymbolInTab(tab.symbol, Offset(cx * d, SYMBOL_CENTER_Y * d), color)
    val top = (TITLE_LINE_TOP + TITLE_LINE_HEIGHT / 2f) * d - title.size.height / 2f
    drawText(title, color = color, topLeft = Offset(cx * d - title.size.width / 2f, top))
}

private fun DrawScope.drawLiftedTab(
    tab: BlazeTab,
    title: androidx.compose.ui.text.TextLayoutResult,
    placement: LiftedTabPlacement,
    color: Color = Color.White,
) {
    val d = density
    val symbolCenter = Offset(
        placement.center.x * d,
        (placement.center.y + (SYMBOL_CENTER_Y - BLAZE_TAB_BAR_HEIGHT / 2f) * placement.symbolScale) * d,
    )
    scale(placement.symbolScale, placement.symbolScale, pivot = symbolCenter) {
        drawSymbolInTab(tab.symbol, symbolCenter, color)
    }
    val titleCenter = Offset(placement.center.x * d, placement.titleCenterY * d)
    scale(placement.titleScale, placement.titleScale, pivot = titleCenter) {
        drawText(
            title,
            color = color,
            topLeft = Offset(titleCenter.x - title.size.width / 2f, titleCenter.y - title.size.height / 2f),
        )
    }
}

private const val BADGE_CENTER_DX = 11f
private const val BADGE_CENTER_DY = -11f

internal fun DrawScope.drawTabSymbol(symbol: GlassTabSymbol, c: Offset, color: Color) {
    val d = density
    fun p(x: Float, y: Float) = Offset(c.x + x * d, c.y + y * d)
    when (symbol) {
        GlassTabSymbol.LIST_BULLET -> for (row in -1..1) {
            val y = row * 7f
            drawCircle(color, 3.67f / 2f * d, p(-10.17f, y))
            drawLine(color, p(-6f + 1.25f, y), p(12f - 1.25f, y), 2.5f * d, StrokeCap.Round)
        }
        GlassTabSymbol.SQUARE_FILL -> {
            val s = 21.33f
            drawRoundRect(color, p(-s / 2f, -s / 2f), Size(s * d, s * d), CornerRadius(4f * d))
        }
        GlassTabSymbol.INFO_CIRCLE_FILL -> {
            val path = Path().apply {
                fillType = PathFillType.EvenOdd
                addOval(Rect(c, 23.67f / 2f * d))
                addOval(Rect(p(0f, -5.33f), 3.67f / 2f * d))
                addRect(Rect(p(-3.5f, -2.17f), p(1.5f, -0.17f)))
                addRect(Rect(p(-1.5f, -0.17f), p(1.5f, 4.5f)))
                addRect(Rect(p(-3.5f, 4.5f), p(4.17f, 6.5f)))
            }
            drawPath(path, color)
        }
        GlassTabSymbol.CIRCLE_GRID_3X3_FILL -> for (row in -1..1) for (col in -1..1) {
            drawCircle(color, 6.67f / 2f * d, p(col * 8.33f, row * 8.33f))
        }
        GlassTabSymbol.LIST_NUMBER -> for (row in -1..1) {
            val y = row * 7f
            val t = 1.67f
            drawLine(color, p(-4.8f + t / 2f, y), p(11.53f - t / 2f, y), t * d, StrokeCap.Round)
            val digit = Path()
            val (l, r, top, bot) = listOf(-11.3f, -7.7f, y - 2.4f, y + 2.4f)
            when (row) {
                -1 -> { digit.moveTo(p(-10.7f, top + 0.9f).x, p(0f, top + 0.9f).y); digit.lineTo(p(-9.3f, top).x, p(0f, top).y)
                    digit.lineTo(p(-9.3f, bot).x, p(0f, bot).y) }
                0 -> { digit.moveTo(p(l, top + 1.2f).x, p(0f, top + 1.2f).y)
                    digit.cubicTo(p(l, top - 0.4f).x, p(0f, top - 0.4f).y, p(r, top - 0.4f).x, p(0f, top - 0.4f).y, p(r, top + 1.2f).x, p(0f, top + 1.2f).y)
                    digit.lineTo(p(l, bot).x, p(0f, bot).y); digit.lineTo(p(r, bot).x, p(0f, bot).y) }
                else -> { digit.moveTo(p(l, top + 0.4f).x, p(0f, top + 0.4f).y)
                    digit.cubicTo(p(r + 0.4f, top - 0.6f).x, p(0f, top - 0.6f).y, p(r + 0.4f, y).x, p(0f, y).y, p(-9.6f, y).x, p(0f, y).y)
                    digit.cubicTo(p(r + 0.6f, y).x, p(0f, y).y, p(r + 0.4f, bot + 0.8f).x, p(0f, bot + 0.8f).y, p(l, bot - 0.4f).x, p(0f, bot - 0.4f).y) }
            }
            drawPath(digit, color, style = Stroke(1.3f * d, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
        GlassTabSymbol.SLIDER_HORIZONTAL_3 -> for (row in -1..1) {
            val y = row * 7f
            val kx = if (row == 0) -4.3f else 4f
            val t = 1.67f
            val kw = 6.33f; val kh = 5.33f; val ks = 1.33f
            val gap = kw / 2f + 0.67f
            drawLine(color, p(-11.5f + t / 2f, y), p(kx - gap, y), t * d, StrokeCap.Round)
            drawLine(color, p(kx + gap, y), p(11.5f - t / 2f, y), t * d, StrokeCap.Round)
            drawRoundRect(color, p(kx - kw / 2f + ks / 2f, y - kh / 2f + ks / 2f), Size((kw - ks) * d, (kh - ks) * d),
                CornerRadius((kh - ks) / 2f * d), style = Stroke(ks * d))
        }
        GlassTabSymbol.MAGNIFYINGGLASS -> {
            val ring = p(-2f, -2f)
            val r = (18.67f - 2.67f) / 2f
            drawCircle(color, r * d, ring, style = Stroke(2.67f * d))
            val k = 0.70710677f
            drawLine(color, Offset(ring.x + (r + 1.34f) * k * d, ring.y + (r + 1.34f) * k * d), p(11.33f - 1.5f, 11.33f - 1.5f),
                3f * d, StrokeCap.Round)
        }
    }
}
