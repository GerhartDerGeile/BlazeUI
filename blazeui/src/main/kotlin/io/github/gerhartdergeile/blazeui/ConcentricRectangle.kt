
package io.github.gerhartdergeile.blazeui

import android.view.RoundedCorner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.node.invalidateMeasurement
import androidx.compose.ui.node.invalidatePlacement
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireLayoutDirection
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Corner rounding style for [BlazeConcentricRectangle], matching SwiftUI's `Edge.Corner.Style`. */
@Immutable
sealed class BlazeCornerStyle {
    /** `.concentric`: radius equals `max(0, containerRadius - max(insetX, insetY))`. */
    data object Concentric : BlazeCornerStyle()

    /** `.concentric(minimum)`: concentric radius clamped below by [minimum]. */
    data class ConcentricMinimum(val minimum: Dp) : BlazeCornerStyle()

    /** `.fixed(_)`: fixed corner radius independent of the enclosing container. */
    data class Fixed(val radius: Dp) : BlazeCornerStyle()

    companion object {
        /** SwiftUI's `.concentric`. */
        val concentric: BlazeCornerStyle get() = Concentric

        /** SwiftUI's `.concentric(minimum)`. */
        fun concentric(minimum: Dp = 0.dp): BlazeCornerStyle =
            if (minimum <= 0.dp) Concentric else ConcentricMinimum(minimum)

        /** SwiftUI's `.fixed(_)`. */
        fun fixed(radius: Dp): BlazeCornerStyle = Fixed(radius.coerceAtLeast(0.dp))
    }
}

/** Edges of a container, matching SwiftUI's `Edge` / `Edge.Set` used by [containerCornerOffset]. */
enum class BlazeEdge {
    Top, Bottom, Leading, Trailing;

    companion object {
        val All: Set<BlazeEdge> = setOf(Top, Bottom, Leading, Trailing)
        val Horizontal: Set<BlazeEdge> = setOf(Leading, Trailing)
        val Vertical: Set<BlazeEdge> = setOf(Top, Bottom)
    }
}

/** Which corners of a [BlazeConcentricRectangle] are forced to share a single maximum radius. */
enum class BlazeConcentricUniformGroup {
    None, All, TopBottom, LeadingTrailing, Top, Bottom, Leading, Trailing,
}

/** Physical corner radii (px) of an enclosing container (top-left, top-right, bottom-left, bottom-right). */
@Immutable
data class BlazeContainerCornerRadii(
    val topLeft: Float = 0f,
    val topRight: Float = 0f,
    val bottomLeft: Float = 0f,
    val bottomRight: Float = 0f,
) {
    companion object {
        val Zero = BlazeContainerCornerRadii()
        fun uniform(radiusPx: Float): BlazeContainerCornerRadii {
            val r = radiusPx.coerceAtLeast(0f)
            return BlazeContainerCornerRadii(r, r, r, r)
        }
    }
}

/** Physical edge distances (px) from an enclosing container's edges to a child view. */
@Immutable
data class BlazeContainerEdgeInsets(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 0f,
    val bottom: Float = 0f,
) {
    companion object {
        val Zero = BlazeContainerEdgeInsets()
        fun uniform(insetPx: Float): BlazeContainerEdgeInsets {
            val d = insetPx.coerceAtLeast(0f)
            return BlazeContainerEdgeInsets(d, d, d, d)
        }
    }
}

/** Container geometry propagated via [LocalBlazeContainerShape] (bounds in root coordinates + physical corner radii in px). */
@Immutable
data class BlazeContainerShapeInfo(
    val boundsInRoot: Rect = Rect.Zero,
    val cornerRadiiPx: BlazeContainerCornerRadii = BlazeContainerCornerRadii.Zero,
)

/**
 * Enclosing container corner radii & bounds set by [BlazeContainerShape], read automatically by
 * [rememberBlazeConcentricRectangle] and as a fallback by [Modifier.containerCornerOffset] / [Modifier.concentricClip].
 */
val LocalBlazeContainerShape = compositionLocalOf<BlazeContainerShapeInfo?> { null }

