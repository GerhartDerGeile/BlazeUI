package io.github.gerhartdergeile.blazeui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.modifier.modifierLocalConsumer
import androidx.compose.ui.modifier.modifierLocalOf
import androidx.compose.ui.modifier.modifierLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Whether scroll areas inside show their scroll indicator, like SwiftUI's `ScrollIndicatorVisibility`. On the iPhone
 * [Automatic] and [Visible] are the same (the indicator comes while scrolling), [Hidden] and [Never] too (it never comes).
 */
enum class BlazeScrollIndicatorVisibility { Automatic, Visible, Hidden, Never }

/**
 * The scroll indicator of the scroll areas inside, like SwiftUI's `.scrollIndicators(_)`. Without it [BlazeList],
 * [BlazeForm], [BlazeScrollView] and [blazeVerticalScroll] show the indicator while they scroll, as SwiftUI's `List`
 * and `ScrollView` do. As every Compose modifier it reaches what it wraps: on [blazeVerticalScroll] write it before.
 *
 * ```
 * BlazeList(Modifier.scrollIndicators(BlazeScrollIndicatorVisibility.Hidden)) { … }
 * ```
 */
fun Modifier.scrollIndicators(visibility: BlazeScrollIndicatorVisibility): Modifier =
    modifierLocalProvider(ModifierLocalScrollIndicators) { visibility }

/**
 * Flashes the scroll indicator of the scroll areas inside when they appear, like SwiftUI's
 * `.scrollIndicatorsFlash(onAppear)` (UIKit's `flashScrollIndicators`). Only where there is something to scroll.
 */
fun Modifier.scrollIndicatorsFlash(onAppear: Boolean): Modifier =
    modifierLocalProvider(ModifierLocalScrollIndicatorsFlash) { ScrollIndicatorFlash(onAppear, NoTrigger) }

/** Flashes the scroll indicator whenever [trigger] changes, like SwiftUI's `.scrollIndicatorsFlash(trigger)`. */
fun Modifier.scrollIndicatorsFlash(trigger: Any?): Modifier =
    modifierLocalProvider(ModifierLocalScrollIndicatorsFlash) { ScrollIndicatorFlash(false, trigger) }

private object NoTrigger

private class ScrollIndicatorFlash(val onAppear: Boolean, val trigger: Any?)

private val ModifierLocalScrollIndicators = modifierLocalOf { BlazeScrollIndicatorVisibility.Automatic }
private val ModifierLocalScrollIndicatorsFlash = modifierLocalOf<ScrollIndicatorFlash?> { null }

internal class ScrollIndicatorBars(val top: () -> Float, val bottom: () -> Float)

internal val LocalScrollIndicatorBars = compositionLocalOf<ScrollIndicatorBars?> { null }

internal object ScrollIndicatorMetrics {
    const val THICKNESS = 3f

    const val CORNER_RADIUS = THICKNESS * 0.5f

    const val INSET = 3f

    const val MIN_LENGTH = 36f

    const val MIN_LENGTH_BOUNCING = 7f

    const val HIDE_DELAY_MS = 1000L

    const val FADE_OUT_MS = 250

    const val FLASH_FADE_MS = 500
    const val FLASH_HOLD_MS = 1000L

    val EASE_IN_OUT = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

    fun color(dark: Boolean): Color = if (dark) Color(1f, 1f, 1f, 0.5f) else Color(0f, 0f, 0f, 0.35f)

    const val EXPANDED_THICKNESS = 8f

    const val EXPAND_STIFFNESS = 2131.3982f
    const val COLLAPSE_STIFFNESS = 947.2881f

    const val GRAB_PRESS_MS = 100L
    const val GRAB_PRESS_DELAYED_MS = 250L
    const val GRAB_ALLOWABLE_MOVEMENT = 10f

    const val GRAB_DISTANCE = 20f

    const val GRAB_AFTER_FADE_MS = 400L

    const val SCRUB_RUBBER_BAND_RANGE = 0.8f

    const val SCRUB_RELEASE_MAX_PT_PER_MS = 3.0
    const val SCRUB_RELEASE_FACTOR = 0.66

    const val CLICK_DOWN_TRANSPOSITION = 0.5f
    const val CLICK_UP_TRANSPOSITION = 0.4f
}

internal fun shouldPlayClickSound(ringerMode: Int, systemStreamVolume: Int): Boolean =
    ringerMode == AudioManager.RINGER_MODE_NORMAL && systemStreamVolume > 0

