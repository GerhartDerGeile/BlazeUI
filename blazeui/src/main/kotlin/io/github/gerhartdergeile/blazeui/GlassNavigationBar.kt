package io.github.gerhartdergeile.blazeui

import androidx.compose.foundation.background
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.key
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

internal enum class GlassBarSymbol { CHEVRON_BACKWARD, SQUARE_AND_ARROW_UP, STAR, XMARK, MAGNIFYINGGLASS, SIDEBAR_LEFT }

/** One button of a bar group: a [symbol], or else [label] as text; [label] is read out either way. */
@Immutable
class BlazeBarItem(val label: String, val symbol: BlazeSymbol? = null, val modifier: Modifier = Modifier, val onClick: () -> Unit) {
    internal constructor(label: String, symbol: GlassBarSymbol, modifier: Modifier = Modifier, onClick: () -> Unit) :
        this(label, BlazeSymbol.of(symbol), modifier, onClick)

    internal var labelRes: Int = 0

    internal var menu: (BlazeActionsScope.() -> Unit)? = null
    internal var transitionSourceId: Any? = null
    internal var transitionNamespace: BlazeNamespace? = null
    internal var visibilityPriority: BlazeToolbarItemVisibilityPriority = BlazeToolbarItemVisibilityPriority.Automatic
    internal var contentMarginsRemoved: Boolean = false
    internal var enabled: Boolean = true
}

internal fun BlazeBarItem.labelText(resources: android.content.res.Resources): String =
    if (labelRes != 0) resources.getString(labelRes) else label

/**
 * Buttons sharing one glass platter; [prominent] as `.glassProminent` (accent tint over the whole platter). When
 * [sharedBackgroundVisibility] is [BlazeVisibility.Hidden], items render without the glass backdrop. When
 * [contentMarginsRemoved] is true, standard horizontal platter margins are removed.
 */
@Immutable
class BlazeBarGroup(
    val items: List<BlazeBarItem>,
    val prominent: Boolean = false,
    val sharedBackgroundVisibility: BlazeVisibility = BlazeVisibility.Automatic,
    val contentMarginsRemoved: Boolean = false,
    /** A `.glassProminent` (or `role: .confirm`) platter whose buttons are all disabled: untinted glass under a grey veil. */
    val prominentDisabled: Boolean = false,
)

internal fun barItemInk(group: BlazeBarGroup, item: BlazeBarItem, withGlass: Boolean, dark: Boolean, accent: Color): Color = when {
    !item.enabled && group.prominentDisabled -> Color.White
    !item.enabled -> if (dark) Color(235, 235, 245, 76) else Color(60, 60, 67, 76)
    !withGlass -> if (group.prominent) accent else if (dark) Color.White else Color.Black
    else -> if (group.prominent || dark) Color.White else Color.Black
}

internal fun prominentDisabledVeil(dark: Boolean): Color = if (dark) Color.White.copy(alpha = 0.112f) else Color.Black.copy(alpha = 0.139f)

/** Height of the navigation bar below the status bar. */
const val BLAZE_NAVIGATION_BAR_HEIGHT = 54f
internal const val BAR_PLATTER_HEIGHT = 44f
@Composable
@androidx.compose.runtime.ReadOnlyComposable
internal fun barSideShift(): Float = if (isCompactHeight()) COMPACT_BAR_MARGIN - BAR_MARGIN else 0f

internal const val BAR_MARGIN = 16f
internal const val BAR_GROUP_GAP = 12f
private const val BAR_ITEM_INSET = 4f
private const val BAR_ITEM_GAP = 16f
private const val BAR_TEXT_PADDING = 12f
private const val BAR_SMOOTHNESS = 12f
private const val ITEM_PRESSED_ALPHA = 0.2f
private const val ITEM_RELEASE_MS = 475
private const val ITEM_SLOP = 20f
private const val GLOW_ROOM = 48f
private const val INLINE_TITLE_RISE = 7.167f
private const val INLINE_SUBTITLE_DROP = 9f
internal const val MIN_TITLE_ROOM_DP = 72f
internal const val OVERFLOW_BUTTON_WIDTH_DP = BAR_PLATTER_HEIGHT
private const val BOTTOM_SEARCH_MIN_WIDTH_DP = 140f

internal fun groupInset(group: BlazeBarGroup): Float = if (group.contentMarginsRemoved) 0f else BAR_ITEM_INSET
internal fun hasGlassBackground(group: BlazeBarGroup): Boolean = group.sharedBackgroundVisibility != BlazeVisibility.Hidden

internal data class InlineTitleLayout(val xDp: Float, val maxWidthDp: Float, val centered: Boolean)

internal fun resolveInlineTitleLayout(
    barWidthDp: Float,
    leadingEdgeDp: Float,
    trailingEdgeDp: Float,
    titleWidthDp: Float,
    alignment: BlazeToolbarTitleAlignment,
): InlineTitleLayout {
    val availLeft = leadingEdgeDp.coerceAtLeast(BAR_MARGIN)
    val availRight = trailingEdgeDp.coerceAtLeast(availLeft)
    val availWidth = (availRight - availLeft).coerceAtLeast(0f)
    val centeredLeft = (barWidthDp - titleWidthDp) / 2f
    val fitsCentered = centeredLeft >= availLeft && (centeredLeft + titleWidthDp) <= availRight
    return when (alignment) {
        BlazeToolbarTitleAlignment.Leading -> InlineTitleLayout(availLeft, availWidth, centered = false)
        BlazeToolbarTitleAlignment.Automatic ->
            if (fitsCentered) InlineTitleLayout(centeredLeft, availWidth, centered = true)
            else InlineTitleLayout(availLeft, availWidth, centered = false)
        BlazeToolbarTitleAlignment.Center ->
            if (fitsCentered) InlineTitleLayout(centeredLeft, availWidth, centered = true)
            else {
                val shifted = (availRight - titleWidthDp).coerceAtLeast(availLeft)
                InlineTitleLayout(shifted, availWidth, centered = true)
            }
    }
}

internal const val TITLE_MENU_CHIP_DP = 20f
internal const val TITLE_MENU_GAP_DP = 6f
internal const val TITLE_MENU_EXTRA_DP = TITLE_MENU_GAP_DP + TITLE_MENU_CHIP_DP
internal const val TITLE_MENU_DISC_DP = 17f

internal fun titleMenuBlockWidthDp(titleWidthDp: Float, subtitleWidthDp: Float, hasTitleMenu: Boolean): Float =
    maxOf(titleWidthDp, subtitleWidthDp) + if (hasTitleMenu) TITLE_MENU_EXTRA_DP else 0f

internal fun titleMenuTextMaxWidthDp(maxWidthDp: Float, hasTitleMenu: Boolean): Float =
    if (hasTitleMenu) (maxWidthDp - TITLE_MENU_EXTRA_DP).coerceAtLeast(0f) else maxWidthDp

internal fun titleMenuChipColors(dark: Boolean): Pair<Color, Color> =
    if (dark) Color(118, 118, 128).copy(alpha = 0.24f) to Color(235, 235, 245).copy(alpha = 0.6f)
    else Color(118, 118, 128).copy(alpha = 0.16f) to Color(60, 60, 67).copy(alpha = 0.6f)

private fun BlazeBarGroup.withItems(items: List<BlazeBarItem>) =
    BlazeBarGroup(items, prominent, sharedBackgroundVisibility, contentMarginsRemoved, prominentDisabled)

internal data class ResolvedTrailingBar(
    val groups: List<BlazeBarGroup>,
    val overflowItems: List<BlazeBarItem>,
)

internal fun resolveTrailingOverflow(
    trailing: List<BlazeBarGroup>,
    itemWidthsPerGroup: List<List<Float>>,
    maxTrailingWidthDp: Float,
    hasExplicitOverflowMenu: Boolean,
): ResolvedTrailingBar {
    val mutableItems = trailing.map { it.items.toMutableList() }
    val mutableWidths = itemWidthsPerGroup.map { it.toMutableList() }
    val overflowed = mutableListOf<BlazeBarItem>()

    fun groupW(idx: Int): Float {
        val w = mutableWidths[idx]
        if (w.isEmpty()) return 0f
        val inset = groupInset(trailing[idx])
        return w.sum() + BAR_ITEM_GAP * (w.size - 1) + 2f * inset
    }

    fun totalWidth(): Float {
        val visibleWidths = mutableItems.indices.filter { mutableItems[it].isNotEmpty() }.map { groupW(it) }
        val needsOverflowBtn = hasExplicitOverflowMenu || overflowed.isNotEmpty()
        val count = visibleWidths.size + if (needsOverflowBtn) 1 else 0
        if (count == 0) return 0f
        val sum = visibleWidths.sum() + if (needsOverflowBtn) OVERFLOW_BUTTON_WIDTH_DP else 0f
        return sum + BAR_GROUP_GAP * (count - 1)
    }

    while (totalWidth() > maxTrailingWidthDp) {
        var bestG = -1
        var bestK = -1
        var bestPriority: BlazeToolbarItemVisibilityPriority? = null
        for (g in mutableItems.indices) {
            for (k in mutableItems[g].indices) {
                val p = mutableItems[g][k].visibilityPriority
                if (bestPriority == null || p < bestPriority) {
                    bestPriority = p
                    bestG = g
                    bestK = k
                }
            }
        }
        if (bestG < 0) break
        overflowed += mutableItems[bestG].removeAt(bestK)
        mutableWidths[bestG].removeAt(bestK)
    }

    val kept = mutableItems.indices.mapNotNull { i ->
        val remaining = mutableItems[i]
        if (remaining.isEmpty()) null
        else trailing[i].withItems(remaining.toList())
    }
    return ResolvedTrailingBar(kept, overflowed)
}

