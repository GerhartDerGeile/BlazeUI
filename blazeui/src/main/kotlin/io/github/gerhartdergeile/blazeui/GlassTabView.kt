package io.github.gerhartdergeile.blazeui

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.drawText
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val LocalTabBarBottomClearance = compositionLocalOf { 0f }

internal val LocalInGlassTabView = compositionLocalOf { false }

internal val LocalBottomBarRecording = compositionLocalOf<GlassBackdrop?> { null }

/** SwiftUI `TabBarMinimizeBehavior`: whether the tab bar shrinks into a circle while the content scrolls. */
enum class BlazeTabBarMinimizeBehavior {
    /** SwiftUI `.automatic`: the bar stays.) */
    Automatic,
    /** SwiftUI `.onScrollDown`: the bar minimizes when scrolling down (offset increases) and expands when scrolling back up. */
    OnScrollDown,
    /** SwiftUI `.onScrollUp`: the bar minimizes when scrolling up (offset decreases) and expands when scrolling back down. */
    OnScrollUp,
    /** SwiftUI `.never`. */
    Never,
}

/** SwiftUI `TabViewBottomAccessoryPlacement`: where a [BlazeTabView]'s `bottomAccessory` is placed. */
enum class BlazeTabViewBottomAccessoryPlacement {
    /** SwiftUI `.expanded`: full-width accessory bar above the floating tab bar. */
    Expanded,
    /** SwiftUI `.inline`: compact accessory bar placed inline beside the minimized circular tab pill. */
    Inline,
}

/**
 * SwiftUI `EnvironmentValues.tabViewBottomAccessoryPlacement`: provides [BlazeTabViewBottomAccessoryPlacement.Expanded]
 * when the accessory sits above the full tab bar, [BlazeTabViewBottomAccessoryPlacement.Inline] when the tab bar is
 * minimized, and `null` outside any bottom accessory.
 */
val LocalBlazeTabViewBottomAccessoryPlacement: ProvidableCompositionLocal<BlazeTabViewBottomAccessoryPlacement?> =
    compositionLocalOf { null }

internal fun tabViewBottomAccessoryPlacement(minimized: Boolean): BlazeTabViewBottomAccessoryPlacement =
    if (minimized) BlazeTabViewBottomAccessoryPlacement.Inline else BlazeTabViewBottomAccessoryPlacement.Expanded

/**
 * SwiftUI `TabSearchActivation`: controls whether selecting a [BlazeTabRole.Search] tab activates search automatically.
 */
enum class BlazeTabSearchActivation {
    /** SwiftUI `.automatic`: selecting the search tab shows its page without auto-activating search. */
    Automatic,
    /** SwiftUI `.searchTabSelection`: selecting the search tab automatically requests activating/focusing search. */
    SearchTabSelection,
}

/**
 * Current [BlazeTabSearchActivation] mode provided by an enclosing [BlazeTabView] (SwiftUI
 * `.tabViewSearchActivation(_)`).
 */
val LocalBlazeTabSearchActivation: ProvidableCompositionLocal<BlazeTabSearchActivation> =
    compositionLocalOf { BlazeTabSearchActivation.Automatic }

/**
 * Monotonically incrementing request counter provided by an enclosing [BlazeTabView].
 * Ticks whenever a [BlazeTabRole.Search] tab is selected while [LocalBlazeTabSearchActivation] is
 * [BlazeTabSearchActivation.SearchTabSelection], so an embedded [BlazeNavigationStack] / [BlazeSearchField]
 * can automatically focus search.
 */
val LocalBlazeTabSearchActivationRequest: ProvidableCompositionLocal<Int> =
    compositionLocalOf { 0 }

internal val LocalTabReselectRequest: ProvidableCompositionLocal<Int> = compositionLocalOf { 0 }

internal class TabSearchActivationTracker(initialIndex: Int) {
    var requestCount by mutableIntStateOf(0)
        private set
    private var lastSelectedIndex: Int = initialIndex
    private var pendingTapIndex: Int? = null

    fun onUserSelectTab(index: Int, role: BlazeTabRole, activation: BlazeTabSearchActivation) {
        if (activation == BlazeTabSearchActivation.SearchTabSelection && role == BlazeTabRole.Search) {
            requestCount++
            if (index != lastSelectedIndex) {
                pendingTapIndex = index
            }
        }
    }

    fun onSelectionObserved(index: Int, role: BlazeTabRole, activation: BlazeTabSearchActivation) {
        if (index != lastSelectedIndex) {
            val wasPending = pendingTapIndex == index
            pendingTapIndex = null
            lastSelectedIndex = index
            if (!wasPending && activation == BlazeTabSearchActivation.SearchTabSelection && role == BlazeTabRole.Search) {
                requestCount++
            }
        } else if (pendingTapIndex == index) {
            pendingTapIndex = null
        }
    }
}

/** SwiftUI `TabViewStyle`: standard floating tab bar or sidebar-adaptable layout (`.tabViewStyle(.sidebarAdaptable)`). */
enum class BlazeTabViewStyle {
    /** Standard floating glass tab bar at the bottom. */
    Automatic,
    /**
     * SwiftUI `.sidebarAdaptable`: floating tab bar on portrait phones, compact 44 pt inline horizontal glass tab bar
     * in phone landscape, and a glass sidebar ([BlazeNavigationSplitView]) on tablet-sized windows (`>= 600 x 600 dp`).
     */
    SidebarAdaptable;

    companion object {
        /** SwiftUI `.tabViewStyle(.page(indexDisplayMode))`: an opt-in, swipeable tab view without a tab bar. */
        fun page(indexDisplayMode: BlazePageIndexDisplayMode = BlazePageIndexDisplayMode.Automatic): BlazePageTabViewStyle =
            BlazePageTabViewStyle(indexDisplayMode)
    }
}

internal enum class AdaptiveTabLayout { PortraitBar, LandscapeInlineBar, Sidebar }

internal fun adaptiveTabLayout(style: BlazeTabViewStyle, widthDp: Float, heightDp: Float): AdaptiveTabLayout = when {
    style != BlazeTabViewStyle.SidebarAdaptable ->
        if (widthDp > heightDp && heightDp < 480f) AdaptiveTabLayout.LandscapeInlineBar else AdaptiveTabLayout.PortraitBar
    widthDp >= 600f && heightDp >= 600f -> AdaptiveTabLayout.Sidebar
    widthDp > heightDp -> AdaptiveTabLayout.LandscapeInlineBar
    else -> AdaptiveTabLayout.PortraitBar
}

/**
 * SwiftUI `TabSectionExpansion`: the state a [BlazeTabViewScope.TabSection] starts in in the sidebar column. It is a
 * start value only, no binding: after the first tap on the section header the user's own state wins.
 */
enum class BlazeTabSectionExpansion {
    /** SwiftUI `.automatic`: starts expanded, like a section without the modifier. */
    Automatic,
    /** SwiftUI `.expanded`: starts expanded. */
    Expanded,
    /** SwiftUI `.collapsed`: starts collapsed in the opened column. */
    Collapsed,
}

internal fun sectionStartsExpanded(expansion: BlazeTabSectionExpansion): Boolean =
    expansion != BlazeTabSectionExpansion.Collapsed

/** SwiftUI `TabRole`: optional role of a tab in [BlazeTabView]. */
enum class BlazeTabRole {
    /** Regular tab. */
    Default,
    /** SwiftUI `.search`: uses the magnifying glass symbol and default title `"Search"`. */
    Search,
}

internal class TabSectionInfo(
    val id: Int,
    val title: String?,
    val header: (@Composable () -> Unit)?,
) {
    var expansion: BlazeTabSectionExpansion = BlazeTabSectionExpansion.Automatic
}

internal val LocalSelectionlessTabs = compositionLocalOf { false }

/** The tabs of a [BlazeTabView], declared in its content with [Tab]. */
class BlazeTabViewScope<T> internal constructor(internal val selectionlessTabs: Boolean = false) {
    internal class Entry<T>(
        val title: String,
        val symbol: BlazeSymbol,
        val value: T,
        val modifier: Modifier,
        val role: BlazeTabRole = BlazeTabRole.Default,
        val content: @Composable () -> Unit,
        val section: TabSectionInfo? = null,
    ) {
        var badge: String? = null
    }

