package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/**
 * What is playing, as iOS's `MPNowPlayingInfoCenter` is told: the app gives [elapsed] whenever it changes the position or
 * starts and stops; while [isPlaying] the control center counts on by itself.
 */
@Immutable
data class BlazeNowPlaying(val title: String, val artist: String? = null, val artwork: Painter? = null, val isPlaying: Boolean = false,
    val elapsed: Duration = Duration.ZERO, val duration: Duration = Duration.ZERO)

/**
 * What the buttons and sliders of [BlazeControlPageScope.nowPlaying] do, named after iOS's `MPRemoteCommandCenter`. A
 * command the app leaves out shows its button dimmed.
 */
class BlazeMediaControlsScope internal constructor() {
    internal var playPause: (() -> Unit)? = null
    internal var next: (() -> Unit)? = null
    internal var previous: (() -> Unit)? = null
    internal var seek: ((Duration) -> Unit)? = null
    internal var volume: Float? = null
    internal var onVolume: (Float) -> Unit = {}
    internal var onVolumeEditingChanged: ((Boolean) -> Unit)? = null
    internal var routeTitle = ""
    internal var route: (() -> Unit)? = null
    internal var openApp: (() -> Unit)? = null

    fun togglePlayPause(action: () -> Unit) { playPause = action }
    fun nextTrack(action: () -> Unit) { next = action }
    fun previousTrack(action: () -> Unit) { previous = action }
    fun changePlaybackPosition(action: (Duration) -> Unit) { seek = action }
    /** The volume slider below the buttons, 0 to 1. */
    fun volume(value: Float, onValueChange: (Float) -> Unit) {
        volume = value.coerceIn(0f, 1f); onVolume = onValueChange; onVolumeEditingChanged = null
    }
    /** The volume slider below the buttons, 0 to 1, with [onEditingChanged] reporting drag start (`true`) and release (`false`). */
    fun volume(value: Float, onValueChange: (Float) -> Unit, onEditingChanged: (Boolean) -> Unit) {
        volume = value.coerceIn(0f, 1f); onVolume = onValueChange; onVolumeEditingChanged = onEditingChanged
    }
    /** The button that chooses where it plays, as `AVRoutePickerView`; [title] names it in the open tile. */
    fun routePicker(title: String = "Audio Output", action: () -> Unit) { routeTitle = title; route = action }
    /** Called when the user taps the artwork, title or artist in the open media tile to jump into the playing app. */
    fun openApp(action: () -> Unit) { openApp = action }

    internal fun looksLike(o: BlazeMediaControlsScope) = (playPause == null) == (o.playPause == null) && (next == null) == (o.next == null) &&
        (previous == null) == (o.previous == null) && (seek == null) == (o.seek == null) && volume == o.volume && routeTitle == o.routeTitle &&
        (route == null) == (o.route == null) && (openApp == null) == (o.openApp == null)
}

internal const val MEDIA_HEIGHT = 561f

internal enum class MediaForm(val nominalSize: Size, val fadeThreshold: Float, val headerFades: Boolean) {
    Row4x1(Size(ControlGrid.WIDTH, ControlGrid.CELL), 0.70f, true),
    Square2x2(Size(149.3333f, 149.3333f), 0.75f, true),
    Wide4x2(Size(ControlGrid.WIDTH, 149.3333f), 0.83f, true),
    Square4x4(Size(ControlGrid.WIDTH, ControlGrid.WIDTH), 0.80f, false),
    Tall4x6(Size(ControlGrid.WIDTH, 478.6667f), 0.90f, false),
    Full4x8(Size(ControlGrid.WIDTH, MEDIA_HEIGHT), 0.75f, true),
    WideLandscape(Size(ControlGrid.WIDE_WIDTH, ControlGrid.WIDE_HEIGHT), 0.75f, false);

    companion object {
        fun of(cells: Pair<Int, Int>, size: Size, wide: Boolean): MediaForm = when {
            wide || size.width > ControlGrid.WIDTH * 1.5f -> WideLandscape
            cells == (4 to 1) -> Row4x1
            cells == (2 to 2) -> Square2x2
            cells == (4 to 2) -> Wide4x2
            cells == (4 to 4) -> Square4x4
            cells == (4 to 6) -> if (size.height > 520f) Full4x8 else Tall4x6
            else -> Full4x8
        }
    }
}

internal object MediaResizeMetrics {
    fun scaleFactor(size: Size, form: MediaForm): Pair<Float, Float> {
        val t = form.nominalSize
        return (size.width / t.width) to (size.height / t.height)
    }

    fun contentAlpha(size: Size, form: MediaForm): Float {
        val (sx, sy) = scaleFactor(size, form)
        val m = minOf(sx, sy)
        return ((m - form.fadeThreshold) / (1f - form.fadeThreshold)).coerceIn(0f, 1f)
    }

    fun backdropBlurActive(size: Size, form: MediaForm): Boolean {
        val (sx, sy) = scaleFactor(size, form)
        return minOf(sx, sy) < 0.9f || maxOf(sx, sy) > 1.1f
    }

    const val BACKDROP_BLUR_RADIUS = 5f
}

