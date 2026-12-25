package io.github.gerhartdergeile.blazeui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.ceil

internal object BackgroundExtensionSpec {
    const val BLUR_RAMP_FRACTION = 0.10f

    const val IOS_VARIABLE_BLUR_RADIUS_DP = 5f

    const val FULL_BLUR_SIGMA_DP = 9.79f

    const val MID_BLUR_SIGMA_DP = 3.2f

    const val MID_MASK_BREAKPOINT = MID_BLUR_SIGMA_DP / FULL_BLUR_SIGMA_DP

    const val SAFE_AREA_SNAP_TOLERANCE_PX = 1.5f

    const val MIN_EXTENSION_PX = 0.5f

    fun blurMask(
        x: Float,
        y: Float,
        contentLeft: Float,
        contentTop: Float,
        contentWidth: Float,
        contentHeight: Float,
    ): Float {
        if (contentWidth <= 0f || contentHeight <= 0f) return 0f
        val dx = maxOf(0f, maxOf(contentLeft - x, x - (contentLeft + contentWidth)))
        val dy = maxOf(0f, maxOf(contentTop - y, y - (contentTop + contentHeight)))
        if (dx <= 0f && dy <= 0f) return 0f
        val rampX = maxOf(1f, contentWidth * BLUR_RAMP_FRACTION)
        val rampY = maxOf(1f, contentHeight * BLUR_RAMP_FRACTION)
        return maxOf(dx / rampX, dy / rampY).coerceIn(0f, 1f)
    }
}

@Immutable
internal data class BackgroundExtensionExtents(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 0f,
    val bottom: Float = 0f,
) {
    val hasAny: Boolean
        get() = left > BackgroundExtensionSpec.MIN_EXTENSION_PX ||
            top > BackgroundExtensionSpec.MIN_EXTENSION_PX ||
            right > BackgroundExtensionSpec.MIN_EXTENSION_PX ||
            bottom > BackgroundExtensionSpec.MIN_EXTENSION_PX

    companion object {
        val Zero = BackgroundExtensionExtents()
    }
}

@Immutable
internal data class BackgroundMirrorTile(
    val gridX: Int,
    val gridY: Int,
    val left: Float,
    val top: Float,
    val flipX: Boolean,
    val flipY: Boolean,
)

internal fun computeAutomaticExtensionExtents(
    boundsInRoot: Rect,
    rootSize: Size,
    safeInsets: BackgroundExtensionExtents,
): BackgroundExtensionExtents {
    if (rootSize.width <= 0f || rootSize.height <= 0f || boundsInRoot.isEmpty) {
        return BackgroundExtensionExtents.Zero
    }
    val tol = BackgroundExtensionSpec.SAFE_AREA_SNAP_TOLERANCE_PX
    val distLeft = boundsInRoot.left.coerceAtLeast(0f)
    val distTop = boundsInRoot.top.coerceAtLeast(0f)
    val distRight = (rootSize.width - boundsInRoot.right).coerceAtLeast(0f)
    val distBottom = (rootSize.height - boundsInRoot.bottom).coerceAtLeast(0f)

    fun edgeExtent(dist: Float, safe: Float): Float =
        if (dist > BackgroundExtensionSpec.MIN_EXTENSION_PX && safe > 0f && dist <= safe + tol) dist else 0f

    return BackgroundExtensionExtents(
        left = edgeExtent(distLeft, safeInsets.left),
        top = edgeExtent(distTop, safeInsets.top),
        right = edgeExtent(distRight, safeInsets.right),
        bottom = edgeExtent(distBottom, safeInsets.bottom),
    )
}

