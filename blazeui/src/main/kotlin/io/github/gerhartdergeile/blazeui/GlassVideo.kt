package io.github.gerhartdergeile.blazeui

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.util.Log
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.roundToInt

internal const val VIDEO_DIMMING_ALPHA = 0.40f

internal const val VIDEO_PILL_HEIGHT_DP = 38f
internal const val VIDEO_PILL_SIDE_MARGIN_DP = 8f
internal const val VIDEO_PILL_BOTTOM_MARGIN_DP = 5f
internal const val VIDEO_PILL_LABEL_INSET_DP = 11f
internal const val VIDEO_PILL_LABEL_GAP_DP = 6f

internal const val VIDEO_TRACK_HEIGHT_DP = 8f

internal const val VIDEO_LABEL_ALPHA = 0.50f

internal const val VIDEO_PLAY_BUTTON_DP = 72f
internal const val VIDEO_PLAY_GLYPH_W_DP = 23f
internal const val VIDEO_PLAY_GLYPH_H_DP = 26f
internal const val VIDEO_PAUSE_GLYPH_W_DP = 22f
internal const val VIDEO_PAUSE_GLYPH_H_DP = 29f

internal const val VIDEO_SKIP_BUTTON_DP = 52f
internal const val VIDEO_SKIP_CENTRE_OFFSET_DP = 93.39f
internal const val VIDEO_SKIP_GLYPH_W_DP = 24.7f
internal const val VIDEO_SKIP_GLYPH_H_DP = 27.0f
internal const val VIDEO_SKIP_SECONDS = 10f

internal const val VIDEO_AUTOHIDE_MS = 3500L
internal const val VIDEO_FADE_MS = 250

/**
 * `null` [source] is a legal state — a black surface without controls, as with a `nil` player; a given [videoOverlay]
 * is still shown on it.
 *
 * ```kotlin
 * BlazeVideoPlayer(source = uri, Modifier.fillMaxWidth().height(260.dp))
 * ```
 *
 * Seeks land on sync frames, where AVPlayer seeks frame-accurately.
 *
 * The picture keeps its aspect — the platform player would stretch, so the fit is computed here from the prepared size.
 * The size comes from [modifier] as from SwiftUI's `.frame(...)`; without one the player takes what it is offered.
 *
 * Glass needs the [BlazeUI] host around the app, as everywhere in Blaze.
 */
@Composable
fun BlazeVideoPlayer(source: Uri?, modifier: Modifier = Modifier) {
    BlazeVideoPlayer(source, modifier) { }
}