    internal val entries = mutableListOf<Entry<T>>()
    internal val sections = mutableListOf<TabSectionInfo>()
    private var currentSection: TabSectionInfo? = null

    private fun addSection(title: String?, header: (@Composable () -> Unit)?,
        expansion: BlazeTabSectionExpansion, content: BlazeTabViewScope<T>.() -> Unit): BlazeTabSectionHandle {
        val info = TabSectionInfo(sections.size, title, header)
        info.expansion = expansion
        sections += info
        val previous = currentSection
        currentSection = info
        try {
            content()
        } finally {
            currentSection = previous
        }
        return BlazeTabSectionHandle(info)
    }

    /**
     * SwiftUI `TabSection(_ title:, content)`: groups the tabs declared inside under [title]. The sidebar column shows
     * the title as a collapsible header. The flat bar keeps individual tabs, the minimized top bar shows one segment
     * per section. [expansion] is the start state.
     */
    @Suppress("FunctionName")
    fun TabSection(title: String, expansion: BlazeTabSectionExpansion = BlazeTabSectionExpansion.Automatic,
        content: BlazeTabViewScope<T>.() -> Unit): BlazeTabSectionHandle = addSection(title, null, expansion, content)

    /**
     * SwiftUI `TabSection(content)`: a section without a header. Its tabs keep their place in the flat bar; in the
     * sidebar column they group without a header row to fold.
     */
    @Suppress("FunctionName")
    fun TabSection(expansion: BlazeTabSectionExpansion = BlazeTabSectionExpansion.Automatic,
        content: BlazeTabViewScope<T>.() -> Unit): BlazeTabSectionHandle = addSection(null, null, expansion, content)

    /** SwiftUI `TabSection(content:, header)`: a section with a custom header view in the sidebar column. */
    @Suppress("FunctionName")
    fun TabSection(expansion: BlazeTabSectionExpansion = BlazeTabSectionExpansion.Automatic,
        header: @Composable () -> Unit,
        content: BlazeTabViewScope<T>.() -> Unit): BlazeTabSectionHandle = addSection(null, header, expansion, content)

    /**
     * SwiftUI `Tab(title, systemImage:, value) { content }`: one tab with its page. [value] is what the
     * [BlazeTabView]'s selection holds while this tab is chosen. [modifier] applies to the tab's button in the bar.
     */
    @Suppress("FunctionName")
    fun Tab(title: String, symbol: BlazeSymbol, value: T, modifier: Modifier = Modifier, content: @Composable () -> Unit): BlazeTabHandle {
        val entry = Entry(title, symbol, value, modifier, BlazeTabRole.Default, content, currentSection)
        entries += entry
        return BlazeTabHandle(entry)
    }

    private fun unvaluedValue(): T {
        require(selectionlessTabs) {
            "Tab without a value belongs to BlazeTabView without a selection (BlazeTabView { Tab(...) })"
        }
        @Suppress("UNCHECKED_CAST")
        return entries.size as T
    }

    /**
     * SwiftUI `Tab(title, systemImage) { content }` in a [BlazeTabView] without a selection: the view keeps the chosen
     * tab itself and the tabs count from 0. A member (not an extension), so no import is needed to declare it.
     */
    @Suppress("FunctionName")
    fun Tab(title: String, symbol: BlazeSymbol, modifier: Modifier = Modifier, content: @Composable () -> Unit): BlazeTabHandle =
        Tab(title, symbol, unvaluedValue(), modifier, content)

    /** SwiftUI `Tab(role: .search) { content }` in a [BlazeTabView] without a selection. */
    @Suppress("FunctionName")
    fun Tab(role: BlazeTabRole, modifier: Modifier = Modifier, content: @Composable () -> Unit): BlazeTabHandle =
        Tab(unvaluedValue(), role, modifier = modifier, content = content)

    /**
     * SwiftUI `Tab(value:, role: .search) { content }`: tab with a semantic [role]. For [BlazeTabRole.Search], defaults
     * to `"Search"` and [BlazeSymbol.MagnifyingGlass].
     */
    @Suppress("FunctionName")
    fun Tab(
        value: T,
        role: BlazeTabRole,
        title: String = if (role == BlazeTabRole.Search) "Search" else "",
        symbol: BlazeSymbol = if (role == BlazeTabRole.Search) BlazeSymbol.MagnifyingGlass else BlazeSymbol.ListBullet,
        modifier: Modifier = Modifier,
        content: @Composable () -> Unit,
    ): BlazeTabHandle {
        val entry = Entry(title, symbol, value, modifier, role, content, currentSection)
        entries += entry
        return BlazeTabHandle(entry)
    }
}

/**
 * The result of a [BlazeTabViewScope.Tab] declaration, for SwiftUI's modifiers on a tab: `.badge(3)` writes the count
 * the tab bar draws as the red capsule at the tab's symbol. A count of 0 (or empty text) shows nothing.
 *
 * ```
 * Tab("Messages", BlazeSymbol.ListBullet, Section.List) { … }.badge(3)
 * ```
 */
class BlazeTabHandle internal constructor(private val entry: BlazeTabViewScope.Entry<*>) {
    /** SwiftUI `.badge(_ count)` on a tab. */
    fun badge(value: Int): BlazeTabHandle {
        entry.badge = if (value > 0) java.text.NumberFormat.getIntegerInstance().format(value) else null
        return this
    }

    /** SwiftUI `.badge(_ label)` on a tab, with text. */
    fun badge(text: String): BlazeTabHandle {
        entry.badge = text.ifEmpty { null }
        return this
    }
}

/**
 * The result of a [BlazeTabViewScope.TabSection] declaration, for SwiftUI's modifier on the section:
 * `.defaultSectionExpansion(.collapsed)` sets the start state the sidebar column opens in; tapping the header
 * afterwards overrides it. No binding exists in SwiftUI.
 *
 * ```
 * TabSection("More") {
 *     Tab("Info", BlazeSymbol.InfoCircle, Section.Info) { … }
 * }.defaultSectionExpansion(BlazeTabSectionExpansion.Collapsed)
 * ```
 */
class BlazeTabSectionHandle internal constructor(private val section: TabSectionInfo) {
    /** SwiftUI `.defaultSectionExpansion(_)` on a tab section. */
    fun defaultSectionExpansion(expansion: BlazeTabSectionExpansion): BlazeTabSectionHandle {
        section.expansion = expansion
        return this
    }
}

internal sealed interface TabSidebarGroup<T> {
    class Free<T>(val entryIndex: Int) : TabSidebarGroup<T>
    class Section<T>(val info: TabSectionInfo, val entryIndices: List<Int>) : TabSidebarGroup<T> {
        fun highlightsHeader(open: Boolean, selected: Int): Boolean = !open && selected in entryIndices
    }
}

internal fun <T> tabSidebarGroups(entries: List<BlazeTabViewScope.Entry<T>>): List<TabSidebarGroup<T>> {
    val groups = mutableListOf<TabSidebarGroup<T>>()
    entries.forEachIndexed { index, entry -> if (entry.section == null) groups += TabSidebarGroup.Free(index) }
    val bySection = linkedMapOf<TabSectionInfo, MutableList<Int>>()
    entries.forEachIndexed { index, entry -> entry.section?.let { bySection.getOrPut(it) { mutableListOf() } += index } }
    bySection.forEach { (info, indices) -> groups += TabSidebarGroup.Section(info, indices) }
    return groups
}

internal class TabMinimizedSegment(val label: String, val targetIndex: Int, val section: TabSectionInfo?)

internal fun <T> tabMinimizedSegments(entries: List<BlazeTabViewScope.Entry<T>>): List<TabMinimizedSegment> {
    val segments = mutableListOf<TabMinimizedSegment>()
    val seen = mutableSetOf<TabSectionInfo>()
    entries.forEachIndexed { index, entry ->
        val section = entry.section
        if (section == null) {
            segments += TabMinimizedSegment(entry.title, index, null)
        } else if (seen.add(section)) {
            segments += TabMinimizedSegment(section.title ?: entry.title, index, section)
        }
    }
    return segments
}

