package io.github.gerhartdergeile.blazeui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics

@Stable
internal class GlassScrollProbe {
    var offsetPx by mutableStateOf<Float?>(null)
        internal set
}

@Composable
internal fun rememberGlassScrollProbe(): GlassScrollProbe = remember { GlassScrollProbe() }

private val ScrollProbeKey = SemanticsPropertyKey<GlassScrollProbe>("BlazeUIScrollProbe")

private val ScrollProbeBarrierKey = SemanticsPropertyKey<Unit>("BlazeUIScrollProbeBarrier")

internal fun Modifier.glassScrollProbeBarrier(): Modifier = semantics { this[ScrollProbeBarrierKey] = Unit }

@Composable
internal fun Modifier.glassScrollProbe(probe: GlassScrollProbe, active: () -> Boolean = { true }): Modifier {
    val root = LocalView.current as? RootForTest
    val isActive by rememberUpdatedState(active)
    LaunchedEffect(probe, root) {
        if (root == null) return@LaunchedEffect
        val tracker = ScrollProbeTracker()
        var page: SemanticsNode? = null
        var area: SemanticsNode? = null
        var wait = 0
        while (true) {
            withFrameNanos { }
            if (!isActive()) { probe.offsetPx = null; area = null; continue }
            if (area?.layoutInfo?.isAttached != true) {
                area = null
                if (wait-- > 0) continue
                if (page?.layoutInfo?.isAttached != true) page = findPage(root.semanticsOwner.unmergedRootSemanticsNode, probe)
                area = page?.let(::findVerticalScrollArea)
                tracker.reset()
                if (area == null) { wait = 30; probe.offsetPx = null; continue }
            }
            val found = area!!
            val range = found.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
            if (range == null) { area = null; continue }
            val children = found.children
            val ids = IntArray(children.size) { children[it].id }
            val tops = FloatArray(children.size) { children[it].positionInRoot.y }
            probe.offsetPx = tracker.update(range.value(), ids, tops)
        }
    }
    return semantics { this[ScrollProbeKey] = probe }
}

private fun findPage(node: SemanticsNode, probe: GlassScrollProbe): SemanticsNode? {
    if (node.config.getOrNull(ScrollProbeKey) === probe) return node
    for (child in node.children) findPage(child, probe)?.let { return it }
    return null
}

private fun findVerticalScrollArea(node: SemanticsNode): SemanticsNode? {
    for (child in node.children) {
        if (ScrollProbeBarrierKey in child.config) continue
        if (SemanticsProperties.VerticalScrollAxisRange in child.config) return child
        findVerticalScrollArea(child)?.let { return it }
    }
    return null
}

internal class ScrollProbeTracker {
    private var lastValue = Float.NaN
    private var lastIds = IntArray(0)
    private var lastTops = FloatArray(0)
    private var offset = 0f
    private var window = 0

    fun reset() { lastValue = Float.NaN; lastIds = IntArray(0); lastTops = FloatArray(0); offset = 0f; window = 0 }

    fun update(value: Float, ids: IntArray, tops: FloatArray): Float {
        when {
            lastValue.isNaN() -> offset = value
            value <= 0f -> { offset = 0f; window = 0 }
            else -> {
                val changed = value != lastValue
                if (changed) window = 3
                if (window > 0) {
                    val moved = movement(ids, tops)
                    offset = (if (moved != null) offset + moved else value).coerceAtLeast(0f)
                    window--
                }
            }
        }
        lastValue = value
        lastIds = ids
        lastTops = tops
        return offset
    }

    private fun movement(ids: IntArray, tops: FloatArray): Float? {
        val moves = ArrayList<Float>()
        for (i in ids.indices) {
            val j = lastIds.indexOf(ids[i])
            if (j >= 0) moves += lastTops[j] - tops[i]
        }
        if (moves.isEmpty()) return null
        moves.sort()
        return moves[moves.size / 2]
    }
}