internal fun maxLeadingActionWidth(barWidthDp: Float, titleReserveDp: Float, hasTrailing: Boolean): Float =
    barWidthDp - 2f * BAR_MARGIN - titleReserveDp - (if (titleReserveDp > 0f) BAR_GROUP_GAP else 0f) -
        (if (hasTrailing) OVERFLOW_BUTTON_WIDTH_DP + BAR_GROUP_GAP else 0f)

internal fun canMoveLeadingAction(item: BlazeBarItem): Boolean =
    item.symbol == null && item.label.isNotBlank() && item.labelRes == 0 && item.menu == null && item.transitionSourceId == null

private fun platterWidth(group: BlazeBarGroup, itemWidths: List<Float>): Float =
    itemWidths.sum() + BAR_ITEM_GAP * (itemWidths.size - 1) + 2f * groupInset(group)

private fun sideWidth(widths: List<Float>): Float =
    if (widths.isEmpty()) 0f else widths.sum() + BAR_GROUP_GAP * (widths.size - 1)

internal data class ResolvedBarButtons(val leading: List<BlazeBarGroup>, val trailing: List<BlazeBarGroup>)

internal fun resolveBarButtons(
    leading: List<BlazeBarGroup>,
    leadingItemWidths: List<List<Float>>,
    trailing: List<BlazeBarGroup>,
    trailingItemWidths: List<List<Float>>,
    barWidthDp: Float,
    titleReserveDp: Float,
    overflowMenu: (BlazeActionsScope.() -> Unit)?,
): ResolvedBarButtons {
    val hasTrailing = overflowMenu != null || trailing.any { it.items.isNotEmpty() }
    val moved = mutableSetOf<Pair<Int, Int>>()
    fun kept(g: Int): List<Int> = leading[g].items.indices.filter { (g to it) !in moved }
    fun leadingWidth(): Float = sideWidth(leading.indices.filter { kept(it).isNotEmpty() }
        .map { g -> platterWidth(leading[g], kept(g).map { leadingItemWidths[g][it] }) })
    while (leadingWidth() > maxLeadingActionWidth(barWidthDp, titleReserveDp, hasTrailing || moved.isNotEmpty())) {
        moved += leading.indices.reversed()
            .flatMap { g -> kept(g).reversed().filter { canMoveLeadingAction(leading[g].items[it]) }.map { g to it } }
            .minByOrNull { (g, k) -> leading[g].items[k].visibilityPriority } ?: break
    }
    val keptLeading = leading.indices.filter { kept(it).isNotEmpty() }
        .map { g -> if (kept(g).size == leading[g].items.size) leading[g] else leading[g].withItems(kept(g).map { leading[g].items[it] }) }
    val movedItems = leading.flatMapIndexed { g, group -> group.items.filterIndexed { k, _ -> (g to k) in moved } }
    val leadingEdge = BAR_MARGIN + leadingWidth().let { if (it > 0f) it + BAR_GROUP_GAP else 0f }
    val maxTrailingWidth = (barWidthDp - BAR_MARGIN - leadingEdge - titleReserveDp).coerceAtLeast(OVERFLOW_BUTTON_WIDTH_DP)
    val resolved = resolveTrailingOverflow(trailing, trailingItemWidths, maxTrailingWidth, overflowMenu != null || movedItems.isNotEmpty())
    return ResolvedBarButtons(keptLeading,
        mergeOverflowPlatter(resolved.groups, buildOverflowPlatter(movedItems + resolved.overflowItems, overflowMenu)))
}

@Composable
private fun fittedBarButtons(
    leading: List<BlazeBarGroup>, principal: BlazeBarGroup?, trailing: List<BlazeBarGroup>, title: String,
    overflowMenu: (BlazeActionsScope.() -> Unit)?, barWidthDp: Float, bold: Boolean,
): ResolvedBarButtons {
    val titleReserve = if (principal != null) groupWidth(principal, bold) + BAR_GROUP_GAP else if (title.isNotEmpty()) MIN_TITLE_ROOM_DP else 0f
    return resolveBarButtons(leading, leading.map { itemWidths(it, bold) }, trailing, trailing.map { itemWidths(it, bold) },
        barWidthDp, titleReserve, overflowMenu)
}

internal fun buildOverflowPlatter(
    overflowItems: List<BlazeBarItem>,
    explicitOverflowMenu: (BlazeActionsScope.() -> Unit)?,
): BlazeBarGroup? {
    if (overflowItems.isEmpty() && explicitOverflowMenu == null) return null
    val item = BlazeBarItem("More", BlazeSymbol.Ellipsis) {}.apply {
        menu = {
            for (ov in overflowItems) {
                val subMenu = ov.menu
                if (subMenu != null) subMenu()
                else Button(ov.label, symbol = ov.symbol, enabled = ov.enabled, onClick = ov.onClick)
            }
            explicitOverflowMenu?.invoke(this)
        }
    }
    return BlazeBarGroup(listOf(item))
}

internal fun mergeOverflowPlatter(groups: List<BlazeBarGroup>, overflowPlatter: BlazeBarGroup?): List<BlazeBarGroup> {
    if (overflowPlatter == null) return groups
    val last = groups.lastOrNull()
    return if (last != null && !last.prominent && hasGlassBackground(last)) {
        groups.dropLast(1) + last.withItems(last.items + overflowPlatter.items)
    } else {
        groups + overflowPlatter
    }
}

private fun symbolWidth(symbol: BlazeSymbol, bold: Boolean): Float = when (symbol.bar) {
    GlassBarSymbol.SQUARE_AND_ARROW_UP -> if (bold) 40f else 39f
    GlassBarSymbol.STAR -> if (bold) 44f else 42.33f
    else -> 36f
}

private fun symbolShift(symbol: BlazeSymbol): Float = if (symbol.bar == GlassBarSymbol.CHEVRON_BACKWARD) -1.33f else 0f

/**
 * Navigation bar as SwiftUI's `.toolbar` and `.navigationTitle` draw it on iOS: no bar background, [title] leading on the page, buttons on glass platters floating over
 * the content (combine with [glassPageSource] for the scroll edge effect). [backdrop] is the page including that effect;
 * left out, it and the appearance come from the enclosing [BlazeUI] host ([LocalGlassBackdrop], [LocalBlazeDark]).
 *
 * Each platter lifts as a glass button of its size; only the pressed item dims. At most two trailing groups.
 *
 * [visible] false hides the bar at once (search focused); it returns on a spring.
 */
@Composable
fun BlazeNavigationBar(
    title: String,
    modifier: Modifier = Modifier,
    leading: BlazeBarGroup? = null,
    trailing: List<BlazeBarGroup> = emptyList(),
    visible: Boolean = true,
    backdrop: GlassBackdrop? = null,
    dark: Boolean = isBlazeDark(),
    accent: Color = if (dark) Color(0, 145, 255) else Color(0, 136, 255),
    subtitle: String? = null,
    titleAlignment: BlazeToolbarTitleAlignment = BlazeToolbarTitleAlignment.Automatic,
    overflowMenu: (BlazeActionsScope.() -> Unit)? = null,
    titleMenu: (BlazeActionsScope.() -> Unit)? = null,
) {
    GlassNavigationBarImpl(
        title = title,
        modifier = modifier,
        leadingGroups = listOfNotNull(leading),
        principal = null,
        trailing = trailing,
        visible = visible,
        titleAlpha = 1f,
        backdrop = backdrop,
        dark = dark,
        accent = accent,
        subtitle = subtitle,
        titleAlignment = titleAlignment,
        overflowMenu = overflowMenu,
        titleMenu = titleMenu,
    )
}

internal class HostedNavigationBarSpec(
    val title: String,
    val topDp: Float,
    val leadingGroups: List<BlazeBarGroup>,
    val principal: BlazeBarGroup?,
    val trailing: List<BlazeBarGroup>,
    val visible: Boolean,
    val titleAlpha: Float,
    val backdrop: GlassBackdrop,
    val dark: Boolean,
    val accent: Color,
    val atTop: Boolean = true,
    val subtitle: String? = null,
    val titleAlignment: BlazeToolbarTitleAlignment = BlazeToolbarTitleAlignment.Automatic,
    val overflowMenu: (BlazeActionsScope.() -> Unit)? = null,
    val minimizationProgress: Float = 0f,
    val subtitleAlpha: Float = titleAlpha,
    val titleMenu: (BlazeActionsScope.() -> Unit)? = null,
)