/** See [BlazeVideoPlayer] for the player itself and its Blaze differences. */
@Composable
fun BlazeVideoPlayer(source: Uri?, modifier: Modifier = Modifier,
    videoOverlay: @Composable () -> Unit) {
    var holder by remember { mutableStateOf<VideoTexturePlayer?>(null) }
    var isPlaying by rememberSaveable(source) { mutableStateOf(false) }
    var controlsVisible by remember(source) { mutableStateOf(false) }
    var positionMs by rememberSaveable(source) { mutableLongStateOf(0L) }
    var durationMs by remember(source) { mutableLongStateOf(0L) }
    var aspect by remember(source) { mutableStateOf<Float?>(null) }
    var interactions by remember(source) { mutableIntStateOf(0) }

    fun togglePlayPause() {
        val player = holder ?: return
        if (isPlaying) {
            player.pause()
            isPlaying = false
            positionMs = player.positionMs()
        } else if (source != null) {
            player.start()
            isPlaying = true
        }
        controlsVisible = true
        interactions++
    }

    fun tapPicture() {
        if (!controlsVisible) {
            controlsVisible = true
            interactions++
        } else {
            togglePlayPause()
        }
    }

    fun seekTo(targetMs: Long) {
        val player = holder ?: return
        val duration = durationMs
        val clamped = if (duration > 0) targetMs.coerceIn(0, duration) else targetMs.coerceAtLeast(0)
        player.seekTo(clamped.toInt())
        positionMs = clamped
        controlsVisible = true
        interactions++
    }

    fun skipBy(seconds: Float) {
        seekTo(positionMs + (seconds * 1000).roundToInt())
    }

    LaunchedEffect(holder, isPlaying) {
        val player = holder ?: return@LaunchedEffect
        while (isPlaying) {
            delay(250)
            positionMs = player.positionMs()
            if (durationMs <= 0) durationMs = player.durationMs()
        }
    }

    LaunchedEffect(isPlaying, controlsVisible, interactions) {
        if (isPlaying && controlsVisible) {
            delay(VIDEO_AUTOHIDE_MS)
            controlsVisible = false
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val playingNow by rememberUpdatedState(isPlaying)
    DisposableEffect(lifecycleOwner, holder) {
        val player = holder
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && player != null && playingNow) {
                player.pause()
                isPlaying = false
                positionMs = player.positionMs()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player?.release()
        }
    }

    BoxWithConstraints(modifier.background(Color.Black)) {
        val maxW = maxWidth.value
        val maxH = maxHeight.value
        val (fitW, fitH) = videoFitSize(maxW, maxH, aspect)
        if (source != null) {
            AndroidView(
                factory = { context ->
                    val player = VideoTexturePlayer(context)
                    holder = player
                    player.onPrepared = { duration, playerAspect, restoredPositionMs ->
                        durationMs = duration
                        aspect = playerAspect
                        positionMs = restoredPositionMs
                    }
                    player.onCompletion = {
                        isPlaying = false
                        controlsVisible = true
                        if (durationMs > 0) positionMs = durationMs
                    }
                    player.onError = {
                        isPlaying = false
                        true
                    }
                    player.textureView
                },
                modifier = Modifier.size(fitW.dp, fitH.dp).align(Alignment.Center),
            )
            Box(
                Modifier.fillMaxSize().clickable(indication = null, interactionSource = null) {
                    tapPicture()
                },
            )
        }
        Box(Modifier.fillMaxSize()) { videoOverlay() }
        if (source != null) {
            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(tween(VIDEO_FADE_MS)),
                exit = fadeOut(tween(VIDEO_FADE_MS)),
            ) {
                CompositionLocalProvider(LocalBlazeContentColor provides Color.White) {
                    VideoControls(
                        isPlaying = isPlaying,
                        positionMs = positionMs,
                        durationMs = durationMs,
                        onTogglePlayPause = { togglePlayPause() },
                        onSkip = { skipBy(it) },
                        onSeekFraction = { fraction ->
                            if (durationMs > 0) seekTo((fraction * durationMs).roundToInt().toLong())
                        },
                    )
                }
            }
        }
    }
    LaunchedEffect(source, holder) {
        val player = holder ?: return@LaunchedEffect
        player.setSource(source)
        if (positionMs > 0) player.seekTo(positionMs.toInt())
        if (isPlaying) player.start()
    }
}

internal const val SEEK_STUCK_CHECK_MS = 400L
internal const val SEEK_MAX_RETRIES = 3

internal const val SEEK_VERIFY_TOLERANCE_MS = 1500L
internal const val SEEK_VERIFY_DELAY_MS = 250L

private class VideoTexturePlayer(context: Context) {
    val textureView = TextureView(context)
    private val player = MediaPlayer()
    private var surface: Surface? = null
    private var source: Uri? = null
    private var bound = false
    private var prepared = false
    private var completed = false
    private var failed = false
    private var released = false
    private var wantPlaying = false
    private var pendingPositionMs = 0L
    private var seekInFlight = false
    private var appliedSeekTargetMs = -1L
    private var seekGeneration = 0
    private var activeSeekRetry = 0

    var onPrepared: ((durationMs: Long, aspect: Float?, positionMs: Long) -> Unit)? = null
    var onCompletion: (() -> Unit)? = null
    var onError: (() -> Boolean)? = null