internal fun buildClickPcm(transpositionOctaves: Float, sampleRate: Int = 48_000): ShortArray {
    val active = (sampleRate * 0.010f).roundToInt()
    val total = (sampleRate * 0.030f).roundToInt()
    val pitch = 2.0.pow(transpositionOctaves.toDouble())
    val f0 = 1100.0 * pitch
    val attackEnd = 0.0004
    val decayTau = 0.0018
    val fadeOutStart = (active - 1).toDouble() / sampleRate - 0.0005
    val peak = 0.375 * Short.MAX_VALUE
    return ShortArray(total) { i ->
        if (i >= active) return@ShortArray 0
        val t = i.toDouble() / sampleRate
        val attack = if (t < attackEnd) 0.5 * (1.0 - cos(PI * t / attackEnd)) else 1.0
        val fadeOut = if (t > fadeOutStart) ((active - 1 - i).toDouble() / (0.0005 * sampleRate)).coerceIn(0.0, 1.0) else 1.0
        val env = attack * exp(-t / decayTau) * fadeOut
        val wave = sin(2.0 * PI * f0 * t) + 0.35 * sin(2.0 * PI * 2.0 * f0 * t)
        (wave * env * peak / 1.35).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }
}

internal object ScrollIndicatorClickSound {
    private const val SAMPLE_RATE = 48_000
    private var downTrack: AudioTrack? = null
    private var upTrack: AudioTrack? = null