@Composable
internal fun MorphingGlassNavigationBar(
    from: HostedNavigationBarSpec,
    to: HostedNavigationBarSpec,
    elapsedS: Float,
    backdrop: GlassBackdrop,
    modifier: Modifier = Modifier,
) {
    val bold = blazeBoldText()
    val dark = to.dark
    val accent = to.accent
    val pc = GlassTransitionSpecs.toolbarProgress(elapsedS).coerceIn(0f, 1f)
    BoxWithConstraints(Modifier.excludedFromBackdrop(backdrop).then(modifier).offset(y = to.topDp.dp)
        .fillMaxWidth().padding(horizontal = barSideShift().dp).height(BLAZE_NAVIGATION_BAR_HEIGHT.dp).graphicsLayer { clip = false }) {
        val barWidthDp = maxWidth.value
        val fromFit = fittedBarButtons(from.leadingGroups, from.principal, from.trailing, from.title, from.overflowMenu, barWidthDp, bold)
        val toFit = fittedBarButtons(to.leadingGroups, to.principal, to.trailing, to.title, to.overflowMenu, barWidthDp, bold)
        @Composable
        fun edge(groups: List<BlazeBarGroup>): Float =
            BAR_MARGIN + (if (groups.isEmpty()) 0f else sideWidth(groups.map { groupWidth(it, bold) }) + BAR_GROUP_GAP)
        val fromLeadEdge = edge(fromFit.leading)
        val toLeadEdge = edge(toFit.leading)
        val fromTrailEdge = barWidthDp - edge(fromFit.trailing)
        val toTrailEdge = barWidthDp - edge(toFit.trailing)
        if (from.principal == null && maxOf(from.titleAlpha, from.subtitleAlpha) > 0f) {
            val a = (1f - pc * 2f).coerceIn(0f, 1f)
            if (a > 0f) InlineBarTitle(from.title, from.subtitle, barWidthDp, fromLeadEdge, fromTrailEdge, from.titleAlignment, a, dark, bold,
                reveal = from.titleAlpha, subtitleReveal = from.subtitleAlpha, titleMenu = from.titleMenu)
        }
        if (to.principal == null && maxOf(to.titleAlpha, to.subtitleAlpha) > 0f) {
            val a = ((pc - 0.35f) / 0.65f).coerceIn(0f, 1f)
            if (a > 0f) InlineBarTitle(to.title, to.subtitle, barWidthDp, toLeadEdge, toTrailEdge, to.titleAlignment, a, dark, bold,
                reveal = to.titleAlpha, subtitleReveal = to.subtitleAlpha, titleMenu = to.titleMenu)
        }
        if (fromFit.leading.isNotEmpty() || toFit.leading.isNotEmpty()) {
            MorphingBarSide(fromFit.leading, toFit.leading, elapsedS, barWidthDp, alignTrailing = false,
                backdrop = backdrop, dark = dark, accent = accent, bold = bold)
        }
        if (fromFit.trailing.isNotEmpty() || toFit.trailing.isNotEmpty()) {
            MorphingBarSide(fromFit.trailing, toFit.trailing, elapsedS, barWidthDp, alignTrailing = true,
                backdrop = backdrop, dark = dark, accent = accent, bold = bold)
        }
    }
}

@Composable
private fun MorphingBarSide(
    fromGroups: List<BlazeBarGroup>,
    toGroups: List<BlazeBarGroup>,
    elapsedS: Float,
    barWidthDp: Float,
    alignTrailing: Boolean,
    backdrop: GlassBackdrop,
    dark: Boolean,
    accent: Color,
    bold: Boolean,
) {
    val density = LocalDensity.current.density
    val h = BAR_PLATTER_HEIGHT
    val fromItemW = fromGroups.map { itemWidths(it, bold) }
    val toItemW = toGroups.map { itemWidths(it, bold) }
    val fromW = fromItemW.mapIndexed { idx, w -> w.sum() + BAR_ITEM_GAP * (w.size - 1) + 2 * groupInset(fromGroups[idx]) }
    val toW = toItemW.mapIndexed { idx, w -> w.sum() + BAR_ITEM_GAP * (w.size - 1) + 2 * groupInset(toGroups[idx]) }

    val fromOrdered = if (alignTrailing) fromGroups.asReversed() else fromGroups
    val fromItemOrdered = if (alignTrailing) fromItemW.asReversed() else fromItemW
    val toOrdered = if (alignTrailing) toGroups.asReversed() else toGroups
    val toItemOrdered = if (alignTrailing) toItemW.asReversed() else toItemW
    val frame = barMorphFrame(fromW, toW, elapsedS, barWidthDp, alignTrailing)
    val pc = GlassTransitionSpecs.toolbarProgress(elapsedS).coerceIn(0f, 1f)
    val glassLayerAlpha = frame.glassAlpha
    val profile = remember(dark) { GlassProfile.regular(h, button = true, dark = dark) }
    val optics = remember(dark) { GlassOptics.regular(h, button = true, dark = dark) }
    val hasProminent = fromOrdered.any { it.prominent } || toOrdered.any { it.prominent }
    val tint = remember(accent, dark, hasProminent) { if (hasProminent) GlassTint.of(accent, dark) else null }
    val renderer = rememberGlassRenderer(profile, optics, 0, tint)
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }

    class AnimatedPlatter(m: BarMorphPlatter) {
        val rectDp = m.rectDp
        val scaleX = m.scaleX
        val scaleY = m.scaleY
        val oldGroup = fromOrdered.getOrNull(m.oldIndex)
        val oldItemsW = fromItemOrdered.getOrNull(m.oldIndex) ?: emptyList()
        val oldAlpha = m.oldAlpha
        val oldBlurDp = m.oldBlurDp
        val oldScale = m.oldScale
        val newGroup = toOrdered.getOrNull(m.newIndex)
        val newItemsW = toItemOrdered.getOrNull(m.newIndex) ?: emptyList()
        val newAlpha = m.newAlpha
        val newBlurDp = m.newBlurDp
        val newScale = m.newScale
        val splitBlurDp = m.splitBlurDp
        val prominent = (if (pc < 0.5f) oldGroup ?: newGroup else newGroup ?: oldGroup)?.prominent == true
    }
    val platters = frame.platters.map { AnimatedPlatter(it) }
    if (platters.isEmpty()) return

    val smoothnessDp = BAR_SMOOTHNESS
    val occlusionHost = LocalGlassPresentationHost.current
    Box(Modifier.fillMaxWidth().height(h.dp).graphicsLayer { alpha = glassLayerAlpha; clip = false }
        .onGloballyPositioned { own = it }
        .drawBehind {
            val source = backdrop.coordinates ?: return@drawBehind
            val self = own ?: return@drawBehind
            if (!source.isAttached || !self.isAttached || backdrop.size == IntSize.Zero) return@drawBehind
            val o = source.localPositionOf(self, Offset.Zero)
            val vp = Size(backdrop.size.width.toFloat(), backdrop.size.height.toFloat())
            fun pxRect(r: Rect) = Rect(r.left * density, r.top * density, r.right * density, r.bottom * density).translate(o)
            val glassPlatters = platters.filter { pl ->
                val g = if (pc < 0.5f) pl.oldGroup ?: pl.newGroup else pl.newGroup ?: pl.oldGroup
                g == null || hasGlassBackground(g)
            }
            if (glassPlatters.isEmpty()) return@drawBehind
            val first = glassPlatters[0]
            val r0 = pxRect(first.rectDp)
            val rad0 = minOf(r0.width, r0.height) / 2f
            val tintShape = if (tint == null) 0 else (glassPlatters.indexOfFirst { it.prominent }.takeIf { it >= 0 }?.plus(1) ?: 0)
            val union = glassPlatters.getOrNull(1)?.let { p1 ->
                val r1 = pxRect(p1.rectDp)
                GlassShapeUnion(r1, minOf(r1.width, r1.height) / 2f, smoothnessDp = smoothnessDp, tintShape = tintShape)
            }
            val extras = glassPlatters.drop(2).take(6).map { pk ->
                val rk = pxRect(pk.rectDp)
                val radk = minOf(rk.width, rk.height) / 2f
                GlassShapeUnion(rk, radk, radk, smoothnessDp = smoothnessDp)
            }
            translate(-o.x, -o.y) {
                renderer.draw(this, backdrop.layer, r0, rad0, rad0, viewport = vp, union = union, more = extras,
                    rimLight = if (occlusionHost?.isSheetOccluded == true) 0f else 1f)
            }
        }) {
        val presentationHost = LocalGlassPresentationHost.current
        platters.forEach { pl ->
            @Composable
            fun DrawGroupItems(group: BlazeBarGroup, widths: List<Float>, alphaVal: Float, blurDp: Float, scale: Float) {
                if (alphaVal <= 0.01f) return
                val resources = androidx.compose.ui.platform.LocalContext.current.resources
                val inset = groupInset(group)
                val totalW = widths.sum() + BAR_ITEM_GAP * (widths.size - 1) + 2 * inset
                Box(Modifier.offset(pl.rectDp.left.dp, pl.rectDp.top.dp)
                    .size(pl.rectDp.width.dp, pl.rectDp.height.dp)
                    .graphicsLayer {
                        val dim = presentationHost?.tintDimProgress() ?: 0f
                        alpha = alphaVal * (1f - 0.2f * dim)
                        val blurPx = hypot(blurDp, pl.splitBlurDp) * density
                        renderEffect = if (blurPx > 0.25f) BlurEffect(blurPx, blurPx, TileMode.Decal) else null
                    }, contentAlignment = Alignment.Center) {
                    Box(Modifier.requiredSize(totalW.dp, h.dp).graphicsLayer { scaleX = pl.scaleX * scale; scaleY = pl.scaleY * scale }) {
                        group.items.forEachIndexed { k, item ->
                            val w = widths[k]
                            val x = inset + widths.take(k).sum() + BAR_ITEM_GAP * k
                            val ink = barItemInk(group, item, hasGlassBackground(group), dark, accent)
                            Box(Modifier.offset(x.dp).size(w.dp, h.dp), contentAlignment = Alignment.Center) {
                                if (item.symbol != null) Canvas(Modifier.fillMaxSize()) {
                                    drawSymbolInBar(item.symbol, Offset(center.x + symbolShift(item.symbol) * density, center.y), ink, bold)
                                } else BasicText(item.labelText(resources), Modifier.wrapContentSize(unbounded = true),
                                    style = barStyle(ink, bold, group.prominent), maxLines = 1)
                            }
                        }
                    }
                }
            }
            pl.oldGroup?.let { DrawGroupItems(it, pl.oldItemsW, pl.oldAlpha, pl.oldBlurDp, pl.oldScale) }
            pl.newGroup?.let { DrawGroupItems(it, pl.newItemsW, pl.newAlpha, pl.newBlurDp, pl.newScale) }
        }
    }
}