internal data class MediaGeometry(
    val cover: Rect, val coverRadius: Float,
    val title: Rect, val artist: Rect, val textScale: Float,
    val waveform: Rect, val waveformAlpha: Float,
    val timeTrack: Rect, val timeStart: Rect, val timeEnd: Rect, val timeAlpha: Float,
    val buttons: List<Rect>, val prevAlpha: Float, val buttonScales: List<Float>,
    val volumeLow: Rect, val volumeHigh: Rect, val volumeTrack: Rect, val volumeAlpha: Float,
    val upperRoute: Rect, val upperRouteAlpha: Float,
    val lowerRoute: Rect, val lowerRouteAlpha: Float, val lowerRoutePill: Float,
    val marqueeAllowed: Boolean, val headerFades: Boolean,
)

private fun around(x: Float, y: Float, side: Float) = Rect(Offset(x - side / 2, y - side / 2), Size(side, side))
private fun place(x: Float, y: Float, w: Float, h: Float) = Rect(Offset(x, y), Size(w, h))
private fun mix(a: Float, b: Float, p: Float) = a + (b - a) * p
private fun mix(a: Rect, b: Rect, p: Float) = Rect(mix(a.left, b.left, p), mix(a.top, b.top, p), mix(a.right, b.right, p), mix(a.bottom, b.bottom, p))
private fun mix(f: Pair<Rect, Rect>, p: Float) = mix(f.first, f.second, p)

private fun mix(a: MediaGeometry, b: MediaGeometry, p: Float): MediaGeometry {
    if (p <= 0f) return a
    if (p >= 1f) return b
    return MediaGeometry(
        cover = mix(a.cover, b.cover, p),
        coverRadius = mix(a.coverRadius, b.coverRadius, p),
        title = mix(a.title, b.title, p),
        artist = mix(a.artist, b.artist, p),
        textScale = mix(a.textScale, b.textScale, p),
        waveform = mix(a.waveform, b.waveform, p),
        waveformAlpha = mix(a.waveformAlpha, b.waveformAlpha, p),
        timeTrack = mix(a.timeTrack, b.timeTrack, p),
        timeStart = mix(a.timeStart, b.timeStart, p),
        timeEnd = mix(a.timeEnd, b.timeEnd, p),
        timeAlpha = mix(a.timeAlpha, b.timeAlpha, p),
        buttons = List(3) { i -> mix(a.buttons[i], b.buttons[i], p) },
        prevAlpha = mix(a.prevAlpha, b.prevAlpha, p),
        buttonScales = List(3) { i -> mix(a.buttonScales[i], b.buttonScales[i], p) },
        volumeLow = mix(a.volumeLow, b.volumeLow, p),
        volumeHigh = mix(a.volumeHigh, b.volumeHigh, p),
        volumeTrack = mix(a.volumeTrack, b.volumeTrack, p),
        volumeAlpha = mix(a.volumeAlpha, b.volumeAlpha, p),
        upperRoute = mix(a.upperRoute, b.upperRoute, p),
        upperRouteAlpha = mix(a.upperRouteAlpha, b.upperRouteAlpha, p),
        lowerRoute = mix(a.lowerRoute, b.lowerRoute, p),
        lowerRouteAlpha = mix(a.lowerRouteAlpha, b.lowerRouteAlpha, p),
        lowerRoutePill = mix(a.lowerRoutePill, b.lowerRoutePill, p),
        marqueeAllowed = if (p > 0.5f) b.marqueeAllowed else a.marqueeAllowed,
        headerFades = if (p > 0.5f) b.headerFades else a.headerFades,
    )
}

private val CLOSED_SCALES = listOf(0.97f, 1.5f, 0.97f)
private val OPEN_SCALES = listOf(1.53f, 2.2f, 1.53f)
private const val OPEN_TEXT = 15f / 14f
private const val OPEN_LEFT = 23.67f
private const val OPEN_WIDTH = 266.67f
private const val WIDE_LEFT = 314f
private const val WIDE_WIDTH_OF_COLUMN = 305.7f

