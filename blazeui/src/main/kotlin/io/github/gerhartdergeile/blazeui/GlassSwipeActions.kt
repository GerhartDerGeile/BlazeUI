package io.github.gerhartdergeile.blazeui

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign

internal enum class SwipeButtonKind {
    Inline,
    Capsule,
    Round,
}

internal data class SwipeButtonSize(val kind: SwipeButtonKind, val width: Float, val capsuleHeight: Float) {
    val groupHeight: Float get() = if (kind == SwipeButtonKind.Inline) capsuleHeight else
        capsuleHeight + IosSwipeActions.TITLE_GAP + IosSwipeActions.TITLE_HEIGHT
}

internal data class SwipeButtonPlacement(val centerFromEdge: Float, val width: Float, val scale: Float, val alpha: Float)

internal object IosSwipeActions {
    const val PADDING = 10f
    const val TITLE_GAP = 4f
    const val TITLE_HEIGHT = 15.667f
    const val CAPSULE_MAX = 50f
    const val CAPSULE_MARGIN = 8f
    const val WIDTH = 60f
    const val ROUND_WIDTH = 50f
    const val TITLE_BELOW_FROM = 60f
    const val ROUND_FROM = TITLE_HEIGHT + 62f
    const val INLINE_INSET = 12f
    const val INLINE_IMAGE_PADDING = 4f
    const val INLINE_IMAGE_EXTRA = 3f
    const val INLINE_SYMBOL = 13f

    const val RELEASE_VELOCITY = 50f
    const val RUBBER_BAND_EXPONENT = 0.7f
    const val CONFIRM_FRACTION = 0.525f
    const val CONFIRM_OVER_OPEN = 20f
    const val DESTRUCTIVE_TRAILING_REST = 29f
    const val DESTRUCTIVE_LEADING_REST = 64f
    const val REVEAL_ALPHA_FROM = 0.3f
    const val GROW_MAX = 1.1f
    const val MORPH_MASS = 2f
    const val MORPH_STIFFNESS = 200f
    const val MORPH_DAMPING = 100f
    const val COLLAPSE_STIFFNESS = 427.624f

    const val EDGE_WIDE = 414f
    const val EDGE_MARGIN = 50f
    const val EDGE_MARGIN_375 = 75f
    const val EDGE_MARGIN_WIDE = 90f
    const val EDGE_SPEED = 2500f
    const val EDGE_MIN = 0.66f
    const val EDGE_MAX = 0.8f
    const val EDGE_MIN_WIDE = 0.5f
    const val EDGE_MAX_WIDE = 0.75f

    fun buttonSize(rowHeight: Float, titleWidths: List<Float>, symbolWidths: List<Float>): SwipeButtonSize {
        val h = floor(rowHeight)
        val title = titleWidths.maxOrNull() ?: 0f
        return when {
            h < TITLE_BELOW_FROM -> {
                val width = titleWidths.indices.maxOfOrNull { i ->
                    val symbol = symbolWidths.getOrElse(i) { 0f }
                    2 * INLINE_INSET + titleWidths[i] + if (symbol > 0f) INLINE_IMAGE_EXTRA + symbol + INLINE_IMAGE_PADDING else 0f
                } ?: WIDTH
                SwipeButtonSize(SwipeButtonKind.Inline, width, min(h - CAPSULE_MARGIN, CAPSULE_MAX))
            }
            h >= ROUND_FROM -> SwipeButtonSize(SwipeButtonKind.Round, max(ROUND_WIDTH, title), CAPSULE_MAX)
            else -> SwipeButtonSize(SwipeButtonKind.Capsule, max(WIDTH, title),
                h - CAPSULE_MARGIN - TITLE_HEIGHT - TITLE_GAP)
        }
    }

    fun openWidth(count: Int, buttonWidth: Float): Float = if (count == 0) 0f else PADDING + count * (buttonWidth + PADDING)

    fun confirmDistance(rowWidth: Float, openWidth: Float, destructive: Boolean, trailing: Boolean): Float =
        if (destructive) rowWidth - if (trailing) DESTRUCTIVE_TRAILING_REST else DESTRUCTIVE_LEADING_REST
        else min(max(rowWidth * CONFIRM_FRACTION, openWidth + CONFIRM_OVER_OPEN), rowWidth)

    fun rubberBand(raw: Float, limit: Float): Float {
        val lo = min(limit, 0f)
        val hi = max(limit, 0f)
        return when {
            raw > hi -> hi + (raw - hi).pow(RUBBER_BAND_EXPONENT)
            raw < lo -> lo - (lo - raw).pow(RUBBER_BAND_EXPONENT)
            else -> raw
        }
    }

    fun confirmsAtEdge(raw: Float, confirm: Float, velocity: Float, fingerX: Float, containerWidth: Float,
        trailing: Boolean): Boolean {
        val wide = containerWidth >= EDGE_WIDE
        val margin = when {
            wide -> EDGE_MARGIN_WIDE
            containerWidth == 375f -> EDGE_MARGIN_375
            else -> EDGE_MARGIN
        }
        val nearEdge = if (trailing) fingerX < margin else fingerX > containerWidth - margin
        val f = (abs(velocity) / EDGE_SPEED).coerceIn(if (wide) EDGE_MIN_WIDE else EDGE_MIN, if (wide) EDGE_MAX_WIDE else EDGE_MAX)
        return nearEdge && abs(raw) - abs(confirm) * f > EPSILON
    }

    fun opensOnRelease(offset: Float, velocity: Float, open: Float): Boolean {
        if (open == 0f) return false
        val toward = sign(open)
        return if (abs(velocity) > RELEASE_VELOCITY) velocity * toward > RELEASE_VELOCITY
        else offset * toward > abs(open) / 2f
    }

    fun place(index: Int, count: Int, buttonWidth: Float, shown: Float, fullSwipe: Boolean): SwipeButtonPlacement {
        val open = openWidth(count, buttonWidth)
        val before = index * buttonWidth
        val slot = PADDING * (index + 1) + before
        return when {
            shown <= open -> {
                val end = slot + buttonWidth + PADDING
                val begin = end - buttonWidth + 2 * PADDING
                val p = if (shown >= end) 1f else ((shown - begin) / (buttonWidth - 2 * PADDING)).coerceIn(0f, 1f)
                SwipeButtonPlacement(slot + buttonWidth / 2f, buttonWidth, p, if (p >= REVEAL_ALPHA_FROM) p else 0f)
            }
            fullSwipe -> {
                val extra = shown - open
                if (index == 0) SwipeButtonPlacement(PADDING + (buttonWidth + extra) / 2f, buttonWidth + extra, 1f, 1f)
                else SwipeButtonPlacement(slot + extra + buttonWidth / 2f, buttonWidth, 1f, 1f)
            }
            else -> {
                val r = shown / open
                val grow = min(r, GROW_MAX)
                SwipeButtonPlacement(r * (before + buttonWidth / 2f) + PADDING * (index + 1) * grow, buttonWidth, grow, 1f)
            }
        }
    }

    private const val EPSILON = 1.1920929e-7f
}