    init {
        textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                val newSurface = Surface(st)
                if (released) {
                    newSurface.release()
                    return
                }
                val oldSurface = surface
                surface = newSurface
                try {
                    player.setSurface(newSurface)
                } catch (e: Exception) {
                    surface = oldSurface
                    newSurface.release()
                    return
                }
                oldSurface?.release()
                val uri = source
                if (uri != null && !bound) bind(uri)
            }

            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit

            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                if (prepared && !released && !seekInFlight) pendingPositionMs = positionMs()
                surface?.release()
                surface = null
                bound = false
                prepared = false
                completed = false
                seekInFlight = false
                appliedSeekTargetMs = -1L
                if (!released) {
                    try { player.reset() } catch (e: Exception) { }
                }
                return true
            }

            override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
        }
    }

    fun setSource(uri: Uri?) {
        if (released) return
        if (uri == source && (bound || prepared || failed)) return
        source = uri
        bound = false
        prepared = false
        completed = false
        failed = false
        wantPlaying = false
        pendingPositionMs = 0
        seekInFlight = false
        appliedSeekTargetMs = -1L
        try { player.reset() } catch (e: Exception) { }
        if (uri != null && surface != null) bind(uri)
    }

    private fun bind(uri: Uri) {
        bound = true
        prepared = false
        failed = false
        completed = false
        seekInFlight = false
        appliedSeekTargetMs = -1L
        seekGeneration++
        player.setOnPreparedListener { mp ->
            if (released) return@setOnPreparedListener
            prepared = true
            completed = false
            failed = false
            val duration = mp.duration.toLong().coerceAtLeast(0)
            val playerAspect = if (mp.videoHeight > 0) mp.videoWidth.toFloat() / mp.videoHeight else null
            val targetMs = clampedSeekTargetMs(pendingPositionMs, duration)
            completed = duration > 0 && targetMs >= duration
            dispatchSeek(targetMs)
            onPrepared?.invoke(duration, playerAspect, targetMs)
            if (wantPlaying) startNow()
        }
        player.setOnCompletionListener {
            wantPlaying = false
            completed = true
            seekInFlight = false
            if (!released && prepared && !failed) {
                val redispatchMs = pendingSeekAfterCompletion(pendingPositionMs, appliedSeekTargetMs, durationMs())
                if (redispatchMs != null && (durationMs() <= 0 || redispatchMs < durationMs())) {
                    completed = false
                    pendingPositionMs = redispatchMs
                    dispatchSeek(redispatchMs)
                }
            }
            if (!released) onCompletion?.invoke()
        }
        player.setOnSeekCompleteListener {
            seekInFlight = false
            if (released || !prepared || failed) return@setOnSeekCompleteListener
            val redispatchMs = pendingSeekAfterCompletion(pendingPositionMs, appliedSeekTargetMs, durationMs())
            if (redispatchMs != null) {
                pendingPositionMs = redispatchMs
                dispatchSeek(redispatchMs)
                return@setOnSeekCompleteListener
            }
            val applied = appliedSeekTargetMs
            val actualMs = try { player.currentPosition.toLong() } catch (e: Exception) { -1L }
            if (applied >= 0 && actualMs >= 0 &&
                kotlin.math.abs(actualMs - applied) > SEEK_VERIFY_TOLERANCE_MS &&
                activeSeekRetry < SEEK_MAX_RETRIES) {
                Log.w("BlazeVideo", "seek complete but position $actualMs != target $applied; re-dispatching to next sync frame (retry ${activeSeekRetry + 1})")
                val generation = seekGeneration
                textureView.postDelayed({
                    if (!released && prepared && !failed && generation == seekGeneration && pendingPositionMs == applied) {
                        dispatchSeekInternal(applied, activeSeekRetry + 1, MediaPlayer.SEEK_NEXT_SYNC)
                    }
                }, SEEK_VERIFY_DELAY_MS)
            }
        }
        player.setOnErrorListener { _, _, _ ->
            prepared = false
            bound = false
            failed = true
            seekInFlight = false
            wantPlaying = false
            onError?.invoke() ?: true
        }
        try {
            try { player.reset() } catch (e: Exception) { }
            surface?.let { player.setSurface(it) }
            player.setDataSource(textureView.context, uri)
            player.prepareAsync()
        } catch (e: Exception) {
            failed = true
            bound = false
            wantPlaying = false
            onError?.invoke()
        }
    }

    fun start() {
        if (released) return
        wantPlaying = true
        if (!prepared) {
            val uri = source
            if (failed && uri != null && surface != null) bind(uri)
            return
        }
        startNow()
    }

    private fun dispatchSeek(targetMs: Long) = dispatchSeekInternal(targetMs, retry = 0)

    private fun dispatchSeekInternal(targetMs: Long, retry: Int, mode: Int = MediaPlayer.SEEK_CLOSEST_SYNC) {
        val generation = ++seekGeneration
        activeSeekRetry = retry
        try {
            player.seekTo(targetMs, mode)
            appliedSeekTargetMs = targetMs
            seekInFlight = true
            textureView.postDelayed({ onSeekStuck(generation, retry) }, SEEK_STUCK_CHECK_MS)
        } catch (e: Exception) {
            Log.w("BlazeVideo", "seekTo($targetMs) rejected; rebinding", e)
            seekInFlight = false
            prepared = false
            bound = false
            failed = true
            val uri = source
            if (uri != null && surface != null && !released) bind(uri)
        }
    }

    private fun onSeekStuck(generation: Int, retry: Int) {
        if (released || !prepared || failed) return
        if (generation != seekGeneration || !seekInFlight) return
        if (retry >= SEEK_MAX_RETRIES) {
            Log.w("BlazeVideo", "seek gen=$generation still in flight after $SEEK_MAX_RETRIES retries; giving up (pending=$pendingPositionMs applied=$appliedSeekTargetMs)")
            seekInFlight = false
            return
        }
        Log.w("BlazeVideo", "seek gen=$generation no completion after ${SEEK_STUCK_CHECK_MS}ms; redispatching pending=$pendingPositionMs applied=$appliedSeekTargetMs retry=${retry + 1}")
        seekInFlight = false
        dispatchSeekInternal(clampedSeekTargetMs(pendingPositionMs, durationMs()), retry + 1)
    }

    private fun startNow() {
        if (released) return
        try {
            if (completed) {
                player.seekTo(0)
                appliedSeekTargetMs = 0
                activeSeekRetry = 0
                seekInFlight = true
                val generation = ++seekGeneration
                textureView.postDelayed({ onSeekStuck(generation, retry = 0) }, SEEK_STUCK_CHECK_MS)
                completed = false
                pendingPositionMs = 0
            }
            player.start()
        } catch (e: Exception) {
            prepared = false
            bound = false
            failed = true
            val uri = source
            if (uri != null && surface != null && !released) bind(uri)
        }
    }

    fun pause() {
        wantPlaying = false
        if (released || !prepared) return
        try { player.pause() } catch (e: Exception) { }
    }

    fun seekTo(ms: Int) {
        if (released) return
        pendingPositionMs = clampedSeekTargetMs(ms.toLong(), durationMs())
        if (completed && pendingPositionMs < durationMs()) completed = false
        if (!prepared || failed) return
        if (seekInFlight) return
        dispatchSeek(pendingPositionMs)
    }

    fun positionMs(): Long {
        if (released || !prepared) return pendingPositionMs
        if (seekInFlight) return pendingPositionMs
        return try { player.currentPosition.toLong().coerceAtLeast(0) } catch (e: Exception) { pendingPositionMs }
    }

    fun durationMs(): Long {
        if (released || !prepared) return 0L
        return try { player.duration.toLong().coerceAtLeast(0) } catch (e: Exception) { 0L }
    }

    fun release() {
        if (released) return
        if (prepared) pendingPositionMs = positionMs()
        released = true
        wantPlaying = false
        prepared = false
        try { player.setOnPreparedListener(null) } catch (e: Exception) { }
        try { player.setOnCompletionListener(null) } catch (e: Exception) { }
        try { player.setOnSeekCompleteListener(null) } catch (e: Exception) { }
        try { player.setOnErrorListener(null) } catch (e: Exception) { }
        try { player.release() } catch (e: Exception) { }
        surface?.release()
        surface = null
    }
}