internal fun mediaGeometry(form: MediaForm, size: Size, hasArtist: Boolean): MediaGeometry {
    val w = size.width; val h = size.height
    return when (form) {
        MediaForm.Row4x1 -> {
            val cy = h / 2f
            val routeX = w - 49.41f
            val nextX = routeX - 19.71f
            val playX = nextX - 39.41f
            val textW = (playX - 19.71f - 66.85f).coerceAtLeast(20f) / OPEN_TEXT
            MediaGeometry(
                cover = place(10f, cy - 23.5f, 47f, 47f), coverRadius = 10f,
                title = place(66.85f, (if (hasArtist) cy - 8.5f else cy) - 10f, textW, 20f),
                artist = place(66.85f, cy + 9.5f - 10f, textW, 20f), textScale = OPEN_TEXT,
                waveform = place(w - 60f, cy - 10f, 20.2f, 20f), waveformAlpha = 0f,
                timeTrack = place(10f, h - 10f, (w - 20f).coerceAtLeast(10f), 24f),
                timeStart = place(10f, h, 40f, 14.3f), timeEnd = place(w - 50f, h, 40f, 14.3f), timeAlpha = 0f,
                buttons = listOf(around(playX - 39.41f, cy, 38f), around(playX, cy, 39.41f), around(nextX, cy, 39.41f)),
                prevAlpha = 0f, buttonScales = CLOSED_SCALES,
                volumeLow = place(20f, h + 10f, 20f, 20f), volumeHigh = place(w - 42f, h + 10f, 22f, 22f),
                volumeTrack = place(49f, h + 8f, (w - 98f).coerceAtLeast(10f), 24f), volumeAlpha = 0f,
                upperRoute = place(routeX, cy - 19.7f, 39.41f, 39.41f), upperRouteAlpha = 1f,
                lowerRoute = place((w - 82f) / 2f, h + 10f, 82f, 31.53f), lowerRouteAlpha = 0f, lowerRoutePill = 1f,
                marqueeAllowed = false, headerFades = true,
            )
        }
        MediaForm.Square2x2 -> {
            val textW = (w - 15.67f - 12f).coerceAtLeast(20f)
            val by = h - 24.47f
            val bx = (w - 149.3333f) / 2f
            MediaGeometry(
                cover = place(13.67f, 13.67f, 51.24f, 51.24f), coverRadius = 14f,
                title = place(15.67f, 79.3f - 10f, textW, 20f),
                artist = place(15.67f, 96.3f - 10f, textW, 20f), textScale = 1f,
                waveform = place(w - 36f, 77f, 20.2f, 20f), waveformAlpha = 0f,
                timeTrack = place(13.67f, h - 42f, (w - 27.33f).coerceAtLeast(10f), 24f),
                timeStart = place(13.67f, h - 22f, 40f, 14.3f), timeEnd = place(w - 53.67f, h - 22f, 40f, 14.3f), timeAlpha = 0f,
                buttons = listOf(around(33.48f + bx, by, 38f), around(74.67f + bx, by, 38f), around(115.86f + bx, by, 38f)),
                prevAlpha = 1f, buttonScales = CLOSED_SCALES,
                volumeLow = place(13.67f, h + 10f, 20f, 20f), volumeHigh = place(w - 35.67f, h + 10f, 22f, 22f),
                volumeTrack = place(38.67f, h + 8f, (w - 77.33f).coerceAtLeast(10f), 24f), volumeAlpha = 0f,
                upperRoute = place(w - 53.08f, 13.67f, 39.41f, 39.41f), upperRouteAlpha = 1f,
                lowerRoute = place((w - 82f) / 2f, h + 10f, 82f, 31.53f), lowerRouteAlpha = 0f, lowerRoutePill = 1f,
                marqueeAllowed = false, headerFades = true,
            )
        }
        MediaForm.Wide4x2 -> {
            val rightW = (w - 147.67f - 13.67f).coerceAtLeast(24f)
            val routeX = w - 53.08f
            val headerW = (routeX - 9.85f - 147.67f).coerceAtLeast(20f) / OPEN_TEXT
            val btnCenterY = 82.81f + (h - 149.3333f) / 2f
            val btnLeft = 147.67f; val btnStep = ((rightW - 25.62f) / 3f).coerceAtLeast(24f)
            val btnCenterX = btnLeft + rightW / 2f
            val timeTop = h - 39.31f
            MediaGeometry(
                cover = place(13.67f, 13.67f, 122f, 122f), coverRadius = 14f,
                title = place(147.67f, (if (hasArtist) 25.67f else 34.67f) - 10f, headerW, 20f),
                artist = place(147.67f, 43.67f - 10f, headerW, 20f), textScale = OPEN_TEXT,
                waveform = place(w - 50f, 23.67f, 20.2f, 20f), waveformAlpha = 0f,
                timeTrack = place(147.67f, timeTop - 8.5f, rightW, 24f),
                timeStart = place(147.67f, timeTop + 10.94f, rightW / 2f, 14.3f),
                timeEnd = place(147.67f + rightW / 2f, timeTop + 10.94f, rightW / 2f, 14.3f), timeAlpha = 1f,
                buttons = listOf(around(btnCenterX - btnStep, btnCenterY, 40f), around(btnCenterX, btnCenterY, 40f), around(btnCenterX + btnStep, btnCenterY, 40f)),
                prevAlpha = 1f, buttonScales = CLOSED_SCALES,
                volumeLow = place(13.67f, h + 10f, 20f, 20f), volumeHigh = place(w - 35.67f, h + 10f, 22f, 22f),
                volumeTrack = place(38.67f, h + 8f, (w - 77.33f).coerceAtLeast(10f), 24f), volumeAlpha = 0f,
                upperRoute = place(routeX, 13.67f, 39.41f, 39.41f), upperRouteAlpha = 1f,
                lowerRoute = place((w - 82f) / 2f, h + 10f, 82f, 31.53f), lowerRouteAlpha = 0f, lowerRoutePill = 1f,
                marqueeAllowed = true, headerFades = true,
            )
        }
        MediaForm.Square4x4 -> {
            val innerW = (w - 2 * OPEN_LEFT).coerceAtLeast(40f)
            val headerW = (w - 116.28f - 66.67f).coerceAtLeast(24f) / OPEN_TEXT
            val btnCenterY = 183.68f + (h - 314f) / 2f
            val volY = h - 80.55f
            val cx = w / 2f
            MediaGeometry(
                cover = place(OPEN_LEFT, 23.67f, 80.79f, 80.79f), coverRadius = 10f,
                title = place(116.28f, (if (hasArtist) 55f else 64f) - 10f, headerW, 20f),
                artist = place(116.28f, 73f - 10f, headerW, 20f), textScale = OPEN_TEXT,
                waveform = place(w - 54.67f, 54f, 20.2f, 20f), waveformAlpha = 1f,
                timeTrack = place(OPEN_LEFT, 126.46f - 8.5f, innerW, 24f),
                timeStart = place(OPEN_LEFT, 141.34f, innerW / 2f, 14.3f),
                timeEnd = place(OPEN_LEFT + innerW / 2f, 141.34f, innerW / 2f, 14.3f), timeAlpha = 1f,
                buttons = listOf(around(cx - 63.35f, btnCenterY, 64f), around(cx, btnCenterY, 64f), around(cx + 63.35f, btnCenterY, 64f)),
                prevAlpha = 1f, buttonScales = OPEN_SCALES,
                volumeLow = place(20f, volY - 7f, 20f, 20f), volumeHigh = place(w - 45f, volY - 8f, 22f, 22f),
                volumeTrack = place(48.67f, volY - 8.5f, (w - 106f).coerceAtLeast(24f), 24f), volumeAlpha = 1f,
                upperRoute = place(w - 63.08f, 23.67f, 39.41f, 39.41f), upperRouteAlpha = 0f,
                lowerRoute = place(cx - 41f, h - 55.20f, 82f, 31.53f), lowerRouteAlpha = 1f, lowerRoutePill = 1f,
                marqueeAllowed = true, headerFades = false,
            )
        }
        MediaForm.Tall4x6 -> {
            val cx = w / 2f
            val dh = h - 478.6667f
            val btnCenterY = 392.09f + dh / 2f
            val volY = 432.44f + dh
            val headerW = (w - 27.67f - 70.66f).coerceAtLeast(24f) / OPEN_TEXT
            MediaGeometry(
                cover = place(27.67f, 27.67f, 258.67f, 258.67f), coverRadius = 8f,
                title = place(27.67f, (if (hasArtist) 306.17f else 315.17f) - 10f, headerW, 20f),
                artist = place(27.67f, 324.17f - 10f, headerW, 20f), textScale = OPEN_TEXT,
                waveform = place(w - 58.67f, 305.17f, 20.2f, 20f), waveformAlpha = 1f,
                timeTrack = place(58.88f, 344.17f - 8.5f, (w - 124.76f).coerceAtLeast(24f), 24f),
                timeStart = place(27.67f, 341.17f, 32f, 14.3f),
                timeEnd = place(w - 59.67f, 341.17f, 32f, 14.3f), timeAlpha = 1f,
                buttons = listOf(around(cx - 53.83f, btnCenterY, 56f), around(cx, btnCenterY, 56f), around(cx + 53.83f, btnCenterY, 56f)),
                prevAlpha = 1f, buttonScales = OPEN_SCALES,
                volumeLow = place(22f, volY - 7f, 20f, 20f), volumeHigh = place(w - 50f, volY - 8f, 22f, 22f),
                volumeTrack = place(52.67f, volY - 8.5f, (w - 114f).coerceAtLeast(24f), 24f), volumeAlpha = 1f,
                upperRoute = place(w - 67.08f, 27.67f, 39.41f, 39.41f), upperRouteAlpha = 0f,
                lowerRoute = place(cx + 91.66f, btnCenterY - 15.77f, 31.53f, 31.53f), lowerRouteAlpha = 1f, lowerRoutePill = 0f,
                marqueeAllowed = true, headerFades = false,
            )
        }
        MediaForm.Full4x8 -> {
            val yOff = ((h - MEDIA_HEIGHT) / 2f).coerceAtLeast(0f)
            val sy = if (h < MEDIA_HEIGHT) h / MEDIA_HEIGHT else 1f
            val innerW = (w - 2 * OPEN_LEFT).coerceAtLeast(40f)
            val headerW = (w - OPEN_LEFT - 66.67f).coerceAtLeast(24f) / OPEN_TEXT
            val cx = w / 2f
            fun y(v: Float) = yOff + v * sy
            MediaGeometry(
                cover = place(OPEN_LEFT, yOff + 23.67f, 266.67f, 266.67f * sy), coverRadius = 10f,
                title = place(OPEN_LEFT, y(if (hasArtist) 321f else 330f) - 10f, headerW, 20f),
                artist = place(OPEN_LEFT, y(339f) - 10f, headerW, 20f), textScale = OPEN_TEXT,
                waveform = place(w - 54.67f, y(320f), 20.2f, 20f), waveformAlpha = 1f,
                timeTrack = place(OPEN_LEFT, y(366.3f) - 8.5f, innerW, 24f),
                timeStart = place(OPEN_LEFT, y(381.2f), innerW / 2f, 14.3f),
                timeEnd = place(OPEN_LEFT + innerW / 2f, y(381.2f), innerW / 2f, 14.3f), timeAlpha = 1f,
                buttons = listOf(around(cx - 63.35f, y(427f), 64f), around(cx, y(427f), 64f), around(cx + 63.35f, y(427f), 64f)),
                prevAlpha = 1f, buttonScales = OPEN_SCALES,
                volumeLow = place(20f, y(477.8f), 20f, 20f), volumeHigh = place(w - 45f, y(476.8f), 22f, 22f),
                volumeTrack = place(49f, y(475.8f), (w - 106f).coerceAtLeast(24f), 24f), volumeAlpha = 1f,
                upperRoute = place(w - 63.08f, yOff + 23.67f, 39.41f, 39.41f), upperRouteAlpha = 0f,
                lowerRoute = place(cx - 41f, y(506.1f), 82f, 31.53f), lowerRouteAlpha = 1f, lowerRoutePill = 1f,
                marqueeAllowed = true, headerFades = true,
            )
        }
        MediaForm.WideLandscape -> {
            MediaGeometry(
                cover = place(OPEN_LEFT, 23.67f, 266.67f, 266.67f), coverRadius = 10f,
                title = place(WIDE_LEFT, (if (hasArtist) 32.7f else 41.7f) - 10f, 266f / OPEN_TEXT, 20f),
                artist = place(WIDE_LEFT, 50.7f - 10f, 266f / OPEN_TEXT, 20f), textScale = OPEN_TEXT,
                waveform = place(589.3f, 31.7f, 20.2f, 20f), waveformAlpha = 1f,
                timeTrack = place(WIDE_LEFT, 69.2f, WIDE_WIDTH_OF_COLUMN, 24f),
                timeStart = place(WIDE_LEFT, 91.9f, WIDE_WIDTH_OF_COLUMN / 2f, 14.3f),
                timeEnd = place(WIDE_LEFT + WIDE_WIDTH_OF_COLUMN / 2f, 91.9f, WIDE_WIDTH_OF_COLUMN / 2f, 14.3f), timeAlpha = 1f,
                buttons = listOf(around(403.5f, 159.7f, 64f), around(466.9f, 159.7f, 64f), around(530.2f, 159.7f, 64f)),
                prevAlpha = 1f, buttonScales = OPEN_SCALES,
                volumeLow = place(310.3f, 227f, 20f, 20f), volumeHigh = place(598.3f, 226f, 22f, 22f),
                volumeTrack = place(339.3f, 225f, 247f, 24f), volumeAlpha = 1f,
                upperRoute = place(w - 53.1f, 13.67f, 39.41f, 39.41f), upperRouteAlpha = 0f,
                lowerRoute = place(426f, 258.8f, 82f, 31.53f), lowerRouteAlpha = 1f, lowerRoutePill = 1f,
                marqueeAllowed = true, headerFades = false,
            )
        }
    }
}