internal fun computeMirrorTiles(
    contentWidth: Float,
    contentHeight: Float,
    extents: BackgroundExtensionExtents,
): List<BackgroundMirrorTile> {
    if (contentWidth <= 0f || contentHeight <= 0f) return emptyList()
    val minIx = if (extents.left > BackgroundExtensionSpec.MIN_EXTENSION_PX) -ceil(extents.left / contentWidth).toInt() else 0
    val maxIx = if (extents.right > BackgroundExtensionSpec.MIN_EXTENSION_PX) ceil(extents.right / contentWidth).toInt() else 0
    val minIy = if (extents.top > BackgroundExtensionSpec.MIN_EXTENSION_PX) -ceil(extents.top / contentHeight).toInt() else 0
    val maxIy = if (extents.bottom > BackgroundExtensionSpec.MIN_EXTENSION_PX) ceil(extents.bottom / contentHeight).toInt() else 0
    val tiles = ArrayList<BackgroundMirrorTile>((maxIx - minIx + 1) * (maxIy - minIy + 1))
    for (iy in minIy..maxIy) {
        for (ix in minIx..maxIx) {
            tiles += BackgroundMirrorTile(
                gridX = ix,
                gridY = iy,
                left = extents.left + ix * contentWidth,
                top = extents.top + iy * contentHeight,
                flipX = (abs(ix) and 1) == 1,
                flipY = (abs(iy) and 1) == 1,
            )
        }
    }
    return tiles
}

private const val BACKGROUND_EXTENSION_AGSL = """
uniform shader content;
uniform float2 contentOrigin;
uniform float2 contentSize;
uniform float2 extSize;
uniform float2 halfSize;
uniform float rampFraction;
uniform float midBreakpoint;

half4 main(float2 p) {
    float dx = max(0.0, max(contentOrigin.x - p.x, p.x - (contentOrigin.x + contentSize.x)));
    float dy = max(0.0, max(contentOrigin.y - p.y, p.y - (contentOrigin.y + contentSize.y)));
    float rampX = max(1.0, contentSize.x * rampFraction);
    float rampY = max(1.0, contentSize.y * rampFraction);
    float m = clamp(max(dx / rampX, dy / rampY), 0.0, 1.0);

    float2 sp = clamp(p, float2(0.5), extSize - 0.5);
    half4 sharp = content.eval(sp);
    if (m <= 0.0001) {
        return sharp;
    }

    float2 hp = clamp(p * 0.5, float2(0.5), halfSize - 0.5);
    half4 midBlur = content.eval(float2(extSize.x + hp.x, hp.y));
    if (m < midBreakpoint) {
        float t = m / max(midBreakpoint, 0.0001);
        return mix(sharp, midBlur, half(t));
    }
    half4 fullBlur = content.eval(float2(extSize.x + hp.x, halfSize.y + hp.y));
    float t = (m - midBreakpoint) / max(1.0 - midBreakpoint, 0.0001);
    return mix(midBlur, fullBlur, half(t));
}
"""

/**
 * Extends this view's content outward beyond its bounds into adjacent safe areas (or [extents]) using mirrored, softly
 * blurred copies, like SwiftUI's `.backgroundExtensionEffect(isEnabled)`.
 *
 * Floating glass bars, sidebars, and headers over the surrounding safe area then sample the seamlessly extended,
 * blurred image through the enclosing [BlazeUI] host with no hard edge cut.
 *
 * When [isEnabled] is `false`, this modifier is a pure no-op.
 * When [extents] is `null` (default, matching SwiftUI), outward extension automatically fills adjacent system safe
 * areas (`WindowInsets.safeDrawing`) and navigation/bar padding (`LocalGlassContentPadding`) without bleeding into
 * sibling content on non-safe-area edges. Pass explicit [extents] to extend under custom sidebars or inspectors.
 */