/**
 * SwiftUI `TabView(selection)` with glass: the chosen tab's page fills the view, and the floating glass tab bar
 * ([BlazeTabBar]) sits at the bottom over it.
 *
 * As in SwiftUI the view finds out by itself when a page scrolls: scrollable content in a page (`verticalScroll`,
 * `LazyColumn`) reports its scrolling, and with [tabBarMinimizeBehavior] `OnScrollDown` the bar shrinks and minimizes with
 * it. Pages keep their state (scroll position, `rememberSaveable`) while another tab is shown. A [BlazeScrollView] in a
 * page tells its exact position, so scrolling done in code (`scrollTo`, `animateScrollTo`) moves the bar too; other
 * scrollable content reports only scrolling by touch (Compose passes no other scrolling to the view).
 *
 * ```
 * var tab by remember { mutableStateOf(Section.List) }
 * BlazeTabView(tab, { tab = it }, tabBarMinimizeBehavior = BlazeTabBarMinimizeBehavior.OnScrollDown) {
 *     Tab("List", BlazeSymbol.ListBullet, Section.List) { Liste() }
 *     Tab("Info", BlazeSymbol.InfoCircleFill, Section.Info) { Info() }
 * }
 * ```
 *
 * Glass and appearance come from the enclosing [BlazeUI] host.
 *
 * @param bottomAccessory SwiftUI `tabViewBottomAccessory`: a glass bar 48 pt high above the tab bar.
 *
 * @param bottomAccessoryEnabled SwiftUI `tabViewBottomAccessory(isEnabled)`: when `false`, hides [bottomAccessory]
 * cleanly without requiring a nullable lambda.
 *
 * @param searchActivation SwiftUI `tabViewSearchActivation(_)`: controls whether selecting a [BlazeTabRole.Search] tab
 * triggers [LocalBlazeTabSearchActivationRequest].
 */
@Composable
fun <T> BlazeTabView(
    selection: T,
    onSelectionChange: (T) -> Unit,
    modifier: Modifier = Modifier,
    tabBarMinimizeBehavior: BlazeTabBarMinimizeBehavior = BlazeTabBarMinimizeBehavior.Automatic,
    bottomAccessory: (@Composable () -> Unit)? = null,
    style: BlazeTabViewStyle = BlazeTabViewStyle.Automatic,
    bottomAccessoryEnabled: Boolean = true,
    searchActivation: BlazeTabSearchActivation = BlazeTabSearchActivation.Automatic,
    content: BlazeTabViewScope<T>.() -> Unit,
) {
    val entries = BlazeTabViewScope<T>(LocalSelectionlessTabs.current).apply(content).entries
    require(entries.isNotEmpty()) { "BlazeTabView needs at least one Tab" }
    val index = entries.indexOfFirst { it.value == selection }.coerceAtLeast(0)
    val density = LocalDensity.current.density
    val pages = rememberSaveableStateHolder()
    val searchTracker = remember { TabSearchActivationTracker(index) }
    LaunchedEffect(index, searchActivation) {
        searchTracker.onSelectionObserved(index, entries[index].role, searchActivation)
    }
    var reselectCount by remember { mutableIntStateOf(0) }
    val selectIndex = { targetIndex: Int ->
        if (targetIndex == index) reselectCount++
        searchTracker.onUserSelectTab(targetIndex, entries[targetIndex].role, searchActivation)
        onSelectionChange(entries[targetIndex].value)
    }
    val activeBottomAccessory = if (bottomAccessoryEnabled) bottomAccessory else null
    val offsets = remember { mutableStateMapOf<Int, Float>() }
    val attached = remember(index) { AttachedScrollSources() }
    var tracking by remember { mutableStateOf(false) }
    var flinging by remember { mutableStateOf(false) }
    val connection = remember(index, density) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y != 0f && attached.current == null) offsets[index] = (offsets[index] ?: 0f) - consumed.y / density
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                flinging = true
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                flinging = false
                return Velocity.Zero
            }
        }
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val layoutMode = adaptiveTabLayout(style, maxWidth.value, maxHeight.value)
        if (layoutMode == AdaptiveTabLayout.Sidebar) {
            TabSidebarHost(entries, index, selectIndex) {
                pages.SaveableStateProvider(index) {
                    CompositionLocalProvider(
                        LocalInGlassTabView provides true,
                        LocalSelectionlessTabs provides false,
                        LocalBlazeTabSearchActivation provides searchActivation,
                        LocalBlazeTabSearchActivationRequest provides searchTracker.requestCount,
                        LocalTabReselectRequest provides reselectCount,
                    ) { entries[index].content() }
                }
            }
            return@BoxWithConstraints
        }
        val bottom = (if (layoutMode == AdaptiveTabLayout.LandscapeInlineBar) COMPACT_TAB_BAR_BOTTOM_GAP else BLAZE_TAB_BAR_BOTTOM_GAP).dp +
            WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding()
        val barHeight = if (layoutMode == AdaptiveTabLayout.LandscapeInlineBar) COMPACT_TAB_BAR_HEIGHT else BLAZE_TAB_BAR_HEIGHT
        val tabClearance = bottom.value + barHeight + TAB_BAR_CONTENT_GAP + if (activeBottomAccessory != null) 56f else 0f
        val host = requireGlassBackdrop(LocalGlassBackdrop.current)
        val bottomRecording = if (layoutMode == AdaptiveTabLayout.PortraitBar && host.behind != null &&
            activeBottomAccessory == null) {
            val layer = androidx.compose.ui.graphics.rememberGraphicsLayer()
            remember(host, layer) { GlassBackdrop(layer, host) }
        } else null
        val probe = remember(index) { GlassScrollProbe() }
        Box(Modifier.fillMaxSize().nestedScroll(connection).glassScrollProbe(probe) { attached.current == null }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }
                        if (down && !tracking) flinging = false
                        tracking = down
                    }
                }
            }) {
            val observer = remember(attached) { reportingTo(attached, parent = null) }
            pages.SaveableStateProvider(index) {
                CompositionLocalProvider(
                    LocalInGlassTabView provides true,
                    LocalSelectionlessTabs provides false,
                    LocalBottomBarRecording provides bottomRecording,
                    LocalGlassScrollObserver provides observer,
                    LocalTabBarBottomClearance provides tabClearance,
                    LocalBlazeTabSearchActivation provides searchActivation,
                    LocalBlazeTabSearchActivationRequest provides searchTracker.requestCount,
                    LocalTabReselectRequest provides reselectCount,
                ) { entries[index].content() }
            }
        }
        val scrolledBar: @Composable () -> Unit = {
            val attachedState = attached.current
            val pull = attachedState?.overscrollYPt ?: 0f
            val decelerating = !tracking && (flinging || attachedState?.isScrollInProgress == true || pull != 0f)
            val remaining = attachedState?.decelerationRemainingPt
            val scrollPhase = TabBarScrollPhase(decelerating = decelerating,
                maxOffset = attachedState?.let { it.maxOffsetPx / density } ?: Float.POSITIVE_INFINITY,
                targetOffset = if (decelerating && remaining != null) attachedState.offsetPx / density + remaining else Float.NaN)
            val scrollOffset = attachedState?.let { it.offsetPx / density - pull }
                ?: probe.offsetPx?.let { it / density } ?: offsets[index] ?: 0f
            if (layoutMode == AdaptiveTabLayout.LandscapeInlineBar) {
                CompositionLocalProvider(LocalTabBarScrollPhase provides scrollPhase) { CompactInlineTabBar(
                    entries = entries,
                    selected = index,
                    onSelect = selectIndex,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottom),
                    scrollOffset = scrollOffset,
                    scrollTracking = tracking,
                    minimizeBehavior = tabBarMinimizeBehavior,
                ) }
            } else {
                CompositionLocalProvider(LocalTabBarScrollPhase provides scrollPhase) { BlazeTabBar(
                    backdrop = bottomRecording?.takeIf { host.bottomBars.singleOrNull() === it } ?: host,
                    tabs = entries.map { BlazeTab(it.title, it.symbol, it.role, it.badge) },
                    selected = index,
                    onSelect = selectIndex,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottom),
                    tabModifier = { entries[it].modifier },
                    scrollOffset = scrollOffset,
                    minimizeOnScroll = tabBarMinimizeBehavior == BlazeTabBarMinimizeBehavior.OnScrollDown ||
                        tabBarMinimizeBehavior == BlazeTabBarMinimizeBehavior.OnScrollUp,
                    scrollTracking = tracking,
                    accessory = activeBottomAccessory,
                    minimizeBehavior = tabBarMinimizeBehavior,
                ) }
            }
        }
        scrolledBar()
    }
}