@Composable
internal fun MediaTileFace(item: ControlItem.Media, size: Size, targetForm: MediaForm, resizing: Boolean, modifier: Modifier) {
    var previousForm by remember { mutableStateOf(targetForm) }
    var currentForm by remember { mutableStateOf(targetForm) }
    val blend = remember { Animatable(1f) }
    LaunchedEffect(targetForm) {
        if (targetForm != currentForm) {
            previousForm = currentForm
            currentForm = targetForm
            blend.snapTo(0f)
            blend.animateTo(1f, spring(0.85f, 300f))
        }
    }
    val blurTarget = if (resizing && MediaResizeMetrics.backdropBlurActive(size, currentForm)) 1f else 0f
    val blur by animateFloatAsState(blurTarget, spring(1f, 400f), label = "mediaResizeBlur")
    val hasArtist = item.playing?.artist != null
    val geo = {
        val p = blend.value.coerceIn(0f, 1f)
        val from = mediaGeometry(previousForm, size, hasArtist)
        val to = mediaGeometry(currentForm, size, hasArtist)
        mix(from, to, p)
    }
    val contentAlpha = { if (!resizing) 1f else MediaResizeMetrics.contentAlpha(size, currentForm) }
    val corner = ControlGrid.radius(size.width, size.height)
    MediaLayoutBody(item, geo, contentAlpha, { blur }, { !resizing && blend.value > 0.99f && geo().marqueeAllowed }, { item.large && !resizing },
        modifier.graphicsLayer { clip = true; shape = RoundedCornerShape(corner * density) })
}