internal fun clampedSeekTargetMs(targetMs: Long, durationMs: Long): Long =
    if (durationMs > 0) targetMs.coerceIn(0, durationMs) else targetMs.coerceAtLeast(0)

internal fun pendingSeekAfterCompletion(pendingMs: Long, appliedMs: Long, durationMs: Long): Long? {
    val targetMs = clampedSeekTargetMs(pendingMs, durationMs)
    return if (targetMs != appliedMs) targetMs else null
}

internal fun videoFitSize(maxW: Float, maxH: Float, aspect: Float?): Pair<Float, Float> {
    if (aspect == null || aspect <= 0f || maxW <= 0f || maxH <= 0f) return maxW to maxH
    return if (maxW / maxH > aspect) {
        (maxH * aspect) to maxH
    } else {
        maxW to (maxW / aspect)
    }
}

internal fun videoProgressFraction(positionMs: Long, durationMs: Long): Float =
    if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

internal fun videoElapsedLabel(positionMs: Long): String = videoTimeLabel(positionMs.coerceAtLeast(0), floor = true)

internal fun videoRemainingLabel(positionMs: Long, durationMs: Long): String =
    "\u2212" + videoTimeLabel((durationMs - positionMs).coerceAtLeast(0), floor = false)

private fun videoTimeLabel(ms: Long, floor: Boolean): String {
    val seconds = if (floor) ms / 1000 else ceil(ms / 1000.0).toLong()
    val hours = seconds / 3600
    val minutes = seconds % 3600 / 60
    val secs = seconds % 60
    return if (hours > 0) {
        "$hours:${minutes.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}"
    } else {
        "$minutes:${secs.toString().padStart(2, '0')}"
    }
}