internal fun resolveConcentricCornerRadiiPx(
    size: Size,
    layoutDirection: LayoutDirection,
    density: Density,
    topLeadingStyle: BlazeCornerStyle,
    topTrailingStyle: BlazeCornerStyle,
    bottomLeadingStyle: BlazeCornerStyle,
    bottomTrailingStyle: BlazeCornerStyle,
    uniformGroup: BlazeConcentricUniformGroup,
    containerRadii: BlazeContainerCornerRadii,
    insets: BlazeContainerEdgeInsets,
): BlazeContainerCornerRadii {
    val limit = (minOf(size.width, size.height) / 2f).coerceAtLeast(0f)
    if (limit <= 0f) return BlazeContainerCornerRadii.Zero

    val isLtr = layoutDirection == LayoutDirection.Ltr
    val tlStyle = if (isLtr) topLeadingStyle else topTrailingStyle
    val trStyle = if (isLtr) topTrailingStyle else topLeadingStyle
    val blStyle = if (isLtr) bottomLeadingStyle else bottomTrailingStyle
    val brStyle = if (isLtr) bottomTrailingStyle else bottomLeadingStyle

    fun solve(style: BlazeCornerStyle, containerR: Float, dx: Float, dy: Float): Float = when (style) {
        BlazeCornerStyle.Concentric ->
            (containerR - maxOf(dx.coerceAtLeast(0f), dy.coerceAtLeast(0f))).coerceAtLeast(0f)
        is BlazeCornerStyle.ConcentricMinimum -> {
            val minPx = with(density) { style.minimum.toPx() }.coerceAtLeast(0f)
            maxOf(minPx, containerR - maxOf(dx.coerceAtLeast(0f), dy.coerceAtLeast(0f)))
        }
        is BlazeCornerStyle.Fixed ->
            with(density) { style.radius.toPx() }.coerceAtLeast(0f)
    }

    var tl = solve(tlStyle, containerRadii.topLeft, insets.left, insets.top)
    var tr = solve(trStyle, containerRadii.topRight, insets.right, insets.top)
    var bl = solve(blStyle, containerRadii.bottomLeft, insets.left, insets.bottom)
    var br = solve(brStyle, containerRadii.bottomRight, insets.right, insets.bottom)

    when (uniformGroup) {
        BlazeConcentricUniformGroup.None -> Unit
        BlazeConcentricUniformGroup.All -> {
            val m = maxOf(tl, tr, bl, br)
            tl = m; tr = m; bl = m; br = m
        }
        BlazeConcentricUniformGroup.TopBottom -> {
            val t = maxOf(tl, tr); val b = maxOf(bl, br)
            tl = t; tr = t; bl = b; br = b
        }
        BlazeConcentricUniformGroup.LeadingTrailing -> {
            val l = maxOf(tl, bl); val r = maxOf(tr, br)
            tl = l; bl = l; tr = r; br = r
        }
        BlazeConcentricUniformGroup.Top -> {
            val t = maxOf(tl, tr); tl = t; tr = t
        }
        BlazeConcentricUniformGroup.Bottom -> {
            val b = maxOf(bl, br); bl = b; br = b
        }
        BlazeConcentricUniformGroup.Leading -> {
            if (isLtr) {
                val l = maxOf(tl, bl); tl = l; bl = l
            } else {
                val r = maxOf(tr, br); tr = r; br = r
            }
        }
        BlazeConcentricUniformGroup.Trailing -> {
            if (isLtr) {
                val r = maxOf(tr, br); tr = r; br = r
            } else {
                val l = maxOf(tl, bl); tl = l; bl = l
            }
        }
    }

    return BlazeContainerCornerRadii(
        topLeft = tl.coerceIn(0f, limit),
        topRight = tr.coerceIn(0f, limit),
        bottomLeft = bl.coerceIn(0f, limit),
        bottomRight = br.coerceIn(0f, limit),
    )
}

internal fun extractShapeCornerRadiiPx(
    shape: Shape,
    size: Size,
    layoutDirection: LayoutDirection,
    density: Density,
): BlazeContainerCornerRadii {
    if (size.width <= 0f || size.height <= 0f) return BlazeContainerCornerRadii.Zero
    if (shape is BlazeConcentricRectangle) return shape.resolveRadiiPx(size, layoutDirection, density)
    return when (val outline = shape.createOutline(size, layoutDirection, density)) {
        is Outline.Rectangle -> BlazeContainerCornerRadii.Zero
        is Outline.Rounded -> {
            val rr = outline.roundRect
            val limit = minOf(rr.width, rr.height) / 2f
            BlazeContainerCornerRadii(
                topLeft = minOf(rr.topLeftCornerRadius.x, rr.topLeftCornerRadius.y).coerceIn(0f, limit),
                topRight = minOf(rr.topRightCornerRadius.x, rr.topRightCornerRadius.y).coerceIn(0f, limit),
                bottomLeft = minOf(rr.bottomLeftCornerRadius.x, rr.bottomLeftCornerRadius.y).coerceIn(0f, limit),
                bottomRight = minOf(rr.bottomRightCornerRadius.x, rr.bottomRightCornerRadius.y).coerceIn(0f, limit),
            )
        }
        is Outline.Generic -> BlazeContainerCornerRadii.Zero
    }
}

internal fun computeEdgeInsetsPx(containerBounds: Rect, childBounds: Rect): BlazeContainerEdgeInsets =
    BlazeContainerEdgeInsets(
        left = (childBounds.left - containerBounds.left).coerceAtLeast(0f),
        top = (childBounds.top - containerBounds.top).coerceAtLeast(0f),
        right = (containerBounds.right - childBounds.right).coerceAtLeast(0f),
        bottom = (containerBounds.bottom - childBounds.bottom).coerceAtLeast(0f),
    )