@Composable
internal fun MediaFace(item: ControlItem.Media, fromForm: MediaForm, toForm: MediaForm, progress: () -> Float, size: () -> Size, modifier: Modifier) {
    val hasArtist = item.playing?.artist != null
    val geo = {
        val p = progress().coerceIn(0f, 1f)
        val s = size()
        mix(mediaGeometry(fromForm, s, hasArtist), mediaGeometry(toForm, s, hasArtist), p)
    }
    MediaLayoutBody(item, geo, { 1f }, { 0f }, { progress() > 0.99f }, { progress() > 0.5f }, modifier)
}

@Composable
private fun MediaLayoutBody(
    item: ControlItem.Media,
    geometry: () -> MediaGeometry,
    resizingAlpha: () -> Float,
    backdropBlur: () -> Float,
    marqueeRuns: () -> Boolean,
    opensApp: () -> Boolean,
    modifier: Modifier,
) {
    val density = LocalDensity.current.density
    val playing = item.playing
    val controls = item.controls
    val artist = playing?.artist
    val hostVisible = LocalControlCenterVisible.current

    val timeVisible by remember { derivedStateOf { geometry().timeAlpha > 0.01f } }
    val waveformVisible by remember { derivedStateOf { geometry().waveformAlpha > 0.01f } }

    var elapsed by remember { mutableDoubleStateOf(playing?.elapsed?.inWholeMilliseconds?.div(1000.0) ?: 0.0) }
    LaunchedEffect(playing?.elapsed, playing?.isPlaying, playing?.title, timeVisible, hostVisible) {
        val from = playing?.elapsed?.inWholeMilliseconds?.div(1000.0) ?: 0.0
        elapsed = from
        if (hostVisible && timeVisible && playing?.isPlaying == true) {
            val start = withFrameNanos { it }
            while (true) { delay(250); elapsed = from + (withFrameNanos { it } - start) / 1e9 }
        }
    }
    val length = playing?.duration?.inWholeMilliseconds?.div(1000.0) ?: 0.0
    val runs by remember(marqueeRuns) { derivedStateOf { hostVisible && marqueeRuns() } }
    val canOpenApp by remember(opensApp, controls.openApp) { derivedStateOf { controls.openApp != null && opensApp() } }
    val toApp = if (canOpenApp) Modifier.clickable(remember { MutableInteractionSource() }, null) { controls.openApp?.invoke() } else Modifier

    Box(modifier) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            val r = backdropBlur() * MediaResizeMetrics.BACKDROP_BLUR_RADIUS * this.density
            renderEffect = if (r < 0.2f) null else BlurEffect(r, r, TileMode.Decal)
        }) {
            val headerAlpha = Modifier.graphicsLayer { val g = geometry(); alpha = if (g.headerFades) resizingAlpha() else 1f }
            val textGrow = Modifier.graphicsLayer {
                val g = geometry(); transformOrigin = TransformOrigin(0f, 0.5f)
                scaleX = g.textScale; scaleY = g.textScale
                alpha = if (g.headerFades) resizingAlpha() else 1f
            }
            val line = textGrow.then(Modifier.runsThrough(runs))
            ControlText(playing?.title ?: "--", Color.White, FontWeight.SemiBold, Modifier.framed(density) { geometry().title }.then(toApp).then(line), overflow = TextOverflow.Clip)
            if (artist != null) ControlText(artist, GlassListColors.secondaryLabel(true), FontWeight.Normal, Modifier.framed(density) { geometry().artist }.then(toApp).then(line), overflow = TextOverflow.Clip)
            if (waveformVisible) {
                Waveform(playing?.isPlaying == true && hostVisible, Modifier.framed(density) { geometry().waveform }
                    .then(headerAlpha).graphicsLayer { alpha *= geometry().waveformAlpha })
            }

            val timeAlpha = Modifier.graphicsLayer { alpha = (geometry().timeAlpha * resizingAlpha()).coerceIn(0f, 1f) }
            if (timeVisible) {
                MediaTrack(if (length > 0) (elapsed / length).toFloat().coerceIn(0f, 1f) else 0f, enabled = length > 0 && controls.seek != null,
                    stringResource(R.string.blazeui_media_position), whileMoving = null,
                    { v -> elapsed = v * length; controls.seek?.invoke((v * length).seconds) },
                    Modifier.framed(density) { geometry().timeTrack }.then(timeAlpha))
                val times = if (length > 0) listOf(clock(elapsed.coerceIn(0.0, length)), "\u2212" + clock((length - elapsed).coerceAtLeast(0.0))) else listOf("--:--", "--:--")
                times.forEachIndexed { i, t ->
                    ControlText(t, GlassListColors.secondaryLabel(true), FontWeight.Normal,
                        Modifier.framed(density) { if (i == 0) geometry().timeStart else geometry().timeEnd }.then(timeAlpha), 11f,
                        align = TextAlign.Start, end = i == 1, figures = "tnum")
                }
            }

            val volVisible by remember { derivedStateOf { controls.volume != null && geometry().volumeAlpha > 0.01f } }
            if (volVisible) controls.volume?.let { volume ->
                val volAlpha = Modifier.graphicsLayer { alpha = (geometry().volumeAlpha * resizingAlpha()).coerceIn(0f, 1f) }
                Box(Modifier.framed(density) { geometry().volumeLow }.then(volAlpha), contentAlignment = Alignment.Center) {
                    ControlSymbol(BlazeSymbol.SpeakerFill, 0.62f, SymbolState(BlazeSymbol.SpeakerFill, true, SpeakerSymbol.LOW)) { GlassListColors.secondaryLabel(true) }
                }
                Box(Modifier.framed(density) { geometry().volumeHigh }.then(volAlpha), contentAlignment = Alignment.Center) {
                    ControlSymbol(BlazeSymbol.SpeakerWave3Fill, 0.8f, SymbolState(BlazeSymbol.SpeakerWave3Fill, true, SpeakerSymbol.FULL)) { GlassListColors.secondaryLabel(true) }
                }
                MediaTrack(volume, enabled = true, stringResource(R.string.blazeui_media_volume), controls.onVolume, controls.onVolume,
                    Modifier.framed(density) { geometry().volumeTrack }.then(volAlpha), controls.onVolumeEditingChanged)
            }

            if (controls.route != null) {
                val fill = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.1f), CircleShape)
                val upperVisible by remember { derivedStateOf { geometry().upperRouteAlpha > 0.01f } }
                if (upperVisible) MediaButton(controls.routeTitle, enabled = true, { controls.route?.invoke() },
                    Modifier.framed(density) { geometry().upperRoute }.graphicsLayer { alpha = (geometry().upperRouteAlpha * resizingAlpha()).coerceIn(0f, 1f) },
                    round = false) { Box(fill); ControlSymbol(BlazeSymbol.AudioOutput, 1f) }

                val lowerVisible by remember { derivedStateOf { geometry().lowerRouteAlpha > 0.01f } }
                if (lowerVisible) MediaButton(controls.routeTitle, enabled = true, { controls.route?.invoke() },
                    Modifier.framed(density) { geometry().lowerRoute }.graphicsLayer { alpha = (geometry().lowerRouteAlpha * resizingAlpha()).coerceIn(0f, 1f) },
                    round = false) {
                    val pill = geometry().lowerRoutePill
                    if (pill < 0.99f) Box(Modifier.graphicsLayer { alpha = 1f - pill }) { ControlSymbol(BlazeSymbol.AudioOutput, 1f, GlassListColors.secondaryLabel(true)) }
                    if (pill > 0.01f) {
                        Box(Modifier.graphicsLayer { alpha = pill }.then(fill))
                        Row(Modifier.graphicsLayer { alpha = pill }.wrapContentSize(unbounded = true), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                            ControlSymbol(BlazeSymbol.AudioOutput, 0.72f); ControlText(controls.routeTitle, Color.White, FontWeight.Medium, Modifier, 13f)
                        }
                    }
                }
            }
        }

        var skips by remember { mutableIntStateOf(0) }
        var backs by remember { mutableIntStateOf(0) }
        val kinds = remember { listOf(SkipSymbol(forward = false), PlayPauseSymbol, SkipSymbol(forward = true)) }
        kinds.forEachIndexed { i, kind ->
            val action = when (i) { 0 -> controls.previous; 1 -> controls.playPause; else -> controls.next }
            val state = SymbolState(null, isOn = i == 1 && playing?.isPlaying == true, level = when (i) { 0 -> backs; 2 -> skips; else -> 0 })
            val btnAlpha = if (i == 0) { { geometry().prevAlpha } } else { { 1f } }
            val btnVisible by remember(i) { derivedStateOf { i != 0 || geometry().prevAlpha > 0.01f } }
            if (btnVisible) MediaButton(
                stringResource(listOf(R.string.blazeui_media_previous, if (playing?.isPlaying == true) R.string.blazeui_media_pause else R.string.blazeui_media_play, R.string.blazeui_media_next)[i]),
                enabled = action != null && (i != 0 || geometry().prevAlpha > 0.5f),
                { when (i) { 0 -> backs++; 2 -> skips++ }; action?.invoke() },
                Modifier.framed(density) { geometry().buttons[i] }.graphicsLayer { alpha = btnAlpha() },
            ) {
                val base = OPEN_SCALES[i]
                MovingControlSymbol(kind, state, base, { Color.White }, Modifier.graphicsLayer { scaleX = geometry().buttonScales[i] / base; scaleY = scaleX })
            }
        }

        Canvas(Modifier.framed(density) { geometry().cover }.clearAndSetSemantics { }.then(toApp)) {
            val r = CornerRadius(geometry().coverRadius * this.density)
            val art = playing?.artwork
            if (art == null) drawRoundRect(Color.White.copy(alpha = 0.1f), cornerRadius = r)
            else clipPath(Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, this@Canvas.size), r)) }) { with(art) { draw(this@Canvas.size) } }
        }
    }
}