internal fun videoSkipTargetMs(positionMs: Long, durationMs: Long, seconds: Float): Long {
    val target = positionMs + (seconds * 1000).roundToInt()
    return if (durationMs > 0) target.coerceIn(0, durationMs) else target.coerceAtLeast(0)
}

@Composable
private fun VideoControls(
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onTogglePlayPause: () -> Unit,
    onSkip: (seconds: Float) -> Unit,
    onSeekFraction: (fraction: Float) -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = VIDEO_DIMMING_ALPHA)))
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        VideoSkipButton(backward = true, modifier = Modifier.offset(x = (-VIDEO_SKIP_CENTRE_OFFSET_DP).dp)) {
            onSkip(-VIDEO_SKIP_SECONDS)
        }
        VideoSkipButton(backward = false, modifier = Modifier.offset(x = VIDEO_SKIP_CENTRE_OFFSET_DP.dp)) {
            onSkip(VIDEO_SKIP_SECONDS)
        }
        VideoPlayPauseButton(
            isPlaying = isPlaying,
            modifier = Modifier.size(VIDEO_PLAY_BUTTON_DP.dp),
            onClick = onTogglePlayPause,
        )
    }
    Box(
        Modifier.fillMaxSize().padding(
            start = VIDEO_PILL_SIDE_MARGIN_DP.dp,
            end = VIDEO_PILL_SIDE_MARGIN_DP.dp,
            bottom = VIDEO_PILL_BOTTOM_MARGIN_DP.dp,
        ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            Modifier.fillMaxWidth().height(VIDEO_PILL_HEIGHT_DP.dp)
                .glassEffect(Glass.regular, RoundedCornerShape(50))
                .padding(horizontal = VIDEO_PILL_LABEL_INSET_DP.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VideoTimeLabel(videoElapsedLabel(positionMs))
            Spacer(Modifier.width(VIDEO_PILL_LABEL_GAP_DP.dp))
            VideoTrack(
                fraction = videoProgressFraction(positionMs, durationMs),
                onSeekFraction = onSeekFraction,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(VIDEO_PILL_LABEL_GAP_DP.dp))
            VideoTimeLabel(videoRemainingLabel(positionMs, durationMs))
        }
    }
}