internal fun computeContainerCornerOffsetInsetsPx(
    containerBounds: Rect,
    containerRadii: BlazeContainerCornerRadii,
    childBounds: Rect,
    edges: Set<BlazeEdge>,
    layoutDirection: LayoutDirection,
): BlazeContainerEdgeInsets {
    if (containerBounds.isEmpty || childBounds.isEmpty || edges.isEmpty()) return BlazeContainerEdgeInsets.Zero

    fun circleClearance(r: Float, perpDist: Float): Float {
        if (r <= 0f || perpDist >= r) return 0f
        val d = perpDist.coerceAtLeast(0f)
        val rem = r - d
        return (r - sqrt((r * r - rem * rem).coerceAtLeast(0f))).coerceAtLeast(0f)
    }

    val tlR = containerRadii.topLeft
    val tlW = if (tlR > 0f && childBounds.top < containerBounds.top + tlR && childBounds.left < containerBounds.left + tlR) {
        val curveX = circleClearance(tlR, childBounds.top - containerBounds.top)
        (containerBounds.left + curveX - childBounds.left).coerceAtLeast(0f)
    } else 0f
    val tlH = if (tlR > 0f && childBounds.left < containerBounds.left + tlR && childBounds.top < containerBounds.top + tlR) {
        val curveY = circleClearance(tlR, childBounds.left - containerBounds.left)
        (containerBounds.top + curveY - childBounds.top).coerceAtLeast(0f)
    } else 0f

    val trR = containerRadii.topRight
    val trW = if (trR > 0f && childBounds.top < containerBounds.top + trR && childBounds.right > containerBounds.right - trR) {
        val curveX = circleClearance(trR, childBounds.top - containerBounds.top)
        (childBounds.right - (containerBounds.right - curveX)).coerceAtLeast(0f)
    } else 0f
    val trH = if (trR > 0f && childBounds.right > containerBounds.right - trR && childBounds.top < containerBounds.top + trR) {
        val curveY = circleClearance(trR, containerBounds.right - childBounds.right)
        (containerBounds.top + curveY - childBounds.top).coerceAtLeast(0f)
    } else 0f

    val blR = containerRadii.bottomLeft
    val blW = if (blR > 0f && childBounds.bottom > containerBounds.bottom - blR && childBounds.left < containerBounds.left + blR) {
        val curveX = circleClearance(blR, containerBounds.bottom - childBounds.bottom)
        (containerBounds.left + curveX - childBounds.left).coerceAtLeast(0f)
    } else 0f
    val blH = if (blR > 0f && childBounds.left < containerBounds.left + blR && childBounds.bottom > containerBounds.bottom - blR) {
        val curveY = circleClearance(blR, childBounds.left - containerBounds.left)
        (childBounds.bottom - (containerBounds.bottom - curveY)).coerceAtLeast(0f)
    } else 0f

    val brR = containerRadii.bottomRight
    val brW = if (brR > 0f && childBounds.bottom > containerBounds.bottom - brR && childBounds.right > containerBounds.right - brR) {
        val curveX = circleClearance(brR, containerBounds.bottom - childBounds.bottom)
        (childBounds.right - (containerBounds.right - curveX)).coerceAtLeast(0f)
    } else 0f
    val brH = if (brR > 0f && childBounds.right > containerBounds.right - brR && childBounds.bottom > containerBounds.bottom - brR) {
        val curveY = circleClearance(brR, containerBounds.right - childBounds.right)
        (childBounds.bottom - (containerBounds.bottom - curveY)).coerceAtLeast(0f)
    } else 0f

    val isLtr = layoutDirection == LayoutDirection.Ltr
    val leftEdge = if (isLtr) BlazeEdge.Leading else BlazeEdge.Trailing
    val rightEdge = if (isLtr) BlazeEdge.Trailing else BlazeEdge.Leading

    return BlazeContainerEdgeInsets(
        left = if (leftEdge in edges) maxOf(tlW, blW) else 0f,
        top = if (BlazeEdge.Top in edges) maxOf(tlH, trH) else 0f,
        right = if (rightEdge in edges) maxOf(trW, brW) else 0f,
        bottom = if (BlazeEdge.Bottom in edges) maxOf(blH, brH) else 0f,
    )
}

/**
 * A rectangular shape whose corners automatically stay concentric with its enclosing container's shape (or the device
 * display corners), matching SwiftUI's `ConcentricRectangle`.
 *
 * Implements Compose [Shape] and produces `Outline.Rounded` (or `Outline.Rectangle` when all radii are 0), so it works
 * seamlessly with `Modifier.clip(...)`, `Modifier.background(...)`, `Modifier.border(...)`, and [Modifier.glassEffect]
 * (taking the fast continuous-corner shader path whenever left and right radii match).
 *
 * For automatic container-radius resolution from [LocalBlazeContainerShape] or the device's display corners, use
 * [rememberBlazeConcentricRectangle] or [Modifier.concentricClip].
 */