internal data class BarMorphPlatter(
    val rectDp: Rect,
    val scaleX: Float,
    val scaleY: Float,
    val oldIndex: Int = -1,
    val oldAlpha: Float = 0f,
    val oldBlurDp: Float = 0f,
    val oldScale: Float = 1f,
    val newIndex: Int = -1,
    val newAlpha: Float = 0f,
    val newBlurDp: Float = 0f,
    val newScale: Float = 1f,
    val splitBlurDp: Float = 0f,
)

internal data class BarMorphFrame(val platters: List<BarMorphPlatter>, val glassAlpha: Float)

private val BAR_SPLIT_BLUR = floatArrayOf(0f, 3.7f, 6.3f, 7.6f, 7.3f, 5.9f, 4.3f, 2.7f, 1.5f, 0.7f, 0.2f, 0f)

internal fun barSplitBlurDp(t: Float): Float {
    val x = (t - 1f / 15f) * 30f
    if (x <= 0f || x >= BAR_SPLIT_BLUR.lastIndex) return 0f
    val i = x.toInt()
    return BAR_SPLIT_BLUR[i] + (BAR_SPLIT_BLUR[i + 1] - BAR_SPLIT_BLUR[i]) * (x - i)
}

internal fun pairBarPlatters(from: List<Rect>, to: List<Rect>): List<Pair<Int, Int>> {
    val candidates = from.indices.flatMap { i -> to.indices.map { j -> i to j } }.sortedWith(
        compareByDescending<Pair<Int, Int>> { (i, j) -> (minOf(from[i].right, to[j].right) - maxOf(from[i].left, to[j].left)).coerceAtLeast(0f).roundToInt() }
            .thenBy { (i, j) -> from[i].left + to[j].left })
    val pairs = mutableListOf<Pair<Int, Int>>()
    for ((i, j) in candidates) if (pairs.none { it.first == i || it.second == j }) pairs += i to j
    return pairs.sortedBy { it.first }
}

internal fun barMorphFrame(
    fromW: List<Float>,
    toW: List<Float>,
    elapsedS: Float,
    barWidthDp: Float,
    alignTrailing: Boolean,
    h: Float = BAR_PLATTER_HEIGHT,
): BarMorphFrame {
    fun anchoredRects(widths: List<Float>): List<Rect> {
        if (widths.isEmpty()) return emptyList()
        return if (!alignTrailing) {
            var x = BAR_MARGIN
            widths.map { w -> Rect(x, 0f, x + w, h).also { x += w + BAR_GROUP_GAP } }
        } else {
            var right = barWidthDp - BAR_MARGIN
            widths.asReversed().map { w -> Rect(right - w, 0f, right, h).also { right -= w + BAR_GROUP_GAP } }
        }
    }
    val fromRects = anchoredRects(fromW)
    val toRects = anchoredRects(toW)
    val t = elapsedS
    val p = GlassTransitionSpecs.toolbarProgress(t)
    val pc = p.coerceIn(0f, 1f)
    val materializingIn = fromRects.isEmpty() && toRects.isNotEmpty()
    val materializingOut = toRects.isEmpty() && fromRects.isNotEmpty()
    val glassAlpha = when {
        materializingIn -> pc
        materializingOut -> 1f - pc
        else -> 1f
    }
    fun scaledAboutCenter(r: Rect, sx: Float, sy: Float = sx): Rect {
        val hw = r.width * sx / 2f; val hh = r.height * sy / 2f
        return Rect(r.center.x - hw, r.center.y - hh, r.center.x + hw, r.center.y + hh)
    }
    val blurMax = GlassTransitionSpecs.TOOLBAR_BLUR_RADIUS_DP
    val small = GlassTransitionSpecs.TOOLBAR_MATCHED_SCALE
    val big = GlassTransitionSpecs.TOOLBAR_MATERIALIZE_SCALE
    val platters = mutableListOf<BarMorphPlatter>()
    when {
        materializingIn -> {
            val s = big + (1f - big) * p
            toRects.forEachIndexed { idx, r ->
                platters += BarMorphPlatter(scaledAboutCenter(r, s), s, s,
                    newIndex = idx, newAlpha = pc, newBlurDp = (1f - pc) * blurMax)
            }
        }
        materializingOut -> {
            val s = 1f + (big - 1f) * p
            fromRects.forEachIndexed { idx, r ->
                platters += BarMorphPlatter(scaledAboutCenter(r, s), s, s,
                    oldIndex = idx, oldAlpha = 1f - pc, oldBlurDp = pc * blurMax)
            }
        }
        else -> {
            val pairs = pairBarPlatters(fromRects, toRects)
            for ((i, j) in pairs) {
                val r0 = fromRects[i]; val r1 = toRects[j]
                val w = r0.width + (r1.width - r0.width) * p
                val cx = r0.center.x + (r1.center.x - r0.center.x) * p
                val sw = GlassTransitionSpecs.toolbarScalePulse(t, width = true, GlassTransitionSpecs.toolbarPulseMaxScale(w))
                val sh = GlassTransitionSpecs.toolbarScalePulse(t, width = false, GlassTransitionSpecs.toolbarPulseMaxScale(h))
                val base = Rect(cx - w / 2f, 0f, cx + w / 2f, h)
                platters += BarMorphPlatter(scaledAboutCenter(base, sw, sh), sw, sh,
                    oldIndex = i, oldAlpha = 1f - pc, oldBlurDp = pc * blurMax, oldScale = 1f - (1f - small) * pc,
                    newIndex = j, newAlpha = pc, newBlurDp = (1f - pc) * blurMax, newScale = small + (1f - small) * pc)
            }
            val staying = platters.size
            fun partnerOf(r: Rect, resting: List<Rect>): Pair<Rect, Float>? {
                val partner = resting.minByOrNull { max(0f, max(it.left - r.right, r.left - it.right)) + abs(it.center.x - r.center.x) * 1e-3f }
                    ?: return null
                return partner to nearestRoundEnd(partner, r.center).x
            }
            for (k in fromRects.indices) {
                if (pairs.any { it.first == k }) continue
                val r0 = fromRects[k]
                val (partner, targetX) = partnerOf(r0, pairs.map { toRects[it.second] }) ?: continue
                val q = if (abs(targetX - r0.center.x) < 1f) p else GlassTransitionSpecs.toolbarAbsorbProgress(t)
                val qc = q.coerceIn(0f, 1f)
                val s = 1f - (1f - small) * q
                val cx = r0.center.x + (targetX - r0.center.x) * q
                val cy = r0.center.y + (partner.center.y - r0.center.y) * q
                val rect = Rect(cx - r0.width * s / 2f, cy - r0.height * s / 2f, cx + r0.width * s / 2f, cy + r0.height * s / 2f)
                platters += BarMorphPlatter(rect, s, s, oldIndex = k, oldAlpha = 1f - qc, oldBlurDp = qc * blurMax)
            }
            for (k in toRects.indices) {
                if (pairs.any { it.second == k }) continue
                val r1 = toRects[k]
                val (partner, startX) = partnerOf(r1, pairs.map { fromRects[it.first] }) ?: continue
                for (n in 0 until staying) if (fromRects[platters[n].oldIndex] == partner)
                    platters[n] = platters[n].copy(splitBlurDp = barSplitBlurDp(t))
                val s = small + (1f - small) * p
                val sw = s * GlassTransitionSpecs.toolbarScalePulse(t, width = true, GlassTransitionSpecs.toolbarPulseMaxScale(r1.width))
                val sh = s * GlassTransitionSpecs.toolbarScalePulse(t, width = false, GlassTransitionSpecs.toolbarPulseMaxScale(r1.height))
                val cx = startX + (r1.center.x - startX) * p
                val cy = partner.center.y + (r1.center.y - partner.center.y) * p
                val rect = Rect(cx - r1.width * sw / 2f, cy - r1.height * sh / 2f, cx + r1.width * sw / 2f, cy + r1.height * sh / 2f)
                platters += BarMorphPlatter(rect, sw, sh, newIndex = k, newAlpha = pc, newBlurDp = (1f - pc) * blurMax)
            }
        }
    }
    return BarMorphFrame(platters, glassAlpha)
}