private const val TAB_SIDEBAR_WIDTH = 280f
private const val TAB_SIDEBAR_ROW_HEIGHT = 44f
private const val TAB_SIDEBAR_CAPSULE_INSET = 16f
private const val TAB_SIDEBAR_SYMBOL_CENTER = 45.8f
private const val TAB_SIDEBAR_LABEL_START = 71.5f
private const val TAB_SIDEBAR_TRAILING_EDGE = 247f
private const val TAB_SECTION_HEADER_HEIGHT = 54f
private const val TAB_SECTION_HEADER_TEXT_START = 32.5f
private const val TAB_SECTION_HEADER_TEXT_TOP = 25f
private const val TAB_MINIMIZED_BAR_HEIGHT = 44f
private const val TAB_MINIMIZED_TOGGLE_WIDTH = 60f
private const val TAB_MINIMIZED_SEGMENT_PADDING = 22f
private fun tabSidebarAccent(dark: Boolean) = if (dark) Color(18, 163, 255) else Color(0, 128, 244)
private fun tabSectionGray(dark: Boolean) = if (dark) Color(101, 106, 109) else Color(122, 125, 129)

@Composable
private fun <T> TabSidebarHost(
    entries: List<BlazeTabViewScope.Entry<T>>,
    selected: Int,
    onSelect: (Int) -> Unit,
    detail: @Composable () -> Unit,
) {
    val backdrop = requireGlassBackdrop(LocalGlassBackdrop.current)
    val density = LocalDensity.current
    val dark = isBlazeDark()
    val bold = blazeBoldText()
    val statusTop = WindowInsets.statusBars.getTop(density) / density.density
    var columnOpen by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(columnOpen) {
        progress.animateTo(if (columnOpen) 1f else 0f, spring(1f, 341.024f))
    }
    val p = progress.value
    val groups = tabSidebarGroups(entries)
    val segments = tabMinimizedSegments(entries)
    val stateHolder = rememberSaveableStateHolder()
    Box(Modifier.fillMaxSize()) {
        detail()
        if (p > 0.001f) {
            Box(Modifier.fillMaxSize()
                .drawBehind { drawRect(Color.Black.copy(alpha = sidebarDimmingAlpha(dark) * p)) }
                .pointerInput(Unit) { detectTapGestures { columnOpen = false } })
        }
        if (p < 0.999f) {
            val showLabel = stringResource(R.string.blazeui_show_sidebar)
            val ink = if (dark) Color.White else Color.Black
            Row(Modifier.align(Alignment.TopCenter).offset(y = (statusTop + 8f).dp)
                .graphicsLayer { alpha = 1f - p }
                .height(TAB_MINIMIZED_BAR_HEIGHT.dp)
                .glassEffect(Glass.regular, RoundedCornerShape((TAB_MINIMIZED_BAR_HEIGHT / 2f).dp))
                .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(TAB_MINIMIZED_TOGGLE_WIDTH.dp).height(TAB_MINIMIZED_BAR_HEIGHT.dp)
                    .clickable { columnOpen = true }
                    .semantics { contentDescription = showLabel },
                    contentAlignment = Alignment.Center) {
                    CompositionLocalProvider(LocalBlazeContentColor provides ink) {
                        BlazeSymbolView(BlazeSymbol.SidebarLeft)
                    }
                }
                segments.forEach { segment ->
                    val isSelected = segment.section?.let { entries[selected].section === it } ?: (segment.targetIndex == selected)
                    Box(Modifier.height(36.dp)
                        .drawBehind {
                            if (isSelected) drawVibrantRoundRect(Rect(Offset.Zero, size), size.height / 2f,
                                if (dark) 0.14f else 0.10f, dark)
                        }
                        .clickable { onSelect(segment.targetIndex) }
                        .semantics { this.selected = isSelected; role = Role.Tab },
                        contentAlignment = Alignment.Center) {
                        BasicText(segment.label,
                            Modifier.padding(horizontal = TAB_MINIMIZED_SEGMENT_PADDING.dp).wrapContentHeight(unbounded = true),
                            style = BlazeTextStyle.Footnote.textStyle(if (isSelected) tabSidebarAccent(dark) else ink, bold)
                                .copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1)
                    }
                }
            }
        }
        if (p > 0.001f) {
            Box(Modifier.width(TAB_SIDEBAR_WIDTH.dp).fillMaxHeight()
                .graphicsLayer {
                    translationX = -(1f - p) * TAB_SIDEBAR_WIDTH * density.density
                    alpha = if (p > 0f) 1f else 0f
                }
                .excludedFromBackdrop(backdrop)) {
                TabSidebarGlass(Modifier.fillMaxSize(), backdrop, dark)
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(top = (statusTop + 72f).dp)) {
                    groups.forEach { group ->
                        when (group) {
                            is TabSidebarGroup.Free -> TabSidebarRow(entries[group.entryIndex],
                                selected = group.entryIndex == selected, dark = dark, bold = bold) {
                                onSelect(group.entryIndex); columnOpen = false
                            }
                            is TabSidebarGroup.Section -> stateHolder.SaveableStateProvider(group.info.id) {
                                var open by rememberSaveable { mutableStateOf(sectionStartsExpanded(group.info.expansion)) }
                                val hasHeader = group.info.title != null || group.info.header != null
                                Column(Modifier.animateContentSize(spring(1f, 631.655f))) {
                                    if (hasHeader) {
                                        val hiddenSelection = if (group.highlightsHeader(open, selected)) entries[selected].title else null
                                        TabSectionHeaderRow(group.info, open, hiddenSelection, dark, bold) { open = !open }
                                    }
                                    if (open || !hasHeader) {
                                        group.entryIndices.forEach { entryIndex ->
                                            TabSidebarRow(entries[entryIndex], selected = entryIndex == selected,
                                                dark = dark, bold = bold) { onSelect(entryIndex); columnOpen = false }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(24.dp))
                }
                val hideLabel = stringResource(R.string.blazeui_hide_sidebar)
                val ink = if (dark) Color.White else Color.Black
                Box(Modifier.align(Alignment.TopEnd).offset(x = (-20).dp, y = (statusTop + 8f).dp)
                    .size(TAB_MINIMIZED_BAR_HEIGHT.dp)
                    .glassEffect(Glass.regular, CircleShape)
                    .clickable { columnOpen = false }
                    .semantics { contentDescription = hideLabel },
                    contentAlignment = Alignment.Center) {
                    CompositionLocalProvider(LocalBlazeContentColor provides ink) {
                        BlazeSymbolView(BlazeSymbol.SidebarLeft)
                    }
                }
            }
        }
    }
}

@Composable
private fun TabSidebarRow(entry: BlazeTabViewScope.Entry<*>, selected: Boolean, dark: Boolean, bold: Boolean,
    onClick: () -> Unit) {
    val ink = if (dark) Color.White else Color.Black
    val foreground = if (selected) Color.White else ink
    val symbolColor = if (selected) Color.White else tabSidebarAccent(dark)
    Box(entry.modifier.fillMaxWidth().height(TAB_SIDEBAR_ROW_HEIGHT.dp)
        .padding(horizontal = TAB_SIDEBAR_CAPSULE_INSET.dp)
        .semantics { this.selected = selected }
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onClick() }
        .drawBehind {
            if (selected) drawRoundRect(tabSidebarAccent(dark), cornerRadius = CornerRadius(size.height / 2f))
        }) {
        Box(Modifier.align(Alignment.CenterStart)
            .offset(x = (TAB_SIDEBAR_SYMBOL_CENTER - TAB_SIDEBAR_CAPSULE_INSET - 11f).dp).size(22.dp),
            contentAlignment = Alignment.Center) {
            CompositionLocalProvider(LocalBlazeContentColor provides symbolColor) {
                BlazeSymbolView(entry.symbol, style = BlazeTextStyle.Body)
            }
        }
        BasicText(entry.title, Modifier.align(Alignment.CenterStart)
            .offset(x = (TAB_SIDEBAR_LABEL_START - TAB_SIDEBAR_CAPSULE_INSET).dp).wrapContentHeight(unbounded = true),
            style = BlazeTextStyle.Body.textStyle(foreground, bold), maxLines = 1)
        entry.badge?.let { badge ->
            BasicText(badge, Modifier.align(Alignment.CenterEnd)
                .padding(end = (TAB_SIDEBAR_WIDTH - TAB_SIDEBAR_TRAILING_EDGE - TAB_SIDEBAR_CAPSULE_INSET).dp)
                .wrapContentHeight(unbounded = true),
                style = BlazeTextStyle.Body.textStyle(if (selected) Color.White else tabSectionGray(dark), bold), maxLines = 1)
        }
    }
}

@Composable
private fun TabSectionHeaderRow(info: TabSectionInfo, open: Boolean, hiddenSelection: String?,
    dark: Boolean, bold: Boolean, onClick: () -> Unit) {
    val highlighted = hiddenSelection != null
    val state = when {
        open -> stringResource(R.string.blazeui_expanded)
        hiddenSelection != null -> stringResource(R.string.blazeui_collapsed_selection, hiddenSelection)
        else -> stringResource(R.string.blazeui_collapsed)
    }
    val gray = if (highlighted && !dark) Color(95, 114, 132) else tabSectionGray(dark)
    val rotation by animateFloatAsState(if (open) 0f else -90f, spring(1f, 631.655f))
    Box(Modifier.fillMaxWidth().height(TAB_SECTION_HEADER_HEIGHT.dp)
        .semantics { stateDescription = state }
        .clickable(role = Role.Button, onClick = onClick)
        .drawBehind {
            if (highlighted) {
                val inset = TAB_SIDEBAR_CAPSULE_INSET.dp.toPx()
                val height = TAB_SIDEBAR_ROW_HEIGHT.dp.toPx()
                drawRoundRect(tabSidebarAccent(dark).copy(alpha = 0.12f),
                    topLeft = Offset(inset, size.height - height),
                    size = Size(size.width - 2 * inset, height), cornerRadius = CornerRadius(height / 2))
            }
        }) {
        if (info.title != null) {
            BasicText(info.title, Modifier.align(Alignment.TopStart)
                .offset(x = TAB_SECTION_HEADER_TEXT_START.dp, y = TAB_SECTION_HEADER_TEXT_TOP.dp)
                .wrapContentHeight(unbounded = true),
                style = BlazeTextStyle.Subheadline.textStyle(gray, bold).copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1)
        } else {
            info.header?.let { header ->
                Box(Modifier.align(Alignment.CenterStart).padding(start = TAB_SECTION_HEADER_TEXT_START.dp)) { header() }
            }
        }
        Box(Modifier.align(Alignment.CenterEnd)
            .padding(end = (TAB_SIDEBAR_WIDTH - TAB_SIDEBAR_TRAILING_EDGE).dp)
            .size(12.dp, 8.dp)
            .graphicsLayer { rotationZ = rotation },
            contentAlignment = Alignment.Center) {
            CompositionLocalProvider(LocalBlazeContentColor provides gray) {
                BlazeSymbolView(BlazeSymbol.ChevronDown, style = BlazeTextStyle.Body)
            }
        }
    }
}

@Composable
private fun TabSidebarGlass(modifier: Modifier, backdrop: GlassBackdrop, dark: Boolean) {
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var heightDp by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current.density
    val short = if (heightDp > 0f) minOf(TAB_SIDEBAR_WIDTH, heightDp) else TAB_SIDEBAR_WIDTH
    val profile = remember(short, dark) { sidebarGlass(short, dark) }
    val optics = remember(dark) { GlassOptics.sheet(1f, dark) }
    val renderer = rememberGlassRenderer(profile, optics, 0, null)
    Box(modifier.onGloballyPositioned { own = it; heightDp = it.size.height / density }
        .drawBehind {
            drawPresentedGlass(backdrop, own, renderer, Rect(Offset.Zero, size), 0f)
            drawRect(if (dark) Color(0, 145, 255) else Color(0, 136, 255), alpha = 0.03f)
        })
}

private const val COMPACT_TAB_BAR_HEIGHT = 44f

internal const val TAB_BAR_CONTENT_GAP = 8f
private const val COMPACT_TAB_BAR_BOTTOM_GAP = 20f
private const val COMPACT_TAB_INSET = 4f
private const val COMPACT_TAB_LEADING = 6f
private const val COMPACT_TAB_SYMBOL_GAP = 8f
private const val COMPACT_TAB_TRAILING = 10f
private const val COMPACT_TAB_SYMBOL_WIDTH = 21f
private const val COMPACT_TAB_TITLE_SIZE = 12f

private const val COMPACT_MINI_SIZE = 44f
private const val COMPACT_MORPH_RESPONSE = 0.2f

@Composable
private fun <T> CompactInlineTabBar(
    entries: List<BlazeTabViewScope.Entry<T>>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    scrollOffset: Float = 0f,
    scrollTracking: Boolean = false,
    minimizeBehavior: BlazeTabBarMinimizeBehavior = BlazeTabBarMinimizeBehavior.Automatic,
) {
    val backdrop = requireGlassBackdrop(LocalGlassBackdrop.current)
    val dark = isBlazeDark()
    val bold = blazeBoldText()
    val density = LocalDensity.current.density
    val lefts = remember(entries.size) { androidx.compose.runtime.mutableStateListOf(*Array(entries.size) { 0f }) }
    val widths = remember(entries.size) { androidx.compose.runtime.mutableStateListOf(*Array(entries.size) { 0f }) }
    val profile = remember(dark) { GlassProfile.regular(COMPACT_TAB_BAR_HEIGHT, button = true, dark = dark) }
    val optics = remember(dark) { GlassOptics.regular(COMPACT_TAB_BAR_HEIGHT, button = true, dark = dark) }
    val renderer = rememberGlassRenderer(profile, optics, 0, null)
    val searchRenderer = rememberGlassRenderer(profile, optics, 0, null)
    val m = rememberTabBarMinimize(scrollOffset, minimizeBehavior, scrollTracking)
    val search = entries.indexOfLast { it.role == BlazeTabRole.Search }.takeIf { it == entries.size - 1 && entries.size > 1 } ?: -1
    var lastNonSearch by remember(entries.size, search) {
        mutableIntStateOf(if (selected != search) selected else entries.indices.firstOrNull { it != search } ?: 0)
    }
    LaunchedEffect(selected, search) { if (selected != search) lastNonSearch = selected }
    val onSearchTab = search >= 0 && selected == search
    val leftTabIndex = if (onSearchTab) lastNonSearch else selected
    val currentSelect by androidx.compose.runtime.rememberUpdatedState(onSelect)
    val morph = remember { Animatable(0f) }
    LaunchedEffect(m.minimized) {
        morph.animateTo(if (m.minimized) 1f else 0f,
            spring(1f, (2.0 * Math.PI / COMPACT_MORPH_RESPONSE).let { (it * it).toFloat() }, 0.0005f))
    }
    val selX = remember { Animatable(selected.toFloat()) }
    val snapSelection = remember { booleanArrayOf(false) }
    LaunchedEffect(selected) {
        if (snapSelection[0]) { snapSelection[0] = false; selX.snapTo(selected.toFloat()); return@LaunchedEffect }
        selX.animateTo(selected.toFloat(), spring(0.85f, (2.0 * Math.PI / 0.4).let { (it * it).toFloat() }))
    }
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var rowWidth by remember { mutableFloatStateOf(0f) }
    var barLeft by remember { mutableFloatStateOf(0f) }
    var barWidth by remember { mutableFloatStateOf(0f) }
    val accent = if (dark) Color(10, 132, 255) else Color(0, 122, 255)
    val ink = if (dark) Color.White else Color.Black

    val press = remember { GlassPressProfile.forSize(COMPACT_MINI_SIZE.toDouble(), COMPACT_MINI_SIZE.toDouble()) }
    val side = COMPACT_MINI_SIZE.toDouble()
    var circleFinger by remember { mutableStateOf<GlassFinger?>(null) }
    var dragX by remember { mutableStateOf<Float?>(null) }
    var dragging by remember { mutableStateOf(false) }
    var lensEngaged by remember { mutableStateOf(false) }
    val circleFlex = rememberGlassFlex(press, circleFinger?.let { press.flexTargetForFinger(side, side, true,
        it.down.x.toDouble(), it.down.y.toDouble(), it.now.x.toDouble(), it.now.y.toDouble()) } ?: GlassFlex.IDENTITY,
        tracking = circleFinger != null)
    val glow = rememberGlassGlow(press) { circleFinger?.let { press.glowInput(side, side, it) } }
    val heldFlex = remember { arrayOf(GlassFlex.IDENTITY) }
    val glowEffect = remember { GlassGlowEffect() }
    val mainLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    var searchFinger by remember { mutableStateOf<GlassFinger?>(null) }
    val searchFlex = rememberGlassFlex(press, searchFinger?.let { press.flexTargetForFinger(side, side, true,
        it.down.x.toDouble(), it.down.y.toDouble(), it.now.x.toDouble(), it.now.y.toDouble()) } ?: GlassFlex.IDENTITY,
        tracking = searchFinger != null)
    val searchGlow = rememberGlassGlow(press) { searchFinger?.let { press.glowInput(side, side, it) } }
    val heldSearchFlex = remember { arrayOf(GlassFlex.IDENTITY) }
    val searchLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    var barTouch by remember { mutableStateOf<GlassFinger?>(null) }
    val barPress = remember(barWidth) { GlassPressProfile.forSize(maxOf(barWidth, 1f).toDouble(), COMPACT_TAB_BAR_HEIGHT.toDouble()) }
    val barFlex = rememberGlassFlex(barPress, barTouch?.let { t -> barPress.flexTargetForFinger(barWidth.toDouble(),
        COMPACT_TAB_BAR_HEIGHT.toDouble(), true, (t.down.x - barLeft).toDouble(), t.down.y.toDouble(),
        (t.now.x - barLeft).toDouble(), t.now.y.toDouble()) } ?: GlassFlex.IDENTITY, tracking = barTouch != null)
    val barGlow = rememberGlassGlow(barPress) { barTouch?.let { t -> barPress.glowInput(barWidth.toDouble(),
        COMPACT_TAB_BAR_HEIGHT.toDouble(), GlassFinger(t.down - Offset(barLeft, 0f), t.now - Offset(barLeft, 0f))) } }

    fun tabCenter(t: Int) = barLeft + lefts[t] + widths[t] / 2f
    fun restWidthAt(x: Float): Float {
        val n = entries.size
        if (x <= tabCenter(0)) return widths[0]
        for (i in 0 until n - 1) {
            val a = tabCenter(i); val b = tabCenter(i + 1)
            if (x <= b) return widths[i] + (widths[i + 1] - widths[i]) * ((x - a) / (b - a)).coerceIn(0f, 1f)
        }
        return widths[n - 1]
    }
    val laidOut = widths.all { it > 0f }
    val home = if (laidOut) tabCenter(selected) else 0f
    val fingerX = dragX
    fun nearestTab(x: Float) = entries.indices.minBy { kotlin.math.abs(tabCenter(it) - x) }
    fun touchTarget(t: GlassFinger) =
        segmentDragCenter(tabCenter(nearestTab(t.down.x)) + t.now.x - t.down.x, tabCenter(0), tabCenter(entries.size - 1))
    val touch = barTouch
    val lensTarget = when {
        touch != null && laidOut -> touchTarget(touch)
        fingerX != null && lensEngaged && laidOut -> segmentDragCenter(fingerX, tabCenter(0), tabCenter(entries.size - 1))
        else -> home
    }
    val moved = fingerX != null || (touch != null && kotlin.math.abs(touch.now.x - touch.down.x) > 0.5f)
    val lensX = rememberSpringFollower(home, lensTarget, 0.85f, if (moved) 0.2f else 0.4f)
    val baseLens = rememberGlassLens((fingerX != null && lensEngaged) || touch != null, Size(0f, COMPACT_LENS_HEIGHT),
        Size(COMPACT_LENS_GROWTH, COMPACT_LENS_HEIGHT + COMPACT_LENS_GROWTH), GlassLensStyle.LARGE)
    val lens = remember(baseLens) { GlassLensState(baseLens.progress, Animatable(0f), Animatable(COMPACT_LENS_HEIGHT)) }
    LaunchedEffect(lens) {
        while (true) {
            androidx.compose.runtime.withFrameNanos { }
            val f = barFlex.value
            if (widths.all { it > 0f }) lens.width.snapTo((restWidthAt(lensX.value) + baseLens.width.value) * f.scaleX.toFloat())
            lens.height.snapTo(baseLens.height.value * f.scaleY.toFloat())
        }
    }
    fun release() {
        val x = dragX
        if (x != null && lensEngaged && laidOut) {
            val t = segmentDragCenter(x, tabCenter(0), tabCenter(entries.size - 1))
            val i = entries.indices.minBy { kotlin.math.abs(tabCenter(it) - t) }
            if (i != selected) snapSelection[0] = true
            currentSelect(i)
        }
        dragX = null; dragging = false; lensEngaged = false
    }
    fun releaseBar(t: GlassFinger) {
        if (!laidOut) return
        val i = nearestTab(touchTarget(t))
        if (i != selected) { snapSelection[0] = true; currentSelect(i) }
        else if (nearestTab(t.down.x) == i) currentSelect(i)
    }
    fun lensCenter(): Offset {
        val f = barFlex.value; val bc = barLeft + barWidth / 2f
        return Offset(bc + (lensX.value - bc) * f.scaleX.toFloat() + f.driftX.toFloat(),
            COMPACT_TAB_BAR_HEIGHT / 2f + f.driftY.toFloat())
    }

    fun shapes(totalWidth: Float): Pair<Rect, Rect?> {
        val p = morph.value.coerceIn(0f, 1f)
        val h = COMPACT_TAB_BAR_HEIGHT
        val miniLeft = COMPACT_BAR_MARGIN; val miniRight = totalWidth - COMPACT_BAR_MARGIN - COMPACT_MINI_SIZE
        fun lerp(a: Float, b: Float) = a + (b - a) * p
        val k = if (p == 0f) m.trackingScale() else 1f
        val cx = barLeft + barWidth / 2f
        val fullL = cx - barWidth * k / 2f; val fullR = cx + barWidth * k / 2f
        val inset = h * (1f - k) / 2f
        val main = Rect(lerp(fullL, miniLeft), inset, lerp(fullR, miniLeft + COMPACT_MINI_SIZE), h - inset)
        val searchRect = if (search < 0 || p == 0f) null else {
            val sl = barLeft + lefts[search] - COMPACT_TAB_INSET; val sw = widths[search] + 2f * COMPACT_TAB_INSET
            Rect(lerp(sl, miniRight), 0f, lerp(sl + sw, miniRight + COMPACT_MINI_SIZE), h)
        }
        return main to searchRect
    }
    Box(modifier.fillMaxWidth().height(COMPACT_TAB_BAR_HEIGHT.dp).excludedFromBackdrop(backdrop)
        .onGloballyPositioned { own = it; rowWidth = it.size.width / density }
        .drawBehind {
            val (shape0, searchRect0) = shapes(size.width / density)
            val p = morph.value.coerceIn(0f, 1f)
            fun flexed(r: Rect, f: GlassFlex, k: Float): Rect {
                val sx = 1f + (f.scaleX.toFloat() - 1f) * k; val sy = 1f + (f.scaleY.toFloat() - 1f) * k
                val c = r.center + Offset(f.driftX.toFloat() * k, f.driftY.toFloat() * k)
                return Rect(c.x - r.width * sx / 2f, c.y - r.height * sy / 2f, c.x + r.width * sx / 2f, c.y + r.height * sy / 2f)
            }
            val fx = if (m.minimized) circleFlex.value.also { heldFlex[0] = it } else heldFlex[0]
            val sfx = if (m.minimized) searchFlex.value.also { heldSearchFlex[0] = it } else heldSearchFlex[0]
            val fsx = 1f + (fx.scaleX.toFloat() - 1f) * p; val fsy = 1f + (fx.scaleY.toFloat() - 1f) * p
            val bf = barFlex.value
            val main = if (p == 0f) flexed(shape0, bf, 1f) else flexed(shape0, fx, p)
            val searchRect = searchRect0?.let { flexed(it, sfx, p) }
            fun Rect.px() = Rect(left * density, top * density, right * density, bottom * density)
            val pad = (COMPACT_GLOW_PAD * density).toInt()
            fun glass(layer: androidx.compose.ui.graphics.layer.GraphicsLayer, r: Rect, rr: GlassRenderer, g: GlassGlow,
                      profile: GlassPressProfile, short: Double, glowRect: Rect, restRadius: Float, gs: Pair<Float, Float>,
                      strength: Float, soft: Float) {
                layer.topLeft = androidx.compose.ui.unit.IntOffset(0, -pad)
                layer.record(androidx.compose.ui.unit.Density(density, fontScale), layoutDirection,
                    androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt() + 2 * pad)) {
                    translate(0f, pad.toFloat()) { drawPresentedGlass(backdrop, own, rr, r.px(), r.height * density / 2f) }
                }
                val gp = glowRect.px().translate(0f, pad.toFloat())
                layer.renderEffect = if (!g.visible) null else glowEffect.effect(g, profile, short, gp, restRadius * density,
                    gp.left to gp.top, (density * gs.first) to (density * gs.second), gs, littleGain = GlassGlowSpec.littleGain(dark),
                    strength = strength, softnessPx = soft)
                drawLayer(layer)
            }
            val r = COMPACT_MINI_SIZE / 2f
            val soft = 0.5f + (if (m.minimized) 0f else 4f * (1f - p) * density)
            searchRect?.let { sr ->
                val ssx = 1f + (sfx.scaleX.toFloat() - 1f) * p; val ssy = 1f + (sfx.scaleY.toFloat() - 1f) * p
                glass(searchLayer, sr, searchRenderer, searchGlow.value, press, side,
                    Rect(sr.right - 2f * r * ssx, sr.center.y - r * ssy, sr.right, sr.center.y + r * ssy), r, ssx to ssy,
                    if (m.minimized) 1f else p, soft)
            }
            val gl = if (p == 0f) barGlow.value else glow.value
            GlassLensTrace.sink?.invoke("CBAR ${System.nanoTime()} $p ${main.left} ${main.top} ${main.width} ${main.height} " +
                "${gl.visibility} ${lensX.value}")
            if (p == 0f) glass(mainLayer, main, renderer, gl, barPress, COMPACT_TAB_BAR_HEIGHT.toDouble(), main,
                COMPACT_TAB_BAR_HEIGHT / 2f, bf.scaleX.toFloat() to bf.scaleY.toFloat(), 1f, 0.5f)
            else glass(mainLayer, main, renderer, gl, press, side,
                Rect(main.left, main.center.y - r * fsy, main.left + 2f * r * fsx, main.center.y + r * fsy), r, fsx to fsy,
                if (m.minimized) 1f else p, soft)
            val lifted = lens.progress.value
            val pillAlpha = (1f - p / 0.25f).coerceIn(0f, 1f) * (1f - lifted)
            val pillH = (COMPACT_TAB_BAR_HEIGHT - 2f * COMPACT_TAB_INSET) * density
            val pillTop = COMPACT_TAB_INSET * density
            val pill = if (lifted > 0f && laidOut) {
                val w = restWidthAt(lensX.value); val lc = lensCenter().x
                Rect((lc - w / 2f) * density, pillTop, (lc + w / 2f) * density, pillTop + pillH)
            } else {
                val x = selX.value.coerceIn(0f, (entries.size - 1).toFloat())
                val i = x.toInt(); val j = minOf(i + 1, entries.size - 1); val f = x - i
                val left = (barLeft + lefts[i] + (lefts[j] - lefts[i]) * f) * density
                Rect(left, pillTop, left + (widths[i] + (widths[j] - widths[i]) * f) * density, pillTop + pillH)
            }
            if (pill.width > 0f && pillAlpha > 0f) drawVibrantRoundRect(pill, pillH / 2f,
                (if (dark) 0.14f else 0.10f) * pillAlpha, dark)
            val symbolAlpha = (p / 0.4f).coerceIn(0f, 1f)
            if (symbolAlpha > 0f) {
                val cy = COMPACT_TAB_BAR_HEIGHT / 2f * density
                fun symbolX(t: Int) = (barLeft + lefts[t] + COMPACT_TAB_LEADING + COMPACT_TAB_SYMBOL_WIDTH / 2f)
                val selCx = (symbolX(leftTabIndex) + (main.center.x - symbolX(leftTabIndex)) * p) * density
                val selCy = cy + (main.center.y * density - cy) * p
                scale(fsx, fsy, pivot = Offset(selCx, selCy)) {
                    drawSymbolInTab(entries[leftTabIndex].symbol, Offset(selCx, selCy), (if (onSearchTab) ink else accent).copy(alpha = symbolAlpha))
                }
                if (searchRect != null) {
                    val sCx = (symbolX(search) + (searchRect.center.x - symbolX(search)) * p) * density
                    drawSymbolInTab(entries[search].symbol, Offset(sCx, cy), (if (onSearchTab) accent else ink).copy(alpha = symbolAlpha))
                }
            }
        }) {
        Row(Modifier.align(Alignment.Center).onPlaced { barLeft = it.positionInParent().x / density; barWidth = it.size.width / density }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val first = awaitFirstDown()
                    if (m.minimized) return@awaitEachGesture
                    first.consume()
                    fun at(o: Offset) = Offset(barLeft + o.x / density, o.y / density)
                    val down = at(first.position)
                    barTouch = GlassFinger(down, down)
                    var last = barTouch
                    try {
                        while (true) {
                            val ch = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
                            ch.consume()
                            if (!ch.pressed) { last?.let { releaseBar(it) }; break }
                            last = GlassFinger(down, at(ch.position)); barTouch = last
                        }
                    } finally { barTouch = null }
                }
            }
            .then(if (m.minimized) Modifier.clearAndSetSemantics { } else Modifier)
            .graphicsLayer {
                val p = morph.value.coerceIn(0f, 1f)
                alpha = (1f - p / 0.4f).coerceIn(0f, 1f)
                val k = if (p == 0f) m.trackingScale() else 1f - 0.5f * p
                val f = barFlex.value
                scaleX = k * f.scaleX.toFloat(); scaleY = k * f.scaleY.toFloat()
                translationX = f.driftX.toFloat() * density; translationY = f.driftY.toFloat() * density
            }
            .padding(horizontal = COMPACT_TAB_INSET.dp).height(COMPACT_TAB_BAR_HEIGHT.dp),
            horizontalArrangement = Arrangement.spacedBy(COMPACT_TAB_INSET.dp), verticalAlignment = Alignment.CenterVertically) {
            entries.forEachIndexed { i, entry ->
                val isSel = i == selected
                val color = if (isSel) androidx.compose.ui.graphics.lerp(accent, ink, lens.progress.value.coerceIn(0f, 1f)) else ink
                Row(
                    Modifier.height((COMPACT_TAB_BAR_HEIGHT - 2f * COMPACT_TAB_INSET).dp)
                        .onPlaced { lefts[i] = it.positionInParent().x / density + COMPACT_TAB_INSET; widths[i] = it.size.width / density }
                        .then(entry.modifier)
                        .semantics {
                            this.selected = isSel; role = Role.Tab
                            if (!m.minimized) onClick { onSelect(i); true }
                        }
                        .padding(start = COMPACT_TAB_LEADING.dp, end = COMPACT_TAB_TRAILING.dp),
                    horizontalArrangement = Arrangement.spacedBy(COMPACT_TAB_SYMBOL_GAP.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        androidx.compose.foundation.Canvas(Modifier.size(COMPACT_TAB_SYMBOL_WIDTH.dp, COMPACT_TAB_SYMBOL_WIDTH.dp)) {
                            drawSymbolInTab(entry.symbol, center, color)
                        }
                        entry.badge?.let { badge ->
                            BlazeBadge(badge, Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-10).dp))
                        }
                    }
                    val weight = if (isSel) FontWeight.SemiBold else FontWeight.Medium
                    BasicText(entry.title,
                        style = BlazeTextStyle.Footnote.textStyle(color, bold).copy(fontSize = COMPACT_TAB_TITLE_SIZE.sp, fontWeight = weight),
                        maxLines = 1)
                }
            }
        }
        CompactSelectionLens(lens, { lensCenter() }, rowWidth, backdrop, mainLayer, dark, accent, bold, entries,
            symbolCenterX = { t -> barLeft + lefts[t] + COMPACT_TAB_LEADING + COMPACT_TAB_SYMBOL_WIDTH / 2f },
            titleLeft = { t -> barLeft + lefts[t] + COMPACT_TAB_LEADING + COMPACT_TAB_SYMBOL_WIDTH + COMPACT_TAB_SYMBOL_GAP },
            tabCenterX = { t -> tabCenter(t) }, restWidth = { t -> widths[t] })
        if (m.minimized || dragging || circleFinger != null) {
            Box(Modifier.align(Alignment.CenterStart).offset(x = COMPACT_BAR_MARGIN.dp).size(COMPACT_MINI_SIZE.dp)
                .semantics {
                    contentDescription = entries[leftTabIndex].title
                    role = Role.Button
                    onClick { m.expand(); if (onSearchTab) currentSelect(leftTabIndex); true }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val first = awaitFirstDown()
                        if (!m.minimized) return@awaitEachGesture
                        first.consume()
                        val down = first.position / density
                        circleFinger = GlassFinger(down, down)
                        try {
                            while (true) {
                                val ch = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
                                ch.consume()
                                val now = ch.position / density
                                if (!ch.pressed) {
                                    if (!dragging) { m.expand(); if (onSearchTab) currentSelect(leftTabIndex) }
                                    break
                                }
                                if (!dragging && (now - down).getDistance() > COMPACT_MINI_DRAG_SLOP) {
                                    dragging = true; m.expand(); circleFinger = null
                                }
                                if (dragging) {
                                    val x = COMPACT_BAR_MARGIN + now.x
                                    dragX = x
                                    if (!lensEngaged && x >= barLeft && x <= barLeft + barWidth) lensEngaged = true
                                } else circleFinger = GlassFinger(down, now)
                            }
                        } finally {
                            circleFinger = null
                            if (dragging) release()
                        }
                    }
                })
        }
        if ((m.minimized || searchFinger != null) && search >= 0) Box(Modifier.align(Alignment.CenterEnd)
            .offset(x = -COMPACT_BAR_MARGIN.dp).size(COMPACT_MINI_SIZE.dp)
            .semantics {
                contentDescription = entries[search].title; role = Role.Tab
                onClick { m.expand(); currentSelect(search); true }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val first = awaitFirstDown()
                    if (!m.minimized) return@awaitEachGesture
                    first.consume()
                    val down = first.position / density
                    searchFinger = GlassFinger(down, down)
                    try {
                        while (true) {
                            val ch = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
                            ch.consume()
                            if (!ch.pressed) { m.expand(); currentSelect(search); break }
                            searchFinger = GlassFinger(down, ch.position / density)
                        }
                    } finally { searchFinger = null }
                }
            })
    }
}