@ConsistentCopyVisibility
@Immutable
data class BlazeConcentricRectangle internal constructor(
    val topLeadingCorner: BlazeCornerStyle,
    val topTrailingCorner: BlazeCornerStyle,
    val bottomLeadingCorner: BlazeCornerStyle,
    val bottomTrailingCorner: BlazeCornerStyle,
    val uniformGroup: BlazeConcentricUniformGroup = BlazeConcentricUniformGroup.None,
    val containerRadiiPx: BlazeContainerCornerRadii = BlazeContainerCornerRadii.Zero,
    val containerInsetsPx: BlazeContainerEdgeInsets = BlazeContainerEdgeInsets.Zero,
    private val containerRadiusDp: Dp? = null,
    private val insetDp: Dp? = null,
) : Shape {
    constructor() : this(
        topLeadingCorner = BlazeCornerStyle.Concentric,
        topTrailingCorner = BlazeCornerStyle.Concentric,
        bottomLeadingCorner = BlazeCornerStyle.Concentric,
        bottomTrailingCorner = BlazeCornerStyle.Concentric,
        uniformGroup = BlazeConcentricUniformGroup.None,
    )

    constructor(
        corners: BlazeCornerStyle,
        isUniform: Boolean = false,
    ) : this(
        topLeadingCorner = corners,
        topTrailingCorner = corners,
        bottomLeadingCorner = corners,
        bottomTrailingCorner = corners,
        uniformGroup = if (isUniform) BlazeConcentricUniformGroup.All else BlazeConcentricUniformGroup.None,
    )

    constructor(
        topLeadingCorner: BlazeCornerStyle,
        topTrailingCorner: BlazeCornerStyle,
        bottomLeadingCorner: BlazeCornerStyle,
        bottomTrailingCorner: BlazeCornerStyle,
    ) : this(
        topLeadingCorner = topLeadingCorner,
        topTrailingCorner = topTrailingCorner,
        bottomLeadingCorner = bottomLeadingCorner,
        bottomTrailingCorner = bottomTrailingCorner,
        uniformGroup = BlazeConcentricUniformGroup.None,
    )

    internal val followsContainer: Boolean
        get() = containerRadiusDp == null && insetDp == null &&
            containerRadiiPx == BlazeContainerCornerRadii.Zero && containerInsetsPx == BlazeContainerEdgeInsets.Zero

    /** Returns a copy resolved against an explicit uniform [containerRadius] and [inset] in [Dp]. */
    fun withContainer(containerRadius: Dp, inset: Dp = 0.dp): BlazeConcentricRectangle = copy(
        containerRadiusDp = containerRadius.coerceAtLeast(0.dp),
        insetDp = inset.coerceAtLeast(0.dp),
    )

    /** Returns a copy resolved against explicit per-corner [containerRadiiPx] and per-edge [containerInsetsPx] (px). */
    fun resolved(
        containerRadiiPx: BlazeContainerCornerRadii,
        containerInsetsPx: BlazeContainerEdgeInsets = BlazeContainerEdgeInsets.Zero,
    ): BlazeConcentricRectangle = copy(
        containerRadiiPx = containerRadiiPx,
        containerInsetsPx = containerInsetsPx,
        containerRadiusDp = null,
        insetDp = null,
    )

    internal fun resolveRadiiPx(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): BlazeContainerCornerRadii {
        val radii = containerRadiusDp?.let { BlazeContainerCornerRadii.uniform(with(density) { it.toPx() }) } ?: containerRadiiPx
        val insets = insetDp?.let { BlazeContainerEdgeInsets.uniform(with(density) { it.toPx() }) } ?: containerInsetsPx
        return resolveConcentricCornerRadiiPx(
            size = size,
            layoutDirection = layoutDirection,
            density = density,
            topLeadingStyle = topLeadingCorner,
            topTrailingStyle = topTrailingCorner,
            bottomLeadingStyle = bottomLeadingCorner,
            bottomTrailingStyle = bottomTrailingCorner,
            uniformGroup = uniformGroup,
            containerRadii = radii,
            insets = insets,
        )
    }

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val resolved = resolveRadiiPx(size, layoutDirection, density)
        val rect = Rect(Offset.Zero, size)
        if (resolved.topLeft <= 0f && resolved.topRight <= 0f &&
            resolved.bottomLeft <= 0f && resolved.bottomRight <= 0f
        ) {
            return Outline.Rectangle(rect)
        }
        if (resolved.topLeft == resolved.topRight &&
            resolved.topRight == resolved.bottomLeft &&
            resolved.bottomLeft == resolved.bottomRight
        ) {
            return Outline.Rounded(RoundRect(rect, CornerRadius(resolved.topLeft)))
        }
        return Outline.Rounded(
            RoundRect(
                rect = rect,
                topLeft = CornerRadius(resolved.topLeft),
                topRight = CornerRadius(resolved.topRight),
                bottomRight = CornerRadius(resolved.bottomRight),
                bottomLeft = CornerRadius(resolved.bottomLeft),
            ),
        )
    }

    companion object {
        /** SwiftUI's `ConcentricRectangle(uniformTopCorners:uniformBottomCorners)`. */
        fun uniformTopBottom(
            uniformTopCorners: BlazeCornerStyle = BlazeCornerStyle.Concentric,
            uniformBottomCorners: BlazeCornerStyle = BlazeCornerStyle.Concentric,
        ): BlazeConcentricRectangle = BlazeConcentricRectangle(
            topLeadingCorner = uniformTopCorners,
            topTrailingCorner = uniformTopCorners,
            bottomLeadingCorner = uniformBottomCorners,
            bottomTrailingCorner = uniformBottomCorners,
            uniformGroup = BlazeConcentricUniformGroup.TopBottom,
        )

        /** SwiftUI's `ConcentricRectangle(uniformLeadingCorners:uniformTrailingCorners)`. */
        fun uniformLeadingTrailing(
            uniformLeadingCorners: BlazeCornerStyle = BlazeCornerStyle.Concentric,
            uniformTrailingCorners: BlazeCornerStyle = BlazeCornerStyle.Concentric,
        ): BlazeConcentricRectangle = BlazeConcentricRectangle(
            topLeadingCorner = uniformLeadingCorners,
            topTrailingCorner = uniformTrailingCorners,
            bottomLeadingCorner = uniformLeadingCorners,
            bottomTrailingCorner = uniformTrailingCorners,
            uniformGroup = BlazeConcentricUniformGroup.LeadingTrailing,
        )

        /** SwiftUI's `ConcentricRectangle(uniformTopCorners:bottomLeadingCorner:bottomTrailingCorner)`. */
        fun uniformTop(
            uniformTopCorners: BlazeCornerStyle = BlazeCornerStyle.Concentric,
            bottomLeadingCorner: BlazeCornerStyle = BlazeCornerStyle.Concentric,
            bottomTrailingCorner: BlazeCornerStyle = BlazeCornerStyle.Concentric,
        ): BlazeConcentricRectangle = BlazeConcentricRectangle(
            topLeadingCorner = uniformTopCorners,
            topTrailingCorner = uniformTopCorners,
            bottomLeadingCorner = bottomLeadingCorner,
            bottomTrailingCorner = bottomTrailingCorner,
            uniformGroup = BlazeConcentricUniformGroup.Top,
        )

        /** SwiftUI's `ConcentricRectangle(uniformBottomCorners:topLeadingCorner:topTrailingCorner)`. */
        fun uniformBottom(
            uniformBottomCorners: BlazeCornerStyle = BlazeCornerStyle.Concentric,
            topLeadingCorner: BlazeCornerStyle = BlazeCornerStyle.Concentric,
            topTrailingCorner: BlazeCornerStyle = BlazeCornerStyle.Concentric,
        ): BlazeConcentricRectangle = BlazeConcentricRectangle(
            topLeadingCorner = topLeadingCorner,
            topTrailingCorner = topTrailingCorner,
            bottomLeadingCorner = uniformBottomCorners,
            bottomTrailingCorner = uniformBottomCorners,
            uniformGroup = BlazeConcentricUniformGroup.Bottom,
        )

        /** SwiftUI's `ConcentricRectangle(uniformLeadingCorners:topTrailingCorner:bottomTrailingCorner)`. */
        fun uniformLeading(
            uniformLeadingCorners: BlazeCornerStyle = BlazeCornerStyle.Concentric,
            topTrailingCorner: BlazeCornerStyle = BlazeCornerStyle.Concentric,
            bottomTrailingCorner: BlazeCornerStyle = BlazeCornerStyle.Concentric,
        ): BlazeConcentricRectangle = BlazeConcentricRectangle(
            topLeadingCorner = uniformLeadingCorners,
            topTrailingCorner = topTrailingCorner,
            bottomLeadingCorner = uniformLeadingCorners,
            bottomTrailingCorner = bottomTrailingCorner,
            uniformGroup = BlazeConcentricUniformGroup.Leading,
        )

        /** SwiftUI's `ConcentricRectangle(uniformTrailingCorners:topLeadingCorner:bottomLeadingCorner)`. */
        fun uniformTrailing(
            uniformTrailingCorners: BlazeCornerStyle = BlazeCornerStyle.Concentric,
            topLeadingCorner: BlazeCornerStyle = BlazeCornerStyle.Concentric,
            bottomLeadingCorner: BlazeCornerStyle = BlazeCornerStyle.Concentric,
        ): BlazeConcentricRectangle = BlazeConcentricRectangle(
            topLeadingCorner = topLeadingCorner,
            topTrailingCorner = uniformTrailingCorners,
            bottomLeadingCorner = bottomLeadingCorner,
            bottomTrailingCorner = uniformTrailingCorners,
            uniformGroup = BlazeConcentricUniformGroup.Trailing,
        )
    }
}