@Composable
internal fun ExpandedMedia(item: ControlItem.Media, from: Rect, to: Rect, progress: () -> Float) {
    val density = LocalDensity.current.density
    val glass = rememberControlTileGlass()
    glass.radius = { w, h -> mix(ControlGrid.radius(from.width, from.height), 40f, progress()).coerceAtMost(minOf(w, h) / 2f) }
    glass.reserve = Size(to.width * density * 1.03f, to.height * density * 1.03f)
    val fromForm = MediaForm.of(item.cells, from.size, wide = false)
    val toForm = if (to.width > to.height) MediaForm.WideLandscape else MediaForm.Full4x8
    CompositionLocalProvider(LocalControlTile provides glass) {
        Box(Modifier.framed(density) { mix(from to to, progress()) }.controlGlass(glass).pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume() } }) {
            MediaFace(item, fromForm, toForm, progress, { mix(from to to, progress()).size },
                Modifier.fillMaxSize().graphicsLayer { clip = true; shape = RoundedCornerShape(glass.radius(size.width / this.density, size.height / this.density) * this.density) })
        }
    }
}

@Composable
private fun MediaButton(title: String, enabled: Boolean, action: () -> Unit, modifier: Modifier, round: Boolean = true, content: @Composable () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val pressed by touches.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 1f else 0f, spring(0.8f, 700f), label = "press")
    Box(modifier.semantics { contentDescription = title }.clickable(touches, null, enabled, role = Role.Button, onClick = action)
        .graphicsLayer { alpha = if (enabled) 1f else 0.5f; scaleX = 1f - 0.1f * press; scaleY = scaleX }, contentAlignment = Alignment.Center) {
        if (round) Canvas(Modifier.fillMaxSize()) { if (press > 0.01f) drawCircle(Color.White.copy(alpha = 0.16f * press.coerceIn(0f, 1f))) }
        content()
    }
}