@Composable
private fun <T> CompactSelectionLens(
    lens: GlassLensState,
    center: () -> Offset,
    rowWidth: Float,
    backdrop: GlassBackdrop,
    barGlass: androidx.compose.ui.graphics.layer.GraphicsLayer,
    dark: Boolean,
    accent: Color,
    bold: Boolean,
    entries: List<BlazeTabViewScope.Entry<T>>,
    symbolCenterX: (Int) -> Float,
    titleLeft: (Int) -> Float,
    tabCenterX: (Int) -> Float,
    restWidth: (Int) -> Float,
) {
    if (rowWidth <= 0f) return
    val pad = COMPACT_LENS_PAD
    val lensBackdrop = rememberGlassBackdrop()
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val style = remember(bold, accent) {
        BlazeTextStyle.Footnote.textStyle(accent, bold).copy(fontSize = COMPACT_TAB_TITLE_SIZE.sp, fontWeight = FontWeight.SemiBold)
    }
    Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).offset((-pad).dp, (-pad).dp)
        .requiredSize((rowWidth + 2 * pad).dp, (COMPACT_TAB_BAR_HEIGHT + 2 * pad).dp)
        .onGloballyPositioned { lensBackdrop.coordinates = it; lensBackdrop.size = it.size }
        .drawBehind {
            if (lens.progress.value <= 0f) return@drawBehind
            val page = backdrop.coordinates; val self = lensBackdrop.coordinates
            if (page == null || self == null || !page.isAttached || !self.isAttached || backdrop.size.width == 0) return@drawBehind
            val origin = page.localPositionOf(self, Offset.Zero)
            lensBackdrop.layer.record(androidx.compose.ui.unit.Density(density, fontScale), layoutDirection,
                androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())) {
                translate(-origin.x, -origin.y) { drawLayer(backdrop.layer) }
                translate(pad * density, pad * density) { drawLayer(barGlass) }
            }
        }) {
        GlassLens(lens, { center() + Offset(pad, pad) }, lensBackdrop,
            (rowWidth + 2 * pad).dp, (COMPACT_TAB_BAR_HEIGHT + 2 * pad).dp, COMPACT_LENS_HEIGHT + COMPACT_LENS_GROWTH,
            GlassLensStyle.LARGE, Color.Transparent, dark = dark, fringeAspectSwap = true, liftedContent = {
                val cy = (COMPACT_TAB_BAR_HEIGHT / 2f + pad) * density
                entries.forEachIndexed { i, entry ->
                    val rest = restWidth(i)
                    if (rest <= 0f) return@forEachIndexed
                    val k = minOf(lens.width.value / rest, lens.height.value / COMPACT_LENS_HEIGHT).coerceAtLeast(1f)
                    scale(k, k, pivot = Offset((tabCenterX(i) + pad) * density, cy)) {
                        drawSymbolInTab(entry.symbol, Offset((symbolCenterX(i) + pad) * density, cy), accent)
                        val text = measurer.measure(entry.title, style, density = this)
                        drawText(text, topLeft = Offset((titleLeft(i) + pad) * density, cy - text.size.height / 2f))
                    }
                }
            })
    }
}