internal const val INLINE_TITLE_HIDDEN_OFFSET = 15f
internal const val INLINE_TITLE_HIDDEN_BLUR = 4f

@Composable
private fun InlineBarTitle(
    title: String,
    subtitle: String?,
    barWidthDp: Float,
    leadingEdgeDp: Float,
    trailingEdgeDp: Float,
    alignment: BlazeToolbarTitleAlignment,
    alpha: Float,
    dark: Boolean,
    bold: Boolean,
    reveal: Float = 1f,
    subtitleReveal: Float = reveal,
    titleMenu: (BlazeActionsScope.() -> Unit)? = null,
    titleMenuInteractive: Boolean = false,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current.density
    val titleColor = if (dark) Color.White else Color.Black
    val subtitleText = subtitle?.takeIf { it.isNotEmpty() }
    val titleStyle = if (subtitleText == null) BlazeTextStyle.Headline.textStyle(titleColor, bold)
        else BlazeTextStyle.Subheadline.textStyle(titleColor, bold).let { s ->
            val w = if (bold) FontWeight.Black else FontWeight.Bold
            s.copy(fontWeight = w, fontFamily = interFamily(w.weight, BlazeTextStyle.Subheadline.size))
        }
    val subtitleStyle = BlazeTextStyle.Caption.textStyle(GlassListColors.secondaryLabel(dark), bold)
    val titleWidthDp = remember(title, bold, density) {
        measurer.measure(title, titleStyle).size.width / density
    }
    val subtitleWidthDp = remember(subtitleText, bold, density) {
        if (subtitleText == null) 0f else measurer.measure(subtitleText, subtitleStyle).size.width / density
    }
    val blockWidthDp = titleMenuBlockWidthDp(titleWidthDp, subtitleWidthDp, titleMenu != null)
    val layout = resolveInlineTitleLayout(barWidthDp, leadingEdgeDp, trailingEdgeDp, blockWidthDp, alignment)
    fun Modifier.revealed(r: Float) = graphicsLayer {
        this.alpha = r.coerceIn(0f, 1f)
        translationY = INLINE_TITLE_HIDDEN_OFFSET * (1f - r) * density
        val blurPx = INLINE_TITLE_HIDDEN_BLUR * (1f - r).coerceIn(0f, 1f) * density
        renderEffect = if (blurPx > 0.25f) BlurEffect(blurPx, blurPx, TileMode.Decal) else null
    }
    val menuAnchor = rememberBlazeAnchor()
    var menuOpen by remember(titleMenu != null) { mutableStateOf(false) }
    val menuTap = titleMenu != null && titleMenuInteractive && reveal >= 0.99f

    @Composable
    fun TitleLabel(modifier: Modifier) {
        if (titleMenu == null) {
            BasicText(title, modifier.wrapContentHeight(unbounded = true), style = titleStyle, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        } else {
            Row(
                modifier.then(
                    if (menuTap) Modifier.blazeMenuButton(menuAnchor) { menuOpen = true }
                        .semantics(mergeDescendants = true) { contentDescription = title } else Modifier
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(title,
                    Modifier.widthIn(max = titleMenuTextMaxWidthDp(layout.maxWidthDp, true).dp).wrapContentHeight(unbounded = true),
                    style = titleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(TITLE_MENU_GAP_DP.dp))
                TitleMenuChip(dark)
            }
        }
    }

    Box(
        Modifier
            .offset(layout.xDp.dp)
            .height(BAR_PLATTER_HEIGHT.dp)
            .widthIn(max = layout.maxWidthDp.dp)
            .graphicsLayer { this.alpha = alpha.coerceIn(0f, 1f) },
        contentAlignment = if (layout.centered) Alignment.Center else Alignment.CenterStart,
    ) {
        if (subtitleText == null) {
            TitleLabel(Modifier.revealed(reveal))
        } else {
            TitleLabel(Modifier.offset(y = (-INLINE_TITLE_RISE).dp).revealed(reveal))
            BasicText(subtitleText, Modifier.offset(y = INLINE_SUBTITLE_DROP.dp).revealed(subtitleReveal).wrapContentHeight(unbounded = true),
                style = subtitleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (titleMenu != null && titleMenuInteractive) {
        HostedPresentation {
            BackHandler(menuOpen) { menuOpen = false }
            BlazeMenu(menuOpen, { menuOpen = false }, menuAnchor, label = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(title, style = titleStyle, maxLines = 1)
                    Spacer(Modifier.width(TITLE_MENU_GAP_DP.dp))
                    TitleMenuChip(dark)
                }
            }, actions = titleMenu)
        }
    }
}

@Composable
private fun TitleMenuChip(dark: Boolean) {
    val (fill, ink) = titleMenuChipColors(dark)
    Canvas(Modifier.size(TITLE_MENU_CHIP_DP.dp)) {
        val s = TITLE_MENU_DISC_DP / TITLE_MENU_CHIP_DP
        withTransform({ scale(s, s, center) }) {
            drawCircle(fill)
            val w = size.width
            val h = size.height
            val path = Path().apply {
                moveTo(w * 0.235f, h * 0.41f)
                lineTo(w / 2f, h * 0.68f)
                lineTo(w * 0.765f, h * 0.41f)
            }
            drawPath(path, ink, style = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
internal fun GlassNavigationBarImpl(
    title: String,
    modifier: Modifier = Modifier,
    leadingGroups: List<BlazeBarGroup> = emptyList(),
    principal: BlazeBarGroup? = null,
    trailing: List<BlazeBarGroup> = emptyList(),
    visible: Boolean = true,
    titleAlpha: Float = 1f,
    subtitleAlpha: Float = titleAlpha,
    backdrop: GlassBackdrop? = null,
    dark: Boolean = isBlazeDark(),
    accent: Color = if (dark) Color(0, 145, 255) else Color(0, 136, 255),
    subtitle: String? = null,
    titleAlignment: BlazeToolbarTitleAlignment = BlazeToolbarTitleAlignment.Automatic,
    overflowMenu: (BlazeActionsScope.() -> Unit)? = null,
    minimizationProgress: Float = 0f,
    titleMenu: (BlazeActionsScope.() -> Unit)? = null,
) {
    val backdrop = requireGlassBackdrop(backdrop ?: LocalGlassBackdrop.current)
    val bold = blazeBoldText()
    val density = LocalDensity.current.density
    val fade = remember { Animatable(if (visible) 1f else 0f) }
    LaunchedEffect(visible) {
        if (!visible) fade.snapTo(0f)
        else fade.animateTo(1f, spring(0.8f, (2 * PI / 0.34).let { (it * it).toFloat() }, 0.001f))
    }
    val minP = minimizationProgress.coerceIn(0f, 1f)
    val minAlpha = (1f - minP * 1.4f).coerceIn(0f, 1f)
    val interactive = visible && minP < 0.5f
    BoxWithConstraints(Modifier.excludedFromBackdrop(backdrop).then(modifier).fillMaxWidth().padding(horizontal = barSideShift().dp)
        .height(BLAZE_NAVIGATION_BAR_HEIGHT.dp).graphicsLayer {
            alpha = (fade.value * minAlpha).coerceIn(0f, 1f)
            translationY = -BLAZE_NAVIGATION_BAR_HEIGHT * minP * density
            clip = false
        }) {
        val barWidthDp = maxWidth.value
        val (effectiveLeading, effectiveTrailing) = fittedBarButtons(leadingGroups, principal, trailing, title, overflowMenu, barWidthDp, bold)
        val leadingWidth = sideWidth(effectiveLeading.map { groupWidth(it, bold) })
        val leadingEdge = BAR_MARGIN + (if (effectiveLeading.isEmpty()) 0f else leadingWidth + BAR_GROUP_GAP)
        val trailingWidth = sideWidth(effectiveTrailing.map { groupWidth(it, bold) })
        val trailingEdge = barWidthDp - BAR_MARGIN - (if (effectiveTrailing.isEmpty()) 0f else trailingWidth + BAR_GROUP_GAP)
        if (principal != null) {
            val pw = groupWidth(principal, bold)
            GlassBarGroups(listOf(principal), backdrop, dark, accent,
                Modifier.offset(((barWidthDp - pw) / 2f).coerceAtLeast(BAR_MARGIN).dp), interactive)
        } else {
            InlineBarTitle(title, subtitle, barWidthDp, leadingEdge, trailingEdge, titleAlignment, 1f, dark, bold,
                reveal = titleAlpha, subtitleReveal = subtitleAlpha, titleMenu = titleMenu,
                titleMenuInteractive = interactive)
        }
        if (effectiveLeading.isNotEmpty()) GlassBarGroups(effectiveLeading, backdrop, dark, accent, Modifier.offset(BAR_MARGIN.dp), interactive)
        if (effectiveTrailing.isNotEmpty()) GlassBarGroups(effectiveTrailing, backdrop, dark, accent,
            Modifier.offset((barWidthDp - BAR_MARGIN - trailingWidth).dp), interactive)
    }
}

private sealed interface BottomBarRun {
    data class Groups(val groups: List<BlazeBarGroup>) : BottomBarRun
    data class SearchPill(val sharedBackgroundVisibility: BlazeVisibility) : BottomBarRun
}

@Composable
private fun InlineBottomSearchPill(
    widthDp: Float,
    placeholder: String,
    sharedBackgroundVisibility: BlazeVisibility,
    backdrop: GlassBackdrop,
    dark: Boolean,
    bold: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val density = LocalDensity.current.density
    val h = BAR_PLATTER_HEIGHT
    val showGlass = sharedBackgroundVisibility != BlazeVisibility.Hidden
    val renderer = if (showGlass) rememberGlassRenderer(
        remember(dark) { GlassProfile.regular(h, button = true, dark = dark) },
        remember(dark) { GlassOptics.regular(h, button = true, dark = dark) },
        0, null,
    ) else null
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val ink = if (dark) Color.White else Color.Black
    val style = BlazeTextStyle.Body.textStyle(ink, bold).let { if (bold) it else it.copy(fontWeight = FontWeight.Medium) }
    Box(
        modifier
            .size(widthDp.dp, h.dp)
            .onGloballyPositioned { own = it }
            .drawBehind {
                if (renderer != null) {
                    drawPresentedGlass(backdrop, own, renderer, Rect(Offset.Zero, size), h * density / 2f)
                }
                drawBarSymbol(GlassBarSymbol.MAGNIFYINGGLASS, Offset(20f * density, size.height / 2f), ink, bold)
            }
            .then(
                if (enabled) Modifier.clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onClick)
                else Modifier
            )
            .semantics(mergeDescendants = true) { contentDescription = placeholder },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.padding(start = 38.dp, end = 14.dp)) {
            VibrantText(placeholder, style, if (dark) 0.3f else 0.4f, dark)
        }
    }
}

@Composable
internal fun GlassBottomToolbar(
    elements: List<BottomBarElement>,
    visible: Boolean,
    modifier: Modifier = Modifier,
    backdrop: GlassBackdrop? = null,
    dark: Boolean = isBlazeDark(),
    accent: Color = if (dark) Color(0, 145, 255) else Color(0, 136, 255),
    searchState: BlazeSearchState? = null,
    searchPrompt: String = "Search",
    searchToolbarBehavior: BlazeSearchToolbarBehavior = BlazeSearchToolbarBehavior.Automatic,
    minimizationProgress: Float = 0f,
) {
    val backdrop = requireGlassBackdrop(backdrop ?: LocalGlassBackdrop.current)
    val bold = blazeBoldText()
    val density = LocalDensity.current.density
    val fade = remember { Animatable(if (visible) 1f else 0f) }
    LaunchedEffect(visible) {
        if (!visible) fade.snapTo(0f)
        else fade.animateTo(1f, spring(0.8f, (2 * PI / 0.34).let { (it * it).toFloat() }, 0.001f))
    }
    val minP = minimizationProgress.coerceIn(0f, 1f)
    val minAlpha = (1f - minP * 1.4f).coerceIn(0f, 1f)
    val interactive = visible && minP < 0.5f
    BoxWithConstraints(Modifier.excludedFromBackdrop(backdrop).then(modifier).fillMaxWidth().height(BAR_PLATTER_HEIGHT.dp)
        .graphicsLayer {
            alpha = (fade.value * minAlpha).coerceIn(0f, 1f)
            val s = 1f - 0.15f * minP
            scaleX = s; scaleY = s
            translationY = (BAR_PLATTER_HEIGHT + BLAZE_TAB_BAR_BOTTOM_GAP) * minP * density
            clip = false
        }) {
        val runs = mutableListOf<BottomBarRun>()
        var current = mutableListOf<BlazeBarGroup>()
        var leadingFlex = false
        var trailingFlex = false
        fun flushCurrent() {
            if (current.isNotEmpty()) {
                runs += BottomBarRun.Groups(current.toList())
                current = mutableListOf()
            }
        }
        elements.forEachIndexed { idx, el ->
            when (el) {
                is BottomBarElement.Group -> current += el.group
                is BottomBarElement.SearchSlot -> if (searchState != null) {
                    if (searchToolbarBehavior == BlazeSearchToolbarBehavior.Minimize) {
                        val btn = BlazeBarItem(searchPrompt, BlazeSymbol.MagnifyingGlass) {
                            searchState.focused = true
                            searchState.editing = true
                        }
                        current += BlazeBarGroup(listOf(btn), sharedBackgroundVisibility = el.sharedBackgroundVisibility)
                    } else {
                        flushCurrent()
                        runs += BottomBarRun.SearchPill(el.sharedBackgroundVisibility)
                    }
                }
                is BottomBarElement.FlexibleSpace -> {
                    if (idx == 0) leadingFlex = true
                    flushCurrent()
                    if (idx == elements.lastIndex) trailingFlex = true
                }
            }
        }
        flushCurrent()
        if (runs.isEmpty()) return@BoxWithConstraints
        val available = (maxWidth.value - 2 * BAR_MARGIN).coerceAtLeast(0f)
        val groupRunWidths = runs.map { run ->
            when (run) {
                is BottomBarRun.Groups -> run.groups.sumOf { groupWidth(it, bold).toDouble() }.toFloat() + BAR_GROUP_GAP * (run.groups.size - 1).coerceAtLeast(0)
                is BottomBarRun.SearchPill -> 0f
            }
        }
        val searchPillCount = runs.count { it is BottomBarRun.SearchPill }
        val nonSearchTotal = groupRunWidths.sum()
        val gapsForSearch = BAR_GROUP_GAP * (runs.size - 1).coerceAtLeast(0)
        val searchPillWidth = if (searchPillCount > 0) {
            ((available - nonSearchTotal - gapsForSearch) / searchPillCount).coerceAtLeast(BOTTOM_SEARCH_MIN_WIDTH_DP)
        } else 0f
        val runWidths = runs.mapIndexed { idx, run ->
            when (run) {
                is BottomBarRun.Groups -> groupRunWidths[idx]
                is BottomBarRun.SearchPill -> searchPillWidth
            }
        }
        val totalFixed = runWidths.sum()
        val flexSlots = (runs.size - 1) + (if (leadingFlex) 1 else 0) + (if (trailingFlex) 1 else 0)
        val flexGap = if (flexSlots > 0) ((available - totalFixed) / flexSlots).coerceAtLeast(BAR_GROUP_GAP) else 0f
        var x = BAR_MARGIN + if (leadingFlex) flexGap else if (flexSlots == 0) ((available - totalFixed) / 2f).coerceAtLeast(0f) else 0f
        runs.forEachIndexed { idx, run ->
            when (run) {
                is BottomBarRun.Groups -> GlassBarGroups(run.groups, backdrop, dark, accent, Modifier.offset(x.dp), interactive)
                is BottomBarRun.SearchPill -> if (searchState != null) {
                    InlineBottomSearchPill(
                        widthDp = runWidths[idx],
                        placeholder = searchPrompt,
                        sharedBackgroundVisibility = run.sharedBackgroundVisibility,
                        backdrop = backdrop,
                        dark = dark,
                        bold = bold,
                        enabled = interactive,
                        modifier = Modifier.offset(x.dp),
                    ) {
                        searchState.focused = true
                        searchState.editing = true
                    }
                }
            }
            x += runWidths[idx] + if (idx < runs.lastIndex) flexGap else 0f
        }
    }
}

@Composable
private fun itemWidths(group: BlazeBarGroup, bold: Boolean): List<Float> {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current.density
    val resources = androidx.compose.ui.platform.LocalContext.current.resources
    return group.items.map { item ->
        val textPad = if (group.contentMarginsRemoved || item.contentMarginsRemoved) 0f else BAR_TEXT_PADDING
        val text = item.labelText(resources)
        item.symbol?.let { symbolWidth(it, bold) } ?: remember(text, bold, density, group.prominent, textPad) {
            measurer.measure(text, barStyle(Color.Black, bold, group.prominent)).size.width / density + 2 * textPad
        }
    }
}

@Composable
private fun groupWidth(group: BlazeBarGroup, bold: Boolean): Float = platterWidth(group, itemWidths(group, bold))

private fun barStyle(color: Color, bold: Boolean, prominent: Boolean) =
    (if (prominent) BlazeTextStyle.Headline else BlazeTextStyle.Body).textStyle(color, bold)

@Composable
internal fun GlassBarGroups(groups: List<BlazeBarGroup>, backdrop: GlassBackdrop, dark: Boolean, accent: Color, modifier: Modifier, enabled: Boolean) {
    require(groups.isNotEmpty())
    val bold = blazeBoldText()
    val density = LocalDensity.current.density
    val resources = androidx.compose.ui.platform.LocalContext.current.resources
    val items = groups.map { itemWidths(it, bold) }
    val insets = groups.map { groupInset(it) }
    val widths = items.mapIndexed { i, w -> w.sum() + BAR_ITEM_GAP * (w.size - 1) + 2 * insets[i] }
    val lefts = widths.runningFold(0f) { x, w -> x + w + BAR_GROUP_GAP }
    val total = lefts[groups.size] - BAR_GROUP_GAP
    val tintIndex = groups.indexOfFirst { it.prominent && hasGlassBackground(it) }
    val tint = remember(accent, dark, tintIndex) { if (tintIndex < 0) null else GlassTint.of(accent, dark) }
    val profile = remember(dark) { GlassProfile.regular(BAR_PLATTER_HEIGHT, button = true, dark = dark) }
    val optics = remember(dark) { GlassOptics.regular(BAR_PLATTER_HEIGHT, button = true, dark = dark) }
    val allHaveGlass = groups.all { hasGlassBackground(it) }
    val renderer = rememberGlassRenderer(profile, optics, 0, tint)
    val plainRenderer = if ((groups.size > 2 || !allHaveGlass) && tint != null) rememberGlassRenderer(profile, optics, 0, null) else null
    val occlusionHost = LocalGlassPresentationHost.current
    val platters = groups.indices.map { rememberPlatter(widths[it]) }
    val anchors = groups.mapIndexed { i, g -> g.items.mapIndexed { k, item -> if (item.menu != null) key(i, k, item.label) { rememberBlazeAnchor() } else null } }
    val platterGlass = GlassMenuButtonGlass(profile, optics, BAR_PLATTER_HEIGHT / 2.0)
    SideEffect { anchors.forEachIndexed { i, row -> row.forEachIndexed { k, anchor -> if (anchor != null) {
        val left = items[i].take(k).sum() + BAR_ITEM_GAP * k
        val withGlass = hasGlassBackground(groups[i])
        anchor.surface = if (withGlass) ({ r -> Rect(r.left - left * density, r.top, r.left + (widths[i] - left) * density, r.bottom) }) else null
        anchor.glass = if (withGlass) ({ platterGlass }) else null
    } } } }
    val transitionSources = groups.mapIndexed { i, g ->
        g.items.mapIndexed { k, item ->
            val srcId = item.transitionSourceId
            val srcNs = item.transitionNamespace
            if (srcId != null && srcNs != null) key(i, k, srcId, srcNs) {
                val entry = remember(srcNs, srcId) { srcNs.transitionSources.getOrPut(srcId) { MatchedTransitionSourceEntry(srcId) } }
                val ink = barItemInk(g, item, hasGlassBackground(g), dark, accent)
                entry.cornerRadiusDp = BAR_PLATTER_HEIGHT / 2f
                entry.iconDrawer = {
                    val d = LocalDensity.current.density
                    Box(Modifier.size(widths[i].dp, BAR_PLATTER_HEIGHT.dp), contentAlignment = Alignment.Center) {
                        if (item.symbol != null) Canvas(Modifier.fillMaxSize()) {
                            drawSymbolInBar(item.symbol, Offset(center.x + symbolShift(item.symbol) * d, center.y), ink, bold)
                        } else BasicText(item.labelText(resources), Modifier.wrapContentSize(unbounded = true),
                            style = barStyle(ink, bold, g.prominent), maxLines = 1)
                    }
                }
                androidx.compose.runtime.DisposableEffect(srcNs, srcId, entry) {
                    srcNs.transitionSources[srcId] = entry
                    onDispose {
                        entry.coordinates = null
                        if (!entry.hidden && srcNs.transitionSources[srcId] === entry) srcNs.transitionSources.remove(srcId)
                    }
                }
                entry
            } else null
        }
    }
    fun hidden(i: Int) = hasGlassBackground(groups[i]) && anchors[i].any { it?.hidden == true } || transitionSources[i].any { it?.hidden == true }
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val h = BAR_PLATTER_HEIGHT
    fun rect(i: Int): Rect = glassRect(platters[i].flex.value, widths[i] * density, h * density, GLOW_ROOM * density, density)
        .translate(Offset(lefts[i] * density, 0f))
    Box(modifier.size(total.dp, h.dp)) {
        var layer = Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).offset((-GLOW_ROOM).dp, (-GLOW_ROOM).dp)
            .requiredSize((total + 2 * GLOW_ROOM).dp, (h + 2 * GLOW_ROOM).dp).onGloballyPositioned { own = it }
        platters.forEachIndexed { i, p ->
            if (hasGlassBackground(groups[i])) {
                layer = layer.graphicsLayer {
                    val g = p.glow.value; val f = p.flex.value
                    renderEffect = if (!g.visible) null else rect(i).let { r ->
                        p.effect.effect(g, p.press, minOf(widths[i], h).toDouble(), r, h * density / 2f, r.left to r.top,
                            (density * f.scaleX.toFloat()) to (density * f.scaleY.toFloat()), f.scaleX.toFloat() to f.scaleY.toFloat(),
                            littleGain = GlassGlowSpec.littleGain(dark, if (groups[i].prominent) accent else null))
                    }
                }
            }
        }
        Box(layer.drawBehind {
            val radius = h * density / 2f
            val rim = if (occlusionHost?.isSheetOccluded == true) 0f else 1f
            if (!allHaveGlass || groups.indices.any { hidden(it) }) {
                groups.forEachIndexed { i, group ->
                    if (hidden(i) || !hasGlassBackground(group)) return@forEachIndexed
                    val f = platters[i].flex.value
                    val r = if (group.prominent || plainRenderer == null) renderer else plainRenderer
                    drawPresentedGlass(backdrop, own, r, rect(i), radius, scaleX = f.scaleX.toFloat(), scaleY = f.scaleY.toFloat(), rimLight = rim)
                }
            } else if (groups.size <= 2) {
                val f = platters[0].flex.value
                val second = platters.getOrNull(1)?.flex?.value
                drawPresentedGlass(backdrop, own, renderer, rect(0), radius,
                    union = second?.let { GlassShapeUnion(rect(1), radius, smoothnessDp = BAR_SMOOTHNESS, scaleX = it.scaleX.toFloat(),
                        scaleY = it.scaleY.toFloat(), tintShape = tintIndex + 1) },
                    scaleX = f.scaleX.toFloat(), scaleY = f.scaleY.toFloat(), rimLight = rim)
            } else {
                groups.forEachIndexed { i, group ->
                    val f = platters[i].flex.value
                    val r = if (group.prominent || plainRenderer == null) renderer else plainRenderer
                    drawPresentedGlass(backdrop, own, r, rect(i), radius, scaleX = f.scaleX.toFloat(), scaleY = f.scaleY.toFloat(), rimLight = rim)
                }
            }
            groups.forEachIndexed { i, group ->
                if (group.prominentDisabled && hasGlassBackground(group) && !hidden(i)) {
                    val r = rect(i)
                    drawRoundRect(prominentDisabledVeil(dark), r.topLeft, r.size, androidx.compose.ui.geometry.CornerRadius(minOf(r.width, r.height) / 2f))
                }
            }
        }) {
            groups.forEachIndexed { i, group ->
                val withGlass = hasGlassBackground(group)
                val inset = insets[i]
                Box(Modifier.offset((GLOW_ROOM + lefts[i]).dp, GLOW_ROOM.dp).requiredSize(widths[i].dp, h.dp).graphicsLayer {
                    val f = platters[i].flex.value
                    alpha = if (hidden(i)) 0f else 1f
                    if (withGlass) {
                        scaleX = f.scaleX.toFloat(); scaleY = f.scaleY.toFloat()
                        translationX = f.driftX.toFloat() * density; translationY = f.driftY.toFloat() * density
                    }
                }) {
                    val alphas = group.items.indices.map { k -> rememberItemAlpha(platters[i].pressed == k) }
                    group.items.forEachIndexed { k, item ->
                        val ink = barItemInk(group, item, withGlass, dark, accent)
                        val w = items[i][k]
                        val x = inset + items[i].take(k).sum() + BAR_ITEM_GAP * k
                        Box(Modifier.offset(x.dp).size(w.dp, h.dp).graphicsLayer { alpha = if (!withGlass && anchors[i][k]?.hidden == true) 0f else alphas[k].value }, contentAlignment = Alignment.Center) {
                            if (item.symbol != null) Canvas(Modifier.fillMaxSize()) {
                                drawSymbolInBar(item.symbol, Offset(center.x + symbolShift(item.symbol) * density, center.y), ink, bold)
                            } else BasicText(item.labelText(resources), Modifier.wrapContentSize(unbounded = true),
                                style = barStyle(ink, bold, group.prominent), maxLines = 1)
                        }
                    }
                }
            }
        }
        if (enabled) groups.forEachIndexed { i, group ->
            val current by rememberUpdatedState(group)
            val withGlass = hasGlassBackground(group)
            val inset = insets[i]
            val rects = items[i].indices.map { k ->
                val x = inset + items[i].take(k).sum() + BAR_ITEM_GAP * k
                Rect(x - inset, 0f, x + items[i][k] + inset, h)
            }
            val platterSources = transitionSources[i].filterNotNull()
            Box(Modifier.offset(lefts[i].dp).size(widths[i].dp, h.dp)
                .then(if (platterSources.isNotEmpty()) Modifier.onGloballyPositioned { coords ->
                    val win = coords.boundsInWindow()
                    platterSources.forEach { it.coordinates = coords; it.lastWindowRect = win }
                } else Modifier)
                .pointerInput(rects, withGlass) {
                awaitEachGesture {
                    val first = awaitFirstDown()
                    first.consume()
                    val p = platters[i]
                    fun pt(o: Offset) = Offset(o.x / density, o.y / density)
                    val down = pt(first.position)
                    val item = rects.indices.minBy { k -> kotlin.math.abs(rects[k].center.x - down.x) - rects[k].width / 2f }
                    if (!current.items[item].enabled) return@awaitEachGesture
                    val reach = rects[item].inflate(ITEM_SLOP)
                    var now = down
                    var up = false
                    if (withGlass) p.touch = GlassFinger(down, now)
                    p.pressed = item
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
                            change.consume()
                            now = pt(change.position)
                            if (!change.pressed) { up = true; break }
                            if (withGlass) p.touch = GlassFinger(down, now)
                            p.pressed = if (reach.contains(now)) item else -1
                        }
                    } finally { p.touch = null; p.pressed = -1 }
                    if (up && reach.contains(now)) current.items[item].onClick()
                }
            }) {
                group.items.forEachIndexed { k, item ->
                    val anchor = anchors[i][k]
                    val menu = item.menu
                    val area = Modifier.offset(rects[k].left.dp).size(rects[k].width.dp, h.dp).then(item.modifier)
                    if (anchor != null && menu != null) {
                        var expanded by remember(anchor) { mutableStateOf(false) }
                        Box(area.blazeMenuButton(anchor) { expanded = true }.semantics(mergeDescendants = true) {
                            contentDescription = item.labelText(resources)
                        })
                        HostedPresentation {
                            GlassBackHandler(expanded) { expanded = false }
                            BlazeMenu(expanded, { expanded = false }, anchor, label = {
                                val shown = if (withGlass) group.items.indices else k..k
                                Box(Modifier.size((if (withGlass) widths[i] else rects[k].width).dp, h.dp)
                                    .then(if (withGlass && group.prominent) Modifier.background(accent, androidx.compose.foundation.shape.CircleShape) else Modifier)) {
                                    for (n in shown) {
                                        val each = group.items[n]
                                        val ink = barItemInk(group, each, withGlass, dark, accent)
                                        Box(Modifier.offset((rects[n].center.x - items[i][n] / 2f - if (withGlass) 0f else rects[k].left).dp).size(items[i][n].dp, h.dp), contentAlignment = Alignment.Center) {
                                            if (each.symbol != null) Canvas(Modifier.fillMaxSize()) {
                                                drawSymbolInBar(each.symbol, Offset(center.x + symbolShift(each.symbol) * density, center.y), ink, bold)
                                            } else BasicText(each.labelText(resources), Modifier.wrapContentSize(unbounded = true),
                                                style = barStyle(ink, bold, group.prominent), maxLines = 1)
                                        }
                                    }
                                }
                            }, actions = menu)
                        }
                    } else Box(area.semantics(mergeDescendants = true) {
                        role = Role.Button; contentDescription = item.labelText(resources); onClick { item.onClick(); true }
                        if (!item.enabled) disabled()
                    })
                }
            }
        }
    }
}

private class BarPlatter(val press: GlassPressProfile, val flex: GlassFlexState, val glow: GlassGlowState) {
    val effect = GlassGlowEffect()
    var touch by mutableStateOf<GlassFinger?>(null)
    var pressed by mutableIntStateOf(-1)
}

@Composable
private fun rememberPlatter(width: Float): BarPlatter {
    val w = width.toDouble(); val h = BAR_PLATTER_HEIGHT.toDouble()
    val press = remember(w) { GlassPressProfile.forSize(w, h) }
    var holder by remember(press) { mutableStateOf<BarPlatter?>(null) }
    val touch = holder?.touch
    fun target(t: GlassFinger) = press.flexTargetForFinger(w, h, true, t.down.x.toDouble(), t.down.y.toDouble(),
        t.now.x.toDouble(), t.now.y.toDouble())
    val flex = rememberGlassFlex(press, touch?.let { target(it) } ?: GlassFlex.IDENTITY, tracking = touch != null)
    val glow = rememberGlassGlow(press) {
        holder?.touch?.let { t ->
            val sx = t.down.x.toDouble(); val sy = t.down.y.toDouble()
            if (t.now == t.down) (sx to sy) to 0.0
            else target(t).let { f ->
                val x = w / 2 + (t.now.x - w / 2 - f.driftX) / f.scaleX
                val y = h / 2 + (t.now.y - h / 2 - f.driftY) / f.scaleY
                (x.coerceIn(0.0, w) to y.coerceIn(0.0, h)) to hypot(x - sx, y - sy)
            }
        }
    }
    return holder ?: BarPlatter(press, flex, glow).also { holder = it }
}

@Composable
private fun rememberItemAlpha(pressed: Boolean): Animatable<Float, *> {
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(pressed) {
        if (pressed) alpha.snapTo(ITEM_PRESSED_ALPHA)
        else alpha.animateTo(1f, tween(ITEM_RELEASE_MS, easing = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)))
    }
    return alpha
}

internal fun DrawScope.drawBarSymbol(symbol: GlassBarSymbol, c: Offset, color: Color, bold: Boolean) {
    val d = density
    fun p(x: Float, y: Float) = Offset(c.x + x * d, c.y + y * d)
    fun stroke(w: Float) = Stroke(w * d, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun path(points: List<Offset>, close: Boolean = false) = Path().apply {
        points.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }
        if (close) close()
    }
    when (symbol) {
        GlassBarSymbol.CHEVRON_BACKWARD -> {
            val s = if (bold) 4.2f else 2.6f
            val hw = ((if (bold) 12.33f else 10.67f) - s) / 2f; val hh = ((if (bold) 20.33f else 18.67f) - s) / 2f
            drawPath(path(listOf(p(hw, -hh), p(-hw, 0f), p(hw, hh))), color, style = stroke(s))
        }
        GlassBarSymbol.SQUARE_AND_ARROW_UP -> {
            val s = if (bold) 3.2f else 2.1f
            val hw = ((if (bold) 20.67f else 19.33f) - s) / 2f
            val top = -4.3f + s / 2f; val bottom = 14f - s / 2f; val r = 3.3f
            val box = Path().apply {
                moveTo(p(-3.9f - s / 2f, top).x, p(0f, top).y)
                lineTo(p(-hw + r, 0f).x, p(0f, top).y)
                quadraticTo(p(-hw, 0f).x, p(0f, top).y, p(-hw, 0f).x, p(0f, top + r).y)
                lineTo(p(-hw, 0f).x, p(0f, bottom - r).y)
                quadraticTo(p(-hw, 0f).x, p(0f, bottom).y, p(-hw + r, 0f).x, p(0f, bottom).y)
                lineTo(p(hw - r, 0f).x, p(0f, bottom).y)
                quadraticTo(p(hw, 0f).x, p(0f, bottom).y, p(hw, 0f).x, p(0f, bottom - r).y)
                lineTo(p(hw, 0f).x, p(0f, top + r).y)
                quadraticTo(p(hw, 0f).x, p(0f, top).y, p(hw - r, 0f).x, p(0f, top).y)
                lineTo(p(3.9f + s / 2f, 0f).x, p(0f, top).y)
            }
            drawPath(box, color, style = Stroke(s * d, cap = StrokeCap.Butt, join = StrokeJoin.Round))
            val tip = -12f + s / 2f
            drawPath(path(listOf(p(0f, 4.1f - s / 2f), p(0f, tip))), color, style = stroke(s))
            drawPath(path(listOf(p(-5f + s / 2f, tip + 3.5f), p(0f, tip), p(5f - s / 2f, tip + 3.5f))), color, style = stroke(s))
        }
        GlassBarSymbol.STAR -> {
            val s = if (bold) 3.1f else 2f
            val outer = ((if (bold) 25.33f else 24.33f) - s) / 1.902f
            val top = if (bold) -12f else -11.33f
            val cy = top + s / 2f + outer
            val points = List(10) { i ->
                val a = -PI / 2 + i * PI / 5
                val r = if (i % 2 == 0) outer else outer * 0.46f
                p((r * cos(a)).toFloat(), cy + (r * sin(a)).toFloat())
            }
            drawPath(path(points, close = true), color, style = stroke(s))
        }
        GlassBarSymbol.XMARK -> {
            val s = if (bold) 4.4f else 2.8f
            val h = ((if (bold) 18.33f else 17f) - s) / 2f
            drawLine(color, p(-h, -h), p(h, h), s * d, StrokeCap.Round)
            drawLine(color, p(h, -h), p(-h, h), s * d, StrokeCap.Round)
        }
        GlassBarSymbol.SIDEBAR_LEFT -> {
            val s = if (bold) 2.6f else 1.8f
            val hw = (23.67f - s) / 2f; val hh = (18f - s) / 2f
            drawRoundRect(color, p(-hw, -hh), Size(2 * hw * d, 2 * hh * d), CornerRadius(4f * d), style = Stroke(s * d))
            val split = -hw + 8.5f
            drawLine(color, p(split, -hh), p(split, hh), s * d)
            for (k in 0..2) drawLine(color, p(-hw + 2.6f, -hh + 3f + 2.6f * k), p(split - 2.6f, -hh + 3f + 2.6f * k),
                (s * 0.8f) * d, StrokeCap.Round)
        }
        GlassBarSymbol.MAGNIFYINGGLASS -> {
            val s = if (bold) 3f else 2f
            val box = 17.33f
            val ring = 14.5f
            val o = -(box - ring) / 2f
            drawCircle(color, (ring - s) / 2f * d, p(o, o), style = Stroke(s * d))
            val k = 0.70710677f; val a = o + ring / 2f * k; val handle = if (bold) 4.3f else 2.8f
            drawLine(color, p(a, a), p(box / 2f - handle / 2f, box / 2f - handle / 2f), handle * d, StrokeCap.Round)
        }
    }
}
