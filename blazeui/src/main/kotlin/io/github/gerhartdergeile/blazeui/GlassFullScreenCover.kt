package io.github.gerhartdergeile.blazeui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize

internal class FullScreenCoverModel(private val onDismiss: () -> Unit) {
    var userDismissed by mutableStateOf(false)
        private set
    private var wasShown = false
    private var reported = false

    fun effective(isPresented: Boolean): Boolean {
        val shown = isPresented && !userDismissed
        if (shown) wasShown = true
        return shown
    }

    fun dismiss() {
        if (!userDismissed) userDismissed = true
    }

    fun resetForPresentation() {
        userDismissed = false
        wasShown = false
        reported = false
    }

    fun closeSettled(effectiveNow: Boolean) {
        if (wasShown && !reported && !effectiveNow) {
            reported = true
            wasShown = false
            onDismiss()
        }
    }
}

internal val FULL_SCREEN_COVER_STIFFNESS = 333.33
internal val FULL_SCREEN_COVER_DAMPING = 36.51

@Composable
private fun FullScreenCoverHosted(isPresented: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val model = remember { FullScreenCoverModel { currentOnDismiss() } }
    LaunchedEffect(isPresented) { if (isPresented) model.resetForPresentation() }
    val effective = model.effective(isPresented)
    val effectiveNow by rememberUpdatedState(effective)
    val fade = remember { GlassFade(FULL_SCREEN_COVER_STIFFNESS, FULL_SCREEN_COVER_DAMPING,
        FULL_SCREEN_COVER_STIFFNESS, FULL_SCREEN_COVER_DAMPING) }
    val clock = rememberPresentationClock(effective, fade::open, fade::close, fade::settled)
    LaunchedEffect(clock.shown) { if (!clock.shown) model.closeSettled(effectiveNow) }
    BlockHostedBackground(clock.shown)
    if (!clock.shown) return
    val actions = remember(model) { PresentationActions { effectiveNow && !model.userDismissed } }
    val dismiss = remember(model) { BlazeDismissAction { model.dismiss() } }
    var size by remember { mutableStateOf(IntSize.Zero) }
    BackHandler(enabled = clock.shown) { model.dismiss() }
    Box(Modifier.fillMaxSize().hideCoveredContent(!effective).onSizeChanged { size = it }.presentationTouch(Unit) { _, _, _ -> }) {
        val progress = fade.value(clock.now).toFloat().coerceIn(0f, 1f)
        Box(Modifier.fillMaxSize().graphicsLayer {
            translationY = (1f - progress) * size.height
        }) {
            CompositionLocalProvider(LocalBlazeDismissAction provides dismiss, LocalPresentationActions provides actions) { content() }
        }
    }
}

/**
 * SwiftUI `.fullScreenCover(isPresented:onDismiss) { … }` on the element that opens it: while [isPresented] is true,
 * [content] covers the whole window and slides up over everything else; [onDismiss] runs once it has slid out. See
 * [BlazeFullScreenCover] for the motion and how the cover is closed from inside.
 */
fun Modifier.fullScreenCover(isPresented: Boolean, onDismiss: () -> Unit = {}, content: @Composable () -> Unit): Modifier = composed {
    val currentPresented by rememberUpdatedState(isPresented)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentContent by rememberUpdatedState(content)
    HostedPresentation { FullScreenCoverHosted(currentPresented, currentOnDismiss, currentContent) }
    this
}

/**
 * SwiftUI `.fullScreenCover(isPresented:onDismiss) { … }` as a composable: while [isPresented] is true, [content]
 * covers the whole window and slides up over everything else; [onDismiss] runs once it has slid out. Inside [content],
 * `LocalBlazeDismissAction.current` closes the cover, as `@Environment(\.dismiss)` does in SwiftUI.
 */
@Composable
fun BlazeFullScreenCover(isPresented: Boolean, onDismiss: () -> Unit = {}, content: @Composable () -> Unit) {
    val currentPresented by rememberUpdatedState(isPresented)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentContent by rememberUpdatedState(content)
    HostedPresentation { FullScreenCoverHosted(currentPresented, currentOnDismiss, currentContent) }
}