private const val COMPACT_LENS_HEIGHT = 36f
private const val COMPACT_LENS_GROWTH = 16f
private const val COMPACT_LENS_PAD = 48f
private const val COMPACT_GLOW_PAD = 24f
private const val COMPACT_MINI_DRAG_SLOP = 2f

/**
 * SwiftUI `TabView` without a selection: the view keeps the chosen tab itself, starting with the first. Tabs are
 * declared with `Tab(title, symbol) { … }`.
 */
@Composable
fun BlazeTabView(
    modifier: Modifier = Modifier,
    tabBarMinimizeBehavior: BlazeTabBarMinimizeBehavior = BlazeTabBarMinimizeBehavior.Automatic,
    bottomAccessory: (@Composable () -> Unit)? = null,
    style: BlazeTabViewStyle = BlazeTabViewStyle.Automatic,
    bottomAccessoryEnabled: Boolean = true,
    searchActivation: BlazeTabSearchActivation = BlazeTabSearchActivation.Automatic,
    content: BlazeTabViewScope<Int>.() -> Unit,
) {
    var selection by rememberSaveable { mutableStateOf(0) }
    CompositionLocalProvider(LocalSelectionlessTabs provides true) {
        BlazeTabView(
            selection = selection,
            onSelectionChange = { selection = it },
            modifier = modifier,
            tabBarMinimizeBehavior = tabBarMinimizeBehavior,
            bottomAccessory = bottomAccessory,
            style = style,
            bottomAccessoryEnabled = bottomAccessoryEnabled,
            searchActivation = searchActivation,
            content = content,
        )
    }
}