    private fun createTrack(transposition: Float): AudioTrack? {
        val pcm = buildClickPcm(transposition, SAMPLE_RATE)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(SAMPLE_RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val track = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(format)
            .setBufferSizeInBytes(pcm.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        if (track.state == AudioTrack.STATE_UNINITIALIZED) {
            track.release()
            return null
        }
        track.write(pcm, 0, pcm.size)
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            return null
        }
        return track
    }

    @Synchronized
    fun play(context: Context, pressedDown: Boolean) {
        val audio = context.getSystemService(AudioManager::class.java) ?: return
        if (!shouldPlayClickSound(audio.ringerMode, audio.getStreamVolume(AudioManager.STREAM_SYSTEM))) return
        runCatching {
            val track = if (pressedDown) {
                downTrack ?: createTrack(ScrollIndicatorMetrics.CLICK_DOWN_TRANSPOSITION).also { downTrack = it }
            } else {
                upTrack ?: createTrack(ScrollIndicatorMetrics.CLICK_UP_TRANSPOSITION).also { upTrack = it }
            } ?: return
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
            track.reloadStaticData()
            track.play()
        }
    }
}

internal fun scrubOffset(startOffset: Float, translation: Float, viewport: Float, maxOffset: Float, track: Float): Float {
    if (track <= 0f) return startOffset
    val target = startOffset + translation / track * (viewport + maxOffset)
    val range = (track * ScrollIndicatorMetrics.SCRUB_RUBBER_BAND_RANGE).toDouble()
    return when {
        target < 0f -> -IosScrollBounce.rubberBand(-target.toDouble(), range).toFloat()
        target > maxOffset -> maxOffset + IosScrollBounce.rubberBand((target - maxOffset).toDouble(), range).toFloat()
        else -> target
    }
}

private class IndicatorGeometry {
    var insetTop = 0f
    var insetBottom = 0f
    var viewport = 0f
    var frame: ScrollIndicatorFrame? = null
    var rtl = false
    var width = 0f
}

internal data class ScrollIndicatorFrame(val top: Float, val length: Float)

internal fun scrollIndicatorFrame(viewport: Float, offset: Float, maxOffset: Float, overscroll: Float,
    insetTop: Float, insetBottom: Float, scale: Float): ScrollIndicatorFrame? {
    if (!(maxOffset > 0.5f / scale) || viewport <= 0f) return null
    fun px(v: Float) = floor(v * scale + 0.5f) / scale
    val track = viewport - insetTop - insetBottom
    var length = max(ScrollIndicatorMetrics.MIN_LENGTH, px(viewport / (viewport + maxOffset) * track))
    var top = px(insetTop + offset.coerceIn(0f, maxOffset) / maxOffset * (track - length))
    if (overscroll > 0f) {
        length = max(ScrollIndicatorMetrics.MIN_LENGTH_BOUNCING, length - overscroll)
    } else if (overscroll < 0f) {
        length = max(ScrollIndicatorMetrics.MIN_LENGTH_BOUNCING, length + overscroll)
        top -= overscroll
    }
    top = min(max(top, insetTop), viewport - length - insetBottom)
    return ScrollIndicatorFrame(top, length)
}

internal fun Modifier.glassScrollIndicator(source: GlassScrollSource): Modifier = composed {
    var visibility by remember { mutableStateOf(BlazeScrollIndicatorVisibility.Automatic) }
    var flash by remember { mutableStateOf<ScrollIndicatorFlash?>(null) }
    val density = LocalDensity.current
    val dark = isBlazeDark()
    val bars = LocalScrollIndicatorBars.current
    val contentPadding = LocalGlassContentPadding.current
    val tabBar = LocalTabBarBottomClearance.current
    val direction = LocalLayoutDirection.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val safe = WindowInsets.safeDrawing
    val safeTop = safe.getTop(density) / density.density
    val safeBottom = safe.getBottom(density) / density.density
    val windowHeight = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height / density.density
    var areaTop by remember { mutableFloatStateOf(0f) }
    var areaBottom by remember { mutableFloatStateOf(0f) }
    val alpha = remember { Animatable(0f) }
    val thickness = remember { Animatable(ScrollIndicatorMetrics.THICKNESS) }
    val geometry = remember { IndicatorGeometry() }
    var grabbed by remember { mutableStateOf(false) }
    var lastFadeNanos by remember { mutableStateOf(0L) }
    var delayed by remember { mutableStateOf(false) }
    val currentVisibility by rememberUpdatedState(visibility)
    LaunchedEffect(source) {
        snapshotFlow { grabbed || source.isScrollInProgress || source.overscrollYPt != 0f }.distinctUntilChanged().collectLatest { active ->
            if (active) {
                if (currentVisibility.shows && source.maxOffsetPx > 0.5f) alpha.snapTo(1f)
            } else if (alpha.value > 0f) {
                delay(ScrollIndicatorMetrics.HIDE_DELAY_MS)
                lastFadeNanos = System.nanoTime()
                alpha.animateTo(0f, tween(ScrollIndicatorMetrics.FADE_OUT_MS, easing = ScrollIndicatorMetrics.EASE_IN_OUT))
            }
        }
    }
    LaunchedEffect(source) {
        snapshotFlow { source.isScrollInProgress }.distinctUntilChanged().collect { if (!it) delayed = false }
    }
    LaunchedEffect(flash?.trigger, flash?.onAppear) {
        val f = flash ?: return@LaunchedEffect
        if (f.trigger === NoTrigger && !f.onAppear) return@LaunchedEffect
        if (!visibility.shows || !(source.maxOffsetPx > 0.5f)) return@LaunchedEffect
        val ease = tween<Float>(ScrollIndicatorMetrics.FLASH_FADE_MS, easing = ScrollIndicatorMetrics.EASE_IN_OUT)
        alpha.animateTo(1f, ease)
        delay(ScrollIndicatorMetrics.FLASH_HOLD_MS - ScrollIndicatorMetrics.FLASH_FADE_MS)
        if (!grabbed && !source.isScrollInProgress && source.overscrollYPt == 0f) {
            lastFadeNanos = System.nanoTime()
            alpha.animateTo(0f, ease)
        }
    }

    fun canGrab(p: Offset): Boolean {
        val frame = geometry.frame ?: return false
        if (!visibility.shows || source.scrubState == null || !source.maxOffsetPx.isFinite()) return false
        val faded = (System.nanoTime() - lastFadeNanos) / 1_000_000 >= ScrollIndicatorMetrics.GRAB_AFTER_FADE_MS
        if (alpha.value <= 0f && (lastFadeNanos == 0L || faded)) return false
        val s = density.density
        val x = p.x / s
        val y = p.y / s
        val left = if (geometry.rtl) ScrollIndicatorMetrics.INSET else geometry.width - ScrollIndicatorMetrics.INSET - thickness.value
        val dx = max(0f, max(left - x, x - (left + thickness.value)))
        val dy = max(0f, max(frame.top - y, y - (frame.top + frame.length)))
        return dx * dx + dy * dy < ScrollIndicatorMetrics.GRAB_DISTANCE * ScrollIndicatorMetrics.GRAB_DISTANCE
    }

    this.modifierLocalConsumer {
        visibility = ModifierLocalScrollIndicators.current
        flash = ModifierLocalScrollIndicatorsFlash.current
    }.onGloballyPositioned {
        val y = it.positionInWindow().y / density.density
        areaTop = y
        areaBottom = y + it.size.height / density.density
    }.pointerInput(source) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val state = source.scrubState ?: return@awaitEachGesture
            if (!canGrab(down.position)) return@awaitEachGesture
            val scale = density.density
            val pressMs = if (delayed || source.isScrollInProgress) ScrollIndicatorMetrics.GRAB_PRESS_DELAYED_MS
                else ScrollIndicatorMetrics.GRAB_PRESS_MS
            var position = down.position
            val failed = withTimeoutOrNull(pressMs) {
                var lost = false
                while (!lost) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val c = event.changes.firstOrNull { it.id == down.id }
                    if (c == null || !c.pressed || event.changes.count { it.pressed } > 1) {
                        lost = true
                    } else {
                        position = c.position
                        lost = (position - down.position).getDistance() / scale > ScrollIndicatorMetrics.GRAB_ALLOWABLE_MOVEMENT
                    }
                }
                lost
            }
            if (failed == true || !canGrab(position)) return@awaitEachGesture