@Composable
private fun MediaTrack(value: Float, enabled: Boolean, title: String, whileMoving: ((Float) -> Unit)?, onDone: (Float) -> Unit, modifier: Modifier, onEditingChanged: ((Boolean) -> Unit)? = null) {
    var held by remember { mutableStateOf<Float?>(null) }
    val current by rememberUpdatedState(value)
    val moving by rememberUpdatedState(whileMoving)
    val done by rememberUpdatedState(onDone)
    val editing by rememberUpdatedState(onEditingChanged)
    val thick by animateFloatAsState(if (held != null) 11f else 7f, spring(0.7f, 400f), label = "track")
    Canvas(modifier.semantics { contentDescription = title; progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f); if (enabled) setProgress { done(it.coerceIn(0f, 1f)); true } }
        .pointerInput(enabled) {
            if (enabled) awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false); down.consume()
                var last = down.position.x; var v = current; held = v
                var follows = false
                try {
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!follows) {
                            val way = c.position - down.position
                            if (!c.pressed || c.isConsumed) break
                            if (way.getDistance() < CONTROL_PAN_SLOP * density) continue
                            if (abs(way.y) > abs(way.x)) break
                            follows = true; last = c.position.x; editing?.invoke(true)
                        }
                        c.consume()
                        if (!c.pressed) { done(v); break }
                        if (c.position.x != last) { v = (v + (c.position.x - last) / this.size.width).coerceIn(0f, 1f); last = c.position.x; held = v; moving?.invoke(v) }
                    }
                } finally { if (follows) editing?.invoke(false); held = null }
            }
        }) {
        val h = thick * density; val r = CornerRadius(h / 2f); val top = (size.height - h) / 2f
        val line = Path().apply { addRoundRect(RoundRect(Rect(Offset(0f, top), Size(size.width, h)), r)) }
        drawPath(line, Color.White.copy(alpha = 69f / 255f), blendMode = BlendMode.Plus)
        clipPath(line) { drawRect(Color.White.copy(alpha = if (held != null) 1f else 99f / 255f), Offset(0f, top), Size(size.width * (held ?: value), h), blendMode = BlendMode.Plus) }
    }
}

