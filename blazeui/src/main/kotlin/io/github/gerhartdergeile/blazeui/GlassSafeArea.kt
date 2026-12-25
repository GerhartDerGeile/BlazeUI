package io.github.gerhartdergeile.blazeui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/**
 * Protects [content] from system bars, display cutouts and the keyboard along the selected [edges]. The content's
 * constraints are the usable size after consuming the remaining insets, not the full window size. A preceding layout
 * that already consumed an inset through Compose is not padded a second time. Leading and trailing are logical edges.
 *
 * Neither [background] nor [modifier] changes ancestor constraints; this does not add clearance for Blaze navigation,
 * toolbars or sheets that own their own layout.
 */
@Composable
fun BlazeSafeArea(
    modifier: Modifier = Modifier,
    edges: Set<BlazeScrollEdge> = BlazeScrollEdge.entries.toSet(),
    background: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable BoxWithConstraintsScope.() -> Unit,
) {
    val drawingInsets = WindowInsets.safeDrawing
    val insets = remember(drawingInsets, edges) { glassSafeAreaInsets(drawingInsets, edges) }
    Box(modifier, propagateMinConstraints = true) {
        if (background != null) {
            Box(Modifier.matchParentSize(), propagateMinConstraints = true, content = background)
        }
        BoxWithConstraints(Modifier.windowInsetsPadding(insets), content = content)
    }
}

internal fun glassSafeAreaInsets(insets: WindowInsets, edges: Set<BlazeScrollEdge>): WindowInsets {
    if (edges.size == BlazeScrollEdge.entries.size) return insets
    if (edges.isEmpty()) return WindowInsets(0, 0, 0, 0)
    val sides = edges.map { edge ->
        when (edge) {
            BlazeScrollEdge.Top -> WindowInsetsSides.Top
            BlazeScrollEdge.Bottom -> WindowInsetsSides.Bottom
            BlazeScrollEdge.Leading -> WindowInsetsSides.Start
            BlazeScrollEdge.Trailing -> WindowInsetsSides.End
        }
    }.reduce { a, b -> a + b }
    return insets.only(sides)
}