            val overscroll = source.scrubOverscroll
            overscroll?.scrubbing = true
            grabbed = true
            val beganNanos = System.nanoTime()
            scope.launch { state.stopScroll(MutatePriority.UserInput) }
            scope.launch {
                thickness.animateTo(ScrollIndicatorMetrics.EXPANDED_THICKNESS,
                    spring(dampingRatio = 1f, stiffness = ScrollIndicatorMetrics.EXPAND_STIFFNESS))
            }
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            ScrollIndicatorClickSound.play(view.context, pressedDown = true)
            val startY = position.y
            val shownPt = source.overscrollYPt
            val startOffset = source.offsetPx / scale - shownPt
            var offsetPx = source.offsetPx
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, position)
            var cancelled = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val c = event.changes.firstOrNull { it.id == down.id }
                event.changes.forEach { it.consume() }
                if (c == null) {
                    cancelled = true
                    break
                }
                if (!c.pressed) break
                tracker.addPosition(c.uptimeMillis, c.position)
                val track = geometry.viewport - geometry.insetTop - geometry.insetBottom
                val max = source.maxOffsetPx / scale
                if (!max.isFinite()) continue
                val target = scrubOffset(startOffset, (c.position.y - startY) / scale, geometry.viewport, max, track)
                val inside = target.coerceIn(0f, max)
                val step = inside * scale - offsetPx
                offsetPx += (source as? LazyScrollSource)?.moveBy(step) ?: state.dispatchRawDelta(step)
                overscroll?.setScrubOverscrollY(-(target - inside).toDouble())
            }

            grabbed = false
            scope.launch {
                thickness.animateTo(ScrollIndicatorMetrics.THICKNESS,
                    spring(dampingRatio = 1f, stiffness = ScrollIndicatorMetrics.COLLAPSE_STIFFNESS))
            }
            if (!cancelled) {
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY_RELEASE)
                ScrollIndicatorClickSound.play(view.context, pressedDown = false)
            }
            val moved = kotlin.math.abs(source.offsetPx / scale - source.overscrollYPt - startOffset)
            if ((System.nanoTime() - beganNanos) / 1_000_000 < ScrollIndicatorMetrics.GRAB_PRESS_MS &&
                moved < ScrollIndicatorMetrics.GRAB_ALLOWABLE_MOVEMENT) delayed = true
            val track = geometry.viewport - geometry.insetTop - geometry.insetBottom
            val max = source.maxOffsetPx / scale
            val fingerV = (tracker.calculateVelocity().y / scale / 1000f).toDouble()
                .coerceIn(-ScrollIndicatorMetrics.SCRUB_RELEASE_MAX_PT_PER_MS, ScrollIndicatorMetrics.SCRUB_RELEASE_MAX_PT_PER_MS)
            val offsetV = if (track > 0f && max.isFinite()) fingerV * ScrollIndicatorMetrics.SCRUB_RELEASE_FACTOR *
                (geometry.viewport + max) / track else 0.0
            if (overscroll != null) scope.launch { overscroll.releaseScrub(-offsetV) }
        }
    }.drawWithContent {
        drawContent()
        val scale = density.density
        val height = size.height / scale
        val barTop = bars?.top?.invoke() ?: (contentPadding?.calculateTopPadding()?.value ?: 0f)
        val tabBarTop = if (tabBar > 0f) (tabBar - TAB_BAR_CONTENT_GAP).coerceAtLeast(0f) else 0f
        val barBottom = (bars?.bottom?.invoke() ?: (contentPadding?.calculateBottomPadding()?.value ?: 0f)) + tabBarTop
        val insetTop = max(barTop, safeTop - areaTop) + ScrollIndicatorMetrics.INSET
        val insetBottom = max(barBottom, safeBottom - (windowHeight - areaBottom)) + ScrollIndicatorMetrics.INSET
        val frame = scrollIndicatorFrame(height, source.offsetPx / scale, source.maxOffsetPx / scale,
            source.overscrollYPt, insetTop, insetBottom, scale)
        geometry.insetTop = insetTop
        geometry.insetBottom = insetBottom
        geometry.viewport = height
        geometry.frame = frame
        geometry.rtl = direction == LayoutDirection.Rtl
        geometry.width = size.width / scale
        val a = alpha.value
        if (a <= 0f || !visibility.shows || frame == null) return@drawWithContent
        val w = thickness.value * scale
        val x = if (direction == LayoutDirection.Rtl) ScrollIndicatorMetrics.INSET * scale
            else size.width - ScrollIndicatorMetrics.INSET * scale - w
        drawRoundRect(ScrollIndicatorMetrics.color(dark), Offset(x, frame.top * scale), Size(w, frame.length * scale),
            CornerRadius(w / 2f), alpha = a)
    }
}

private val BlazeScrollIndicatorVisibility.shows get() =
    this == BlazeScrollIndicatorVisibility.Automatic || this == BlazeScrollIndicatorVisibility.Visible