internal fun readDisplayCornerRadiiPx(
    view: android.view.View,
    density: Density,
    overrideDp: Float?,
): BlazeContainerCornerRadii {
    if (overrideDp != null) {
        return BlazeContainerCornerRadii.uniform(overrideDp.coerceAtLeast(0f) * density.density)
    }
    val insets = view.rootWindowInsets ?: return BlazeContainerCornerRadii.Zero
    return BlazeContainerCornerRadii(
        topLeft = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() ?: 0f,
        topRight = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)?.radius?.toFloat() ?: 0f,
        bottomLeft = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius?.toFloat() ?: 0f,
        bottomRight = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius?.toFloat() ?: 0f,
    )
}

/**
 * Remembers a [BlazeConcentricRectangle] whose container corner radii are automatically read from [LocalBlazeContainerShape]
 * or, when no explicit container is set, from the device display's rounded corners (`WindowInsets.getRoundedCorner` /
 * [LocalDisplayCornerRadius]).
 *
 * Pass the returned [BlazeConcentricRectangle] directly to `Modifier.glassEffect(shape = ...)` or `Modifier.clip(...)`.
 */
@Composable
fun rememberBlazeConcentricRectangle(
    corners: BlazeCornerStyle = BlazeCornerStyle.Concentric,
    isUniform: Boolean = false,
    inset: Dp = 0.dp,
): BlazeConcentricRectangle = rememberBlazeConcentricRectangle(
    shape = BlazeConcentricRectangle(corners = corners, isUniform = isUniform),
    insets = PaddingValues(inset),
)