fun Modifier.backgroundExtensionEffect(
    isEnabled: Boolean = true,
    extents: PaddingValues? = null,
): Modifier {
    if (!isEnabled) return this
    return composed {
        val densityScope = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val safeDrawing = WindowInsets.safeDrawing
        val contentPadding = LocalGlassContentPadding.current
        val backdrop = LocalGlassBackdrop.current

        val contentLayer = rememberGraphicsLayer()
        val mirroredLayer = rememberGraphicsLayer()
        val midBlurLayer = rememberGraphicsLayer()
        val fullBlurLayer = rememberGraphicsLayer()
        val atlasLayer = rememberGraphicsLayer()
        val shader = remember { RuntimeShader(BACKGROUND_EXTENSION_AGSL) }

        val safeInsetsPx = with(densityScope) {
            val padLeft = contentPadding?.calculateStartPadding(layoutDirection)?.toPx() ?: 0f
            val padRight = contentPadding?.calculateEndPadding(layoutDirection)?.toPx() ?: 0f
            val padTop = contentPadding?.calculateTopPadding()?.toPx() ?: 0f
            val padBottom = contentPadding?.calculateBottomPadding()?.toPx() ?: 0f
            val leftPad = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) padLeft else padRight
            val rightPad = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) padRight else padLeft
            BackgroundExtensionExtents(
                left = maxOf(safeDrawing.getLeft(this, layoutDirection).toFloat(), leftPad),
                top = maxOf(safeDrawing.getTop(this).toFloat(), padTop),
                right = maxOf(safeDrawing.getRight(this, layoutDirection).toFloat(), rightPad),
                bottom = maxOf(safeDrawing.getBottom(this).toFloat(), padBottom),
            )
        }

        val explicitExtentsPx = extents?.let { p ->
            with(densityScope) {
                val startPx = p.calculateStartPadding(layoutDirection).toPx().coerceAtLeast(0f)
                val endPx = p.calculateEndPadding(layoutDirection).toPx().coerceAtLeast(0f)
                val isLtr = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr
                BackgroundExtensionExtents(
                    left = if (isLtr) startPx else endPx,
                    top = p.calculateTopPadding().toPx().coerceAtLeast(0f),
                    right = if (isLtr) endPx else startPx,
                    bottom = p.calculateBottomPadding().toPx().coerceAtLeast(0f),
                )
            }
        }

        var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
        val state = remember { BackgroundExtensionDrawState() }

        this
            .onGloballyPositioned { coordinates = it }
            .drawWithContent {
                val w = size.width
                val h = size.height
                if (w < 1f || h < 1f || state.recording) {
                    drawContent()
                    return@drawWithContent
                }

                val activeExtents = explicitExtentsPx ?: run {
                    val own = coordinates?.takeIf { it.isAttached }
                    if (own == null) {
                        BackgroundExtensionExtents.Zero
                    } else {
                        val rootCoords = backdrop?.coordinates?.takeIf { it.isAttached } ?: own.findRootCoordinates()
                        val rootSize = Size(rootCoords.size.width.toFloat(), rootCoords.size.height.toFloat())
                        val topLeft = rootCoords.localPositionOf(own, Offset.Zero)
                        val rectInRoot = Rect(topLeft, Size(w, h))
                        computeAutomaticExtensionExtents(rectInRoot, rootSize, safeInsetsPx)
                    }
                }

                if (!activeExtents.hasAny) {
                    drawContent()
                    return@drawWithContent
                }

                val extW = ceil(w + activeExtents.left + activeExtents.right).toInt().coerceAtLeast(1)
                val extH = ceil(h + activeExtents.top + activeExtents.bottom).toInt().coerceAtLeast(1)
                val halfW = ((extW + 1) / 2).coerceAtLeast(1)
                val halfH = ((extH + 1) / 2).coerceAtLeast(1)
                val explicitDensity = Density(density, fontScale)

                if (state.lastDensity != density) {
                    val midRadius = BackgroundExtensionSpec.MID_BLUR_SIGMA_DP * density * 0.5f
                    val fullRadius = BackgroundExtensionSpec.FULL_BLUR_SIGMA_DP * density * 0.5f
                    midBlurLayer.renderEffect = RenderEffect.createBlurEffect(
                        midRadius, midRadius, Shader.TileMode.CLAMP,
                    ).asComposeRenderEffect()
                    fullBlurLayer.renderEffect = RenderEffect.createBlurEffect(
                        fullRadius, fullRadius, Shader.TileMode.CLAMP,
                    ).asComposeRenderEffect()
                    contentLayer.compositingStrategy = CompositingStrategy.Offscreen
                    state.lastDensity = density
                }

                state.recording = true
                try {
                    recordContent(contentLayer)
                } finally {
                    state.recording = false
                }

                val tiles = computeMirrorTiles(w, h, activeExtents)
                mirroredLayer.record(explicitDensity, layoutDirection, IntSize(extW, extH)) {
                    for (tile in tiles) {
                        withTransform({
                            translate(
                                left = if (tile.flipX) tile.left + w else tile.left,
                                top = if (tile.flipY) tile.top + h else tile.top,
                            )
                            if (tile.flipX || tile.flipY) {
                                scale(
                                    scaleX = if (tile.flipX) -1f else 1f,
                                    scaleY = if (tile.flipY) -1f else 1f,
                                    pivot = Offset.Zero,
                                )
                            }
                        }) {
                            drawLayer(contentLayer)
                        }
                    }
                }

                midBlurLayer.record(explicitDensity, layoutDirection, IntSize(halfW, halfH)) {
                    scale(0.5f, 0.5f, pivot = Offset.Zero) { drawLayer(mirroredLayer) }
                }
                fullBlurLayer.record(explicitDensity, layoutDirection, IntSize(halfW, halfH)) {
                    scale(0.5f, 0.5f, pivot = Offset.Zero) { drawLayer(mirroredLayer) }
                }

                val atlasW = extW + halfW
                val atlasH = maxOf(extH, 2 * halfH)
                atlasLayer.record(explicitDensity, layoutDirection, IntSize(atlasW, atlasH)) {
                    clipRect(0f, 0f, extW.toFloat(), extH.toFloat()) { drawLayer(mirroredLayer) }
                    clipRect(extW.toFloat(), 0f, atlasW.toFloat(), halfH.toFloat()) {
                        translate(extW.toFloat(), 0f) { drawLayer(midBlurLayer) }
                    }
                    clipRect(extW.toFloat(), halfH.toFloat(), atlasW.toFloat(), (2 * halfH).toFloat()) {
                        translate(extW.toFloat(), halfH.toFloat()) { drawLayer(fullBlurLayer) }
                    }
                }

                val geometryKey = listOf(
                    activeExtents.left, activeExtents.top, w, h,
                    extW.toFloat(), extH.toFloat(), halfW.toFloat(), halfH.toFloat(),
                )
                if (state.lastGeometry != geometryKey) {
                    shader.setFloatUniform("contentOrigin", activeExtents.left, activeExtents.top)
                    shader.setFloatUniform("contentSize", w, h)
                    shader.setFloatUniform("extSize", extW.toFloat(), extH.toFloat())
                    shader.setFloatUniform("halfSize", halfW.toFloat(), halfH.toFloat())
                    shader.setFloatUniform("rampFraction", BackgroundExtensionSpec.BLUR_RAMP_FRACTION)
                    shader.setFloatUniform("midBreakpoint", BackgroundExtensionSpec.MID_MASK_BREAKPOINT)
                    atlasLayer.renderEffect = RenderEffect.createRuntimeShaderEffect(
                        shader, "content",
                    ).asComposeRenderEffect()
                    state.lastGeometry = geometryKey
                }

                clipRect(0f, 0f, w, h, clipOp = ClipOp.Difference) {
                    translate(-activeExtents.left, -activeExtents.top) {
                        clipRect(0f, 0f, extW.toFloat(), extH.toFloat()) {
                            drawLayer(atlasLayer)
                        }
                    }
                }
                drawLayer(contentLayer)
            }
    }
}

private class BackgroundExtensionDrawState {
    var recording = false
    var lastDensity = 0f
    var lastGeometry: List<Float>? = null
}