private fun Modifier.runsThrough(runs: Boolean): Modifier = composed {
    var text by remember { mutableIntStateOf(0) }
    val moved = if (runs) Modifier.basicMarquee(Int.MAX_VALUE, repeatDelayMillis = 3000, initialDelayMillis = 3000,
        spacing = MarqueeSpacing((MARQUEE_GAP / OPEN_TEXT).dp), velocity = (30f / OPEN_TEXT).dp) else Modifier.clipToBounds()
    this.graphicsLayer { compositingStrategy = if (text > size.width) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
        .drawWithContent {
            drawContent()
            if (text > size.width) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - 8f * density, size.width), blendMode = BlendMode.DstIn)
        }
        .then(moved)
        .layout { m, c ->
            val p = m.measure(c.copy(minWidth = 0, maxWidth = Constraints.Infinity))
            text = p.width
            layout(if (c.hasBoundedWidth) c.maxWidth else maxOf(p.width, c.minWidth), p.height) { p.place(0, 0) }
        }
}

private const val MARQUEE_GAP = 26f

@Composable
private fun Waveform(playing: Boolean, modifier: Modifier) {
    val lively by animateFloatAsState(if (playing) 1f else 0f, spring(1f, 200f), label = "wave")
    var time by remember { mutableDoubleStateOf(0.0) }
    LaunchedEffect(playing) { if (playing) while (true) withFrameNanos { time = it / 1e9 } }
    Canvas(modifier) {
        val w = 2f * density; val step = (size.width - w) / 5f
        for (i in 0..5) {
            val wave = 0.5 + 0.5 * sin(time * 2 * PI * (1.1 + 0.23 * i) + i * 1.7)
            val h = w + (size.height * 0.75f - w) * lively * (0.25f + 0.75f * wave.toFloat())
            drawRoundRect(Color.White, Offset(i * step, (size.height - h) / 2f), Size(w, h), CornerRadius(w / 2f))
        }
    }
}

private fun clock(seconds: Double): String { val s = seconds.toInt(); return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }
