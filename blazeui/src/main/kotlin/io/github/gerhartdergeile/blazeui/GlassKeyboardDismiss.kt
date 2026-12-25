package io.github.gerhartdergeile.blazeui

import android.os.CancellationSignal
import android.view.View
import android.view.WindowInsetsAnimationControlListener
import android.view.WindowInsetsAnimationController
import android.view.animation.LinearInterpolator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * How scrolling dismisses the keyboard, like SwiftUI's `ScrollDismissesKeyboardMode`. [Interactively]: the keyboard and
 * the bars above it follow the finger once it reaches them, and go away when the finger leaves moving down.
 * [Immediately]: the keyboard goes as soon as the scroll view is dragged. [Never]: scrolling leaves it alone.
 */
enum class BlazeScrollDismissesKeyboardMode { Automatic, Immediately, Interactively, Never }

/**
 * SwiftUI `.scrollDismissesKeyboard(_)` on a [BlazeScrollView] or [BlazeLazyVStack]:
 *
 * ```
 * BlazeScrollView(Modifier.scrollDismissesKeyboard(BlazeScrollDismissesKeyboardMode.Interactively), bottomBar = { … }) { … }
 * ```
 *
 * The scroll host's `bottomBar` counts as the keyboard's accessory, as SwiftUI's `safeAreaBar` does: the keyboard starts
 * to follow when the finger reaches the bar's top edge.
 */
fun Modifier.scrollDismissesKeyboard(mode: BlazeScrollDismissesKeyboardMode): Modifier = this then ScrollDismissesKeyboardElement(mode)

private data class ScrollDismissesKeyboardElement(val mode: BlazeScrollDismissesKeyboardMode) :
    androidx.compose.ui.node.ModifierNodeElement<ScrollDismissesKeyboardNode>() {
    override fun create() = ScrollDismissesKeyboardNode()
    override fun update(node: ScrollDismissesKeyboardNode) = Unit
}

private class ScrollDismissesKeyboardNode : Modifier.Node()

internal fun scrollDismissesKeyboardOf(modifier: Modifier): BlazeScrollDismissesKeyboardMode =
    modifier.foldIn(BlazeScrollDismissesKeyboardMode.Automatic) { acc, e -> (e as? ScrollDismissesKeyboardElement)?.mode ?: acc }

@Composable
internal fun Modifier.interactiveKeyboardDismiss(mode: BlazeScrollDismissesKeyboardMode, accessoryHeightPx: () -> Int): Modifier {
    if (mode != BlazeScrollDismissesKeyboardMode.Interactively && mode != BlazeScrollDismissesKeyboardMode.Immediately) return this
    val view = LocalView.current
    val density = rememberUpdatedState(LocalDensity.current)
    val ime = rememberUpdatedState(WindowInsets.ime)
    val accessory = rememberUpdatedState(accessoryHeightPx)
    val focus = rememberUpdatedState(LocalFocusManager.current)
    val scope = rememberCoroutineScope()
    val tracker = remember(view) { KeyboardTracker(view) }
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return this
        .onGloballyPositioned { coords[0] = it }
        .pointerInput(mode) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val velocity = VelocityTracker().apply { addPointerInputChange(down) }
                val restingIme = ime.value.getBottom(density.value)
                if (restingIme <= 0) return@awaitEachGesture
                val rootHeight = view.rootView.height
                val edge = rootHeight - restingIme - accessory.value()
                var dragged = false
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    velocity.addPointerInputChange(change)
                    if (!change.pressed) break
                    if (mode == BlazeScrollDismissesKeyboardMode.Immediately) {
                        if (!dragged && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                            dragged = true
                            focus.value.clearFocus()
                        }
                        continue
                    }
                    val c = coords[0]?.takeIf { it.isAttached } ?: continue
                    val y = c.localToWindow(change.position).y
                    val below = (y - edge).coerceIn(0f, restingIme.toFloat())
                    if (below > 0f || tracker.active) tracker.track(restingIme - below.toInt())
                }
                if (mode == BlazeScrollDismissesKeyboardMode.Interactively && tracker.active) {
                    val vy = velocity.calculateVelocity().y
                    tracker.release(scope, close = vy > 0f, focus.value)
                }
            }
        }
}

private class KeyboardTracker(private val view: View) {
    private var controller: WindowInsetsAnimationController? = null
    private var cancel: CancellationSignal? = null
    private var pending: Int? = null
    var active = false
        private set

    fun track(bottom: Int) {
        if (android.os.Build.VERSION.SDK_INT < 30) return
        active = true
        pending = bottom
        controller?.let { apply(it, bottom); return }
        if (cancel != null) return
        val signal = CancellationSignal().also { cancel = it }
        view.windowInsetsController?.controlWindowInsetsAnimation(android.view.WindowInsets.Type.ime(), -1,
            LinearInterpolator(), signal, object : WindowInsetsAnimationControlListener {
                override fun onReady(c: WindowInsetsAnimationController, types: Int) {
                    controller = c
                    pending?.let { apply(c, it) }
                }
                override fun onFinished(c: WindowInsetsAnimationController) = reset()
                override fun onCancelled(c: WindowInsetsAnimationController?) = reset()
            })
    }

    private fun apply(c: WindowInsetsAnimationController, bottom: Int) {
        if (!c.isReady) return
        val shown = c.shownStateInsets.bottom
        val hidden = c.hiddenStateInsets.bottom
        val b = bottom.coerceIn(hidden, shown)
        c.setInsetsAndAlpha(android.graphics.Insets.of(0, 0, 0, b), 1f, if (shown == hidden) 1f else (b - hidden).toFloat() / (shown - hidden))
    }

    fun release(scope: CoroutineScope, close: Boolean, focus: FocusManager) {
        val c = controller
        if (c == null || !c.isReady) {
            cancel?.cancel(); reset()
            if (close) focus.clearFocus()
            return
        }
        val target = if (close) c.hiddenStateInsets.bottom else c.shownStateInsets.bottom
        scope.launch {
            val anim = Animatable(c.currentInsets.bottom.toFloat())
            anim.animateTo(target.toFloat(), spring(dampingRatio = 47.118f / (2f * sqrt(SHEET_KEYBOARD_STIFFNESS)),
                stiffness = SHEET_KEYBOARD_STIFFNESS)) { if (c.isReady) apply(c, value.toInt()) }
            if (c.isReady) c.finish(!close)
            if (close) focus.clearFocus()
        }
    }

    private fun reset() { controller = null; cancel = null; pending = null; active = false }
}
