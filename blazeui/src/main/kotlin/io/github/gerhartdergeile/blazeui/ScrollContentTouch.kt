package io.github.gerhartdergeile.blazeui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.findNearestAncestor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.tan

internal interface IosScrollContainer {
    val canScrollX: Boolean
    val canScrollY: Boolean
    val isMoving: Boolean
    val isPanning: Boolean get() = false

    companion object TraverseKey
}

internal sealed interface ContentTouch {
    class Tap(val up: PointerInputChange) : ContentTouch
    class Claimed(val at: PointerInputChange?, val moved: Boolean) : ContentTouch
    data object Gone : ContentTouch
}

private const val TOUCH_DELAY_MS = 150L
private const val SCROLL_HYSTERESIS = 10f
private val SCROLL_CONE = tan(PI / 3).toFloat()

internal suspend fun AwaitPointerEventScope.awaitContentTouch(down: PointerInputChange, container: IosScrollContainer): ContentTouch {
    if (container.isMoving) return ContentTouch.Gone
    val hysteresis = SCROLL_HYSTERESIS * density
    var result: ContentTouch? = null
    var last: PointerInputChange? = null
    withTimeoutOrNull(TOUCH_DELAY_MS) {
        while (result == null) {
            val c = awaitPointerEvent(PointerEventPass.Main).changes.firstOrNull { it.id == down.id }
            if (c == null) { result = ContentTouch.Gone; break }
            last = c
            if (c.changedToUpIgnoreConsumed()) { result = if (c.isConsumed) ContentTouch.Gone else ContentTouch.Tap(c); break }
            val d = c.position - down.position
            when (contentTouchMove(d.x, d.y, hysteresis, container.canScrollY)) {
                ContentTouchMove.Scroll -> { result = ContentTouch.Gone; break }
                ContentTouchMove.Control -> { c.consume(); result = ContentTouch.Claimed(c, moved = true); break }
                ContentTouchMove.Wait -> {}
            }
            if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.id == down.id && it.isConsumed }) {
                result = ContentTouch.Gone
            }
        }
    }
    return result ?: ContentTouch.Claimed(last, moved = false)
}

internal enum class ContentTouchMove { Wait, Scroll, Control }

internal fun uikitPanShouldBegin(dx: Float, dy: Float, canScrollY: Boolean): Boolean =
    contentTouchMove(dx, dy, SCROLL_HYSTERESIS, canScrollY) == ContentTouchMove.Scroll

internal fun contentTouchMove(dx: Float, dy: Float, hysteresis: Float, canScrollY: Boolean): ContentTouchMove {
    if (kotlin.math.hypot(dx, dy) < hysteresis) return ContentTouchMove.Wait
    val along = if (canScrollY) abs(dy) else abs(dx)
    val across = if (canScrollY) abs(dx) else abs(dy)
    if (across <= SCROLL_CONE * along) return ContentTouchMove.Scroll
    return if (across > hysteresis) ContentTouchMove.Control else ContentTouchMove.Wait
}

internal class ScrollContainerLink {
    internal var node: DelegatableNode? = null
    fun container(): IosScrollContainer? {
        val n = node ?: return null
        if (!n.node.isAttached) return null
        return n.findNearestAncestor(IosScrollContainer.TraverseKey) as? IosScrollContainer
    }
}

@Composable
internal fun rememberScrollContainerLink(): ScrollContainerLink = remember { ScrollContainerLink() }

internal fun Modifier.scrollContainerLink(link: ScrollContainerLink): Modifier = this then ScrollContainerLinkElement(link)

private class ScrollContainerLinkElement(val link: ScrollContainerLink) : ModifierNodeElement<ScrollContainerLinkNode>() {
    override fun create() = ScrollContainerLinkNode(link)
    override fun update(node: ScrollContainerLinkNode) {
        if (node.link !== link) { node.link.node = null; node.link = link; link.node = node }
    }
    override fun equals(other: Any?) = other is ScrollContainerLinkElement && other.link === link
    override fun hashCode() = System.identityHashCode(link)
}

private class ScrollContainerLinkNode(var link: ScrollContainerLink) : Modifier.Node() {
    override fun onAttach() { link.node = this }
    override fun onDetach() { if (link.node === this) link.node = null }
}

internal interface IosScrollContainerNode : TraversableNode, IosScrollContainer {
    override val traverseKey: Any get() = IosScrollContainer.TraverseKey
}