/**
 * Remembers a [BlazeConcentricRectangle] based on [shape] (any per-corner or uniform-edge configuration) resolved against
 * [LocalBlazeContainerShape] or the device display's rounded corners, with optional per-edge [insets].
 */
@Composable
fun rememberBlazeConcentricRectangle(
    shape: BlazeConcentricRectangle,
    insets: PaddingValues = PaddingValues(0.dp),
): BlazeConcentricRectangle {
    val container = LocalBlazeContainerShape.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val view = LocalView.current
    val overrideDp = LocalDisplayCornerRadius.current
    val containerRadii = container?.cornerRadiiPx ?: readDisplayCornerRadiiPx(view, density, overrideDp)
    val insetsPx = with(density) {
        val startPx = insets.calculateStartPadding(layoutDirection).toPx().coerceAtLeast(0f)
        val endPx = insets.calculateEndPadding(layoutDirection).toPx().coerceAtLeast(0f)
        val isLtr = layoutDirection == LayoutDirection.Ltr
        BlazeContainerEdgeInsets(
            left = if (isLtr) startPx else endPx,
            top = insets.calculateTopPadding().toPx().coerceAtLeast(0f),
            right = if (isLtr) endPx else startPx,
            bottom = insets.calculateBottomPadding().toPx().coerceAtLeast(0f),
        )
    }
    return remember(shape, containerRadii, insetsPx) {
        shape.resolved(containerRadii, insetsPx)
    }
}

/**
 * Declares this container's [shape] for nested [BlazeConcentricRectangle]s, [Modifier.concentricClip], and
 * [Modifier.containerCornerOffset], matching SwiftUI's `.containerShape(_)`.
 *
 * Propagates both the resolved corner radii (including nested [BlazeConcentricRectangle] containers) and this element's
 * window/root bounds down the modifier tree via `TraversableNode`.
 */
fun Modifier.containerShape(shape: Shape): Modifier = this then ContainerShapeElement(shape)

/**
 * Convenience container that applies [Modifier.containerShape] AND provides [LocalBlazeContainerShape] to its
 * composable [content] so [rememberBlazeConcentricRectangle] inside automatically resolves against [shape].
 */
@Composable
fun BlazeContainerShape(
    shape: Shape,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val parentContainer = LocalBlazeContainerShape.current
    val view = LocalView.current
    val overrideDp = LocalDisplayCornerRadius.current
    var info by remember { mutableStateOf(BlazeContainerShapeInfo()) }

    Box(
        modifier = modifier
            .containerShape(shape)
            .onGloballyPositioned { coords ->
                if (!coords.isAttached) return@onGloballyPositioned
                val root = coords.findRootCoordinates()
                val size = Size(coords.size.width.toFloat(), coords.size.height.toFloat())
                val bounds = Rect(root.localPositionOf(coords, Offset.Zero), size)
                val resolvedShape = if (shape is BlazeConcentricRectangle) {
                    val parentBounds = parentContainer?.boundsInRoot
                        ?: Rect(Offset.Zero, Size(root.size.width.toFloat(), root.size.height.toFloat()))
                    val parentRadii = parentContainer?.cornerRadiiPx
                        ?: readDisplayCornerRadiiPx(view, density, overrideDp)
                    shape.resolved(parentRadii, computeEdgeInsetsPx(parentBounds, bounds))
                } else {
                    shape
                }
                val radii = extractShapeCornerRadiiPx(resolvedShape, size, layoutDirection, density)
                val updated = BlazeContainerShapeInfo(bounds, radii)
                if (updated != info) info = updated
            },
    ) {
        CompositionLocalProvider(LocalBlazeContainerShape provides info) {
            content()
        }
    }
}

/**
 * Clips this view to a [BlazeConcentricRectangle] whose corner radii follow the nearest enclosing
 * [Modifier.containerShape] (falling back to [LocalBlazeContainerShape] or the device display's rounded corners),
 * minus this view's actual distance from the container on each edge. The radii are resolved again on every layout,
 * so the clip stays concentric while the view moves or resizes.
 */
fun Modifier.concentricClip(
    shape: BlazeConcentricRectangle = BlazeConcentricRectangle(),
): Modifier = this then ConcentricClipElement(shape)

/**
 * Offsets (or, when [sizeToFit] is `true`, insets and shrinks) this view away from the enclosing container's rounded
 * corners along [edges], matching SwiftUI's `.containerCornerOffset(_:sizeToFit)`.
 *
 * Reads the nearest enclosing [Modifier.containerShape], falling back to [LocalBlazeContainerShape] or the device
 * display's rounded corners.
 */
fun Modifier.containerCornerOffset(
    edges: Set<BlazeEdge> = BlazeEdge.All,
    sizeToFit: Boolean = false,
): Modifier = this then ContainerCornerOffsetElement(edges, sizeToFit)

private data class ContainerShapeElement(val shape: Shape) : ModifierNodeElement<ContainerShapeNode>() {
    override fun create() = ContainerShapeNode(shape)
    override fun update(node: ContainerShapeNode) {
        if (node.shape != shape) {
            node.shape = shape
            node.refresh()
        }
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "containerShape"
        properties["shape"] = shape
    }
}

internal class ContainerShapeNode(var shape: Shape) :
    Modifier.Node(),
    GlobalPositionAwareModifierNode,
    TraversableNode,
    CompositionLocalConsumerModifierNode {

    override val traverseKey: Any get() = TraverseKey

    var boundsInRoot: Rect by mutableStateOf(Rect.Zero)
        private set
    var cornerRadiiPx: BlazeContainerCornerRadii by mutableStateOf(BlazeContainerCornerRadii.Zero)
        private set

    private var lastCoords: LayoutCoordinates? = null

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        lastCoords = coordinates
        refresh()
    }

    fun refresh() {
        val coords = lastCoords?.takeIf { it.isAttached } ?: return
        val density = requireDensity()
        val layoutDirection = requireLayoutDirection()
        val root = coords.findRootCoordinates()
        val size = Size(coords.size.width.toFloat(), coords.size.height.toFloat())
        val ownBounds = Rect(root.localPositionOf(coords, Offset.Zero), size)

        val resolvedShape = if (shape is BlazeConcentricRectangle) {
            val (parentBounds, parentRadii) = resolveEnclosingContainer(root)
            (shape as BlazeConcentricRectangle).resolved(parentRadii, computeEdgeInsetsPx(parentBounds, ownBounds))
        } else {
            shape
        }

        val radii = extractShapeCornerRadiiPx(resolvedShape, size, layoutDirection, density)
        if (ownBounds != boundsInRoot) boundsInRoot = ownBounds
        if (radii != cornerRadiiPx) cornerRadiiPx = radii
    }

    private fun resolveEnclosingContainer(root: LayoutCoordinates): Pair<Rect, BlazeContainerCornerRadii> {
        val ancestor = findNearestAncestor(TraverseKey) as? ContainerShapeNode
        if (ancestor != null && !ancestor.boundsInRoot.isEmpty) {
            return ancestor.boundsInRoot to ancestor.cornerRadiiPx
        }
        val local = currentValueOf(LocalBlazeContainerShape)
        if (local != null && !local.boundsInRoot.isEmpty) {
            return local.boundsInRoot to local.cornerRadiiPx
        }
        val view = currentValueOf(LocalView)
        val overrideDp = currentValueOf(LocalDisplayCornerRadius)
        val rootBounds = Rect(Offset.Zero, Size(root.size.width.toFloat(), root.size.height.toFloat()))
        return rootBounds to readDisplayCornerRadiiPx(view, requireDensity(), overrideDp)
    }

    companion object {
        val TraverseKey = Any()
    }
}

private data class ConcentricClipElement(
    val shape: BlazeConcentricRectangle,
) : ModifierNodeElement<ConcentricClipNode>() {
    override fun create() = ConcentricClipNode(shape)
    override fun update(node: ConcentricClipNode) {
        if (node.shape != shape) {
            node.shape = shape
            node.invalidatePlacement()
        }
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "concentricClip"
        properties["shape"] = shape
    }
}

private class ConcentricClipNode(var shape: BlazeConcentricRectangle) :
    Modifier.Node(),
    LayoutModifierNode,
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {

    private var ownBoundsInRoot: Rect by mutableStateOf(Rect.Zero)
    private var rootSize: Size by mutableStateOf(Size.Zero)

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (!coordinates.isAttached) return
        val root = coordinates.findRootCoordinates()
        val size = Size(coordinates.size.width.toFloat(), coordinates.size.height.toFloat())
        val bounds = Rect(root.localPositionOf(coordinates, Offset.Zero), size)
        val rSize = Size(root.size.width.toFloat(), root.size.height.toFloat())
        if (bounds != ownBoundsInRoot) ownBoundsInRoot = bounds
        if (rSize != rootSize) rootSize = rSize
    }

    private fun resolveActiveShape(): BlazeConcentricRectangle {
        val own = ownBoundsInRoot
        if (own.isEmpty) return shape
        val ancestor = findNearestAncestor(ContainerShapeNode.TraverseKey) as? ContainerShapeNode
        val (containerBounds, containerRadii) = when {
            ancestor != null && !ancestor.boundsInRoot.isEmpty -> ancestor.boundsInRoot to ancestor.cornerRadiiPx
            else -> {
                val local = currentValueOf(LocalBlazeContainerShape)
                if (local != null && !local.boundsInRoot.isEmpty) {
                    local.boundsInRoot to local.cornerRadiiPx
                } else {
                    val view = currentValueOf(LocalView)
                    val overrideDp = currentValueOf(LocalDisplayCornerRadius)
                    Rect(Offset.Zero, rootSize) to readDisplayCornerRadiiPx(view, requireDensity(), overrideDp)
                }
            }
        }
        return shape.resolved(containerRadii, computeEdgeInsetsPx(containerBounds, own))
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            val activeShape = resolveActiveShape()
            placeable.placeWithLayer(0, 0) {
                this.shape = activeShape
                this.clip = true
            }
        }
    }
}

private data class ContainerCornerOffsetElement(
    val edges: Set<BlazeEdge>,
    val sizeToFit: Boolean,
) : ModifierNodeElement<ContainerCornerOffsetNode>() {
    override fun create() = ContainerCornerOffsetNode(edges, sizeToFit)
    override fun update(node: ContainerCornerOffsetNode) {
        if (node.edges != edges || node.sizeToFit != sizeToFit) {
            node.edges = edges
            node.sizeToFit = sizeToFit
            node.invalidateMeasurement()
        }
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "containerCornerOffset"
        properties["edges"] = edges
        properties["sizeToFit"] = sizeToFit
    }
}

private class ContainerCornerOffsetNode(
    var edges: Set<BlazeEdge>,
    var sizeToFit: Boolean,
) : Modifier.Node(),
    LayoutModifierNode,
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {

    private var ownBoundsInRoot: Rect by mutableStateOf(Rect.Zero)
    private var rootSize: Size by mutableStateOf(Size.Zero)

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (!coordinates.isAttached) return
        val root = coordinates.findRootCoordinates()
        val size = Size(coordinates.size.width.toFloat(), coordinates.size.height.toFloat())
        val bounds = Rect(root.localPositionOf(coordinates, Offset.Zero), size)
        val rSize = Size(root.size.width.toFloat(), root.size.height.toFloat())
        val moved = abs(bounds.left - ownBoundsInRoot.left) >= 0.5f ||
            abs(bounds.top - ownBoundsInRoot.top) >= 0.5f ||
            abs(bounds.right - ownBoundsInRoot.right) >= 0.5f ||
            abs(bounds.bottom - ownBoundsInRoot.bottom) >= 0.5f
        if (moved) ownBoundsInRoot = bounds
        if (rSize != rootSize) rootSize = rSize
    }

    private fun resolveCornerInsets(): BlazeContainerEdgeInsets {
        val own = ownBoundsInRoot
        if (own.isEmpty || edges.isEmpty()) return BlazeContainerEdgeInsets.Zero
        val ancestor = findNearestAncestor(ContainerShapeNode.TraverseKey) as? ContainerShapeNode
        val (containerBounds, containerRadii) = when {
            ancestor != null && !ancestor.boundsInRoot.isEmpty -> ancestor.boundsInRoot to ancestor.cornerRadiiPx
            else -> {
                val local = currentValueOf(LocalBlazeContainerShape)
                if (local != null && !local.boundsInRoot.isEmpty) {
                    local.boundsInRoot to local.cornerRadiiPx
                } else {
                    val view = currentValueOf(LocalView)
                    val overrideDp = currentValueOf(LocalDisplayCornerRadius)
                    Rect(Offset.Zero, rootSize) to readDisplayCornerRadiiPx(view, requireDensity(), overrideDp)
                }
            }
        }
        return computeContainerCornerOffsetInsetsPx(
            containerBounds = containerBounds,
            containerRadii = containerRadii,
            childBounds = own,
            edges = edges,
            layoutDirection = requireLayoutDirection(),
        )
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val cornerInsets = resolveCornerInsets()
        val leftPx = cornerInsets.left.roundToInt()
        val topPx = cornerInsets.top.roundToInt()
        val rightPx = cornerInsets.right.roundToInt()
        val bottomPx = cornerInsets.bottom.roundToInt()

        if (!sizeToFit) {
            val placeable = measurable.measure(constraints)
            val dx = leftPx - rightPx
            val dy = topPx - bottomPx
            return layout(placeable.width, placeable.height) {
                placeable.place(dx, dy)
            }
        }

        val horizPx = leftPx + rightPx
        val vertPx = topPx + bottomPx
        val childConstraints = constraints.offset(-horizPx, -vertPx)
        val placeable = measurable.measure(childConstraints)
        val width = (placeable.width + horizPx).coerceIn(constraints.minWidth, constraints.maxWidth)
        val height = (placeable.height + vertPx).coerceIn(constraints.minHeight, constraints.maxHeight)
        return layout(width, height) {
            placeable.place(leftPx, topPx)
        }
    }
}