@Composable
private fun VideoTimeLabel(text: String) {
    val style = TextStyle(
        color = Color.White.copy(alpha = VIDEO_LABEL_ALPHA),
        fontSize = 12.sp,
        fontFamily = interFamily(FontWeight.Medium.weight, 12f),
        fontWeight = FontWeight.Medium,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
    androidx.compose.foundation.text.BasicText(
        text = text,
        style = style,
        maxLines = 1,
        modifier = Modifier.semantics { contentDescription = text },
    )
}

@Composable
private fun VideoTrack(fraction: Float, onSeekFraction: (Float) -> Unit, modifier: Modifier = Modifier) {
    var widthPx by remember { mutableStateOf(1f) }
    val seek by rememberUpdatedState(onSeekFraction)
    val description = stringResource(R.string.blazeui_video_position)
    Box(
        modifier.height(VIDEO_TRACK_HEIGHT_DP.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    seek((offset.x / widthPx).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    seek((change.position.x / widthPx).coerceIn(0f, 1f))
                }
            }
            .semantics { contentDescription = description },
    ) {
        Canvas(
            Modifier.fillMaxSize().clip(RoundedCornerShape(50)),
        ) {
            val radius = size.height / 2f
            drawRoundRect(
                color = Color.White.copy(alpha = 0.35f),
                cornerRadius = CornerRadius(radius, radius),
            )
            if (fraction > 0f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.95f),
                    size = Size(size.width * fraction, size.height),
                    cornerRadius = CornerRadius(radius, radius),
                )
            }
        }
    }
}

@Composable
private fun VideoPlayPauseButton(isPlaying: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val description = if (isPlaying) stringResource(R.string.blazeui_video_pause)
        else stringResource(R.string.blazeui_video_play)
    Box(
        modifier.glassEffect(Glass.regular, CircleShape)
            .semantics { contentDescription = description }
            .clickable(indication = null, interactionSource = null) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        if (isPlaying) {
            Canvas(Modifier.size(VIDEO_PAUSE_GLYPH_W_DP.dp, VIDEO_PAUSE_GLYPH_H_DP.dp)) {
                val barW = size.width * 0.36f
                val gap = size.width - 2 * barW
                drawRoundRect(Color.White, topLeft = Offset(0f, 0f), size = Size(barW, size.height),
                    cornerRadius = CornerRadius(barW * 0.18f, barW * 0.18f))
                drawRoundRect(Color.White, topLeft = Offset(barW + gap, 0f), size = Size(barW, size.height),
                    cornerRadius = CornerRadius(barW * 0.18f, barW * 0.18f))
            }
        } else {
            Canvas(Modifier.size(VIDEO_PLAY_GLYPH_W_DP.dp, VIDEO_PLAY_GLYPH_H_DP.dp)) {
                val path = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width, size.height / 2f)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(path, Color.White)
            }
        }
    }
}

@Composable
private fun VideoSkipButton(backward: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val description = stringResource(
        if (backward) R.string.blazeui_video_backward_10 else R.string.blazeui_video_forward_10,
    )
    Box(
        modifier.size(VIDEO_SKIP_BUTTON_DP.dp).glassEffect(Glass.regular, CircleShape)
            .semantics { contentDescription = description }
            .clickable(indication = null, interactionSource = null) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(VIDEO_SKIP_GLYPH_W_DP.dp, VIDEO_SKIP_GLYPH_H_DP.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = size.minDimension * 0.09f
                val inset = stroke
                val arcSize = Size(size.width - 2 * inset, size.height - 2 * inset)
                val startAngle = if (backward) -60f else 240f
                drawArc(
                    color = Color.White,
                    startAngle = startAngle,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                val headCenter = Offset(
                    inset + arcSize.width / 2f + (if (backward) -1 else 1) * arcSize.width * 0.34f,
                    inset + arcSize.height * 0.06f,
                )
                val head = Path().apply {
                    moveTo(headCenter.x, headCenter.y - stroke * 1.5f)
                    lineTo(headCenter.x + (if (backward) -1 else 1) * stroke * 2.2f, headCenter.y + stroke * 0.4f)
                    lineTo(headCenter.x + (if (backward) 1 else -1) * stroke * 0.4f, headCenter.y + stroke * 1.6f)
                    close()
                }
                drawPath(head, Color.White)
            }
            androidx.compose.foundation.text.BasicText(
                text = "10",
                style = TextStyle(
                    color = Color.White,
                    fontSize = 11.sp,
                    fontFamily = interFamily(FontWeight.Medium.weight, 12f),
                    fontWeight = FontWeight.Medium,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                ),
                maxLines = 1,
            )
        }
    }
}
